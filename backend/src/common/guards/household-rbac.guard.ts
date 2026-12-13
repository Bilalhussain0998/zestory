import { CanActivate, ExecutionContext, ForbiddenException, Injectable, SetMetadata } from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { HouseholdRole } from '@prisma/client';
import { RequestWithContext } from '../middleware/correlation-id.middleware';
import { PrismaService } from '../prisma/prisma.service';

export type HouseholdPermission =
  | 'HOUSEHOLD_VIEW'
  | 'INVENTORY_WRITE'
  | 'SHOPPING_WRITE'
  | 'MEAL_PLAN_WRITE'
  | 'MEMBERS_MANAGE'
  | 'CONFLICT_RESOLVE'
  | 'SETTINGS_WRITE';

export const HOUSEHOLD_PERMISSION_KEY = 'zestory_hh_permission';
export const RequireHouseholdPermission = (permission: HouseholdPermission) =>
  SetMetadata(HOUSEHOLD_PERMISSION_KEY, permission);

const ROLE_DEFAULT_PERMISSIONS: Record<HouseholdRole, Set<HouseholdPermission>> = {
  OWNER: new Set([
    'HOUSEHOLD_VIEW',
    'INVENTORY_WRITE',
    'SHOPPING_WRITE',
    'MEAL_PLAN_WRITE',
    'MEMBERS_MANAGE',
    'CONFLICT_RESOLVE',
    'SETTINGS_WRITE',
  ]),
  ADMIN: new Set([
    'HOUSEHOLD_VIEW',
    'INVENTORY_WRITE',
    'SHOPPING_WRITE',
    'MEAL_PLAN_WRITE',
    'MEMBERS_MANAGE',
    'CONFLICT_RESOLVE',
    'SETTINGS_WRITE',
  ]),
  MEMBER: new Set(['HOUSEHOLD_VIEW', 'INVENTORY_WRITE', 'SHOPPING_WRITE', 'MEAL_PLAN_WRITE']),
  LIMITED: new Set(['HOUSEHOLD_VIEW', 'SHOPPING_WRITE']),
};

export function hasHouseholdPermission(
  role: HouseholdRole,
  granted: string[],
  revoked: string[],
  required: HouseholdPermission,
): boolean {
  if (revoked.includes(required)) return false;
  if (granted.includes(required)) return true;
  return ROLE_DEFAULT_PERMISSIONS[role]?.has(required) ?? false;
}

@Injectable()
export class HouseholdRbacGuard implements CanActivate {
  constructor(
    private readonly reflector: Reflector,
    private readonly prisma: PrismaService,
  ) {}

  async canActivate(context: ExecutionContext): Promise<boolean> {
    const required = this.reflector.getAllAndOverride<HouseholdPermission>(HOUSEHOLD_PERMISSION_KEY, [
      context.getHandler(),
      context.getClass(),
    ]);
    if (!required) return true;

    const req = context.switchToHttp().getRequest<RequestWithContext>();
    const userId = req.user?.userId;
    const householdId = req.params?.householdId || req.body?.householdId || req.query?.householdId;
    if (!userId || typeof householdId !== 'string' || !householdId.trim()) {
      throw new ForbiddenException({ code: 'HOUSEHOLD_SCOPE_REQUIRED', message: 'Valid household scope is required.' });
    }

    const membership = await this.prisma.householdMember.findUnique({
      where: { householdId_userId: { householdId, userId } },
    });
    if (!membership || membership.membershipStatus !== 'ACTIVE') {
      throw new ForbiddenException({
        code: 'HOUSEHOLD_MEMBERSHIP_DENIED',
        message: 'You are not an active member of this household.',
      });
    }

    if (!hasHouseholdPermission(membership.role, membership.grantedPermissions, membership.revokedPermissions, required)) {
      throw new ForbiddenException({
        code: 'HOUSEHOLD_PERMISSION_DENIED',
        message: `Your role (${membership.role}) lacks permission: ${required}.`,
      });
    }
    return true;
  }
}
