@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.wavecast

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import kotlin.math.*
import kotlin.random.Random
import kotlinx.coroutines.*

val wave = staticCompositionLocalOf<Wave> { error("Application missing") }

class Appearance(private val app: Wave) {
    var mode by mutableStateOf(app.prefs.getString("themeMode", "System") ?: "System")
        private set

    var accent by mutableIntStateOf(app.prefs.getInt("accent", 0).coerceIn(0, 4))
        private set

    var black by mutableStateOf(app.prefs.getBoolean("oled", false))
        private set

    fun chooseMode(value: String) {
        mode = value
        app.prefs.edit().putString("themeMode", value).apply()
    }

    fun chooseAccent(index: Int) {
        accent = index
        app.prefs.edit().putInt("accent", index).apply()
    }

    fun useBlack(value: Boolean) {
        black = value
        app.prefs.edit().putBoolean("oled", value).apply()
    }
}

val appearance = staticCompositionLocalOf<Appearance> { error("Missing appearance") }
val dark = compositionLocalOf { false }
val accentNames = listOf("Iris", "Ocean", "Jade", "Berry", "Ember")

private fun colors(vararg values: Long) = values.map { Color(it) }

private val lightAccents = colors(0xff5839c7, 0xff145d9f, 0xff006950, 0xffa32b69, 0xffa14117)
private val darkAccents = colors(0xffcbbaff, 0xff9accff, 0xff76e2bf, 0xffffaed4, 0xffffb38d)

fun accentPalette(night: Boolean) = if (night) darkAccents else lightAccents

fun waveScheme(night: Boolean, prefs: Appearance): ColorScheme {
    val primary = accentPalette(night)[prefs.accent]
    val surface =
        if (night && prefs.black) Color.Black
        else
            lerp(
                if (night) Color(0xff111015) else Color.White,
                primary,
                if (night) .026f else .037f,
            )
    val text = if (night) Color(0xfff5f1fa) else Color(0xff201d29)
    val base = if (night) darkColorScheme() else lightColorScheme()
    val tile =
        lerp(if (night) Color(0xff1a1921) else Color.White, primary, if (night) .095f else .087f)
    val container =
        lerp(if (night) Color(0xff16151c) else Color.White, primary, if (night) .24f else .166f)
    return base.copy(
        primary = primary,
        onPrimary = if (night) Color(0xff16141e) else Color.White,
        primaryContainer = container,
        onPrimaryContainer = text,
        background = surface,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceContainer = tile,
        surfaceContainerHigh = tile,
        surfaceTint = primary,
        secondaryContainer = container,
        onSecondaryContainer = text,
    )
}

val ink
    @Composable get() = MaterialTheme.colorScheme.onSurface
val purple
    @Composable get() = MaterialTheme.colorScheme.primary
val onAccent
    @Composable get() = MaterialTheme.colorScheme.onPrimary
val lavender
    @Composable get() = MaterialTheme.colorScheme.primaryContainer
val paper
    @Composable get() = MaterialTheme.colorScheme.surface
val surfaceTile
    @Composable get() = MaterialTheme.colorScheme.surfaceContainer
val muted
    @Composable get() = if (dark.current) Color(0xffc3becd) else Color(0xff5d5966)
private val dayTones =
    colors(0xffe5ddff, 0xffd6edff, 0xffffdfd8, 0xffc9f2e1, 0xffffe9b2, 0xffffdcea)
private val nightTones =
    colors(0xff302941, 0xff1d3246, 0xff432925, 0xff15392f, 0xff39311c, 0xff412532)
private val dayInks = colors(0xff583cba, 0xff285d91, 0xffac422a, 0xff1e6952, 0xff835700, 0xff9e355c)
private val nightInks =
    colors(0xffc8b9ff, 0xffa1d4ff, 0xffffb5a6, 0xff8ae5c4, 0xffffd579, 0xffffb4ce)
val tones
    @Composable get() = if (dark.current) nightTones else dayTones
val accents
    @Composable get() = if (dark.current) nightInks else dayInks
val I = Icons.Rounded
val A = Icons.AutoMirrored.Rounded
val pill = RoundedCornerShape(50)

fun rnd(r: Int) = RoundedCornerShape(r.dp)

fun joined(side: Int, outer: Int = 36, inner: Int = 7) =
    RoundedCornerShape(
        (if (side == -1) outer else inner).dp,
        (if (side == 1) outer else inner).dp,
        (if (side == 1) outer else inner).dp,
        (if (side == -1) outer else inner).dp,
    )

fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60)
    else "%d:%02d".format(s / 60, s % 60)
}

fun length(ms: Long) =
    when {
        ms <= 0 -> ""
        ms < 60000 -> "${ms/1000} sec"
        ms < 3600000 -> "${ms/60000} min"
        else -> "${ms/3600000} hr ${ms/60000%60} min"
    }

@Composable
fun Label(
    s: String,
    size: Int = 15,
    bold: Boolean = false,
    color: Color = ink,
    mod: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE,
    center: Boolean = false,
) {
    Text(
        s,
        mod,
        color = color,
        fontSize = size.sp,
        lineHeight = (size * 1.21).sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        letterSpacing =
            when {
                size > 24 -> (-1).sp
                size > 17 -> (-0.45).sp
                else -> 0.sp
            },
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
    )
}

@Composable
fun Round(
    icon: ImageVector,
    desc: String,
    bg: Color = lavender,
    fg: Color = ink,
    size: Int = 44,
    shape: Shape = pill,
    iconSize: Int = 23,
    action: () -> Unit,
) {
    Box(Modifier.size(size.dp).bounce(bg, shape, action), contentAlignment = Alignment.Center) {
        Icon(icon, desc, Modifier.size(iconSize.dp), tint = if (bg == purple) onAccent else fg)
    }
}

@Composable
fun Chip(
    title: String,
    icon: ImageVector? = null,
    bg: Color = lavender,
    fg: Color = ink,
    mod: Modifier = Modifier,
    shape: Shape = pill,
    action: () -> Unit,
) {
    Row(
        mod.heightIn(min = 42.dp)
            .bounce(bg, shape, action)
            .padding(horizontal = 15.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        val content = if (bg == purple) onAccent else fg
        if (icon != null) Icon(icon, null, Modifier.size(19.dp), tint = content)
        Label(title, 14, true, content, lines = 1)
    }
}

@Composable fun Gap(n: Int) = Spacer(Modifier.height(n.dp))

@Composable
fun Heading(title: String, action: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(title, 23, true, mod = Modifier.weight(1f))
        if (action != null)
            Round(
                A.ArrowForward,
                "More " + title,
                surfaceTile,
                size = 34,
                iconSize = 19,
                action = action,
            )
    }
}

fun flower(n: Int = 10, amplitude: Float = .08f) = GenericShape { size, _ ->
    for (i in 0..360) {
        val a = i * PI / 180
        val r = (1 - amplitude + cos(n * a) * amplitude) / 2
        val x = size.width * (.5 + r * cos(a)).toFloat()
        val y = size.height * (.5 + r * sin(a)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

@Composable
fun Logo(mod: Modifier = Modifier, bg: Color = purple) {
    Box(mod.clip(flower(9, .065f)).background(bg), contentAlignment = Alignment.Center) {
        val glyph = onAccent
        Canvas(Modifier.fillMaxSize(.5f)) {
            listOf(.28f, .66f, .44f, .87f, .29f).forEachIndexed { i, h ->
                drawLine(
                    glyph,
                    Offset(size.width * i / 4, size.height * (1 - h) / 2),
                    Offset(size.width * i / 4, size.height * (1 + h) / 2),
                    size.width * .14f,
                    StrokeCap.Round,
                )
            }
        }
    }
}

// The artwork is drawn at the current resolution, including in the mini player.
@Composable
fun Sunset(mod: Modifier) {
    Canvas(mod) {
        val w = size.width
        val h = size.height
        fun pt(x: Float, y: Float) = Offset(w * x, h * y)
        fun polygon(c: Long, vararg points: Pair<Float, Float>) {
            val path = Path()
            points.forEachIndexed { i, (x, y) ->
                if (i == 0) path.moveTo(x * w, y * h) else path.lineTo(x * w, y * h)
            }
            path.close()
            drawPath(path, Color(c))
        }
        drawRect(
            Brush.verticalGradient(
                listOf(Color(0xff352774), Color(0xff9b5ec3), Color(0xffff9079), Color(0xffffb169))
            )
        )
        val rng = Random(38)
        repeat(65) {
            val x = rng.nextFloat()
            val y = rng.nextFloat() * .52f
            drawCircle(
                Color.White.copy(alpha = rng.nextFloat() * .72f),
                w * (.0006f + rng.nextFloat() * .0025f),
                pt(x, y),
            )
        }
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xffffcc83), Color.Transparent),
                pt(.54f, .555f),
                w * .43f,
            ),
            w * .43f,
            pt(.54f, .555f),
        )
        drawCircle(Color(0xffffe198), w * .194f, pt(.54f, .555f))
        for (j in 0..2) {
            val base = .59f + j * .06f
            val path = Path().apply { moveTo(0f, h) }
            for (i in 0..160) {
                val x = i / 160f
                val y =
                    base +
                        .053f * sin(x * 8 + j * 2) +
                        .025f * sin(x * 18 + j * 7) +
                        .018f * cos(x * 28 + j) +
                        rng.nextFloat() * .012f
                path.lineTo(x * w, y * h)
            }
            path.lineTo(w, h)
            path.close()
            drawPath(path, Color(listOf(0xffbc5276, 0xff813e79, 0xff512b68)[j]))
        }
        drawRect(
            Brush.verticalGradient(listOf(Color(0xffed8090), Color(0xff312357)), h * .69f, h),
            pt(0f, .69f),
            Size(w, h * .31f),
        )
        repeat(130) {
            val y = rng.nextFloat() * .29f + .69f
            val x = rng.nextFloat()
            drawLine(
                if (abs(x - .54) < .12) Color(0xffffce8e) else Color(0xff633d86).copy(.6f),
                pt(x, y),
                pt(x + rng.nextFloat() * .14f, y),
                w * .003f,
            )
        }
        polygon(
            0xff211738,
            0f to .68f,
            .14f to .73f,
            .26f to .82f,
            .47f to .9f,
            .64f to .91f,
            .89f to .81f,
            1f to .77f,
            1f to 1f,
            0f to 1f,
        )
        repeat(65) {
            val x = rng.nextFloat()
            val d = abs(x - .56f)
            if (d > .2) {
                val y = 1.08f - d * .67f
                val height = (rng.nextFloat() * .48f + .14f) * d
                for (k in 0..3) {
                    val b = y - k * .19f * height
                    val a = height * (.18f - .025f * k)
                    polygon(0xff211738, (x - a) to b, x to (b - height * .45f), (x + a) to b)
                }
            }
        }
        repeat(5) {
            val x = .68f + it * .043f
            val y = .36f + sin(it * 3.92f) * .04f
            val path =
                Path().apply {
                    moveTo(w * (x - .017f), h * (y - .01f))
                    quadraticTo(w * x, h * (y - .01f), w * x, h * y)
                    quadraticTo(w * x, h * (y - .01f), w * (x + .017f), h * (y - .016f))
                }
            drawPath(
                path,
                Color(0xff321e47),
                style = androidx.compose.ui.graphics.drawscope.Stroke(w * .003f),
            )
        }
    }
}

@Composable
fun Cover(url: String, mod: Modifier, round: Int = 16, onColor: ((Color) -> Unit)? = null) {
    Box(mod.clip(rnd(round)).background(lavender), contentAlignment = Alignment.Center) {
        if (url == "original") Sunset(Modifier.fillMaxSize())
        else {
            Icon(I.Podcasts, null, Modifier.fillMaxSize(.4f), tint = purple)
            if (url.isNotBlank())
                AsyncImage(
                    model =
                        coil.request.ImageRequest.Builder(LocalContext.current)
                            .data(url)
                            .allowHardware(false)
                            .build(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onSuccess = { result ->
                        if (onColor != null) {
                            val b =
                                (result.result.drawable
                                        as? android.graphics.drawable.BitmapDrawable)
                                    ?.bitmap
                            if (b != null) {
                                val sample =
                                    (1..8).flatMap { x ->
                                        (1..8).map { y ->
                                            Color(b.getPixel(x * b.width / 10, y * b.height / 10))
                                        }
                                    }
                                val vivid =
                                    sample.maxBy {
                                        maxOf(it.red, it.green, it.blue) -
                                            minOf(it.red, it.green, it.blue)
                                    }
                                onColor(lerp(vivid, Color(0xff110e1c), .61f))
                            }
                        }
                    },
                )
        }
    }
}

@Composable
fun Empty(icon: ImageVector, title: String, hint: String) {
    Column(
        Modifier.fillMaxWidth().padding(26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(90.dp).clip(flower()).background(lavender),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(40.dp), tint = purple)
        }
        Label(title, 21, true, center = true)
        Label(hint, 15, color = muted, center = true)
    }
}

fun Modifier.bounce(fill: Color? = null, form: Shape = pill, action: () -> Unit): Modifier =
    composed {
        val source = remember { MutableInteractionSource() }
        val down by source.collectIsPressedAsState()
        val enabled = wave.current.motion
        val scale by
            animateFloatAsState(
                if (down && enabled) .89f else 1f,
                if (!enabled) snap() else if (down) tween(60) else spring(.42f, 680f),
                label = "Button press",
            )
        graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (fill != null) Modifier.clip(form).background(fill) else Modifier)
            .clickable(
                interactionSource = source,
                indication = LocalIndication.current,
                onClick = action,
            )
    }
