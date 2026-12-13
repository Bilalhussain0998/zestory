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
  Query,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { IsBoolean, IsInt, IsNotEmpty, IsNumber, IsOptional, IsString, Min } from 'class-validator';
import { AuthenticatedPrincipal, CurrentUser } from '../common/decorators/auth.decorators';
import { PrismaService } from '../common/prisma/prisma.service';

export class CreateStorageLocationDto {
  @IsOptional() @IsString() householdId?: string;
  @IsString() @IsNotEmpty() name!: string;
  @IsString() @IsNotEmpty() type!: string;
  @IsOptional() @IsInt() @Min(1) capacityMax?: number;
}

export class CreateInventoryItemDto {
  @IsOptional() @IsString() id?: string;
  @IsOptional() @IsString() householdId?: string;
  @IsString() @IsNotEmpty() canonicalKey!: string;
  @IsString() @IsNotEmpty() displayName!: string;
  @IsString() @IsNotEmpty() category!: string;
  @IsOptional() @IsString() subCategory?: string;
  @IsOptional() @IsNumber() minimumStockQuantity?: number;
  @IsOptional() @IsString() minimumStockUnit?: string;
  @IsOptional() @IsString() clientOperationId?: string;
}

export class CreateBatchDto {
  @IsOptional() @IsString() id?: string;
  @IsOptional() @IsString() storageLocationId?: string;
  @IsString() @IsNotEmpty() batchLabel!: string;
  @IsOptional() @IsNumber() quantity?: number;
  @IsOptional() @IsString() unit?: string;
  @IsOptional() @IsBoolean() isOpened?: boolean;
  @IsOptional() @IsString() useByDateIso?: string;
  @IsOptional() @IsString() bestBeforeDateIso?: string;
  @IsOptional() @IsString() source?: string;
}

export class RecordBatchUsageOrWasteDto {
  @IsNumber() @Min(0.0001) quantityDelta!: number;
  @IsString() @IsNotEmpty() mode!: 'CONSUME' | 'WASTE';
  @IsOptional() @IsString() reason?: string;
  @IsInt() expectedBatchVersion!: number;
}

@ApiTags('Inventory & Food Safety')
@ApiBearerAuth()
@Controller('v1/inventory')
export class InventoryController {
  constructor(private readonly prisma: PrismaService) {}

  private async assertAccess(userId: string, householdId?: string | null) {
    if (!householdId) return;
    const member = await this.prisma.householdMember.findUnique({
      where: { householdId_userId: { householdId, userId } },
    });
    if (!member || member.membershipStatus !== 'ACTIVE') {
      throw new ForbiddenException({ code: 'HOUSEHOLD_ACCESS_DENIED', message: 'Not an active household member.' });
    }
  }

  @Get('storage-locations')
  @ApiOperation({ summary: 'List storage locations for user or household' })
  async listStorageLocations(@CurrentUser() user: AuthenticatedPrincipal, @Query('householdId') householdId?: string) {
    await this.assertAccess(user.userId, householdId);
    return this.prisma.storageLocation.findMany({
      where: householdId ? { householdId, deletedAt: null } : { userId: user.userId, householdId: null, deletedAt: null },
      orderBy: { createdAt: 'asc' },
    });
  }

  @Post('storage-locations')
  @ApiOperation({ summary: 'Create a kitchen storage location' })
  async createStorageLocation(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: CreateStorageLocationDto) {
    await this.assertAccess(user.userId, dto.householdId);
    return this.prisma.storageLocation.create({
      data: {
        userId: dto.householdId ? null : user.userId,
        householdId: dto.householdId ?? null,
        name: dto.name.trim(),
        type: dto.type.trim().toUpperCase(),
        capacityMax: dto.capacityMax ?? null,
      },
    });
  }

  @Get('items')
  @ApiOperation({ summary: 'List inventory items with distinct physical batches' })
  async listItems(@CurrentUser() user: AuthenticatedPrincipal, @Query('householdId') householdId?: string) {
    await this.assertAccess(user.userId, householdId);
    return this.prisma.inventoryItem.findMany({
      where: householdId
        ? { householdId, deletedAt: null }
        : { ownerUserId: user.userId, householdId: null, deletedAt: null },
      include: { batches: { where: { deletedAt: null } } },
      orderBy: { updatedAt: 'desc' },
    });
  }

  @Post('items')
  @ApiOperation({ summary: 'Create inventory item safely with workspace/owner scope' })
  async createItem(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: CreateInventoryItemDto) {
    await this.assertAccess(user.userId, dto.householdId);
    return this.prisma.inventoryItem.create({
      data: {
        id: dto.id,
        ownerUserId: user.userId,
        householdId: dto.householdId ?? null,
        canonicalKey: dto.canonicalKey.trim().toLowerCase(),
        displayName: dto.displayName.trim(),
        category: dto.category.trim().toUpperCase(),
        subCategory: dto.subCategory ?? '',
        minimumStockQuantity: dto.minimumStockQuantity ?? null,
        minimumStockUnit: dto.minimumStockUnit ?? '',
        lastModifiedByUserId: user.userId,
        clientOperationId: dto.clientOperationId ?? null,
      },
      include: { batches: true },
    });
  }

  @Post('items/:itemId/batches')
  @ApiOperation({ summary: 'Add a distinct batch to an inventory item (never merges unlike dates/locations)' })
  async addBatch(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('itemId') itemId: string,
    @Body() dto: CreateBatchDto,
  ) {
    const item = await this.prisma.inventoryItem.findFirst({ where: { id: itemId, deletedAt: null } });
    if (!item) throw new NotFoundException({ code: 'ITEM_NOT_FOUND', message: 'Inventory item not found.' });
    if (!item.householdId && item.ownerUserId !== user.userId) {
      throw new ForbiddenException({ code: 'FORBIDDEN', message: 'Access denied.' });
    }
    await this.assertAccess(user.userId, item.householdId);

    return this.prisma.inventoryBatch.create({
      data: {
        id: dto.id,
        inventoryItemId: item.id,
        storageLocationId: dto.storageLocationId ?? null,
        batchLabel: dto.batchLabel.trim(),
        quantity: dto.quantity ?? null,
        unit: dto.unit ?? '',
        isOpened: dto.isOpened ?? false,
        useByDate: dto.useByDateIso ? new Date(dto.useByDateIso) : null,
        bestBeforeDate: dto.bestBeforeDateIso ? new Date(dto.bestBeforeDateIso) : null,
        source: dto.source ?? 'MANUAL',
      },
    });
  }

  @Patch('batches/:batchId/adjust')
  @ApiOperation({ summary: 'Record explicit batch consumption or waste with optimistic concurrency' })
  async recordUsageOrWaste(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('batchId') batchId: string,
    @Body() dto: RecordBatchUsageOrWasteDto,
  ) {
    const batch = await this.prisma.inventoryBatch.findUnique({
      where: { id: batchId },
      include: { item: true },
    });
    if (!batch || batch.deletedAt) {
      throw new NotFoundException({ code: 'BATCH_NOT_FOUND', message: 'Inventory batch not found.' });
    }
    if (!batch.item.householdId && batch.item.ownerUserId !== user.userId) {
      throw new ForbiddenException({ code: 'FORBIDDEN', message: 'Access denied.' });
    }
    await this.assertAccess(user.userId, batch.item.householdId);
    if (batch.version !== dto.expectedBatchVersion) {
      throw new ConflictException({
        code: 'VERSION_CONFLICT',
        message: `Batch version mismatch (expected ${dto.expectedBatchVersion}, current ${batch.version}).`,
      });
    }

    const prevQty = batch.quantity ?? 0;
    const nextQty = Math.max(0, prevQty - dto.quantityDelta);
    return this.prisma.$transaction(async (tx) => {
      const updated = await tx.inventoryBatch.update({
        where: { id: batch.id },
        data: {
          quantity: nextQty,
          version: { increment: 1 },
          isArchived: nextQty === 0,
        },
      });
      await tx.inventoryEvent.create({
        data: {
          inventoryItemId: batch.inventoryItemId,
          batchId: batch.id,
          actorUserId: user.userId,
          eventType: dto.mode === 'WASTE' ? 'WASTED' : 'CONSUMED',
          quantityDelta: -dto.quantityDelta,
          unit: batch.unit,
          previousQuantity: prevQty,
          newQuantity: nextQty,
          note: dto.reason ?? '',
        },
      });
      if (dto.mode === 'WASTE') {
        await tx.wasteRecord.create({
          data: {
            ownerUserId: user.userId,
            householdId: batch.item.householdId,
            inventoryItemId: batch.inventoryItemId,
            batchId: batch.id,
            itemName: batch.item.displayName,
            quantity: dto.quantityDelta,
            unit: batch.unit,
            reason: dto.reason ?? 'SPOILED',
          },
        });
      }
      return updated;
    });
  }

  @Delete('items/:itemId')
  @ApiOperation({ summary: 'Soft-delete an inventory item cleanly' })
  async deleteItem(@CurrentUser() user: AuthenticatedPrincipal, @Param('itemId') itemId: string) {
    const item = await this.prisma.inventoryItem.findFirst({ where: { id: itemId, deletedAt: null } });
    if (!item) throw new NotFoundException({ code: 'ITEM_NOT_FOUND', message: 'Item not found.' });
    if (!item.householdId && item.ownerUserId !== user.userId) {
      throw new ForbiddenException({ code: 'FORBIDDEN', message: 'Access denied.' });
    }
    await this.assertAccess(user.userId, item.householdId);
    return this.prisma.inventoryItem.update({
      where: { id: item.id },
      data: { deletedAt: new Date(), isArchived: true, version: { increment: 1 } },
    });
  }
}

@Module({ controllers: [InventoryController] })
export class InventoryModule {}
