import { HttpApiError, jsonResponse, readJsonBody, requireAuth } from '../router.ts';
import {
  extractJsonObjectFromText,
  normalizeAndValidateRecipeJson,
  normalizeAndValidateVisionJson,
  validateRecipeSafety,
} from '../safety.ts';
import type { RequestMeta, WorkerEnv } from '../types.ts';

const DEFAULT_VISION_RACE_MODELS = [
  'nvidia/nemotron-nano-12b-v2-vl:free',
  'google/gemini-2.0-flash-exp:free',
  'google/gemma-3-27b-it:free',
  'qwen/qwen2.5-vl-32b-instruct:free',
  'meta-llama/llama-3.2-11b-vision-instruct:free',
];

const DEFAULT_RECIPE_RACE_MODELS = [
  'baidu/ernie-4.5-300b-a47b',
  'google/gemini-2.0-flash-exp:free',
  'qwen/qwen3-235b-a22b:free',
  'meta-llama/llama-3.3-70b-instruct:free',
  'mistralai/mistral-small-3.1-24b-instruct:free',
];

function buildCandidateModelPool(
  primarySingle: string | undefined,
  configuredCsv: string | undefined,
  defaults: string[],
): string[] {
  const fromCsv = (configuredCsv ?? '')
    .split(',')
    .map((m) => m.trim())
    .filter(Boolean);
  const rawList = [
    ...(primarySingle?.trim() ? [primarySingle.trim()] : []),
    ...fromCsv,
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
  return unique.slice(0, 5);
}

interface OpenRouterSuccess<T> {
  model: string;
  parsed: T;
  promptTokens: number | null;
  completionTokens: number | null;
}

async function callSingleOpenRouter<T>(
  env: WorkerEnv,
  model: string,
  messages: unknown[],
  requestId: string,
  validator: (parsed: Record<string, unknown>) => T,
  signal: AbortSignal,
  fetchImpl: typeof fetch = fetch,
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
  const timer = setTimeout(() => timeoutController.abort('timeout'), 25_000);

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
      body: JSON.stringify({
        model,
        messages,
        temperature: 0.3,
        max_tokens: 2048,
      }),
    });

    if (!res.ok) {
      const status = res.status;
      throw new HttpApiError(status === 429 ? 429 : 502, 'AI_UPSTREAM_ERROR', `${model} HTTP ${status}`);
    }

    const raw = (await res.json()) as {
      model?: string;
      choices?: Array<{ message?: { content?: string } }>;
      usage?: { prompt_tokens?: number; completion_tokens?: number };
    };
    const content = raw.choices?.[0]?.message?.content ?? '';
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

/**
 * Hedged parallel multi-model race: fires all candidate OpenRouter models concurrently
 * and resolves immediately with whichever valid model produces a schema-compliant answer fastest,
 * aborting all slower in-flight model calls right away.
 */
async function raceOpenRouterModels<T>(
  env: WorkerEnv,
  candidateModels: string[],
  messages: unknown[],
  requestId: string,
  validator: (parsed: Record<string, unknown>) => T,
  fetchImpl: typeof fetch = fetch,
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
    ).then((winner) => {
      // Cancel all other slower requests immediately
      controllers.forEach((ctrl, j) => {
        if (j !== idx && !ctrl.signal.aborted) {
          ctrl.abort('faster-model-won');
        }
      });
      return winner;
    }),
  );

  try {
    return await Promise.any(attempts);
  } catch (aggErr) {
    const errors = aggErr instanceof AggregateError ? aggErr.errors : [aggErr];
    const httpErr = errors.find((e): e is HttpApiError => e instanceof HttpApiError);
    const lastErr = errors[0] as Error | undefined;
    if (httpErr && errors.every((e) => e instanceof HttpApiError && e.status === 429)) {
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
    userId: string;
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
  );
  const recipeCandidates = buildCandidateModelPool(
    env.OPENROUTER_RECIPE_MODEL,
    env.OPENROUTER_RECIPE_MODELS,
    DEFAULT_RECIPE_RACE_MODELS,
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
    const user = await requireAuth(request, env);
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
              'You identify visible food ingredients in kitchen photos. Respond with STRICT valid JSON only: {"detections":[{"detectionId":"det_1","candidateFoodNames":["Tomato"],"normalizedIdentity":"tomato","confidenceClassification":"HIGH","explanation":"Visible red tomato","confirmationRequired":false}]}. Never include boundingBox coordinates or markdown.',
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
      );

      await logAiUsage(env, {
        userId: user.userId,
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
        userId: user.userId,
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
    await requireAuth(request, env);
    return jsonResponse({
      status: 'NOT_CONFIGURED',
      providerId: 'zestory-object-detector',
      detections: [],
      message: 'On-device bounding boxes are handled locally; separate server object detector not configured.',
    });
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/recipes/generate') {
    const user = await requireAuth(request, env);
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
              'Generate a safe structured recipe in STRICT JSON only with keys: id, title, description, cuisine, mealType (BREAKFAST|LUNCH|DINNER|SNACK|DESSERT), difficulty (EASY|MEDIUM|HARD), prepMinutes, cookMinutes, servingCount, dietaryTags (string[]), equipment (string[]), ingredients ([{name, quantity, unit, preparationNote, isOptional}]), steps ([{stepNumber, title, instruction, durationMinutes, temperatureNote}]), nutrition ({caloriesPerServing, proteinGrams, carbsGrams, fatGrams}). Strictly avoid all allergies and obey strictDietaryTags.',
          },
          { role: 'user', content: JSON.stringify(body) },
        ],
        meta.requestId,
        (rawParsed) => normalizeAndValidateRecipeJson(rawParsed),
        fetchImpl,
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
        userId: user.userId,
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
        userId: user.userId,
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
    const user = await requireAuth(request, env);
    const body = await readJsonBody<{ allergies?: string[]; strictDietaryTags?: string[] }>(request);
    if (!configured) {
      return jsonResponse({ status: 'NOT_CONFIGURED', message: 'OPENROUTER_API_KEY not configured.' });
    }
    const started = Date.now();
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
      userId: user.userId,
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
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/recipes/substitute') {
    await requireAuth(request, env);
    const body = await readJsonBody<{ allergies?: string[]; strictDietaryTags?: string[] }>(request);
    if (!configured) {
      return jsonResponse({ status: 'NOT_CONFIGURED', message: 'OPENROUTER_API_KEY not configured.' });
    }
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
    );
    const safeOptions = winner.parsed.filter((opt) => {
      const check = validateRecipeSafety(
        { ingredients: [{ name: String(opt.substituteName ?? '') }] },
        body.allergies ?? [],
        body.strictDietaryTags ?? [],
      );
      return check.approved;
    });
    return jsonResponse({
      options: safeOptions,
      winningModel: winner.model,
      modelProvider: `OpenRouter (${winner.model})`,
    });
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/recipes/translate') {
    await requireAuth(request, env);
    const body = await readJsonBody(request);
    if (!configured) {
      return jsonResponse({ status: 'NOT_CONFIGURED', message: 'OPENROUTER_API_KEY not configured.' });
    }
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
    );
    return jsonResponse({
      ...winner.parsed,
      winningModel: winner.model,
      modelProvider: `OpenRouter (${winner.model})`,
    });
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/assistant/cooking') {
    await requireAuth(request, env);
    const body = await readJsonBody(request);
    if (!configured) {
      return jsonResponse({ status: 'NOT_CONFIGURED', message: 'OPENROUTER_API_KEY not configured.' });
    }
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
    );
    return jsonResponse({
      ...winner.parsed,
      winningModel: winner.model,
      modelProvider: `OpenRouter (${winner.model})`,
    });
  }

  return null;
}
