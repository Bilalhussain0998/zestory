import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { IsArray, IsBoolean, IsInt, IsNotEmpty, IsObject, IsOptional, IsString, Max, Min } from 'class-validator';

export interface RequestContext {
  requestId: string;
  traceId: string;
  userId?: string;
  appInstallationId: string;
  abortSignal?: AbortSignal;
}

export class VisionRecognizeDto {
  @ApiProperty() @IsString() @IsNotEmpty() frameDigest!: string;
  @ApiProperty({ example: 'en' }) @IsString() @IsNotEmpty() localeCode!: string;
  @ApiProperty() @IsBoolean() includePackagedLabelExtraction!: boolean;
  @ApiPropertyOptional() @IsOptional() @IsString() imageBase64?: string;
  @ApiPropertyOptional({ default: 'image/jpeg' }) @IsOptional() @IsString() mimeType?: string;
  @ApiPropertyOptional() @IsOptional() @IsInt() imageSizeBytes?: number;
}

export class DetectObjectsDto {
  @ApiProperty() @IsString() @IsNotEmpty() imageBase64!: string;
  @ApiPropertyOptional({ default: 0 }) @IsOptional() @IsInt() @Min(0) frameIndex?: number;
}

export class GenerateRecipeDto {
  @ApiProperty() @IsString() @IsNotEmpty() mode!: string;
  @ApiProperty({ type: [String] }) @IsArray() @IsString({ each: true }) availableIngredients!: string[];
  @ApiPropertyOptional() @IsOptional() @IsString() cuisine?: string;
  @ApiPropertyOptional() @IsOptional() @IsString() mealType?: string;
  @ApiPropertyOptional() @IsOptional() @IsInt() @Min(1) @Max(480) maxCookingMinutes?: number;
  @ApiProperty({ default: 2 }) @IsInt() @Min(1) @Max(50) servingCount!: number;
  @ApiProperty({ type: [String] }) @IsArray() @IsString({ each: true }) allergies!: string[];
  @ApiProperty({ type: [String] }) @IsArray() @IsString({ each: true }) strictDietaryTags!: string[];
  @ApiPropertyOptional() @IsOptional() @IsString() requestedDishName?: string;
  @ApiPropertyOptional() @IsOptional() @IsString() regenerationGoal?: string;
  @ApiProperty({ default: 'en' }) @IsString() @IsNotEmpty() languageCode!: string;
}

export class EditRecipeDto {
  @ApiProperty() @IsObject() recipeSnapshot!: Record<string, unknown>;
  @ApiProperty() @IsString() @IsNotEmpty() operation!: string;
  @ApiPropertyOptional() @IsOptional() @IsString() targetIngredientName?: string;
  @ApiPropertyOptional() @IsOptional() @IsString() replacementIngredientName?: string;
  @ApiPropertyOptional({ type: [String] }) @IsOptional() @IsArray() @IsString({ each: true }) allergies?: string[];
  @ApiPropertyOptional({ type: [String] }) @IsOptional() @IsArray() @IsString({ each: true }) strictDietaryTags?: string[];
}

export class SubstituteDto {
  @ApiProperty() @IsString() @IsNotEmpty() originalIngredient!: string;
  @ApiPropertyOptional() @IsOptional() requiredQuantity?: number;
  @ApiProperty() @IsString() unit!: string;
  @ApiProperty() @IsString() @IsNotEmpty() recipeTitle!: string;
  @ApiProperty({ type: [String] }) @IsArray() @IsString({ each: true }) allergies!: string[];
  @ApiProperty({ type: [String] }) @IsArray() @IsString({ each: true }) strictDietaryTags!: string[];
}

export class TranslateRecipeDto {
  @ApiProperty() @IsString() @IsNotEmpty() recipeId!: string;
  @ApiProperty() @IsObject() recipeSnapshot!: Record<string, unknown>;
  @ApiProperty() @IsString() @IsNotEmpty() targetLanguageCode!: string;
}

export class CookingQuestionDto {
  @ApiProperty() @IsString() @IsNotEmpty() recipeId!: string;
  @ApiProperty() @IsInt() @Min(1) currentStepNumber!: number;
  @ApiProperty() @IsString() @IsNotEmpty() question!: string;
  @ApiProperty({ type: [String] }) @IsArray() @IsString({ each: true }) availableEquipment!: string[];
  @ApiProperty({ type: [String] }) @IsArray() @IsString({ each: true }) allergies!: string[];
}

export class VisualGuidanceDto {
  @ApiProperty() @IsString() @IsNotEmpty() recipeId!: string;
  @ApiProperty() @IsString() @IsNotEmpty() title!: string;
  @ApiPropertyOptional() @IsOptional() @IsInt() stepNumber?: number;
  @ApiPropertyOptional() @IsOptional() @IsString() promptHint?: string;
}
