package com.chotu.core.eventbus

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EventBus @Inject constructor() {

    private val _events = MutableSharedFlow<ChotuEvent>(
        replay = 1,  // FIX: Prevent silent event drops by replaying last event to new subscribers
        extraBufferCapacity = 64
    )

    val events: SharedFlow<ChotuEvent> = _events.asSharedFlow()

    suspend fun emit(event: ChotuEvent) {
        _events.emit(event)
    }
}
