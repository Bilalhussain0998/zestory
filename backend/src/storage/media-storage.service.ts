import { BadRequestException, Injectable, ForbiddenException, NotFoundException } from '@nestjs/common';
import { createHash, createHmac, randomUUID, timingSafeEqual } from 'crypto';
import * as fs from 'fs';
import * as path from 'path';
import { loadBackendConfig } from '../common/config/env.config';

export interface SignedUrlSpec {
  objectKey: string;
  url: string;
  expiresAtMillis: number;
  maxBytes: number;
}

const ALLOWED_MIME_TYPES = new Set([
  'image/jpeg',
  'image/png',
  'image/webp',
  'application/json',
  'application/octet-stream',
]);

@Injectable()
export class MediaStorageService {
  private readonly cfg = loadBackendConfig();
  private readonly baseDir = path.resolve(this.cfg.storageLocalDir);

  constructor() {
    fs.mkdirSync(this.baseDir, { recursive: true });
  }

  validateMimeAndSize(mimeType: string, sizeBytes: number): void {
    const normalizedMime = mimeType.trim().toLowerCase();
    if (!ALLOWED_MIME_TYPES.has(normalizedMime)) {
      throw new BadRequestException({
        code: 'UNSUPPORTED_MIME_TYPE',
        message: `Unsupported file content type: ${normalizedMime}`,
      });
    }
    if (!Number.isFinite(sizeBytes) || sizeBytes <= 0 || sizeBytes > this.cfg.maxUploadBytes) {
      throw new BadRequestException({
        code: 'PAYLOAD_TOO_LARGE',
        message: `Upload size must be between 1 byte and ${this.cfg.maxUploadBytes} bytes.`,
      });
    }
  }

  createSafeObjectKey(ownerUserId: string, category: 'media' | 'backups', fileName: string): string {
    const ext = path.extname(fileName).replace(/[^a-zA-Z0-9.]/g, '').slice(0, 12) || '.bin';
    const cleanUser = ownerUserId.replace(/[^a-zA-Z0-9_-]/g, '_');
    return `${category}/${cleanUser}/${randomUUID()}${ext}`;
  }

  issueSignedToken(objectKey: string, operation: 'PUT' | 'GET', ttlSeconds = 600): { token: string; expiresAtMillis: number } {
    const expiresAtMillis = Date.now() + ttlSeconds * 1000;
    const payload = `${operation}|${objectKey}|${expiresAtMillis}`;
    const sig = createHmac('sha256', this.cfg.storageSigningSecret).update(payload).digest('hex');
    return { token: `${expiresAtMillis}.${sig}`, expiresAtMillis };
  }

  verifySignedToken(objectKey: string, operation: 'PUT' | 'GET', token: string): boolean {
    const parts = (token ?? '').split('.', 2);
    if (parts.length !== 2) return false;
    const expiresAtMillis = Number(parts[0]);
    if (!Number.isFinite(expiresAtMillis) || Date.now() > expiresAtMillis) return false;
    const expected = createHmac('sha256', this.cfg.storageSigningSecret)
      .update(`${operation}|${objectKey}|${expiresAtMillis}`)
      .digest('hex');
    const a = Buffer.from(parts[1], 'utf8');
    const b = Buffer.from(expected, 'utf8');
    if (a.length !== b.length) return false;
    return timingSafeEqual(a, b);
  }

  resolveConfinedPath(objectKey: string): string {
    const normalized = objectKey.replace(/^\/+/, '');
    if (normalized.includes('..') || normalized.includes('\0')) {
      throw new ForbiddenException({ code: 'INVALID_OBJECT_KEY', message: 'Invalid storage key.' });
    }
    const resolved = path.resolve(this.baseDir, normalized);
    if (!resolved.startsWith(this.baseDir + path.sep)) {
      throw new ForbiddenException({ code: 'PATH_CONFINEMENT_VIOLATION', message: 'Path outside storage boundary.' });
    }
    return resolved;
  }

  async writeObject(objectKey: string, bytes: Buffer, expectedSha256?: string): Promise<{ sha256: string; sizeBytes: number }> {
    if (bytes.length === 0 || bytes.length > this.cfg.maxUploadBytes) {
      throw new BadRequestException({ code: 'INVALID_UPLOAD_SIZE', message: 'Upload size exceeds limit.' });
    }
    const sha256 = createHash('sha256').update(bytes).digest('hex');
    if (expectedSha256 && expectedSha256.toLowerCase() !== sha256) {
      throw new BadRequestException({ code: 'CHECKSUM_MISMATCH', message: 'SHA-256 checksum verification failed.' });
    }
    const target = this.resolveConfinedPath(objectKey);
    fs.mkdirSync(path.dirname(target), { recursive: true });
    fs.writeFileSync(target, bytes);
    return { sha256, sizeBytes: bytes.length };
  }

  async readObject(objectKey: string): Promise<Buffer> {
    const target = this.resolveConfinedPath(objectKey);
    if (!fs.existsSync(target)) {
      throw new NotFoundException({ code: 'OBJECT_NOT_FOUND', message: 'Stored object does not exist.' });
    }
    return fs.readFileSync(target);
  }

  async deleteObject(objectKey: string): Promise<void> {
    const target = this.resolveConfinedPath(objectKey);
    if (fs.existsSync(target)) {
      fs.unlinkSync(target);
    }
  }
}
