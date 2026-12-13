import {
  ConflictException,
  Controller,
  Delete,
  ForbiddenException,
  Get,
  Module,
  NotFoundException,
  Param,
  Patch,
  Post,
  Body,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { IsArray, IsBoolean, IsInt, IsNotEmpty, IsObject, IsOptional, IsString, Min } from 'class-validator';
import { AuthenticatedPrincipal, CurrentUser } from '../common/decorators/auth.decorators';
import { PrismaService } from '../common/prisma/prisma.service';

export class SaveRecipeDto {
  @IsOptional() @IsString() id?: string;
  @IsOptional() @IsString() householdId?: string;
  @IsString() @IsNotEmpty() title!: string;
  @IsOptional() @IsString() subtitle?: string;
  @IsOptional() @IsString() cuisine?: string;
  @IsOptional() @IsString() mealType?: string;
  @IsOptional() @IsString() difficulty?: string;
  @IsInt() @Min(0) prepMinutes!: number;
  @IsInt() @Min(0) cookMinutes!: number;
  @IsInt() @Min(1) defaultServings!: number;
  @IsArray() ingredientsJson!: unknown[];
  @IsArray() stepsJson!: unknown[];
  @IsOptional() @IsObject() nutritionEstimate?: Record<string, unknown>;
  @IsOptional() @IsBoolean() isAiGenerated?: boolean;
  @IsOptional() @IsString() sourceAttribution?: string;
}

export class UpdateRecipeDto {
  @IsInt() expectedVersion!: number;
  @IsString() @IsNotEmpty() changeSummary!: string;
  @IsOptional() @IsString() title?: string;
  @IsOptional() @IsArray() ingredientsJson?: unknown[];
  @IsOptional() @IsArray() stepsJson?: unknown[];
}

export class CreateCollectionDto {
  @IsString() @IsNotEmpty() name!: string;
  @IsOptional() @IsString() description?: string;
  @IsOptional() @IsString() householdId?: string;
}

@ApiTags('Recipes & Collections')
@ApiBearerAuth()
@Controller('v1/recipes')
export class RecipesController {
  constructor(private readonly prisma: PrismaService) {}

  @Get()
  @ApiOperation({ summary: 'List user and household recipes' })
  listRecipes(@CurrentUser() user: AuthenticatedPrincipal) {
    return this.prisma.recipe.findMany({
      where: {
        deletedAt: null,
        OR: [
          { ownerUserId: user.userId },
          { household: { members: { some: { userId: user.userId, membershipStatus: 'ACTIVE' } } } },
        ],
      },
      orderBy: { updatedAt: 'desc' },
    });
  }

  private async assertActiveHouseholdMember(householdId: string, userId: string) {
    const member = await this.prisma.householdMember.findUnique({
      where: { householdId_userId: { householdId, userId } },
    });
    if (!member || member.membershipStatus !== 'ACTIVE') {
      throw new ForbiddenException({
        code: 'HOUSEHOLD_MEMBERSHIP_DENIED',
        message: 'You are not an active member of the target household.',
      });
    }
  }

  @Post()
  @ApiOperation({ summary: 'Save a user-created or explicitly confirmed AI recipe' })
  async createRecipe(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: SaveRecipeDto) {
    if (dto.householdId) {
      await this.assertActiveHouseholdMember(dto.householdId, user.userId);
    }
    return this.prisma.$transaction(async (tx) => {
      const recipe = await tx.recipe.create({
        data: {
          id: dto.id,
          ownerUserId: user.userId,
          householdId: dto.householdId ?? null,
          title: dto.title.trim(),
          subtitle: dto.subtitle ?? '',
          cuisine: dto.cuisine ?? 'Global',
          mealType: dto.mealType ?? 'DINNER',
          difficulty: dto.difficulty ?? 'EASY',
          prepMinutes: dto.prepMinutes,
          cookMinutes: dto.cookMinutes,
          defaultServings: dto.defaultServings,
          ingredientsJson: dto.ingredientsJson as any,
          stepsJson: dto.stepsJson as any,
          nutritionEstimate: dto.nutritionEstimate as any,
          isAiGenerated: dto.isAiGenerated ?? false,
          sourceAttribution: dto.sourceAttribution ?? 'USER_CREATED',
        },
      });
      await tx.recipeVersion.create({
        data: {
          recipeId: recipe.id,
          versionNumber: 1,
          changeSummary: 'Initial version',
          snapshotJson: recipe as any,
        },
      });
      return recipe;
    });
  }

  @Patch(':recipeId')
  @ApiOperation({ summary: 'Edit recipe selectively with version snapshot history' })
  async updateRecipe(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('recipeId') recipeId: string,
    @Body() dto: UpdateRecipeDto,
  ) {
    const existing = await this.prisma.recipe.findFirst({ where: { id: recipeId, deletedAt: null } });
    if (!existing) throw new NotFoundException({ code: 'RECIPE_NOT_FOUND', message: 'Recipe not found.' });
    if (existing.ownerUserId !== user.userId) {
      throw new ForbiddenException({ code: 'FORBIDDEN', message: 'Only the owner can edit this recipe.' });
    }
    if (existing.version !== dto.expectedVersion) {
      throw new ConflictException({ code: 'VERSION_CONFLICT', message: 'Recipe version mismatch.' });
    }

    return this.prisma.$transaction(async (tx) => {
      const updated = await tx.recipe.update({
        where: { id: existing.id },
        data: {
          title: dto.title?.trim() ?? existing.title,
          ingredientsJson: (dto.ingredientsJson as any) ?? existing.ingredientsJson,
          stepsJson: (dto.stepsJson as any) ?? existing.stepsJson,
          version: { increment: 1 },
        },
      });
      await tx.recipeVersion.create({
        data: {
          recipeId: updated.id,
          versionNumber: updated.version,
          changeSummary: dto.changeSummary,
          snapshotJson: updated as any,
        },
      });
      return updated;
    });
  }

  @Get(':recipeId/versions')
  @ApiOperation({ summary: 'List version history for a recipe' })
  async listVersions(@CurrentUser() user: AuthenticatedPrincipal, @Param('recipeId') recipeId: string) {
    const existing = await this.prisma.recipe.findFirst({ where: { id: recipeId, ownerUserId: user.userId } });
    if (!existing) throw new NotFoundException({ code: 'RECIPE_NOT_FOUND', message: 'Recipe not found.' });
    return this.prisma.recipeVersion.findMany({
      where: { recipeId },
      orderBy: { versionNumber: 'desc' },
    });
  }

  @Get('collections')
  @ApiOperation({ summary: 'List user recipe collections' })
  listCollections(@CurrentUser() user: AuthenticatedPrincipal) {
    return this.prisma.recipeCollection.findMany({
      where: { ownerUserId: user.userId, deletedAt: null },
      include: { items: true },
    });
  }

  @Post('collections')
  @ApiOperation({ summary: 'Create a custom recipe collection' })
  async createCollection(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: CreateCollectionDto) {
    if (dto.householdId) {
      await this.assertActiveHouseholdMember(dto.householdId, user.userId);
    }
    return this.prisma.recipeCollection.create({
      data: {
        ownerUserId: user.userId,
        householdId: dto.householdId ?? null,
        name: dto.name.trim(),
        description: dto.description ?? '',
      },
    });
  }

  @Delete(':recipeId')
  @ApiOperation({ summary: 'Soft-delete a user recipe' })
  async deleteRecipe(@CurrentUser() user: AuthenticatedPrincipal, @Param('recipeId') recipeId: string) {
    const existing = await this.prisma.recipe.findFirst({ where: { id: recipeId, ownerUserId: user.userId } });
    if (!existing) throw new NotFoundException({ code: 'RECIPE_NOT_FOUND', message: 'Recipe not found.' });
    return this.prisma.recipe.update({
      where: { id: recipeId },
      data: { deletedAt: new Date(), version: { increment: 1 } },
    });
  }
}

@Module({ controllers: [RecipesController] })
export class RecipesModule {}
