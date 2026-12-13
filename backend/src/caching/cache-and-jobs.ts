import { Injectable } from '@nestjs/common';

interface CacheEntry<T> {
  value: T;
  expiresAtMs: number;
}

@Injectable()
export class ServerCacheAndJobManager {
  private readonly inFlight = new Map<string, Promise<unknown>>();
  private readonly memoryCache = new Map<string, CacheEntry<unknown>>();

  async runDeduplicated<T>(
    key: string,
    fn: () => Promise<T>,
    ttlMs = 120_000,
    useCache = true,
  ): Promise<{ value: T; cacheHit: boolean }> {
    if (useCache) {
      const cached = this.memoryCache.get(key);
      if (cached && cached.expiresAtMs > Date.now()) {
        return { value: cached.value as T, cacheHit: true };
      }
      if (cached) {
        this.memoryCache.delete(key);
      }
    }

    const existing = this.inFlight.get(key) as Promise<T> | undefined;
    if (existing) {
      const value = await existing;
      return { value, cacheHit: false };
    }

    const promise = fn()
      .then((res) => {
        if (useCache) {
          this.memoryCache.set(key, { value: res, expiresAtMs: Date.now() + ttlMs });
        }
        return res;
      })
      .finally(() => {
        this.inFlight.delete(key);
      });

    this.inFlight.set(key, promise);
    const value = await promise;
    return { value, cacheHit: false };
  }
}
