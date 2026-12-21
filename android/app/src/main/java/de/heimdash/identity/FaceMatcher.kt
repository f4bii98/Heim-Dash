package de.heimdash.identity

import de.heimdash.tr
import androidx.annotation.StringRes
import de.heimdash.R
import kotlin.math.sqrt

/** Gemittelter, normierter Merkmalsvektor eines Profils aus [samples] Aufnahmen. */
class FaceTemplate(val profileId: String, val vector: FloatArray, val samples: Int)

/** Ergebnis eines Vergleichs: [profileId] ist `null`, wenn das Gesicht zu keinem Profil sicher genug passt. */
data class FaceMatch(val profileId: String?, val score: Float, val secondScore: Float)

/** Rechnen mit Merkmalsvektoren. Alles in place oder auf vorhandenen Arrays, damit pro Bild nichts angelegt wird. */
object FaceVectors {
    fun normalize(v: FloatArray): FloatArray {
        var sum = 0f
        for (x in v) sum += x * x
        val norm = sqrt(sum)
        if (norm > 1e-6f) for (i in v.indices) v[i] /= norm
        return v
    }

    /** Kosinus-Ähnlichkeit −1..1; bei normierten Vektoren genügt das Skalarprodukt, gerechnet wird trotzdem sauber. */
    fun cosine(a: FloatArray, b: FloatArray): Float {
        require(a.size == b.size) { "Vektoren unterschiedlich lang" }
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        val denom = sqrt(na) * sqrt(nb)
        return if (denom < 1e-6f) 0f else dot / denom
    }

    /** Mittelwert der einzeln normierten Aufnahmen, wieder normiert. */
    fun mean(vectors: List<FloatArray>): FloatArray {
        require(vectors.isNotEmpty())
        val out = FloatArray(vectors.first().size)
        for (v in vectors) {
            val n = normalize(v.copyOf())
            for (i in out.indices) out[i] += n[i]
        }
        return normalize(out)
    }
}

/**
 * Vergleicht ein Gesicht mit den Vorlagen aller Profile. Zugeordnet wird nur, wenn die beste Ähnlichkeit über
 * [threshold] liegt und mindestens [margin] Abstand zum zweitbesten Profil hat; sonst bleibt die Person unbekannt,
 * auch wenn ein Profil mathematisch am ähnlichsten ist.
 */
class FaceMatcher(val threshold: Float, val margin: Float = DefaultMargin) {
    fun match(embedding: FloatArray, templates: List<FaceTemplate>): FaceMatch {
        var best: FaceTemplate? = null
        var bestScore = -1f
        var second = -1f
        for (t in templates) {
            if (t.vector.size != embedding.size) continue
            val s = FaceVectors.cosine(embedding, t.vector)
            if (s > bestScore) {
                second = bestScore
                bestScore = s
                best = t
            } else if (s > second) {
                second = s
            }
        }
        val sure = best != null && bestScore >= threshold && bestScore - second.coerceAtLeast(0f) >= margin
        return FaceMatch(if (sure) best!!.profileId else null, bestScore, second)
    }

    companion object {
        const val DefaultMargin = 0.06f
    }
}

/**
 * Wie streng verglichen wird. Startwerte für SFace (OpenCV empfiehlt 0,363 als Kosinus-Schwelle auf LFW); am Gerät mit
 * echten Annäherungen nachzustellen.
 */
enum class FaceStrictness(@StringRes val labelRes: Int, val threshold: Float) {
    Lenient(R.string.acc_lenient, 0.36f),
    Normal(R.string.acc_normal, 0.42f),
    Strict(R.string.acc_strict, 0.50f),;

    val label: String get() = tr(labelRes)

}
