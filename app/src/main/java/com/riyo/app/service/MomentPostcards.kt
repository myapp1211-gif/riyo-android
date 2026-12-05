package com.riyo.app.service

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import com.riyo.app.domain.lio.MomentSky
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * v1.1 Moments bundle: a Moment as a postcard (DRAFT wording, not yet approved by name). Its sky, its name (what it was, e.g.
 * "Joy"; never the words you wrote, B1/B7), its date and its sky line, drawn into Riyo's own cache and offered through Android's
 * share sheet only when you ask. Riyo sends nothing; the picture goes only where you send it. Replaced each time.
 */
object MomentPostcards {
    private const val WIDTH = 1080
    private const val HEIGHT = 1350
    private const val FILE = "riyo-moment-postcard.png"
    private val dateFmt = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)

    fun render(name: String, start: Long, offsetMinutes: Int?, zone: ZoneId): Bitmap {
        val sky = MomentSky.of(start, offsetMinutes, zone)
        val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val w = WIDTH.toFloat(); val h = HEIGHT.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val night = sky.part == MomentSky.Part.NIGHT
        val (top, bottom) = when (sky.part) {
            MomentSky.Part.NIGHT -> 0xFF14292B.toInt() to 0xFF24403F.toInt()
            MomentSky.Part.DAWN -> 0xFFF6DCC6.toInt() to 0xFFF8EFE4.toInt()
            MomentSky.Part.DAY -> 0xFFE6F2EF.toInt() to 0xFFF7F1E7.toInt()
            MomentSky.Part.DUSK -> 0xFFF2CFB2.toInt() to 0xFFF6E4D3.toInt()
        }
        p.shader = LinearGradient(0f, 0f, 0f, h * 0.7f, top, bottom, Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, w, h, p); p.shader = null

        val cx = w * 0.72f; val cy = h * 0.27f
        if (sky.part == MomentSky.Part.DAY) {
            p.shader = RadialGradient(cx, cy, 240f, intArrayOf(0x55F6B26B, 0x00F6B26B), null, Shader.TileMode.CLAMP)
            cv.drawCircle(cx, cy, 240f, p); p.shader = null
            p.color = 0xFFF2B36E.toInt(); cv.drawCircle(cx, cy, 84f, p)
        } else moon(cv, p, cx, cy, 84f, sky.moonAge, lit = if (night) 0xFFF3EBDD.toInt() else 0xFFFBF5EA.toInt())

        // The sea, in three bands, far to near.
        wave(cv, p, h * 0.62f, if (night) 0xFF2E5150.toInt() else 0xFFA9D3C8.toInt(), 1.1f, 22f)
        wave(cv, p, h * 0.70f, if (night) 0xFF22403F.toInt() else 0xFF5AA79C.toInt(), 0.8f, 28f)
        wave(cv, p, h * 0.80f, if (night) 0xFF17302F.toInt() else 0xFF2F7E77.toInt(), 0.6f, 26f)

        val ink = if (night) 0xFFF3EBDD.toInt() else 0xFF1E2B2A.toInt()
        val soft = if (night) 0xFFBFCBC6.toInt() else 0xFF4A5856.toInt()
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        text(cv, "Riyo", 72f, 120f, 34f, if (night) 0xFFA9D3C8.toInt() else 0xFF2F7E77.toInt(), medium, letter = 0.12f)
        text(cv, name, 72f, h * 0.44f, 92f, ink, medium)
        val local = Instant.ofEpochMilli(start).atZone(offsetMinutes?.let { ZoneOffset.ofTotalSeconds(it * 60) } ?: zone)
        text(cv, local.format(dateFmt), 72f, h * 0.44f + 76f, 42f, soft, Typeface.create("sans-serif", Typeface.NORMAL))
        text(cv, sky.line, 72f, h * 0.44f + 136f, 38f, soft, Typeface.create("sans-serif", Typeface.ITALIC))
        return bmp
    }

    /** The moon at [age] (0 new, 0.5 full): a faint whole disc, then its lit part (right side while waxing, left while waning). */
    private fun moon(cv: Canvas, p: Paint, cx: Float, cy: Float, r: Float, age: Double, lit: Int) {
        p.color = (lit and 0x00FFFFFF) or 0x33000000; cv.drawCircle(cx, cy, r, p)
        val waxing = age < 0.5
        val k = kotlin.math.cos(age * 2 * Math.PI).toFloat()            // 1 new, 0 half, -1 full
        val half = Path().apply { arcTo(cx - r, cy - r, cx + r, cy + r, if (waxing) -90f else 90f, 180f, true); close() }
        val ex = r * kotlin.math.abs(k)
        val ellipse = Path().apply { addOval(cx - ex, cy - r, cx + ex, cy + r, Path.Direction.CW) }
        val litPart = Path().apply { op(half, ellipse, if (k > 0) Path.Op.DIFFERENCE else Path.Op.UNION) }
        p.color = lit; cv.drawPath(litPart, p)
    }

    private fun wave(cv: Canvas, p: Paint, y: Float, color: Int, waves: Float, amp: Float) {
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

    /** Draws the postcard into Riyo's own cache (off the main thread) and returns a link only the share sheet can open. */
    fun prepare(context: Context, name: String, start: Long, offsetMinutes: Int?, zone: ZoneId = ZoneId.systemDefault()): Uri {
        val file = File(File(context.cacheDir, "cards").apply { mkdirs() }, FILE)
        val bmp = render(name, start, offsetMinutes, zone)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    /** Opens Android's share sheet for the postcard. Nothing is sent by Riyo. */
    fun share(context: Context, uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", uri) }
        context.startActivity(Intent.createChooser(send, "Send this moment").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
