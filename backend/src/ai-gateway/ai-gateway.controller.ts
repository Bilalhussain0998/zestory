import { Body, Controller, Get, Headers, Post, Req } from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { AuthenticatedPrincipal, CurrentUser, Public } from '../common/decorators/auth.decorators';
import { RequestWithContext } from '../common/middleware/correlation-id.middleware';
import { ServerMonitoringAndUsageService } from '../monitoring/usage-and-observability';
import { AiOrchestratorService } from '../orchestration/ai-orchestrator.service';
import {
  CookingQuestionDto,
  DetectObjectsDto,
  EditRecipeDto,
  GenerateRecipeDto,
  RequestContext,
  SubstituteDto,
  TranslateRecipeDto,
  VisionRecognizeDto,
  VisualGuidanceDto,
} from '../schemas/ai-contracts';

@ApiTags('AI Gateway')
@Controller('v1/ai-gateway')
export class AiGatewayController {
  constructor(
    private readonly orchestrator: AiOrchestratorService,
    private readonly monitoring: ServerMonitoringAndUsageService,
  ) {}

  private buildCtx(req: RequestWithContext, headerReqId?: string, installationId?: string): RequestContext {
    return {
      requestId: headerReqId || req.requestId || 'req_unknown',
      traceId: req.correlationId || 'corr_unknown',
      userId: req.user?.userId,
      appInstallationId: installationId || 'android-client',
    };
  }

  @Public()
  @Get('status')
  @ApiOperation({ summary: 'Report honest server-side AI provider configuration readiness' })
  getStatus() {
    return this.orchestrator.getProviderStatus();
  }

  @ApiBearerAuth()
  @Get('usage')
  @ApiOperation({ summary: 'Retrieve authenticated user AI usage records without fabricated token/cost numbers' })
  getUsage(@CurrentUser() user: AuthenticatedPrincipal) {
    return this.monitoring.getRecentUsageSummary(user.userId);
  }

  @ApiBearerAuth()
  @Throttle({ default: { limit: 12, ttl: 60000 } })
  @Post('vision/recognize')
  @ApiOperation({ summary: 'Recognize ingredients and packaged labels via NVIDIA Nemotron Vision' })
  recognizeFood(
    @Req() req: RequestWithContext,
    @Headers('x-request-id') requestId: string | undefined,
    @Headers('x-installation-id') installationId: string | undefined,
    @Body() body: VisionRecognizeDto,
  ) {
    return this.orchestrator.handleVisionRecognition(this.buildCtx(req, requestId, installationId), body);
  }

  @ApiBearerAuth()
  @Throttle({ default: { limit: 20, ttl: 60000 } })
  @Post('vision/objects')
  @ApiOperation({ summary: 'Detect bounding box regions via isolated ObjectDetection adapter' })
  detectObjects(
    @Req() req: RequestWithContext,
    @Body() body: DetectObjectsDto,
  ) {
    return this.orchestrator.handleObjectDetection(this.buildCtx(req), body.imageBase64, body.frameIndex ?? 0);
  }

  @ApiBearerAuth()
  @Throttle({ default: { limit: 20, ttl: 60000 } })
  @Post('recipes/generate')
  @ApiOperation({ summary: 'Generate structured & allergy-validated recipes via ERNIE 5.5' })
  generateRecipe(
    @Req() req: RequestWithContext,
    @Headers('x-request-id') requestId: string | undefined,
    @Body() body: GenerateRecipeDto,
  ) {
    return this.orchestrator.handleRecipeGeneration(this.buildCtx(req, requestId), body);
  }

  @ApiBearerAuth()
  @Throttle({ default: { limit: 20, ttl: 60000 } })
  @Post('recipes/edit')
  @ApiOperation({ summary: 'Selectively edit recipe via ERNIE 5.5' })
  editRecipe(
    @Req() req: RequestWithContext,
    @Headers('x-request-id') requestId: string | undefined,
    @Body() body: EditRecipeDto,
  ) {
    return this.orchestrator.handleRecipeEdit(this.buildCtx(req, requestId), body);
  }

  @ApiBearerAuth()
  @Throttle({ default: { limit: 20, ttl: 60000 } })
  @Post('recipes/substitute')
  @ApiOperation({ summary: 'Suggest allergy-filtered ingredient substitutes via ERNIE 5.5' })
  suggestSubstitutions(
    @Req() req: RequestWithContext,
    @Headers('x-request-id') requestId: string | undefined,
    @Body() body: SubstituteDto,
  ) {
    return this.orchestrator.handleSubstitutions(this.buildCtx(req, requestId), body);
  }

  @ApiBearerAuth()
  @Throttle({ default: { limit: 20, ttl: 60000 } })
  @Post('recipes/translate')
  @ApiOperation({ summary: 'Translate recipe while preserving canonical IDs, numbers, and units' })
  translateRecipe(
    @Req() req: RequestWithContext,
    @Headers('x-request-id') requestId: string | undefined,
    @Body() body: TranslateRecipeDto,
  ) {
    return this.orchestrator.handleTranslation(this.buildCtx(req, requestId), body);
  }

  @ApiBearerAuth()
  @Throttle({ default: { limit: 20, ttl: 60000 } })
  @Post('assistant/cooking')
  @ApiOperation({ summary: 'Contextual guided cooking assistant Q&A via ERNIE 5.5' })
  askCookingAssistant(
    @Req() req: RequestWithContext,
    @Headers('x-request-id') requestId: string | undefined,
    @Body() body: CookingQuestionDto,
  ) {
    return this.orchestrator.handleCookingQuestion(this.buildCtx(req, requestId), body);
  }

  @ApiBearerAuth()
  @Throttle({ default: { limit: 10, ttl: 60000 } })
  @Post('visual-guidance')
  @ApiOperation({ summary: 'Request isolated visual guidance / dish photography generation' })
  requestVisualGuidance(@Req() req: RequestWithContext, @Body() body: VisualGuidanceDto) {
    return this.orchestrator.handleVisualGuidance(this.buildCtx(req), body);
  }
}
