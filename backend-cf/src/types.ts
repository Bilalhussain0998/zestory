export interface D1PreparedResult<T = Record<string, unknown>> {
  results: T[];
  success: boolean;
  meta: {
    changes?: number;
    last_row_id?: number;
  };
}

export interface D1PreparedStatement {
  bind(...values: unknown[]): D1PreparedStatement;
  first<T = Record<string, unknown>>(columnName?: string): Promise<T | null>;
  all<T = Record<string, unknown>>(): Promise<D1PreparedResult<T>>;
  run(): Promise<D1PreparedResult>;
}

export interface D1Database {
  prepare(query: string): D1PreparedStatement;
  batch<T = unknown>(statements: D1PreparedStatement[]): Promise<D1PreparedResult<T>[]>;
}

export interface R2ObjectBody {
  arrayBuffer(): Promise<ArrayBuffer>;
  size: number;
  httpMetadata?: { contentType?: string };
}

export interface R2Bucket {
  put(
    key: string,
    value: ArrayBuffer | ArrayBufferView | string | ReadableStream | null,
    options?: { httpMetadata?: { contentType?: string }; customMetadata?: Record<string, string> },
  ): Promise<unknown>;
  get(key: string): Promise<R2ObjectBody | null>;
  delete(keys: string | string[]): Promise<void>;
}

export interface WorkerEnv {
  DB: D1Database;
  STORAGE?: R2Bucket;
  NODE_ENV?: string;
  CORS_ALLOWED_ORIGINS?: string;
  JWT_ACCESS_SECRET?: string;
  JWT_REFRESH_SECRET?: string;
  JWT_ACCESS_TTL_SECONDS?: string;
  JWT_REFRESH_TTL_DAYS?: string;
  STORAGE_SIGNING_SECRET?: string;
  MAX_UPLOAD_BYTES?: string;
  GOOGLE_OAUTH_CLIENT_IDS?: string;
  OPENROUTER_API_KEY?: string;
  OPENROUTER_API_ENDPOINT?: string;
  OPENROUTER_VISION_MODEL?: string;
  OPENROUTER_VISION_MODELS?: string;
  OPENROUTER_RECIPE_MODEL?: string;
  OPENROUTER_RECIPE_MODELS?: string;
  OPENROUTER_SITE_URL?: string;
  MEDIA_CDN_BASE_URL?: string;
  ADMOB_ADS_ENABLED?: string;
  ADMOB_ENABLED_PLACEMENTS?: string;
  ADMOB_NATIVE_DISCOVER_ID?: string;
  ADMOB_NATIVE_BROWSING_ID?: string;
  ADMOB_NATIVE_SAVED_ID?: string;
  ADMOB_NATIVE_EXPLORE_ID?: string;
  ADMOB_COOLDOWN_SECONDS?: string;
  ADMOB_GLOBAL_INTERVAL_SECONDS?: string;
  ADMOB_MAX_REQUESTS_PER_SESSION?: string;
  ADMOB_MAX_RETRIES?: string;
  ADMOB_ALLOW_NPA_FALLBACK?: string;
  ADMOB_CONFIG_VERSION?: string;
  ADMOB_MIN_APP_VERSION?: string;
}

export interface AuthPrincipal {
  userId: string;
  sessionId: string;
  email: string | null;
}

export interface RequestMeta {
  requestId: string;
  correlationId: string;
  appVersion: string;
}
