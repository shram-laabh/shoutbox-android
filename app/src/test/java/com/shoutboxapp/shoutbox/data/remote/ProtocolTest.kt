package com.shoutboxapp.shoutbox.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocolTest {

    @Test
    fun `parses chat with distance as a string`() {
        val event = Protocol.parse(
            """{"typeofresponse":"chat","username":"Asha","message":"hi","distance":"1.25","nearusers":4}"""
        )
        assertEquals(ServerEvent.Chat("Asha", "hi", 1.25, 4), event)
    }

    @Test
    fun `parses chat with distance as a number and ignores extra fields`() {
        val event = Protocol.parse(
            """{"typeofresponse":"chat","username":"Asha","message":"hi","distance":0.5,"nearusers":"2","extra":true}"""
        )
        assertEquals(ServerEvent.Chat("Asha", "hi", 0.5, 2), event)
    }

    @Test
    fun `parses nearby count`() {
        assertEquals(ServerEvent.NearbyCount(7), Protocol.parse("""{"typeofresponse":"token","nearusers":7}"""))
    }

    @Test
    fun `returns null for unknown type, missing fields or bad json`() {
        assertNull(Protocol.parse("""{"typeofresponse":"weird"}"""))
        assertNull(Protocol.parse("""{"typeofresponse":"chat","username":"Asha"}"""))
        assertNull(Protocol.parse("not json"))
        assertNull(Protocol.parse("[1,2]"))
    }

    @Test
    fun `chat request escapes quotes and includes type`() {
        val text = Protocol.encode(ChatRequest("Bo \"B\"", 12.5, 77.6, "say \"hi\"\\now"))
        val obj = Json.parseToJsonElement(text).jsonObject
        assertEquals("chat", obj["type"]!!.jsonPrimitive.content)
        assertEquals("say \"hi\"\\now", obj["message"]!!.jsonPrimitive.content)
        assertEquals("Bo \"B\"", obj["username"]!!.jsonPrimitive.content)
        assertEquals(12.5, obj["latitude"]!!.jsonPrimitive.double, 0.0)
    }

    @Test
    fun `register request uses server field names`() {
        val obj = Json.parseToJsonElement(Protocol.encode(RegisterRequest(1.0, 2.0, "tok"))).jsonObject
        assertEquals("token", obj["type"]!!.jsonPrimitive.content)
        assertEquals("tok", obj["fcmtoken"]!!.jsonPrimitive.content)
        assertEquals(2.0, obj["longitude"]!!.jsonPrimitive.double, 0.0)
    }
}
