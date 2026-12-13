# Zestory Phase 14 — Backend Integration Contracts

Zestory Android operates 100% locally in Guest Mode and Local-First mode using Room (`zestory_local.db` v12) and Jetpack DataStore. The client exposes provider-independent Kotlin interfaces (`com.example.core.backend.*`) aligned with a production **NestJS + TypeScript** API, **PostgreSQL + Prisma** relational database, **Redis + BullMQ** background workers, and **S3 / GCS** encrypted object storage.

## 1. Recommended Backend Stack Alignment
- **API Gateway / Backend**: NestJS + TypeScript REST/OpenAPI controllers with DTO validation (`class-validator`), JWT access tokens (short-lived) + rotating refresh tokens, and rate-limiting guards via Redis.
- **Database**: PostgreSQL + Prisma schema mirroring Zestory domain entities, `version BIGINT`, `updated_at TIMESTAMP`, `deleted_at TIMESTAMP` (tombstone retention), and `client_operation_id UUID` idempotency keys.
- **Background Jobs**: Redis + BullMQ workers for email verification/password resets, async backup checksum verification, tombstone pruning, and household invitation notifications.
- **Object Storage**: S3 or GCS private buckets for user-initiated cloud backup blobs using short-lived pre-signed upload URLs (`SignedBackupUploadTargetDto`).

## 2. REST Endpoint Contracts

### Authentication & Sessions (`AuthBackendProvider`)
- `POST /v1/auth/signup` — Email/password registration (Argon2id/bcrypt password hash server-side; issues access + rotating refresh token).
- `POST /v1/auth/login` — Email/password login + device registration (`deviceId`, `deviceName`).
- `POST /v1/auth/google` — Exchanges Google Sign-In ID token verified server-side against Google JWKS.
- `POST /v1/auth/verify-email` — Requests email verification dispatch via BullMQ worker.
- `POST /v1/auth/password-reset` — Requests one-time reset token dispatch.
- `POST /v1/auth/refresh` — Rotates refresh token cleanly; detects token reuse revocation.
- `GET /v1/auth/sessions` — Returns active `AccountSessionInfo` list across user devices.
- `DELETE /v1/auth/sessions/:sessionId` — Revokes remote device session immediately.
- `POST /v1/auth/logout` — Revokes current session token.
- `DELETE /v1/account` — Requires `reauthVerificationToken`; enforces household ownership transfer guard before scheduling GDPR/account cascade deletion.

### Cloud Sync & Tombstones (`CloudSyncBackendProvider`)
- `POST /v1/sync/push` — Accepts `SyncPushBatchRequestDto` with required `idempotencyKey` header/body field. Server deduplicates repeated `operationId`s safely and returns `acceptedOperationIds`, `acceptedTombstoneIds`, and any `conflicts`.
- `GET /v1/sync/pull?domain=<SyncDomain>&workspaceId=<id>&cursor=<token>&limit=50` — Returns cursor-paginated changes, tombstones, and conflicts (`SyncPullDeltaResponseDto`).
- `POST /v1/sync/conflicts/:id/resolve` — Applies `DataConflictResolutionPolicy` server-side.

### Cloud Backups (`CloudBackupBackendProvider`)
- `POST /v1/backups/upload-target` — Validates backup schema version & metadata and returns pre-signed S3/GCS URL (`SignedBackupUploadTargetDto`).
- `PUT <presignedUploadUrl>` — Client uploads SHA-256 checksummed (and optionally passphrase AES-GCM encrypted) JSON blob directly to private object storage.
- `GET /v1/backups` — Lists verified remote backup manifests (`BackupMetadata`).
- `GET /v1/backups/:backupId/download` — Streams remote backup snapshot after auth & ownership check.

## 3. Security & Secret Boundaries
- Android client never embeds database credentials, S3/GCS IAM secrets, OAuth client secrets, or API master keys.
- Access & refresh tokens live exclusively inside `AndroidKeystoreCredentialVault` (`AES/GCM/NoPadding`), stored in `zestory_secure_auth_vault` which is excluded from Android Auto Backup (`backup_rules.xml`) and device-to-device extraction (`data_extraction_rules.xml`).
- Client JSON/CSV/PDF exports and SAF backup files explicitly strip all auth tokens, session IDs, and internal security material.
