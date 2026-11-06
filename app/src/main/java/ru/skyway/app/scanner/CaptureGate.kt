package ru.skyway.app.scanner

/** Lets exactly one recognition result through per scanning generation. */
class CaptureGate {
    private var generation = 0L
    private var available = false

    @Synchronized
    fun begin(): Long {
        generation++
        available = true
        return generation
    }

    @Synchronized
    fun accept(id: Long): Boolean {
        if (id != generation || !available) return false
        available = false
        return true
    }

    @Synchronized
    fun stop() {
        generation++
        available = false
    }
}
