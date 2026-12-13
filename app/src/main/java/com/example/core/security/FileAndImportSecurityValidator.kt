package com.example.core.security

import android.content.Context
import android.net.Uri
import com.example.core.model.SecurityGovernanceConstants
import java.io.ByteArrayOutputStream
import java.io.File

sealed class BoundedReadResult {
  data class Success(val text: String, val byteCount: Int) : BoundedReadResult()
  data class Rejected(val reason: String) : BoundedReadResult()
}

data class CleanupOutcome(
  val deletedFilesCount: Int,
  val freedBytes: Long,
  val remainingCacheBytes: Long,
)

/**
 * Enforces safe filenames, directory confinement against path traversal,
 * bounded streaming SAF file reads (preventing OOM on oversized imports/backups),
 * and scoped temporary cache cleanup (never touching user Room databases).
 */
object FileAndImportSecurityValidator {
  private val safeCharsRegex = Regex("[^A-Za-z0-9._\\-]")

  fun sanitizeFileName(
    rawName: String?,
    fallbackName: String = "zestory_export.json",
  ): String {
    val leaf = rawName
      .orEmpty()
      .substringAfterLast('/')
      .substringAfterLast('\\')
      .replace("..", "")
      .replace(safeCharsRegex, "_")
      .trim('_', '.', ' ')
    return if (leaf.isBlank()) fallbackName else leaf.take(96)
  }

  /**
   * Resolves [requestedFileName] strictly inside [baseDir] using canonical path checks.
   * Returns null if any traversal attempt escapes [baseDir].
   */
  fun resolveConfinedFile(baseDir: File, requestedFileName: String): File? {
    val safeName = sanitizeFileName(requestedFileName)
    val baseCanonical = runCatching { baseDir.canonicalFile }.getOrNull() ?: return null
    val targetCanonical = runCatching { File(baseCanonical, safeName).canonicalFile }.getOrNull() ?: return null
    val basePath = baseCanonical.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
    return if (targetCanonical.path.startsWith(basePath)) targetCanonical else null
  }

  fun validateRawSize(
    byteCount: Long,
    maxBytes: Int,
    label: String = "File",
  ): String? {
    if (byteCount <= 0L) return "$label is empty."
    if (byteCount > maxBytes.toLong()) {
      val maxMb = maxBytes / (1024 * 1024)
      return "$label exceeds the ${maxMb}MB safety limit and was rejected."
    }
    return null
  }

  fun readBoundedUtf8Text(
    context: Context?,
    uri: Uri,
    maxBytes: Int = SecurityGovernanceConstants.MAX_IMPORT_BYTES,
    label: String = "Selected file",
  ): BoundedReadResult {
    val ctx = context ?: return BoundedReadResult.Rejected("Device storage context is unavailable.")
    return runCatching {
      ctx.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
          val read = input.read(buffer)
          if (read == -1) break
          total += read
          if (total > maxBytes) {
            val maxMb = maxBytes / (1024 * 1024)
            return BoundedReadResult.Rejected("$label exceeds the ${maxMb}MB maximum safe size limit.")
          }
          out.write(buffer, 0, read)
        }
        val bytes = out.toByteArray()
        if (bytes.isEmpty()) {
          BoundedReadResult.Rejected("$label is empty.")
        } else {
          BoundedReadResult.Success(text = bytes.toString(Charsets.UTF_8), byteCount = bytes.size)
        }
      } ?: BoundedReadResult.Rejected("Could not open the selected file.")
    }.getOrElse { err ->
      BoundedReadResult.Rejected(
        SensitiveLogSanitizer.sanitizeErrorMessage(err, fallback = "Unable to read the selected file safely."),
      )
    }
  }
}

object TempFileAndRetentionManager {
  private val scopedCacheSubdirs = listOf(
    SecurityGovernanceConstants.EXPORTS_DIR_NAME,
    SecurityGovernanceConstants.TEMP_SCAN_DIR_NAME,
  )

  fun computeTempCacheBytes(context: Context?): Long {
    val ctx = context ?: return 0L
    return scopedCacheSubdirs.sumOf { sub ->
      val dir = File(ctx.cacheDir, sub)
      if (!dir.exists()) 0L else computeDirSize(dir)
    }
  }

  fun purgeExpiredCacheFiles(
    context: Context?,
    retentionHours: Int,
    nowMs: Long = System.currentTimeMillis(),
  ): CleanupOutcome {
    val ctx = context ?: return CleanupOutcome(0, 0L, 0L)
    val maxAgeMs = if (retentionHours <= 0) 0L else retentionHours * 3_600_000L
    val cutoffMs = nowMs - maxAgeMs
    var deleted = 0
    var freed = 0L

    scopedCacheSubdirs.forEach { sub ->
      val dir = File(ctx.cacheDir, sub)
      if (dir.exists() && dir.isDirectory) {
        dir.walkBottomUp().forEach { f ->
          if (f.isFile && (retentionHours <= 0 || f.lastModified() <= cutoffMs)) {
            val len = f.length()
            if (runCatching { f.delete() }.getOrDefault(false)) {
              deleted++
              freed += len
            }
          }
        }
      }
    }

    val remaining = computeTempCacheBytes(ctx)
    return CleanupOutcome(
      deletedFilesCount = deleted,
      freedBytes = freed,
      remainingCacheBytes = remaining,
    )
  }

  private fun computeDirSize(dir: File): Long {
    return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
  }
}
