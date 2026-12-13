package com.example.core.security

import com.example.core.model.ReauthVerificationToken
import com.example.core.model.SecurityGovernanceConstants
import com.example.core.model.SensitiveOperationType
import java.util.UUID

data class GateDecision(
  val allowed: Boolean,
  val message: String,
  val requiresConfirmation: Boolean = false,
  val requiresReauth: Boolean = false,
)

/**
 * Validates sensitive, destructive, or privacy-impacting operations before execution.
 * Distinguishes Guest Mode (explicit confirmation required) from registered accounts
 * (recent single-use re-authentication token + confirmation required for high-risk actions).
 */
object SensitiveOperationGate {

  fun createReauthToken(
    actorUserId: String,
    operationType: SensitiveOperationType,
    verificationMethod: String,
    nowMs: Long = System.currentTimeMillis(),
    ttlMs: Long = SecurityGovernanceConstants.DEFAULT_REAUTH_TTL_MS,
  ): ReauthVerificationToken {
    return ReauthVerificationToken(
      tokenId = "reauth_${UUID.randomUUID().toString().take(12)}",
      actorUserId = actorUserId,
      operationType = operationType,
      issuedAtMillis = nowMs,
      expiresAtMillis = nowMs + ttlMs,
      verificationMethod = verificationMethod,
    )
  }

  fun evaluateGate(
    operation: SensitiveOperationType,
    isRegisteredAccount: Boolean,
    explicitConfirmationAccepted: Boolean,
    reauthToken: ReauthVerificationToken?,
    expectedActorUserId: String,
    nowMs: Long = System.currentTimeMillis(),
  ): GateDecision {
    if (operation.requiresExplicitConfirmation && !explicitConfirmationAccepted) {
      return GateDecision(
        allowed = false,
        message = "Explicit confirmation is required before executing: ${operation.label}.",
        requiresConfirmation = true,
        requiresReauth = isRegisteredAccount && operation.requiresRecentReauthForAccount,
      )
    }

    if (isRegisteredAccount && operation.requiresRecentReauthForAccount) {
      if (reauthToken == null) {
        return GateDecision(
          allowed = false,
          message = "Recent re-authentication verification is required for signed-in accounts before ${operation.label}.",
          requiresReauth = true,
        )
      }
      if (reauthToken.actorUserId != expectedActorUserId || reauthToken.operationType != operation) {
        return GateDecision(
          allowed = false,
          message = "Re-authentication token mismatch for ${operation.label}. Please verify again.",
          requiresReauth = true,
        )
      }
      if (!reauthToken.isValid(nowMs)) {
        return GateDecision(
          allowed = false,
          message = "Re-authentication challenge expired. Please complete a fresh verification.",
          requiresReauth = true,
        )
      }
    }

    return GateDecision(
      allowed = true,
      message = "Sensitive operation authorized (${operation.label}).",
    )
  }
}
