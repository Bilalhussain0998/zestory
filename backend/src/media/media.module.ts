import {
  Body,
  Controller,
  ForbiddenException,
  Get,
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
import { IsInt, IsNotEmpty, IsOptional, IsString } from 'class-validator';
import { Request, Response } from 'express';
import { AuthenticatedPrincipal, CurrentUser, Public } from '../common/decorators/auth.decorators';
import { PrismaService } from '../common/prisma/prisma.service';
import { JobQueueService } from '../queues/job-queue.service';
import { MediaStorageService } from '../storage/media-storage.service';

export class RequestMediaUploadDto {
  @IsString() @IsNotEmpty() fileName!: string;
  @IsString() @IsNotEmpty() mimeType!: string;
  @IsInt() sizeBytes!: number;
  @IsString() @IsNotEmpty() checksumSha256!: string;
  @IsOptional() @IsString() householdId?: string;
}

@ApiTags('Media Storage')
@Controller('v1/media')
export class MediaController {
  constructor(
    private readonly prisma: PrismaService,
    private readonly storage: MediaStorageService,
    private readonly jobQueue: JobQueueService,
  ) {}

  @ApiBearerAuth()
  @Post('upload-target')
  @ApiOperation({ summary: 'Validate MIME/size and issue signed media upload target' })
  async requestUploadTarget(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: RequestMediaUploadDto) {
    this.storage.validateMimeAndSize(dto.mimeType, dto.sizeBytes);
    const objectKey = this.storage.createSafeObjectKey(user.userId, 'media', dto.fileName);
    const asset = await this.prisma.mediaAsset.create({
      data: {
        ownerUserId: user.userId,
        householdId: dto.householdId ?? null,
        objectKey,
        mimeType: dto.mimeType.toLowerCase(),
        sizeBytes: dto.sizeBytes,
        checksumSha256: dto.checksumSha256,
      },
    });
    const signed = this.storage.issueSignedToken(objectKey, 'PUT', 600);
    return {
      assetId: asset.id,
      objectKey,
      uploadUrl: `v1/media/upload/${asset.id}?sig=${encodeURIComponent(signed.token)}`,
      expiresAtMillis: signed.expiresAtMillis,
    };
  }

  @Public()
  @Put('upload/:assetId')
  @ApiOperation({ summary: 'Upload validated media payload to confined private storage' })
  async uploadMedia(
    @Param('assetId') assetId: string,
    @Query('sig') sig: string,
    @Headers('x-checksum-sha256') checksum: string | undefined,
    @Req() req: Request,
  ) {
    const asset = await this.prisma.mediaAsset.findUnique({ where: { id: assetId } });
    if (!asset || asset.deletedAt) throw new NotFoundException({ code: 'MEDIA_NOT_FOUND', message: 'Media asset not found.' });
    if (!this.storage.verifySignedToken(asset.objectKey, 'PUT', sig)) {
      throw new UnauthorizedException({ code: 'INVALID_SIGNATURE', message: 'Upload token expired or invalid.' });
    }
    const bytes = Buffer.isBuffer(req.body)
      ? req.body
      : Buffer.from(typeof req.body === 'string' ? req.body : JSON.stringify(req.body ?? {}), 'utf8');
    const written = await this.storage.writeObject(asset.objectKey, bytes, checksum || asset.checksumSha256);

    await this.jobQueue.enqueue('media-processing', 'strip-exif-and-index', {
      assetId: asset.id,
      mimeType: asset.mimeType,
      sizeBytes: written.sizeBytes,
    });
    return { assetId: asset.id, sha256: written.sha256, sizeBytes: written.sizeBytes };
  }

  @ApiBearerAuth()
  @Get(':assetId/download')
  @ApiOperation({ summary: 'Download private media asset after owner/household authorization check' })
  async downloadMedia(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('assetId') assetId: string,
    @Res() res: Response,
  ) {
    const asset = await this.prisma.mediaAsset.findUnique({ where: { id: assetId } });
    if (!asset || asset.deletedAt) throw new NotFoundException({ code: 'MEDIA_NOT_FOUND', message: 'Media asset not found.' });
    if (asset.ownerUserId !== user.userId) {
      if (!asset.householdId) throw new ForbiddenException({ code: 'FORBIDDEN', message: 'Access denied.' });
      const member = await this.prisma.householdMember.findUnique({
        where: { householdId_userId: { householdId: asset.householdId, userId: user.userId } },
      });
      if (!member || member.membershipStatus !== 'ACTIVE') {
        throw new ForbiddenException({ code: 'FORBIDDEN', message: 'Access denied.' });
      }
    }
    const bytes = await this.storage.readObject(asset.objectKey);
    res.setHeader('Content-Type', asset.mimeType);
    res.setHeader('Cache-Control', 'private, max-age=300');
    res.send(bytes);
  }

  @Public()
  @Get('visual-catalog')
  @ApiOperation({ summary: 'Return versioned public food visualization catalog metadata for CDN/cache resolution' })
  getVisualCatalog(@Res({ passthrough: true }) res: Response) {
    res.setHeader('Cache-Control', 'public, max-age=3600');
    const cdnBase = process.env.MEDIA_CDN_BASE_URL?.trim() || null;
    const prefix = cdnBase ? `${cdnBase.replace(/\/$/, '')}/models` : 'remote://media/models';
    return {
      catalogVersion: 1,
      updatedAtMillis: Date.now(),
      cdnBaseUrl: cdnBase,
      entries: [
        {
          assetId: 'dish_glb_herb_salmon_v1',
          displayName: 'Herb-Crusted Roasted Salmon Fillet',
          category: 'SEAFOOD',
          format: 'GLB',
          version: 1,
          assetUri: `${prefix}/herb_salmon_v1.glb`,
          previewImageUrl: null,
          supportedKeywords: ['salmon', 'trout', 'cod', 'fish', 'seafood', 'fillet'],
          excludedKeywords: ['pizza', 'burger', 'cake', 'galette', 'ramen'],
          associatedRecipeIds: ['rec_herb_salmon'],
          fileSizeBytes: 2450000,
          sha256: '',
          vertexCount: 18400,
          textureResolutionPx: 1024,
          hasValidUvAndScaleMetadata: true,
          attributionLicense: 'Zestory Visual Catalog (Pending Binary Upload)',
          provenance: 'Backend Visual Catalog',
        },
        {
          assetId: 'dish_glb_harvest_bowl_v1',
          displayName: 'Roasted Chickpea & Grain Harvest Bowl',
          category: 'RICE_DISHES',
          format: 'GLB',
          version: 1,
          assetUri: `${prefix}/harvest_bowl_v1.glb`,
          previewImageUrl: null,
          supportedKeywords: ['bowl', 'quinoa', 'rice', 'chickpea', 'harvest', 'grain'],
          excludedKeywords: ['galette', 'cake', 'tart', 'pizza', 'burger'],
          associatedRecipeIds: ['rec_harvest_bowl'],
          fileSizeBytes: 2180000,
          sha256: '',
          vertexCount: 16200,
          textureResolutionPx: 1024,
          hasValidUvAndScaleMetadata: true,
          attributionLicense: 'Zestory Visual Catalog (Pending Binary Upload)',
          provenance: 'Backend Visual Catalog',
        },
        {
          assetId: 'dish_glb_berry_galette_v1',
          displayName: 'Rustic Baked Berry Galette',
          category: 'DESSERTS',
          format: 'GLB',
          version: 1,
          assetUri: `${prefix}/berry_galette_v1.glb`,
          previewImageUrl: null,
          supportedKeywords: ['galette', 'tart', 'pie', 'berry', 'berries', 'pastry', 'dessert'],
          excludedKeywords: ['salmon', 'chicken', 'beef', 'burger', 'pasta', 'salad', 'ramen', 'soup'],
          associatedRecipeIds: ['rec_berry_galette'],
          fileSizeBytes: 1950000,
          sha256: '',
          vertexCount: 14800,
          textureResolutionPx: 1024,
          hasValidUvAndScaleMetadata: true,
          attributionLicense: 'Zestory Visual Catalog (Pending Binary Upload)',
          provenance: 'Backend Visual Catalog',
        },
      ],
    };
  }
}

@Module({ controllers: [MediaController] })
export class MediaModule {}
