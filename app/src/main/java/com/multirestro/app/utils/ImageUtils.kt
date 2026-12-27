package com.multirestro.app.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream

object ImageUtils {

    /**
     * Crops a bitmap to a 1:1 square centered around the middle (WhatsApp DP style).
     */
    fun cropToSquare(bitmap: Bitmap): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val side = Math.min(width, height)
        val cropX = (width - side) / 2
        val cropY = (height - side) / 2
        return Bitmap.createBitmap(bitmap, cropX, cropY, side, side)
    }

    /**
     * Compresses, crops to a 1:1 square (WhatsApp DP style), and resizes an image from a Uri.
     * Returns a ByteArray ready for Firebase Storage upload.
     */
    fun compressImage(
        context: Context,
        imageUri: Uri,
        quality: Int = 75,
        maxDimension: Int = 400,
        squareCrop: Boolean = true
    ): ByteArray? {
        return try {
            val inputStream = context.contentResolver.openInputStream(imageUri)
            val originalBitmap = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()

            if (originalBitmap == null) return null

            // 1. WhatsApp DP style center 1:1 square crop
            val processedBitmap = if (squareCrop) {
                cropToSquare(originalBitmap)
            } else {
                originalBitmap
            }

            // 2. Resize to max dimension
            val width = processedBitmap.width
            val height = processedBitmap.height
            val scaleRatio = maxDimension.toFloat() / Math.max(width, height)

            val finalWidth = if (width > maxDimension || height > maxDimension) (width * scaleRatio).toInt() else width
            val finalHeight = if (width > maxDimension || height > maxDimension) (height * scaleRatio).toInt() else height

            val scaledBitmap = Bitmap.createScaledBitmap(processedBitmap, finalWidth, finalHeight, true)

            // 3. Compress to JPEG
            val outputStream = ByteArrayOutputStream()
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, quality, outputStream)

            val result = outputStream.toByteArray()

            // Cleanup
            if (processedBitmap != originalBitmap) processedBitmap.recycle()
            originalBitmap.recycle()
            if (scaledBitmap != processedBitmap && scaledBitmap != originalBitmap) {
                scaledBitmap.recycle()
            }

            result
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
