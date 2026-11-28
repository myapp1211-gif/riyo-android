package com.riyo.app.ui.people

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.domain.people.MomentTone
import com.riyo.app.domain.people.MomentView
import com.riyo.app.ui.design.reducedMotion
import com.riyo.app.ui.theme.RiyoTheme
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Riyo suggests; the user does it. Each action opens the user's own app, prefilled, and nothing more. */
object MomentActions {
    /** Opens the dialler with the number in it (the user presses call), or an empty dialler. */
    fun call(context: Context, phone: String?) = start(context,
        if (phone != null) Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone))) else Intent(Intent.ACTION_DIAL))

    /** Opens a new, empty message to them (nothing is written or sent for the user). */
    fun message(context: Context, phone: String?) = start(context,
        if (phone != null) Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(phone))) else Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))

    /** The number of the one phone entry the user just picked, readable once through the picker's grant. Never stored. */
    fun numberOf(context: Context, picked: Uri): String? = runCatching {
        context.contentResolver.query(picked, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()?.trim()?.ifBlank { null }

    /** Opens the calendar's new-event screen for that day; the user decides whether to save it. */
    fun plan(context: Context, v: MomentView) {
        val start = v.date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        start(context, Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, v.moment.name(v.person))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true))
    }

    private fun start(context: Context, i: Intent): Boolean =
        runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
}

enum class Reach { CALL, MESSAGE }

/** Android's phone-number picker (no permission needed): returns the one entry the user chose. */
class PickPhone : androidx.activity.result.contract.ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(context: Context, input: Unit): Intent =
        Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE)
    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.data.takeIf { resultCode == android.app.Activity.RESULT_OK }
}

/**
 * Ruling C3 (2026-10-06) under RIO contract v2.0 #40: Call / Message open the phone-number picker, then the dialler or a
 * new message with that number. Riyo keeps no contact link and no number. [onReached] runs only when someone was picked.
 */
@Composable
fun rememberReach(onReached: (Reach) -> Unit = {}): (Reach) -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pending = androidx.compose.runtime.remember { java.util.concurrent.atomic.AtomicReference<Reach?>(null) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(PickPhone()) { uri ->
        val r = pending.getAndSet(null) ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        val number = MomentActions.numberOf(context, uri)
        if (r == Reach.CALL) MomentActions.call(context, number) else MomentActions.message(context, number)
        onReached(r)
    }
    return { r -> pending.set(r); runCatching { launcher.launch(Unit) }.onFailure { pending.set(null) } }
}

/** Each kind of moment has its own light: sun for celebrations, rose for anniversaries, moonlight for remembrance. */
fun momentAccent(tone: MomentTone): Color = when (tone) {
    MomentTone.CELEBRATE -> Color(0xFFF5A451)
    MomentTone.MARK -> Color(0xFFFF9DB5)
    MomentTone.REMEMBER -> Color(0xFFC9D6F2)
    MomentTone.PLAN -> Color(0xFF74D0CC)
}

/**
 * Each kind's light under a look: TODAY is exactly [momentAccent]; LOOK1 (Rio's pages) is the earth tone of the sheet's a.4.3:
 * celebrate Ochre, mark Clay, remember Stone, plan Brick. Home's Life Moment card keeps today's lights.
 */
fun momentAccent(tone: MomentTone, look: com.riyo.app.ui.theme.RiyoLook, dark: Boolean): Color = when (look) {
    com.riyo.app.ui.theme.RiyoLook.TODAY -> momentAccent(tone)
    com.riyo.app.ui.theme.RiyoLook.LOOK1 -> when (tone) {
        MomentTone.CELEBRATE -> com.riyo.app.ui.theme.Look1Earth.Ochre
        MomentTone.MARK -> com.riyo.app.ui.theme.Look1Earth.Clay
        MomentTone.REMEMBER -> com.riyo.app.ui.theme.Look1Earth.Stone
        MomentTone.PLAN -> com.riyo.app.ui.theme.Look1Earth.Brick
    }.of(dark)
}

/**
 * A soft bloom of the moment's light with a few motes rising through it. Ambient and slow; still when
 * the user removed animations.
 */
@Composable
fun MomentLight(tone: MomentTone, modifier: Modifier, seed: Long = 7L, dark: Boolean = false) {
    val still = reducedMotion()
    val t by if (still) androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0.3f) } else
        rememberInfiniteTransition(label = "moment").animateFloat(0f, 1f, infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val accent = momentAccent(tone)
    Canvas(modifier) {
        val c = Offset(size.width * 0.5f, size.height * 0.30f)
        val breathe = 1f + 0.06f * sin(t * 2f * PI.toFloat())
        val r = size.maxDimension * 0.55f * breathe
        drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = if (dark) 0.42f else 0.55f), accent.copy(alpha = 0.12f), Color.Transparent), center = c, radius = r),
            radius = r, center = c, blendMode = if (dark) BlendMode.Plus else BlendMode.SrcOver)
        // Motes: a remembrance has fewer and slower ones; nothing here ever "celebrates" a loss.
        val rnd = Random(seed)
        val n = if (tone == MomentTone.REMEMBER) 7 else 14
        repeat(n) { i ->
            val x = rnd.nextFloat() * size.width
            val speed = 0.4f + rnd.nextFloat() * 0.6f
            val y = size.height * (1f - ((t * speed + rnd.nextFloat()) % 1f))
            val a = (sin(((t * speed + i * 0.13f) % 1f) * PI.toFloat()) * 0.7f).coerceAtLeast(0f)
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = a), Color.Transparent), center = Offset(x, y), radius = 9f), radius = 9f, center = Offset(x, y))
            drawCircle(Color.White.copy(alpha = a * 0.8f), radius = 1.6f, center = Offset(x, y))
        }
    }
}

/**
 * Home's Life Moment: not a notification card, a moment. One at a time, under the sky, only for a
 * moment the user chose to remember, today or in the next few days. Shoulder-safe: the name the user
 * gave (or only the relationship, for someone discreet), the kind, when. Never an age, a note or a number.
 */
@Composable
fun LifeMomentCard(v: MomentView, onCall: () -> Unit, onMessage: () -> Unit, onPlan: () -> Unit, onLater: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val c = RiyoTheme.colors
    val accent = momentAccent(v.tone)
    val bg = if (c.isDark) listOf(Color(0xFF1A2430), Color(0xFF221E2E)) else when (v.tone) {
        MomentTone.REMEMBER -> listOf(Color(0xFFF2F4F8), Color(0xFFE6EBF4))
        MomentTone.MARK -> listOf(Color(0xFFFFF6F4), Color(0xFFFBE7EA))
        else -> listOf(Color(0xFFFFFBF5), Color(0xFFFBEBD5))
    }
    val ink = if (c.isDark) Color(0xFFFDF6EB) else Color(0xFF26201A)
    val muted = if (c.isDark) Color(0xFFD9D2C8) else Color(0xFF6B5742)
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brush.verticalGradient(bg)).clickable(onClick = onOpen)) {
        MomentLight(v.tone, Modifier.matchParentSize(), seed = v.moment.id, dark = c.isDark)
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (v.tone == MomentTone.REMEMBER) "☾" else "✦", color = accent, fontSize = 22.sp)
            Spacer(Modifier.height(6.dp))
            Text(v.kicker, style = MaterialTheme.typography.labelSmall, color = muted, letterSpacing = 2.2.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(v.title, style = MaterialTheme.typography.headlineMedium, color = ink, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() })
            Text("${v.what} · ${v.whenText}", style = MaterialTheme.typography.titleSmall, color = ink.copy(alpha = 0.85f), textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(v.prompt, style = MaterialTheme.typography.bodyMedium, color = muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(14.dp))
            // Session 24 (OnePlus): four pills don't fit one line; they flow to a second line instead of wrapping "Later".
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (v.person != null) MomentPill("Call", accent, ink, onCall)
                if (v.person != null && v.tone != MomentTone.REMEMBER) MomentPill("Message", accent, ink, onMessage)
                if (v.tone != MomentTone.REMEMBER) MomentPill("Plan", accent, ink, onPlan)
                MomentPill("Later", null, muted, onLater)
            }
        }
    }
}

@Composable
fun MomentPill(text: String, accent: Color?, ink: Color, onClick: () -> Unit) {
    Box(Modifier.clip(CircleShape)
        .background(accent?.copy(alpha = 0.22f) ?: Color.Transparent)
        .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1, softWrap = false)
    }
}
