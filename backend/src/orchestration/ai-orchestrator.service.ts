import { BadRequestException, HttpException, HttpStatus, Injectable } from '@nestjs/common';
import { ServerCacheAndJobManager } from '../caching/cache-and-jobs';
import { ServerMonitoringAndUsageService } from '../monitoring/usage-and-observability';
import { ServerPromptRegistry } from '../prompts/server-prompt-registry';
import {
  ProviderHttpError,
  ServerProviderRegistry,
} from '../providers/provider-adapters';
import { ServerDeterministicSafetyService } from '../safety/deterministic-safety.service';
import {
  CookingQuestionDto,
  EditRecipeDto,
  GenerateRecipeDto,
  RequestContext,
  SubstituteDto,
  TranslateRecipeDto,
  VisionRecognizeDto,
  VisualGuidanceDto,
} from '../schemas/ai-contracts';
import { ServerResponseValidator } from '../validators/response-validator';

@Injectable()
export class AiOrchestratorService {
  constructor(
    private readonly providers: ServerProviderRegistry,
    private readonly safety: ServerDeterministicSafetyService,
    private readonly validator: ServerResponseValidator,
    private readonly cacheAndJobs: ServerCacheAndJobManager,
    private readonly monitoring: ServerMonitoringAndUsageService,
  ) {}

  getProviderStatus() {
    const nemotron = this.providers.getVisionAdapter();
    const detector = this.providers.getObjectDetectorAdapter();
    const ernie = this.providers.getRecipeAdapter();
    const visual = this.providers.getVisualGuidanceAdapter();

    return {
      providers: [
        {
          providerId: 'nvidia-nemotron-vision',
          configured: nemotron.isConfigured(),
          modelId: nemotron.getModelId(),
          status: nemotron.isConfigured() ? 'READY' : 'NOT_CONFIGURED',
        },
        {
          providerId: 'zestory-object-detector',
          configured: detector.isConfigured(),
          status: detector.isConfigured() ? 'READY' : 'NOT_CONFIGURED',
        },
        {
          providerId: 'ernie-5-5',
          configured: ernie.isConfigured(),
          modelId: ernie.getModelId(),
          status: ernie.isConfigured() ? 'READY' : 'NOT_CONFIGURED',
        },
        {
          providerId: 'zestory-visual-imaging',
          configured: visual.isConfigured(),
          status: visual.isConfigured() ? 'READY' : 'NOT_CONFIGURED',
        },
      ],
    };
  }

  async handleVisionRecognition(ctx: RequestContext, dto: VisionRecognizeDto) {
    const prompt = ServerPromptRegistry.get('food_recognition');
    const adapter = this.providers.getVisionAdapter();
    if (!adapter.isConfigured()) {
      return {
        status: 'NOT_CONFIGURED',
        providerId: 'nvidia-nemotron-vision',
        modelId: adapter.getModelId(),
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        promptId: prompt.promptId,
        message: 'NVIDIA Nemotron Vision API key is not configured on the backend server.',
      };
    }

    const started = Date.now();
    const cacheKey = `vis:${dto.frameDigest}:${dto.localeCode}:${dto.includePackagedLabelExtraction}`;
    try {
      const { value, cacheHit } = await this.cacheAndJobs.runDeduplicated(cacheKey, async () => {
        const res = await adapter.recognize(ctx, dto, prompt);
        const validated = this.validator.validateVisionCandidates(res.payload);
        return { validated, meta: res.meta };
      });
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'FOOD_RECOGNITION',
        providerId: value.meta.providerId,
        modelIdentifier: value.meta.modelId,
        latencyMs: Date.now() - started,
        promptTokens: cacheHit ? null : value.meta.promptTokens,
        completionTokens: cacheHit ? null : value.meta.completionTokens,
        cacheHit,
        success: true,
      });
      return {
        status: 'OK',
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        modelProvider: `${value.meta.providerId} (${value.meta.modelId})`,
        detections: value.validated.detections,
      };
    } catch (err) {
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'FOOD_RECOGNITION',
        providerId: 'nvidia-nemotron-vision',
        modelIdentifier: adapter.getModelId(),
        latencyMs: Date.now() - started,
        success: false,
        errorCode: (err as Error).message,
      });
      throw this.mapProviderError(err);
    }
  }

  async handleObjectDetection(ctx: RequestContext, imageBase64: string, frameIndex: number) {
    const started = Date.now();
    try {
      const res = await this.providers.getObjectDetectorAdapter().detectTrackedRegions(ctx, imageBase64, frameIndex);
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'OBJECT_DETECTION',
        providerId: 'zestory-object-detector',
        modelIdentifier: 'isolated-object-detector',
        latencyMs: Date.now() - started,
        success: true,
      });
      return res;
    } catch (err) {
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'OBJECT_DETECTION',
        providerId: 'zestory-object-detector',
        modelIdentifier: 'isolated-object-detector',
        latencyMs: Date.now() - started,
        success: false,
        errorCode: (err as Error).message,
      });
      throw this.mapProviderError(err);
    }
  }

  async handleRecipeGeneration(ctx: RequestContext, dto: GenerateRecipeDto) {
    const prompt = ServerPromptRegistry.get(dto.regenerationGoal ? 'recipe_regeneration' : 'recipe_generation');
    const adapter = this.providers.getRecipeAdapter();
    if (!adapter.isConfigured()) {
      return {
        status: 'NOT_CONFIGURED',
        providerId: 'ernie-5-5',
        modelId: adapter.getModelId(),
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        promptId: prompt.promptId,
        message: 'ERNIE 5.5 API key is not configured on the backend server.',
      };
    }

    const started = Date.now();
    try {
      const { parsed, meta } = await adapter.generate(ctx, dto, prompt);
      const validated = this.validator.validateRecipePayload(parsed);
      const safetyReport = this.safety.validateRecipe(validated, dto.allergies, dto.strictDietaryTags);
      if (!safetyReport.approved) {
        throw new BadRequestException({
          code: 'SAFETY_BLOCKED',
          message: `Safety blocked generated recipe: ${safetyReport.blockers.join('; ')}`,
          safetyReport,
        });
      }
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'RECIPE_GENERATION',
        providerId: meta.providerId,
        modelIdentifier: meta.modelId,
        latencyMs: Date.now() - started,
        promptTokens: meta.promptTokens,
        completionTokens: meta.completionTokens,
        success: true,
      });
      return validated;
    } catch (err) {
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'RECIPE_GENERATION',
        providerId: 'ernie-5-5',
        modelIdentifier: adapter.getModelId(),
        latencyMs: Date.now() - started,
        success: false,
        errorCode: (err as Error).message,
      });
      throw this.mapProviderError(err);
    }
  }

  async handleRecipeEdit(ctx: RequestContext, dto: EditRecipeDto) {
    const prompt = ServerPromptRegistry.get('recipe_editing');
    const adapter = this.providers.getRecipeAdapter();
    if (!adapter.isConfigured()) {
      return {
        status: 'NOT_CONFIGURED',
        providerId: 'ernie-5-5',
        requestId: ctx.requestId,
        promptId: prompt.promptId,
        operation: dto.operation,
      };
    }
    const started = Date.now();
    try {
      const { parsed, meta } = await adapter.edit(ctx, dto, prompt);
      const updatedRecipe = this.validator.validateRecipePayload(parsed?.updatedRecipe ?? parsed);
      const safety = this.safety.validateRecipe(updatedRecipe, dto.allergies ?? [], dto.strictDietaryTags ?? []);
      if (!safety.approved) {
        throw new BadRequestException({
          code: 'SAFETY_BLOCKED',
          message: `Edited recipe blocked: ${safety.blockers.join('; ')}`,
        });
      }
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'RECIPE_EDITING',
        providerId: meta.providerId,
        modelIdentifier: meta.modelId,
        latencyMs: Date.now() - started,
        promptTokens: meta.promptTokens,
        completionTokens: meta.completionTokens,
        success: true,
      });
      return parsed;
    } catch (err) {
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'RECIPE_EDITING',
        providerId: 'ernie-5-5',
        modelIdentifier: adapter.getModelId(),
        latencyMs: Date.now() - started,
        success: false,
        errorCode: (err as Error).message,
      });
      throw this.mapProviderError(err);
    }
  }

  async handleSubstitutions(ctx: RequestContext, dto: SubstituteDto) {
    const prompt = ServerPromptRegistry.get('ingredient_substitution');
    const adapter = this.providers.getRecipeAdapter();
    if (!adapter.isConfigured()) {
      return {
        status: 'NOT_CONFIGURED',
        providerId: 'ernie-5-5',
        requestId: ctx.requestId,
        promptId: prompt.promptId,
        ingredient: dto.originalIngredient,
      };
    }
    const started = Date.now();
    try {
      const { parsed, meta } = await adapter.substitute(ctx, dto, prompt);
      const rawOptions: any[] = Array.isArray(parsed?.options) ? parsed.options : [];
      const safeOptions = rawOptions.filter((opt) => {
        const check = this.safety.validateRecipe(
          { ingredients: [{ name: opt.substituteName ?? '' }] },
          dto.allergies,
          dto.strictDietaryTags,
        );
        return check.approved;
      });
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'SUBSTITUTIONS',
        providerId: meta.providerId,
        modelIdentifier: meta.modelId,
        latencyMs: Date.now() - started,
        promptTokens: meta.promptTokens,
        completionTokens: meta.completionTokens,
        success: true,
      });
      return { requestId: ctx.requestId, options: safeOptions };
    } catch (err) {
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'SUBSTITUTIONS',
        providerId: 'ernie-5-5',
        modelIdentifier: adapter.getModelId(),
        latencyMs: Date.now() - started,
        success: false,
        errorCode: (err as Error).message,
      });
      throw this.mapProviderError(err);
    }
  }

  async handleTranslation(ctx: RequestContext, dto: TranslateRecipeDto) {
    const prompt = ServerPromptRegistry.get('recipe_translation');
    const adapter = this.providers.getRecipeAdapter();
    if (!adapter.isConfigured()) {
      return {
        status: 'NOT_CONFIGURED',
        providerId: 'ernie-5-5',
        requestId: ctx.requestId,
        promptId: prompt.promptId,
        targetLanguageCode: dto.targetLanguageCode,
      };
    }
    const started = Date.now();
    try {
      const { parsed, meta } = await adapter.translate(ctx, dto, prompt);
      const preserved = this.validator.validateTranslationPreserved(dto.recipeSnapshot, parsed);
      if (!preserved) {
        throw new BadRequestException({
          code: 'TRANSLATION_INTEGRITY_ERROR',
          message: 'Translated recipe modified ingredient identities or quantities.',
        });
      }
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'RECIPE_TRANSLATION',
        providerId: meta.providerId,
        modelIdentifier: meta.modelId,
        latencyMs: Date.now() - started,
        promptTokens: meta.promptTokens,
        completionTokens: meta.completionTokens,
        success: true,
      });
      return parsed;
    } catch (err) {
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'RECIPE_TRANSLATION',
        providerId: 'ernie-5-5',
        modelIdentifier: adapter.getModelId(),
        latencyMs: Date.now() - started,
        success: false,
        errorCode: (err as Error).message,
      });
      throw this.mapProviderError(err);
    }
  }

  async handleCookingQuestion(ctx: RequestContext, dto: CookingQuestionDto) {
    const prompt = ServerPromptRegistry.get('cooking_assistant');
    const adapter = this.providers.getRecipeAdapter();
    if (!adapter.isConfigured()) {
      return {
        status: 'NOT_CONFIGURED',
        providerId: 'ernie-5-5',
        requestId: ctx.requestId,
        promptId: prompt.promptId,
        step: dto.currentStepNumber,
      };
    }
    const started = Date.now();
    try {
      const { parsed, meta } = await adapter.answerCookingQuestion(ctx, dto, prompt);
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'COOKING_ASSISTANT',
        providerId: meta.providerId,
        modelIdentifier: meta.modelId,
        latencyMs: Date.now() - started,
        promptTokens: meta.promptTokens,
        completionTokens: meta.completionTokens,
        success: true,
      });
      return parsed;
    } catch (err) {
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'COOKING_ASSISTANT',
        providerId: 'ernie-5-5',
        modelIdentifier: adapter.getModelId(),
        latencyMs: Date.now() - started,
        success: false,
        errorCode: (err as Error).message,
      });
      throw this.mapProviderError(err);
    }
  }

  async handleVisualGuidance(ctx: RequestContext, dto: VisualGuidanceDto) {
    const started = Date.now();
    try {
      const res = await this.providers.getVisualGuidanceAdapter().generateVisualGuidance(ctx, dto);
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'VISUAL_GUIDANCE',
        providerId: 'zestory-visual-imaging',
        modelIdentifier: 'visual-guidance',
        latencyMs: Date.now() - started,
        success: true,
      });
      return res;
    } catch (err) {
      await this.monitoring.recordUsage({
        userId: ctx.userId,
        requestId: ctx.requestId,
        traceId: ctx.traceId,
        capability: 'VISUAL_GUIDANCE',
        providerId: 'zestory-visual-imaging',
        modelIdentifier: 'visual-guidance',
        latencyMs: Date.now() - started,
        success: false,
        errorCode: (err as Error).message,
      });
      throw this.mapProviderError(err);
    }
  }

  private mapProviderError(err: unknown): Error {
    if (err instanceof HttpException) return err;
    if (err instanceof ProviderHttpError) {
      return new HttpException(
        { code: 'AI_PROVIDER_ERROR', message: err.message },
        err.statusCode >= 400 && err.statusCode < 600 ? err.statusCode : HttpStatus.BAD_GATEWAY,
      );
    }
    return new HttpException(
      { code: 'AI_GATEWAY_ERROR', message: (err as Error).message || 'AI processing failed.' },
      HttpStatus.BAD_GATEWAY,
    );
  }
}
