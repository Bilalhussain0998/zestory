import { CallHandler, ExecutionContext, Injectable, Logger, NestInterceptor } from '@nestjs/common';
import { Observable, tap } from 'rxjs';
import { RequestWithContext } from '../middleware/correlation-id.middleware';

@Injectable()
export class StructuredLoggingInterceptor implements NestInterceptor {
  private readonly logger = new Logger('HttpAccess');

  intercept(context: ExecutionContext, next: CallHandler): Observable<unknown> {
    const req = context.switchToHttp().getRequest<RequestWithContext>();
    const started = Date.now();
    return next.handle().pipe(
      tap({
        next: () => {
          const res = context.switchToHttp().getResponse();
          this.logger.log(
            JSON.stringify({
              correlationId: req.correlationId,
              requestId: req.requestId,
              method: req.method,
              path: req.url,
              statusCode: res.statusCode,
              latencyMs: Date.now() - started,
              userId: req.user?.userId ?? null,
            }),
          );
        },
        error: () => {
          this.logger.warn(
            JSON.stringify({
              correlationId: req.correlationId,
              requestId: req.requestId,
              method: req.method,
              path: req.url,
              latencyMs: Date.now() - started,
              userId: req.user?.userId ?? null,
              outcome: 'ERROR',
            }),
          );
        },
      }),
    );
  }
}
