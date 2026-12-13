package com.example.core.visualization

import android.content.Context
import com.example.core.common.DeviceCapabilityMonitor
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@JsonClass(generateAdapter = true)
internal data class CachedVisualIndexEntry(
  val assetId: String,
  val version: Int,
  val format: String,
  val relativeFileName: String,
  val sha256: String,
  val sizeBytes: Long,
  val lastAccessedAtMillis: Long,
)

/**
 * Thread-safe, storage-aware LRU cache for validated 3D GLB/glTF dish assets.
 * Tracks version, SHA-256 integrity, and respects low-storage thresholds from DeviceCapabilityMonitor.
 */
class DiskVisualizationCacheManager(
  context: Context,
  private val deviceCapabilityMonitor: DeviceCapabilityMonitor,
) : VisualizationCacheManager {

  private val cacheRoot = File(context.cacheDir, "zestory_visual_assets").apply { mkdirs() }
  private val indexFile = File(cacheRoot, "cache_index.json")
  private val mutex = Mutex()

  private val moshi: Moshi = Moshi.Builder().build()
  private val listType = Types.newParameterizedType(List::class.java, CachedVisualIndexEntry::class.java)
  private val listAdapter = moshi.adapter<List<CachedVisualIndexEntry>>(listType)

  override suspend fun getCachedGlbFileIfValid(
    assetId: String,
    expectedVersion: Int,
    expectedSha256: String,
    maxAllowedBytes: Long,
  ): File? = withContext(Dispatchers.IO) {
    mutex.withLock {
      val entries = readIndexLocked().toMutableList()
      val matchIdx = entries.indexOfFirst { it.assetId == assetId && it.version == expectedVersion }
      if (matchIdx < 0) return@withContext null

      val entry = entries[matchIdx]
      val target = File(cacheRoot, entry.relativeFileName)
      val validation = GlbAssetValidator.validateGlbFile(
        file = target,
        maxAllowedBytes = maxAllowedBytes,
        expectedSha256 = expectedSha256.ifBlank { entry.sha256 },
      )
      if (!validation.isValid) {
        target.delete()
        entries.removeAt(matchIdx)
        writeIndexLocked(entries)
        return@withContext null
      }

      entries[matchIdx] = entry.copy(lastAccessedAtMillis = System.currentTimeMillis())
      writeIndexLocked(entries)
      target
    }
  }

  override suspend fun storeValidatedAssetBytes(
    assetId: String,
    version: Int,
    format: String,
    bytes: ByteArray,
    expectedSha256: String,
    maxAllowedBytes: Long,
  ): Result<File> = withContext(Dispatchers.IO) {
    val validation = GlbAssetValidator.validateGlbBytes(
      bytes = bytes,
      maxAllowedBytes = maxAllowedBytes,
      expectedSha256 = expectedSha256,
    )
    if (!validation.isValid) {
      return@withContext Result.failure(
        IllegalArgumentException(validation.issues.joinToString("; ").ifBlank { "Invalid GLB asset payload." }),
      )
    }

    val safeId = assetId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
    val ext = if (format.equals("GLTF", ignoreCase = true)) "gltf" else "glb"
    val fileName = "${safeId}_v${version}.$ext"
    val digest = GlbAssetValidator.sha256Hex(bytes)

    mutex.withLock {
      val perf = deviceCapabilityMonitor.refreshProfile()
      val maxBudget = when {
        perf.isLowStorage -> 6L * 1024L * 1024L
        else -> minOf(maxAllowedBytes * 4L, 64L * 1024L * 1024L)
      }

      val entries = readIndexLocked().toMutableList()
      // Remove any older versions of this assetId immediately
      val stale = entries.filter { it.assetId == assetId && it.version != version }
      stale.forEach { File(cacheRoot, it.relativeFileName).delete() }
      entries.removeAll { it.assetId == assetId }

      val outFile = File(cacheRoot, fileName)
      outFile.writeBytes(bytes)
      entries.add(
        CachedVisualIndexEntry(
          assetId = assetId,
          version = version,
          format = format.uppercase(),
          relativeFileName = fileName,
          sha256 = digest,
          sizeBytes = bytes.size.toLong(),
          lastAccessedAtMillis = System.currentTimeMillis(),
        ),
      )

      evictLocked(entries, maxBudget)
      writeIndexLocked(entries)
      Result.success(outFile)
    }
  }

  override suspend fun hasCachedAsset(assetId: String, version: Int): Boolean = withContext(Dispatchers.IO) {
    mutex.withLock {
      val entry = readIndexLocked().firstOrNull { it.assetId == assetId && it.version == version } ?: return@withContext false
      val file = File(cacheRoot, entry.relativeFileName)
      file.exists() && file.length() > 0L
    }
  }

  override suspend fun invalidateStaleVersions(activeVersionsByAssetId: Map<String, Int>) {
    withContext(Dispatchers.IO) {
      mutex.withLock {
        val entries = readIndexLocked().toMutableList()
        var changed = false
        val iter = entries.iterator()
        while (iter.hasNext()) {
          val e = iter.next()
          val activeVer = activeVersionsByAssetId[e.assetId]
          if (activeVer != null && e.version != activeVer) {
            File(cacheRoot, e.relativeFileName).delete()
            iter.remove()
            changed = true
          }
        }
        if (changed) writeIndexLocked(entries)
      }
    }
  }

  override suspend fun evictIfNeeded(maxBudgetBytes: Long) {
    withContext(Dispatchers.IO) {
      mutex.withLock {
        val entries = readIndexLocked().toMutableList()
        if (evictLocked(entries, maxBudgetBytes)) {
          writeIndexLocked(entries)
        }
      }
    }
  }

  override suspend fun clearCache() {
    withContext(Dispatchers.IO) {
      mutex.withLock {
        cacheRoot.listFiles()?.forEach { f ->
          if (f.name != "cache_index.json") f.delete()
        }
        writeIndexLocked(emptyList())
      }
    }
  }

  override suspend fun getCacheStats(): VisualizationCacheStats = withContext(Dispatchers.IO) {
    mutex.withLock {
      val perf = deviceCapabilityMonitor.refreshProfile()
      val entries = readIndexLocked()
      VisualizationCacheStats(
        entryCount = entries.size,
        totalSizeBytes = entries.sumOf { it.sizeBytes },
        maxBudgetBytes = if (perf.isLowStorage) 6L * 1024L * 1024L else 64L * 1024L * 1024L,
        cacheDirectoryPath = cacheRoot.absolutePath,
      )
    }
  }

  private fun evictLocked(entries: MutableList<CachedVisualIndexEntry>, maxBudgetBytes: Long): Boolean {
    var total = entries.sumOf { it.sizeBytes }
    if (total <= maxBudgetBytes) return false
    entries.sortBy { it.lastAccessedAtMillis }
    var removed = false
    while (total > maxBudgetBytes && entries.isNotEmpty()) {
      val oldest = entries.removeAt(0)
      File(cacheRoot, oldest.relativeFileName).delete()
      total -= oldest.sizeBytes
      removed = true
    }
    return removed
  }

  private fun readIndexLocked(): List<CachedVisualIndexEntry> {
    if (!indexFile.exists()) return emptyList()
    return runCatching {
      listAdapter.fromJson(indexFile.readText()).orEmpty()
    }.getOrDefault(emptyList())
  }

  private fun writeIndexLocked(entries: List<CachedVisualIndexEntry>) {
    runCatching {
      indexFile.writeText(listAdapter.toJson(entries))
    }
  }
}
