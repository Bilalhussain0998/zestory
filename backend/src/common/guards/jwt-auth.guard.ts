import { CanActivate, ExecutionContext, Injectable, UnauthorizedException } from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { JwtService } from '@nestjs/jwt';
import { loadBackendConfig } from '../config/env.config';
import { IS_PUBLIC_KEY } from '../decorators/auth.decorators';
import { RequestWithContext } from '../middleware/correlation-id.middleware';
import { PrismaService } from '../prisma/prisma.service';

@Injectable()
export class JwtAuthGuard implements CanActivate {
  constructor(
    private readonly reflector: Reflector,
    private readonly jwtService: JwtService,
    private readonly prisma: PrismaService,
  ) {}

  async canActivate(context: ExecutionContext): Promise<boolean> {
    const isPublic = this.reflector.getAllAndOverride<boolean>(IS_PUBLIC_KEY, [
      context.getHandler(),
      context.getClass(),
    ]);
    if (isPublic) return true;

    const req = context.switchToHttp().getRequest<RequestWithContext>();
    const authHeader = req.header('authorization') ?? '';
    if (!authHeader.toLowerCase().startsWith('bearer ')) {
      throw new UnauthorizedException({ code: 'MISSING_TOKEN', message: 'Bearer access token required.' });
    }
    const token = authHeader.slice(7).trim();
    const cfg = loadBackendConfig();
    try {
      const payload = await this.jwtService.verifyAsync<{
        sub: string;
        sid: string;
        email: string;
        typ: string;
      }>(token, { secret: cfg.jwtAccessSecret });

      if (payload.typ !== 'access') {
        throw new UnauthorizedException({ code: 'INVALID_TOKEN_TYPE', message: 'Access token required.' });
      }

      if (cfg.databaseUrl) {
        const session = await this.prisma.session.findUnique({ where: { id: payload.sid } });
        if (!session || session.revokedAt !== null || session.expiresAt.getTime() <= Date.now()) {
          throw new UnauthorizedException({ code: 'SESSION_REVOKED', message: 'Session is expired or revoked.' });
        }
      }

      req.user = {
        userId: payload.sub,
        sessionId: payload.sid,
        email: payload.email,
      };
      return true;
    } catch (err) {
      if (err instanceof UnauthorizedException) throw err;
      throw new UnauthorizedException({ code: 'INVALID_TOKEN', message: 'Access token is invalid or expired.' });
    }
  }
}
