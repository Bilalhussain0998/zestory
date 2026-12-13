import type { WorkerEnv } from './types.ts';

const encoder = new TextEncoder();
const decoder = new TextDecoder();

let devEphemeralAccess: string | null = null;
let devEphemeralRefresh: string | null = null;
let devEphemeralStorage: string | null = null;

export function resolveSecrets(env: WorkerEnv) {
  const isProd = (env.NODE_ENV ?? 'production').toLowerCase() === 'production';
  const access = (env.JWT_ACCESS_SECRET ?? '').trim();
  const refresh = (env.JWT_REFRESH_SECRET ?? '').trim();
  const storage = (env.STORAGE_SIGNING_SECRET ?? '').trim();

  if (isProd && (!access || !refresh || !storage)) {
    throw new Error(
      'Production environment requires JWT_ACCESS_SECRET, JWT_REFRESH_SECRET, and STORAGE_SIGNING_SECRET secrets.',
    );
  }
  return {
    jwtAccessSecret: access || (devEphemeralAccess ??= crypto.randomUUID().replace(/-/g, '') + crypto.randomUUID().replace(/-/g, '')),
    jwtRefreshSecret: refresh || (devEphemeralRefresh ??= crypto.randomUUID().replace(/-/g, '') + crypto.randomUUID().replace(/-/g, '')),
    storageSigningSecret: storage || (devEphemeralStorage ??= crypto.randomUUID().replace(/-/g, '') + crypto.randomUUID().replace(/-/g, '')),
  };
}

export function base64UrlEncode(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

export function base64UrlDecode(str: string): Uint8Array {
  const padded = str.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((str.length + 3) % 4);
  const binary = atob(padded);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

export function hexFromBytes(bytes: Uint8Array): string {
  return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
}

export function timingSafeEqualAscii(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

export async function sha256HexString(input: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', encoder.encode(input));
  return hexFromBytes(new Uint8Array(digest));
}

export async function sha256HexBytes(bytes: ArrayBuffer | Uint8Array): Promise<string> {
  const view = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  const copy = new Uint8Array(view.byteLength);
  copy.set(view);
  const digest = await crypto.subtle.digest('SHA-256', copy);
  return hexFromBytes(new Uint8Array(digest));
}

export async function hashPasswordPbkdf2(plain: string): Promise<string> {
  const salt = new Uint8Array(16);
  crypto.getRandomValues(salt);
  const keyMaterial = await crypto.subtle.importKey('raw', encoder.encode(plain), 'PBKDF2', false, ['deriveBits']);
  const bits = await crypto.subtle.deriveBits(
    { name: 'PBKDF2', salt, iterations: 100_000, hash: 'SHA-256' },
    keyMaterial,
    256,
  );
  return `pbkdf2_sha256:100000:${hexFromBytes(salt)}:${hexFromBytes(new Uint8Array(bits))}`;
}

export async function verifyPasswordPbkdf2(plain: string, stored: string): Promise<boolean> {
  const parts = stored.split(':');
  if (parts.length !== 4 || parts[0] !== 'pbkdf2_sha256') return false;
  const iterations = Number(parts[1]);
  if (!Number.isFinite(iterations) || iterations < 10_000) return false;
  const saltHex = parts[2];
  const expectedHex = parts[3];
  const salt = new Uint8Array(saltHex.length / 2);
  for (let i = 0; i < salt.length; i++) {
    salt[i] = Number.parseInt(saltHex.slice(i * 2, i * 2 + 2), 16);
  }
  const keyMaterial = await crypto.subtle.importKey('raw', encoder.encode(plain), 'PBKDF2', false, ['deriveBits']);
  const bits = await crypto.subtle.deriveBits(
    { name: 'PBKDF2', salt, iterations, hash: 'SHA-256' },
    keyMaterial,
    256,
  );
  return timingSafeEqualAscii(hexFromBytes(new Uint8Array(bits)), expectedHex);
}

async function importHmacKey(secret: string): Promise<CryptoKey> {
  return crypto.subtle.importKey(
    'raw',
    encoder.encode(secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign', 'verify'],
  );
}

export async function signJwtHs256(
  payload: Record<string, unknown>,
  secret: string,
  ttlSeconds: number,
): Promise<string> {
  const nowSec = Math.floor(Date.now() / 1000);
  const fullPayload = { jti: crypto.randomUUID(), ...payload, iat: nowSec, exp: nowSec + ttlSeconds };
  const headerB64 = base64UrlEncode(encoder.encode(JSON.stringify({ alg: 'HS256', typ: 'JWT' })));
  const payloadB64 = base64UrlEncode(encoder.encode(JSON.stringify(fullPayload)));
  const signingInput = `${headerB64}.${payloadB64}`;
  const key = await importHmacKey(secret);
  const sig = await crypto.subtle.sign('HMAC', key, encoder.encode(signingInput));
  return `${signingInput}.${base64UrlEncode(new Uint8Array(sig))}`;
}

export async function verifyJwtHs256<T extends Record<string, unknown>>(
  token: string,
  secret: string,
): Promise<T | null> {
  try {
    const parts = token.split('.');
    if (parts.length !== 3) return null;
    const [headerB64, payloadB64, sigB64] = parts;
    const key = await importHmacKey(secret);
    const sigBytes = base64UrlDecode(sigB64);
    const sigCopy = new Uint8Array(sigBytes.byteLength);
    sigCopy.set(sigBytes);
    const valid = await crypto.subtle.verify(
      'HMAC',
      key,
      sigCopy,
      encoder.encode(`${headerB64}.${payloadB64}`),
    );
    if (!valid) return null;
    const decoded = JSON.parse(decoder.decode(base64UrlDecode(payloadB64))) as T & { exp?: number };
    if (typeof decoded.exp === 'number' && Math.floor(Date.now() / 1000) > decoded.exp) {
      return null;
    }
    return decoded;
  } catch {
    return null;
  }
}

export async function signStorageToken(
  objectKey: string,
  operation: 'PUT' | 'GET',
  secret: string,
  ttlSeconds = 900,
): Promise<{ token: string; expiresAtMillis: number }> {
  const expiresAtMillis = Date.now() + ttlSeconds * 1000;
  const payload = `${operation}|${objectKey}|${expiresAtMillis}`;
  const key = await importHmacKey(secret);
  const sig = await crypto.subtle.sign('HMAC', key, encoder.encode(payload));
  return {
    token: `${expiresAtMillis}.${hexFromBytes(new Uint8Array(sig))}`,
    expiresAtMillis,
  };
}

export async function verifyStorageToken(
  objectKey: string,
  operation: 'PUT' | 'GET',
  token: string,
  secret: string,
): Promise<boolean> {
  const parts = (token ?? '').split('.', 2);
  if (parts.length !== 2) return false;
  const expiresAtMillis = Number(parts[0]);
  if (!Number.isFinite(expiresAtMillis) || Date.now() > expiresAtMillis) return false;
  const key = await importHmacKey(secret);
  const sig = await crypto.subtle.sign('HMAC', key, encoder.encode(`${operation}|${objectKey}|${expiresAtMillis}`));
  const expected = hexFromBytes(new Uint8Array(sig));
  return timingSafeEqualAscii(parts[1], expected);
}

interface GoogleJwk {
  kid: string;
  kty: string;
  alg?: string;
  n: string;
  e: string;
}

let cachedGoogleJwks: { keys: GoogleJwk[]; fetchedAt: number } | null = null;

async function fetchGoogleJwks(): Promise<GoogleJwk[]> {
  if (cachedGoogleJwks && Date.now() - cachedGoogleJwks.fetchedAt < 3600_000) {
    return cachedGoogleJwks.keys;
  }
  const res = await fetch('https://www.googleapis.com/oauth2/v3/certs');
  if (!res.ok) {
    throw new Error(`Failed to fetch Google JWKS (${res.status})`);
  }
  const body = (await res.json()) as { keys?: GoogleJwk[] };
  const keys = body.keys ?? [];
  cachedGoogleJwks = { keys, fetchedAt: Date.now() };
  return keys;
}

export interface VerifiedGoogleClaims {
  sub: string;
  email: string;
  name: string;
  emailVerified: boolean;
}

export async function verifyGoogleIdToken(
  idToken: string,
  allowedAudiences: string[],
  customVerifier?: (token: string, audiences: string[]) => Promise<VerifiedGoogleClaims>,
): Promise<VerifiedGoogleClaims> {
  if (customVerifier) {
    return customVerifier(idToken, allowedAudiences);
  }
  const parts = idToken.split('.');
  if (parts.length !== 3) throw new Error('Malformed Google ID token');
  const [headerB64, payloadB64, sigB64] = parts;
  const header = JSON.parse(decoder.decode(base64UrlDecode(headerB64))) as { kid?: string; alg?: string };
  const payload = JSON.parse(decoder.decode(base64UrlDecode(payloadB64))) as {
    iss?: string;
    aud?: string;
    sub?: string;
    email?: string;
    name?: string;
    email_verified?: boolean;
    exp?: number;
  };

  if (!header.kid || header.alg !== 'RS256') {
    throw new Error('Unsupported Google ID token algorithm');
  }
  const nowSec = Math.floor(Date.now() / 1000);
  if (!payload.exp || nowSec > payload.exp) {
    throw new Error('Google ID token expired');
  }
  if (payload.iss !== 'https://accounts.google.com' && payload.iss !== 'accounts.google.com') {
    throw new Error('Invalid Google ID token issuer');
  }
  if (!payload.aud || !allowedAudiences.includes(payload.aud)) {
    throw new Error('Google ID token audience mismatch');
  }
  if (!payload.sub || !payload.email) {
    throw new Error('Google ID token missing sub or email');
  }

  const keys = await fetchGoogleJwks();
  const jwk = keys.find((k) => k.kid === header.kid);
  if (!jwk) {
    cachedGoogleJwks = null;
    throw new Error('Matching Google JWKS key not found');
  }

  const cryptoKey = await crypto.subtle.importKey(
    'jwk',
    { kty: jwk.kty, n: jwk.n, e: jwk.e, alg: 'RS256', ext: true },
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['verify'],
  );
  const sigBytes = base64UrlDecode(sigB64);
  const sigCopy = new Uint8Array(sigBytes.byteLength);
  sigCopy.set(sigBytes);
  const ok = await crypto.subtle.verify(
    'RSASSA-PKCS1-v1_5',
    cryptoKey,
    sigCopy,
    encoder.encode(`${headerB64}.${payloadB64}`),
  );
  if (!ok) {
    throw new Error('Google ID token signature invalid');
  }

  return {
    sub: payload.sub,
    email: payload.email.toLowerCase(),
    name: payload.name ?? 'Chef',
    emailVerified: Boolean(payload.email_verified),
  };
}
