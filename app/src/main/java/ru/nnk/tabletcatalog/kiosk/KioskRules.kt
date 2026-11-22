package ru.nnk.tabletcatalog.kiosk

/** Kiosk decisions that do not need Android, so they are unit-tested. */
object KioskRules {
    /** Choices offered in the service menu, seconds. */
    val IDLE_CHOICES = listOf(30, 60, 120, 300, 600)

    fun isValidPin(pin: String): Boolean = pin.length in 4..8 && pin.all { it in '0'..'9' }

    /**
     * Back to the home screen after [idleSeconds] without a touch. Nothing to do when the
     * visitor is already at home with nothing open on top.
     */
    fun idleExpired(nowMs: Long, lastTouchMs: Long, idleSeconds: Int, nothingToReset: Boolean): Boolean =
        !nothingToReset && nowMs - lastTouchMs >= idleSeconds * 1000L

    fun idleLabel(seconds: Int): String = when {
        seconds < 60 -> "$seconds с"
        seconds % 60 == 0 -> "${seconds / 60} мин"
        else -> "${seconds / 60} мин ${seconds % 60} с"
    }
}

/**
 * Guards the PIN prompt against guessing by visitors: after [maxAttempts] wrong PINs in a
 * row the prompt is closed for [lockMs].
 */
class PinGate(
    private val clock: () -> Long,
    private val maxAttempts: Int = 5,
    private val lockMs: Long = 60_000,
) {
    private var failures = 0
    private var lockedUntil = 0L

    sealed interface Outcome {
        data object Accepted : Outcome
        data class Wrong(val attemptsLeft: Int) : Outcome
        data class Locked(val secondsLeft: Int) : Outcome
    }

    fun lockedSecondsLeft(): Int {
        val left = lockedUntil - clock()
        return if (left > 0) ((left + 999) / 1000).toInt() else 0
    }

    fun check(entered: String, expected: String): Outcome {
        lockedSecondsLeft().takeIf { it > 0 }?.let { return Outcome.Locked(it) }
        if (entered == expected) {
            failures = 0
            return Outcome.Accepted
        }
        failures++
        if (failures >= maxAttempts) {
            failures = 0
            lockedUntil = clock() + lockMs
            return Outcome.Locked(lockedSecondsLeft())
        }
        return Outcome.Wrong(maxAttempts - failures)
    }
}
