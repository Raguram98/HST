package com.starboy.audiopulse.service

import java.util.concurrent.CopyOnWriteArraySet

data class ListeningWarningEvent(
    val sessionId: Long,
    val accumulatedListeningMs: Long,
    val thresholdMinutes: Int
)

/**
 * In-process delivery only. The engine emits the event; service and activity
 * listeners decide independently whether notification or banner delivery is enabled.
 */
object EarSafetyWarningEventBus {
    private val listeners = CopyOnWriteArraySet<(ListeningWarningEvent) -> Unit>()

    fun subscribe(listener: (ListeningWarningEvent) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    fun emit(event: ListeningWarningEvent) {
        listeners.forEach { listener -> listener(event) }
    }
}
