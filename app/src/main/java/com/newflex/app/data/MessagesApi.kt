package com.newflex.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 1:1 chat — Supabase table `public.messages` in the SAME project as the
 * app's auth (ptqabjgwahcomvvbftdk):
 *   id uuid, sender_id uuid, receiver_id uuid, sender_name text,
 *   receiver_name text, body text, created_at timestamptz.
 * RLS: only the two participants can read a message; only the sender
 * can insert one (sender_id must be the logged-in user).
 *
 * There is no Realtime SDK in this app — chat screens poll for new
 * messages every few seconds while open. Guests cannot chat (login
 * required); the screens are only reachable when logged in.
 */

@Serializable
data class MessageRow(
    val id: String = "",
    @SerialName("sender_id") val senderId: String = "",
    @SerialName("receiver_id") val receiverId: String = "",
    @SerialName("sender_name") val senderName: String = "",
    @SerialName("receiver_name") val receiverName: String = "",
    val body: String = "",
    @SerialName("created_at") val createdAt: String = ""
)

/** One chat message. */
data class ChatMessage(
    val id: String,
    val senderId: String,
    val receiverId: String,
    val senderName: String,
    val receiverName: String,
    val body: String,
    val createdAt: String
)

/** One conversation in the inbox: the other person + the latest message. */
data class Conversation(
    val peerId: String,
    val peerName: String,
    val lastBody: String,
    val lastCreatedAt: String,
    val lastSenderId: String
)

object MessagesApi {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json".toMediaType()

    private fun request(accessToken: String, url: String): Request.Builder =
        Request.Builder()
            .url(url)
            .addHeader("apikey", SupabaseAuth.anonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Content-Type", "application/json")

    private fun clean(text: String): String =
        text.trim().replace("\"", "").replace("\\", "")

    private fun MessageRow.toChatMessage() = ChatMessage(
        id = id, senderId = senderId, receiverId = receiverId,
        senderName = senderName, receiverName = receiverName,
        body = body, createdAt = createdAt
    )

    /** Sends one message. The sender is always the logged-in user. */
    fun sendMessage(
        accessToken: String,
        senderId: String,
        senderName: String,
        receiverId: String,
        receiverName: String,
        body: String
    ): Boolean {
        val payload = "{\"sender_id\":\"$senderId\"," +
            "\"receiver_id\":\"$receiverId\"," +
            "\"sender_name\":\"${clean(senderName)}\"," +
            "\"receiver_name\":\"${clean(receiverName)}\"," +
            "\"body\":\"${clean(body)}\"}"
        val url = "${SupabaseAuth.restBaseUrl}/rest/v1/messages"
        return try {
            client.newCall(
                request(accessToken, url)
                    .addHeader("Prefer", "return=representation")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            ).execute().use { response -> response.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    /** All messages between the two users, oldest first. */
    fun getConversation(
        accessToken: String,
        meId: String,
        otherId: String
    ): List<ChatMessage> {
        val base = "${SupabaseAuth.restBaseUrl}/rest/v1/messages".toHttpUrl()
            .newBuilder()
            .addQueryParameter(
                "or",
                "(and(sender_id.eq.$meId,receiver_id.eq.$otherId)," +
                    "and(sender_id.eq.$otherId,receiver_id.eq.$meId))"
            )
            .addQueryParameter("select", "*")
            .addQueryParameter("order", "created_at.asc")
            .addQueryParameter("limit", "200")
            .build()
        return try {
            client.newCall(request(accessToken, base.toString()).get().build())
                .execute().use { response ->
                    if (!response.isSuccessful) return emptyList()
                    val body = response.body?.string() ?: ""
                    val rows = try {
                        json.decodeFromString<List<MessageRow>>(body)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    rows.map { it.toChatMessage() }
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Inbox: one row per person the user has chatted with, latest first.
     *  The 1000-row window covers every conversation (not just the most
     *  recent few) — all conversations persist in public.messages and
     *  every one of them must stay listed. */
    fun getConversations(accessToken: String, meId: String): List<Conversation> {
        val base = "${SupabaseAuth.restBaseUrl}/rest/v1/messages".toHttpUrl()
            .newBuilder()
            .addQueryParameter("or", "(sender_id.eq.$meId,receiver_id.eq.$meId)")
            .addQueryParameter("select", "*")
            .addQueryParameter("order", "created_at.desc")
            .addQueryParameter("limit", "1000")
            .build()
        return try {
            client.newCall(request(accessToken, base.toString()).get().build())
                .execute().use { response ->
                    if (!response.isSuccessful) return emptyList()
                    val body = response.body?.string() ?: ""
                    val rows = try {
                        json.decodeFromString<List<MessageRow>>(body)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    val byPeer = LinkedHashMap<String, Conversation>()
                    for (row in rows) {
                        val isSender = row.senderId == meId
                        val peerId = if (isSender) row.receiverId else row.senderId
                        val peerName = if (isSender) row.receiverName else row.senderName
                        if (peerId.isBlank() || byPeer.containsKey(peerId)) continue
                        byPeer[peerId] = Conversation(
                            peerId = peerId,
                            peerName = peerName.ifBlank { "New Flex user" },
                            lastBody = row.body,
                            lastCreatedAt = row.createdAt,
                            lastSenderId = row.senderId
                        )
                    }
                    byPeer.values.toList()
                }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
