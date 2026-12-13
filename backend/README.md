# Zestory Production Backend & AI Gateway

Modular-monolith backend built with **NestJS**, **TypeScript**, **PostgreSQL + Prisma ORM**, **Redis + BullMQ**, **OpenAPI/Swagger**, and **Docker**.

> **Guest Mode Guarantee:** Zestory Android remains 100% functional offline in Guest Mode. Account authentication, cloud sync, cloud backup, and server-side AI orchestration are strictly opt-in.

---

## Architecture Overview

- **Auth & Sessions (`/api/v1/auth/*`, `/api/v1/account`)**: `scrypt` password hashing, short-lived JWT access tokens, rotating refresh tokens with reuse-family revocation, Google ID Token verification (`google-auth-library`), device session revocation, and household-transfer-guarded account deletion.
- **Guest-to-Account Migration (`/api/v1/migrations/guest/*`)**: Staged duplicate preview + transactional idempotent transfer verified before completion.
- **Households & RBAC (`/api/v1/households/*`)**: Owner / Admin / Member / Limited roles + per-member permission overrides enforced server-side via `HouseholdRbacGuard`.
- **Inventory & Food Safety (`/api/v1/inventory/*`)**: Storage locations, distinct physical batches (separate dates/open state/locations), optimistic version concurrency, and separated consumption vs waste logs.
- **Recipes, Planning & Guided Cooking (`/api/v1/recipes/*`, `/api/v1/planning/*`)**: Recipe versioning snapshots, collections, shopping lists with explicit purchase confirmation, meal plans (never auto-consuming inventory), cooking sessions, and timers.
- **Cloud Sync, Backups & Media (`/api/v1/sync/*`, `/api/v1/backups/*`, `/api/v1/media/*`)**: Idempotent delta push/pull with cursor pagination, tombstones, conflicts, HMAC-signed upload URLs, path-confined storage, and SHA-256 checksum validation.
- **Command Center & Notifications (`/api/v1/search`, `/api/v1/commands/*`, `/api/v1/notifications/*`)**: Cross-domain search, deterministic confirmation-gated workflow planning, and consent-checked notification queuing.
- **Server-Side AI Gateway (`/api/v1/ai-gateway/*`)**:
  - **NVIDIA Nemotron Vision**: Verified NIM OpenAI-compatible multimodal endpoint (`https://integrate.api.nvidia.com/v1/chat/completions`, default `nvidia/nemotron-nano-12b-v2-vl`). Bounding boxes are isolated to the separate `ObjectDetectionServerAdapter`.
  - **ERNIE 5.5**: Verified Baidu AI Cloud Qianfan V2 OpenAI-compatible endpoint (`https://qianfan.baidubce.com/v2/chat/completions`, default `ernie-5.5-flash-preview`). Never silently substitutes another model while claiming ERNIE 5.5.
  - **Deterministic Allergy & Diet Gate**: Validates generated/edited recipes and substitutions server-side before returning to mobile.

---

## Local Setup & Commands

```bash
cd backend
cp .env.example .env
# Fill DATABASE_URL, REDIS_URL, JWT_*, STORAGE_SIGNING_SECRET, and optional provider keys

npm install
npx prisma generate
npx prisma migrate deploy
npm run build
npm test
npm run start:dev
```

Swagger / OpenAPI documentation is served at **`/api/docs`**.

### Docker Compose

```bash
cd backend
export POSTGRES_PASSWORD=your_secure_password
docker compose up --build -d
```

---

## Android Client URL Alignment

When connecting the Android client via BuildConfig or `AppConfig.configure(...)`:
- Set `ZESTORY_API_BASE_URL` ending with `/api/` (for example, `https://api.zestory.example.com/api/`).
- Retrofit appends `v1/...` relative paths cleanly (`https://api.zestory.example.com/api/v1/auth/login`, `https://api.zestory.example.com/api/v1/ai-gateway/recipes/generate`, etc.).
- Cleartext HTTP remains disabled in release builds via `network_security_config.xml`.

---

## Troubleshooting

1. **Swagger/OpenAPI errors**: Ensure `npm run build` succeeds before starting; Swagger inspects TypeScript DTO decorators compiled cleanly by Nest CLI.
2. **Prisma connection error on startup**: Verify PostgreSQL is reachable via `DATABASE_URL` and run `npx prisma migrate deploy`. Health endpoint `/api/v1/health/ready` reports exact DB & Redis readiness.
3. **AI returns `NOT_CONFIGURED`**: Verify `NEMOTRON_API_KEY` or `ERNIE_API_KEY` are set in server `.env` (never on Android). Check `/api/v1/ai-gateway/status`.
