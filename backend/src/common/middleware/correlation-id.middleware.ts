import { Injectable, NestMiddleware } from '@nestjs/common';
import { randomUUID } from 'crypto';
import { NextFunction, Request, Response } from 'express';

export interface RequestWithContext extends Request {
  correlationId?: string;
  requestId?: string;
  user?: {
    userId: string;
    sessionId: string;
    email: string;
  };
}

@Injectable()
export class CorrelationIdMiddleware implements NestMiddleware {
  use(req: RequestWithContext, res: Response, next: NextFunction): void {
    const incomingCorrelation = req.header('x-correlation-id')?.trim();
    const incomingRequestId = req.header('x-request-id')?.trim();
    const correlationId = incomingCorrelation || `corr_${randomUUID()}`;
    const requestId = incomingRequestId || `req_${randomUUID()}`;

    req.correlationId = correlationId;
    req.requestId = requestId;
    res.setHeader('X-Correlation-Id', correlationId);
    res.setHeader('X-Request-Id', requestId);
    next();
  }
}
