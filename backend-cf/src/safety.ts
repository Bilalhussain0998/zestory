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
  const cleaned = rawText.trim();
  try {
    return JSON.parse(cleaned) as Record<string, unknown>;
  } catch {
    const fenceMatch = cleaned.match(/```(?:json)?\s*([\s\S]*?)```/i);
    if (fenceMatch?.[1]) {
      return JSON.parse(fenceMatch[1].trim()) as Record<string, unknown>;
    }
    const first = cleaned.indexOf('{');
    const last = cleaned.lastIndexOf('}');
    if (first >= 0 && last > first) {
      return JSON.parse(cleaned.slice(first, last + 1)) as Record<string, unknown>;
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
  const detections = Array.isArray(raw.detections) ? raw.detections : null;
  if (!detections) {
    throw new Error('Vision output missing detections array');
  }
  const sanitized = detections
    .filter((d): d is Record<string, unknown> => Boolean(d && typeof d === 'object'))
    .map((d) => {
      const copy = { ...d };
      delete copy.boundingBox;
      return copy;
    })
    .filter((d) => Array.isArray(d.candidateFoodNames) && d.candidateFoodNames.length > 0);

  return { ...raw, detections: sanitized };
}
