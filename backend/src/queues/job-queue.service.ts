import { Injectable, Logger, OnModuleDestroy } from '@nestjs/common';
import { Queue } from 'bullmq';
import { randomUUID } from 'crypto';
import IORedis from 'ioredis';
import { loadBackendConfig } from '../common/config/env.config';

export type ZestoryQueueName =
  | 'email-dispatch'
  | 'media-processing'
  | 'ai-async-jobs'
  | 'sync-cleanup'
  | 'backup-verification'
  | 'guest-migration'
  | 'notifications';

export interface EnqueuedJobRecord {
  jobId: string;
  queueName: ZestoryQueueName;
  jobName: string;
  status: 'QUEUED' | 'PROCESSING' | 'COMPLETED' | 'FAILED';
  attempts: number;
  maxAttempts: number;
  driver: 'redis-bullmq' | 'memory-no-redis';
  createdAtIso: string;
  lastError?: string;
}

@Injectable()
export class JobQueueService implements OnModuleDestroy {
  private readonly logger = new Logger(JobQueueService.name);
  private readonly queues = new Map<ZestoryQueueName, Queue>();
  private readonly localJobRegistry = new Map<string, EnqueuedJobRecord>();
  private redisConnection: IORedis | null = null;
  private readonly driver: 'redis-bullmq' | 'memory-no-redis';

  constructor() {
    const cfg = loadBackendConfig();
    if (cfg.redisUrl) {
      this.driver = 'redis-bullmq';
      this.redisConnection = new IORedis(cfg.redisUrl, { maxRetriesPerRequest: null, lazyConnect: true });
    } else {
      this.driver = 'memory-no-redis';
    }
  }

  getDriverName(): 'redis-bullmq' | 'memory-no-redis' {
    return this.driver;
  }

  async pingRedis(): Promise<boolean> {
    if (!this.redisConnection) return false;
    try {
      const pong = await this.redisConnection.ping();
      return pong === 'PONG';
    } catch {
      return false;
    }
  }

  async enqueue<T extends Record<string, unknown>>(
    queueName: ZestoryQueueName,
    jobName: string,
    payload: T,
    options?: { idempotencyKey?: string; maxAttempts?: number },
  ): Promise<EnqueuedJobRecord> {
    const jobId = options?.idempotencyKey?.trim() || `${queueName}_${randomUUID()}`;
    const existing = this.localJobRegistry.get(jobId);
    if (existing) {
      return existing;
    }

    const maxAttempts = options?.maxAttempts ?? 3;
    const record: EnqueuedJobRecord = {
      jobId,
      queueName,
      jobName,
      status: 'QUEUED',
      attempts: 0,
      maxAttempts,
      driver: this.driver,
      createdAtIso: new Date().toISOString(),
    };
    this.localJobRegistry.set(jobId, record);

    if (this.redisConnection) {
      try {
        let q = this.queues.get(queueName);
        if (!q) {
          q = new Queue(queueName, { connection: this.redisConnection });
          this.queues.set(queueName, q);
        }
        await q.add(jobName, payload, {
          jobId,
          attempts: maxAttempts,
          backoff: { type: 'exponential', delay: 1000 },
          removeOnComplete: 500,
          removeOnFail: 500,
        });
      } catch (err) {
        record.lastError = (err as Error).message;
        this.logger.warn(`Queue fallback for ${queueName}:${jobId}: ${record.lastError}`);
      }
    }

    return record;
  }

  getJobStatus(jobId: string): EnqueuedJobRecord | null {
    return this.localJobRegistry.get(jobId) ?? null;
  }

  markJobOutcome(jobId: string, status: 'PROCESSING' | 'COMPLETED' | 'FAILED', error?: string): EnqueuedJobRecord | null {
    const rec = this.localJobRegistry.get(jobId);
    if (!rec) return null;
    rec.attempts += 1;
    rec.status = status;
    rec.lastError = error;
    return rec;
  }

  async onModuleDestroy(): Promise<void> {
    for (const q of this.queues.values()) {
      await q.close().catch(() => undefined);
    }
    if (this.redisConnection) {
      await this.redisConnection.quit().catch(() => undefined);
    }
  }
}
