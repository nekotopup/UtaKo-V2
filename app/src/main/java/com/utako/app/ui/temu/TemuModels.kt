package com.utako.app.ui.temu

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utako.app.R
import com.utako.app.temu.TasteSnapshot
import com.utako.app.temu.TemuMember
import com.utako.app.temu.TemuRoom
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A member as the screens see it (Auvalys TemuMemberInfo shape). */
data class TemuMemberInfo(
    val id: String,
    val name: String = "",
    val joinedAt: Long = 0L,
    val tasteAt: Long? = null,
    val avatar: String? = null,
)

/** A Titik Temu as the screens see it (Auvalys TemuInfo shape, mapped from UtaKo's TemuRoom). */
data class TemuInfo(
    val id: String,
    val code: String = "",
    val createdAt: Long = 0L,
    val createdBy: String = "",
    val members: List<TemuMemberInfo> = emptyList(),
) {
    /** Members in join order (the creator first), the same order on every phone. */
    val ordered: List<TemuMemberInfo> get() = members.sortedWith(compareBy<TemuMemberInfo>({ it.joinedAt }, { it.id }))
}

/** `TemuFull`: the Titik Temu and the snapshots of the members that uploaded one. */
class TemuFull(val info: TemuInfo, val tastes: Map<String, TasteSnapshot>) {
    /** The engine's members (taste null = not arrived yet), in join order. */
    fun members(): List<TemuMember> = info.ordered.map { TemuMember(it.id, it.name, tastes[it.id]) }
}

/** The answer of the invite lookup (the join confirm sheet). */
data class TemuInvite(val temuId: String, val inviter: String = "", val members: Int = 0, val full: Boolean = false)

/** What the list cards need of a Titik Temu that was fully read once: its match and the key it was computed for. */
data class TemuSummary(val key: String, val match: Int? = null)

fun TemuRoom.toTemuInfo(): TemuInfo =
    TemuInfo(
        id = id,
        code = code,
        createdAt = createdAt,
        createdBy = owner,
        members = ordered.map { m ->
            TemuMemberInfo(
                id = m.id,
                name = m.name.trim().take(60).ifBlank { "?" },
                joinedAt = m.joinedAt,
                tasteAt = m.tasteAt ?: tasteOf(m.id)?.at?.takeIf { it > 0 },
                avatar = m.avatar,
            )
        },
    )

fun TemuRoom.toTemuFull(): TemuFull {
    val info = toTemuInfo()
    val tastes = LinkedHashMap<String, TasteSnapshot>()
    for (m in info.members) tasteOf(m.id)?.let { tastes[m.id] = it }
    return TemuFull(info, tastes)
}

/** Members and their taste times: when this changes, the match on the list card is out of date. */
fun tasteKey(info: TemuInfo): String = info.members.sortedBy { it.id }.joinToString(";") { "${it.id}:${it.tasteAt ?: 0}" }

/** Invite codes and links: 8 characters, matched without case, spaces and dashes ignored. */
object TemuCodes {
    const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    const val LENGTH = 8
    private const val APP_PREFIX = "utako://temu/"
    private const val WEB_PREFIX = "https://utako.app/t/"

    fun normalize(raw: String?): String? {
        if (raw == null || raw.length > 64) return null
        val sb = StringBuilder(LENGTH)
        for (ch in raw) {
            if (ch.isWhitespace() || ch == '-' || ch == '\u2010' || ch == '\u2011' || ch == '\u2013' || ch == '\u2014') continue
            val up = ch.toString().uppercase(Locale.ROOT)
            if (up.length != 1 || up[0] !in ALPHABET) return null
            sb.append(up[0])
            if (sb.length > LENGTH) return null
        }
        return sb.toString().takeIf { it.length == LENGTH }
    }

    /** The invite link of [code]. UtaKo's web app has no /t/ page yet; the code is also always shown in the sheet. */
    fun link(code: String): String = WEB_PREFIX + code

    /** The code of an invite link (utako://temu or https://utako.app/t/), or null. */
    fun fromLink(raw: String?): String? {
        val text = raw?.trim() ?: return null
        if (text.length > 512) return null
        val prefixes = listOf(WEB_PREFIX, "http://utako.app/t/", "utako.app/t/", APP_PREFIX, "auvalys://temu/")
        val prefix = prefixes.firstOrNull { text.regionMatches(0, it, 0, it.length, ignoreCase = true) } ?: return null
        val rest = text.substring(prefix.length)
        val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' || it.isWhitespace() }
        return normalize(if (end >= 0) rest.substring(0, end) else rest)
    }

    /** A code typed, pasted or scanned: an invite link or the bare code. */
    fun parse(raw: String?): String? = fromLink(raw) ?: normalize(raw)

    /** The code as it is shown in big letters: "K7P2 QX9M". */
    fun pretty(code: String): String = if (code.length == LENGTH) code.substring(0, 4) + " " + code.substring(4) else code
}

/** Member names as one line: "Rizal", "Rizal dan Dapz", "Rizal, Dapz, +2". Pure. */
object TemuNames {
    fun join(names: List<String>, two: (String, String) -> String, more: (String, String, Int) -> String): String =
        when (names.size) {
            0 -> ""
            1 -> names[0]
            2 -> two(names[0], names[1])
            else -> more(names[0], names[1], names.size - 2)
        }

    /** The first letter of a name for its circle ("dapz" -> "D"); "?" for a name without one. */
    fun initial(name: String): String {
        val t = name.trim()
        var i = 0
        while (i < t.length) {
            val cp = t.codePointAt(i)
            if (Character.isLetterOrDigit(cp)) return String(Character.toChars(cp)).uppercase(Locale.ROOT)
            i += Character.charCount(cp)
        }
        return "?"
    }
}

/** Readable name validation for the "Change name" dialog (Auvalys SocialAccount.cleanName). */
object TemuAccount {
    const val NAME_MAX = 30

    private fun isBidi(cp: Int): Boolean = cp == 0x061C || cp == 0x200E || cp == 0x200F || cp in 0x202A..0x202E || cp in 0x2066..0x2069

    fun cleanName(raw: String?): String? {
        val t = raw?.trim().orEmpty()
        if (t.isEmpty()) return null
        if (t.codePointCount(0, t.length) > NAME_MAX) return null
        var visible = false
        var i = 0
        while (i < t.length) {
            val cp = t.codePointAt(i)
            val type = Character.getType(cp)
            if (type == Character.CONTROL.toInt() || isBidi(cp)) return null
            if (type != Character.FORMAT.toInt() && !Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) visible = true
            i += Character.charCount(cp)
        }
        return t.takeIf { visible }
    }
}

/** The look of Titik Temu: a flat colour per member by join order, the meeting cover, member stack and dots. */
object TemuLook {
    val palette: List<Color> =
        listOf(
            Color(0xFF4C7DFF), // blue
            Color(0xFFFF8A3D), // orange
            Color(0xFF26A69A), // teal
            Color(0xFF9C6ADE), // violet
            Color(0xFFE5534B), // red
            Color(0xFFE8B931), // yellow
            Color(0xFF3AA8DD), // sky
            Color(0xFFA8794F), // brown
            Color(0xFF5C6BC0), // indigo
            Color(0xFF8FA33A), // olive
        )

    fun colorAt(index: Int): Color = palette[((index % palette.size) + palette.size) % palette.size]

    /** Member id -> colour, by join order. */
    fun colors(info: TemuInfo): Map<String, Color> = info.ordered.mapIndexed { i, m -> m.id to colorAt(i) }.toMap()

    /** Dark or white text on a member colour. */
    fun ink(c: Color): Color = if (0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue > 0.62f) Color(0xFF15171C) else Color.White

    /** The feature's icon: two circles meeting in one point (24 x 24 grid, the app's 1.9 stroke). */
    val Icon: ImageVector by lazy {
        ImageVector.Builder("temu_meet", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 12f)
                arcToRelative(3.2f, 3.2f, 0f, true, true, 6.4f, 0f)
                arcToRelative(3.2f, 3.2f, 0f, true, true, -6.4f, 0f)
                moveTo(13.6f, 12f)
                arcToRelative(3.2f, 3.2f, 0f, true, true, 6.4f, 0f)
                arcToRelative(3.2f, 3.2f, 0f, true, true, -6.4f, 0f)
                moveTo(10.4f, 12f)
                horizontalLineTo(11.2f)
                moveTo(12.8f, 12f)
                horizontalLineTo(13.6f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 10.9f)
                arcToRelative(1.1f, 1.1f, 0f, true, true, 0f, 2.2f)
                arcToRelative(1.1f, 1.1f, 0f, true, true, 0f, -2.2f)
                close()
            }
        }.build()
    }
}

/** A member's circle: the first letter on the member's colour, or the profile photo inside a thin colour ring. */
@Composable
fun MemberDisc(name: String, color: Color, size: Dp, modifier: Modifier = Modifier, ring: Color? = null, avatar: String? = null) {
    val photo = remember(avatar) { Avatars.clean(avatar) }
    val letter = remember(name) { TemuNames.initial(name) }
    val fontScale = LocalDensity.current.fontScale
    Box(
        modifier
            .size(size)
            .then(if (ring != null) Modifier.background(ring, CircleShape).padding(2.dp) else Modifier)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            val extra = if (ring != null) 4.dp else 0.dp
            val ringW = photoRing(size)
            UserAvatar(name, photo, (size - extra - ringW * 2).coerceAtLeast(8.dp), color = color)
        } else {
            Text(
                letter,
                style = TextStyle(fontSize = (size.value * 0.42f / fontScale).sp, lineHeight = (size.value * 0.5f / fontScale).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                color = TemuLook.ink(color),
                maxLines = 1,
            )
        }
    }
}

/** The width of the member-colour ring around a photo: thin, a little wider on big circles. */
private fun photoRing(size: Dp): Dp = (size * 0.05f).coerceIn(1.5.dp, 3.5.dp)

/** Up to four member circles overlapping, then "+N" (the list cards). */
@Composable
fun MemberStack(info: TemuInfo, size: Dp = 34.dp) {
    val members = info.ordered
    val colors = remember(info) { TemuLook.colors(info) }
    val shown = members.take(4)
    val page = Au.colors.surface
    val step = size * 0.62f
    Box(Modifier.size(width = step * (shown.size - 1).coerceAtLeast(0) + size + (if (members.size > 4) step else 0.dp), height = size)) {
        shown.forEachIndexed { i, m ->
            MemberDisc(m.name, colors[m.id] ?: TemuLook.colorAt(i), size, Modifier.offset(x = step * i), ring = page, avatar = m.avatar)
        }
        if (members.size > 4) {
            Box(
                Modifier.offset(x = step * shown.size).size(size).background(page, CircleShape).padding(2.dp).clip(CircleShape).background(Au.colors.surfaceHigher),
                contentAlignment = Alignment.Center,
            ) {
                Text("+${members.size - 4}", style = Au.type.caption.copy(fontWeight = FontWeight.SemiBold), color = Au.colors.text, maxLines = 1)
            }
        }
    }
}

/** The small coloured dots of the members a song comes from (song rows). */
@Composable
fun MemberDots(ids: List<String>, colors: Map<String, Color>) {
    if (ids.isEmpty()) return
    Row(Modifier.padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        ids.take(6).forEachIndexed { i, id ->
            Box(Modifier.padding(start = if (i == 0) 0.dp else 3.dp).size(8.dp).clip(CircleShape).background(colors[id] ?: Au.colors.faint))
        }
    }
}

/** Where the cover's circles sit for [n] members on a [width] x [height] cover (px or dp alike). */
private class CoverSpots(val center: Offset, val ring: Float, val r: Float, val spots: List<Offset>)

private fun coverSpots(n: Int, width: Float, height: Float): CoverSpots {
    val w = minOf(width, height)
    val center = Offset(width / 2f, height / 2f)
    val r = when {
        n <= 2 -> w * 0.16f
        n <= 4 -> w * 0.135f
        n <= 6 -> w * 0.115f
        else -> w * 0.095f
    }
    val ring = if (n <= 2) w * 0.28f else w * 0.33f
    val spots =
        if (n <= 1) {
            listOf(Offset(center.x - ring, center.y))
        } else {
            List(n) { i ->
                val a = if (n == 2) PI * i else -PI / 2 + 2 * PI * i / n
                Offset(center.x + (ring * cos(a)).toFloat(), center.y + (ring * sin(a)).toFloat())
            }
        }
    return CoverSpots(center, ring, r, spots)
}

/**
 * The generated cover: the members' circles on a ring around one point, each joined to it by a line. One member: the
 * circle and an empty dashed place beside it (waiting for a friend). Flat, on the theme's raised surface.
 */
@Composable
fun TemuCover(info: TemuInfo, modifier: Modifier = Modifier, corner: Dp = 24.dp) {
    val c = Au.colors
    val members = info.ordered
    val colors = remember(info) { TemuLook.colors(info) }
    val photos = remember(info) { members.mapIndexedNotNull { i, m -> Avatars.clean(m.avatar)?.let { i to it } } }
    val measurer = rememberTextMeasurer(cacheSize = 12)
    val bg = c.surfaceHigh
    val line = c.text.copy(alpha = 0.28f)
    val point = c.text
    val density = LocalDensity.current.density
    val fontScale = LocalDensity.current.fontScale
    Box(modifier.clip(RoundedCornerShape(corner)).background(bg)) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.minDimension
            val n = members.size
            val geo = coverSpots(n, size.width, size.height)
            val center = geo.center
            val r = geo.r
            val ring = geo.ring
            val spots = geo.spots
            val stroke = w * 0.012f
            if (n <= 1) {
                val other = Offset(center.x + ring, center.y)
                drawLine(line, spots[0], center, strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(line, center, other, strokeWidth = stroke, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(stroke * 2.5f, stroke * 2.5f)))
                drawCircle(line, r, other, style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(stroke * 2.5f, stroke * 2.5f))))
            } else {
                for (s in spots) drawLine(line, s, center, strokeWidth = stroke, cap = StrokeCap.Round)
            }
            drawCircle(bg, w * 0.04f, center)
            drawCircle(point, w * 0.028f, center)
            val fontPx = r * 0.95f
            members.forEachIndexed { i, m ->
                val s = spots.getOrNull(i) ?: return@forEachIndexed
                val col = colors[m.id] ?: TemuLook.colorAt(i)
                drawCircle(bg, r + stroke * 1.5f, s)
                drawCircle(col, r, s)
                val text = TemuNames.initial(m.name)
                val layout = measurer.measure(text, TextStyle(fontSize = (fontPx / (density * fontScale)).sp, fontWeight = FontWeight.Bold, color = TemuLook.ink(col)))
                drawText(layout, topLeft = Offset(s.x - layout.size.width / 2f, s.y - layout.size.height / 2f))
            }
        }
        if (photos.isNotEmpty()) {
            BoxWithConstraints(Modifier.matchParentSize()) {
                val geo = coverSpots(members.size, maxWidth.value, maxHeight.value)
                for ((i, url) in photos) {
                    val s = geo.spots.getOrNull(i) ?: continue
                    val m = members[i]
                    MemberDisc(m.name, colors[m.id] ?: TemuLook.colorAt(i), (geo.r * 2f).dp, Modifier.offset(x = (s.x - geo.r).dp, y = (s.y - geo.r).dp), avatar = url)
                }
            }
        }
    }
}

@Suppress("unused")
private fun temuStringsGuard() = R.string.temu_title
