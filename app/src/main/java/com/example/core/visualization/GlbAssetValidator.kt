package com.example.core.visualization

import com.example.core.common.AdaptivePerformanceProfile
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Validates binary GLB (glTF 2.0) and glTF JSON assets before passing bytes to Filament/gltfio.
 * Rejects truncated headers, bad magic bytes, unsupported versions, oversized files,
 * missing mesh/material/scene structures, and SHA-256 mismatches.
 */
object GlbAssetValidator {

  private const val GLB_MAGIC_UINT = 0x46546C67 // "glTF" little-endian
  private const val CHUNK_TYPE_JSON = 0x4E4F534A // "JSON" little-endian
  private const val CHUNK_TYPE_BIN = 0x004E4942 // "BIN\0" little-endian
  private const val HEADER_SIZE_BYTES = 12
  private const val CHUNK_HEADER_SIZE_BYTES = 8

  private val moshi: Moshi = Moshi.Builder().build()
  private val mapAdapter = moshi.adapter<Map<String, Any?>>(
    Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
  )

  fun validateGlbBytes(
    bytes: ByteArray,
    maxAllowedBytes: Long = 16L * 1024L * 1024L,
    expectedSha256: String = "",
  ): GlbValidationResult {
    if (bytes.size < HEADER_SIZE_BYTES + CHUNK_HEADER_SIZE_BYTES) {
      return GlbValidationResult(
        isValid = false,
        status = ThreeDAssetValidationStatus.CORRUPT_HEADER,
        issues = listOf("Asset stream is empty or smaller than 20-byte GLB header."),
      )
    }
    if (bytes.size.toLong() > maxAllowedBytes) {
      return GlbValidationResult(
        isValid = false,
        status = ThreeDAssetValidationStatus.OVERSIZED_FOR_DEVICE,
        declaredByteLength = bytes.size.toLong(),
        issues = listOf("Asset size (${bytes.size} bytes) exceeds device budget ($maxAllowedBytes bytes)."),
      )
    }

    if (expectedSha256.isNotBlank()) {
      val actualHash = sha256Hex(bytes)
      if (!actualHash.equals(expectedSha256.trim(), ignoreCase = true)) {
        return GlbValidationResult(
          isValid = false,
          status = ThreeDAssetValidationStatus.CORRUPT_HEADER,
          issues = listOf("SHA-256 checksum mismatch for GLB asset."),
        )
      }
    }

    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val magic = buffer.int
    val version = buffer.int
    val totalLength = buffer.int.toLong() and 0xFFFFFFFFL

    if (magic != GLB_MAGIC_UINT) {
      return GlbValidationResult(
        isValid = false,
        status = ThreeDAssetValidationStatus.INVALID_FORMAT,
        issues = listOf("Invalid GLB magic header (expected 'glTF')."),
      )
    }
    if (version != 2) {
      return GlbValidationResult(
        isValid = false,
        status = ThreeDAssetValidationStatus.INVALID_FORMAT,
        detectedFormat = "GLB",
        gltfVersion = version,
        issues = listOf("Unsupported glTF version $version; glTF 2.0 required."),
      )
    }
    if (totalLength != bytes.size.toLong()) {
      return GlbValidationResult(
        isValid = false,
        status = ThreeDAssetValidationStatus.CORRUPT_HEADER,
        detectedFormat = "GLB",
        gltfVersion = version,
        declaredByteLength = totalLength,
        issues = listOf("GLB header byteLength ($totalLength) does not match payload (${bytes.size})."),
      )
    }

    val chunk0Len = buffer.int.toLong() and 0xFFFFFFFFL
    val chunk0Type = buffer.int
    if (chunk0Type != CHUNK_TYPE_JSON) {
      return GlbValidationResult(
        isValid = false,
        status = ThreeDAssetValidationStatus.CORRUPT_HEADER,
        detectedFormat = "GLB",
        gltfVersion = version,
        declaredByteLength = totalLength,
        issues = listOf("First GLB chunk must be JSON (0x4E4F534A)."),
      )
    }
    if (chunk0Len <= 2L || HEADER_SIZE_BYTES + CHUNK_HEADER_SIZE_BYTES + chunk0Len > bytes.size.toLong()) {
      return GlbValidationResult(
        isValid = false,
        status = ThreeDAssetValidationStatus.CORRUPT_HEADER,
        detectedFormat = "GLB",
        gltfVersion = version,
        declaredByteLength = totalLength,
        issues = listOf("Truncated or invalid GLB JSON chunk length ($chunk0Len)."),
      )
    }

    val jsonBytes = ByteArray(chunk0Len.toInt())
    buffer.get(jsonBytes)
    val jsonText = jsonBytes.toString(Charsets.UTF_8).trimEnd('\u0000', ' ')
    val jsonMap = runCatching { mapAdapter.fromJson(jsonText) }.getOrNull()
      ?: return GlbValidationResult(
        isValid = false,
        status = ThreeDAssetValidationStatus.CORRUPT_HEADER,
        detectedFormat = "GLB",
        gltfVersion = version,
        declaredByteLength = totalLength,
        issues = listOf("Malformed JSON payload inside GLB chunk."),
      )

    val issues = mutableListOf<String>()
    val assetBlock = jsonMap["asset"] as? Map<*, *>
    val assetVer = assetBlock?.get("version") as? String
    if (assetVer == null || !assetVer.startsWith("2.")) {
      issues.add("glTF JSON asset.version must be 2.x.")
    }
    val meshes = jsonMap["meshes"] as? List<*>
    if (meshes.isNullOrEmpty()) {
      issues.add("GLB asset contains no renderable meshes.")
    }
    val scenes = jsonMap["scenes"] as? List<*>
    if (scenes.isNullOrEmpty() && (jsonMap["nodes"] as? List<*>)?.isNotEmpty() != true) {
      issues.add("GLB asset has no scene or node hierarchy.")
    }

    // Validate optional BIN chunk header alignment if extra bytes exist
    val remaining = buffer.remaining()
    if (remaining > 0) {
      if (remaining < CHUNK_HEADER_SIZE_BYTES) {
        issues.add("Truncated trailing GLB chunk header.")
      } else {
        val binLen = buffer.int.toLong() and 0xFFFFFFFFL
        val binType = buffer.int
        if (binType != CHUNK_TYPE_BIN) {
          issues.add("Unexpected trailing GLB chunk type (expected BIN).")
        } else if (binLen > buffer.remaining().toLong()) {
          issues.add("Truncated GLB binary buffer chunk ($binLen > ${buffer.remaining()}).")
        }
      }
    }

    return GlbValidationResult(
      isValid = issues.isEmpty(),
      status = if (issues.isEmpty()) ThreeDAssetValidationStatus.READY else ThreeDAssetValidationStatus.CORRUPT_HEADER,
      detectedFormat = "GLB",
      gltfVersion = version,
      declaredByteLength = totalLength,
      issues = issues,
      jsonChunkSummary = "meshes=${meshes?.size ?: 0}, materials=${(jsonMap["materials"] as? List<*>)?.size ?: 0}",
    )
  }

  fun validateGlbFile(
    file: File,
    maxAllowedBytes: Long = 16L * 1024L * 1024L,
    expectedSha256: String = "",
  ): GlbValidationResult {
    if (!file.exists() || !file.isFile) {
      return GlbValidationResult(
        isValid = false,
        status = ThreeDAssetValidationStatus.UNBUNDLED_METADATA_ONLY,
        issues = listOf("Local GLB file does not exist: ${file.name}"),
      )
    }
    if (file.length() > maxAllowedBytes) {
      return GlbValidationResult(
        isValid = false,
        status = ThreeDAssetValidationStatus.OVERSIZED_FOR_DEVICE,
        declaredByteLength = file.length(),
        issues = listOf("GLB file exceeds memory/storage budget ($maxAllowedBytes bytes)."),
      )
    }
    return runCatching {
      validateGlbBytes(
        bytes = file.readBytes(),
        maxAllowedBytes = maxAllowedBytes,
        expectedSha256 = expectedSha256,
      )
    }.getOrElse { err ->
      GlbValidationResult(
        isValid = false,
        status = ThreeDAssetValidationStatus.CORRUPT_HEADER,
        issues = listOf("Unable to read GLB file: ${err.message ?: "I/O error"}"),
      )
    }
  }

  fun validateMetadataForDevice(
    metadata: ThreeDFoodAssetMetadata,
    performanceProfile: AdaptivePerformanceProfile,
    capability: EffectiveVisualizationCapability,
  ): List<String> {
    val issues = mutableListOf<String>()
    if (metadata.format.uppercase() !in setOf("GLB", "GLTF")) {
      issues.add("Unsupported 3D asset format: ${metadata.format}")
    }
    if (metadata.version < 1) {
      issues.add("Asset version must be >= 1.")
    }
    if (metadata.fileSizeBytes > capability.maxGlbBytesForDevice) {
      issues.add("Asset file size exceeds device limit.")
    }
    if (!metadata.hasValidUvAndScaleMetadata && metadata.isAssetBinaryBundled) {
      issues.add("Missing UV or real-world scale normalization metadata.")
    }
    if (metadata.attributionLicense.isBlank()) {
      issues.add("Missing asset license attribution.")
    }
    if (performanceProfile.tier == com.example.core.common.PerformanceTier.LOW_MEMORY_OR_SAVER &&
      metadata.minCapabilityTier == com.example.core.common.PerformanceTier.HIGH
    ) {
      issues.add("High-detail 3D model deferred on low-memory/battery-saver device.")
    }
    return issues
  }

  fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
  }
}
