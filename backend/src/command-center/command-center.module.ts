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
import { IsBoolean, IsNotEmpty, IsOptional, IsString } from 'class-validator';
import { AuthenticatedPrincipal, CurrentUser } from '../common/decorators/auth.decorators';
import { PrismaService } from '../common/prisma/prisma.service';
import { JobQueueService } from '../queues/job-queue.service';

export class CommandPlanRequestDto {
  @IsString() @IsNotEmpty() commandText!: string;
}

export class ExecuteWorkflowDto {
  @IsBoolean() userConfirmed!: boolean;
}

export class RegisterDeviceTokenDto {
  @IsString() @IsNotEmpty() deviceId!: string;
  @IsString() @IsNotEmpty() token!: string;
  @IsOptional() @IsString() platform?: string;
}

export class DispatchNotificationDto {
  @IsString() @IsNotEmpty() category!: string;
  @IsString() @IsNotEmpty() title!: string;
  @IsString() @IsNotEmpty() body!: string;
}

@ApiTags('Search, Command Center & Notifications')
@ApiBearerAuth()
@Controller('v1')
export class CommandCenterController {
  constructor(
    private readonly prisma: PrismaService,
    private readonly jobQueue: JobQueueService,
  ) {}

  @Get('search')
  @ApiOperation({ summary: 'Unified PostgreSQL search across user inventory, recipes, and shopping lists' })
  async search(@CurrentUser() user: AuthenticatedPrincipal, @Query('q') q: string) {
    const term = (q ?? '').trim();
    if (!term) return { inventory: [], recipes: [], shoppingLists: [] };

    const [inventory, recipes, shoppingLists] = await Promise.all([
      this.prisma.inventoryItem.findMany({
        where: {
          ownerUserId: user.userId,
          deletedAt: null,
          displayName: { contains: term, mode: 'insensitive' },
        },
        take: 15,
      }),
      this.prisma.recipe.findMany({
        where: {
          ownerUserId: user.userId,
          deletedAt: null,
          title: { contains: term, mode: 'insensitive' },
        },
        take: 15,
      }),
      this.prisma.shoppingList.findMany({
        where: {
          ownerUserId: user.userId,
          deletedAt: null,
          name: { contains: term, mode: 'insensitive' },
        },
        take: 10,
      }),
    ]);

    return { query: term, inventory, recipes, shoppingLists };
  }

  @Post('commands/plan')
  @ApiOperation({ summary: 'Plan a deterministic natural-language kitchen workflow with confirmation gates' })
  async planCommand(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: CommandPlanRequestDto) {
    const lower = dto.commandText.trim().toLowerCase();
    let intent = 'UNKNOWN_FALLBACK';
    let isStateChanging = false;

    if (lower.includes('expir') || lower.includes('soon')) {
      intent = 'INVENTORY_PRIORITY';
    } else if (lower.includes('shopping') || lower.includes('missing')) {
      intent = 'ADD_MISSING_TO_SHOPPING_LIST';
      isStateChanging = true;
    } else if (lower.includes('plan') || lower.includes('week')) {
      intent = 'MEAL_PLAN_SUGGESTION';
      isStateChanging = true;
    } else if (lower.includes('cook') || lower.includes('recipe')) {
      intent = 'FIND_RECIPES_BY_INGREDIENTS';
    }

    const plan = {
      intent,
      requiresConfirmation: isStateChanging,
      summary: `Prepared action plan for intent ${intent}`,
      proposedActions: [
        {
          actionId: 'act_primary',
          description: dto.commandText.trim(),
          isStateChanging,
        },
      ],
    };

    const rec = await this.prisma.workflowExecutionRecord.create({
      data: {
        userId: user.userId,
        intent,
        commandText: dto.commandText.trim(),
        planJson: plan as any,
        status: 'PLANNED',
      },
    });
    return { workflowId: rec.id, ...plan };
  }

  @Post('commands/:workflowId/execute')
  @ApiOperation({ summary: 'Execute a planned kitchen workflow after explicit user confirmation' })
  async executeWorkflow(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('workflowId') workflowId: string,
    @Body() dto: ExecuteWorkflowDto,
  ) {
    const rec = await this.prisma.workflowExecutionRecord.findUnique({ where: { id: workflowId } });
    if (!rec) throw new NotFoundException({ code: 'WORKFLOW_NOT_FOUND', message: 'Workflow plan not found.' });
    if (rec.userId !== user.userId) {
      throw new ForbiddenException({ code: 'FORBIDDEN', message: 'Access denied.' });
    }
    const plan = rec.planJson as Record<string, unknown>;
    if (plan.requiresConfirmation && !dto.userConfirmed) {
      throw new BadRequestException({
        code: 'CONFIRMATION_REQUIRED',
        message: 'State-changing workflows require explicit user confirmation.',
      });
    }
    return this.prisma.workflowExecutionRecord.update({
      where: { id: workflowId },
      data: { status: 'EXECUTED', executedAt: new Date() },
    });
  }

  @Post('notifications/device-token')
  @ApiOperation({ summary: 'Register push notification token for a user device' })
  registerToken(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: RegisterDeviceTokenDto) {
    return this.prisma.notificationDeviceToken.upsert({
      where: { userId_deviceId: { userId: user.userId, deviceId: dto.deviceId } },
      update: { token: dto.token, platform: dto.platform ?? 'ANDROID_FCM', isActive: true },
      create: {
        userId: user.userId,
        deviceId: dto.deviceId,
        token: dto.token,
        platform: dto.platform ?? 'ANDROID_FCM',
      },
    });
  }

  @Post('notifications/dispatch')
  @ApiOperation({ summary: 'Queue notification respecting explicit PUSH_NOTIFICATIONS user consent' })
  async dispatchNotification(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: DispatchNotificationDto) {
    const consent = await this.prisma.consentRecord.findUnique({
      where: { userId_consentType: { userId: user.userId, consentType: 'PUSH_NOTIFICATIONS' } },
    });
    if (!consent || !consent.granted) {
      return this.prisma.notificationDispatch.create({
        data: {
          userId: user.userId,
          category: dto.category,
          title: dto.title,
          body: dto.body,
          status: 'SKIPPED_NO_CONSENT',
        },
      });
    }
    const job = await this.jobQueue.enqueue('notifications', 'push-notification', {
      userId: user.userId,
      category: dto.category,
      title: dto.title,
    });
    return this.prisma.notificationDispatch.create({
      data: {
        userId: user.userId,
        category: dto.category,
        title: dto.title,
        body: dto.body,
        status: 'QUEUED',
        jobId: job.jobId,
      },
    });
  }
}

@Module({ controllers: [CommandCenterController] })
export class CommandCenterModule {}
