import { Injectable } from '@nestjs/common';

@Injectable()
export class ServerResponseValidator {
  validateRecipePayload(raw: any) {
    if (!raw || typeof raw !== 'object') {
      throw new Error('Empty or non-object AI recipe response');
    }
    if (!raw.id || !raw.title || !Array.isArray(raw.ingredients) || !Array.isArray(raw.steps)) {
      throw new Error('Recipe payload missing required fields');
    }
    if (raw.ingredients.length === 0 || raw.steps.length === 0) {
      throw new Error('Recipe must contain at least one ingredient and one step');
    }
    if (typeof raw.servingCount !== 'number' || raw.servingCount <= 0 || raw.servingCount > 50) {
      throw new Error('Invalid servingCount in AI recipe response');
    }
    if (typeof raw.prepMinutes !== 'number' || raw.prepMinutes < 0 || typeof raw.cookMinutes !== 'number' || raw.cookMinutes < 0) {
      throw new Error('Recipe durations must be non-negative');
    }
    return raw;
  }

  validateVisionCandidates(raw: any) {
    if (!raw || !Array.isArray(raw.detections)) {
      throw new Error('Vision payload missing detections array');
    }
    for (const det of raw.detections) {
      if (!Array.isArray(det.candidateFoodNames) || det.candidateFoodNames.length === 0) {
        throw new Error('Vision detection item missing candidateFoodNames');
      }
      // Strictly strip any boundingBox hallucinated by a text/vision language model
      if ('boundingBox' in det) {
        delete det.boundingBox;
      }
    }
    return raw;
  }

  validateTranslationPreserved(source: Record<string, unknown>, translated: any): boolean {
    const srcIngredients = Array.isArray((source as any).ingredients) ? (source as any).ingredients : [];
    const trIngredients = Array.isArray(translated?.translatedIngredients) ? translated.translatedIngredients : [];
    if (srcIngredients.length > 0 && srcIngredients.length !== trIngredients.length) {
      return false;
    }
    for (let i = 0; i < srcIngredients.length; i++) {
      if (srcIngredients[i]?.normalizedKey && srcIngredients[i].normalizedKey !== trIngredients[i]?.normalizedKey) {
        return false;
      }
      if (srcIngredients[i]?.baseQuantity !== undefined && srcIngredients[i].baseQuantity !== trIngredients[i]?.baseQuantity) {
        return false;
      }
    }
    return true;
  }
}
