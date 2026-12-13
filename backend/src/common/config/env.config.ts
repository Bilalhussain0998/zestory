import { randomBytes } from 'crypto';

// Ephemeral in-memory signing secrets used ONLY when env secrets are unset in development/test.
const EPHEMERAL_ACCESS_SECRET = randomBytes(32).toString('hex');
const EPHEMERAL_REFRESH_SECRET = randomBytes(32).toString('hex');
const EPHEMERAL_STORAGE_SECRET = randomBytes(32).toString('hex');

export const cleanEnv = (val?: string): string => {
  const trimmed = (val ?? '').trim();
  if (!trimmed || trimmed === 'CONFIGURE_LATER') return '';
  return trimmed;
};

export interface ZestoryBackendConfig {
  nodeEnv: string;
  port: number;
  corsAllowedOrigins: string[];
  databaseUrl: string;
  redisUrl: string;
  jwtAccessSecret: string;
  jwtRefreshSecret: string;
  jwtAccessTtlSeconds: number;
  jwtRefreshTtlDays: number;
  googleOauthClientIds: string[];
  storageSigningSecret: string;
  storageDriver: 'LOCAL_FS' | 'S3_COMPATIBLE';
  storageLocalDir: string;
  maxUploadBytes: number;
  nemotronApiKey: string;
  nemotronModelId: string;
  nemotronEndpoint: string;
  objectDetectorApiKey: string;
  objectDetectorEndpoint: string;
  ernieApiKey: string;
  ernieModelId: string;
  ernieEndpoint: string;
  visualImageApiKey: string;
  visualImageEndpoint: string;
}

export function loadBackendConfig(): ZestoryBackendConfig {
  const nodeEnv = cleanEnv(process.env.NODE_ENV) || 'development';
  const accessEnv = cleanEnv(process.env.JWT_ACCESS_SECRET);
  const refreshEnv = cleanEnv(process.env.JWT_REFRESH_SECRET);
  const storageSecretEnv = cleanEnv(process.env.STORAGE_SIGNING_SECRET);

  if (nodeEnv === 'production' && (!accessEnv || !refreshEnv || !storageSecretEnv)) {
    throw new Error(
      'Production environment requires JWT_ACCESS_SECRET, JWT_REFRESH_SECRET, and STORAGE_SIGNING_SECRET to be set.',
    );
  }

  return {
    nodeEnv,
    port: Number(process.env.PORT ?? 3000) || 3000,
    corsAllowedOrigins: (cleanEnv(process.env.CORS_ALLOWED_ORIGINS) || 'http://localhost:3000,http://127.0.0.1:3000')
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean),
    databaseUrl: cleanEnv(process.env.DATABASE_URL),
    redisUrl: cleanEnv(process.env.REDIS_URL),
    jwtAccessSecret: accessEnv || EPHEMERAL_ACCESS_SECRET,
    jwtRefreshSecret: refreshEnv || EPHEMERAL_REFRESH_SECRET,
    jwtAccessTtlSeconds: Number(process.env.JWT_ACCESS_TTL_SECONDS ?? 900) || 900,
    jwtRefreshTtlDays: Number(process.env.JWT_REFRESH_TTL_DAYS ?? 30) || 30,
    googleOauthClientIds: cleanEnv(process.env.GOOGLE_OAUTH_CLIENT_IDS)
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean),
    storageSigningSecret: storageSecretEnv || EPHEMERAL_STORAGE_SECRET,
    storageDriver: cleanEnv(process.env.STORAGE_DRIVER) === 'S3_COMPATIBLE' ? 'S3_COMPATIBLE' : 'LOCAL_FS',
    storageLocalDir: cleanEnv(process.env.STORAGE_LOCAL_DIR) || './uploads',
    maxUploadBytes: Number(process.env.MAX_UPLOAD_BYTES ?? 10 * 1024 * 1024) || 10 * 1024 * 1024,
    nemotronApiKey: cleanEnv(process.env.NEMOTRON_API_KEY),
    nemotronModelId: cleanEnv(process.env.NEMOTRON_MODEL_ID) || 'nvidia/nemotron-nano-12b-v2-vl',
    nemotronEndpoint:
      cleanEnv(process.env.NEMOTRON_API_ENDPOINT) || 'https://integrate.api.nvidia.com/v1/chat/completions',
    objectDetectorApiKey: cleanEnv(process.env.OBJECT_DETECTOR_API_KEY),
    objectDetectorEndpoint: cleanEnv(process.env.OBJECT_DETECTOR_ENDPOINT),
    ernieApiKey: cleanEnv(process.env.ERNIE_API_KEY),
    ernieModelId: cleanEnv(process.env.ERNIE_MODEL_ID) || 'ernie-5.5-flash-preview',
    ernieEndpoint: cleanEnv(process.env.ERNIE_API_ENDPOINT) || 'https://qianfan.baidubce.com/v2/chat/completions',
    visualImageApiKey: cleanEnv(process.env.VISUAL_IMAGE_PROVIDER_KEY),
    visualImageEndpoint: cleanEnv(process.env.VISUAL_IMAGE_ENDPOINT),
  };
}
