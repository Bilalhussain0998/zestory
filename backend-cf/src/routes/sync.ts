import { HttpApiError, jsonResponse, readJsonBody, requireAuth } from '../router.ts';
import type { WorkerEnv } from '../types.ts';

interface SyncChangeInput {
  operationId: string;
  domain: string;
  entityId: string;
  operationType: string;
  version: number;
  updatedAtMillis: number;
  deviceId: string;
  payloadDigest: string;
  workspaceId?: string | null;
}

interface TombstoneInput {
  tombstoneId: string;
  domain: string;
  entityId: string;
  workspaceId?: string | null;
  deletedByUserId: string;
  deletedAtMillis: number;
  retentionUntilMillis: number;
}

async function assertWorkspaceMembership(env: WorkerEnv, workspaceId: string, userId: string) {
  const member = await env.DB.prepare(
    `SELECT role, membership_status, granted_permissions_json, revoked_permissions_json
     FROM household_members WHERE household_id = ? AND user_id = ?`,
  )
    .bind(workspaceId, userId)
    .first<{
      role: string;
      membership_status: string;
      granted_permissions_json: string;
      revoked_permissions_json: string;
    }>();
  if (!member || member.membership_status !== 'ACTIVE') {
    throw new HttpApiError(403, 'WORKSPACE_ACCESS_DENIED', 'Not an active member of this workspace.');
  }
  return member;
}

export async function handleSyncRoutes(
  method: string,
  subPath: string,
  url: URL,
  request: Request,
  env: WorkerEnv,
): Promise<Response | null> {
  if (method === 'POST' && subPath === '/api/v1/sync/push') {
    const user = await requireAuth(request, env);
    const body = await readJsonBody<{
      idempotencyKey?: string;
      deviceId?: string;
      workspaceId?: string | null;
      changes?: SyncChangeInput[];
      tombstones?: TombstoneInput[];
    }>(request);

    const workspaceId = body.workspaceId || null;
    if (workspaceId) {
      await assertWorkspaceMembership(env, workspaceId, user.userId);
    }

    const acceptedOperationIds: string[] = [];
    const acceptedTombstoneIds: string[] = [];
    const conflicts: Record<string, unknown>[] = [];
    let maxSeq = 0;
    const now = Date.now();

    for (const change of body.changes ?? []) {
      const existing = await env.DB.prepare(
        `SELECT server_seq FROM sync_change_log WHERE operation_id = ?`,
      )
        .bind(change.operationId)
        .first<{ server_seq: number }>();

      if (existing) {
        acceptedOperationIds.push(change.operationId);
        maxSeq = Math.max(maxSeq, existing.server_seq);
        continue;
      }

      const latest = workspaceId
        ? await env.DB.prepare(
            `SELECT entity_version, payload_digest, created_at
             FROM sync_change_log
             WHERE domain = ? AND entity_id = ? AND household_id = ?
             ORDER BY entity_version DESC LIMIT 1`,
          )
            .bind(change.domain, change.entityId, workspaceId)
            .first<{ entity_version: number; payload_digest: string; created_at: number }>()
        : await env.DB.prepare(
            `SELECT entity_version, payload_digest, created_at
             FROM sync_change_log
             WHERE user_id = ? AND domain = ? AND entity_id = ? AND household_id IS NULL
             ORDER BY entity_version DESC LIMIT 1`,
          )
            .bind(user.userId, change.domain, change.entityId)
            .first<{ entity_version: number; payload_digest: string; created_at: number }>();

      if (latest && latest.entity_version >= change.version && latest.payload_digest !== change.payloadDigest) {
        const confId = `conf_${crypto.randomUUID().slice(0, 10)}`;
        const entityTitle = `${change.domain}:${change.entityId}`;
        const sourceSummary = `Concurrent edit on device ${body.deviceId || 'unknown'}`;
        const localSummary = `v${change.version} (${change.payloadDigest})`;
        const remoteSummary = `v${latest.entity_version} (${latest.payload_digest})`;

        await env.DB.prepare(
          `INSERT INTO sync_conflicts (
            id, user_id, household_id, domain, entity_id, entity_title,
            local_version, remote_version, local_modified_at, remote_modified_at,
            source_summary, local_summary, remote_summary, is_resolved, created_at
          ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?)`,
        )
          .bind(
            confId,
            user.userId,
            workspaceId,
            change.domain,
            change.entityId,
            entityTitle,
            change.version,
            latest.entity_version,
            change.updatedAtMillis,
            latest.created_at,
            sourceSummary,
            localSummary,
            remoteSummary,
            now,
          )
          .run();

        conflicts.push({
          id: confId,
          domain: change.domain,
          entityId: change.entityId,
          entityTitle,
          localVersion: change.version,
          remoteVersion: latest.entity_version,
          localModifiedAtMillis: change.updatedAtMillis,
          remoteModifiedAtMillis: latest.created_at,
          sourceSummary,
          localSummary,
          remoteSummary,
          isResolved: false,
          appliedPolicy: null,
          resolvedAtMillis: null,
          workspaceId,
        });
        continue;
      }

      const res = await env.DB.prepare(
        `INSERT INTO sync_change_log (
          operation_id, user_id, household_id, domain, entity_id, operation_type,
          entity_version, device_id, payload_digest, payload_json, idempotency_key, created_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      )
        .bind(
          change.operationId,
          user.userId,
          workspaceId,
          change.domain,
          change.entityId,
          change.operationType,
          change.version,
          change.deviceId,
          change.payloadDigest,
          JSON.stringify(change),
          body.idempotencyKey ?? change.operationId,
          now,
        )
        .run();

      acceptedOperationIds.push(change.operationId);
      if (typeof res.meta.last_row_id === 'number') {
        maxSeq = Math.max(maxSeq, res.meta.last_row_id);
      }
    }

    for (const tomb of body.tombstones ?? []) {
      await env.DB.prepare(
        `INSERT OR IGNORE INTO deletion_tombstones (
          tombstone_id, user_id, household_id, domain, entity_id,
          deleted_by_user, deleted_at, retention_until, can_restore
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1)`,
      )
        .bind(
          tomb.tombstoneId,
          user.userId,
          workspaceId,
          tomb.domain,
          tomb.entityId,
          tomb.deletedByUserId,
          tomb.deletedAtMillis,
          tomb.retentionUntilMillis,
        )
        .run();
      acceptedTombstoneIds.push(tomb.tombstoneId);
    }

    return jsonResponse({
      acceptedOperationIds,
      acceptedTombstoneIds,
      serverTimestampMillis: now,
      conflicts,
      nextCursorToken: maxSeq > 0 ? String(maxSeq) : null,
    });
  }

  if (method === 'GET' && subPath === '/api/v1/sync/pull') {
    const user = await requireAuth(request, env);
    const domain = (url.searchParams.get('domain') ?? '').trim();
    if (!domain) {
      throw new HttpApiError(400, 'DOMAIN_REQUIRED', 'domain query parameter required.');
    }
    const workspaceId = url.searchParams.get('workspaceId')?.trim() || null;
    const cursorSeq = Number(url.searchParams.get('cursor') ?? 0) || 0;
    const limit = Math.min(Math.max(Number(url.searchParams.get('limit') ?? 50) || 50, 1), 200);

    if (workspaceId) {
      await assertWorkspaceMembership(env, workspaceId, user.userId);
    }

    const logs = workspaceId
      ? await env.DB.prepare(
          `SELECT server_seq, payload_json FROM sync_change_log
           WHERE domain = ? AND household_id = ? AND server_seq > ?
           ORDER BY server_seq ASC LIMIT ?`,
        )
          .bind(domain, workspaceId, cursorSeq, limit + 1)
          .all<{ server_seq: number; payload_json: string }>()
      : await env.DB.prepare(
          `SELECT server_seq, payload_json FROM sync_change_log
           WHERE domain = ? AND user_id = ? AND household_id IS NULL AND server_seq > ?
           ORDER BY server_seq ASC LIMIT ?`,
        )
          .bind(domain, user.userId, cursorSeq, limit + 1)
          .all<{ server_seq: number; payload_json: string }>();

    const hasMore = logs.results.length > limit;
    const page = hasMore ? logs.results.slice(0, limit) : logs.results;
    const nextCursorToken =
      page.length > 0 ? String(page[page.length - 1].server_seq) : url.searchParams.get('cursor') ?? null;

    const tombstones = workspaceId
      ? await env.DB.prepare(
          `SELECT * FROM deletion_tombstones WHERE domain = ? AND household_id = ? LIMIT ?`,
        )
          .bind(domain, workspaceId, limit)
          .all<Record<string, unknown>>()
      : await env.DB.prepare(
          `SELECT * FROM deletion_tombstones WHERE domain = ? AND user_id = ? AND household_id IS NULL LIMIT ?`,
        )
          .bind(domain, user.userId, limit)
          .all<Record<string, unknown>>();

    const conflicts = workspaceId
      ? await env.DB.prepare(
          `SELECT * FROM sync_conflicts WHERE domain = ? AND household_id = ? AND is_resolved = 0`,
        )
          .bind(domain, workspaceId)
          .all<Record<string, unknown>>()
      : await env.DB.prepare(
          `SELECT * FROM sync_conflicts WHERE domain = ? AND user_id = ? AND household_id IS NULL AND is_resolved = 0`,
        )
          .bind(domain, user.userId)
          .all<Record<string, unknown>>();

    return jsonResponse({
      domain,
      nextCursorToken,
      hasMore,
      changedEntitiesJson: page.map((r) => r.payload_json),
      tombstones: tombstones.results.map((t) => ({
        tombstoneId: t.tombstone_id,
        domain: t.domain,
        entityId: t.entity_id,
        workspaceId: t.household_id ?? null,
        deletedByUserId: t.deleted_by_user,
        deletedAtMillis: t.deleted_at,
        syncedAtMillis: t.deleted_at,
        retentionUntilMillis: t.retention_until,
        canRestore: t.can_restore === 1,
      })),
      conflicts: conflicts.results.map((c) => ({
        id: c.id,
        domain: c.domain,
        entityId: c.entity_id,
        entityTitle: c.entity_title,
        localVersion: c.local_version,
        remoteVersion: c.remote_version,
        localModifiedAtMillis: c.local_modified_at,
        remoteModifiedAtMillis: c.remote_modified_at,
        sourceSummary: c.source_summary,
        localSummary: c.local_summary,
        remoteSummary: c.remote_summary,
        isResolved: c.is_resolved === 1,
        appliedPolicy: c.applied_policy ?? null,
        resolvedAtMillis: c.resolved_at ?? null,
        workspaceId: c.household_id ?? null,
      })),
      serverTimestampMillis: Date.now(),
    });
  }

  const resolveMatch = subPath.match(/^\/api\/v1\/sync\/conflicts\/([^/]+)\/resolve$/);
  if (method === 'POST' && resolveMatch) {
    const user = await requireAuth(request, env);
    const conflictId = decodeURIComponent(resolveMatch[1]);
    const body = await readJsonBody<{ policy?: string }>(request);
    if (!body.policy) {
      throw new HttpApiError(400, 'POLICY_REQUIRED', 'Resolution policy is required.');
    }
    const conflict = await env.DB.prepare(`SELECT id, user_id, household_id FROM sync_conflicts WHERE id = ?`)
      .bind(conflictId)
      .first<{ id: string; user_id: string; household_id: string | null }>();
    if (!conflict) {
      throw new HttpApiError(404, 'CONFLICT_NOT_FOUND', 'Conflict record not found.');
    }
    if (conflict.household_id) {
      await assertWorkspaceMembership(env, conflict.household_id, user.userId);
    } else if (conflict.user_id !== user.userId) {
      throw new HttpApiError(403, 'FORBIDDEN', 'Access denied.');
    }

    await env.DB.prepare(
      `UPDATE sync_conflicts SET is_resolved = 1, applied_policy = ?, resolved_at = ? WHERE id = ?`,
    )
      .bind(body.policy, Date.now(), conflictId)
      .run();

    return jsonResponse(true);
  }

  return null;
}
