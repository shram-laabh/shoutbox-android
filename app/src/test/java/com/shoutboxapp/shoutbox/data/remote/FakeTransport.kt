package com.shoutboxapp.shoutbox.data.remote

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Stands in for the WebSocket in tests: records what is sent and lets the test play the server.
 * With [opensOnConnect], [connect] opens the connection at once (like a reachable server).
 */
class FakeTransport(
    connected: Boolean = true,
    private val opensOnConnect: Boolean = false,
) : FrameTransport {
    override val isConnected = MutableStateFlow(connected)
    override val incoming = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val sent = mutableListOf<String>()

    /** Whether the code under test last asked for the connection to be open. */
    var wanted = false
        private set

    override fun connect() {
        wanted = true
        if (opensOnConnect) isConnected.value = true
    }

    override fun disconnect() {
        wanted = false
        isConnected.value = false
    }

    var reconnectNowCalls = 0
        private set

    override fun reconnectNow() {
        reconnectNowCalls++
    }

    override fun send(text: String): Boolean {
        if (!isConnected.value) return false
        sent += text
        return true
    }

    fun requestIdOf(index: Int): String = field(index, "requestId")

    fun typeOf(index: Int): String = field(index, "type")

    fun payloadOf(index: Int): JsonObject = Json.parseToJsonElement(sent[index]).jsonObject["payload"]!!.jsonObject

    suspend fun receive(text: String) = incoming.emit(text)

    private fun field(index: Int, name: String) =
        Json.parseToJsonElement(sent[index]).jsonObject[name]!!.jsonPrimitive.content
}
