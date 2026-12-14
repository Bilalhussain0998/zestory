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
    const fenceMatch = withoutThink.match(/```(?:json)?\s*([\s\S]*?)```/i);
    if (fenceMatch?.[1]) {
      return coerceParsed(JSON.parse(fenceMatch[1].trim()));
    }
    const firstObj = withoutThink.indexOf('{');
    const lastObj = withoutThink.lastIndexOf('}');
    const firstArr = withoutThink.indexOf('[');
    const lastArr = withoutThink.lastIndexOf(']');
    if (firstArr >= 0 && (firstObj < 0 || firstArr < firstObj) && lastArr > firstArr) {
      return coerceParsed(JSON.parse(withoutThink.slice(firstArr, lastArr + 1)));
    }
    if (firstObj >= 0 && lastObj > firstObj) {
      return coerceParsed(JSON.parse(withoutThink.slice(firstObj, lastObj + 1)));
    }
    throw new Error('Model returned non-JSON output');
  }
}

export function normalizeAndValidateRecipeJson(raw: Record<string, unknown>): Record<string, unknown> {
  const ingredients = Array.isArray(raw.ingredients) ? raw.ingredients : [];
  const steps = Array.isArray(raw.steps) ? raw.steps : [];
  if (!raw.title || ingredients.length === 0 || steps.length === 0) {
    throw new Error('AI recipe output missing title, ingredients, or steps');
  }
  return {
    ...raw,
    id: typeof raw.id === 'string' && raw.id.trim() ? raw.id : `ai_rec_${crypto.randomUUID().slice(0, 10)}`,
    servingCount:
      typeof raw.servingCount === 'number' && raw.servingCount > 0 && raw.servingCount <= 50
        ? raw.servingCount
        : 2,
    prepMinutes: typeof raw.prepMinutes === 'number' && raw.prepMinutes >= 0 ? raw.prepMinutes : 10,
    cookMinutes: typeof raw.cookMinutes === 'number' && raw.cookMinutes >= 0 ? raw.cookMinutes : 15,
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
