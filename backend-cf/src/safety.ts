const ALLERGY_DERIVATIVES: Record<string, string[]> = {
  PEANUTS: ['peanut', 'peanuts', 'arachis', 'groundnut'],
  TREE_NUTS: ['almond', 'walnut', 'cashew', 'pecan', 'pistachio', 'hazelnut', 'macadamia', 'pine nut'],
  DAIRY: ['milk', 'butter', 'cheese', 'cream', 'yogurt', 'whey', 'casein', 'ghee', 'parmesan', 'feta'],
  EGGS: ['egg', 'eggs', 'albumin', 'mayonnaise', 'meringue'],
  GLUTEN: ['wheat', 'flour', 'barley', 'rye', 'pasta', 'bread', 'sourdough', 'pita', 'couscous', 'seitan'],
  SOY: ['soy', 'tofu', 'edamame', 'tempeh', 'miso', 'tamari'],
  SESAME: ['sesame', 'tahini', 'halva'],
  SHELLFISH: ['shrimp', 'prawn', 'crab', 'lobster', 'clam', 'mussel', 'oyster', 'scallop'],
  FISH: ['salmon', 'tuna', 'cod', 'anchovy', 'sardine', 'trout', 'fish sauce'],
};

const STRICT_DIET_EXCLUSIONS: Record<string, string[]> = {
  VEGAN: ['meat', 'chicken', 'beef', 'pork', 'lamb', 'salmon', 'fish', 'shrimp', 'egg', 'milk', 'butter', 'cheese', 'yogurt', 'honey'],
  VEGETARIAN: ['meat', 'chicken', 'beef', 'pork', 'lamb', 'salmon', 'fish', 'shrimp', 'gelatin'],
  DAIRY_FREE: ALLERGY_DERIVATIVES.DAIRY,
  GLUTEN_FREE: ALLERGY_DERIVATIVES.GLUTEN,
  HALAL: ['pork', 'bacon', 'ham', 'lard', 'wine', 'beer', 'liquor'],
};

export interface SafetyValidationResult {
  approved: boolean;
  blockers: string[];
  disclaimer: string;
}

export function validateRecipeSafety(
  recipe: { ingredients?: Array<{ name?: string; normalizedKey?: string }> },
  allergies: string[] = [],
  strictDietaryTags: string[] = [],
): SafetyValidationResult {
  const blockers: string[] = [];
  const ingText = (recipe?.ingredients ?? [])
    .map((i) => `${String(i?.name ?? '')} ${String(i?.normalizedKey ?? '')}`.toLowerCase())
    .join(' | ');

  for (const allergy of allergies) {
    const normalized = allergy.trim().toUpperCase().replace(/[\s-]+/g, '_');
    const terms = ALLERGY_DERIVATIVES[normalized] ?? [allergy.trim().toLowerCase()];
    const hit = terms.find((t) => ingText.includes(t));
    if (hit) blockers.push(`Allergy conflict (${allergy}): matched "${hit}"`);
  }

  for (const diet of strictDietaryTags) {
    const normalized = diet.trim().toUpperCase().replace(/[\s-]+/g, '_');
    const exclusions = STRICT_DIET_EXCLUSIONS[normalized] ?? [];
    const hit = exclusions.find((t) => ingText.includes(t));
    if (hit) blockers.push(`Strict diet violation (${diet}): matched "${hit}"`);
  }

  return {
    approved: blockers.length === 0,
    blockers,
    disclaimer:
      'Deterministic server allergy & diet safeguards cannot guarantee absence of manufacturer cross-contact.',
  };
}

function extractBalancedJsonStrings(text: string): string[] {
  const results: string[] = [];
  let i = 0;
  while (i < text.length) {
    const ch = text[i];
    if (ch !== '{' && ch !== '[') {
      i++;
      continue;
    }
    const open = ch;
    const close = ch === '{' ? '}' : ']';
    let depth = 0;
    let inString = false;
    let escaped = false;
    let endIdx = -1;

    for (let j = i; j < text.length; j++) {
      const c = text[j];
      if (inString) {
        if (escaped) {
          escaped = false;
        } else if (c === '\\') {
          escaped = true;
        } else if (c === '"') {
          inString = false;
        }
        continue;
      }
      if (c === '"') {
        inString = true;
        continue;
      }
      if (c === open) {
        depth++;
      } else if (c === close) {
        depth--;
        if (depth === 0) {
          endIdx = j;
          break;
        }
      }
    }

    if (endIdx > i) {
      results.push(text.slice(i, endIdx + 1));
      i = endIdx + 1;
    } else {
      i++;
    }
  }
  return results;
}

function scoreParsedCandidate(obj: Record<string, unknown>): number {
  const priorityKeys = [
    'detections',
    'title',
    'recipe',
    'updatedRecipe',
    'ingredients',
    'steps',
    'options',
    'translatedTitle',
    'answer',
    'data',
    'result',
  ];
  let score = Object.keys(obj).length;
  for (const key of priorityKeys) {
    if (key in obj) score += 25;
  }
  return score;
}

export function extractJsonObjectFromText(rawText: string): Record<string, unknown> {
  const withoutThink = rawText.replace(/<think>[\s\S]*?<\/think>/gi, '').trim();
  const coerceParsed = (value: unknown): Record<string, unknown> => {
    if (Array.isArray(value)) {
      return { detections: value };
    }
    if (value && typeof value === 'object') {
      return value as Record<string, unknown>;
    }
    throw new Error('Model returned non-object JSON output');
  };

  try {
    return coerceParsed(JSON.parse(withoutThink));
  } catch {
    const candidates: Array<{ parsed: Record<string, unknown>; score: number }> = [];

    for (const match of withoutThink.matchAll(/```(?:json)?\s*([\s\S]*?)```/gi)) {
      const block = match[1]?.trim();
      if (!block) continue;
      try {
        const parsed = coerceParsed(JSON.parse(block));
        candidates.push({ parsed, score: scoreParsedCandidate(parsed) + 5 });
      } catch {
        for (const sub of extractBalancedJsonStrings(block)) {
          try {
            const parsed = coerceParsed(JSON.parse(sub));
            candidates.push({ parsed, score: scoreParsedCandidate(parsed) });
          } catch {
            // keep scanning
          }
        }
      }
    }

    for (const sub of extractBalancedJsonStrings(withoutThink)) {
      try {
        const parsed = coerceParsed(JSON.parse(sub));
        candidates.push({ parsed, score: scoreParsedCandidate(parsed) });
      } catch {
        // ignore invalid snippet
      }
    }

    if (candidates.length > 0) {
      candidates.sort((a, b) => b.score - a.score);
      return candidates[0].parsed;
    }
    throw new Error('Model returned non-JSON output');
  }
}

function parseFlexibleInt(value: unknown, fallback: number, min = 0, max = 600): number {
  if (typeof value === 'number' && Number.isFinite(value)) {
    const rounded = Math.round(value);
    return rounded >= min && rounded <= max ? rounded : fallback;
  }
  if (typeof value === 'string') {
    const match = value.match(/\d+(?:\.\d+)?/);
    if (match) {
      const parsed = Math.round(Number(match[0]));
      if (Number.isFinite(parsed) && parsed >= min && parsed <= max) return parsed;
    }
  }
  return fallback;
}

export function normalizeAndValidateRecipeJson(raw: Record<string, unknown>): Record<string, unknown> {
  const nestedCandidate = !raw.title
    ? (raw.recipe && typeof raw.recipe === 'object' && !Array.isArray(raw.recipe) ? raw.recipe : null) ||
      (raw.data && typeof raw.data === 'object' && !Array.isArray(raw.data) ? raw.data : null) ||
      (raw.result && typeof raw.result === 'object' && !Array.isArray(raw.result) ? raw.result : null)
    : null;
  const source = (nestedCandidate as Record<string, unknown> | null) ?? raw;

  const title =
    (typeof source.title === 'string' && source.title.trim()) ||
    (typeof source.name === 'string' && source.name.trim()) ||
    (typeof source.recipeName === 'string' && source.recipeName.trim()) ||
    '';
  const rawIngredients = Array.isArray(source.ingredients)
    ? source.ingredients
    : Array.isArray(source.ingredientList)
      ? source.ingredientList
      : [];
  const rawSteps = Array.isArray(source.steps)
    ? source.steps
    : Array.isArray(source.instructions)
      ? source.instructions
      : Array.isArray(source.directions)
        ? source.directions
        : [];

  const ingredients = rawIngredients
    .map((entry) => {
      if (typeof entry === 'string' && entry.trim()) {
        return { name: entry.trim(), quantity: null, unit: '', preparationNote: '' };
      }
      if (entry && typeof entry === 'object') {
        const obj = entry as Record<string, unknown>;
        const name =
          (typeof obj.name === 'string' && obj.name.trim()) ||
          (typeof obj.ingredient === 'string' && obj.ingredient.trim()) ||
          (typeof obj.item === 'string' && obj.item.trim()) ||
          '';
        if (!name) return null;
        return { ...obj, name };
      }
      return null;
    })
    .filter((x): x is Record<string, unknown> => x !== null);

  const steps = rawSteps
    .map((entry, idx) => {
      if (typeof entry === 'string' && entry.trim()) {
        return {
          stepNumber: idx + 1,
          title: `Step ${idx + 1}`,
          instruction: entry.trim(),
          durationMinutes: 5,
        };
      }
      if (entry && typeof entry === 'object') {
        const obj = entry as Record<string, unknown>;
        const instruction =
          (typeof obj.instruction === 'string' && obj.instruction.trim()) ||
          (typeof obj.description === 'string' && obj.description.trim()) ||
          (typeof obj.text === 'string' && obj.text.trim()) ||
          (typeof obj.title === 'string' && obj.title.trim()) ||
          '';
        if (!instruction) return null;
        return {
          ...obj,
          stepNumber: idx + 1,
          title:
            typeof obj.title === 'string' && obj.title.trim() ? obj.title.trim() : `Step ${idx + 1}`,
          instruction,
        };
      }
      return null;
    })
    .filter((x): x is Record<string, unknown> => x !== null);

  if (!title || ingredients.length === 0 || steps.length === 0) {
    throw new Error('AI recipe output missing title, ingredients, or steps');
  }
  const servingsCandidate = source.servingCount ?? source.servings;
  return {
    ...source,
    title,
    ingredients,
    steps,
    id: typeof source.id === 'string' && source.id.trim() ? source.id : `ai_rec_${crypto.randomUUID().slice(0, 10)}`,
    servingCount: parseFlexibleInt(servingsCandidate, 2, 1, 50),
    prepMinutes: parseFlexibleInt(source.prepMinutes, 10, 0, 600),
    cookMinutes: parseFlexibleInt(source.cookMinutes, 15, 0, 600),
  };
}

export function normalizeAndValidateVisionJson(raw: Record<string, unknown>): Record<string, unknown> {
  const detections = [raw.detections, raw.ingredients, raw.items, raw.foods, raw.detectedIngredients].find((v) =>
    Array.isArray(v),
  ) as unknown[] | undefined;
  if (!detections) {
    throw new Error('Vision output missing detections array');
  }
  const sanitized = detections
    .filter((d): d is Record<string, unknown> => Boolean(d && typeof d === 'object'))
    .map((d, idx) => {
      const copy = { ...d };
      delete copy.boundingBox;

      let candidateFoodNames = Array.isArray(copy.candidateFoodNames)
        ? copy.candidateFoodNames.filter((n): n is string => typeof n === 'string' && n.trim().length > 0)
        : [];
      if (candidateFoodNames.length === 0) {
        const fallbackName = [
          copy.name,
          copy.foodName,
          copy.ingredient,
          copy.label,
          copy.item,
          copy.displayName,
          copy.title,
        ].find((v): v is string => typeof v === 'string' && v.trim().length > 0);
        if (fallbackName) {
          candidateFoodNames = [fallbackName.trim()];
        }
      }

      const primary = candidateFoodNames[0] ?? '';
      const normalizedIdentity =
        typeof copy.normalizedIdentity === 'string' && copy.normalizedIdentity.trim()
          ? copy.normalizedIdentity.trim().toLowerCase()
          : primary.toLowerCase();

      const rawTier = typeof copy.confidenceClassification === 'string'
        ? copy.confidenceClassification.toUpperCase()
        : '';
      const numericConfidence = typeof copy.confidence === 'number' ? copy.confidence : null;
      const confidenceClassification =
        rawTier === 'HIGH' || rawTier === 'NEEDS_CONFIRMATION' || rawTier === 'UNCERTAIN'
          ? rawTier
          : numericConfidence !== null
            ? numericConfidence >= 0.78
              ? 'HIGH'
              : numericConfidence >= 0.5
                ? 'NEEDS_CONFIRMATION'
                : 'UNCERTAIN'
            : 'NEEDS_CONFIRMATION';

      return {
        ...copy,
        detectionId:
          typeof copy.detectionId === 'string' && copy.detectionId.trim()
            ? copy.detectionId.trim()
            : `det_${idx + 1}`,
        candidateFoodNames,
        normalizedIdentity,
        confidenceClassification,
        confirmationRequired:
          typeof copy.confirmationRequired === 'boolean'
            ? copy.confirmationRequired
            : confidenceClassification !== 'HIGH',
      };
    })
    .filter((d) => Array.isArray(d.candidateFoodNames) && d.candidateFoodNames.length > 0);

  return { ...raw, detections: sanitized };
}
