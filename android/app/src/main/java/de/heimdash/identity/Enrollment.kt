package de.heimdash.identity

import kotlin.math.abs

/**
 * Sammelt beim Einlernen voneinander verschiedene Aufnahmen: erst frontal, dann leicht zur einen und zur anderen
 * Seite, zum Schluss wieder frontal. Fast gleiche Bilder hintereinander zählen nicht. Reine Logik ohne Android.
 */
class EnrollmentSession(
    val profileId: String,
    val target: Int = DefaultTarget,
    private val minSpacingMs: Long = 450,
    private val maxSimilarity: Float = 0.97f,
) {
    private val samples = ArrayList<FloatArray>(target)
    private var lastAt = Long.MIN_VALUE
    private var left = 0
    private var right = 0

    val count get() = samples.size
    val done get() = samples.size >= target

    /** Was gerade gebraucht wird. */
    val step: EnrollStep get() = when {
        done -> EnrollStep.Done
        samples.size < FrontalFirst -> EnrollStep.Frontal
        left < PerSide && right < PerSide -> EnrollStep.Side
        left < PerSide || right < PerSide -> EnrollStep.OtherSide
        else -> EnrollStep.Frontal
    }

    /**
     * Ein gutes, einzelnes Gesicht mit Kopfdrehung [yaw] in Grad. Übernimmt es, wenn es zum aktuellen Schritt passt
     * und sich von den bisherigen Aufnahmen unterscheidet. [embedding] wird kopiert. Mit [force] (Auslöser von Hand)
     * zählt jedes Gesicht als Aufnahme des aktuellen Schritts, nur fast gleiche Bilder nicht.
     */
    fun offer(embedding: FloatArray, yaw: Float, nowMs: Long, force: Boolean = false): Boolean {
        if (done) return false
        if (!force && lastAt != Long.MIN_VALUE && nowMs - lastAt < minSpacingMs) return false
        val current = step
        val fits = force || when (current) {
            EnrollStep.Frontal -> abs(yaw) <= FrontalYaw
            EnrollStep.Side, EnrollStep.OtherSide -> abs(yaw) in SideYaw && (if (yaw < 0) left < PerSide else right < PerSide)
            EnrollStep.Done -> false
        }
        if (!fits) return false
        val similar = if (force) ForcedMaxSimilarity else maxSimilarity
        if (samples.any { FaceVectors.cosine(it, embedding) > similar }) return false
        samples += embedding.copyOf()
        lastAt = nowMs
        if (current == EnrollStep.Side || current == EnrollStep.OtherSide) if (yaw < 0) left++ else right++
        return true
    }

    fun samples(): List<FloatArray> = samples.toList()

    companion object {
        const val DefaultTarget = 8
        private const val FrontalFirst = 3
        private const val PerSide = 2
        private const val FrontalYaw = 12f
        /** Beim Auslöser von Hand nur echte Doppel verwerfen. */
        private const val ForcedMaxSimilarity = 0.995f
        /** Beim Auslöser von Hand nur echte Doppel verwerfen. */
        private const val ForcedMaxSimilarity = 0.995f
        private val SideYaw = 8f..32f
    }
}

enum class EnrollStep(val hint: String) {
    Frontal("Schau gerade in die Kamera"),
    Side("Dreh den Kopf leicht zur Seite"),
    OtherSide("Jetzt leicht zur anderen Seite"),
    Done("Fertig"),
}
