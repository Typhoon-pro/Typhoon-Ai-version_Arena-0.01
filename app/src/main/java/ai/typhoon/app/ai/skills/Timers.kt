package ai.typhoon.app.ai.skills

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * In-process countdown timers with observable state.
 *
 * Process-scoped by design: a timer that outlives the app belongs in the system
 * Clock app, which Typhoon also offers via the `set_alarm` tool. These timers
 * give instant feedback in the UI with a shared flow the Voice screen listens to.
 */
object Timers {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    data class ActiveTimer(
        val id: Long,
        val durationSeconds: Long,
        val startedAt: Long,
        val remainingSeconds: Long,
    )

    private val _active = MutableStateFlow<List<ActiveTimer>>(emptyList())
    val active: StateFlow<List<ActiveTimer>> = _active.asStateFlow()

    private val _finished = MutableSharedFlow<ActiveTimer>(extraBufferCapacity = 8)
    val finished: SharedFlow<ActiveTimer> = _finished.asSharedFlow()

    private var counter = 0L
    private val jobs = mutableMapOf<Long, Job>()

    fun start(seconds: Long): ActiveTimer {
        require(seconds > 0) { "Timer duration must be positive" }
        val timer = ActiveTimer(
            id = ++counter,
            durationSeconds = seconds,
            startedAt = System.currentTimeMillis(),
            remainingSeconds = seconds,
        )
        _active.value = _active.value + timer
        jobs[timer.id] = scope.launch {
            var remaining = seconds
            while (remaining > 0) {
                delay(1_000)
                remaining -= 1
                update(timer.id) { it.copy(remainingSeconds = remaining) }
            }
            _active.value = _active.value.filterNot { it.id == timer.id }
            jobs.remove(timer.id)
            _finished.emit(timer)
        }
        return timer
    }

    fun cancel(id: Long) {
        jobs.remove(id)?.cancel()
        _active.value = _active.value.filterNot { it.id == id }
    }

    fun cancelAll() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        _active.value = emptyList()
    }

    private inline fun update(id: Long, transform: (ActiveTimer) -> ActiveTimer) {
        _active.value = _active.value.map { if (it.id == id) transform(it) else it }
    }
}
