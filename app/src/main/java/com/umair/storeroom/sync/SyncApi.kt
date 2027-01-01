package com.umair.storeroom.sync

import com.umair.storeroom.data.Winner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A count line as it is sent to the server. */
data class CountUpload(
    val lineId: String,
    val sessionId: String,
    val itemCode: String,
    val countedQuantity: Int,
    val phoneExpected: Int,
    val countedAt: Long,
    val countedBy: String,
)

sealed interface SendResult {
    data class Accepted(val serverExpected: Int) : SendResult
    data class Conflict(val serverExpected: Int) : SendResult

    /** 4xx: sending it again won't help. */
    data class Rejected(val httpStatus: Int, val message: String) : SendResult

    /** 5xx: worth trying again later. */
    data class ServerError(val httpStatus: Int, val message: String) : SendResult
}

/** Talks to the store room server. Throws [IOException] when it can't be reached. */
interface SyncApi {
    suspend fun send(line: CountUpload): SendResult
    suspend fun resolve(line: CountUpload, winner: Winner, expected: Int): SendResult
}

/**
 * [SyncApi] over plain HttpURLConnection and Android's built-in org.json,
 * so it needs no extra libraries. The endpoints are described in README.md.
 */
class HttpSyncApi(private val baseUrl: String, private val timeoutMs: Int = 10_000) : SyncApi {

    override suspend fun send(line: CountUpload) = post("/count-lines", line.toJson())

    override suspend fun resolve(line: CountUpload, winner: Winner, expected: Int) = post(
        "/count-lines/resolve",
        line.toJson().put("winner", winner.name.lowercase()).put("expected_quantity", expected),
    )

    private fun CountUpload.toJson() = JSONObject()
        .put("line_id", lineId)
        .put("session_id", sessionId)
        .put("item_code", itemCode)
        .put("counted_quantity", countedQuantity)
        .put("phone_expected_quantity", phoneExpected)
        .put("counted_at", countedAt)
        .put("counted_by", countedBy)

    private suspend fun post(path: String, body: JSONObject): SendResult = withContext(Dispatchers.IO) {
        val connection = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = try {
                JSONObject(text)
            } catch (e: JSONException) {
                JSONObject()
            }
            // A quantity that isn't a whole number means a broken or wrong
            // server: log it and retry later rather than crash the sync run.
            val expected = json.opt("server_expected_quantity")?.let { it as? Int }
            when {
                status in 200..299 && expected != null -> SendResult.Accepted(expected)
                status == 409 && expected != null -> SendResult.Conflict(expected)
                json.has("server_expected_quantity") && status < 500 ->
                    SendResult.ServerError(status, "the server's reply could not be read")
                status >= 500 -> SendResult.ServerError(status, json.optString("error", "server error"))
                else -> SendResult.Rejected(status, json.optString("error", "unexpected reply"))
            }
        } finally {
            connection.disconnect()
        }
    }
}
