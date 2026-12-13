import {
  Body,
  ConflictException,
  Controller,
  ForbiddenException,
  Get,
  Header,
  Headers,
  Module,
  NotFoundException,
  Param,
  Post,
  Put,
  Query,
  Req,
  Res,
  UnauthorizedException,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { IsBoolean, IsInt, IsNotEmpty, IsObject, IsString } from 'class-validator';
import { Request, Response } from 'express';
import { AuthenticatedPrincipal, CurrentUser, Public } from '../common/decorators/auth.decorators';
import { PrismaService } from '../common/prisma/prisma.service';
import { JobQueueService } from '../queues/job-queue.service';
import { MediaStorageService } from '../storage/media-storage.service';

export class RequestBackupTargetDto {
  @IsString() @IsNotEmpty() fileName!: string;
  @IsInt() schemaVersion!: number;
  @IsString() @IsNotEmpty() checksumSha256!: string;
  @IsBoolean() isEncrypted!: boolean;
  @IsObject() recordCounts!: Record<string, number>;
}

@ApiTags('Cloud Backups & GDPR Export')
@Controller('v1/backups')
export class BackupsController {
  constructor(
    private readonly prisma: PrismaService,
    private readonly storage: MediaStorageService,
    private readonly jobQueue: JobQueueService,
  ) {}

  @ApiBearerAuth()
  @Post('upload-target')
  @ApiOperation({ summary: 'Issue a short-lived signed upload target for an encrypted backup snapshot' })
  async createUploadTarget(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: RequestBackupTargetDto) {
    const objectKey = this.storage.createSafeObjectKey(user.userId, 'backups', dto.fileName);
    const rec = await this.prisma.cloudBackupRecord.create({
      data: {
        ownerUserId: user.userId,
        fileName: dto.fileName,
        objectKey,
        schemaVersion: dto.schemaVersion,
        checksumSha256: dto.checksumSha256,
        isEncrypted: dto.isEncrypted,
        recordCounts: dto.recordCounts as any,
      },
    });
    const signed = this.storage.issueSignedToken(objectKey, 'PUT', 900);
    return {
      backupId: rec.backupId,
      uploadUrl: `v1/backups/upload/${rec.backupId}?sig=${encodeURIComponent(signed.token)}`,
      storageObjectKey: objectKey,
      expiresAtMillis: signed.expiresAtMillis,
    };
  }

  @Public()
  @Put('upload/:backupId')
  @ApiOperation({ summary: 'Upload backup blob using short-lived signed URL and SHA-256 verification' })
  async uploadBlob(
    @Param('backupId') backupId: string,
    @Query('sig') sig: string,
    @Headers('x-checksum-sha256') checksumHeader: string | undefined,
    @Req() req: Request,
  ) {
    const rec = await this.prisma.cloudBackupRecord.findUnique({ where: { backupId } });
    if (!rec) throw new NotFoundException({ code: 'BACKUP_NOT_FOUND', message: 'Backup record not found.' });
    if (rec.isVerified) {
      throw new ConflictException({
        code: 'BACKUP_ALREADY_FINALIZED',
        message: 'This backup snapshot is already verified and immutable.',
      });
    }
    if (!this.storage.verifySignedToken(rec.objectKey, 'PUT', sig)) {
      throw new UnauthorizedException({ code: 'INVALID_UPLOAD_SIGNATURE', message: 'Signed upload URL expired or invalid.' });
    }
    const rawBody = Buffer.isBuffer(req.body)
      ? req.body
      : Buffer.from(typeof req.body === 'string' ? req.body : JSON.stringify(req.body ?? {}), 'utf8');

    const { sha256, sizeBytes } = await this.storage.writeObject(
      rec.objectKey,
      rawBody,
      checksumHeader || rec.checksumSha256,
    );

    const updated = await this.prisma.cloudBackupRecord.update({
      where: { backupId },
      data: { isVerified: true, checksumSha256: sha256, sizeBytes },
    });
    await this.jobQueue.enqueue('backup-verification', 'verify-backup-checksum', {
      backupId,
      sha256,
    });

    return {
      backupId: updated.backupId,
      fileName: updated.fileName,
      uriOrPath: updated.objectKey,
      schemaVersion: updated.schemaVersion,
      createdAtMillis: updated.createdAt.getTime(),
      recordCounts: updated.recordCounts,
      checksumSha256: updated.checksumSha256,
      isEncrypted: updated.isEncrypted,
      backupLocationType: 'Cloud Storage',
      isVerified: updated.isVerified,
    };
  }

  @ApiBearerAuth()
  @Get()
  @ApiOperation({ summary: 'List user cloud backup manifests' })
  async listBackups(@CurrentUser() user: AuthenticatedPrincipal) {
    const rows = await this.prisma.cloudBackupRecord.findMany({
      where: { ownerUserId: user.userId },
      orderBy: { createdAt: 'desc' },
    });
    return rows.map((r) => ({
      backupId: r.backupId,
      fileName: r.fileName,
      uriOrPath: r.objectKey,
      schemaVersion: r.schemaVersion,
      createdAtMillis: r.createdAt.getTime(),
      recordCounts: r.recordCounts,
      checksumSha256: r.checksumSha256,
      isEncrypted: r.isEncrypted,
      backupLocationType: 'Cloud Storage',
      isVerified: r.isVerified,
    }));
  }

  @ApiBearerAuth()
  @Get('export')
  @Header('Cache-Control', 'no-store')
  @ApiOperation({ summary: 'Export structured user data snapshot without auth secrets or tokens' })
  async exportUserData(@CurrentUser() user: AuthenticatedPrincipal) {
    const [profile, inventory, recipes, shoppingLists, mealPlans] = await Promise.all([
      this.prisma.user.findUnique({
        where: { id: user.userId },
        select: { id: true, email: true, displayName: true, preferredName: true, preferences: true, consentRecords: true },
      }),
      this.prisma.inventoryItem.findMany({ where: { ownerUserId: user.userId, deletedAt: null }, include: { batches: true } }),
      this.prisma.recipe.findMany({ where: { ownerUserId: user.userId, deletedAt: null } }),
      this.prisma.shoppingList.findMany({ where: { ownerUserId: user.userId, deletedAt: null }, include: { items: true } }),
      this.prisma.mealPlanEntry.findMany({ where: { ownerUserId: user.userId, deletedAt: null } }),
    ]);

    return {
      schemaVersion: 1,
      exportedAtIso: new Date().toISOString(),
      credentialsExcluded: true,
      profile,
      inventory,
      recipes,
      shoppingLists,
      mealPlans,
    };
  }

  @ApiBearerAuth()
  @Get(':backupId/download')
  @ApiOperation({ summary: 'Download authorized cloud backup snapshot' })
  async downloadBackup(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('backupId') backupId: string,
    @Res() res: Response,
  ) {
    const rec = await this.prisma.cloudBackupRecord.findUnique({ where: { backupId } });
    if (!rec) throw new NotFoundException({ code: 'BACKUP_NOT_FOUND', message: 'Backup not found.' });
    if (rec.ownerUserId !== user.userId) {
      throw new ForbiddenException({ code: 'FORBIDDEN', message: 'Access denied.' });
    }
    const bytes = await this.storage.readObject(rec.objectKey);
    res.setHeader('Content-Type', 'application/octet-stream');
    res.setHeader('X-Checksum-Sha256', rec.checksumSha256);
    res.send(bytes);
  }
}

@Module({ controllers: [BackupsController] })
export class BackupsModule {}
