# Zestory Serverless Backend (Cloudflare Workers + D1 + R2 + OpenRouter)

Zero-VPS serverless backend implementing all `/api/v1/*` endpoints expected by the Zestory Android app:
- **Auth (`/api/v1/auth/*`, `/api/v1/account`)**: PBKDF2-SHA256 hashing, JWT HS256 access/refresh rotation with reuse-family revocation, and Google ID Token RS256 verification (via Google JWKS).
- **Cloud Sync (`/api/v1/sync/*`)**: Cursor-paginated D1 delta push/pull, version conflicts, and tombstones.
- **Backups & Media (`/api/v1/backups/*`, `/api/v1/media/*`)**: HMAC-signed upload URLs, SHA-256 verification, and Cloudflare R2 object storage.
- **Household Collaboration (`/api/v1/households/*`)**: Create households, invite codes, accept invitations, RBAC member management, shared sync operations, and activities.
- **OpenRouter AI Gateway (`/api/v1/ai-gateway/*`)**: Single `OPENROUTER_API_KEY` powering Vision ingredient recognition + Recipe generation/editing/substitutions/translation with deterministic server-side allergy & strict diet checks.

---

## Step-by-Step Deployment

### 1. Cloudflare Resources Banao
```bash
cd backend-cf
npm install
npx wrangler login
npx wrangler d1 create zestory-db
npx wrangler r2 bucket create zestory-storage
```
Copy the `database_id` output into `backend-cf/wrangler.toml`.

### 2. D1 Database Migrations Apply Karo
```bash
npx wrangler d1 migrations apply zestory-db --local
npx wrangler d1 migrations apply zestory-db --remote
```

### 3. Secrets Add Karo (`wrangler secret put`)
```bash
openssl rand -hex 32   # generate strong random secret
npx wrangler secret put JWT_ACCESS_SECRET
npx wrangler secret put JWT_REFRESH_SECRET
npx wrangler secret put STORAGE_SIGNING_SECRET
npx wrangler secret put OPENROUTER_API_KEY
npx wrangler secret put GOOGLE_OAUTH_CLIENT_IDS
```

### 4. Deploy & Verify
```bash
npx wrangler deploy
```
Then open:
- `https://<your-worker>.workers.dev/api/v1/health/ready`
- `https://<your-worker>.workers.dev/api/v1/ai-gateway/status`

### 5. Connect Android App
Set `AppConfig.API_BASE_URL` in `app/src/main/java/com/example/core/common/AppConfig.kt` to:
`https://<your-worker>.workers.dev/api/`
