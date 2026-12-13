import {
  BadRequestException,
  Body,
  Controller,
  ForbiddenException,
  Get,
  Module,
  NotFoundException,
  Param,
  Post,
  Query,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { Type } from 'class-transformer';
import { IsArray, IsInt, IsNotEmpty, IsNumber, IsOptional, IsString, Max, Min, ValidateNested } from 'class-validator';
import { randomUUID } from 'crypto';
import { AuthenticatedPrincipal, CurrentUser } from '../common/decorators/auth.decorators';
import { hasHouseholdPermission } from '../common/guards/household-rbac.guard';
import { PrismaService } from '../common/prisma/prisma.service';
import { JobQueueService } from '../queues/job-queue.service';

export class SyncChangeDto {
  @IsString() @IsNotEmpty() operationId!: string;
  @IsString() @IsNotEmpty() domain!: string;
  @IsString() @IsNotEmpty() entityId!: string;
  @IsString() @IsNotEmpty() operationType!: string;
  @IsNumber() version!: number;
  @IsNumber() updatedAtMillis!: number;
  @IsString() deviceId!: string;
  @IsString() payloadDigest!: string;
  @IsOptional() @IsString() workspaceId?: string | null;
}

export class DeletionTombstoneDto {
  @IsString() @IsNotEmpty() tombstoneId!: string;
  @IsString() @IsNotEmpty() domain!: string;
  @IsString() @IsNotEmpty() entityId!: string;
  @IsOptional() @IsString() workspaceId?: string | null;
  @IsString() deletedByUserId!: string;
  @IsNumber() deletedAtMillis!: number;
  @IsNumber() retentionUntilMillis!: number;
}

export class SyncPushBatchDto {
  @IsString() @IsNotEmpty() idempotencyKey!: string;
  @IsString() @IsNotEmpty() deviceId!: string;
  @IsOptional() @IsString() workspaceId?: string | null;
  @IsArray() @ValidateNested({ each: true }) @Type(() => SyncChangeDto) changes!: SyncChangeDto[];
  @IsArray() @ValidateNested({ each: true }) @Type(() => DeletionTombstoneDto) tombstones!: DeletionTombstoneDto[];
}

export class ResolveConflictDto {
  @IsString() @IsNotEmpty() policy!: string;
}

@ApiTags('Cloud Sync')
@ApiBearerAuth()
@Controller('v1/sync')
export class SyncController {
  constructor(
    private readonly prisma: PrismaService,
    private readonly jobQueue: JobQueueService,
  ) {}

  @Post('push')
  @ApiOperation({ summary: 'Push idempotent batch of local changes and tombstones with conflict detection' })
  async pushBatch(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: SyncPushBatchDto) {
    if (dto.workspaceId) {
      const member = await this.prisma.householdMember.findUnique({
        where: { householdId_userId: { householdId: dto.workspaceId, userId: user.userId } },
      });
      if (!member || member.membershipStatus !== 'ACTIVE') {
        throw new ForbiddenException({ code: 'WORKSPACE_ACCESS_DENIED', message: 'Not a member of this workspace.' });
      }
    }

    const acceptedOperationIds: string[] = [];
    const acceptedTombstoneIds: string[] = [];
    const conflicts: Array<Record<string, unknown>> = [];
    let maxSeq = 0;

    for (const change of dto.changes) {
      const existingOp = await this.prisma.syncChangeLog.findUnique({
        where: { operationId: change.operationId },
      });
      if (existingOp) {
        acceptedOperationIds.push(change.operationId);
        maxSeq = Math.max(maxSeq, existingOp.serverSeq);
        continue;
      }

      const latestForEntity = await this.prisma.syncChangeLog.findFirst({
        where: {
          userId: user.userId,
          domain: change.domain,
          entityId: change.entityId,
          householdId: dto.workspaceId ?? null,
        },
        orderBy: { entityVersion: 'desc' },
      });

      if (
        latestForEntity &&
        latestForEntity.entityVersion >= change.version &&
        latestForEntity.payloadDigest !== change.payloadDigest
      ) {
        const conflict = await this.prisma.syncConflict.create({
          data: {
            id: `conf_${randomUUID().slice(0, 10)}`,
            userId: user.userId,
            householdId: dto.workspaceId ?? null,
            domain: change.domain,
            entityId: change.entityId,
            entityTitle: `${change.domain}:${change.entityId}`,
            localVersion: change.version,
            remoteVersion: latestForEntity.entityVersion,
            localModifiedAt: new Date(change.updatedAtMillis),
            remoteModifiedAt: latestForEntity.createdAt,
            sourceSummary: `Concurrent edit on device ${dto.deviceId}`,
            localSummary: `v${change.version} (${change.payloadDigest})`,
            remoteSummary: `v${latestForEntity.entityVersion} (${latestForEntity.payloadDigest})`,
          },
        });
        conflicts.push({
          id: conflict.id,
          domain: conflict.domain,
          entityId: conflict.entityId,
          entityTitle: conflict.entityTitle,
          localVersion: conflict.localVersion,
          remoteVersion: conflict.remoteVersion,
          localModifiedAtMillis: conflict.localModifiedAt.getTime(),
          remoteModifiedAtMillis: conflict.remoteModifiedAt.getTime(),
          sourceSummary: conflict.sourceSummary,
          localSummary: conflict.localSummary,
          remoteSummary: conflict.remoteSummary,
          isResolved: conflict.isResolved,
          appliedPolicy: null,
          resolvedAtMillis: null,
          workspaceId: conflict.householdId,
        });
        continue;
      }

      const saved = await this.prisma.syncChangeLog.create({
        data: {
          operationId: change.operationId,
          userId: user.userId,
          householdId: dto.workspaceId ?? null,
          domain: change.domain,
          entityId: change.entityId,
          operationType: change.operationType,
          entityVersion: change.version,
          deviceId: change.deviceId,
          payloadDigest: change.payloadDigest,
          payloadJson: change as any,
          idempotencyKey: dto.idempotencyKey,
        },
      });
      acceptedOperationIds.push(change.operationId);
      maxSeq = Math.max(maxSeq, saved.serverSeq);
    }

    for (const tomb of dto.tombstones) {
      await this.prisma.deletionTombstone.upsert({
        where: { tombstoneId: tomb.tombstoneId },
        update: {},
        create: {
          tombstoneId: tomb.tombstoneId,
          userId: user.userId,
          householdId: dto.workspaceId ?? null,
          domain: tomb.domain,
          entityId: tomb.entityId,
          deletedByUser: tomb.deletedByUserId,
          deletedAt: new Date(tomb.deletedAtMillis),
          retentionUntil: new Date(tomb.retentionUntilMillis),
        },
      });
      acceptedTombstoneIds.push(tomb.tombstoneId);
    }

    if (acceptedTombstoneIds.length > 0) {
      await this.jobQueue.enqueue('sync-cleanup', 'prune-expired-tombstones', {
        userId: user.userId,
        count: acceptedTombstoneIds.length,
      });
    }

    return {
      acceptedOperationIds,
      acceptedTombstoneIds,
      serverTimestampMillis: Date.now(),
      conflicts,
      nextCursorToken: maxSeq > 0 ? String(maxSeq) : null,
    };
  }

  @Get('pull')
  @ApiOperation({ summary: 'Pull cursor-paginated delta changes and tombstones for a sync domain' })
  async pullDelta(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Query('domain') domain: string,
    @Query('workspaceId') workspaceId?: string,
    @Query('cursor') cursor?: string,
    @Query('limit') limitRaw?: string,
  ) {
    if (!domain) throw new BadRequestException({ code: 'DOMAIN_REQUIRED', message: 'domain query parameter required.' });
    const limit = Math.min(Math.max(Number(limitRaw ?? 50) || 50, 1), 200);
    const cursorSeq = Number(cursor ?? 0) || 0;

    if (workspaceId) {
      const member = await this.prisma.householdMember.findUnique({
        where: { householdId_userId: { householdId: workspaceId, userId: user.userId } },
      });
      if (!member || member.membershipStatus !== 'ACTIVE') {
        throw new ForbiddenException({ code: 'WORKSPACE_ACCESS_DENIED', message: 'Not a member of this workspace.' });
      }
    }

    const rows = await this.prisma.syncChangeLog.findMany({
      where: {
        domain,
        serverSeq: { gt: cursorSeq },
        ...(workspaceId ? { householdId: workspaceId } : { userId: user.userId, householdId: null }),
      },
      orderBy: { serverSeq: 'asc' },
      take: limit + 1,
    });

    const hasMore = rows.length > limit;
    const page = hasMore ? rows.slice(0, limit) : rows;
    const nextCursorToken = page.length > 0 ? String(page[page.length - 1].serverSeq) : cursor ?? null;

    const tombstones = await this.prisma.deletionTombstone.findMany({
      where: {
        domain,
        ...(workspaceId ? { householdId: workspaceId } : { userId: user.userId, householdId: null }),
      },
      take: limit,
    });

    const conflicts = await this.prisma.syncConflict.findMany({
      where: {
        domain,
        isResolved: false,
        ...(workspaceId ? { householdId: workspaceId } : { userId: user.userId }),
      },
    });

    return {
      domain,
      nextCursorToken,
      hasMore,
      changedEntitiesJson: page.map((r) => JSON.stringify(r.payloadJson)),
      tombstones: tombstones.map((t) => ({
        tombstoneId: t.tombstoneId,
        domain: t.domain,
        entityId: t.entityId,
        workspaceId: t.householdId,
        deletedByUserId: t.deletedByUser,
        deletedAtMillis: t.deletedAt.getTime(),
        syncedAtMillis: t.deletedAt.getTime(),
        retentionUntilMillis: t.retentionUntil.getTime(),
        canRestore: t.canRestore,
      })),
      conflicts: conflicts.map((c) => ({
        id: c.id,
        domain: c.domain,
        entityId: c.entityId,
        entityTitle: c.entityTitle,
        localVersion: c.localVersion,
        remoteVersion: c.remoteVersion,
        localModifiedAtMillis: c.localModifiedAt.getTime(),
        remoteModifiedAtMillis: c.remoteModifiedAt.getTime(),
        sourceSummary: c.sourceSummary,
        localSummary: c.localSummary,
        remoteSummary: c.remoteSummary,
        isResolved: c.isResolved,
        appliedPolicy: c.appliedPolicy,
        resolvedAtMillis: c.resolvedAt?.getTime() ?? null,
        workspaceId: c.householdId,
      })),
      serverTimestampMillis: Date.now(),
    };
  }

  @Post('conflicts/:conflictId/resolve')
  @ApiOperation({ summary: 'Resolve a sync conflict with explicit resolution policy' })
  async resolveConflict(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('conflictId') conflictId: string,
    @Body() dto: ResolveConflictDto,
  ) {
    const conflict = await this.prisma.syncConflict.findUnique({ where: { id: conflictId } });
    if (!conflict) throw new NotFoundException({ code: 'CONFLICT_NOT_FOUND', message: 'Conflict record not found.' });
    if (conflict.householdId) {
      const member = await this.prisma.householdMember.findUnique({
        where: { householdId_userId: { householdId: conflict.householdId, userId: user.userId } },
      });
      if (
        !member ||
        member.membershipStatus !== 'ACTIVE' ||
        !hasHouseholdPermission(member.role, member.grantedPermissions, member.revokedPermissions, 'CONFLICT_RESOLVE')
      ) {
        throw new ForbiddenException({
          code: 'HOUSEHOLD_PERMISSION_DENIED',
          message: 'Active household membership with conflict resolution permission is required.',
        });
      }
    } else if (conflict.userId !== user.userId) {
      throw new ForbiddenException({ code: 'FORBIDDEN', message: 'Access denied.' });
    }
    await this.prisma.syncConflict.update({
      where: { id: conflictId },
      data: { isResolved: true, appliedPolicy: dto.policy, resolvedAt: new Date() },
    });
    return true;
  }
}

@Module({ controllers: [SyncController] })
export class SyncModule {}
