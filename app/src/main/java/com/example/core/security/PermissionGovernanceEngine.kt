package com.example.core.security

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.core.model.AndroidPermissionType
import com.example.core.model.AuditedPermissionState
import com.example.core.model.PermissionSystemStatus

/**
 * Inspects real Android permission states safely without claiming permissions
 * Zestory does not hold or requesting denied permissions automatically.
 */
object PermissionGovernanceEngine {

  fun inspectAllPermissions(
    context: Context?,
    activity: Activity? = null,
    everRequestedPermissions: Set<String> = emptySet(),
  ): List<AuditedPermissionState> {
    return AndroidPermissionType.entries.map { type ->
      inspectPermission(
        context = context,
        activity = activity,
        type = type,
        wasEverRequested = type.manifestPermission != null && type.manifestPermission in everRequestedPermissions,
      )
    }
  }

  fun inspectPermission(
    context: Context?,
    activity: Activity?,
    type: AndroidPermissionType,
    wasEverRequested: Boolean = false,
  ): AuditedPermissionState {
    if (type == AndroidPermissionType.PHOTO_PICKER) {
      return AuditedPermissionState(type, PermissionSystemStatus.ZERO_PERMISSION_PICKER)
    }
    if (type == AndroidPermissionType.NOTIFICATIONS && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
      return AuditedPermissionState(type, PermissionSystemStatus.GRANTED)
    }
    val ctx = context ?: return AuditedPermissionState(type, PermissionSystemStatus.NOT_REQUESTED)
    val manifestPerm = type.manifestPermission ?: return AuditedPermissionState(type, PermissionSystemStatus.NOT_REQUESTED)

    val granted = ContextCompat.checkSelfPermission(ctx, manifestPerm) == PackageManager.PERMISSION_GRANTED
    if (granted) {
      return AuditedPermissionState(type, PermissionSystemStatus.GRANTED)
    }

    val status = if (activity != null) {
      val showRationale = runCatching {
        ActivityCompat.shouldShowRequestPermissionRationale(activity, manifestPerm)
      }.getOrDefault(false)
      when {
        showRationale -> PermissionSystemStatus.DENIED_CAN_ASK
        wasEverRequested -> PermissionSystemStatus.PERMANENTLY_DENIED
        else -> PermissionSystemStatus.NOT_REQUESTED
      }
    } else {
      if (wasEverRequested) PermissionSystemStatus.DENIED_CAN_ASK else PermissionSystemStatus.NOT_REQUESTED
    }

    return AuditedPermissionState(type, status)
  }
}
