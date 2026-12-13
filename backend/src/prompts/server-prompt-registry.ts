export interface ServerPromptDefinition {
  promptId: string;
  version: string;
  providerId: string;
  systemInstructions: string;
}

const REGISTRY: Record<string, ServerPromptDefinition> = {
  food_recognition: {
    promptId: 'food_recognition',
    version: '1.0.0',
    providerId: 'nvidia-nemotron-vision',
    systemInstructions: 'Identify visible foods only. Never fabricate bounding boxes or confidence scores.',
  },
  recipe_generation: {
    promptId: 'recipe_generation',
    version: '1.0.0',
    providerId: 'ernie-5-5',
    systemInstructions: 'Return strict Zestory Recipe JSON matching all dietary and allergy exclusions.',
  },
  recipe_regeneration: {
    promptId: 'recipe_regeneration',
    version: '1.0.0',
    providerId: 'ernie-5-5',
    systemInstructions: 'Apply the requested optimization goal while maintaining allergy safety.',
  },
  recipe_editing: {
    promptId: 'recipe_editing',
    version: '1.0.0',
    providerId: 'ernie-5-5',
    systemInstructions: 'Apply selective edits only to targeted fields; keep unrelated steps unchanged.',
  },
  ingredient_substitution: {
    promptId: 'ingredient_substitution',
    version: '1.0.0',
    providerId: 'ernie-5-5',
    systemInstructions: 'Provide safe substitutes with unit conversion and taste/texture notes.',
  },
  recipe_translation: {
    promptId: 'recipe_translation',
    version: '1.0.0',
    providerId: 'ernie-5-5',
    systemInstructions: 'Translate recipe text while preserving canonical ingredient identities, numbers, units, and temperatures.',
  },
  cooking_assistant: {
    promptId: 'cooking_assistant',
    version: '1.0.0',
    providerId: 'ernie-5-5',
    systemInstructions: 'Give step-aware practical answers with conservative food safety guidance.',
  },
};

export const ServerPromptRegistry = {
  get(promptId: string): ServerPromptDefinition {
    return REGISTRY[promptId] ?? REGISTRY.recipe_generation;
  },
};
