package com.riyo.app.service

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.TextUtils
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.riyo.app.domain.profile.BirthdayCode
import java.io.File

/**
 * Contract v1.9 §8 (Gate C): the Riyo birthday card. Drawn and read entirely on the phone; Riyo sends nothing itself
 * (the owner chooses where it goes through Android's share sheet). The date is never printed on the card: only Riyo can
 * read it from the code.
 */
object BirthdayCards {
    const val WIDTH = 1080
    const val HEIGHT = 1350
    private const val MAX_SIDE = 2400

    // ---------------------------------------------------------------- drawing

    fun matrix(code: String): BitMatrix = QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, 0, 0,
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.Q, EncodeHintType.MARGIN to 0, EncodeHintType.CHARACTER_SET to "UTF-8"))

    fun render(name: String, code: String): Bitmap {
        val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val w = WIDTH.toFloat(); val h = HEIGHT.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Dawn sky over the valley.
        p.shader = LinearGradient(0f, 0f, 0f, h * 0.62f, intArrayOf(0xFFF7E6CF.toInt(), 0xFFF3EBDD.toInt(), 0xFFE4EFE9.toInt()), null, Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, w, h, p)
        // The sun and its glow.
        p.shader = RadialGradient(w * 0.74f, h * 0.30f, 260f, intArrayOf(0x66F6B26B, 0x00F6B26B), null, Shader.TileMode.CLAMP)
        cv.drawCircle(w * 0.74f, h * 0.30f, 260f, p)
        p.shader = LinearGradient(0f, h * 0.30f - 92f, 0f, h * 0.30f + 92f, 0xFFF8C07F.toInt(), 0xFFEE9A52.toInt(), Shader.TileMode.CLAMP)
        cv.drawCircle(w * 0.74f, h * 0.30f, 92f, p)
        p.shader = null
        // Three ridges, far to near.
        hill(cv, p, h * 0.50f, 0xFFE9DCC6.toInt(), 0.9f, 40f)
        hill(cv, p, h * 0.58f, 0xFFA9D3C8.toInt(), 1.3f, 55f)
        hill(cv, p, h * 0.68f, 0xFF5AA79C.toInt(), 0.7f, 48f)
        p.shader = LinearGradient(0f, h * 0.78f, 0f, h, 0xFF2F7E77.toInt(), 0xFF1F5A55.toInt(), Shader.TileMode.CLAMP)
        val near = Path().apply { moveTo(0f, h * 0.80f); cubicTo(w * 0.3f, h * 0.74f, w * 0.65f, h * 0.84f, w, h * 0.77f); lineTo(w, h); lineTo(0f, h); close() }
        cv.drawPath(near, p); p.shader = null

        // Words: who, and what to do. Never the date.
        val ink = 0xFF1E2B2A.toInt()
        text(cv, "Riyo", 72f, 120f, 34f, 0xFF2F7E77.toInt(), Typeface.create("sans-serif-medium", Typeface.NORMAL), letter = 0.12f)
        val nameSize = if (name.length > 18) 64f else 84f
        val shown = TextUtils.ellipsize(name, android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = nameSize; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) },
            w - 144f, TextUtils.TruncateAt.END).toString()
        text(cv, shown, 72f, 250f, nameSize, ink, Typeface.create("sans-serif-medium", Typeface.NORMAL))
        text(cv, "shared their birthday with you", 72f, 320f, 40f, 0xFF4A5856.toInt(), Typeface.create("sans-serif", Typeface.NORMAL))

        // The Riyo code on a quiet panel (dark modules on cream: readable after compression and resizing).
        val m = matrix(code)
        val box = 340f; val pad = 36f; val top = h * 0.585f
        val panel = RectF((w - box) / 2 - pad, top - pad, (w + box) / 2 + pad, top + box + pad)
        p.color = 0xFFFBF7EF.toInt(); cv.drawRoundRect(panel, 36f, 36f, p)
        val cell = box / m.width
        p.color = 0xFF12403C.toInt()
        for (y in 0 until m.height) for (x in 0 until m.width) if (m[x, y])
            cv.drawRect(panel.left + pad + x * cell, panel.top + pad + y * cell, panel.left + pad + (x + 1) * cell + 0.5f, panel.top + pad + (y + 1) * cell + 0.5f, p)
        val invite = "Open it in Riyo to remember it"
        val ip = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 36f; color = 0xFFF3EBDD.toInt(); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
        cv.drawText(invite, (w - ip.measureText(invite)) / 2, h - 64f, ip)
        return bmp
    }

    private fun hill(cv: Canvas, p: Paint, y: Float, color: Int, waves: Float, amp: Float) {
        val w = WIDTH.toFloat()
        p.color = color
        val path = Path().apply {
            moveTo(0f, y)
            var x = 0f
            while (x <= w) { lineTo(x, y + amp * kotlin.math.sin((x / w) * Math.PI * 2 * waves).toFloat()); x += 12f }
            lineTo(w, HEIGHT.toFloat()); lineTo(0f, HEIGHT.toFloat()); close()
        }
        cv.drawPath(path, p)
    }

    private fun text(cv: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, face: Typeface, letter: Float = 0f) {
        cv.drawText(s, x, y, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = face; letterSpacing = letter })
    }

    /** Draws the owner's card into Riyo's own cache (off the main thread). Replaced each time; nothing else is kept. */
    fun prepare(context: Context, name: String, day: Int, month: Int): Uri {
        val file = File(File(context.cacheDir, "cards").apply { mkdirs() }, "riyo-birthday-card.png")
        val bmp = render(name, BirthdayCode.encode(name, day, month))
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    /** Opens Android's share sheet for the card. Nothing is sent by Riyo. */
    fun share(context: Context, uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", uri) }
        context.startActivity(Intent.createChooser(send, "Share my birthday").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        PilotLog.event("birthday_card_shared")
    }

    // ---------------------------------------------------------------- reading

    /** Reads a Riyo code from pixels. Null if there is none (or it isn't a Riyo birthday code). */
    fun read(pixels: IntArray, width: Int, height: Int): BirthdayCode.Shared? {
        val source = RGBLuminanceSource(width, height, pixels)
        val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true, DecodeHintType.CHARACTER_SET to "UTF-8")
        for (bin in listOf(HybridBinarizer(source), GlobalHistogramBinarizer(source))) {
            val text = runCatching { MultiFormatReader().decode(BinaryBitmap(bin), hints).text }.getOrNull()
            BirthdayCode.decode(text)?.let { return it }
        }
        return null
    }

    fun read(bitmap: Bitmap): BirthdayCode.Shared? {
        val px = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(px, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return read(px, bitmap.width, bitmap.height)
    }

    /**
     * An image someone shared to Riyo or opened with it. Only content:// images are read (never a file path), shrunk
     * to at most [MAX_SIDE] pixels; nothing about the image is kept.
     */
    fun read(context: Context, uri: Uri): BirthdayCode.Shared? = runCatching {
        if (uri.scheme != "content") return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        try { read(bmp) } finally { bmp.recycle() }
    }.getOrNull()
}
