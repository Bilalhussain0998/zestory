import {
  BadRequestException,
  Body,
  Controller,
  Delete,
  ForbiddenException,
  Get,
  Module,
  NotFoundException,
  Param,
  Patch,
  Post,
  Req,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { HouseholdRole } from '@prisma/client';
import { IsArray, IsBoolean, IsEnum, IsInt, IsNotEmpty, IsOptional, IsString, Max, Min } from 'class-validator';
import { randomBytes } from 'crypto';
import { AuthenticatedPrincipal, CurrentUser } from '../common/decorators/auth.decorators';
import {
  HouseholdRbacGuard,
  RequireHouseholdPermission,
} from '../common/guards/household-rbac.guard';
import { RequestWithContext } from '../common/middleware/correlation-id.middleware';
import { PrismaService } from '../common/prisma/prisma.service';
import { JobQueueService } from '../queues/job-queue.service';

export class CreateHouseholdDto {
  @IsString() @IsNotEmpty() name!: string;
  @IsOptional() @IsString() description?: string;
  @IsOptional() @IsInt() @Min(1) @Max(24) defaultServings?: number;
}

export class CreateInvitationDto {
  @IsOptional() @IsString() targetEmail?: string;
  @IsEnum(HouseholdRole) assignedRole!: HouseholdRole;
}

export class AcceptInvitationDto {
  @IsString() @IsNotEmpty() inviteCode!: string;
}

export class UpdateMemberRoleDto {
  @IsEnum(HouseholdRole) role!: HouseholdRole;
  @IsOptional() @IsArray() @IsString({ each: true }) grantedPermissions?: string[];
  @IsOptional() @IsArray() @IsString({ each: true }) revokedPermissions?: string[];
}

export class HouseholdSyncOpDto {
  @IsArray() operations!: Array<{
    operationKey: string;
    resourceType: string;
    resourceId: string;
    summary: string;
  }>;
}

@ApiTags('Households')
@ApiBearerAuth()
@UseGuards(HouseholdRbacGuard)
@Controller('v1/households')
export class HouseholdsController {
  constructor(
    private readonly prisma: PrismaService,
    private readonly jobQueue: JobQueueService,
  ) {}

  @Post()
  @ApiOperation({ summary: 'Create a collaborative household' })
  async createHousehold(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: CreateHouseholdDto) {
    const dbUser = await this.prisma.user.findUnique({ where: { id: user.userId } });
    return this.prisma.household.create({
      data: {
        name: dto.name.trim(),
        description: dto.description?.trim() ?? '',
        ownerUserId: user.userId,
        defaultServings: dto.defaultServings ?? 4,
        members: {
          create: {
            userId: user.userId,
            displayName: dbUser?.displayName ?? 'Owner',
            role: HouseholdRole.OWNER,
            membershipStatus: 'ACTIVE',
          },
        },
        activities: {
          create: {
            actorUserId: user.userId,
            actorName: dbUser?.displayName ?? 'Owner',
            category: 'HOUSEHOLD_CREATED',
            title: 'Household Created',
            summary: `Created household "${dto.name.trim()}"`,
          },
        },
      },
      include: { members: true },
    });
  }

  @Get()
  @ApiOperation({ summary: 'List households where caller is an active member' })
  async listMyHouseholds(@CurrentUser() user: AuthenticatedPrincipal) {
    return this.prisma.household.findMany({
      where: {
        deletedAt: null,
        members: { some: { userId: user.userId, membershipStatus: 'ACTIVE' } },
      },
      include: { members: true },
      orderBy: { updatedAt: 'desc' },
    });
  }

  @Get(':householdId')
  @RequireHouseholdPermission('HOUSEHOLD_VIEW')
  @ApiOperation({ summary: 'Get household details (member-isolated)' })
  async getHousehold(@Param('householdId') householdId: string) {
    const hh = await this.prisma.household.findFirst({
      where: { id: householdId, deletedAt: null },
      include: { members: true, invitations: { where: { status: 'PENDING' } } },
    });
    if (!hh) throw new NotFoundException({ code: 'HOUSEHOLD_NOT_FOUND', message: 'Household not found.' });
    return hh;
  }

  @Post(':householdId/invitations')
  @RequireHouseholdPermission('MEMBERS_MANAGE')
  @ApiOperation({ summary: 'Create household invitation with invite code' })
  async createInvitation(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('householdId') householdId: string,
    @Body() dto: CreateInvitationDto,
    @Req() req: RequestWithContext,
  ) {
    if (dto.assignedRole === HouseholdRole.OWNER) {
      throw new BadRequestException({ code: 'INVALID_INVITE_ROLE', message: 'Cannot invite directly as OWNER.' });
    }
    const inviteCode = randomBytes(4).toString('hex').toUpperCase();
    const inv = await this.prisma.householdInvitation.create({
      data: {
        householdId,
        invitedByUserId: user.userId,
        targetEmail: dto.targetEmail?.trim().toLowerCase() ?? null,
        inviteCode,
        assignedRole: dto.assignedRole,
        expiresAt: new Date(Date.now() + 7 * 24 * 3600 * 1000),
      },
    });
    if (inv.targetEmail) {
      await this.jobQueue.enqueue('email-dispatch', 'household-invitation', {
        invitationId: inv.id,
        householdId,
        targetEmail: inv.targetEmail,
        correlationId: req.correlationId,
      });
    }
    return inv;
  }

  @Post('invitations/accept')
  @ApiOperation({ summary: 'Join household via invite code' })
  async acceptInvitation(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: AcceptInvitationDto) {
    const inv = await this.prisma.householdInvitation.findUnique({
      where: { inviteCode: dto.inviteCode.trim().toUpperCase() },
    });
    if (!inv || inv.status !== 'PENDING' || inv.expiresAt.getTime() < Date.now()) {
      throw new BadRequestException({ code: 'INVALID_INVITATION', message: 'Invitation invalid or expired.' });
    }
    const dbUser = await this.prisma.user.findUnique({ where: { id: user.userId } });
    return this.prisma.$transaction(async (tx) => {
      const member = await tx.householdMember.upsert({
        where: { householdId_userId: { householdId: inv.householdId, userId: user.userId } },
        update: { membershipStatus: 'ACTIVE', role: inv.assignedRole },
        create: {
          householdId: inv.householdId,
          userId: user.userId,
          displayName: dbUser?.displayName ?? 'Member',
          role: inv.assignedRole,
        },
      });
      await tx.householdInvitation.update({
        where: { id: inv.id },
        data: { status: 'ACCEPTED', acceptedByUserId: user.userId },
      });
      return member;
    });
  }

  @Patch(':householdId/members/:memberId')
  @RequireHouseholdPermission('MEMBERS_MANAGE')
  @ApiOperation({ summary: 'Update household member role and permission overrides' })
  async updateMemberRole(
    @Param('householdId') householdId: string,
    @Param('memberId') memberId: string,
    @Body() dto: UpdateMemberRoleDto,
  ) {
    const member = await this.prisma.householdMember.findFirst({ where: { id: memberId, householdId } });
    if (!member) throw new NotFoundException({ code: 'MEMBER_NOT_FOUND', message: 'Member not found.' });
    if (member.role === HouseholdRole.OWNER && dto.role !== HouseholdRole.OWNER) {
      throw new ForbiddenException({ code: 'OWNER_IMMUTABLE', message: 'Use ownership transfer before demoting owner.' });
    }
    return this.prisma.householdMember.update({
      where: { id: member.id },
      data: {
        role: dto.role,
        grantedPermissions: dto.grantedPermissions ?? member.grantedPermissions,
        revokedPermissions: dto.revokedPermissions ?? member.revokedPermissions,
      },
    });
  }

  @Delete(':householdId/members/:memberId')
  @RequireHouseholdPermission('MEMBERS_MANAGE')
  @ApiOperation({ summary: 'Remove a member from a household' })
  async removeMember(@Param('householdId') householdId: string, @Param('memberId') memberId: string) {
    const member = await this.prisma.householdMember.findFirst({ where: { id: memberId, householdId } });
    if (!member) throw new NotFoundException({ code: 'MEMBER_NOT_FOUND', message: 'Member not found.' });
    if (member.role === HouseholdRole.OWNER) {
      throw new ForbiddenException({ code: 'OWNER_REMOVAL_BLOCKED', message: 'Transfer ownership first.' });
    }
    return this.prisma.householdMember.update({
      where: { id: member.id },
      data: { membershipStatus: 'REMOVED' },
    });
  }

  @Post(':householdId/sync')
  @RequireHouseholdPermission('HOUSEHOLD_VIEW')
  @ApiOperation({ summary: 'Push household collaboration outbox operations idempotently' })
  async syncOperations(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('householdId') householdId: string,
    @Body() dto: HouseholdSyncOpDto,
  ) {
    const dbUser = await this.prisma.user.findUnique({ where: { id: user.userId } });
    let appliedCount = 0;
    let skippedDuplicateCount = 0;
    await this.prisma.$transaction(async (tx) => {
      for (const op of dto.operations) {
        const dedupId = `hh_op:${householdId}:${op.operationKey}`;
        const existingOp = await tx.syncChangeLog.findUnique({ where: { operationId: dedupId } });
        if (existingOp) {
          skippedDuplicateCount += 1;
          continue;
        }
        await tx.syncChangeLog.create({
          data: {
            operationId: dedupId,
            userId: user.userId,
            householdId,
            domain: 'HOUSEHOLD',
            entityId: op.resourceId,
            operationType: 'UPSERT',
            entityVersion: 1,
            deviceId: 'client',
            payloadDigest: op.operationKey,
            payloadJson: { resourceType: op.resourceType, summary: op.summary } as any,
            idempotencyKey: op.operationKey,
          },
        });
        await tx.householdActivity.create({
          data: {
            householdId,
            actorUserId: user.userId,
            actorName: dbUser?.displayName ?? 'Member',
            category: op.resourceType,
            title: 'Synced Change',
            summary: op.summary,
            targetResourceId: op.resourceId,
            targetResourceType: op.resourceType,
          },
        });
        appliedCount += 1;
      }
    });
    return {
      isBackendConfigured: true,
      syncedCount: appliedCount + skippedDuplicateCount,
      failedCount: 0,
      message: `Synced ${appliedCount} new household operation(s) (${skippedDuplicateCount} idempotent replay(s) deduplicated).`,
    };
  }
}

@Module({ controllers: [HouseholdsController] })
export class HouseholdsModule {}
