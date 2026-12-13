# Zestory — AI Provider & Backend Integration Guide

> **Current Phase 4 Status:** All Android interfaces, schemas, validators, deterministic safety rules, prompt contracts, and the NestJS TypeScript Gateway package (`/backend`) are implemented without hardcoded credentials or fake external API calls. Real AI execution starts after the owner deploys `/backend` and configures verified provider credentials.

---

## 1. Security Rules (Mandatory)
1. **Server-Side Keys Only:** Store `NEMOTRON_API_KEY`, `ERNIE_API_KEY`, and `VISUAL_IMAGE_PROVIDER_KEY` exclusively in backend environment variables or Secret Manager.
2. **Zero Client Secrets:** Never place private AI provider keys inside `BuildConfig`, `.env`, `AndroidManifest.xml`, DataStore, or Kotlin code.
3. **All Features Free:** Zestory offers every AI & kitchen feature free to users with fair-use rate protection only.

---

## 2. Environment Configuration Placeholders (`/backend/.env.example`)
Replace every `CONFIGURE_LATER` placeholder only with verified provider documentation & credentials:

```env
NEMOTRON_API_KEY=CONFIGURE_LATER
NEMOTRON_MODEL_ID=CONFIGURE_LATER
NEMOTRON_API_ENDPOINT=CONFIGURE_LATER

ERNIE_API_KEY=CONFIGURE_LATER
ERNIE_MODEL_ID=CONFIGURE_LATER
ERNIE_API_ENDPOINT=CONFIGURE_LATER

VISUAL_IMAGE_PROVIDER_KEY=CONFIGURE_LATER
VISUAL_IMAGE_ENDPOINT=CONFIGURE_LATER
```

Android client connection:
- Update `AppConfig.API_BASE_URL` (e.g., `https://api.zestory.example.com/`) when the NestJS backend is deployed.

---

## 3. Registered Providers & Contracts

| Provider | Role | Capabilities | Required Backend Services |
| :--- | :--- | :--- | :--- |
| **NVIDIA Nemotron Vision** | Food Understanding (text/structured JSON) | Food recognition, packaged label interpretation, cautious freshness observations | NestJS `NemotronVisionServerAdapter`, PostgreSQL, Redis |
| **Object Detection Engine** | Spatial Localization (isolated from Nemotron) | Bounding boxes, `trackingId`, frame-to-frame consistency, overlap separation | On-device ML Kit / TFLite / Custom Detector endpoint |
| **ERNIE 5.5** | Culinary Reasoning & Language | Recipe generation (5 modes), regeneration, selective editing, substitution, translation, nutrition estimate, semantic search, kitchen/cooking assistant | NestJS `ErnieRecipeServerAdapter`, `ServerResponseValidator`, `ServerDeterministicSafetyService` |
| **Visual Guidance Imaging** | Dish & Step Photography (isolated from ERNIE text) | Hero & step visual prompts, asset validation, bundled photo fallback | NestJS Visual Adapter + CDN/Cache |

---

## 4. API Endpoints (`ZestoryBackendGatewayApi`)
- `POST /v1/ai-gateway/vision/recognize` — Header `X-Request-Id` -> returns `detections[]` validated by `AiResponseParser.parseVisionCandidatesJson`
- `POST /v1/ai-gateway/recipes/generate` — Validates required fields, positive times, step ordering, and deterministic allergy/diet rules
- `POST /v1/ai-gateway/recipes/edit` — Selective field diffs with version history
- `POST /v1/ai-gateway/recipes/substitute` — Alternatives filtered deterministically against allergies
- `POST /v1/ai-gateway/recipes/translate` — Preserves canonical ingredient IDs, numbers, units, timers, and temperatures
- `POST /v1/ai-gateway/assistant/cooking` — Context-aware cooking Q&A with conservative safety notes

---

## 5. Error Handling & Fallback Verification
- **401 / 403** -> Mapped to `AiFailure.InvalidCredentials` (no retry loop).
- **429** -> Mapped to `AiFailure.RateLimited` (exponential backoff retry + fair-use notice).
- **5xx / Network I/O** -> Mapped to `AiFailure.BackendUnavailable` with retry & offline catalog fallback.
- **Timeout** -> Cancelled cleanly at provider timeout (`timeoutMs`) with manual/offline fallback.
- **Malformed/Truncated JSON** -> Caught by `AiResponseParser` (`AiFailure.InvalidResponse`); never crashes UI.
- **Allergy / Strict Diet Violation** -> Blocked by deterministic `SafetyValidationEngine` even if an upstream AI prompt overlooks an allergen.

---

## 6. Testing Checklist
1. Open **Profile -> Developer AI & Provider Status** in the app to inspect `Providers Not Configured` vs `Demo / Simulated Mode`.
2. Verify that in `Providers Not Configured`, real endpoints make zero fake calls and local matching, nutrition scaling, and safety checks remain 100% functional.
3. Run JVM unit tests:
   ```bash
   gradle :app:testDebugUnitTest --tests "com.example.ZestoryPhase4Test" --tests "com.example.ZestoryPhase3Test" --tests "com.example.ZestoryCoreLogicTest"
   ```
4. Once backend credentials are configured in `/backend/.env`, point `AppConfig.API_BASE_URL` to staging and test each `/v1/ai-gateway/*` endpoint against `AiResponseParser` and `SafetyValidationEngine`.
