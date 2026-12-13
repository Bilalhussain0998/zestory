import { ConflictException, ForbiddenException, UnauthorizedException } from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { JwtService } from '@nestjs/jwt';
import { HouseholdRole } from '@prisma/client';
import { AuthService, hashPasswordScrypt, verifyPasswordScrypt } from '../src/auth/auth.service';
import { HouseholdRbacGuard, hasHouseholdPermission } from '../src/common/guards/household-rbac.guard';
import { JobQueueService } from '../src/queues/job-queue.service';

describe('Authentication, Scrypt Hashing & Household RBAC', () => {
  beforeAll(() => {
    process.env.JWT_ACCESS_SECRET = 'test_access_secret_for_jest_only';
    process.env.JWT_REFRESH_SECRET = 'test_refresh_secret_for_jest_only';
  });

  function createInMemoryAuthHarness() {
    const users: any[] = [];
    const identities: any[] = [];
    const sessions: any[] = [];
    const verifications: any[] = [];
    const audits: any[] = [];

    const prismaMock: any = {
      user: {
        findUnique: jest.fn(async ({ where, include }: any) => {
          const u = users.find((x) => (where.email ? x.email === where.email : x.id === where.id));
          if (!u) return null;
          return {
            ...u,
            identities: include?.identities ? identities.filter((i) => i.userId === u.id) : undefined,
            ownedHouseholds: include?.ownedHouseholds ? u.ownedHouseholds ?? [] : undefined,
          };
        }),
        create: jest.fn(async ({ data }: any) => {
          const u = {
            id: `usr_${users.length + 1}`,
            email: data.email,
            displayName: data.displayName,
            preferredName: data.preferredName,
            emailVerified: data.emailVerified ?? false,
            deletedAt: null,
            ownedHouseholds: [],
          };
          users.push(u);
          if (data.identities?.create) {
            identities.push({ id: `id_${identities.length + 1}`, userId: u.id, ...data.identities.create });
          }
          return u;
        }),
        update: jest.fn(async ({ where, data }: any) => {
          const u = users.find((x) => x.id === where.id);
          if (u) Object.assign(u, data);
          return u;
        }),
      },
      session: {
        create: jest.fn(async ({ data }: any) => {
          const s = { ...data, createdAt: new Date(), lastActiveAt: new Date(), revokedAt: null, revokedReason: null };
          sessions.push(s);
          return s;
        }),
        findUnique: jest.fn(async ({ where, include }: any) => {
          const s = sessions.find((x) => x.id === where.id);
          if (!s) return null;
          return {
            ...s,
            user: include?.user ? users.find((u) => u.id === s.userId) : undefined,
          };
        }),
        update: jest.fn(async ({ where, data }: any) => {
          const s = sessions.find((x) => x.id === where.id);
          if (s) Object.assign(s, data);
          return s;
        }),
        updateMany: jest.fn(async ({ where, data }: any) => {
          let count = 0;
          for (const s of sessions) {
            const matchId = !where.id || s.id === where.id;
            const matchUser = !where.userId || s.userId === where.userId;
            const matchFamily = !where.tokenFamilyId || s.tokenFamilyId === where.tokenFamilyId;
            const matchUnrevoked = where.revokedAt === null ? s.revokedAt === null : true;
            if (matchId && matchUser && matchFamily && matchUnrevoked) {
              Object.assign(s, data);
              count++;
            }
          }
          return { count };
        }),
      },
      verificationToken: {
        create: jest.fn(async ({ data }: any) => {
          verifications.push(data);
          return data;
        }),
      },
      securityAuditEvent: {
        create: jest.fn(async ({ data }: any) => {
          audits.push(data);
          return data;
        }),
      },
      $transaction: jest.fn(async (ops: Promise<any>[]) => Promise.all(ops)),
    };

    const jwt = new JwtService();
    const queue = new JobQueueService();
    const service = new AuthService(prismaMock, jwt, queue);
    return { service, users, sessions, audits, queue };
  }

  test('scrypt password hashing creates unique salts and verifies accurately', async () => {
    const h1 = await hashPasswordScrypt('S3cureKitchen!');
    const h2 = await hashPasswordScrypt('S3cureKitchen!');
    expect(h1).not.toBe(h2);
    expect(h1.startsWith('scrypt:')).toBe(true);
    await expect(verifyPasswordScrypt('S3cureKitchen!', h1)).resolves.toBe(true);
    await expect(verifyPasswordScrypt('WrongPassword', h1)).resolves.toBe(false);
  });

  test('signup normalizes email, rejects duplicates, and login enforces password', async () => {
    const { service, queue } = createInMemoryAuthHarness();
    const reg = await service.signUp(
      {
        email: '  Chef.Alice@Example.COM ',
        passwordPlaintext: 'SuperSecret123',
        displayName: 'Alice',
        deviceId: 'pixel_8',
        deviceName: 'Pixel 8',
      },
      'corr_signup_1',
    );
    expect(reg.email).toBe('chef.alice@example.com');
    expect(reg.accessToken).toBeTruthy();
    expect(reg.refreshToken).toBeTruthy();

    await expect(
      service.signUp(
        {
          email: 'chef.alice@example.com',
          passwordPlaintext: 'SuperSecret123',
          displayName: 'Alice',
          deviceId: 'pixel_8',
          deviceName: 'Pixel 8',
        },
        'corr_dup',
      ),
    ).rejects.toThrow(ConflictException);

    await expect(
      service.login(
        {
          email: 'chef.alice@example.com',
          passwordPlaintext: 'WrongPass!',
          deviceId: 'pixel_8',
          deviceName: 'Pixel 8',
        },
        'corr_bad_login',
      ),
    ).rejects.toThrow(UnauthorizedException);

    const ok = await service.login(
      {
        email: 'chef.alice@example.com',
        passwordPlaintext: 'SuperSecret123',
        deviceId: 'pixel_8',
        deviceName: 'Pixel 8',
      },
      'corr_good_login',
    );
    expect(ok.userId).toBe(reg.userId);
    await queue.onModuleDestroy();
  });

  test('refresh token rotation revokes entire family on reuse attack', async () => {
    const { service, sessions, audits, queue } = createInMemoryAuthHarness();
    const initial = await service.signUp(
      {
        email: 'bob@zestory.test',
        passwordPlaintext: 'Password1234',
        displayName: 'Bob',
        deviceId: 'dev_1',
        deviceName: 'Device 1',
      },
      'corr_bob_1',
    );

    const rotated = await service.refreshSession(
      { refreshToken: initial.refreshToken, deviceId: 'dev_1' },
      'corr_bob_refresh_1',
    );
    expect(rotated.accessToken).not.toBe(initial.accessToken);
    expect(rotated.refreshToken).not.toBe(initial.refreshToken);

    // Replaying the already-rotated refresh token must revoke the whole family!
    await expect(
      service.refreshSession({ refreshToken: initial.refreshToken, deviceId: 'dev_1' }, 'corr_bob_replay'),
    ).rejects.toThrow(UnauthorizedException);

    expect(sessions.every((s) => s.revokedAt !== null)).toBe(true);
    expect(audits.some((a) => a.eventType === 'SESSION_REUSE_ALERT')).toBe(true);
    await queue.onModuleDestroy();
  });

  test('deleteAccount enforces shared household ownership transfer before deletion', async () => {
    const { service, users, queue } = createInMemoryAuthHarness();
    const reg = await service.signUp(
      {
        email: 'owner@zestory.test',
        passwordPlaintext: 'OwnerPass99',
        displayName: 'Owner',
        deviceId: 'dev_owner',
        deviceName: 'Owner Device',
      },
      'corr_owner',
    );
    // Attach an owned shared household with another active member
    users[0].ownedHouseholds = [
      {
        id: 'hh_shared_1',
        deletedAt: null,
        members: [
          { userId: reg.userId, membershipStatus: 'ACTIVE' },
          { userId: 'usr_other', membershipStatus: 'ACTIVE' },
        ],
      },
    ];

    await expect(
      service.deleteAccount(reg.userId, { reauthVerificationToken: '' }, 'corr_del_empty_reauth'),
    ).rejects.toThrow(ForbiddenException);

    await expect(
      service.deleteAccount(reg.userId, { reauthVerificationToken: 'OwnerPass99' }, 'corr_del_blocked'),
    ).rejects.toThrow(ConflictException);

    // Clear shared active other member -> deletion succeeds
    users[0].ownedHouseholds = [];
    const receipt = await service.deleteAccount(reg.userId, { reauthVerificationToken: 'OwnerPass99' }, 'corr_del_ok');
    expect(receipt.status).toBe('SCHEDULED');

    // Re-registering deleted account email must return ConflictException cleanly (not 500)
    await expect(
      service.signUp(
        {
          email: 'owner@zestory.test',
          passwordPlaintext: 'OwnerPass99',
          displayName: 'Owner',
          deviceId: 'dev_owner',
          deviceName: 'Owner Device',
        },
        'corr_resignup_deleted',
      ),
    ).rejects.toThrow(ConflictException);
    await queue.onModuleDestroy();
  });

  test('HouseholdRbacGuard enforces roles, overrides, and rejects cross-household access', async () => {
    expect(hasHouseholdPermission(HouseholdRole.LIMITED, [], [], 'MEAL_PLAN_WRITE')).toBe(false);
    expect(hasHouseholdPermission(HouseholdRole.LIMITED, ['MEAL_PLAN_WRITE'], [], 'MEAL_PLAN_WRITE')).toBe(true);
    expect(hasHouseholdPermission(HouseholdRole.ADMIN, [], ['CONFLICT_RESOLVE'], 'CONFLICT_RESOLVE')).toBe(false);

    const reflector = {
      getAllAndOverride: jest.fn(() => 'INVENTORY_WRITE'),
    } as unknown as Reflector;
    const prismaMock: any = {
      householdMember: {
        findUnique: jest.fn(async ({ where }: any) => {
          if (where.householdId_userId.householdId === 'hh_1' && where.householdId_userId.userId === 'usr_member') {
            return { role: HouseholdRole.MEMBER, membershipStatus: 'ACTIVE', grantedPermissions: [], revokedPermissions: [] };
          }
          if (where.householdId_userId.householdId === 'hh_1' && where.householdId_userId.userId === 'usr_limited') {
            return { role: HouseholdRole.LIMITED, membershipStatus: 'ACTIVE', grantedPermissions: [], revokedPermissions: [] };
          }
          return null;
        }),
      },
    };
    const guard = new HouseholdRbacGuard(reflector, prismaMock);

    const makeCtx = (userId: string, householdId: string): any => ({
      getHandler: () => ({}),
      getClass: () => ({}),
      switchToHttp: () => ({
        getRequest: () => ({ user: { userId }, params: { householdId }, body: {}, query: {} }),
      }),
    });

    await expect(guard.canActivate(makeCtx('usr_member', 'hh_1'))).resolves.toBe(true);
    await expect(guard.canActivate(makeCtx('usr_limited', 'hh_1'))).rejects.toThrow(ForbiddenException);
    await expect(guard.canActivate(makeCtx('usr_intruder', 'hh_1'))).rejects.toThrow(ForbiddenException);
  });
});
