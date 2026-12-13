import { Controller, Get, Header } from '@nestjs/common';
import { ApiOperation, ApiTags } from '@nestjs/swagger';
import { Public } from '../common/decorators/auth.decorators';
import { loadBackendConfig } from '../common/config/env.config';
import { PrismaService } from '../common/prisma/prisma.service';
import { JobQueueService } from '../queues/job-queue.service';

@ApiTags('Health')
@Controller('v1/health')
export class HealthController {
  constructor(
    private readonly prisma: PrismaService,
    private readonly jobQueue: JobQueueService,
  ) {}

  @Public()
  @Get('live')
  @ApiOperation({ summary: 'Liveness probe' })
  live() {
    return {
      status: 'ok',
      service: 'zestory-backend',
      timestamp: new Date().toISOString(),
    };
  }

  @Public()
  @Get('ready')
  @ApiOperation({ summary: 'Readiness probe checking database, queue, and provider configuration' })
  async ready() {
    const cfg = loadBackendConfig();
    const dbOk = cfg.databaseUrl ? await this.prisma.ping() : false;
    const redisOk = cfg.redisUrl ? await this.jobQueue.pingRedis() : false;

    return {
      status: dbOk || !cfg.databaseUrl ? 'ok' : 'degraded',
      database: cfg.databaseUrl ? (dbOk ? 'connected' : 'unreachable') : 'unconfigured',
      redis: cfg.redisUrl ? (redisOk ? 'connected' : 'unreachable') : 'unconfigured',
      queueDriver: this.jobQueue.getDriverName(),
      aiProviders: {
        nemotronVisionConfigured: Boolean(cfg.nemotronApiKey && cfg.nemotronModelId),
        nemotronModelId: cfg.nemotronModelId,
        objectDetectorConfigured: Boolean(cfg.objectDetectorEndpoint),
        ernieConfigured: Boolean(cfg.ernieApiKey && cfg.ernieModelId),
        ernieModelId: cfg.ernieModelId,
        visualImagingConfigured: Boolean(cfg.visualImageApiKey && cfg.visualImageEndpoint),
      },
      timestamp: new Date().toISOString(),
    };
  }

  @Public()
  @Get()
  @Header('Cache-Control', 'no-store')
  @ApiOperation({ summary: 'Combined backend status summary' })
  async root() {
    return this.ready();
  }
}
