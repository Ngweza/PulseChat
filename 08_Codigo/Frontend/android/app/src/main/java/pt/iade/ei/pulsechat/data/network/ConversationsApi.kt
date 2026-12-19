package pt.iade.ei.pulsechat.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import pt.iade.ei.pulsechat.data.models.Contact

import pt.iade.ei.pulsechat.data.models.ConversationRequest

object ConversationsApi {
    private const val BASE_URL = "http://10.0.2.2:8080/api/conversations"
    private val client = OkHttpClient()
    fun parseRequest(json: JSONObject): ConversationRequest = ConversationRequest(
        id = json.getString("id"),
        senderId = json.getString("sender_id"),
        receiverId = json.getString("receiver_id"),
        status = json.getString("status"),
        createdAt = json.getString("created_at"),
        respondedAt = if (json.isNull("responded_at")) null else json.getString("responded_at"),
        senderUsername = if (json.isNull("sender_username")) null else json.getString("sender_username"),
        receiverUsername = if (json.isNull("receiver_username")) null else json.getString("receiver_username")
    )
    private suspend fun executeRequest(path: String, payload: JSONObject? = null): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val token = SessionManager.token ?: throw IllegalStateException("Sessao nao autenticada.")
            val builder = Request.Builder().url(BASE_URL + path).header("Authorization", "Bearer $token")
            if (payload == null) builder.get() else builder.post(payload.toString().toRequestBody("application/json".toMediaType()))
            client.newCall(builder.build()).execute().use { response ->
                val json = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) throw java.io.IOException(json.optString("error", "Erro HTTP ${response.code}"))
                Result.success(json)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    suspend fun sendRequest(receiverId: String): Result<ConversationRequest> =
        executeRequest("/requests", JSONObject().put("receiverId", receiverId))
            .mapCatching { parseRequest(it.getJSONObject("request")) }
    suspend fun getReceivedRequests(): Result<List<ConversationRequest>> =
        executeRequest("/requests/received").mapCatching { json ->
            val array = json.getJSONArray("requests")
            List(array.length()) { index ->
                parseRequest(array.getJSONObject(index))
            }
        }
    suspend fun getSentRequests(): Result<List<ConversationRequest>> =
        executeRequest("/requests/sent").mapCatching { json ->
            val array = json.getJSONArray("requests")
            List(array.length()) { index ->
                parseRequest(array.getJSONObject(index))
            }
        }
    suspend fun acceptRequest(requestId: String): Result<String> =
        executeRequest("/requests/$requestId/accept", JSONObject())
            .mapCatching { it.getJSONObject("room").getString("id") }
    suspend fun rejectRequest(requestId: String): Result<ConversationRequest> =
        executeRequest("/requests/$requestId/reject", JSONObject())
            .mapCatching { parseRequest(it.getJSONObject("request")) }
    suspend fun getContacts(): Result<List<Contact>> =
        executeRequest("/contacts").mapCatching { json ->
            val array = json.getJSONArray("contacts")
            List(array.length()) { index ->
                val user = array.getJSONObject(index)
                val username = user.getString("username")
                Contact(id = user.getString("id"), name = username, username = username, statusMessage = "@$username", roomId = if (user.isNull("room_id")) null else user.getString("room_id"))
            }
        }
}
