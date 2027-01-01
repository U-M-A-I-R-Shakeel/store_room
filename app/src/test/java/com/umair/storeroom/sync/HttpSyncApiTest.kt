package com.umair.storeroom.sync

import com.umair.storeroom.data.Winner
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class HttpSyncApiTest {
    private val server = MockWebServer()
    private lateinit var api: HttpSyncApi
    private val line = CountUpload("s1:STA-001", "s1", "STA-001", 30, 27, 1_000, "Mrs Khan")

    @Before
    fun start() {
        server.start()
        api = HttpSyncApi(server.url("/").toString(), timeoutMs = 2_000)
    }

    @After
    fun stop() = server.shutdown()

    private fun reply(status: Int, body: String) =
        server.enqueue(MockResponse().setResponseCode(status).setBody(body))

    @Test
    fun `sends the count line as JSON`() = runTest {
        reply(200, """{"result":"accepted","server_expected_quantity":27}""")
        assertEquals(SendResult.Accepted(27), api.send(line))
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/count-lines", request.path)
        val json = JSONObject(request.body.readUtf8())
        assertEquals("s1:STA-001", json.getString("line_id"))
        assertEquals(30, json.getInt("counted_quantity"))
        assertEquals(27, json.getInt("phone_expected_quantity"))
        assertEquals("Mrs Khan", json.getString("counted_by"))
    }

    @Test
    fun `a 409 is a conflict with the server's number`() = runTest {
        reply(409, """{"result":"conflict","server_expected_quantity":37,"phone_expected_quantity":27}""")
        assertEquals(SendResult.Conflict(37), api.send(line))
    }

    @Test
    fun `a resolution says who won`() = runTest {
        reply(200, """{"result":"accepted","server_expected_quantity":27}""")
        api.resolve(line, Winner.PHONE, 27)
        val request = server.takeRequest()
        assertEquals("/count-lines/resolve", request.path)
        val json = JSONObject(request.body.readUtf8())
        assertEquals("phone", json.getString("winner"))
        assertEquals(27, json.getInt("expected_quantity"))
    }

    @Test
    fun `server and client errors are told apart`() = runTest {
        reply(503, """{"error":"simulated server failure"}""")
        assertEquals(SendResult.ServerError(503, "simulated server failure"), api.send(line))
        reply(404, """{"error":"no item with code STA-001"}""")
        assertEquals(SendResult.Rejected(404, "no item with code STA-001"), api.send(line))
        reply(500, "not json")
        assertEquals(SendResult.ServerError(500, "server error"), api.send(line))
    }

    @Test(expected = IOException::class)
    fun `an unreachable server throws IOException`() = runTest {
        server.shutdown()
        api.send(line)
    }

    @Test
    fun `a reply that can't be read is a server error, retried later, not a crash`() = runTest {
        reply(200, """{"server_expected_quantity":"lots"}""")
        assertEquals(SendResult.ServerError(200, "the server's reply could not be read"), api.send(line))
        reply(200, "<html>captive portal</html>")
        assertTrue(api.send(line) is SendResult.Rejected)
    }
}
