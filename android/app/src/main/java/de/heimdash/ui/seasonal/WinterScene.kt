package de.heimdash.ui.seasonal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.heimdash.data.Seasonal
import de.heimdash.data.SeasonalOccasion
import de.heimdash.ui.faces.rememberNow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Wer ab und zu vorbeikommt. */
internal enum class VisitorKind { Sleigh, ShootingStar, SantaPeek, Gift, Snowman, Aurora, Gust, Penguin, Robin, ReindeerPeek, StarShower }

internal class Visitor(val kind: VisitorKind, val start: Float, val duration: Float, val dir: Float, val a: Float, val b: Float) {
    /** Fortschritt 0..1. */
    fun progress(t: Float) = ((t - start) / duration).coerceIn(0f, 1f)
}

/**
 * Schnee, Schneehaufen auf den Kacheln, Schneewehe unten, Funken und Besuch: reine Rechnung ohne Compose, damit sie
 * in jedem Bild ohne Neukomposition läuft. Längen in Pixeln; [dp] ist die Pixeldichte. Gezeichnet wird in
 * [drawWinterScene].
 */
internal class WinterScene(private val random: Random = Random.Default) {
    var width = 0f
    var height = 0f
    var dp = 1f

    /** Lage der Ebene im Fenster; die Kachel-Rechtecke kommen in Fensterkoordinaten. */
    var origin = Offset.Zero

    // Einstellungen für das nächste Bild.
    var snow = true
    var tiles = true
    var visitors = true
    var lockScreen = true

    /** An Heiligabend kommt öfter Besuch. */
    var christmasEve = false

    /** Brennende Adventskerzen (nur Sperrbildschirm); 0 = keine Kerzen. Sie stehen rechts unten in der Wehe. */
    var adventCandles = 0

    var time = 0f
        private set

    // --- Flocken -----------------------------------------------------------------------------------------------
    val flakeCount = 170
    val fx = FloatArray(flakeCount)
    val fy = FloatArray(flakeCount)
    /** 0 = weit hinten (klein, langsam, blass), 1 = ganz vorn. */
    val fDepth = FloatArray(flakeCount)
    /** Durchmesser in Pixeln. */
    val fSize = FloatArray(flakeCount)
    private val fSpeed = FloatArray(flakeCount)
    private val fPhase = FloatArray(flakeCount)
    private val fSway = FloatArray(flakeCount)
    private var seeded = false

    /** Seitenwind in Pixeln je Sekunde für die vorderste Ebene. */
    var wind = 0f
        private set

    // --- Schneewehe unten ---------------------------------------------------------------------------------------
    val driftBins = 96
    val drift = FloatArray(driftBins)
    private var driftSeeded = false

    // --- Schnee auf Kacheln -------------------------------------------------------------------------------------
    class Pile(var rect: Rect, var corner: Float, var heights: FloatArray, val binWidth: Float) {
        fun heightAt(x: Float): Float {
            val i = ((x - rect.left) / binWidth).toInt()
            return if (i in heights.indices) heights[i] else 0f
        }
    }

    val piles = HashMap<Any, Pile>()

    // --- Herabfallende Schneebrocken -----------------------------------------------------------------------------
    val chunkMax = 260
    val cx = FloatArray(chunkMax)
    val cy = FloatArray(chunkMax)
    private val cvx = FloatArray(chunkMax)
    private val cvy = FloatArray(chunkMax)
    val cr = FloatArray(chunkMax)
    val cLife = FloatArray(chunkMax)
    private var chunkNext = 0

    // --- Funken (Sternenstaub, Konfetti, Glitzern) ---------------------------------------------------------------
    val sparkMax = 360
    val sx = FloatArray(sparkMax)
    val sy = FloatArray(sparkMax)
    private val svx = FloatArray(sparkMax)
    private val svy = FloatArray(sparkMax)
    val sLife = FloatArray(sparkMax)
    val sMaxLife = FloatArray(sparkMax)
    val sSize = FloatArray(sparkMax)
    val sColor = arrayOfNulls<Color>(sparkMax)
    private val sGravity = FloatArray(sparkMax)
    private var sparkNext = 0

    // --- Besuch ------------------------------------------------------------------------------------------------
    var visitor: Visitor? = null
        private set
    private var nextVisitorAt = 7f
    private val bag = ArrayList<VisitorKind>()
    private var lastPokeSeen = 0L
    private var giftPopped = false
    private var gustShaken = false

    fun step(dtRaw: Float, demo: Boolean) {
        if (width <= 0f || height <= 0f) return
        val dt = dtRaw.coerceIn(0f, 0.05f)
        time += dt
        if (!seeded) seedFlakes()
        if (!driftSeeded) seedDrift()

        if (demo) startVisitor()
        stepVisitor(dt)
        wind = baseWind() + gustWind()
        if (snow) stepFlakes(dt)
        syncPiles(dt)
        stepChunks(dt)
        stepSparks(dt)
    }

    // ------------------------------------------------------------------------------------------------------------

    private fun seedFlakes() {
        seeded = true
        for (i in 0 until flakeCount) respawn(i, initial = true)
    }

    private fun respawn(i: Int, initial: Boolean = false) {
        // Mehr Flocken hinten als vorn: Das gibt Tiefe, ohne den Vordergrund zu überladen.
        val d = random.nextFloat().pow(1.6f)
        fDepth[i] = d
        val bokeh = d > 0.97f
        fSize[i] = dp * if (bokeh) 9f + random.nextFloat() * 6f else 1.4f + d * 4.2f + random.nextFloat() * 0.8f
        fSpeed[i] = dp * (16f + 62f * d) * (0.85f + random.nextFloat() * 0.3f)
        fPhase[i] = random.nextFloat() * 2f * PI.toFloat()
        fSway[i] = dp * (6f + 18f * random.nextFloat()) * (0.4f + d)
        fx[i] = -0.1f * width + random.nextFloat() * width * 1.2f
        fy[i] = if (initial) random.nextFloat() * height else -fSize[i] - random.nextFloat() * height * 0.15f
    }

    private fun baseWind(): Float =
        dp * (10f * sin(time * 0.11f) + 6f * sin(time * 0.37f + 1.3f) + 3f * sin(time * 0.9f + 0.4f))

    private fun gustWind(): Float {
        val v = visitor ?: return 0f
        if (v.kind != VisitorKind.Gust) return 0f
        val p = v.progress(time)
        return v.dir * dp * 220f * sin(p * PI.toFloat()).pow(2)
    }

    private var lastScroll = Float.NaN

    /**
     * Wischposition der Faces in Pixeln. Ändert sie sich, verschieben sich die Flocken gegen die Wischrichtung mit,
     * als lägen sie auf den Faces: vordere ganz, hintere bis zu 60 % weniger.
     */
    fun scrollTo(px: Float) {
        val prev = lastScroll
        lastScroll = px
        if (prev.isNaN() || lockScreen) return
        val delta = px - prev
        if (delta == 0f || abs(delta) > width) return
        for (i in 0 until flakeCount) fx[i] -= delta * (0.4f + 0.6f * fDepth[i])
    }

    private fun stepFlakes(dt: Float) {
        val surfaces = if (tiles && !lockScreen) piles.values else emptyList()
        val driftTop = height
        for (i in 0 until flakeCount) {
            val d = fDepth[i]
            val prevY = fy[i]
            fy[i] += fSpeed[i] * dt
            fx[i] += (wind * (0.3f + 0.7f * d) + sin(time * (0.6f + d) + fPhase[i]) * fSway[i]) * dt
            val x = fx[i]
            val y = fy[i]
            var landed = false
            // Nur Flocken aus der mittleren Ebene landen auf Kacheln; die hinteren fallen „dahinter“, die vordersten davor.
            if (d in 0.3f..0.9f && fSize[i] < dp * 8f) {
                for (pile in surfaces) {
                    val r = pile.rect
                    if (x < r.left || x > r.right) continue
                    val top = r.top - pile.heightAt(x)
                    if (prevY < top && y >= top) {
                        addToPile(pile, x, fSize[i])
                        landed = true
                        break
                    }
                }
            }
            if (!landed && d > 0.45f && fSize[i] < dp * 8f) {
                val bin = ((x / width) * driftBins).toInt()
                if (bin in 0 until driftBins && y >= driftTop - drift[bin]) {
                    addToDrift(bin, fSize[i])
                    landed = true
                }
            }
            if (landed || y > height + fSize[i] * 2f) respawn(i)
            else if (x < -0.15f * width) fx[i] += width * 1.3f
            else if (x > 1.15f * width) fx[i] -= width * 1.3f
        }
    }

    // --- Schneewehe -----------------------------------------------------------------------------------------------

    /**
     * Höchste Höhe der Wehe je Abschnitt: deutlich hügelig, aus drei überlagerten Wellen (große Hügel, mittlere
     * Buckel, kleine Dellen), zwischen 30 % und 120 % der Grundhöhe.
     */
    private fun driftMax(bin: Int): Float {
        val base = if (lockScreen) height * 0.045f else dp * 30f
        val u = bin.toFloat() / driftBins * 2f * PI.toFloat()
        val hills = 0.55f * sin(u * 2.3f + 0.6f) + 0.3f * sin(u * 5.7f + 2.1f) + 0.15f * sin(u * 13.1f + 4.4f)
        return base * (0.75f + 0.45f * hills)
    }

    private fun seedDrift() {
        driftSeeded = true
        for (i in 0 until driftBins) drift[i] = driftMax(i) * 0.85f
    }

    private fun addToDrift(bin: Int, size: Float) {
        val amount = size * 0.05f
        for (k in -3..3) {
            val j = bin + k
            if (j !in 0 until driftBins) continue
            val w = 1f - abs(k) / 4f
            drift[j] = min(driftMax(j), drift[j] + amount * w)
        }
    }

    // --- Kacheln ----------------------------------------------------------------------------------------------------

    private fun pileMax(pile: Pile, i: Int): Float {
        val x = (i + 0.5f) * pile.binWidth
        val w = pile.rect.width
        val edge = min(x, w - x)
        // An den runden Ecken läuft der Schnee aus; in der Mitte bis gut 1 cm hoch.
        val ramp = (edge / max(pile.corner * 0.9f, 1f)).coerceIn(0f, 1f)
        val smooth = ramp * ramp * (3f - 2f * ramp)
        val wave = 0.85f + 0.15f * sin(i * 0.45f + pile.rect.left * 0.01f)
        return min(dp * 12f, w * 0.07f) * (0.12f + 0.88f * smooth) * wave
    }

    private fun addToPile(pile: Pile, x: Float, size: Float) {
        val i = ((x - pile.rect.left) / pile.binWidth).toInt()
        val amount = size * 0.07f
        for (k in -3..3) {
            val j = i + k
            if (j !in pile.heights.indices) continue
            val w = when (abs(k)) { 0 -> 1f; 1 -> 0.7f; 2 -> 0.4f; else -> 0.15f }
            pile.heights[j] = min(pileMax(pile, j), pile.heights[j] + amount * w)
        }
    }

    /** Hält die Haufen bei den gemeldeten Kacheln; wer sich bewegt oder angetippt wird, verliert seinen Schnee. */
    private fun syncPiles(dt: Float) {
        val pokeAt = SnowSurfaces.pokeAt
        val poked = SnowSurfaces.pokeTime != lastPokeSeen
        lastPokeSeen = SnowSurfaces.pokeTime
        val seen = HashSet<Any>()
        if (tiles && !lockScreen) {
            for (s in SnowSurfaces.all.values) {
                val r = s.rect.translate(-origin.x, -origin.y)
                // Nur Kacheln, die ganz im Bild liegen; Nachbarseiten des Pagers zählen nicht.
                if (r.left < -1f || r.right > width + 1f || r.width < dp * 40f) continue
                seen += s.key
                val pile = piles[s.key]
                if (pile == null) {
                    val bw = dp * 3f
                    piles[s.key] = Pile(r, s.corner, FloatArray(max(1, (r.width / bw).toInt())), bw)
                    continue
                }
                val dx = r.left - pile.rect.left
                val dy = r.top - pile.rect.top
                val resized = abs(r.width - pile.rect.width) > 1.5f
                if (abs(dx) > 1.5f || abs(dy) > 1.5f || resized) {
                    shake(pile, dx / max(dt, 0.008f), dy / max(dt, 0.008f), puff = false)
                    if (resized) pile.heights = FloatArray(max(1, (r.width / pile.binWidth).toInt()))
                    pile.rect = r
                    pile.corner = s.corner
                }
                if (poked && pokeAt != null) {
                    val p = pokeAt - origin
                    if (p.x in r.left..r.right && p.y in (r.top - dp * 20f)..r.bottom) shake(pile, 0f, 0f, puff = true)
                }
            }
        }
        piles.keys.retainAll(seen)
    }

    private fun shake(pile: Pile, vx: Float, vy: Float, puff: Boolean) {
        val h = pile.heights
        var i = 0
        while (i < h.size) {
            val height = h[i]
            if (height > dp * 0.8f) {
                val x = pile.rect.left + (i + 0.5f) * pile.binWidth
                val y = pile.rect.top - height * 0.5f
                val spread = if (puff) dp * 140f else dp * 40f
                spawnChunk(
                    x, y,
                    vx.coerceIn(-dp * 1500f, dp * 1500f) * 0.5f + (random.nextFloat() - 0.5f) * spread,
                    vy.coerceIn(-dp * 1500f, dp * 1500f) * 0.5f - (if (puff) dp * 120f + random.nextFloat() * dp * 160f else random.nextFloat() * dp * 30f),
                    max(dp * 1.6f, height * (0.35f + random.nextFloat() * 0.3f)),
                )
                if (puff && random.nextFloat() < 0.4f) spawnSpark(x, y, (random.nextFloat() - 0.5f) * dp * 80f, -dp * 60f * random.nextFloat(), 0.8f, dp * 2f, Color.White, gravity = dp * 120f)
            }
            h[i] = 0f
            i++
        }
    }

    private fun spawnChunk(x: Float, y: Float, vx: Float, vy: Float, r: Float) {
        val k = chunkNext
        chunkNext = (chunkNext + 1) % chunkMax
        cx[k] = x; cy[k] = y; cvx[k] = vx; cvy[k] = vy; cr[k] = r; cLife[k] = 3f
    }

    private fun stepChunks(dt: Float) {
        val g = dp * 1100f
        for (k in 0 until chunkMax) {
            if (cLife[k] <= 0f) continue
            cvy[k] += g * dt
            cvx[k] *= (1f - 1.5f * dt)
            cx[k] += cvx[k] * dt
            cy[k] += cvy[k] * dt
            cLife[k] -= dt
            if (cy[k] > height + cr[k] * 2f) cLife[k] = 0f
        }
    }

    // --- Funken -------------------------------------------------------------------------------------------------

    fun spawnSpark(x: Float, y: Float, vx: Float, vy: Float, life: Float, size: Float, color: Color, gravity: Float = 0f) {
        val k = sparkNext
        sparkNext = (sparkNext + 1) % sparkMax
        sx[k] = x; sy[k] = y; svx[k] = vx; svy[k] = vy; sLife[k] = life; sMaxLife[k] = life; sSize[k] = size
        sColor[k] = color; sGravity[k] = gravity
    }

    private fun stepSparks(dt: Float) {
        for (k in 0 until sparkMax) {
            if (sLife[k] <= 0f) continue
            svy[k] += sGravity[k] * dt
            svx[k] *= (1f - 0.8f * dt)
            sx[k] += svx[k] * dt
            sy[k] += svy[k] * dt
            sLife[k] -= dt
        }
    }

    // --- Besuch -------------------------------------------------------------------------------------------------

    internal fun startVisitor(forced: VisitorKind? = null) {
        if (bag.isEmpty()) {
            bag += VisitorKind.entries.filter { lockScreen || it != VisitorKind.Aurora }
            bag.shuffle(random)
            // Der Schlitten ist das Highlight: Er kommt in jeder Runde zuerst.
            bag.remove(VisitorKind.Sleigh)
            bag.add(0, VisitorKind.Sleigh)
        }
        var kind = forced ?: bag.removeAt(0)
        if (!lockScreen && kind == VisitorKind.Aurora) kind = VisitorKind.ShootingStar
        var dir = if (random.nextBoolean()) 1f else -1f
        // Stehen die Adventskerzen rechts unten, schauen Weihnachtsmann, Schneemann und Rentier von links herein.
        if (adventCandles > 0) dir = when (kind) {
            VisitorKind.SantaPeek -> -1f
            VisitorKind.Snowman, VisitorKind.ReindeerPeek -> 1f
            else -> dir
        }
        val duration = when (kind) {
            VisitorKind.Sleigh -> 12f
            VisitorKind.ShootingStar -> 1.9f
            VisitorKind.SantaPeek -> 7.5f
            VisitorKind.Gift -> 12f
            VisitorKind.Snowman -> 8f
            VisitorKind.Aurora -> 18f
            VisitorKind.Gust -> 4.5f
            VisitorKind.Penguin -> 11f
            VisitorKind.Robin -> 15f
            VisitorKind.ReindeerPeek -> 8f
            VisitorKind.StarShower -> 9f
        }
        visitor = Visitor(kind, time, duration, dir, random.nextFloat(), random.nextFloat())
        giftPopped = false
        gustShaken = false
        // Sonst ruhig alle ein bis zwei Minuten; an Heiligabend etwa doppelt so oft.
        nextVisitorAt = time + duration + if (christmasEve) 18f + random.nextFloat() * 22f else 35f + random.nextFloat() * 45f
    }

    private fun stepVisitor(dt: Float) {
        val v = visitor
        if (v == null) {
            if (visitors && time >= nextVisitorAt) startVisitor()
            return
        }
        val p = v.progress(time)
        when (v.kind) {
            VisitorKind.Sleigh -> {
                // Sternenstaub hinter dem Schlitten.
                val pos = sleighPosition(v, time)
                val back = pos.x - v.dir * sleighScale() * 70f
                repeat(3) {
                    val gold = random.nextFloat() < 0.7f
                    spawnSpark(
                        back + (random.nextFloat() - 0.5f) * dp * 16f, pos.y + (random.nextFloat() - 0.3f) * dp * 14f,
                        -v.dir * dp * (10f + random.nextFloat() * 30f), dp * (6f + random.nextFloat() * 20f),
                        1.1f + random.nextFloat() * 1.1f, dp * (1.5f + random.nextFloat() * 2.2f),
                        if (gold) Color(0xFFFFD580) else Color.White, gravity = dp * 14f,
                    )
                }
            }
            VisitorKind.ShootingStar -> {
                val head = shootingStarHead(v, time)
                if (p in 0.05f..0.8f && random.nextFloat() < 0.7f) {
                    spawnSpark(head.x, head.y, (random.nextFloat() - 0.5f) * dp * 20f, dp * (10f + random.nextFloat() * 20f), 0.9f, dp * 1.6f, Color(0xFFDDEBFF), gravity = dp * 30f)
                }
            }
            VisitorKind.Gift -> if (p >= 0.86f && !giftPopped) {
                giftPopped = true
                val c = giftPosition(v, time)
                val colors = listOf(Color(0xFFFF5A5A), Color(0xFFFFD166), Color(0xFF4CD18A), Color(0xFF5AB0FF), Color.White, Color(0xFFFF8AD8))
                repeat(70) {
                    val a = random.nextFloat() * 2f * PI.toFloat()
                    val speed = dp * (80f + random.nextFloat() * 260f)
                    spawnSpark(
                        c.x, c.y, kotlin.math.cos(a) * speed, sin(a) * speed - dp * 140f, 1.4f + random.nextFloat(),
                        dp * (2f + random.nextFloat() * 2.5f), colors[random.nextInt(colors.size)], gravity = dp * 380f,
                    )
                }
            }
            VisitorKind.Gust -> if (p >= 0.3f && !gustShaken) {
                gustShaken = true
                // Der Windstoß weht von ein, zwei Kacheln den Schnee herunter.
                piles.values.shuffled(random).take(2).forEach { shake(it, v.dir * dp * 500f, -dp * 80f, puff = false) }
            }
            VisitorKind.Penguin -> if (p > penguinSlideStart && p < 0.97f && random.nextFloat() < 0.6f) {
                // Schneestaub hinter dem rutschenden Pinguin.
                val pos = penguinPosition(v, time)
                spawnSpark(
                    pos.x - v.dir * dp * 14f, pos.y - dp * 4f,
                    -v.dir * dp * (20f + random.nextFloat() * 60f), -dp * (30f + random.nextFloat() * 50f),
                    0.6f + random.nextFloat() * 0.4f, dp * (1.6f + random.nextFloat() * 1.6f), Color.White, gravity = dp * 260f,
                )
            }
            VisitorKind.StarShower -> if (p < 0.85f && random.nextFloat() < 0.22f) {
                // Goldener Glitzer rieselt langsam herab, wie nach einem Wunsch.
                val gold = random.nextFloat() < 0.75f
                spawnSpark(
                    width * (0.08f + random.nextFloat() * 0.84f), height * (0.02f + random.nextFloat() * 0.3f),
                    (random.nextFloat() - 0.5f) * dp * 14f, dp * (14f + random.nextFloat() * 18f),
                    2.6f + random.nextFloat() * 1.6f, dp * (2.2f + random.nextFloat() * 2.2f),
                    if (gold) Color(0xFFFFD580) else Color.White, gravity = dp * 4f,
                )
            }
            else -> Unit
        }
        if (time >= v.start + v.duration) visitor = null
    }

    // Geometrie der Besucher, gemeinsam für Rechnung und Zeichnung.

    fun sleighScale() = width * 0.36f / 330f

    fun sleighPosition(v: Visitor, t: Float): Offset {
        val p = v.progress(t)
        val span = width * 1.9f
        val x = if (v.dir > 0) -width * 0.45f + span * p else width * 1.45f - span * p
        val base = height * (0.3f + 0.14f * v.a)
        val y = base + sin(p * PI.toFloat() * 2f) * height * 0.035f - p * height * 0.1f
        return Offset(x, y)
    }

    fun shootingStarHead(v: Visitor, t: Float): Offset = starHead(v.a, v.b, v.dir, v.progress(t), 0.5f)

    /** Kopf einer Sternschnuppe bei Fortschritt [p]; [a], [b] wählen Start und Winkel, [length] in Bildbreiten. */
    fun starHead(a: Float, b: Float, dir: Float, p: Float, length: Float): Offset {
        val e = 1f - (1f - p.coerceIn(0f, 1f)).pow(2)
        val start = Offset(width * (0.1f + 0.5f * a), height * (0.05f + 0.15f * b))
        val angle = (18f + 16f * b) * PI.toFloat() / 180f
        val len = width * length
        val dx = kotlin.math.cos(angle) * len * dir
        return Offset(if (dir > 0) start.x + dx * e else (width - start.x) + dx * e, start.y + sin(angle) * len * e)
    }

    /** Ab hier rutscht der Pinguin auf dem Bauch; davor watschelt er herein. */
    val penguinSlideStart = 0.42f

    fun penguinScale() = height * 0.0013f

    /** Füße des Pinguins: watschelt vom Rand bis gut ein Viertel ins Bild, rutscht dann immer schneller hinaus. */
    fun penguinPosition(v: Visitor, t: Float): Offset {
        val p = v.progress(t)
        val edge = penguinScale() * 60f
        val walkEnd = width * 0.24f
        val u = if (p < penguinSlideStart) {
            -edge + (walkEnd + edge) * (p / penguinSlideStart)
        } else {
            val q = (p - penguinSlideStart) / (1f - penguinSlideStart)
            walkEnd + (width + edge * 2f - walkEnd) * (0.35f * q + 0.65f * q * q)
        }
        val x = if (v.dir > 0) u else width - u
        // Die Füße stecken ein wenig im Schnee (die Wehe liegt davor).
        return Offset(x, driftTopAt(x) + dp * 4f)
    }

    /** Wo das Rotkehlchen landet: links und in der Mitte, nicht bei den Adventskerzen. */
    fun robinPerch(v: Visitor): Offset {
        val x = width * (0.15f + 0.55f * v.a)
        return Offset(x, driftTopAt(x) + dp * 2f)
    }

    fun driftTopAt(x: Float): Float {
        val bin = ((x / width) * driftBins).toInt().coerceIn(0, driftBins - 1)
        return height - drift[bin]
    }

    fun giftPosition(v: Visitor, t: Float): Offset {
        val p = v.progress(t)
        val x0 = width * (0.2f + 0.6f * v.a)
        val landY = driftTopAt(x0) - dp * 14f
        val fall = (p / 0.7f).coerceIn(0f, 1f)
        val y = -height * 0.12f + (landY + height * 0.12f) * fall
        val sway = if (fall < 1f) sin(t * 1.7f) * dp * 34f * (1f - fall * 0.6f) else 0f
        return Offset(x0 + sway, y)
    }
}

/** Höchste Höhe der Schneewehe auf den Faces: Grundhöhe 30 dp, die Hügel reichen bis 120 % (siehe [WinterScene.driftMax]). */
val FaceSnowdriftHeight: Dp = 36.dp

/**
 * Unterer Abstand für Face-Inhalte, solange auf den Faces Schnee liegt (Weihnachten aktiv und Schnee an): Die Wehe
 * bleibt Dekoration, Uhrzeit, Datum und Kacheln rücken darüber. Sonst 0.
 */
@Composable
fun faceSnowInset(): Dp {
    val context = LocalContext.current
    remember(context) { Seasonal.load(context.applicationContext) }
    val settings = Seasonal.settings
    val now by rememberNow()
    return if (settings.snow && settings.active(SeasonalOccasion.Christmas, now.toLocalDate())) FaceSnowdriftHeight else 0.dp
}
