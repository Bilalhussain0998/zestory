import { Module } from '@nestjs/common';
import { ServerCacheAndJobManager } from '../caching/cache-and-jobs';
import { ServerMonitoringAndUsageService } from '../monitoring/usage-and-observability';
import { AiOrchestratorService } from '../orchestration/ai-orchestrator.service';
import {
  ErnieRecipeServerAdapter,
  NemotronVisionServerAdapter,
  ObjectDetectionServerAdapter,
  ServerProviderRegistry,
  VisualGuidanceServerAdapter,
} from '../providers/provider-adapters';
import { ServerDeterministicSafetyService } from '../safety/deterministic-safety.service';
import { ServerResponseValidator } from '../validators/response-validator';
import { AiGatewayController } from './ai-gateway.controller';

@Module({
  controllers: [AiGatewayController],
  providers: [
    NemotronVisionServerAdapter,
    ObjectDetectionServerAdapter,
    ErnieRecipeServerAdapter,
    VisualGuidanceServerAdapter,
    ServerProviderRegistry,
    ServerDeterministicSafetyService,
    ServerResponseValidator,
    ServerCacheAndJobManager,
    ServerMonitoringAndUsageService,
    AiOrchestratorService,
  ],
  exports: [AiOrchestratorService, ServerMonitoringAndUsageService],
})
export class AiGatewayModule {}
