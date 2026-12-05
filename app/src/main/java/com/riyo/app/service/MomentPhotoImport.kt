package com.riyo.app.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import com.riyo.app.data.repository.MomentPhotos
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * v1.1 Moments bundle: turns the photo you picked into the copy Riyo keeps. It is decoded, turned upright, made at most
 * [MomentPhotos.MAX_SIDE] px on its longest side and written again as a JPEG, so nothing of the original file but its picture
 * is kept (no EXIF: no place, no camera, no time). Nothing is read except the one photo you picked. Call off the main thread.
 */
object MomentPhotoImport {
    /** The JPEG to keep, or null when the picked file isn't a picture Riyo can read. */
    fun prepare(context: Context, uri: Uri): ByteArray? = runCatching {
        val cr = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MomentPhotos.MAX_SIDE) sample *= 2
        val decoded = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val turn = runCatching { cr.openInputStream(uri)?.use { degrees(android.media.ExifInterface(it)) } }.getOrNull() ?: 0
        val longest = max(decoded.width, decoded.height)
        val scale = if (longest > MomentPhotos.MAX_SIDE) MomentPhotos.MAX_SIDE.toFloat() / longest else 1f
        val m = Matrix().apply { if (scale != 1f) postScale(scale, scale); if (turn != 0) postRotate(turn.toFloat()) }
        val upright = if (m.isIdentity) decoded else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
        val out = ByteArrayOutputStream()
        upright.compress(Bitmap.CompressFormat.JPEG, 85, out)
        if (upright !== decoded) upright.recycle()
        decoded.recycle()
        out.toByteArray().takeIf { it.isNotEmpty() && it.size <= MomentPhotos.MAX_BYTES }
    }.getOrNull()

    private fun degrees(e: android.media.ExifInterface): Int = when (e.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 0)) {
        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }

    /** For showing: a photo kept by [MomentPhotos], decoded at no more than [maxSide] px. */
    fun bitmap(jpeg: ByteArray, maxSide: Int): Bitmap? = runCatching {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, b)
        var sample = 1
        while (max(b.outWidth, b.outHeight) / (sample * 2) >= maxSide) sample *= 2
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}
