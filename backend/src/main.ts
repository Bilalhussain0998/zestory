import { ValidationPipe } from '@nestjs/common';
import { NestFactory } from '@nestjs/core';
import { DocumentBuilder, SwaggerModule } from '@nestjs/swagger';
import * as express from 'express';
import helmet from 'helmet';
import 'reflect-metadata';
import { AppModule } from './app.module';
import { loadBackendConfig } from './common/config/env.config';

export async function configureApp(app: Awaited<ReturnType<typeof NestFactory.create>>) {
  const cfg = loadBackendConfig();
  app.use(helmet());
  app.use(express.raw({ type: 'application/octet-stream', limit: cfg.maxUploadBytes }));
  app.use(express.json({ limit: '8mb' }));

  app.setGlobalPrefix('api');
  app.useGlobalPipes(
    new ValidationPipe({
      whitelist: true,
      forbidNonWhitelisted: true,
      transform: true,
    }),
  );

  app.enableCors({
    origin: cfg.corsAllowedOrigins,
    credentials: true,
    methods: ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'OPTIONS'],
    allowedHeaders: [
      'Authorization',
      'Content-Type',
      'X-Request-Id',
      'X-Correlation-Id',
      'X-Checksum-Sha256',
      'X-Installation-Id',
    ],
  });

  const swaggerConfig = new DocumentBuilder()
    .setTitle('Zestory Backend & AI Gateway API')
    .setDescription(
      'Production modular-monolith REST API for Zestory mobile synchronization, households, culinary planning, and server-side Nemotron/ERNIE AI orchestration.',
    )
    .setVersion('1.0.0')
    .addBearerAuth()
    .build();

  const document = SwaggerModule.createDocument(app, swaggerConfig);
  SwaggerModule.setup('api/docs', app, document);

  return app;
}

async function bootstrap() {
  const cfg = loadBackendConfig();
  const app = await NestFactory.create(AppModule);
  await configureApp(app);
  app.enableShutdownHooks();
  await app.listen(cfg.port);
  console.info(JSON.stringify({ event: 'server_started', port: cfg.port, docsPath: '/api/docs' }));
}

if (require.main === module) {
  void bootstrap();
}
