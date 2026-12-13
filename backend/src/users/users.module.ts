import { Body, Controller, Get, Patch, Put } from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { IsArray, IsBoolean, IsInt, IsOptional, IsString, Max, Min } from 'class-validator';
import { Module } from '@nestjs/common';
import { AuthenticatedPrincipal, CurrentUser } from '../common/decorators/auth.decorators';
import { PrismaService } from '../common/prisma/prisma.service';

export class UpdatePreferencesDto {
  @IsOptional() @IsString() preferredName?: string;
  @IsOptional() @IsString() preferredLanguage?: string;
  @IsOptional() @IsString() measurementSystem?: string;
  @IsOptional() @IsInt() @Min(1) @Max(50) defaultServings?: number;
  @IsOptional() @IsString() cookingSkillLevel?: string;
  @IsOptional() @IsString() spiceTolerance?: string;
  @IsOptional() @IsArray() @IsString({ each: true }) dietaryTags?: string[];
  @IsOptional() @IsArray() @IsString({ each: true }) strictDietaryTags?: string[];
  @IsOptional() @IsArray() @IsString({ each: true }) allergies?: string[];
  @IsOptional() @IsArray() @IsString({ each: true }) dislikedIngredients?: string[];
  @IsOptional() @IsArray() @IsString({ each: true }) availableEquipment?: string[];
  @IsOptional() @IsBoolean() localOnlyStorageMode?: boolean;
  @IsOptional() @IsBoolean() cloudSyncEnabled?: boolean;
  @IsOptional() @IsBoolean() wifiOnlySync?: boolean;
}

export class UpdateConsentDto {
  @IsString() consentType!: string;
  @IsBoolean() granted!: boolean;
  @IsString() policyVersion!: string;
}

@ApiTags('Users & Consent')
@ApiBearerAuth()
@Controller('v1/users')
export class UsersController {
  constructor(private readonly prisma: PrismaService) {}

  @Get('me')
  @ApiOperation({ summary: 'Get authenticated user profile and culinary preferences' })
  async getProfile(@CurrentUser() user: AuthenticatedPrincipal) {
    return this.prisma.user.findUnique({
      where: { id: user.userId },
      select: {
        id: true,
        email: true,
        displayName: true,
        preferredName: true,
        emailVerified: true,
        createdAt: true,
        preferences: true,
        consentRecords: true,
      },
    });
  }

  @Patch('me/preferences')
  @ApiOperation({ summary: 'Update culinary preferences, allergies, and sync privacy flags' })
  async updatePreferences(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: UpdatePreferencesDto) {
    if (dto.preferredName) {
      await this.prisma.user.update({
        where: { id: user.userId },
        data: { preferredName: dto.preferredName.trim() },
      });
    }
    return this.prisma.userPreferenceProfile.upsert({
      where: { userId: user.userId },
      update: {
        preferredLanguage: dto.preferredLanguage,
        measurementSystem: dto.measurementSystem,
        defaultServings: dto.defaultServings,
        cookingSkillLevel: dto.cookingSkillLevel,
        spiceTolerance: dto.spiceTolerance,
        dietaryTags: dto.dietaryTags,
        strictDietaryTags: dto.strictDietaryTags,
        allergies: dto.allergies,
        dislikedIngredients: dto.dislikedIngredients,
        availableEquipment: dto.availableEquipment,
        localOnlyStorageMode: dto.localOnlyStorageMode,
        cloudSyncEnabled: dto.cloudSyncEnabled,
        wifiOnlySync: dto.wifiOnlySync,
        version: { increment: 1 },
      },
      create: {
        userId: user.userId,
        preferredLanguage: dto.preferredLanguage ?? 'en',
        measurementSystem: dto.measurementSystem ?? 'METRIC',
        defaultServings: dto.defaultServings ?? 2,
        allergies: dto.allergies ?? [],
        strictDietaryTags: dto.strictDietaryTags ?? [],
        dietaryTags: dto.dietaryTags ?? [],
      },
    });
  }

  @Get('me/consents')
  @ApiOperation({ summary: 'List privacy and AI consent records' })
  listConsents(@CurrentUser() user: AuthenticatedPrincipal) {
    return this.prisma.consentRecord.findMany({ where: { userId: user.userId } });
  }

  @Put('me/consents')
  @ApiOperation({ summary: 'Record or update explicit user consent' })
  upsertConsent(@CurrentUser() user: AuthenticatedPrincipal, @Body() dto: UpdateConsentDto) {
    return this.prisma.consentRecord.upsert({
      where: { userId_consentType: { userId: user.userId, consentType: dto.consentType } },
      update: { granted: dto.granted, policyVersion: dto.policyVersion, recordedAt: new Date() },
      create: {
        userId: user.userId,
        consentType: dto.consentType,
        granted: dto.granted,
        policyVersion: dto.policyVersion,
      },
    });
  }
}

@Module({ controllers: [UsersController] })
export class UsersModule {}
