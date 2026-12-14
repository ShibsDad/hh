package com.stockfish.overlay

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class StockfishEngine(private val context: Context) {

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null
    private val mutex = Mutex()

    suspend fun init(): Boolean = withContext(Dispatchers.IO) {
        if (process != null) return@withContext true
        val bin = File(context.applicationInfo.nativeLibraryDir, "libstockfish.so")
        if (!bin.exists()) return@withContext false

        val pb = ProcessBuilder(bin.absolutePath)
        pb.redirectErrorStream(true)
        process = pb.start()
        writer = BufferedWriter(OutputStreamWriter(process!!.outputStream))
        reader = BufferedReader(InputStreamReader(process!!.inputStream))

        sendCommand("uci")
        waitForToken("uciok")
        sendCommand("setoption name MultiPV value 1")
        sendCommand("isready")
        waitForToken("readyok")
        true
    }

    suspend fun findBestMove(fen: String, depth: Int): String? = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (process == null && !init()) return@withContext null
            sendCommand("stop")
            sendCommand("position fen $fen")
            sendCommand("go depth $depth movetime 2500")

            while (true) {
                val line = reader?.readLine() ?: break
                if (line.startsWith("bestmove ")) {
                    return@withContext line.split(" ").getOrNull(1)
                }
            }
            null
        }
    }

    private fun sendCommand(cmd: String) {
        writer?.apply {
            write(cmd)
            newLine()
            flush()
        }
    }

    private fun waitForToken(token: String) {
        while (true) {
            val line = reader?.readLine() ?: break
            if (line.trim() == token) break
        }
    }

    fun destroy() {
        runCatching {
            sendCommand("quit")
            process?.destroy()
        }
        process = null
    }
}
