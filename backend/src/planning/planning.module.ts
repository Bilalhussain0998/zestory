import {
  BadRequestException,
  Body,
  Controller,
  ForbiddenException,
  Get,
  Module,
  NotFoundException,
  Param,
  Patch,
  Post,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { IsArray, IsBoolean, IsInt, IsNotEmpty, IsNumber, IsOptional, IsString, Min } from 'class-validator';
import { AuthenticatedPrincipal, CurrentUser } from '../common/decorators/auth.decorators';
import { PrismaService } from '../common/prisma/prisma.service';

export class CreateShoppingListDto {
  @IsString() @IsNotEmpty() name!: string;
  @IsOptional() @IsString() householdId?: string;
  @IsOptional() @IsNumber() budgetLimit?: number;
}

export class AddShoppingItemDto {
  @IsString() @IsNotEmpty() name!: string;
  @IsOptional() @IsString() normalizedKey?: string;
  @IsOptional() @IsNumber() quantity?: number;
  @IsOptional() @IsString() unit?: string;
}

export class ConfirmPurchasesDto {
  @IsArray() @IsString({ each: true }) itemIds!: string[];
  @IsBoolean() confirmedByUser!: boolean;
}

export class CreateMealPlanDto {
  @IsString() @IsNotEmpty() localDateKey!: string;
  @IsString() @IsNotEmpty() mealSlot!: string;
  @IsOptional() @IsString() recipeId?: string;
  @IsOptional() @IsString() customMealTitle?: string;
  @IsOptional() @IsInt() @Min(1) servings?: number;
  @IsOptional() @IsString() householdId?: string;
}

export class StartCookingSessionDto {
  @IsString() @IsNotEmpty() recipeId!: string;
  @IsString() @IsNotEmpty() recipeTitle!: string;
  @IsInt() @Min(1) targetServings!: number;
}

export class UpdateCookingSessionDto {
  @IsOptional() @IsInt() @Min(1) currentStepNumber?: number;
  @IsOptional() @IsString() status?: string;
  @IsOptional() @IsArray() timersJson?: unknown[];
  @IsOptional() @IsArray() completedSteps?: number[];
}

@ApiTags('Shopping, Meal Planning & Cooking')
@ApiBearerAuth()
@Controller('v1/planning')
export class PlanningController {
  constructor(private readonly prisma: PrismaService) {}

  @Get('shopping-lists')
  @ApiOperation({ summary: 'List active shopping lists and items' })
  listShoppingLists(@CurrentUser() user: AuthenticatedPrincipal) {
    return this.prisma.shoppingList.findMany({
      where: { ownerUserId: user.userId, deletedAt: null },
      include: { items: true },
      orderBy: { createdAt: 'asc' },
    });
  }

  private async assertActiveHouseholdMember(householdId: string, userId: string, permission: 'SHOPPING_WRITE' | 'MEAL_PLAN_WRITE') {
    const member = await this.prisma.householdMember.findUnique({
      where: { householdId_userId: { householdId, userId } },
    });
    if (!member || member.membershipStatus !== 'ACTIVE') {
      throw new ForbiddenException({
        code: 'HOUSEHOLD_MEMBERSHIP_DENIED',
        message: `Active household membership required for ${permission}.`,
      });
    }
  }

  @Post('shopping-lists')
  @ApiOperation({ summary: 'Create shopping list' })
  async createShoppingList(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: CreateShoppingListDto) {
    if (dto.householdId) {
      await this.assertActiveHouseholdMember(dto.householdId, user.userId, 'SHOPPING_WRITE');
    }
    return this.prisma.shoppingList.create({
      data: {
        ownerUserId: user.userId,
        householdId: dto.householdId ?? null,
        name: dto.name.trim(),
        budgetLimit: dto.budgetLimit ?? null,
      },
      include: { items: true },
    });
  }

  @Post('shopping-lists/:listId/items')
  @ApiOperation({ summary: 'Add item to shopping list' })
  async addShoppingItem(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('listId') listId: string,
    @Body() dto: AddShoppingItemDto,
  ) {
    const list = await this.prisma.shoppingList.findFirst({ where: { id: listId, ownerUserId: user.userId } });
    if (!list) throw new NotFoundException({ code: 'LIST_NOT_FOUND', message: 'Shopping list not found.' });
    return this.prisma.shoppingListItem.create({
      data: {
        listId,
        name: dto.name.trim(),
        normalizedKey: (dto.normalizedKey ?? dto.name).trim().toLowerCase(),
        quantity: dto.quantity ?? null,
        unit: dto.unit ?? '',
      },
    });
  }

  @Post('shopping-lists/:listId/confirm-purchases')
  @ApiOperation({ summary: 'Move explicitly confirmed purchased items into inventory' })
  async confirmPurchases(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('listId') listId: string,
    @Body() dto: ConfirmPurchasesDto,
  ) {
    if (!dto.confirmedByUser) {
      throw new BadRequestException({
        code: 'CONFIRMATION_REQUIRED',
        message: 'Moving purchased shopping items to inventory requires explicit user confirmation.',
      });
    }
    const list = await this.prisma.shoppingList.findFirst({ where: { id: listId, ownerUserId: user.userId } });
    if (!list) throw new NotFoundException({ code: 'LIST_NOT_FOUND', message: 'Shopping list not found.' });

    const items = await this.prisma.shoppingListItem.findMany({
      where: { listId, id: { in: dto.itemIds } },
    });

    const movedIds: string[] = [];
    await this.prisma.$transaction(async (tx) => {
      for (const item of items) {
        const inv = await tx.inventoryItem.create({
          data: {
            ownerUserId: user.userId,
            householdId: list.householdId,
            canonicalKey: item.normalizedKey,
            displayName: item.name,
            category: item.category,
          },
        });
        await tx.inventoryBatch.create({
          data: {
            inventoryItemId: inv.id,
            batchLabel: 'Purchased batch',
            quantity: item.quantity,
            unit: item.unit,
            source: 'SHOPPING_CONFIRMED',
          },
        });
        await tx.shoppingListItem.update({
          where: { id: item.id },
          data: { isChecked: true, isConfirmedPurchased: true, movedToInventoryAt: new Date() },
        });
        movedIds.push(item.id);
      }
    });
    return { movedCount: movedIds.length, movedIds };
  }

  @Get('meal-plans')
  @ApiOperation({ summary: 'List meal planner entries (scheduling never auto-consumes inventory)' })
  listMealPlans(@CurrentUser() user: AuthenticatedPrincipal) {
    return this.prisma.mealPlanEntry.findMany({
      where: { ownerUserId: user.userId, deletedAt: null },
      orderBy: { localDateKey: 'asc' },
    });
  }

  @Post('meal-plans')
  @ApiOperation({ summary: 'Schedule a meal plan entry' })
  async createMealPlan(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: CreateMealPlanDto) {
    if (dto.householdId) {
      await this.assertActiveHouseholdMember(dto.householdId, user.userId, 'MEAL_PLAN_WRITE');
    }
    return this.prisma.mealPlanEntry.create({
      data: {
        ownerUserId: user.userId,
        householdId: dto.householdId ?? null,
        localDateKey: dto.localDateKey,
        mealSlot: dto.mealSlot,
        recipeId: dto.recipeId ?? null,
        customMealTitle: dto.customMealTitle ?? null,
        servings: dto.servings ?? 2,
      },
    });
  }

  @Post('cooking-sessions')
  @ApiOperation({ summary: 'Start a guided cooking session' })
  startSession(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: StartCookingSessionDto) {
    return this.prisma.cookingSession.create({
      data: {
        ownerUserId: user.userId,
        recipeId: dto.recipeId,
        recipeTitle: dto.recipeTitle,
        targetServings: dto.targetServings,
      },
    });
  }

  @Patch('cooking-sessions/:sessionId')
  @ApiOperation({ summary: 'Update step progress, timers, or completion status for a cooking session' })
  async updateSession(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('sessionId') sessionId: string,
    @Body() dto: UpdateCookingSessionDto,
  ) {
    const existing = await this.prisma.cookingSession.findUnique({ where: { id: sessionId } });
    if (!existing) throw new NotFoundException({ code: 'SESSION_NOT_FOUND', message: 'Cooking session not found.' });
    if (existing.ownerUserId !== user.userId) {
      throw new ForbiddenException({ code: 'FORBIDDEN', message: 'Access denied.' });
    }
    return this.prisma.cookingSession.update({
      where: { id: sessionId },
      data: {
        currentStepNumber: dto.currentStepNumber ?? existing.currentStepNumber,
        status: dto.status ?? existing.status,
        timersJson: (dto.timersJson as any) ?? existing.timersJson,
        completedSteps: dto.completedSteps ?? existing.completedSteps,
        completedAt: dto.status === 'COMPLETED' ? new Date() : existing.completedAt,
      },
    });
  }
}

@Module({ controllers: [PlanningController] })
export class PlanningModule {}
