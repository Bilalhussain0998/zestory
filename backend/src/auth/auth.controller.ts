import { Body, Controller, Delete, Get, Param, Post, Req } from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { AuthenticatedPrincipal, CurrentUser, Public } from '../common/decorators/auth.decorators';
import { RequestWithContext } from '../common/middleware/correlation-id.middleware';
import {
  ConfirmTokenDto,
  DeleteAccountDto,
  EmailActionDto,
  GoogleLoginDto,
  LoginDto,
  LogoutDto,
  RefreshTokenDto,
  SignUpDto,
} from './auth.dto';
import { AuthService } from './auth.service';

@ApiTags('Authentication')
@Controller('v1/auth')
export class AuthController {
  constructor(private readonly authService: AuthService) {}

  @Public()
  @Throttle({ default: { limit: 10, ttl: 60000 } })
  @Post('signup')
  @ApiOperation({ summary: 'Register an email/password account' })
  signUp(@Body() dto: SignUpDto, @Req() req: RequestWithContext) {
    return this.authService.signUp(dto, req.correlationId ?? 'unknown');
  }

  @Public()
  @Throttle({ default: { limit: 15, ttl: 60000 } })
  @Post('login')
  @ApiOperation({ summary: 'Sign in with email/password' })
  login(@Body() dto: LoginDto, @Req() req: RequestWithContext) {
    return this.authService.login(dto, req.correlationId ?? 'unknown');
  }

  @Public()
  @Throttle({ default: { limit: 15, ttl: 60000 } })
  @Post('google')
  @ApiOperation({ summary: 'Exchange verified Google ID token for Zestory session' })
  googleLogin(@Body() dto: GoogleLoginDto, @Req() req: RequestWithContext) {
    return this.authService.signInWithGoogle(dto, req.correlationId ?? 'unknown');
  }

  @Public()
  @Throttle({ default: { limit: 30, ttl: 60000 } })
  @Post('refresh')
  @ApiOperation({ summary: 'Rotate refresh token and issue new access token' })
  refresh(@Body() dto: RefreshTokenDto, @Req() req: RequestWithContext) {
    return this.authService.refreshSession(dto, req.correlationId ?? 'unknown');
  }

  @Public()
  @Throttle({ default: { limit: 5, ttl: 60000 } })
  @Post('verify-email')
  @ApiOperation({ summary: 'Request email verification dispatch' })
  requestVerifyEmail(@Body() dto: EmailActionDto, @Req() req: RequestWithContext) {
    return this.authService.requestEmailVerification(dto.email, req.correlationId ?? 'unknown');
  }

  @Public()
  @Post('verify-email/confirm')
  @ApiOperation({ summary: 'Confirm email verification token' })
  confirmVerifyEmail(@Body() dto: ConfirmTokenDto) {
    return this.authService.confirmEmailVerification(dto);
  }

  @Public()
  @Throttle({ default: { limit: 5, ttl: 60000 } })
  @Post('password-reset')
  @ApiOperation({ summary: 'Request password reset dispatch' })
  requestReset(@Body() dto: EmailActionDto, @Req() req: RequestWithContext) {
    return this.authService.requestPasswordReset(dto.email, req.correlationId ?? 'unknown');
  }

  @Public()
  @Post('password-reset/confirm')
  @ApiOperation({ summary: 'Confirm password reset token' })
  confirmReset(@Body() dto: ConfirmTokenDto) {
    return this.authService.confirmPasswordReset(dto);
  }

  @ApiBearerAuth()
  @Get('sessions')
  @ApiOperation({ summary: 'List active device sessions' })
  listSessions(@CurrentUser() user: AuthenticatedPrincipal) {
    return this.authService.listSessions(user.userId, user.sessionId);
  }

  @ApiBearerAuth()
  @Delete('sessions/:sessionId')
  @ApiOperation({ summary: 'Revoke a device session' })
  revokeSession(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Param('sessionId') sessionId: string,
    @Req() req: RequestWithContext,
  ) {
    return this.authService.revokeSession(user.userId, sessionId, req.correlationId ?? 'unknown');
  }

  @ApiBearerAuth()
  @Post('logout')
  @ApiOperation({ summary: 'Revoke current or specified session' })
  logout(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Body() dto: LogoutDto,
    @Req() req: RequestWithContext,
  ) {
    return this.authService.revokeSession(user.userId, dto.sessionId || user.sessionId, req.correlationId ?? 'unknown');
  }
}

@ApiTags('Authentication')
@Controller('v1/account')
export class AccountController {
  constructor(private readonly authService: AuthService) {}

  @ApiBearerAuth()
  @Delete()
  @ApiOperation({ summary: 'Schedule verified account deletion' })
  deleteAccount(
    @CurrentUser() user: AuthenticatedPrincipal,
    @Body() dto: DeleteAccountDto,
    @Req() req: RequestWithContext,
  ) {
    return this.authService.deleteAccount(user.userId, dto, req.correlationId ?? 'unknown');
  }
}
