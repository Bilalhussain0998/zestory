import { HttpApiError, jsonResponse, optionalAuth, readJsonBody, requireAuth } from '../router.ts';
import {
  extractJsonObjectFromText,
  normalizeAndValidateRecipeJson,
  normalizeAndValidateVisionJson,
  validateRecipeSafety,
} from '../safety.ts';
import type { RequestMeta, WorkerEnv } from '../types.ts';

const DEFAULT_VISION_RACE_MODELS = [
  'google/gemma-4-26b-a4b-it:free',
  'google/gemma-3-27b-it:free',
  'google/gemma-3-12b-it:free',
  'meta/muse-ember-1.1:free',
  'nvidia/nemotron-3.5-super-vl:free',
];

const DEFAULT_RECIPE_RACE_MODELS = [
  'google/gemma-4-26b-a4b-it:free',
  'google/gemma-4-31b-it:free',
  'meta/muse-ember-1.1:free',
  'nvidia/nemotron-3.5-lightning:free',
  'z-ai/glm-5.3:free',
  'openrouter/free',
];

const DEAD_MODEL_TTL_MS = 10 * 60_000;
const CATALOG_CACHE_TTL_MS = 15 * 60_000;
const deadModelUntil = new Map<string, number>();
let cachedLiveCatalog: { fetchedAt: number; vision: string[]; text: string[] } | null = null;

interface OpenRouterRaceOptions {
  maxTokens?: number;
  primaryTimeoutMs?: number;
  fallbackTimeoutMs?: number;
  disableReasoning?: boolean;
}

function isModelMarkedDead(model: string, now = Date.now()): boolean {
  const until = deadModelUntil.get(model);
  if (!until) return false;
  if (now > until) {
    deadModelUntil.delete(model);
    return false;
  }
  return true;
}

function buildCandidateModelPool(
  primarySingle: string | undefined,
  configuredCsv: string | undefined,
  defaults: string[],
  liveCached: string[] = [],
): string[] {
  const fromCsv = (configuredCsv ?? '')
    .split(',')
    .map((m) => m.trim())
    .filter(Boolean);
  const rawList = [
    ...(primarySingle?.trim() ? [primarySingle.trim()] : []),
    ...fromCsv,
    ...liveCached,
    ...defaults,
  ];
  const seen = new Set<string>();
  const unique: string[] = [];
  for (const m of rawList) {
    if (!seen.has(m)) {
      seen.add(m);
      unique.push(m);
    }
  }
  const now = Date.now();
  const active = unique.filter((m) => !isModelMarkedDead(m, now));
  const pool = active.length > 0 ? active : unique;
  return pool.slice(0, 6);
}

interface OpenRouterSuccess<T> {
  model: string;
  parsed: T;
  promptTokens: number | null;
  completionTokens: number | null;
}

function extractAssistantMessageText(raw: {
  choices?: Array<{
    message?: {
      content?: string | Array<{ type?: string; text?: string }>;
      reasoning?: string;
    };
  }>;
}): string {
  const msg = raw.choices?.[0]?.message;
  if (!msg) return '';
  if (typeof msg.content === 'string' && msg.content.trim()) {
    return msg.content;
  }
  if (Array.isArray(msg.content)) {
    const joined = msg.content
      .map((part) => (typeof part?.text === 'string' ? part.text : ''))
      .filter(Boolean)
      .join('\n')
      .trim();
    if (joined) return joined;
  }
  if (typeof msg.reasoning === 'string' && msg.reasoning.trim()) {
    return msg.reasoning;
  }
  return '';
}

async function discoverLiveFreeOpenRouterModels(
  env: WorkerEnv,
  fetchImpl: typeof fetch,
): Promise<{ vision: string[]; text: string[] } | null> {
  const endpoint = (env.OPENROUTER_API_ENDPOINT ?? 'https://openrouter.ai/api/v1/chat/completions').trim();
  if (!endpoint.includes('openrouter.ai')) return null;

  const now = Date.now();
  if (cachedLiveCatalog && now - cachedLiveCatalog.fetchedAt < CATALOG_CACHE_TTL_MS) {
    return cachedLiveCatalog;
  }

  const modelsUrl = endpoint.replace(/\/chat\/completions\/?$/, '/models');
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort('catalog-timeout'), 3_500);
  try {
    const res = await fetchImpl(modelsUrl, {
      method: 'GET',
      signal: controller.signal,
      headers: { Accept: 'application/json' },
    });
    if (!res.ok) return null;
    const payload = (await res.json()) as {
      data?: Array<{
        id?: string;
        architecture?: { input_modalities?: string[]; modality?: string };
      }>;
    };
    const entries = Array.isArray(payload?.data) ? payload.data : [];
    const freeEntries = entries.filter((m) => {
      const id = typeof m.id === 'string' ? m.id : '';
      return id.endsWith(':free') && !id.includes('~') && !id.includes('toolcall') && id !== 'openrouter/free';
    });
    const vision = freeEntries
      .filter((m) => {
        const mods = m.architecture?.input_modalities ?? [];
        const modStr = m.architecture?.modality ?? '';
        return mods.includes('image') || modStr.includes('image');
      })
      .map((m) => m.id!)
      .slice(0, 6);
    const text = freeEntries.map((m) => m.id!).slice(0, 8);
    if (vision.length === 0 && text.length === 0) return null;
    cachedLiveCatalog = { fetchedAt: now, vision, text };
    return cachedLiveCatalog;
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

async function callSingleOpenRouter<T>(
  env: WorkerEnv,
  model: string,
  messages: unknown[],
  requestId: string,
  validator: (parsed: Record<string, unknown>) => T,
  signal: AbortSignal,
  fetchImpl: typeof fetch = fetch,
  timeoutMs = 18_000,
  maxTokens = 4096,
  disableReasoning = false,
): Promise<OpenRouterSuccess<T>> {
  const apiKey = (env.OPENROUTER_API_KEY ?? '').trim();
  const endpoint = (env.OPENROUTER_API_ENDPOINT ?? 'https://openrouter.ai/api/v1/chat/completions').trim();
  const timeoutController = new AbortController();
  const onParentAbort = () => timeoutController.abort(signal.reason);
  if (signal.aborted) {
    timeoutController.abort(signal.reason);
  } else {
    signal.addEventListener('abort', onParentAbort, { once: true });
  }
  const timer = setTimeout(() => timeoutController.abort('timeout'), timeoutMs);

  const requestBody: Record<string, unknown> = {
    model,
    messages,
    temperature: 0.2,
    max_tokens: maxTokens,
  };
  if (disableReasoning) {
    requestBody.reasoning = { effort: 'none', exclude: true };
  }

  try {
    const res = await fetchImpl(endpoint, {
      method: 'POST',
      signal: timeoutController.signal,
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${apiKey}`,
        'HTTP-Referer': env.OPENROUTER_SITE_URL || 'https://zestory.app',
        'X-Title': 'Zestory AI Gateway',
        'X-Request-Id': requestId,
      },
      body: JSON.stringify(requestBody),
    });

    if (!res.ok) {
      const status = res.status;
      const errSnippet = await res.text().catch(() => '');
      if (status === 404 || (status === 400 && /valid model|no endpoints/i.test(errSnippet))) {
        deadModelUntil.set(model, Date.now() + DEAD_MODEL_TTL_MS);
      }
      throw new HttpApiError(
        status === 429 ? 429 : 502,
        'AI_UPSTREAM_ERROR',
        `${model} HTTP ${status}${errSnippet ? `: ${errSnippet.slice(0, 140)}` : ''}`,
      );
    }

    const raw = (await res.json()) as {
      model?: string;
      choices?: Array<{
        message?: {
          content?: string | Array<{ type?: string; text?: string }>;
          reasoning?: string;
        };
      }>;
      usage?: { prompt_tokens?: number; completion_tokens?: number };
    };
    const content = extractAssistantMessageText(raw);
    const parsedJson = extractJsonObjectFromText(content);
    const validated = validator(parsedJson);
    const resolvedModel = typeof raw.model === 'string' && raw.model.trim() ? raw.model.trim() : model;
    return {
      model: resolvedModel,
      parsed: validated,
      promptTokens: typeof raw.usage?.prompt_tokens === 'number' ? raw.usage.prompt_tokens : null,
      completionTokens: typeof raw.usage?.completion_tokens === 'number' ? raw.usage.completion_tokens : null,
    };
  } finally {
    clearTimeout(timer);
    signal.removeEventListener('abort', onParentAbort);
  }
}

async function runSingleRaceBatch<T>(
  env: WorkerEnv,
  candidateModels: string[],
  messages: unknown[],
  requestId: string,
  validator: (parsed: Record<string, unknown>) => T,
  fetchImpl: typeof fetch,
  timeoutMs = 18_000,
  maxTokens = 4096,
  disableReasoning = false,
): Promise<OpenRouterSuccess<T>> {
  const controllers = candidateModels.map(() => new AbortController());
  const attempts = candidateModels.map((model, idx) =>
    callSingleOpenRouter(
      env,
      model,
      messages,
      `${requestId}:m${idx}`,
      validator,
      controllers[idx].signal,
      fetchImpl,
      timeoutMs,
      maxTokens,
      disableReasoning,
    ).then((winner) => {
      controllers.forEach((ctrl, j) => {
        if (j !== idx && !ctrl.signal.aborted) {
          ctrl.abort('faster-model-won');
        }
      });
      return winner;
    }),
  );

  return await Promise.any(attempts);
}

function foldSystemIntoUserMessages(messages: unknown[]): unknown[] {
  if (!Array.isArray(messages) || messages.length < 2) return messages;
  const first = messages[0] as { role?: string; content?: unknown } | undefined;
  const second = messages[1] as { role?: string; content?: unknown } | undefined;
  if (first?.role !== 'system' || typeof first.content !== 'string' || second?.role !== 'user') {
    return messages;
  }
  const sysText = first.content;
  if (typeof second.content === 'string') {
    return [
      {
        role: 'user',
        content: `${sysText}\n\nRequest:\n${second.content}`,
      },
      ...messages.slice(2),
    ];
  }
  if (Array.isArray(second.content)) {
    return [
      {
        role: 'user',
        content: [{ type: 'text', text: sysText }, ...second.content],
      },
      ...messages.slice(2),
    ];
  }
  return messages;
}

/**
 * Hedged parallel multi-model race: fires all candidate OpenRouter models concurrently
 * and resolves immediately with whichever valid model produces a schema-compliant answer fastest,
 * aborting all slower in-flight model calls right away.
 * If the primary race fails (404, 400, malformed JSON, timeout, etc.), falls back to live :free
 * catalog discovery plus `openrouter/free`.
 */
async function raceOpenRouterModels<T>(
  env: WorkerEnv,
  candidateModels: string[],
  messages: unknown[],
  requestId: string,
  validator: (parsed: Record<string, unknown>) => T,
  fetchImpl: typeof fetch = fetch,
  capabilityKind: 'vision' | 'text' = 'text',
  options: OpenRouterRaceOptions = {},
): Promise<OpenRouterSuccess<T>> {
  const maxTokens = options.maxTokens ?? 4096;
  const primaryTimeoutMs = options.primaryTimeoutMs ?? 18_000;
  const fallbackTimeoutMs = options.fallbackTimeoutMs ?? 14_000;
  const disableReasoning = options.disableReasoning ?? false;

  try {
    return await runSingleRaceBatch(
      env,
      candidateModels,
      messages,
      requestId,
      validator,
      fetchImpl,
      primaryTimeoutMs,
      maxTokens,
      disableReasoning,
    );
  } catch (aggErr) {
    const errors = aggErr instanceof AggregateError ? aggErr.errors : [aggErr];
    const allRateLimited =
      errors.length > 0 && errors.every((e) => e instanceof HttpApiError && e.status === 429);

    if (!allRateLimited || !candidateModels.includes('openrouter/free')) {
      cachedLiveCatalog = null;
      const catalog = allRateLimited ? null : await discoverLiveFreeOpenRouterModels(env, fetchImpl);
      const discovered = capabilityKind === 'vision' ? catalog?.vision ?? [] : catalog?.text ?? [];
      const fallbackSet = new Set<string>();
      for (const m of discovered) {
        if (!candidateModels.includes(m)) fallbackSet.add(m);
      }
      if (!candidateModels.includes('openrouter/free')) {
        fallbackSet.add('openrouter/free');
      }
      const fallbackModels = Array.from(fallbackSet).slice(0, 5);
      if (fallbackModels.length > 0) {
        const systemRejected = errors.some(
          (e) => e instanceof Error && /developer instruction|system role|role.*system/i.test(e.message),
        );
        const reasoningRejected = errors.some(
          (e) => e instanceof Error && /reasoning/i.test(e.message),
        );
        const fallbackMessages = systemRejected ? foldSystemIntoUserMessages(messages) : messages;
        try {
          return await runSingleRaceBatch(
            env,
            fallbackModels,
            fallbackMessages,
            `${requestId}:live`,
            validator,
            fetchImpl,
            fallbackTimeoutMs,
            maxTokens,
            disableReasoning && !reasoningRejected,
          );
        } catch (retryErr) {
          const retryErrors = retryErr instanceof AggregateError ? retryErr.errors : [retryErr];
          const firstRetryErr = retryErrors[0] as Error | undefined;
          throw new HttpApiError(
            502,
            'AI_RACE_FAILED',
            firstRetryErr?.message || 'All OpenRouter fallback models failed.',
          );
        }
      }
    }

    const httpErr = errors.find((e): e is HttpApiError => e instanceof HttpApiError);
    const lastErr = errors[0] as Error | undefined;
    if (httpErr && allRateLimited) {
      throw httpErr;
    }
    throw new HttpApiError(
      502,
      'AI_RACE_FAILED',
      lastErr?.message || 'All OpenRouter candidate models failed or timed out.',
    );
  }
}

async function logAiUsage(
  env: WorkerEnv,
  entry: {
    userId: string | null;
    requestId: string;
    traceId: string;
    capability: string;
    modelIdentifier: string;
    latencyMs: number;
    promptTokens: number | null;
    completionTokens: number | null;
    success: boolean;
    errorCode?: string;
  },
) {
  try {
    await env.DB.prepare(
      `INSERT INTO ai_usage_logs (
        id, user_id, request_id, trace_id, capability, provider_id, model_identifier,
        latency_ms, prompt_tokens, completion_tokens, cache_hit, success, error_code, created_at
      ) VALUES (?, ?, ?, ?, ?, 'openrouter', ?, ?, ?, ?, 0, ?, ?, ?)`,
    )
      .bind(
        `aiu_${crypto.randomUUID().slice(0, 12)}`,
        entry.userId,
        entry.requestId,
        entry.traceId,
        entry.capability,
        entry.modelIdentifier,
        entry.latencyMs,
        entry.promptTokens,
        entry.completionTokens,
        entry.success ? 1 : 0,
        entry.errorCode ?? null,
        Date.now(),
      )
      .run();
  } catch {
    // Non-fatal telemetry failure must not mask AI gateway responses.
  }
}

export async function handleAiGatewayRoutes(
  method: string,
  subPath: string,
  request: Request,
  env: WorkerEnv,
  meta: RequestMeta,
  fetchImpl: typeof fetch = fetch,
): Promise<Response | null> {
  const apiKey = (env.OPENROUTER_API_KEY ?? '').trim();
  const visionCandidates = buildCandidateModelPool(
    env.OPENROUTER_VISION_MODEL,
    env.OPENROUTER_VISION_MODELS,
    DEFAULT_VISION_RACE_MODELS,
    cachedLiveCatalog?.vision ?? [],
  );
  const recipeCandidates = buildCandidateModelPool(
    env.OPENROUTER_RECIPE_MODEL,
    env.OPENROUTER_RECIPE_MODELS,
    DEFAULT_RECIPE_RACE_MODELS,
    cachedLiveCatalog?.text ?? [],
  );
  const configured = apiKey.length > 0;

  if (method === 'GET' && subPath === '/api/v1/ai-gateway/status') {
    return jsonResponse({
      gateway: 'cloudflare-workers-openrouter',
      routingStrategy: 'fastest-valid-parallel-race',
      providers: [
        {
          providerId: 'openrouter-vision-race',
          via: 'openrouter',
          configured,
          modelId: visionCandidates[0],
          candidateModels: visionCandidates,
          status: configured ? 'READY' : 'NOT_CONFIGURED',
        },
        {
          providerId: 'openrouter-recipe-race',
          via: 'openrouter',
          configured,
          modelId: recipeCandidates[0],
          candidateModels: recipeCandidates,
          status: configured ? 'READY' : 'NOT_CONFIGURED',
        },
      ],
    });
  }

  if (method === 'GET' && subPath === '/api/v1/ai-gateway/usage') {
    const user = await requireAuth(request, env);
    const rows = await env.DB.prepare(
      `SELECT capability, model_identifier, latency_ms, prompt_tokens, completion_tokens, success, created_at
       FROM ai_usage_logs WHERE user_id = ? ORDER BY created_at DESC LIMIT 50`,
    )
      .bind(user.userId)
      .all();
    return jsonResponse({ userId: user.userId, recentCalls: rows.results });
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/vision/recognize') {
    const user = await optionalAuth(request, env);
    const body = await readJsonBody<{
      frameDigest?: string;
      localeCode?: string;
      includePackagedLabelExtraction?: boolean;
      mimeType?: string;
      imageBase64?: string;
    }>(request);

    if (!configured) {
      return jsonResponse({
        status: 'NOT_CONFIGURED',
        providerId: 'openrouter',
        modelId: visionCandidates[0],
        requestId: meta.requestId,
        traceId: meta.correlationId,
        message: 'OPENROUTER_API_KEY secret is not configured on Cloudflare Worker.',
      });
    }
    if (!body.imageBase64) {
      throw new HttpApiError(400, 'IMAGE_REQUIRED', 'imageBase64 is required.');
    }
    const mime = body.mimeType || 'image/jpeg';
    if (!['image/jpeg', 'image/png', 'image/webp'].includes(mime)) {
      throw new HttpApiError(400, 'UNSUPPORTED_MIME_TYPE', `Unsupported image MIME type: ${mime}`);
    }

    const started = Date.now();
    try {
      const winner = await raceOpenRouterModels(
        env,
        visionCandidates,
        [
          {
            role: 'system',
            content:
              'You identify visible food ingredients, groceries, and dishes in photos. Respond with STRICT valid JSON only: {"detections":[{"detectionId":"det_1","candidateFoodNames":["Tomato"],"normalizedIdentity":"tomato","confidenceClassification":"HIGH","explanation":"Visible red tomato","confirmationRequired":false}]}. If no food or ingredients are visible in the photo, return {"detections":[]}. Never include boundingBox coordinates or markdown.',
          },
          {
            role: 'user',
            content: [
              {
                type: 'text',
                text: `Locale: ${body.localeCode ?? 'en-US'}. Packaged labels: ${Boolean(body.includePackagedLabelExtraction)}.`,
              },
              {
                type: 'image_url',
                image_url: { url: `data:${mime};base64,${body.imageBase64}` },
              },
            ],
          },
        ],
        meta.requestId,
        (rawParsed) => normalizeAndValidateVisionJson(rawParsed),
        fetchImpl,
        'vision',
        {
          maxTokens: 700,
          primaryTimeoutMs: 10_000,
          fallbackTimeoutMs: 10_000,
          disableReasoning: true,
        },
      );

      await logAiUsage(env, {
        userId: user?.userId ?? null,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'FOOD_RECOGNITION',
        modelIdentifier: winner.model,
        latencyMs: Date.now() - started,
        promptTokens: winner.promptTokens,
        completionTokens: winner.completionTokens,
        success: true,
      });

      return jsonResponse({
        status: 'OK',
        requestId: meta.requestId,
        traceId: meta.correlationId,
        winningModel: winner.model,
        modelProvider: `OpenRouter (${winner.model})`,
        detections: winner.parsed.detections,
      });
    } catch (err) {
      await logAiUsage(env, {
        userId: user?.userId ?? null,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'FOOD_RECOGNITION',
        modelIdentifier: visionCandidates.join('|'),
        latencyMs: Date.now() - started,
        promptTokens: null,
        completionTokens: null,
        success: false,
        errorCode: (err as Error).message,
      });
      if (err instanceof HttpApiError) throw err;
      throw new HttpApiError(502, 'AI_VISION_FAILED', (err as Error).message);
    }
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/vision/objects') {
    await optionalAuth(request, env);
    return jsonResponse({
      status: 'NOT_CONFIGURED',
      providerId: 'zestory-object-detector',
      detections: [],
      message: 'On-device bounding boxes are handled locally; separate server object detector not configured.',
    });
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/recipes/generate') {
    const user = await optionalAuth(request, env);
    const body = await readJsonBody<{
      allergies?: string[];
      strictDietaryTags?: string[];
      [key: string]: unknown;
    }>(request);

    if (!configured) {
      return jsonResponse({
        status: 'NOT_CONFIGURED',
        providerId: 'openrouter',
        modelId: recipeCandidates[0],
        message: 'OPENROUTER_API_KEY secret is not configured on Cloudflare Worker.',
      });
    }

    const started = Date.now();
    try {
      const winner = await raceOpenRouterModels(
        env,
        recipeCandidates,
        [
          {
            role: 'system',
            content:
              'You are Zestory AI Chef. Respond with ONE single valid JSON object ONLY (no markdown, no explanation, no extra text before or after JSON) with keys: id, title, description, cuisine, mealType (BREAKFAST|LUNCH|DINNER|SNACK|DESSERT), difficulty (EASY|MEDIUM|HARD), prepMinutes, cookMinutes, servingCount, dietaryTags (string[]), equipment (string[]), ingredients ([{name, quantity, unit, preparationNote, isOptional}]), steps ([{stepNumber, title, instruction, durationMinutes, temperatureNote}]), nutrition ({caloriesPerServing, proteinGrams, carbsGrams, fatGrams}). If requestedDishName is casual or broad, invent a delicious chef-recommended dish matching availableIngredients (or wholesome pantry staples if none). Strictly avoid all allergies and obey strictDietaryTags.',
          },
          { role: 'user', content: JSON.stringify(body) },
        ],
        meta.requestId,
        (rawParsed) => normalizeAndValidateRecipeJson(rawParsed),
        fetchImpl,
        'text',
      );

      const normalized = winner.parsed;
      const safety = validateRecipeSafety(
        normalized as { ingredients?: Array<{ name?: string; normalizedKey?: string }> },
        body.allergies ?? [],
        body.strictDietaryTags ?? [],
      );
      if (!safety.approved) {
        throw new HttpApiError(422, 'SAFETY_BLOCKED', `Recipe blocked by safety rules: ${safety.blockers.join('; ')}`);
      }

      await logAiUsage(env, {
        userId: user?.userId ?? null,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'RECIPE_GENERATION',
        modelIdentifier: winner.model,
        latencyMs: Date.now() - started,
        promptTokens: winner.promptTokens,
        completionTokens: winner.completionTokens,
        success: true,
      });
      return jsonResponse({
        ...normalized,
        winningModel: winner.model,
        modelProvider: `OpenRouter (${winner.model})`,
        safetyReport: safety,
      });
    } catch (err) {
      await logAiUsage(env, {
        userId: user?.userId ?? null,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'RECIPE_GENERATION',
        modelIdentifier: recipeCandidates.join('|'),
        latencyMs: Date.now() - started,
        promptTokens: null,
        completionTokens: null,
        success: false,
        errorCode: (err as Error).message,
      });
      if (err instanceof HttpApiError) throw err;
      throw new HttpApiError(502, 'AI_GENERATION_FAILED', (err as Error).message);
    }
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/recipes/edit') {
    const user = await optionalAuth(request, env);
    const body = await readJsonBody<{ allergies?: string[]; strictDietaryTags?: string[] }>(request);
    if (!configured) {
      return jsonResponse({ status: 'NOT_CONFIGURED', message: 'OPENROUTER_API_KEY not configured.' });
    }
    const started = Date.now();
    try {
      const winner = await raceOpenRouterModels(
        env,
        recipeCandidates,
        [
          {
            role: 'system',
            content:
              'Apply only the requested selective edit to recipeSnapshot. Return STRICT JSON only with { "editSummary": string, "updatedRecipe": { ...full Zestory recipe JSON... } }.',
          },
          { role: 'user', content: JSON.stringify(body) },
        ],
        meta.requestId,
        (rawParsed) => {
          const updatedRecipe = normalizeAndValidateRecipeJson(
            ((rawParsed.updatedRecipe as Record<string, unknown>) ?? rawParsed) as Record<string, unknown>,
          );
          return {
            editSummary:
              typeof rawParsed.editSummary === 'string' ? rawParsed.editSummary : 'Updated recipe selectively',
            updatedRecipe,
          };
        },
        fetchImpl,
        'text',
      );
      const safety = validateRecipeSafety(
        winner.parsed.updatedRecipe as { ingredients?: Array<{ name?: string }> },
        body.allergies ?? [],
        body.strictDietaryTags ?? [],
      );
      if (!safety.approved) {
        throw new HttpApiError(422, 'SAFETY_BLOCKED', `Edited recipe blocked: ${safety.blockers.join('; ')}`);
      }
      await logAiUsage(env, {
        userId: user?.userId ?? null,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'RECIPE_EDITING',
        modelIdentifier: winner.model,
        latencyMs: Date.now() - started,
        promptTokens: winner.promptTokens,
        completionTokens: winner.completionTokens,
        success: true,
      });
      return jsonResponse({
        editSummary: winner.parsed.editSummary,
        updatedRecipe: winner.parsed.updatedRecipe,
        winningModel: winner.model,
        modelProvider: `OpenRouter (${winner.model})`,
        safetyReport: safety,
      });
    } catch (err) {
      await logAiUsage(env, {
        userId: user?.userId ?? null,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'RECIPE_EDITING',
        modelIdentifier: recipeCandidates.join('|'),
        latencyMs: Date.now() - started,
        promptTokens: null,
        completionTokens: null,
        success: false,
        errorCode: (err as Error).message,
      });
      if (err instanceof HttpApiError) throw err;
      throw new HttpApiError(502, 'AI_EDIT_FAILED', (err as Error).message);
    }
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/recipes/substitute') {
    const user = await optionalAuth(request, env);
    const body = await readJsonBody<{ allergies?: string[]; strictDietaryTags?: string[] }>(request);
    if (!configured) {
      return jsonResponse({ status: 'NOT_CONFIGURED', message: 'OPENROUTER_API_KEY not configured.' });
    }
    const started = Date.now();
    try {
      const winner = await raceOpenRouterModels(
        env,
        recipeCandidates,
        [
          {
            role: 'system',
            content:
              'Suggest safe ingredient substitutes in STRICT JSON: { "options": [{ "substituteName": string, "replacementQuantity": number, "replacementUnit": string, "tasteImpact": string, "textureImpact": string, "cookingMethodImpact": string, "limitations": string }] }.',
          },
          { role: 'user', content: JSON.stringify(body) },
        ],
        meta.requestId,
        (rawParsed) => {
          if (!Array.isArray(rawParsed.options)) {
            throw new Error('Substitutions output missing options array');
          }
          return rawParsed.options as Array<Record<string, unknown>>;
        },
        fetchImpl,
        'text',
      );
      const safeOptions = winner.parsed.filter((opt) => {
        const check = validateRecipeSafety(
          { ingredients: [{ name: String(opt.substituteName ?? '') }] },
          body.allergies ?? [],
          body.strictDietaryTags ?? [],
        );
        return check.approved;
      });
      await logAiUsage(env, {
        userId: user?.userId ?? null,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'INGREDIENT_SUBSTITUTION',
        modelIdentifier: winner.model,
        latencyMs: Date.now() - started,
        promptTokens: winner.promptTokens,
        completionTokens: winner.completionTokens,
        success: true,
      });
      return jsonResponse({
        options: safeOptions,
        winningModel: winner.model,
        modelProvider: `OpenRouter (${winner.model})`,
      });
    } catch (err) {
      await logAiUsage(env, {
        userId: user?.userId ?? null,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'INGREDIENT_SUBSTITUTION',
        modelIdentifier: recipeCandidates.join('|'),
        latencyMs: Date.now() - started,
        promptTokens: null,
        completionTokens: null,
        success: false,
        errorCode: (err as Error).message,
      });
      if (err instanceof HttpApiError) throw err;
      throw new HttpApiError(502, 'AI_SUBSTITUTION_FAILED', (err as Error).message);
    }
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/recipes/translate') {
    const user = await optionalAuth(request, env);
    const body = await readJsonBody(request);
    if (!configured) {
      return jsonResponse({ status: 'NOT_CONFIGURED', message: 'OPENROUTER_API_KEY not configured.' });
    }
    const started = Date.now();
    try {
      const winner = await raceOpenRouterModels(
        env,
        recipeCandidates,
        [
          {
            role: 'system',
            content:
              'Translate recipe preserving exact quantities and ingredient count. Return STRICT JSON: { "translatedTitle": string, "translatedSubtitle": string, "translatedIngredients": [{ "name": string, "preparationNote": string }], "translatedSteps": [{ "title": string, "instruction": string }] }.',
          },
          { role: 'user', content: JSON.stringify(body) },
        ],
        meta.requestId,
        (rawParsed) => {
          if (typeof rawParsed.translatedTitle !== 'string' || !rawParsed.translatedTitle.trim()) {
            throw new Error('Translation output missing translatedTitle');
          }
          return rawParsed;
        },
        fetchImpl,
        'text',
      );
      await logAiUsage(env, {
        userId: user?.userId ?? null,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'RECIPE_TRANSLATION',
        modelIdentifier: winner.model,
        latencyMs: Date.now() - started,
        promptTokens: winner.promptTokens,
        completionTokens: winner.completionTokens,
        success: true,
      });
      return jsonResponse({
        ...winner.parsed,
        winningModel: winner.model,
        modelProvider: `OpenRouter (${winner.model})`,
      });
    } catch (err) {
      await logAiUsage(env, {
        userId: user?.userId ?? null,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'RECIPE_TRANSLATION',
        modelIdentifier: recipeCandidates.join('|'),
        latencyMs: Date.now() - started,
        promptTokens: null,
        completionTokens: null,
        success: false,
        errorCode: (err as Error).message,
      });
      if (err instanceof HttpApiError) throw err;
      throw new HttpApiError(502, 'AI_TRANSLATION_FAILED', (err as Error).message);
    }
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/assistant/cooking') {
    const user = await optionalAuth(request, env);
    const body = await readJsonBody(request);
    if (!configured) {
      return jsonResponse({ status: 'NOT_CONFIGURED', message: 'OPENROUTER_API_KEY not configured.' });
    }
    const started = Date.now();
    try {
      const winner = await raceOpenRouterModels(
        env,
        recipeCandidates,
        [
          {
            role: 'system',
            content:
              'Answer the step-specific cooking question concisely and safely. Return STRICT JSON: { "answer": string, "safetyGuidanceNote": string | null }.',
          },
          { role: 'user', content: JSON.stringify(body) },
        ],
        meta.requestId,
        (rawParsed) => {
          if (typeof rawParsed.answer !== 'string' || !rawParsed.answer.trim()) {
            throw new Error('Assistant output missing answer');
          }
          return rawParsed;
        },
        fetchImpl,
        'text',
      );
      await logAiUsage(env, {
        userId: user?.userId ?? null,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'COOKING_ASSISTANT',
        modelIdentifier: winner.model,
        latencyMs: Date.now() - started,
        promptTokens: winner.promptTokens,
        completionTokens: winner.completionTokens,
        success: true,
      });
      return jsonResponse({
        ...winner.parsed,
        winningModel: winner.model,
        modelProvider: `OpenRouter (${winner.model})`,
      });
    } catch (err) {
      await logAiUsage(env, {
        userId: user?.userId ?? null,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'COOKING_ASSISTANT',
        modelIdentifier: recipeCandidates.join('|'),
        latencyMs: Date.now() - started,
        promptTokens: null,
        completionTokens: null,
        success: false,
        errorCode: (err as Error).message,
      });
      if (err instanceof HttpApiError) throw err;
      throw new HttpApiError(502, 'AI_ASSISTANT_FAILED', (err as Error).message);
    }
  }

  return null;
}
