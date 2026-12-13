import {
  BadRequestException,
  ConflictException,
  ForbiddenException,
  Injectable,
  UnauthorizedException,
} from '@nestjs/common';
import { JwtService } from '@nestjs/jwt';
import { AuthProviderType } from '@prisma/client';
import { createHash, randomBytes, randomUUID, scrypt, timingSafeEqual } from 'crypto';
import { OAuth2Client } from 'google-auth-library';
import { promisify } from 'util';
import { loadBackendConfig } from '../common/config/env.config';
import { PrismaService } from '../common/prisma/prisma.service';
import { JobQueueService } from '../queues/job-queue.service';
import {
  ConfirmTokenDto,
  DeleteAccountDto,
  GoogleLoginDto,
  LoginDto,
  RefreshTokenDto,
  SignUpDto,
} from './auth.dto';

const scryptAsync = promisify(scrypt);

export async function hashPasswordScrypt(plain: string): Promise<string> {
  const salt = randomBytes(16).toString('hex');
  const derived = (await scryptAsync(plain, salt, 64)) as Buffer;
  return `scrypt:${salt}:${derived.toString('hex')}`;
}

export async function verifyPasswordScrypt(plain: string, stored: string): Promise<boolean> {
  const parts = stored.split(':');
  if (parts.length !== 3 || parts[0] !== 'scrypt') return false;
  const [, salt, hashHex] = parts;
  const derived = (await scryptAsync(plain, salt, 64)) as Buffer;
  const target = Buffer.from(hashHex, 'hex');
  if (derived.length !== target.length) return false;
  return timingSafeEqual(derived, target);
}

export function sha256Hex(raw: string): string {
  return createHash('sha256').update(raw).digest('hex');
}

export interface AuthSessionResponse {
  userId: string;
  email: string | null;
  displayName: string;
  authMethod: 'EMAIL_PASSWORD' | 'GOOGLE' | 'NONE_GUEST';
  emailVerified: boolean;
  sessionInfo: {
    sessionId: string;
    userId: string;
    deviceId: string;
    deviceName: string;
    authMethod: 'EMAIL_PASSWORD' | 'GOOGLE' | 'NONE_GUEST';
    email: string | null;
    emailVerified: boolean;
    isCurrentDevice: boolean;
    createdAtMillis: number;
    lastActiveAtMillis: number;
    expiresAtMillis: number | null;
    isRevoked: boolean;
  };
  accessToken: string;
  refreshToken: string;
}

@Injectable()
export class AuthService {
  private readonly googleClient = new OAuth2Client();

  constructor(
    private readonly prisma: PrismaService,
    private readonly jwtService: JwtService,
    private readonly jobQueue: JobQueueService,
  ) {}

  async signUp(dto: SignUpDto, correlationId: string): Promise<AuthSessionResponse> {
    const email = dto.email.trim().toLowerCase();
    const displayName = dto.displayName.trim() || 'Chef';

    const existing = await this.prisma.user.findUnique({ where: { email } });
    if (existing) {
      if (existing.deletedAt) {
        throw new ConflictException({
          code: 'ACCOUNT_DELETION_PENDING',
          message: 'An account with this email is pending deletion and cannot be re-registered yet.',
        });
      }
      throw new ConflictException({ code: 'EMAIL_EXISTS', message: 'An account with this email already exists.' });
    }

    const passwordHash = await hashPasswordScrypt(dto.passwordPlaintext);
    const user = await this.prisma.user.create({
      data: {
        email,
        displayName,
        preferredName: displayName,
        emailVerified: false,
        identities: {
          create: {
            providerType: AuthProviderType.EMAIL_PASSWORD,
            providerSub: email,
            passwordHash,
          },
        },
        preferences: {
          create: {},
        },
      },
    });

    await this.recordAudit(user.id, 'AUTH_SIGNUP', 'INFO', 'User', 'SUCCESS', 'Account registered', correlationId);
    await this.requestEmailVerification(email, correlationId);
    return this.issueSessionTokens(user, 'EMAIL_PASSWORD', dto.deviceId, dto.deviceName);
  }

  async login(dto: LoginDto, correlationId: string): Promise<AuthSessionResponse> {
    const email = dto.email.trim().toLowerCase();
    const user = await this.prisma.user.findUnique({
      where: { email },
      include: { identities: true },
    });

    const emailIdentity = user?.identities.find((i) => i.providerType === AuthProviderType.EMAIL_PASSWORD);
    const ok =
      user &&
      !user.deletedAt &&
      emailIdentity?.passwordHash &&
      (await verifyPasswordScrypt(dto.passwordPlaintext, emailIdentity.passwordHash));

    if (!ok || !user) {
      await this.recordAudit(null, 'AUTH_FAILURE', 'WARNING', 'AccountSession', 'REJECTED', 'Invalid credentials', correlationId);
      throw new UnauthorizedException({ code: 'INVALID_CREDENTIALS', message: 'Invalid email or password.' });
    }

    await this.recordAudit(user.id, 'AUTH_LOGIN', 'INFO', 'AccountSession', 'SUCCESS', 'Email login succeeded', correlationId);
    return this.issueSessionTokens(user, 'EMAIL_PASSWORD', dto.deviceId, dto.deviceName);
  }

  async signInWithGoogle(dto: GoogleLoginDto, correlationId: string): Promise<AuthSessionResponse> {
    const cfg = loadBackendConfig();
    if (cfg.googleOauthClientIds.length === 0) {
      throw new BadRequestException({
        code: 'GOOGLE_AUTH_UNCONFIGURED',
        message: 'GOOGLE_OAUTH_CLIENT_IDS is not configured on the server.',
      });
    }

    let googleSub: string;
    let googleEmail: string;
    let googleName: string;
    let googleVerified: boolean;

    try {
      const ticket = await this.googleClient.verifyIdToken({
        idToken: dto.googleIdToken,
        audience: cfg.googleOauthClientIds,
      });
      const payload = ticket.getPayload();
      if (!payload?.sub || !payload.email) {
        throw new Error('Missing sub or email in verified token');
      }
      googleSub = payload.sub;
      googleEmail = payload.email.toLowerCase();
      googleName = payload.name ?? 'Chef';
      googleVerified = Boolean(payload.email_verified);
    } catch {
      await this.recordAudit(null, 'AUTH_FAILURE', 'WARNING', 'GoogleSignIn', 'REJECTED', 'Invalid Google ID token', correlationId);
      throw new UnauthorizedException({ code: 'INVALID_GOOGLE_TOKEN', message: 'Google ID token verification failed.' });
    }

    const identity = await this.prisma.authIdentity.findUnique({
      where: {
        providerType_providerSub: {
          providerType: AuthProviderType.GOOGLE_ID_TOKEN,
          providerSub: googleSub,
        },
      },
      include: { user: true },
    });

    let user = identity?.user;
    if (user?.deletedAt) {
      throw new UnauthorizedException({ code: 'ACCOUNT_DELETED', message: 'This account has been deactivated or scheduled for deletion.' });
    }
    if (!user) {
      const existingByEmail = await this.prisma.user.findUnique({ where: { email: googleEmail } });
      if (existingByEmail) {
        if (existingByEmail.deletedAt) {
          throw new UnauthorizedException({ code: 'ACCOUNT_DELETED', message: 'This account has been deactivated or scheduled for deletion.' });
        }
        if (!googleVerified) {
          throw new ForbiddenException({
            code: 'UNVERIFIED_GOOGLE_EMAIL',
            message: 'Verified Google email is required to link an existing account.',
          });
        }
        user = await this.prisma.user.update({
          where: { id: existingByEmail.id },
          data: { emailVerified: true },
        });
      } else {
        user = await this.prisma.user.create({
          data: {
            email: googleEmail,
            displayName: googleName,
            preferredName: googleName,
            emailVerified: googleVerified,
            preferences: { create: {} },
          },
        });
      }
      await this.prisma.authIdentity.create({
        data: {
          userId: user.id,
          providerType: AuthProviderType.GOOGLE_ID_TOKEN,
          providerSub: googleSub,
        },
      });
    }

    await this.recordAudit(user.id, 'AUTH_GOOGLE', 'INFO', 'AccountSession', 'SUCCESS', 'Google Sign-In verified', correlationId);
    return this.issueSessionTokens(user, 'GOOGLE', dto.deviceId, dto.deviceName);
  }

  async refreshSession(dto: RefreshTokenDto, correlationId: string): Promise<AuthSessionResponse> {
    const cfg = loadBackendConfig();
    let decoded: { sub: string; sid: string; fam: string; typ: string };
    try {
      decoded = await this.jwtService.verifyAsync(dto.refreshToken, { secret: cfg.jwtRefreshSecret });
      if (decoded.typ !== 'refresh') throw new Error('Wrong token type');
    } catch {
      throw new UnauthorizedException({ code: 'INVALID_REFRESH_TOKEN', message: 'Refresh token invalid or expired.' });
    }

    const existing = await this.prisma.session.findUnique({
      where: { id: decoded.sid },
      include: { user: true },
    });
    if (!existing || existing.user.deletedAt) {
      throw new UnauthorizedException({ code: 'SESSION_NOT_FOUND', message: 'Session does not exist.' });
    }

    const presentedHash = sha256Hex(dto.refreshToken);
    if (existing.revokedAt !== null || existing.refreshTokenHash !== presentedHash) {
      // Refresh token reuse / theft indicator: revoke entire token family immediately
      await this.prisma.session.updateMany({
        where: { tokenFamilyId: existing.tokenFamilyId, revokedAt: null },
        data: { revokedAt: new Date(), revokedReason: 'REFRESH_TOKEN_REUSE_DETECTED' },
      });
      await this.recordAudit(
        existing.userId,
        'SESSION_REUSE_ALERT',
        'CRITICAL',
        existing.tokenFamilyId,
        'REVOKED_FAMILY',
        'Refresh token reuse detected; family revoked.',
        correlationId,
      );
      throw new UnauthorizedException({ code: 'SESSION_REVOKED', message: 'Session compromised or already rotated.' });
    }

    if (existing.expiresAt.getTime() <= Date.now()) {
      await this.prisma.session.update({
        where: { id: existing.id },
        data: { revokedAt: new Date(), revokedReason: 'EXPIRED' },
      });
      throw new UnauthorizedException({ code: 'SESSION_EXPIRED', message: 'Refresh token expired.' });
    }

    // Rotate session token cleanly
    await this.prisma.session.update({
      where: { id: existing.id },
      data: { revokedAt: new Date(), revokedReason: 'ROTATED' },
    });

    const method = existing.authMethod === 'GOOGLE' ? 'GOOGLE' : 'EMAIL_PASSWORD';
    return this.issueSessionTokens(
      existing.user,
      method,
      dto.deviceId || existing.deviceId,
      existing.deviceName,
      existing.tokenFamilyId,
    );
  }

  async requestEmailVerification(email: string, correlationId: string): Promise<boolean> {
    const cleanEmail = email.trim().toLowerCase();
    const user = await this.prisma.user.findUnique({ where: { email: cleanEmail } });
    if (!user || user.deletedAt) return true; // Do not enumerate accounts

    const rawToken = randomBytes(24).toString('hex');
    await this.prisma.verificationToken.create({
      data: {
        userId: user.id,
        email: cleanEmail,
        purpose: 'EMAIL_VERIFY',
        tokenHash: sha256Hex(rawToken),
        expiresAt: new Date(Date.now() + 24 * 3600 * 1000),
      },
    });
    await this.jobQueue.enqueue('email-dispatch', 'send-email-verification', {
      userId: user.id,
      email: cleanEmail,
      correlationId,
    });
    return true;
  }

  async confirmEmailVerification(dto: ConfirmTokenDto): Promise<boolean> {
    const rec = await this.prisma.verificationToken.findUnique({
      where: { tokenHash: sha256Hex(dto.token) },
    });
    if (!rec || rec.purpose !== 'EMAIL_VERIFY' || rec.usedAt || rec.expiresAt.getTime() < Date.now()) {
      throw new BadRequestException({ code: 'INVALID_VERIFICATION_TOKEN', message: 'Token invalid or expired.' });
    }
    await this.prisma.$transaction([
      this.prisma.verificationToken.update({ where: { id: rec.id }, data: { usedAt: new Date() } }),
      this.prisma.user.update({ where: { id: rec.userId }, data: { emailVerified: true } }),
    ]);
    return true;
  }

  async requestPasswordReset(email: string, correlationId: string): Promise<boolean> {
    const cleanEmail = email.trim().toLowerCase();
    const user = await this.prisma.user.findUnique({ where: { email: cleanEmail } });
    if (!user || user.deletedAt) return true;

    const rawToken = randomBytes(24).toString('hex');
    await this.prisma.verificationToken.create({
      data: {
        userId: user.id,
        email: cleanEmail,
        purpose: 'PASSWORD_RESET',
        tokenHash: sha256Hex(rawToken),
        expiresAt: new Date(Date.now() + 3600 * 1000),
      },
    });
    await this.jobQueue.enqueue('email-dispatch', 'send-password-reset', {
      userId: user.id,
      email: cleanEmail,
      correlationId,
    });
    return true;
  }

  async confirmPasswordReset(dto: ConfirmTokenDto): Promise<boolean> {
    if (!dto.newPasswordPlaintext || dto.newPasswordPlaintext.length < 8) {
      throw new BadRequestException({ code: 'WEAK_PASSWORD', message: 'New password must be at least 8 characters.' });
    }
    const rec = await this.prisma.verificationToken.findUnique({
      where: { tokenHash: sha256Hex(dto.token) },
    });
    if (!rec || rec.purpose !== 'PASSWORD_RESET' || rec.usedAt || rec.expiresAt.getTime() < Date.now()) {
      throw new BadRequestException({ code: 'INVALID_RESET_TOKEN', message: 'Reset token invalid or expired.' });
    }
    const passwordHash = await hashPasswordScrypt(dto.newPasswordPlaintext);
    await this.prisma.$transaction([
      this.prisma.verificationToken.update({ where: { id: rec.id }, data: { usedAt: new Date() } }),
      this.prisma.authIdentity.updateMany({
        where: { userId: rec.userId, providerType: AuthProviderType.EMAIL_PASSWORD },
        data: { passwordHash },
      }),
      this.prisma.session.updateMany({
        where: { userId: rec.userId, revokedAt: null },
        data: { revokedAt: new Date(), revokedReason: 'PASSWORD_RESET' },
      }),
    ]);
    return true;
  }

  async listSessions(userId: string, currentSessionId: string) {
    const sessions = await this.prisma.session.findMany({
      where: { userId },
      orderBy: { lastActiveAt: 'desc' },
      include: { user: true },
    });
    return sessions.map((s) => ({
      sessionId: s.id,
      userId: s.userId,
      deviceId: s.deviceId,
      deviceName: s.deviceName,
      authMethod: (s.authMethod === 'GOOGLE' ? 'GOOGLE' : 'EMAIL_PASSWORD') as 'EMAIL_PASSWORD' | 'GOOGLE',
      email: s.user.email,
      emailVerified: s.user.emailVerified,
      isCurrentDevice: s.id === currentSessionId,
      createdAtMillis: s.createdAt.getTime(),
      lastActiveAtMillis: s.lastActiveAt.getTime(),
      expiresAtMillis: s.expiresAt.getTime(),
      isRevoked: s.revokedAt !== null,
    }));
  }

  async revokeSession(userId: string, sessionId: string, correlationId: string): Promise<boolean> {
    const updated = await this.prisma.session.updateMany({
      where: { id: sessionId, userId, revokedAt: null },
      data: { revokedAt: new Date(), revokedReason: 'USER_REVOKED' },
    });
    await this.recordAudit(userId, 'SESSION_REVOKED', 'INFO', sessionId, 'REVOKED', 'Device session revoked', correlationId);
    return updated.count > 0;
  }

  async deleteAccount(userId: string, dto: DeleteAccountDto, correlationId: string) {
    const user = await this.prisma.user.findUnique({
      where: { id: userId },
      include: { identities: true, ownedHouseholds: { include: { members: true } } },
    });
    if (!user || user.deletedAt) {
      throw new UnauthorizedException({ code: 'ACCOUNT_NOT_FOUND', message: 'Account not found.' });
    }

    if (!dto.reauthVerificationToken?.trim()) {
      throw new ForbiddenException({
        code: 'REAUTH_REQUIRED',
        message: 'Fresh credential verification is required before account deletion.',
      });
    }

    const emailId = user.identities.find((i) => i.providerType === AuthProviderType.EMAIL_PASSWORD);
    const googleId = user.identities.find((i) => i.providerType === AuthProviderType.GOOGLE_ID_TOKEN);
    if (emailId?.passwordHash) {
      const ok = await verifyPasswordScrypt(dto.reauthVerificationToken, emailId.passwordHash);
      if (!ok) {
        throw new ForbiddenException({
          code: 'REAUTH_FAILED',
          message: 'Password verification failed before account deletion.',
        });
      }
    } else if (googleId) {
      const cfg = loadBackendConfig();
      if (cfg.googleOauthClientIds.length === 0) {
        throw new ForbiddenException({
          code: 'REAUTH_FAILED',
          message: 'Google re-authentication cannot be verified without GOOGLE_OAUTH_CLIENT_IDS.',
        });
      }
      let verifiedSub: string | undefined;
      try {
        const ticket = await this.googleClient.verifyIdToken({
          idToken: dto.reauthVerificationToken,
          audience: cfg.googleOauthClientIds,
        });
        verifiedSub = ticket.getPayload()?.sub;
      } catch {
        verifiedSub = undefined;
      }
      if (!verifiedSub || verifiedSub !== googleId.providerSub) {
        throw new ForbiddenException({
          code: 'REAUTH_FAILED',
          message: 'Google identity re-authentication failed before account deletion.',
        });
      }
    }

    const sharedOwned = user.ownedHouseholds.filter(
      (hh) => !hh.deletedAt && hh.members.some((m) => m.userId !== userId && m.membershipStatus === 'ACTIVE'),
    );
    if (sharedOwned.length > 0) {
      throw new ConflictException({
        code: 'HOUSEHOLD_OWNERSHIP_TRANSFER_REQUIRED',
        message: 'Transfer ownership of shared households before deleting your account.',
      });
    }

    const now = new Date();
    const graceHours = 72;
    await this.prisma.$transaction([
      this.prisma.user.update({
        where: { id: userId },
        data: {
          isActive: false,
          deletionRequestedAt: now,
          deletionScheduledAt: new Date(now.getTime() + graceHours * 3600 * 1000),
          deletedAt: now,
        },
      }),
      this.prisma.session.updateMany({
        where: { userId, revokedAt: null },
        data: { revokedAt: now, revokedReason: 'ACCOUNT_DELETED' },
      }),
    ]);

    await this.recordAudit(userId, 'ACCOUNT_DELETION_SCHEDULED', 'WARNING', 'User', 'SCHEDULED', 'Account deletion scheduled', correlationId);
    return {
      contractId: `del_${randomUUID().slice(0, 8)}`,
      status: 'SCHEDULED',
      submittedAtMillis: now.getTime(),
      retentionGracePeriodHours: graceHours,
    };
  }

  private async issueSessionTokens(
    user: { id: string; email: string; displayName: string; emailVerified: boolean },
    authMethod: 'EMAIL_PASSWORD' | 'GOOGLE',
    deviceId: string,
    deviceName: string,
    existingFamilyId?: string,
  ): Promise<AuthSessionResponse> {
    const cfg = loadBackendConfig();
    const sessionId = randomUUID();
    const familyId = existingFamilyId ?? randomUUID();
    const now = Date.now();
    const expiresAt = new Date(now + cfg.jwtRefreshTtlDays * 24 * 3600 * 1000);

    const refreshToken = await this.jwtService.signAsync(
      { sub: user.id, sid: sessionId, fam: familyId, typ: 'refresh' },
      { secret: cfg.jwtRefreshSecret, expiresIn: `${cfg.jwtRefreshTtlDays}d` },
    );
    const accessToken = await this.jwtService.signAsync(
      { sub: user.id, sid: sessionId, email: user.email, typ: 'access' },
      { secret: cfg.jwtAccessSecret, expiresIn: cfg.jwtAccessTtlSeconds },
    );

    await this.prisma.session.create({
      data: {
        id: sessionId,
        userId: user.id,
        deviceId,
        deviceName,
        authMethod,
        refreshTokenHash: sha256Hex(refreshToken),
        tokenFamilyId: familyId,
        expiresAt,
      },
    });

    return {
      userId: user.id,
      email: user.email,
      displayName: user.displayName,
      authMethod,
      emailVerified: user.emailVerified,
      sessionInfo: {
        sessionId,
        userId: user.id,
        deviceId,
        deviceName,
        authMethod,
        email: user.email,
        emailVerified: user.emailVerified,
        isCurrentDevice: true,
        createdAtMillis: now,
        lastActiveAtMillis: now,
        expiresAtMillis: expiresAt.getTime(),
        isRevoked: false,
      },
      accessToken,
      refreshToken,
    };
  }

  private async recordAudit(
    actorUserId: string | null,
    eventType: string,
    severity: string,
    targetResource: string,
    outcome: string,
    detail: string,
    correlationId: string,
  ) {
    try {
      await this.prisma.securityAuditEvent.create({
        data: { actorUserId, eventType, severity, targetResource, outcome, detail, correlationId },
      });
    } catch {
      // Never fail auth transaction solely due to optional audit write
    }
  }
}
