package com.example.core.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream

/**
 * Compresses camera frames and gallery photos into bounded JPEG payloads suitable for
 * Zestory's Cloudflare Workers + OpenRouter multimodal vision gateway.
 */
object ImageCompressionHelper {
  private const val DEFAULT_MAX_DIMENSION = 768
  private const val DEFAULT_JPEG_QUALITY = 78

  fun compressImageProxyToJpeg(
    imageProxy: ImageProxy,
    maxDimensionPx: Int = DEFAULT_MAX_DIMENSION,
    jpegQuality: Int = DEFAULT_JPEG_QUALITY,
  ): Triple<ByteArray, Int, Int>? {
    val rawBitmap = runCatching { imageProxy.toBitmap() }.getOrNull() ?: return null
    val rotationDegrees = imageProxy.imageInfo.rotationDegrees.toFloat()
    val rotated = if (rotationDegrees != 0f) {
      val matrix = Matrix().apply { postRotate(rotationDegrees) }
      Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true).also {
        if (it != rawBitmap) rawBitmap.recycle()
      }
    } else {
      rawBitmap
    }
    return compressBitmap(rotated, maxDimensionPx, jpegQuality)
  }

  fun compressUriToJpeg(
    context: Context,
    uri: Uri,
    maxDimensionPx: Int = DEFAULT_MAX_DIMENSION,
    jpegQuality: Int = DEFAULT_JPEG_QUALITY,
  ): Triple<ByteArray, Int, Int>? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { stream ->
      BitmapFactory.decodeStream(stream, null, bounds)
    }
    val rawW = bounds.outWidth
    val rawH = bounds.outHeight
    if (rawW <= 0 || rawH <= 0) {
      // Fallback: read raw bytes if bitmap bounds could not be decoded
      val fallback = resolver.openInputStream(uri)?.use { it.readBytes() }?.takeIf { it.isNotEmpty() }
      return fallback?.let { Triple(it, 640, 480) }
    }
    var sampleSize = 1
    while (rawW / sampleSize > maxDimensionPx * 2 || rawH / sampleSize > maxDimensionPx * 2) {
      sampleSize *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val decoded = resolver.openInputStream(uri)?.use { stream ->
      BitmapFactory.decodeStream(stream, null, decodeOpts)
    } ?: return null

    return compressBitmap(decoded, maxDimensionPx, jpegQuality)
  }

  private fun compressBitmap(
    source: Bitmap,
    maxDimensionPx: Int,
    jpegQuality: Int,
  ): Triple<ByteArray, Int, Int>? {
    val maxSide = maxOf(source.width, source.height)
    val scaled = if (maxSide > maxDimensionPx && maxSide > 0) {
      val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
      val targetW = (source.width * ratio).toInt().coerceAtLeast(1)
      val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
      Bitmap.createScaledBitmap(source, targetW, targetH, true).also {
        if (it != source) source.recycle()
      }
    } else {
      source
    }

    val w = scaled.width
    val h = scaled.height
    val baos = ByteArrayOutputStream()
    val ok = scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(45, 92), baos)
    scaled.recycle()
    if (!ok) return null
    val bytes = baos.toByteArray()
    return if (bytes.isNotEmpty()) Triple(bytes, w, h) else null
  }
}
