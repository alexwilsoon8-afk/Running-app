package com.dashdeck.launcher

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Talks to a Bluetooth ELM327 / OBDLink adapter on its own thread and
 * posts readings to [Bus.car]. Reconnects by itself if the link drops
 * (for example when the ignition goes off and on).
 */
object ObdClient {
    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    @Volatile private var running = false
    @Volatile private var socket: BluetoothSocket? = null
    private var thread: Thread? = null
    private var address: String? = null

    @Synchronized
    fun start(context: Context, deviceAddress: String) {
        if (running && deviceAddress == address) return
        stop()
        address = deviceAddress
        running = true
        val app = context.applicationContext
        thread = Thread({ loop(app, deviceAddress) }, "obd").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun stop() {
        if (!running && thread == null) return
        running = false
        try { socket?.close() } catch (_: IOException) { }
        thread?.interrupt()
        thread = null
        address = null
        Bus.car.post(CarData())
    }

    @SuppressLint("MissingPermission") // checked by MainActivity before start()
    private fun loop(context: Context, deviceAddress: String) {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        var backoff = 2_000L
        while (running) {
            try {
                if (adapter == null || !adapter.isEnabled) throw IOException("Bluetooth is off")
                val device = adapter.getRemoteDevice(deviceAddress)
                Bus.car.post(CarData(status = "Connecting to ${device.name ?: "adapter"}…"))
                val s = connect(device)
                socket = s
                val elm = Elm(s.inputStream, s.outputStream)
                elm.init()
                backoff = 2_000L
                poll(elm)
            } catch (e: SecurityException) {
                Bus.car.post(CarData(status = "Allow Bluetooth for DashDeck in Settings"))
            } catch (e: InterruptedException) {
                break
            } catch (e: Exception) {
                if (!running) break
                Bus.car.post(CarData(status = "Reconnecting: ${e.message ?: "lost the adapter"}"))
            } finally {
                try { socket?.close() } catch (_: IOException) { }
                socket = null
            }
            if (!running) break
            try { Thread.sleep(backoff) } catch (_: InterruptedException) { break }
            backoff = (backoff * 2).coerceAtMost(30_000L)
        }
    }

    private fun poll(elm: Elm) {
        var data = CarData(status = "Connected", connected = true)
        var cycle = 0
        while (running) {
            data = data.copy(
                speed = ObdParser.speed(elm.cmd("010D")),
                rpm = ObdParser.rpm(elm.cmd("010C")),
            )
            // Slow-changing values only every few cycles, to keep speed and RPM snappy.
            if (cycle % 6 == 0) {
                data = data.copy(
                    coolant = ObdParser.temperature(elm.cmd("0105"), "05"),
                    throttle = ObdParser.percent(elm.cmd("0111"), "11"),
                    volts = ObdParser.voltage(elm.cmd("ATRV")),
                )
            }
            Bus.car.post(data)
            cycle++
            Thread.sleep(200)
        }
    }

    @SuppressLint("MissingPermission")
    private fun connect(device: BluetoothDevice): BluetoothSocket {
        return try {
            device.createRfcommSocketToServiceRecord(SPP).also { it.connect() }
        } catch (e: IOException) {
            // Many cheap ELM327 clones only accept an insecure link.
            device.createInsecureRfcommSocketToServiceRecord(SPP).also { it.connect() }
        }
    }

    private class Elm(private val input: InputStream, private val output: OutputStream) {

        fun init() {
            cmd("ATZ", 5_000)          // reset
            Thread.sleep(500)
            cmd("ATE0")                // echo off
            cmd("ATL0")                // linefeeds off
            cmd("ATS0")                // spaces off
            cmd("ATH0")                // headers off
            cmd("ATSP0")               // find the car's protocol automatically
            val first = cmd("0100", 15_000) // first query triggers the protocol search
            if (ObdParser.noCar(first)) throw IOException("car not answering. Is the ignition on?")
        }

        fun cmd(command: String, timeoutMs: Long = 3_000): String {
            while (input.available() > 0) input.read() // drop leftovers
            output.write("$command\r".toByteArray())
            output.flush()
            val sb = StringBuilder()
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                if (input.available() > 0) {
                    val c = input.read()
                    if (c < 0) throw IOException("adapter disconnected")
                    if (c.toChar() == '>') return sb.toString()
                    sb.append(c.toChar())
                } else {
                    Thread.sleep(10)
                }
            }
            throw IOException("adapter stopped answering")
        }
    }
}
