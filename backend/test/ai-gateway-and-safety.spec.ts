import { ExecutionContext, INestApplication, ValidationPipe } from '@nestjs/common';
import { APP_GUARD, Reflector } from '@nestjs/core';
import { JwtModule, JwtService } from '@nestjs/jwt';
import { Test } from '@nestjs/testing';
import request from 'supertest';
import { AiGatewayController } from '../src/ai-gateway/ai-gateway.controller';
import { ServerCacheAndJobManager } from '../src/caching/cache-and-jobs';
import { IS_PUBLIC_KEY } from '../src/common/decorators/auth.decorators';
import { PrismaService } from '../src/common/prisma/prisma.service';
import { HealthController } from '../src/health/health.controller';
import { ServerMonitoringAndUsageService } from '../src/monitoring/usage-and-observability';
import { AiOrchestratorService } from '../src/orchestration/ai-orchestrator.service';
import { ServerPromptRegistry } from '../src/prompts/server-prompt-registry';
import {
  ErnieRecipeServerAdapter,
  NemotronVisionServerAdapter,
  ObjectDetectionServerAdapter,
  ServerProviderRegistry,
  VisualGuidanceServerAdapter,
} from '../src/providers/provider-adapters';
import { JobQueueService } from '../src/queues/job-queue.service';
import { ServerDeterministicSafetyService } from '../src/safety/deterministic-safety.service';
import { MediaStorageService } from '../src/storage/media-storage.service';
import { ServerResponseValidator } from '../src/validators/response-validator';

describe('AI Gateway, Provider Adapters, Safety & HTTP Endpoints', () => {
  const originalFetch = global.fetch;

  afterEach(() => {
    global.fetch = originalFetch;
    delete process.env.NEMOTRON_API_KEY;
    delete process.env.ERNIE_API_KEY;
    delete process.env.VISUAL_IMAGE_PROVIDER_KEY;
    delete process.env.VISUAL_IMAGE_ENDPOINT;
    delete process.env.OBJECT_DETECTOR_ENDPOINT;
  });

  test('NemotronVisionServerAdapter is unconfigured by default and calls NIM API when key set', async () => {
    const adapter = new NemotronVisionServerAdapter();
    expect(adapter.isConfigured()).toBe(false);
    expect(adapter.getModelId()).toBe('nvidia/nemotron-nano-12b-v2-vl');

    process.env.NEMOTRON_API_KEY = 'nvapi-test-key';
    expect(adapter.isConfigured()).toBe(true);

    const mockFetch = jest.fn(async (_url: any, _init?: any) => ({
      ok: true,
      status: 200,
      json: async () => ({
        choices: [
          {
            message: {
              content: JSON.stringify({
                detections: [
                  {
                    detectionId: 'det_1',
                    candidateFoodNames: ['Heirloom Tomato', 'Roma Tomato'],
                    normalizedIdentity: 'tomato',
                    confidenceClassification: 'HIGH',
                    explanation: 'Glossy red skin clearly visible.',
                    confirmationRequired: false,
                    boundingBox: { left: 0.1, top: 0.2, right: 0.5, bottom: 0.6 },
                  },
                ],
              }),
            },
          },
        ],
        usage: { prompt_tokens: 142, completion_tokens: 58 },
      }),
    }));
    global.fetch = mockFetch as any;

    const prompt = ServerPromptRegistry.get('food_recognition');
    const res = await adapter.recognize(
      { requestId: 'req_vis_1', traceId: 'tr_1', appInstallationId: 'app_1' },
      {
        frameDigest: 'abc123',
        localeCode: 'en-US',
        includePackagedLabelExtraction: true,
        mimeType: 'image/jpeg',
        imageBase64: Buffer.from('jpg').toString('base64'),
      },
      prompt,
    );

    expect(mockFetch).toHaveBeenCalledTimes(1);
    const [calledUrl, init] = mockFetch.mock.calls[0];
    expect(calledUrl).toBe('https://integrate.api.nvidia.com/v1/chat/completions');
    const bodyParsed = JSON.parse(init.body);
    expect(bodyParsed.model).toBe('nvidia/nemotron-nano-12b-v2-vl');
    expect(bodyParsed.messages[1].content[1].image_url.url).toContain('data:image/jpeg;base64,');
    expect(res.meta.promptTokens).toBe(142);

    // Ensure validator strips hallucinated boundingBox from VLM output
    const validator = new ServerResponseValidator();
    const cleaned = validator.validateVisionCandidates(res.payload);
    expect(cleaned.detections[0].boundingBox).toBeUndefined();
  });

  test('ErnieRecipeServerAdapter targets Qianfan V2 ernie-5.5-flash-preview and ServerDeterministicSafetyService blocks allergens', async () => {
    const adapter = new ErnieRecipeServerAdapter();
    expect(adapter.isConfigured()).toBe(false);
    expect(adapter.getModelId()).toBe('ernie-5.5-flash-preview');

    process.env.ERNIE_API_KEY = 'bce-v3-test-ernie-key';
    expect(adapter.isConfigured()).toBe(true);

    const mockFetch = jest.fn(async (_url: any, _init?: any) => ({
      ok: true,
      status: 200,
      json: async () => ({
        choices: [
          {
            message: {
              content: '```json\n' + JSON.stringify({
                id: 'rec_ernie_1',
                title: 'Creamy Garlic Butter Pasta',
                subtitle: 'Quick weeknight pasta',
                servingCount: 2,
                prepMinutes: 10,
                cookMinutes: 15,
                ingredients: [
                  { name: 'Spaghetti Pasta', normalizedKey: 'pasta', baseQuantity: 200, unit: 'g' },
                  { name: 'Unsalted Butter', normalizedKey: 'butter', baseQuantity: 30, unit: 'g' },
                ],
                steps: [{ stepNumber: 1, instruction: 'Boil pasta and toss with melted butter.' }],
              }) + '\n```',
            },
          },
        ],
      }),
    }));
    global.fetch = mockFetch as any;

    const prompt = ServerPromptRegistry.get('recipe_generation');
    const { parsed, meta } = await adapter.generate(
      { requestId: 'req_rec_1', traceId: 'tr_2', appInstallationId: 'app_1' },
      {
        mode: 'FROM_AVAILABLE_INGREDIENTS',
        availableIngredients: ['pasta', 'butter', 'garlic'],
        servingCount: 2,
        allergies: ['DAIRY'],
        strictDietaryTags: ['VEGAN'],
        languageCode: 'en',
      },
      prompt,
    );
    expect(mockFetch).toHaveBeenCalledTimes(1);
    expect(mockFetch.mock.calls[0][0]).toBe('https://qianfan.baidubce.com/v2/chat/completions');
    expect(meta.promptTokens).toBeNull(); // Omitted by mock -> never fabricated

    const safety = new ServerDeterministicSafetyService();
    const report = safety.validateRecipe(parsed, ['DAIRY'], ['VEGAN']);
    expect(report.approved).toBe(false);
    expect(report.blockers.some((b) => b.includes('Allergy conflict (DAIRY)'))).toBe(true);
    expect(report.blockers.some((b) => b.includes('Strict diet violation (VEGAN)'))).toBe(true);
  });

  describe('Supertest HTTP Integration: Health, AI Status, Auth Guard, ValidationPipe & Safety', () => {
    let app: INestApplication;
    let jwtService: JwtService;
    let queue: JobQueueService;

    beforeAll(async () => {
      process.env.JWT_ACCESS_SECRET = 'test_supertest_access_secret';

      const prismaMock: any = {
        $queryRaw: jest.fn(async () => [{ '?column?': 1 }]),
        aiUsageRecord: {
          create: jest.fn(async ({ data }: any) => data),
          findMany: jest.fn(async () => []),
        },
        session: {
          findUnique: jest.fn(async ({ where }: any) => ({
            id: where.id,
            revokedAt: null,
            user: { isActive: true, deletedAt: null },
          })),
        },
      };

      const moduleRef = await Test.createTestingModule({
        imports: [JwtModule.register({})],
        controllers: [HealthController, AiGatewayController],
        providers: [
          { provide: PrismaService, useValue: prismaMock },
          JobQueueService,
          MediaStorageService,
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
          {
            provide: APP_GUARD,
            useFactory: (reflector: Reflector, jwt: JwtService) => ({
              canActivate: async (ctx: ExecutionContext) => {
                const isPub = reflector.getAllAndOverride<boolean>(IS_PUBLIC_KEY, [ctx.getHandler(), ctx.getClass()]);
                if (isPub) return true;
                const req = ctx.switchToHttp().getRequest();
                const auth = String(req.headers.authorization || '');
                if (!auth.startsWith('Bearer ')) {
                  const { UnauthorizedException } = await import('@nestjs/common');
                  throw new UnauthorizedException('Missing Bearer token');
                }
                const payload = await jwt.verifyAsync(auth.slice(7), { secret: process.env.JWT_ACCESS_SECRET });
                req.user = { userId: payload.sub, sessionId: payload.sid, email: payload.email };
                return true;
              },
            }),
            inject: [Reflector, JwtService],
          },
        ],
      }).compile();

      app = moduleRef.createNestApplication();
      app.setGlobalPrefix('api');
      app.useGlobalPipes(new ValidationPipe({ whitelist: true, forbidNonWhitelisted: true, transform: true }));
      await app.init();

      jwtService = moduleRef.get(JwtService);
      queue = moduleRef.get(JobQueueService);
    });

    afterAll(async () => {
      await queue.onModuleDestroy();
      await app.close();
    });

    test('GET /api/v1/health/live and /api/v1/ai-gateway/status work publicly with honest readiness', async () => {
      const live = await request(app.getHttpServer()).get('/api/v1/health/live').expect(200);
      expect(live.body.status).toBe('ok');

      const status = await request(app.getHttpServer()).get('/api/v1/ai-gateway/status').expect(200);
      expect(status.body.providers).toHaveLength(4);
      const ernie = status.body.providers.find((p: any) => p.providerId === 'ernie-5-5');
      expect(ernie.configured).toBe(false);
      expect(ernie.status).toBe('NOT_CONFIGURED');
    });

    test('Protected AI endpoints reject unauthenticated requests with 401 and return honest NOT_CONFIGURED when unkeyed', async () => {
      await request(app.getHttpServer())
        .post('/api/v1/ai-gateway/recipes/generate')
        .send({ mode: 'FROM_AVAILABLE_INGREDIENTS', availableIngredients: ['tomato'] })
        .expect(401);

      const token = await jwtService.signAsync(
        { sub: 'usr_1', sid: 'sess_1', email: 'test@zestory.test', typ: 'access' },
        { secret: process.env.JWT_ACCESS_SECRET },
      );

      // Invalid unknown property rejected with 400
      await request(app.getHttpServer())
        .post('/api/v1/ai-gateway/recipes/generate')
        .set('Authorization', `Bearer ${token}`)
        .send({ mode: 'FROM_AVAILABLE_INGREDIENTS', availableIngredients: ['tomato'], unexpectedHack: true })
        .expect(400);

      // Valid request returns explicit NOT_CONFIGURED without fabricating recipes
      const res = await request(app.getHttpServer())
        .post('/api/v1/ai-gateway/recipes/generate')
        .set('Authorization', `Bearer ${token}`)
        .send({
          mode: 'FROM_AVAILABLE_INGREDIENTS',
          availableIngredients: ['tomato', 'basil'],
          servingCount: 2,
          allergies: [],
          strictDietaryTags: [],
          languageCode: 'en',
        })
        .expect(201);

      expect(res.body.status).toBe('NOT_CONFIGURED');
      expect(res.body.providerId).toBe('ernie-5-5');

      // DetectObjectsDto works under whitelist + forbidNonWhitelisted ValidationPipe
      const objRes = await request(app.getHttpServer())
        .post('/api/v1/ai-gateway/vision/objects')
        .set('Authorization', `Bearer ${token}`)
        .send({ imageBase64: Buffer.from('img').toString('base64'), frameIndex: 1 })
        .expect(201);
      expect(objRes.body.status).toBe('NOT_CONFIGURED');
    });
  });
});
