import { HttpApiError, jsonResponse, readJsonBody, requireAuth } from '../router.ts';
import type { WorkerEnv } from '../types.ts';

type HouseholdRole = 'OWNER' | 'ADMIN' | 'MEMBER' | 'LIMITED';
type HouseholdPermission =
  | 'HOUSEHOLD_VIEW'
  | 'INVENTORY_WRITE'
  | 'SHOPPING_WRITE'
  | 'MEAL_PLAN_WRITE'
  | 'MEMBERS_MANAGE'
  | 'CONFLICT_RESOLVE'
  | 'SETTINGS_WRITE';

const ROLE_DEFAULT_PERMISSIONS: Record<HouseholdRole, Set<HouseholdPermission>> = {
  OWNER: new Set([
    'HOUSEHOLD_VIEW',
    'INVENTORY_WRITE',
    'SHOPPING_WRITE',
    'MEAL_PLAN_WRITE',
    'MEMBERS_MANAGE',
    'CONFLICT_RESOLVE',
    'SETTINGS_WRITE',
  ]),
  ADMIN: new Set([
    'HOUSEHOLD_VIEW',
    'INVENTORY_WRITE',
    'SHOPPING_WRITE',
    'MEAL_PLAN_WRITE',
    'MEMBERS_MANAGE',
    'CONFLICT_RESOLVE',
    'SETTINGS_WRITE',
  ]),
  MEMBER: new Set(['HOUSEHOLD_VIEW', 'INVENTORY_WRITE', 'SHOPPING_WRITE', 'MEAL_PLAN_WRITE']),
  LIMITED: new Set(['HOUSEHOLD_VIEW', 'SHOPPING_WRITE']),
};

function hasPermission(
  role: string,
  granted: string[],
  revoked: string[],
  required: HouseholdPermission,
): boolean {
  if (revoked.includes(required)) return false;
  if (granted.includes(required)) return true;
  return ROLE_DEFAULT_PERMISSIONS[role as HouseholdRole]?.has(required) ?? false;
}

async function requireHouseholdPermission(
  env: WorkerEnv,
  householdId: string,
  userId: string,
  required: HouseholdPermission,
) {
  const member = await env.DB.prepare(
    `SELECT * FROM household_members WHERE household_id = ? AND user_id = ?`,
  )
    .bind(householdId, userId)
    .first<{
      id: string;
      role: string;
      membership_status: string;
      granted_permissions_json: string;
      revoked_permissions_json: string;
    }>();

  if (!member || member.membership_status !== 'ACTIVE') {
    throw new HttpApiError(403, 'HOUSEHOLD_MEMBERSHIP_DENIED', 'You are not an active member of this household.');
  }
  const granted = JSON.parse(member.granted_permissions_json || '[]') as string[];
  const revoked = JSON.parse(member.revoked_permissions_json || '[]') as string[];
  if (!hasPermission(member.role, granted, revoked, required)) {
    throw new HttpApiError(403, 'HOUSEHOLD_PERMISSION_DENIED', `Your role (${member.role}) lacks ${required}.`);
  }
  return member;
}

function randomInviteCode(): string {
  const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  const buf = new Uint8Array(8);
  crypto.getRandomValues(buf);
  return Array.from(buf, (b) => chars[b % chars.length]).join('');
}

export async function handleHouseholdRoutes(
  method: string,
  subPath: string,
  request: Request,
  env: WorkerEnv,
): Promise<Response | null> {
  if (method === 'POST' && subPath === '/api/v1/households') {
    const user = await requireAuth(request, env);
    const body = await readJsonBody<{ name?: string; description?: string; defaultServings?: number }>(request);
    const name = (body.name ?? '').trim();
    if (!name) throw new HttpApiError(400, 'NAME_REQUIRED', 'Household name is required.');

    const dbUser = await env.DB.prepare(`SELECT display_name FROM users WHERE id = ?`)
      .bind(user.userId)
      .first<{ display_name: string }>();

    const hhId = `hh_${crypto.randomUUID().slice(0, 12)}`;
    const memberId = `hm_${crypto.randomUUID().slice(0, 12)}`;
    const now = Date.now();
    const displayName = dbUser?.display_name ?? 'Owner';
    const servings = Math.min(Math.max(Number(body.defaultServings ?? 4) || 4, 1), 24);

    await env.DB.batch([
      env.DB.prepare(
        `INSERT INTO households (id, name, description, owner_user_id, default_servings, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?, ?, ?)`,
      ).bind(hhId, name, (body.description ?? '').trim(), user.userId, servings, now, now),
      env.DB.prepare(
        `INSERT INTO household_members (id, household_id, user_id, display_name, role, membership_status, joined_at)
         VALUES (?, ?, ?, ?, 'OWNER', 'ACTIVE', ?)`,
      ).bind(memberId, hhId, user.userId, displayName, now),
      env.DB.prepare(
        `INSERT INTO household_activities (id, household_id, actor_user_id, actor_name, category, title, summary, created_at)
         VALUES (?, ?, ?, ?, 'HOUSEHOLD_CREATED', 'Household Created', ?, ?)`,
      ).bind(`ha_${crypto.randomUUID().slice(0, 12)}`, hhId, user.userId, displayName, `Created household "${name}"`, now),
    ]);

    return jsonResponse(
      {
        id: hhId,
        name,
        description: (body.description ?? '').trim(),
        ownerUserId: user.userId,
        defaultServings: servings,
        members: [
          {
            id: memberId,
            householdId: hhId,
            userId: user.userId,
            displayName,
            role: 'OWNER',
            membershipStatus: 'ACTIVE',
          },
        ],
      },
      201,
    );
  }

  if (method === 'GET' && subPath === '/api/v1/households') {
    const user = await requireAuth(request, env);
    const rows = await env.DB.prepare(
      `SELECT h.* FROM households h
       JOIN household_members m ON m.household_id = h.id
       WHERE h.deleted_at IS NULL AND m.user_id = ? AND m.membership_status = 'ACTIVE'
       ORDER BY h.updated_at DESC`,
    )
      .bind(user.userId)
      .all<Record<string, unknown>>();

    const list = [];
    for (const h of rows.results) {
      const members = await env.DB.prepare(
        `SELECT id, household_id, user_id, display_name, role, membership_status FROM household_members WHERE household_id = ?`,
      )
        .bind(h.id)
        .all<Record<string, unknown>>();
      list.push({
        id: h.id,
        name: h.name,
        description: h.description,
        ownerUserId: h.owner_user_id,
        defaultServings: h.default_servings,
        members: members.results.map((m) => ({
          id: m.id,
          householdId: m.household_id,
          userId: m.user_id,
          displayName: m.display_name,
          role: m.role,
          membershipStatus: m.membership_status,
        })),
      });
    }
    return jsonResponse(list);
  }

  if (method === 'POST' && subPath === '/api/v1/households/invitations/accept') {
    const user = await requireAuth(request, env);
    const body = await readJsonBody<{ inviteCode?: string }>(request);
    const code = (body.inviteCode ?? '').trim().toUpperCase();
    const inv = await env.DB.prepare(`SELECT * FROM household_invitations WHERE invite_code = ?`)
      .bind(code)
      .first<Record<string, unknown>>();

    if (!inv || inv.status !== 'PENDING' || Number(inv.expires_at) < Date.now()) {
      throw new HttpApiError(400, 'INVALID_INVITATION', 'Invitation invalid or expired.');
    }
    const dbUser = await env.DB.prepare(`SELECT display_name FROM users WHERE id = ?`)
      .bind(user.userId)
      .first<{ display_name: string }>();

    const memberId = `hm_${crypto.randomUUID().slice(0, 12)}`;
    const now = Date.now();
    await env.DB.batch([
      env.DB.prepare(
        `INSERT INTO household_members (id, household_id, user_id, display_name, role, membership_status, joined_at)
         VALUES (?, ?, ?, ?, ?, 'ACTIVE', ?)
         ON CONFLICT(household_id, user_id) DO UPDATE SET membership_status = 'ACTIVE', role = excluded.role`,
      ).bind(memberId, inv.household_id, user.userId, dbUser?.display_name ?? 'Member', inv.assigned_role, now),
      env.DB.prepare(
        `UPDATE household_invitations SET status = 'ACCEPTED', accepted_by_user_id = ? WHERE id = ?`,
      ).bind(user.userId, inv.id),
      env.DB.prepare(
        `INSERT INTO household_activities (id, household_id, actor_user_id, actor_name, category, title, summary, created_at)
         VALUES (?, ?, ?, ?, 'MEMBER_JOINED', 'Member Joined', ?, ?)`,
      ).bind(
        `ha_${crypto.randomUUID().slice(0, 12)}`,
        inv.household_id,
        user.userId,
        dbUser?.display_name ?? 'Member',
        `${dbUser?.display_name ?? 'Member'} joined the household`,
        now,
      ),
    ]);

    return jsonResponse({
      id: memberId,
      householdId: inv.household_id,
      userId: user.userId,
      displayName: dbUser?.display_name ?? 'Member',
      role: inv.assigned_role,
      membershipStatus: 'ACTIVE',
    });
  }

  const hhDetailMatch = subPath.match(/^\/api\/v1\/households\/([^/]+)$/);
  if (method === 'GET' && hhDetailMatch) {
    const user = await requireAuth(request, env);
    const householdId = decodeURIComponent(hhDetailMatch[1]);
    await requireHouseholdPermission(env, householdId, user.userId, 'HOUSEHOLD_VIEW');

    const hh = await env.DB.prepare(`SELECT * FROM households WHERE id = ? AND deleted_at IS NULL`)
      .bind(householdId)
      .first<Record<string, unknown>>();
    if (!hh) throw new HttpApiError(404, 'HOUSEHOLD_NOT_FOUND', 'Household not found.');

    const members = await env.DB.prepare(`SELECT * FROM household_members WHERE household_id = ?`)
      .bind(householdId)
      .all<Record<string, unknown>>();
    const invitations = await env.DB.prepare(
      `SELECT * FROM household_invitations WHERE household_id = ? AND status = 'PENDING'`,
    )
      .bind(householdId)
      .all<Record<string, unknown>>();

    return jsonResponse({
      id: hh.id,
      name: hh.name,
      description: hh.description,
      ownerUserId: hh.owner_user_id,
      defaultServings: hh.default_servings,
      members: members.results,
      invitations: invitations.results,
    });
  }

  const inviteMatch = subPath.match(/^\/api\/v1\/households\/([^/]+)\/invitations$/);
  if (method === 'POST' && inviteMatch) {
    const user = await requireAuth(request, env);
    const householdId = decodeURIComponent(inviteMatch[1]);
    await requireHouseholdPermission(env, householdId, user.userId, 'MEMBERS_MANAGE');

    const body = await readJsonBody<{ targetEmail?: string; assignedRole?: string }>(request);
    const role = (body.assignedRole ?? 'MEMBER').toUpperCase();
    if (role === 'OWNER' || !['ADMIN', 'MEMBER', 'LIMITED'].includes(role)) {
      throw new HttpApiError(400, 'INVALID_INVITE_ROLE', 'assignedRole must be ADMIN, MEMBER, or LIMITED.');
    }

    const invId = `hinv_${crypto.randomUUID().slice(0, 12)}`;
    const inviteCode = randomInviteCode();
    const now = Date.now();
    const expiresAt = now + 7 * 24 * 3600 * 1000;
    const targetEmail = body.targetEmail?.trim().toLowerCase() ?? null;

    await env.DB.prepare(
      `INSERT INTO household_invitations (
        id, household_id, invited_by_user_id, target_email, invite_code, assigned_role, status, expires_at, created_at
      ) VALUES (?, ?, ?, ?, ?, ?, 'PENDING', ?, ?)`,
    )
      .bind(invId, householdId, user.userId, targetEmail, inviteCode, role, expiresAt, now)
      .run();

    return jsonResponse({
      id: invId,
      householdId,
      invitedByUserId: user.userId,
      targetEmail,
      inviteCode,
      assignedRole: role,
      status: 'PENDING',
      expiresAtMillis: expiresAt,
    });
  }

  const memberMatch = subPath.match(/^\/api\/v1\/households\/([^/]+)\/members\/([^/]+)$/);
  if (memberMatch && (method === 'PATCH' || method === 'DELETE')) {
    const user = await requireAuth(request, env);
    const householdId = decodeURIComponent(memberMatch[1]);
    const memberId = decodeURIComponent(memberMatch[2]);
    await requireHouseholdPermission(env, householdId, user.userId, 'MEMBERS_MANAGE');

    const member = await env.DB.prepare(`SELECT * FROM household_members WHERE id = ? AND household_id = ?`)
      .bind(memberId, householdId)
      .first<Record<string, unknown>>();
    if (!member) throw new HttpApiError(404, 'MEMBER_NOT_FOUND', 'Member not found.');

    if (method === 'DELETE') {
      if (member.role === 'OWNER') {
        throw new HttpApiError(403, 'OWNER_REMOVAL_BLOCKED', 'Transfer ownership before removing owner.');
      }
      await env.DB.prepare(`UPDATE household_members SET membership_status = 'REMOVED' WHERE id = ?`).bind(memberId).run();
      return jsonResponse({ id: memberId, membershipStatus: 'REMOVED' });
    }

    const body = await readJsonBody<{
      role?: string;
      grantedPermissions?: string[];
      revokedPermissions?: string[];
    }>(request);
    const newRole = (body.role ?? String(member.role)).toUpperCase();
    if (member.role === 'OWNER' && newRole !== 'OWNER') {
      throw new HttpApiError(403, 'OWNER_IMMUTABLE', 'Use ownership transfer before demoting owner.');
    }
    const granted = body.grantedPermissions ?? JSON.parse(String(member.granted_permissions_json || '[]'));
    const revoked = body.revokedPermissions ?? JSON.parse(String(member.revoked_permissions_json || '[]'));

    await env.DB.prepare(
      `UPDATE household_members SET role = ?, granted_permissions_json = ?, revoked_permissions_json = ? WHERE id = ?`,
    )
      .bind(newRole, JSON.stringify(granted), JSON.stringify(revoked), memberId)
      .run();

    return jsonResponse({
      id: memberId,
      householdId,
      role: newRole,
      grantedPermissions: granted,
      revokedPermissions: revoked,
    });
  }

  const hhSyncMatch = subPath.match(/^\/api\/v1\/households\/([^/]+)\/sync$/);
  if (method === 'POST' && hhSyncMatch) {
    const user = await requireAuth(request, env);
    const householdId = decodeURIComponent(hhSyncMatch[1]);
    await requireHouseholdPermission(env, householdId, user.userId, 'HOUSEHOLD_VIEW');

    const body = await readJsonBody<{
      operations?: Array<{ operationKey: string; resourceType: string; resourceId: string; summary: string }>;
    }>(request);
    const dbUser = await env.DB.prepare(`SELECT display_name FROM users WHERE id = ?`)
      .bind(user.userId)
      .first<{ display_name: string }>();

    let appliedCount = 0;
    let skippedDuplicateCount = 0;
    const now = Date.now();

    for (const op of body.operations ?? []) {
      const dedupId = `hh_op:${householdId}:${op.operationKey}`;
      const existing = await env.DB.prepare(`SELECT server_seq FROM sync_change_log WHERE operation_id = ?`)
        .bind(dedupId)
        .first();
      if (existing) {
        skippedDuplicateCount += 1;
        continue;
      }

      await env.DB.batch([
        env.DB.prepare(
          `INSERT INTO sync_change_log (
            operation_id, user_id, household_id, domain, entity_id, operation_type,
            entity_version, device_id, payload_digest, payload_json, idempotency_key, created_at
          ) VALUES (?, ?, ?, 'HOUSEHOLD', ?, 'UPSERT', 1, 'client', ?, ?, ?, ?)`,
        ).bind(
          dedupId,
          user.userId,
          householdId,
          op.resourceId,
          op.operationKey,
          JSON.stringify({ resourceType: op.resourceType, resourceId: op.resourceId, summary: op.summary }),
          op.operationKey,
          now,
        ),
        env.DB.prepare(
          `INSERT INTO household_activities (
            id, household_id, actor_user_id, actor_name, category, title, summary, target_resource_id, target_resource_type, created_at
          ) VALUES (?, ?, ?, ?, ?, 'Synced Change', ?, ?, ?, ?)`,
        ).bind(
          `ha_${crypto.randomUUID().slice(0, 12)}`,
          householdId,
          user.userId,
          dbUser?.display_name ?? 'Member',
          op.resourceType,
          op.summary,
          op.resourceId,
          op.resourceType,
          now,
        ),
      ]);
      appliedCount += 1;
    }

    return jsonResponse({
      isBackendConfigured: true,
      syncedCount: appliedCount + skippedDuplicateCount,
      failedCount: 0,
      message: `Synced ${appliedCount} new household operation(s) (${skippedDuplicateCount} idempotent replay(s) deduplicated).`,
    });
  }

  const hhActivitiesMatch = subPath.match(/^\/api\/v1\/households\/([^/]+)\/activities$/);
  if (method === 'GET' && hhActivitiesMatch) {
    const user = await requireAuth(request, env);
    const householdId = decodeURIComponent(hhActivitiesMatch[1]);
    await requireHouseholdPermission(env, householdId, user.userId, 'HOUSEHOLD_VIEW');

    const rows = await env.DB.prepare(
      `SELECT * FROM household_activities WHERE household_id = ? ORDER BY created_at DESC LIMIT 100`,
    )
      .bind(householdId)
      .all<Record<string, unknown>>();
    return jsonResponse(rows.results);
  }

  return null;
}
