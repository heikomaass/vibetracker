package de.maass.zeiterfassung.notebook

import de.maass.zeiterfassung.domain.NotebookEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.time.Instant
import java.time.OffsetDateTime
import javax.inject.Inject
import javax.inject.Singleton

/** One message from the ntfy topic: [time] = when the server received it (unix seconds), [body] = what notebook-watch posted. */
data class NtfyMessage(val id: String, val time: Long, val body: String)

/** Fetches the notebook's lock/unlock messages from an ntfy server (poll, no open connection). */
@Singleton
class NtfyClient @Inject constructor() {

    /**
     * Messages received since [since] (a unix timestamp). Throws on network or
     * server errors; the caller logs and retries later.
     */
    suspend fun poll(server: String, topic: String, since: String): List<NtfyMessage> = withContext(Dispatchers.IO) {
        val url = URL("${server.trimEnd('/')}/$topic/json?poll=1&since=${URLEncoder.encode(since, "UTF-8")}")
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw java.io.IOException("Server antwortet mit $code")
            parseNtfyLines(connection.inputStream.bufferedReader().readText())
        } finally {
            connection.disconnect()
        }
    }
}

private val json = Json { ignoreUnknownKeys = true }

@Serializable
private data class NtfyLine(val id: String = "", val time: Long = 0, val event: String = "", val message: String? = null)

@Serializable
private data class NotebookBody(val v: Int = 1, val state: String, val time: String)

/** ntfy answers with one JSON object per line; only "message" events carry content. */
fun parseNtfyLines(text: String): List<NtfyMessage> = text.lineSequence()
    .filter { it.isNotBlank() }
    .mapNotNull { runCatching { json.decodeFromString(NtfyLine.serializer(), it) }.getOrNull() }
    .filter { it.event == "message" && it.message != null && it.id.isNotEmpty() }
    .map { NtfyMessage(it.id, it.time, it.message!!) }
    .toList()

/** `{"v":1,"state":"unlocked","time":"2026-12-16T08:03:12+01:00"}` → event, or null if not ours. */
fun parseNotebookBody(body: String): NotebookEvent? = runCatching {
    val parsed = json.decodeFromString(NotebookBody.serializer(), body)
    val unlocked = when (parsed.state) {
        "unlocked" -> true
        "locked" -> false
        else -> return null
    }
    NotebookEvent(OffsetDateTime.parse(parsed.time).toInstant(), unlocked)
}.getOrNull()

/** Topic names allowed by ntfy. */
fun isValidTopic(topic: String): Boolean = Regex("[-_A-Za-z0-9]{1,64}").matches(topic)

/** A random, unguessable topic: on a public server the name is the only protection. */
fun randomTopic(): String {
    val alphabet = "abcdefghijkmnpqrstuvwxyz23456789"
    val random = SecureRandom()
    return "zeit-" + (1..24).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
}

/** "since" for the first poll after enabling: only what happens from now on. */
fun sinceTimestamp(now: Instant): String = now.epochSecond.toString()

/**
 * "since" for the next poll: a minute before the newest message. ntfy's since-by-id proved
 * unreliable for messages within the same second (repeats and gaps), so we overlap instead and
 * drop what we already processed by event time.
 */
fun nextSince(messages: List<NtfyMessage>, previous: String?): String? =
    messages.maxOfOrNull { it.time }?.let { (it - 60).toString() } ?: previous
