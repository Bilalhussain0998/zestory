import { Injectable, Logger, OnModuleDestroy, OnModuleInit } from '@nestjs/common';
import { PrismaClient } from '@prisma/client';

@Injectable()
export class PrismaService extends PrismaClient implements OnModuleInit, OnModuleDestroy {
  private readonly logger = new Logger(PrismaService.name);
  private connected = false;

  async onModuleInit(): Promise<void> {
    if (!process.env.DATABASE_URL || process.env.DATABASE_URL === 'CONFIGURE_LATER') {
      this.logger.warn('DATABASE_URL is not configured; Prisma will remain idle until PostgreSQL is available.');
      return;
    }
    try {
      await this.$connect();
      this.connected = true;
    } catch (err) {
      this.logger.warn(`PostgreSQL connection unavailable on startup: ${(err as Error).message}`);
    }
  }

  async onModuleDestroy(): Promise<void> {
    if (this.connected) {
      await this.$disconnect();
      this.connected = false;
    }
  }

  async ping(): Promise<boolean> {
    try {
      await this.$queryRaw`SELECT 1`;
      return true;
    } catch {
      return false;
    }
  }
}
