import { Body, Controller, Get, Module, NotFoundException, Param, Post } from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { Type } from 'class-transformer';
import { IsArray, IsBoolean, IsNotEmpty, IsObject, IsOptional, IsString, ValidateNested } from 'class-validator';
import { randomUUID } from 'crypto';
import { AuthenticatedPrincipal, CurrentUser } from '../common/decorators/auth.decorators';
import { PrismaService } from '../common/prisma/prisma.service';
import { JobQueueService } from '../queues/job-queue.service';

export class GuestMigrationEntityItemDto {
  @IsString() @IsNotEmpty() domain!: string;
  @IsString() @IsNotEmpty() entityId!: string;
  @IsString() @IsNotEmpty() label!: string;
  @IsOptional() @IsString() canonicalKey?: string;
  @IsObject() payload!: Record<string, unknown>;
}

export class PreviewGuestMigrationDto {
  @IsArray()
  @ValidateNested({ each: true })
  @Type(() => GuestMigrationEntityItemDto)
  items!: GuestMigrationEntityItemDto[];
}

export class ExecuteGuestMigrationDto {
  @IsString() @IsNotEmpty() idempotencyKey!: string;
  @IsArray()
  @ValidateNested({ each: true })
  @Type(() => GuestMigrationEntityItemDto)
  items!: GuestMigrationEntityItemDto[];
  @IsOptional() @IsBoolean() preserveAmbiguousDuplicates?: boolean;
}

@ApiTags('Guest Migration')
@ApiBearerAuth()
@Controller('v1/migrations/guest')
export class GuestMigrationController {
  constructor(
    private readonly prisma: PrismaService,
    private readonly jobQueue: JobQueueService,
  ) {}

  @Post('preview')
  @ApiOperation({ summary: 'Preview guest-to-account migration and identify potential duplicates without blind overwrites' })
  async preview(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: PreviewGuestMigrationDto) {
    const existingInventory = await this.prisma.inventoryItem.findMany({
      where: { ownerUserId: user.userId, deletedAt: null },
      select: { id: true, canonicalKey: true },
    });
    const existingIds = new Set(existingInventory.map((i) => i.id));
    const existingKeys = new Set(existingInventory.map((i) => i.canonicalKey));

    const duplicateMatches: Array<{
      domain: string;
      localRecordId: string;
      localTitle: string;
      matchedTargetId: string | null;
      matchReason: string;
      preserveSeparateCopy: boolean;
    }> = [];

    for (const item of dto.items) {
      if (existingIds.has(item.entityId)) {
        duplicateMatches.push({
          domain: item.domain,
          localRecordId: item.entityId,
          localTitle: item.label,
          matchedTargetId: item.entityId,
          matchReason: 'Exact entity ID already exists in account',
          preserveSeparateCopy: false,
        });
      } else if (item.canonicalKey && existingKeys.has(item.canonicalKey)) {
        duplicateMatches.push({
          domain: item.domain,
          localRecordId: item.entityId,
          localTitle: item.label,
          matchedTargetId: null,
          matchReason: `Same canonical key (${item.canonicalKey}); keeping separate copy unless confirmed`,
          preserveSeparateCopy: true,
        });
      }
    }

    return {
      targetUserId: user.userId,
      totalEligible: dto.items.length,
      duplicateMatches,
    };
  }

  @Post('execute')
  @ApiOperation({ summary: 'Idempotently transfer guest entities into the authenticated account' })
  async execute(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: ExecuteGuestMigrationDto) {
    const existingRun = await this.prisma.guestMigrationRun.findUnique({
      where: {
        targetUserId_idempotencyKey: {
          targetUserId: user.userId,
          idempotencyKey: dto.idempotencyKey,
        },
      },
    });
    if (existingRun) {
      return existingRun;
    }

    const migrationId = `mig_${randomUUID().slice(0, 12)}`;
    const [existingInv, existingRecipes, existingLists, existingMeals, existingCols] = await Promise.all([
      this.prisma.inventoryItem.findMany({ where: { ownerUserId: user.userId }, select: { id: true } }),
      this.prisma.recipe.findMany({ where: { ownerUserId: user.userId }, select: { id: true } }),
      this.prisma.shoppingList.findMany({ where: { ownerUserId: user.userId }, select: { id: true } }),
      this.prisma.mealPlanEntry.findMany({ where: { ownerUserId: user.userId }, select: { id: true } }),
      this.prisma.recipeCollection.findMany({ where: { ownerUserId: user.userId }, select: { id: true } }),
    ]);
    const existingIds = new Set<string>([
      ...existingInv.map((r) => r.id),
      ...existingRecipes.map((r) => r.id),
      ...existingLists.map((r) => r.id),
      ...existingMeals.map((r) => r.id),
      ...existingCols.map((r) => r.id),
    ]);

    let processedCount = 0;
    let skippedDuplicates = 0;
    let failedCount = 0;

    await this.prisma.$transaction(async (tx) => {
      for (const item of dto.items) {
        if (existingIds.has(item.entityId)) {
          skippedDuplicates += 1;
          continue;
        }
        const domain = item.domain.toUpperCase();
        if (domain === 'INVENTORY') {
          await tx.inventoryItem.upsert({
            where: { id: item.entityId },
            update: { ownerUserId: user.userId, updatedAt: new Date() },
            create: {
              id: item.entityId,
              ownerUserId: user.userId,
              canonicalKey: item.canonicalKey ?? item.label.toLowerCase(),
              displayName: item.label,
              category: String(item.payload.category ?? 'OTHER'),
              clientOperationId: dto.idempotencyKey,
            },
          });
          processedCount += 1;
        } else if (domain === 'RECIPES' || domain === 'SAVED_RECIPES') {
          await tx.recipe.upsert({
            where: { id: item.entityId },
            update: { ownerUserId: user.userId, updatedAt: new Date() },
            create: {
              id: item.entityId,
              ownerUserId: user.userId,
              title: item.label,
              subtitle: String(item.payload.subtitle ?? ''),
              prepMinutes: Number(item.payload.prepMinutes ?? 10),
              cookMinutes: Number(item.payload.cookMinutes ?? 15),
              defaultServings: Number(item.payload.defaultServings ?? 2),
              ingredientsJson: (item.payload.ingredientsJson ?? []) as any,
              stepsJson: (item.payload.stepsJson ?? []) as any,
              clientOperationId: dto.idempotencyKey,
            },
          });
          processedCount += 1;
        } else if (domain === 'SHOPPING' || domain === 'SHOPPING_LISTS') {
          await tx.shoppingList.upsert({
            where: { id: item.entityId },
            update: { ownerUserId: user.userId, updatedAt: new Date() },
            create: {
              id: item.entityId,
              ownerUserId: user.userId,
              name: item.label,
              clientOperationId: dto.idempotencyKey,
            },
          });
          processedCount += 1;
        } else if (domain === 'MEAL_PLAN' || domain === 'PLANNING') {
          await tx.mealPlanEntry.upsert({
            where: { id: item.entityId },
            update: { ownerUserId: user.userId, updatedAt: new Date() },
            create: {
              id: item.entityId,
              ownerUserId: user.userId,
              localDateKey: String(item.payload.localDateKey ?? new Date().toISOString().slice(0, 10)),
              mealSlot: String(item.payload.mealSlot ?? 'DINNER'),
              customMealTitle: item.label,
              servings: Number(item.payload.servings ?? 2),
            },
          });
          processedCount += 1;
        } else if (domain === 'COLLECTIONS' || domain === 'RECIPE_COLLECTIONS') {
          await tx.recipeCollection.upsert({
            where: { id: item.entityId },
            update: { ownerUserId: user.userId, updatedAt: new Date() },
            create: {
              id: item.entityId,
              ownerUserId: user.userId,
              name: item.label,
              description: String(item.payload.description ?? ''),
            },
          });
          processedCount += 1;
        } else {
          failedCount += 1;
        }
      }

      const verified = failedCount === 0 && processedCount + skippedDuplicates === dto.items.length;
      await tx.guestMigrationRun.create({
        data: {
          migrationId,
          targetUserId: user.userId,
          idempotencyKey: dto.idempotencyKey,
          step: verified ? 'VERIFIED' : 'FAILED',
          totalEligible: dto.items.length,
          processedCount,
          skippedDuplicates,
          failedCount,
          manifestJson: dto.items.map((i) => ({ domain: i.domain, entityId: i.entityId })),
          verifiedAt: verified ? new Date() : null,
        },
      });
    });

    await this.jobQueue.enqueue('guest-migration', 'post-migration-verify', {
      migrationId,
      userId: user.userId,
    }, { idempotencyKey: dto.idempotencyKey });

    return this.prisma.guestMigrationRun.findUnique({ where: { migrationId } });
  }

  @Get(':migrationId')
  @ApiOperation({ summary: 'Inspect guest-to-account migration status' })
  async status(@CurrentUser() user: AuthenticatedPrincipal, @Param('migrationId') migrationId: string) {
    const rec = await this.prisma.guestMigrationRun.findFirst({
      where: { migrationId, targetUserId: user.userId },
    });
    if (!rec) throw new NotFoundException({ code: 'MIGRATION_NOT_FOUND', message: 'Migration run not found.' });
    return rec;
  }
}

@Module({ controllers: [GuestMigrationController] })
export class MigrationsModule {}
