import { Injectable } from '@nestjs/common';

export interface ServerSafetyReport {
  approved: boolean;
  blockers: string[];
  disclaimer: string;
}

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

@Injectable()
export class ServerDeterministicSafetyService {
  validateRecipe(recipe: any, allergies: string[], strictDietaryTags: string[]): ServerSafetyReport {
    const blockers: string[] = [];
    const ingText = (recipe?.ingredients ?? [])
      .map((i: any) => `${String(i?.name ?? '')} ${String(i?.normalizedKey ?? '')}`.toLowerCase())
      .join(' | ');

    for (const allergy of allergies) {
      const normalized = allergy.trim().toUpperCase().replace(/[\s-]+/g, '_');
      const terms = ALLERGY_DERIVATIVES[normalized] ?? [allergy.trim().toLowerCase()];
      const hit = terms.find((t) => ingText.includes(t));
      if (hit) {
        blockers.push(`Allergy conflict (${allergy}): matched "${hit}"`);
      }
    }

    for (const diet of strictDietaryTags) {
      const normalized = diet.trim().toUpperCase().replace(/[\s-]+/g, '_');
      const exclusions = STRICT_DIET_EXCLUSIONS[normalized] ?? [];
      const hit = exclusions.find((t) => ingText.includes(t));
      if (hit) {
        blockers.push(`Strict diet violation (${diet}): matched "${hit}"`);
      }
    }

    return {
      approved: blockers.length === 0,
      blockers,
      disclaimer:
        'Deterministic server allergy & diet safeguards cannot guarantee absence of manufacturer cross-contact.',
    };
  }
}
