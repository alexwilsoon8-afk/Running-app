package com.dashdeck.launcher

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet

/** A value that background threads can update and the screen can watch. */
class Live<T>(initial: T) {
    private val main = Handler(Looper.getMainLooper())
    private val observers = CopyOnWriteArraySet<(T) -> Unit>()

    @Volatile
    var value: T = initial
        private set

    fun post(newValue: T) {
        value = newValue
        main.post { observers.forEach { it(newValue) } }
    }

    /** Call on the main thread. Fires straight away with the current value. */
    fun observe(observer: (T) -> Unit) {
        observers += observer
        observer(value)
    }

    fun remove(observer: (T) -> Unit) {
        observers -= observer
    }
}

data class NavInfo(val app: String, val title: String, val text: String)

data class CarData(
    val status: String = "Car data is off",
    val connected: Boolean = false,
    val speed: Int? = null,
    val rpm: Int? = null,
    val coolant: Int? = null,
    val throttle: Int? = null,
    val volts: Double? = null,
)

object Bus {
    val nav = Live<NavInfo?>(null)
    val car = Live(CarData())
}
