import { Injectable, Logger } from '@nestjs/common';
import { PrismaService } from '../common/prisma/prisma.service';

export interface UsageRecordInput {
  userId?: string;
  requestId: string;
  traceId: string;
  capability: string;
  providerId: string;
  modelIdentifier: string;
  latencyMs: number;
  promptTokens?: number | null;
  completionTokens?: number | null;
  estimatedCostUsd?: number | null;
  cacheHit?: boolean;
  success: boolean;
  errorCode?: string;
}

@Injectable()
export class ServerMonitoringAndUsageService {
  private readonly logger = new Logger(ServerMonitoringAndUsageService.name);
  private readonly recentInMemory: UsageRecordInput[] = [];

  constructor(private readonly prisma?: PrismaService) {}

  async recordUsage(input: UsageRecordInput): Promise<void> {
    this.logger.log(
      JSON.stringify({
        traceId: input.traceId,
        requestId: input.requestId,
        capability: input.capability,
        providerId: input.providerId,
        modelIdentifier: input.modelIdentifier,
        latencyMs: input.latencyMs,
        promptTokens: input.promptTokens ?? null,
        completionTokens: input.completionTokens ?? null,
        cacheHit: input.cacheHit ?? false,
        success: input.success,
      }),
    );

    this.recentInMemory.unshift(input);
    if (this.recentInMemory.length > 200) this.recentInMemory.pop();

    if (this.prisma && process.env.DATABASE_URL && process.env.DATABASE_URL !== 'CONFIGURE_LATER') {
      try {
        await this.prisma.aiUsageRecord.create({
          data: {
            userId: input.userId ?? null,
            requestId: input.requestId,
            traceId: input.traceId,
            capability: input.capability,
            providerId: input.providerId,
            modelIdentifier: input.modelIdentifier,
            latencyMs: input.latencyMs,
            promptTokens: input.promptTokens ?? null,
            completionTokens: input.completionTokens ?? null,
            estimatedCostUsd: input.estimatedCostUsd ?? null,
            cacheHit: input.cacheHit ?? false,
            success: input.success,
            errorCode: input.errorCode ?? null,
          },
        });
      } catch {
        // Non-blocking metrics insert
      }
    }
  }

  // Compatibility alias for earlier callers
  recordEvent(
    traceId: string,
    feature: string,
    success: boolean,
    latencyMs?: number,
    tokenUsage?: { prompt?: number; completion?: number },
  ) {
    void this.recordUsage({
      requestId: traceId,
      traceId,
      capability: feature,
      providerId: 'zestory-gateway',
      modelIdentifier: 'unconfigured',
      latencyMs: latencyMs ?? 0,
      promptTokens: tokenUsage?.prompt ?? null,
      completionTokens: tokenUsage?.completion ?? null,
      success,
    });
  }

  getRecentUsageSummary(userId?: string) {
    const filtered = userId ? this.recentInMemory.filter((r) => r.userId === userId) : this.recentInMemory;
    return {
      totalRecorded: filtered.length,
      recent: filtered.slice(0, 25),
    };
  }
}
