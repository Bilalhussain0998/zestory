import { Injectable, Logger } from '@nestjs/common';
import { loadBackendConfig } from '../common/config/env.config';
import { ServerPromptDefinition } from '../prompts/server-prompt-registry';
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

export interface AiProviderExecutionMeta {
  providerId: string;
  modelId: string;
  promptTokens: number | null;
  completionTokens: number | null;
}

export class ProviderHttpError extends Error {
  constructor(
    public readonly statusCode: number,
    public readonly retryable: boolean,
    message: string,
  ) {
    super(message);
  }
}

export function extractJsonObjectFromText(rawText: string): any {
  const cleaned = rawText.trim();
  try {
    return JSON.parse(cleaned);
  } catch {
    const fenceMatch = cleaned.match(/```(?:json)?\s*([\s\S]*?)```/i);
    if (fenceMatch?.[1]) {
      return JSON.parse(fenceMatch[1].trim());
    }
    const firstBrace = cleaned.indexOf('{');
    const lastBrace = cleaned.lastIndexOf('}');
    if (firstBrace >= 0 && lastBrace > firstBrace) {
      return JSON.parse(cleaned.slice(firstBrace, lastBrace + 1));
    }
    throw new Error('Provider returned non-JSON output');
  }
}

async function fetchWithTimeoutAndRetry(
  url: string,
  init: RequestInit,
  timeoutMs: number,
  maxRetries: number,
  externalSignal?: AbortSignal,
): Promise<Response> {
  let attempt = 0;
  let lastError: unknown;
  while (attempt <= maxRetries) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    const onExternalAbort = () => controller.abort();
    externalSignal?.addEventListener('abort', onExternalAbort, { once: true });

    try {
      const response = await fetch(url, { ...init, signal: controller.signal });
      clearTimeout(timer);
      externalSignal?.removeEventListener('abort', onExternalAbort);

      if (response.ok) return response;
      const retryable = response.status === 429 || response.status >= 500;
      if (!retryable || attempt >= maxRetries) {
        throw new ProviderHttpError(response.status, retryable, `Upstream HTTP ${response.status}`);
      }
      lastError = new ProviderHttpError(response.status, true, `Upstream HTTP ${response.status}`);
    } catch (err) {
      clearTimeout(timer);
      externalSignal?.removeEventListener('abort', onExternalAbort);
      if (err instanceof ProviderHttpError && !err.retryable) throw err;
      lastError = err;
      if (attempt >= maxRetries) throw err;
    }

    const backoffMs = Math.min(350 * Math.pow(2, attempt), 4000);
    await new Promise((r) => setTimeout(r, backoffMs));
    attempt += 1;
  }
  throw lastError;
}

@Injectable()
export class NemotronVisionServerAdapter {
  private readonly logger = new Logger(NemotronVisionServerAdapter.name);

  isConfigured(): boolean {
    const cfg = loadBackendConfig();
    return Boolean(cfg.nemotronApiKey && cfg.nemotronModelId && cfg.nemotronEndpoint);
  }

  getModelId(): string {
    return loadBackendConfig().nemotronModelId;
  }

  /**
   * Verified NVIDIA NIM Chat/Vision API integration (https://integrate.api.nvidia.com/v1/chat/completions)
   * Default model: nvidia/nemotron-nano-12b-v2-vl (or NEMOTRON_MODEL_ID override).
   */
  async recognize(
    ctx: RequestContext,
    dto: VisionRecognizeDto,
    prompt: ServerPromptDefinition,
  ): Promise<{ payload: any; meta: AiProviderExecutionMeta }> {
    const cfg = loadBackendConfig();
    if (!this.isConfigured()) {
      throw new Error('NVIDIA Nemotron Vision credentials are not configured on the server.');
    }

    const mime = dto.mimeType || 'image/jpeg';
    if (!['image/jpeg', 'image/png', 'image/webp'].includes(mime)) {
      throw new ProviderHttpError(400, false, `Unsupported image MIME type: ${mime}`);
    }

    const contentParts: Array<Record<string, unknown>> = [
      {
        type: 'text',
        text: JSON.stringify({
          task: 'Identify visible foods and packaged labels conservatively without fabricating bounding boxes.',
          localeCode: dto.localeCode,
          includePackagedLabelExtraction: dto.includePackagedLabelExtraction,
          expectedJsonShape: {
            detections: [
              {
                detectionId: 'string',
                candidateFoodNames: ['string'],
                normalizedIdentity: 'string',
                confidenceClassification: 'HIGH | NEEDS_CONFIRMATION | UNCERTAIN',
                explanation: 'string',
                confirmationRequired: 'boolean',
              },
            ],
          },
        }),
      },
    ];

    if (dto.imageBase64) {
      const approxBytes = Math.ceil((dto.imageBase64.length * 3) / 4);
      if (approxBytes > 6 * 1024 * 1024) {
        throw new ProviderHttpError(413, false, 'Image payload exceeds 6 MB vision input limit.');
      }
      contentParts.push({
        type: 'image_url',
        image_url: { url: `data:${mime};base64,${dto.imageBase64}` },
      });
    }

    const res = await fetchWithTimeoutAndRetry(
      cfg.nemotronEndpoint,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${cfg.nemotronApiKey}`,
          'X-Request-Id': ctx.requestId,
        },
        body: JSON.stringify({
          model: cfg.nemotronModelId,
          messages: [
            { role: 'system', content: prompt.systemInstructions },
            { role: 'user', content: contentParts },
          ],
          max_tokens: 1024,
          temperature: 0.2,
          stream: false,
        }),
      },
      18_000,
      1,
      ctx.abortSignal,
    );

    const rawBody: any = await res.json();
    const messageText: string = rawBody?.choices?.[0]?.message?.content ?? '';
    const parsed = extractJsonObjectFromText(messageText);
    const usage = rawBody?.usage;
    this.logger.debug(`Nemotron response received for ${ctx.requestId}`);

    return {
      payload: parsed,
      meta: {
        providerId: 'nvidia-nemotron-vision',
        modelId: cfg.nemotronModelId,
        promptTokens: typeof usage?.prompt_tokens === 'number' ? usage.prompt_tokens : null,
        completionTokens: typeof usage?.completion_tokens === 'number' ? usage.completion_tokens : null,
      },
    };
  }
}

@Injectable()
export class ObjectDetectionServerAdapter {
  isConfigured(): boolean {
    return Boolean(loadBackendConfig().objectDetectorEndpoint);
  }

  async detectTrackedRegions(ctx: RequestContext, imageBase64: string, frameIndex: number) {
    const cfg = loadBackendConfig();
    if (!this.isConfigured()) {
      return { status: 'NOT_CONFIGURED', regions: [], requestId: ctx.requestId };
    }
    const approxBytes = Math.ceil((imageBase64.length * 3) / 4);
    if (approxBytes > 6 * 1024 * 1024) {
      throw new ProviderHttpError(413, false, 'Image payload exceeds 6 MB object detection limit.');
    }
    const headers: Record<string, string> = { 'Content-Type': 'application/json', 'X-Request-Id': ctx.requestId };
    if (cfg.objectDetectorApiKey) headers.Authorization = `Bearer ${cfg.objectDetectorApiKey}`;
    const res = await fetchWithTimeoutAndRetry(
      cfg.objectDetectorEndpoint,
      {
        method: 'POST',
        headers,
        body: JSON.stringify({ frameIndex, imageBase64 }),
      },
      5000,
      1,
      ctx.abortSignal,
    );
    return res.json();
  }
}

@Injectable()
export class ErnieRecipeServerAdapter {
  isConfigured(): boolean {
    const cfg = loadBackendConfig();
    return Boolean(cfg.ernieApiKey && cfg.ernieModelId && cfg.ernieEndpoint);
  }

  getModelId(): string {
    return loadBackendConfig().ernieModelId;
  }

  /**
   * Verified Baidu Qianfan V2 OpenAI-compatible Chat Completions endpoint:
   * https://qianfan.baidubce.com/v2/chat/completions
   * Parameter ID: ernie-5.5-flash-preview (overridable via ERNIE_MODEL_ID).
   * Never silently substitutes another model under ERNIE 5.5 identity.
   */
  private async callErnieChat(
    ctx: RequestContext,
    prompt: ServerPromptDefinition,
    userPayload: Record<string, unknown>,
  ): Promise<{ parsed: any; meta: AiProviderExecutionMeta }> {
    const cfg = loadBackendConfig();
    if (!this.isConfigured()) {
      throw new Error('ERNIE 5.5 credentials are not configured on the server.');
    }

    const res = await fetchWithTimeoutAndRetry(
      cfg.ernieEndpoint,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${cfg.ernieApiKey}`,
          'X-Request-Id': ctx.requestId,
        },
        body: JSON.stringify({
          model: cfg.ernieModelId,
          messages: [
            { role: 'system', content: `${prompt.systemInstructions} Output strictly valid JSON with no markdown commentary.` },
            { role: 'user', content: JSON.stringify(userPayload) },
          ],
          stream: false,
          temperature: 0.35,
          max_tokens: 2048,
        }),
      },
      22_000,
      2,
      ctx.abortSignal,
    );

    const rawBody: any = await res.json();
    const content: string = rawBody?.choices?.[0]?.message?.content ?? '';
    const parsed = extractJsonObjectFromText(content);
    const usage = rawBody?.usage;

    return {
      parsed,
      meta: {
        providerId: 'ernie-5-5',
        modelId: cfg.ernieModelId,
        promptTokens: typeof usage?.prompt_tokens === 'number' ? usage.prompt_tokens : null,
        completionTokens: typeof usage?.completion_tokens === 'number' ? usage.completion_tokens : null,
      },
    };
  }

  generate(ctx: RequestContext, dto: GenerateRecipeDto, prompt: ServerPromptDefinition) {
    return this.callErnieChat(ctx, prompt, { task: 'generate_recipe', request: dto });
  }

  edit(ctx: RequestContext, dto: EditRecipeDto, prompt: ServerPromptDefinition) {
    return this.callErnieChat(ctx, prompt, { task: 'edit_recipe', request: dto });
  }

  substitute(ctx: RequestContext, dto: SubstituteDto, prompt: ServerPromptDefinition) {
    return this.callErnieChat(ctx, prompt, { task: 'suggest_substitutions', request: dto });
  }

  translate(ctx: RequestContext, dto: TranslateRecipeDto, prompt: ServerPromptDefinition) {
    return this.callErnieChat(ctx, prompt, { task: 'translate_recipe', request: dto });
  }

  answerCookingQuestion(ctx: RequestContext, dto: CookingQuestionDto, prompt: ServerPromptDefinition) {
    return this.callErnieChat(ctx, prompt, { task: 'cooking_assistant', request: dto });
  }
}

@Injectable()
export class VisualGuidanceServerAdapter {
  isConfigured(): boolean {
    const cfg = loadBackendConfig();
    return Boolean(cfg.visualImageApiKey && cfg.visualImageEndpoint);
  }

  async generateVisualGuidance(ctx: RequestContext, dto: VisualGuidanceDto) {
    const cfg = loadBackendConfig();
    if (!this.isConfigured()) {
      return {
        status: 'NOT_CONFIGURED',
        recipeId: dto.recipeId,
        stepNumber: dto.stepNumber ?? null,
        imageUrl: null,
        message: 'Visual image provider awaits VISUAL_IMAGE_PROVIDER_KEY & VISUAL_IMAGE_ENDPOINT configuration.',
      };
    }
    const res = await fetchWithTimeoutAndRetry(
      cfg.visualImageEndpoint,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${cfg.visualImageApiKey}`,
          'X-Request-Id': ctx.requestId,
        },
        body: JSON.stringify(dto),
      },
      25_000,
      1,
      ctx.abortSignal,
    );
    return res.json();
  }
}

@Injectable()
export class ServerProviderRegistry {
  constructor(
    private readonly vision: NemotronVisionServerAdapter,
    private readonly detector: ObjectDetectionServerAdapter,
    private readonly recipe: ErnieRecipeServerAdapter,
    private readonly visualGuidance: VisualGuidanceServerAdapter,
  ) {}

  getVisionAdapter() {
    return this.vision;
  }

  getObjectDetectorAdapter() {
    return this.detector;
  }

  getRecipeAdapter() {
    return this.recipe;
  }

  getVisualGuidanceAdapter() {
    return this.visualGuidance;
  }
}
