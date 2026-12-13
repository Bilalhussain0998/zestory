import { Module } from '@nestjs/common';
import { JwtModule } from '@nestjs/jwt';
import { AccountController, AuthController } from './auth.controller';
import { AuthService } from './auth.service';

@Module({
  imports: [JwtModule.register({ global: true })],
  controllers: [AuthController, AccountController],
  providers: [AuthService],
  exports: [AuthService, JwtModule],
})
export class AuthModule {}
