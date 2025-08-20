package com.prod.paybridge.agent

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

data class NotifEvents(
    val pkg: String,
    val title: String,
    val text: String,
    val whenMs: Long
)

object NotificationBus {
    private val _events = MutableSharedFlow<NotifEvents>(replay = 0, extraBufferCapacity = 64)
    val events: SharedFlow<NotifEvents> = _events

    fun emit(e:NotifEvents){ _events.tryEmit(e)}
}