import { HttpApiError, jsonResponse, readJsonBody, requireAuth } from '../router.ts';
import {
  extractJsonObjectFromText,
  normalizeAndValidateRecipeJson,
  normalizeAndValidateVisionJson,
  validateRecipeSafety,
} from '../safety.ts';
import type { RequestMeta, WorkerEnv } from '../types.ts';

async function callOpenRouter(
  env: WorkerEnv,
  model: string,
  messages: unknown[],
  requestId: string,
  fetchImpl: typeof fetch = fetch,
): Promise<{ parsed: Record<string, unknown>; promptTokens: number | null; completionTokens: number | null }> {
  const apiKey = (env.OPENROUTER_API_KEY ?? '').trim();
  const endpoint = (env.OPENROUTER_API_ENDPOINT ?? 'https://openrouter.ai/api/v1/chat/completions').trim();
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 25_000);

  try {
    const res = await fetchImpl(endpoint, {
      method: 'POST',
      signal: controller.signal,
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
      throw new HttpApiError(status === 429 ? 429 : 502, 'AI_UPSTREAM_ERROR', `OpenRouter HTTP ${status}`);
    }

    const raw = (await res.json()) as {
      choices?: Array<{ message?: { content?: string } }>;
      usage?: { prompt_tokens?: number; completion_tokens?: number };
    };
    const content = raw.choices?.[0]?.message?.content ?? '';
    const parsed = extractJsonObjectFromText(content);
    return {
      parsed,
      promptTokens: typeof raw.usage?.prompt_tokens === 'number' ? raw.usage.prompt_tokens : null,
      completionTokens: typeof raw.usage?.completion_tokens === 'number' ? raw.usage.completion_tokens : null,
    };
  } finally {
    clearTimeout(timer);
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
  const visionModel = (env.OPENROUTER_VISION_MODEL ?? 'nvidia/nemotron-nano-12b-v2-vl:free').trim();
  const recipeModel = (env.OPENROUTER_RECIPE_MODEL ?? 'baidu/ernie-4.5-300b-a47b').trim();
  const configured = apiKey.length > 0;

  if (method === 'GET' && subPath === '/api/v1/ai-gateway/status') {
    return jsonResponse({
      gateway: 'cloudflare-workers-openrouter',
      providers: [
        {
          providerId: 'nvidia-nemotron-vision',
          via: 'openrouter',
          configured,
          modelId: visionModel,
          status: configured ? 'READY' : 'NOT_CONFIGURED',
        },
        {
          providerId: 'ernie-5-5',
          via: 'openrouter',
          configured,
          modelId: recipeModel,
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
        modelId: visionModel,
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
      const { parsed, promptTokens, completionTokens } = await callOpenRouter(
        env,
        visionModel,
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
        fetchImpl,
      );

      const validated = normalizeAndValidateVisionJson(parsed);
      await logAiUsage(env, {
        userId: user.userId,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'FOOD_RECOGNITION',
        modelIdentifier: visionModel,
        latencyMs: Date.now() - started,
        promptTokens,
        completionTokens,
        success: true,
      });

      return jsonResponse({
        status: 'OK',
        requestId: meta.requestId,
        traceId: meta.correlationId,
        modelProvider: `OpenRouter (${visionModel})`,
        detections: validated.detections,
      });
    } catch (err) {
      await logAiUsage(env, {
        userId: user.userId,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'FOOD_RECOGNITION',
        modelIdentifier: visionModel,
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
        modelId: recipeModel,
        message: 'OPENROUTER_API_KEY secret is not configured on Cloudflare Worker.',
      });
    }

    const started = Date.now();
    try {
      const { parsed, promptTokens, completionTokens } = await callOpenRouter(
        env,
        recipeModel,
        [
          {
            role: 'system',
            content:
              'Generate a safe structured recipe in STRICT JSON only with keys: id, title, description, cuisine, mealType (BREAKFAST|LUNCH|DINNER|SNACK|DESSERT), difficulty (EASY|MEDIUM|HARD), prepMinutes, cookMinutes, servingCount, dietaryTags (string[]), equipment (string[]), ingredients ([{name, quantity, unit, preparationNote, isOptional}]), steps ([{stepNumber, title, instruction, durationMinutes, temperatureNote}]), nutrition ({caloriesPerServing, proteinGrams, carbsGrams, fatGrams}). Strictly avoid all allergies and obey strictDietaryTags.',
          },
          { role: 'user', content: JSON.stringify(body) },
        ],
        meta.requestId,
        fetchImpl,
      );

      const normalized = normalizeAndValidateRecipeJson(parsed);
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
        modelIdentifier: recipeModel,
        latencyMs: Date.now() - started,
        promptTokens,
        completionTokens,
        success: true,
      });
      return jsonResponse({ ...normalized, safetyReport: safety });
    } catch (err) {
      await logAiUsage(env, {
        userId: user.userId,
        requestId: meta.requestId,
        traceId: meta.correlationId,
        capability: 'RECIPE_GENERATION',
        modelIdentifier: recipeModel,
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
    const { parsed } = await callOpenRouter(
      env,
      recipeModel,
      [
        {
          role: 'system',
          content:
            'Apply only the requested selective edit to recipeSnapshot. Return STRICT JSON only with { "editSummary": string, "updatedRecipe": { ...full Zestory recipe JSON... } }.',
        },
        { role: 'user', content: JSON.stringify(body) },
      ],
      meta.requestId,
      fetchImpl,
    );
    const updatedRecipe = normalizeAndValidateRecipeJson(
      ((parsed.updatedRecipe as Record<string, unknown>) ?? parsed) as Record<string, unknown>,
    );
    const safety = validateRecipeSafety(
      updatedRecipe as { ingredients?: Array<{ name?: string }> },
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
      modelIdentifier: recipeModel,
      latencyMs: 0,
      promptTokens: null,
      completionTokens: null,
      success: true,
    });
    return jsonResponse({
      editSummary: typeof parsed.editSummary === 'string' ? parsed.editSummary : 'Updated recipe selectively',
      updatedRecipe,
      safetyReport: safety,
    });
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/recipes/substitute') {
    await requireAuth(request, env);
    const body = await readJsonBody<{ allergies?: string[]; strictDietaryTags?: string[] }>(request);
    if (!configured) {
      return jsonResponse({ status: 'NOT_CONFIGURED', message: 'OPENROUTER_API_KEY not configured.' });
    }
    const { parsed } = await callOpenRouter(
      env,
      recipeModel,
      [
        {
          role: 'system',
          content:
            'Suggest safe ingredient substitutes in STRICT JSON: { "options": [{ "substituteName": string, "replacementQuantity": number, "replacementUnit": string, "tasteImpact": string, "textureImpact": string, "cookingMethodImpact": string, "limitations": string }] }.',
        },
        { role: 'user', content: JSON.stringify(body) },
      ],
      meta.requestId,
      fetchImpl,
    );
    const rawOptions = Array.isArray(parsed.options) ? (parsed.options as Array<Record<string, unknown>>) : [];
    const safeOptions = rawOptions.filter((opt) => {
      const check = validateRecipeSafety(
        { ingredients: [{ name: String(opt.substituteName ?? '') }] },
        body.allergies ?? [],
        body.strictDietaryTags ?? [],
      );
      return check.approved;
    });
    return jsonResponse({ options: safeOptions });
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/recipes/translate') {
    await requireAuth(request, env);
    const body = await readJsonBody(request);
    if (!configured) {
      return jsonResponse({ status: 'NOT_CONFIGURED', message: 'OPENROUTER_API_KEY not configured.' });
    }
    const { parsed } = await callOpenRouter(
      env,
      recipeModel,
      [
        {
          role: 'system',
          content:
            'Translate recipe preserving exact quantities and ingredient count. Return STRICT JSON: { "translatedTitle": string, "translatedSubtitle": string, "translatedIngredients": [{ "name": string, "preparationNote": string }], "translatedSteps": [{ "title": string, "instruction": string }] }.',
        },
        { role: 'user', content: JSON.stringify(body) },
      ],
      meta.requestId,
      fetchImpl,
    );
    return jsonResponse(parsed);
  }

  if (method === 'POST' && subPath === '/api/v1/ai-gateway/assistant/cooking') {
    await requireAuth(request, env);
    const body = await readJsonBody(request);
    if (!configured) {
      return jsonResponse({ status: 'NOT_CONFIGURED', message: 'OPENROUTER_API_KEY not configured.' });
    }
    const { parsed } = await callOpenRouter(
      env,
      recipeModel,
      [
        {
          role: 'system',
          content:
            'Answer the step-specific cooking question concisely and safely. Return STRICT JSON: { "answer": string, "safetyGuidanceNote": string | null }.',
        },
        { role: 'user', content: JSON.stringify(body) },
      ],
      meta.requestId,
      fetchImpl,
    );
    return jsonResponse(parsed);
  }

  return null;
}
