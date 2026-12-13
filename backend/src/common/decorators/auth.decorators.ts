import { SetMetadata, createParamDecorator, ExecutionContext } from '@nestjs/common';
import { RequestWithContext } from '../middleware/correlation-id.middleware';

export const IS_PUBLIC_KEY = 'zestory_is_public';
export const Public = () => SetMetadata(IS_PUBLIC_KEY, true);

export interface AuthenticatedPrincipal {
  userId: string;
  sessionId: string;
  email: string;
}

export const CurrentUser = createParamDecorator(
  (_data: unknown, ctx: ExecutionContext): AuthenticatedPrincipal => {
    const req = ctx.switchToHttp().getRequest<RequestWithContext>();
    if (!req.user) {
      throw new Error('Authenticated user missing from request context');
    }
    return req.user;
  },
);
