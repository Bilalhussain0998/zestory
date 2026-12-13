import { BadRequestException, ForbiddenException } from '@nestjs/common';
import { createHash } from 'crypto';
import * as fs from 'fs';
import * as os from 'os';
import * as path from 'path';
import { JobQueueService } from '../src/queues/job-queue.service';
import { MediaStorageService } from '../src/storage/media-storage.service';
import { SyncController } from '../src/sync/sync.module';

describe('Cloud Sync, Media Storage Security & Background Queues', () => {
  let tmpDir: string;

  beforeEach(() => {
    tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'zestory_storage_test_'));
    process.env.STORAGE_LOCAL_DIR = tmpDir;
    process.env.STORAGE_SIGNING_SECRET = 'test_hmac_signing_secret';
    delete process.env.REDIS_URL;
  });

  afterEach(() => {
    fs.rmSync(tmpDir, { recursive: true, force: true });
    delete process.env.STORAGE_LOCAL_DIR;
    delete process.env.STORAGE_SIGNING_SECRET;
  });

  test('SyncController enforces workspace membership, idempotent replay, and detects version conflicts', async () => {
    let seq = 1;
    const changeLogs: any[] = [];
    const tombstones: any[] = [];
    const conflicts: any[] = [];

    const prismaMock: any = {
      householdMember: {
        findUnique: jest.fn(async ({ where }: any) => {
          if (where.householdId_userId.householdId === 'hh_team' && where.householdId_userId.userId === 'usr_a') {
            return { membershipStatus: 'ACTIVE' };
          }
          return null;
        }),
      },
      syncChangeLog: {
        findUnique: jest.fn(async ({ where }: any) => changeLogs.find((c) => c.operationId === where.operationId) ?? null),
        findFirst: jest.fn(async ({ where }: any) => {
          const matching = changeLogs
            .filter(
              (c) =>
                c.userId === where.userId &&
                c.domain === where.domain &&
                c.entityId === where.entityId &&
                (c.householdId ?? null) === (where.householdId ?? null),
            )
            .sort((a, b) => b.entityVersion - a.entityVersion);
          return matching[0] ?? null;
        }),
        findMany: jest.fn(async ({ where, take }: any) =>
          changeLogs
            .filter((c) => c.domain === where.domain && c.serverSeq > (where.serverSeq?.gt ?? 0))
            .slice(0, take),
        ),
        create: jest.fn(async ({ data }: any) => {
          const row = { ...data, serverSeq: seq++, createdAt: new Date() };
          changeLogs.push(row);
          return row;
        }),
      },
      deletionTombstone: {
        upsert: jest.fn(async ({ where, create }: any) => {
          const existing = tombstones.find((t) => t.tombstoneId === where.tombstoneId);
          if (!existing) {
            const row = { ...create, canRestore: true };
            tombstones.push(row);
            return row;
          }
          return existing;
        }),
        findMany: jest.fn(async ({ where }: any) => tombstones.filter((t) => t.domain === where.domain)),
      },
      syncConflict: {
        create: jest.fn(async ({ data }: any) => {
          const row = { ...data, isResolved: false, appliedPolicy: null, resolvedAt: null };
          conflicts.push(row);
          return row;
        }),
        findMany: jest.fn(async () => conflicts.filter((c) => !c.isResolved)),
      },
    };

    const queue = new JobQueueService();
    const controller = new SyncController(prismaMock, queue);
    const principal: any = { userId: 'usr_a', sessionId: 's_1', email: 'a@test.com' };

    // 1. Cross-workspace push denied for non-member
    await expect(
      controller.pushBatch(
        { userId: 'usr_outsider', sessionId: 's_2', email: 'o@test.com' },
        { idempotencyKey: 'k0', deviceId: 'd2', workspaceId: 'hh_team', changes: [], tombstones: [] },
      ),
    ).rejects.toThrow(ForbiddenException);

    // 2. Push new change + idempotent replay
    const firstPush = await controller.pushBatch(principal, {
      idempotencyKey: 'batch_1',
      deviceId: 'dev_1',
      workspaceId: 'hh_team',
      changes: [
        {
          operationId: 'op_inv_1_v2',
          domain: 'INVENTORY',
          entityId: 'inv_tomato',
          operationType: 'UPSERT',
          version: 2,
          updatedAtMillis: Date.now(),
          deviceId: 'dev_1',
          payloadDigest: 'digest_v2',
          workspaceId: 'hh_team',
        },
      ],
      tombstones: [],
    });
    expect(firstPush.acceptedOperationIds).toEqual(['op_inv_1_v2']);
    expect(firstPush.conflicts).toHaveLength(0);

    // Replay same operationId -> accepted idempotently without duplicating row
    const replay = await controller.pushBatch(principal, {
      idempotencyKey: 'batch_1',
      deviceId: 'dev_1',
      workspaceId: 'hh_team',
      changes: [
        {
          operationId: 'op_inv_1_v2',
          domain: 'INVENTORY',
          entityId: 'inv_tomato',
          operationType: 'UPSERT',
          version: 2,
          updatedAtMillis: Date.now(),
          deviceId: 'dev_1',
          payloadDigest: 'digest_v2',
          workspaceId: 'hh_team',
        },
      ],
      tombstones: [],
    });
    expect(replay.acceptedOperationIds).toEqual(['op_inv_1_v2']);
    expect(changeLogs).toHaveLength(1);

    // 3. Conflicting edit with stale/equal version & different digest creates conflict
    const conflictingPush = await controller.pushBatch(principal, {
      idempotencyKey: 'batch_2',
      deviceId: 'dev_2',
      workspaceId: 'hh_team',
      changes: [
        {
          operationId: 'op_inv_1_stale',
          domain: 'INVENTORY',
          entityId: 'inv_tomato',
          operationType: 'UPSERT',
          version: 2,
          updatedAtMillis: Date.now(),
          deviceId: 'dev_2',
          payloadDigest: 'digest_different',
          workspaceId: 'hh_team',
        },
      ],
      tombstones: [],
    });
    expect(conflictingPush.conflicts).toHaveLength(1);
    expect(conflictingPush.conflicts[0].entityId).toBe('inv_tomato');

    // 4. Cursor-paginated pull returns changes & open conflicts
    const pull = await controller.pullDelta(principal, 'INVENTORY', 'hh_team', '0', '20');
    expect(pull.changedEntitiesJson).toHaveLength(1);
    expect(pull.conflicts).toHaveLength(1);

    // 5. Conflict resolution requires active household membership + CONFLICT_RESOLVE permission
    prismaMock.syncConflict.findUnique = jest.fn(async () => ({
      id: conflictingPush.conflicts[0].id,
      userId: 'usr_a',
      householdId: 'hh_team',
    }));
    prismaMock.syncConflict.update = jest.fn(async ({ data }: any) => data);
    await expect(
      controller.resolveConflict(
        { userId: 'usr_outsider', sessionId: 's_2', email: 'o@test.com' },
        conflictingPush.conflicts[0].id,
        { policy: 'KEEP_LOCAL' } as any,
      ),
    ).rejects.toThrow(ForbiddenException);

    prismaMock.householdMember.findUnique = jest.fn(async () => ({
      membershipStatus: 'ACTIVE',
      role: 'ADMIN',
      grantedPermissions: [],
      revokedPermissions: [],
    }));
    await expect(
      controller.resolveConflict(principal, conflictingPush.conflicts[0].id, { policy: 'KEEP_LOCAL' } as any),
    ).resolves.toBe(true);

    await queue.onModuleDestroy();
  });

  test('MediaStorageService confines paths, checks MIME/SHA-256, and verifies HMAC signed URLs', async () => {
    const storage = new MediaStorageService();

    // Path traversal blocked
    expect(() => storage.resolveConfinedPath('../../etc/passwd')).toThrow(ForbiddenException);
    expect(() => storage.resolveConfinedPath('backups/\0evil.json')).toThrow(ForbiddenException);

    // Unsupported MIME blocked
    expect(() => storage.validateMimeAndSize('application/x-executable', 512)).toThrow(BadRequestException);

    // Signed URL verification & tampering rejection
    const key = storage.createSafeObjectKey('user_1', 'backups', 'snapshot.zestory.json');
    const signed = storage.issueSignedToken(key, 'PUT', 120);
    expect(storage.verifySignedToken(key, 'PUT', signed.token)).toBe(true);
    expect(storage.verifySignedToken(key, 'GET', signed.token)).toBe(false);
    expect(storage.verifySignedToken(key, 'PUT', `${signed.token}tamper`)).toBe(false);

    // SHA-256 checksum mismatch rejected, valid payload round-trips cleanly
    const payload = Buffer.from('{"encrypted":true}', 'utf8');
    const sha256 = createHash('sha256').update(payload).digest('hex');

    await expect(storage.writeObject(key, payload, '0'.repeat(64))).rejects.toThrow(BadRequestException);
    const written = await storage.writeObject(key, payload, sha256);
    expect(written.sha256).toBe(sha256);
    const readBack = await storage.readObject(key);
    expect(readBack.equals(payload)).toBe(true);
  });

  test('JobQueueService uses memory-no-redis fallback cleanly with idempotency keys', async () => {
    const queue = new JobQueueService();
    expect(queue.getDriverName()).toBe('memory-no-redis');

    const j1 = await queue.enqueue('backup-verification', 'verify', { id: 'b1' }, { idempotencyKey: 'job_b1' });
    const j2 = await queue.enqueue('backup-verification', 'verify', { id: 'b1' }, { idempotencyKey: 'job_b1' });
    expect(j1.jobId).toBe('job_b1');
    expect(j2).toBe(j1);

    const updated = queue.markJobOutcome('job_b1', 'COMPLETED');
    expect(updated?.status).toBe('COMPLETED');
    expect(updated?.attempts).toBe(1);
    await queue.onModuleDestroy();
  });
});
