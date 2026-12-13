import { ArgumentsHost, Catch, ExceptionFilter, HttpException, HttpStatus, Logger } from '@nestjs/common';
import { Response } from 'express';
import { RequestWithContext } from '../middleware/correlation-id.middleware';

export function sanitizeLogDetail(raw: string | undefined, maxLength = 220): string {
  if (!raw) return '';
  const cleaned = raw
    .replace(/bearer\s+[a-z0-9._\-+/=]+/gi, 'Bearer [redacted]')
    .replace(/eyJ[a-zA-Z0-9_-]{6,}\.[a-zA-Z0-9._-]+(?:\.[a-zA-Z0-9._-]+)?/g, '[redacted-jwt]')
    .replace(/(api[_-]?key|token|secret|password|authorization)\s*[:=]\s*[^\s,;\"']+/gi, '$1=[redacted]')
    .replace(/[\r\n]+/g, ' ')
    .trim();
  return cleaned.length > maxLength ? `${cleaned.slice(0, maxLength - 3)}...` : cleaned;
}

@Catch()
export class AllExceptionsFilter implements ExceptionFilter {
  private readonly logger = new Logger(AllExceptionsFilter.name);

  catch(exception: unknown, host: ArgumentsHost): void {
    const ctx = host.switchToHttp();
    const res = ctx.getResponse<Response>();
    const req = ctx.getRequest<RequestWithContext>();
    const correlationId = req?.correlationId ?? 'unknown';

    const status =
      exception instanceof HttpException ? exception.getStatus() : HttpStatus.INTERNAL_SERVER_ERROR;

    let code = 'INTERNAL_ERROR';
    let message = 'An unexpected server error occurred.';

    if (exception instanceof HttpException) {
      const response = exception.getResponse();
      if (typeof response === 'string') {
        message = response;
      } else if (response && typeof response === 'object') {
        const obj = response as Record<string, unknown>;
        if (Array.isArray(obj.message)) {
          message = obj.message.join('; ');
        } else if (typeof obj.message === 'string') {
          message = obj.message;
        }
        if (typeof obj.code === 'string') {
          code = obj.code;
        } else {
          code = `HTTP_${status}`;
        }
      }
    } else if (exception instanceof Error && status < 500) {
      message = exception.message;
    }

    if (status >= 500) {
      this.logger.error(
        JSON.stringify({
          correlationId,
          path: req?.url,
          status,
          error: sanitizeLogDetail(exception instanceof Error ? exception.message : String(exception)),
        }),
      );
    }

    res.status(status).json({
      statusCode: status,
      code,
      message: sanitizeLogDetail(message),
      correlationId,
      timestamp: new Date().toISOString(),
    });
  }
}
