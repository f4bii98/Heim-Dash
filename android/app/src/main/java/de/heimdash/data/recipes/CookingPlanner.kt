package de.heimdash.data.recipes

/** Ein Schritt im Zeitplan, Minuten ab Kochbeginn. Die Hände sind von [start] bis [handsEnd] beschäftigt. */
data class PlannedStep(val stepId: String, val start: Int, val end: Int, val handsEnd: Int)

data class CookingPlan(val steps: List<PlannedStep>) {
    /** Bis alles fertig ist. */
    val totalMinutes: Int get() = steps.maxOfOrNull { it.end } ?: 0
    fun of(stepId: String) = steps.firstOrNull { it.stepId == stepId }
}

/** Stand eines Schritts beim Kochen, Minuten ab Kochbeginn. */
sealed interface StepProgress {
    data class Running(val startedAt: Int) : StepProgress
    data class Done(val at: Int) : StepProgress
}

/**
 * Plant, was wann passiert. Regeln:
 * - Ein Schritt beginnt erst, wenn alle Schritte in `after` fertig sind.
 * - Hände gibt es nur einmal: aktive Schritte laufen nie gleichzeitig; passive brauchen sie nur zum Anstoßen.
 * - Passive Schritte laufen parallel, solange ihr Gerät Platz hat ([Resource.capacity]).
 * - Alles so spät wie möglich, damit Beilagen nicht kalt werden und der Ofen erst kurz vorher vorheizt.
 *
 * Dafür wird rückwärts vom Ende geplant (Reihenfolge nach dem längsten Weg vom Anfang) und danach umgedreht.
 */
object CookingPlanner {
    fun plan(steps: List<Step>): CookingPlan {
        if (steps.isEmpty()) return CookingPlan(emptyList())
        val ids = steps.map { it.id }.toSet()
        val preds = steps.associate { s -> s.id to s.after.filter { it in ids && it != s.id }.distinct() }
        if (hasCycle(steps, preds)) return sequential(steps)
        val byId = steps.associateBy { it.id }
        val succs = steps.associate { s -> s.id to steps.filter { s.id in preds.getValue(it.id) }.map { it.id } }
        // Längster Weg vom Anfang bis zum Ende des Schritts: was am weitesten vorne liegt, wird rückwärts zuerst gesetzt.
        val head = HashMap<String, Int>()
        fun headOf(id: String): Int = head.getOrPut(id) { byId.getValue(id).minutes + (preds.getValue(id).maxOfOrNull { headOf(it) } ?: 0) }
        steps.forEach { headOf(it.id) }

        val horizon = steps.sumOf { it.minutes } + steps.size + 2
        val board = Board(horizon)
        val revStart = HashMap<String, Int>()
        val revEnd = HashMap<String, Int>()
        val order = steps.withIndex().associate { it.value.id to it.index }
        while (revStart.size < steps.size) {
            val eligible = steps.filter { it.id !in revStart && succs.getValue(it.id).all { s -> s in revStart } }
            val next = eligible.sortedWith(
                compareByDescending<Step> { head.getValue(it.id) }
                    .thenBy { if (it.attention == Attention.Active) 0 else 1 }
                    .thenByDescending { it.minutes }
                    .thenBy { order.getValue(it.id) },
            ).first()
            val ready = succs.getValue(next.id).maxOfOrNull { revEnd.getValue(it) } ?: 0
            // Rückwärts liegen die Handgriffe am Ende des Intervalls.
            val at = board.earliest(ready, next.minutes, handsFrom = next.minutes - next.handsMinutes, handsTo = next.minutes, next.resource)
            board.occupy(at, next.minutes, next.minutes - next.handsMinutes, next.minutes, next.resource)
            revStart[next.id] = at
            revEnd[next.id] = at + next.minutes
        }
        val total = revEnd.values.max()
        return CookingPlan(steps.map { s ->
            val start = total - revEnd.getValue(s.id)
            PlannedStep(s.id, start, start + s.minutes, start + s.handsMinutes)
        }.sortedWith(compareBy({ it.start }, { order.getValue(it.stepId) })))
    }

    /**
     * Zeitplan ab [now] (Minuten seit Kochbeginn) mit dem echten Stand. Offene Schritte behalten ihren Abstand aus
     * dem [static]-Plan zum vordersten offenen Schritt, damit passive Schritte nicht zu früh starten; Verzug schiebt
     * alles Folgende nach hinten.
     */
    fun live(steps: List<Step>, static: CookingPlan, progress: Map<String, StepProgress>, now: Int): CookingPlan {
        val ids = steps.map { it.id }.toSet()
        val result = ArrayList<PlannedStep>()
        val end = HashMap<String, Int>()
        val board = Board(steps.sumOf { it.minutes } + now + steps.size + 2)
        for (s in steps) when (val p = progress[s.id]) {
            is StepProgress.Done -> {
                end[s.id] = p.at
                result += PlannedStep(s.id, (p.at - s.minutes).coerceAtLeast(0), p.at, p.at)
            }
            is StepProgress.Running -> {
                val e = maxOf(p.startedAt + s.minutes, now)
                end[s.id] = e
                result += PlannedStep(s.id, p.startedAt, e, minOf(p.startedAt + s.handsMinutes, e))
                if (e > now) board.occupy(now, e - now, 0, 0, s.resource)
            }
            null -> Unit
        }
        val pending = steps.filter { it.id !in progress }
            .sortedWith(compareBy({ static.of(it.id)?.start ?: Int.MAX_VALUE }, { steps.indexOf(it) }))
        val frontier = pending.minOfOrNull { static.of(it.id)?.start ?: 0 } ?: 0
        val remaining = pending.toMutableList()
        while (remaining.isNotEmpty()) {
            // Erst Schritte, deren Vorgänger schon eingeplant sind; ein Kreis fällt auf die Reihenfolge zurück.
            val s = remaining.firstOrNull { r -> r.after.filter { it in ids }.all { it in end } } ?: remaining.first()
            remaining.remove(s)
            val shift = now + ((static.of(s.id)?.start ?: frontier) - frontier)
            val ready = maxOf(shift, s.after.mapNotNull { end[it] }.maxOrNull() ?: now, now)
            val at = board.earliest(ready, s.minutes, 0, s.handsMinutes, s.resource)
            board.occupy(at, s.minutes, 0, s.handsMinutes, s.resource)
            end[s.id] = at + s.minutes
            result += PlannedStep(s.id, at, at + s.minutes, at + s.handsMinutes)
        }
        return CookingPlan(result.sortedWith(compareBy({ it.start }, { r -> steps.indexOfFirst { it.id == r.stepId } })))
    }

    private fun hasCycle(steps: List<Step>, preds: Map<String, List<String>>): Boolean {
        val state = HashMap<String, Int>() // 1 = in Arbeit, 2 = fertig
        fun visit(id: String): Boolean {
            when (state[id]) { 1 -> return true; 2 -> return false }
            state[id] = 1
            if (preds.getValue(id).any { visit(it) }) return true
            state[id] = 2
            return false
        }
        return steps.any { visit(it.id) }
    }

    private fun sequential(steps: List<Step>): CookingPlan {
        var t = 0
        return CookingPlan(steps.map { s -> PlannedStep(s.id, t, t + s.minutes, t + s.handsMinutes).also { t += s.minutes } })
    }

    /** Belegung pro Minute: Hände und Geräte. */
    private class Board(size: Int) {
        private var hands = BooleanArray(size)
        private val used = HashMap<Resource, IntArray>()

        /** Frühester Beginn ab [from], an dem Hände ([handsFrom]..[handsTo] relativ) und Gerät frei sind. */
        fun earliest(from: Int, minutes: Int, handsFrom: Int, handsTo: Int, resource: Resource?): Int {
            var t = from
            while (!fits(t, minutes, handsFrom, handsTo, resource)) t++
            return t
        }

        fun occupy(at: Int, minutes: Int, handsFrom: Int, handsTo: Int, resource: Resource?) {
            grow(at + minutes + 1)
            for (m in at + handsFrom until at + handsTo) hands[m] = true
            if (resource != null) {
                val r = slots(resource)
                for (m in at until at + minutes) r[m]++
            }
        }

        private fun fits(at: Int, minutes: Int, handsFrom: Int, handsTo: Int, resource: Resource?): Boolean {
            grow(at + minutes + 1)
            for (m in at + handsFrom until at + handsTo) if (hands[m]) return false
            if (resource != null) {
                val r = slots(resource)
                for (m in at until at + minutes) if (r[m] >= resource.capacity) return false
            }
            return true
        }

        private fun slots(resource: Resource): IntArray {
            val current = used.getOrPut(resource) { IntArray(hands.size) }
            if (current.size < hands.size) used[resource] = current.copyOf(hands.size)
            return used.getValue(resource)
        }

        private fun grow(size: Int) {
            if (size <= hands.size) return
            val next = maxOf(size, hands.size * 2)
            hands = hands.copyOf(next)
            used.keys.toList().forEach { used[it] = used.getValue(it).copyOf(next) }
        }
    }
}
