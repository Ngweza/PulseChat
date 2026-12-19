package pt.iade.ei.pulsechat.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import android.content.Context
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.OpenableColumns
import org.json.JSONObject
import pt.iade.ei.pulsechat.data.models.ChatMessage
import pt.iade.ei.pulsechat.data.models.DeliveryStatus
import pt.iade.ei.pulsechat.data.models.MessageAttachment
import pt.iade.ei.pulsechat.data.models.AttachmentType

object MessagesApi {
    private const val BASE_URL = "http://10.0.2.2:8080"
    private val client = OkHttpClient()

    private const val MAX_ATTACHMENT_BYTES = 10 * 1024 * 1024

    suspend fun getMessages(roomId: String): Result<List<JSONObject>> =
        withContext(Dispatchers.IO) {
            try {
                val token = SessionManager.token
                    ?: return@withContext Result.failure(
                        Exception("Sessão não autenticada.")
                    )

                val request = Request.Builder()
                    .url("$BASE_URL/api/messages/$roomId?limit=50")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()

                    if (!response.isSuccessful) {
                        val error = try {
                            JSONObject(body).optString(
                                "error",
                                "Erro ao carregar mensagens: ${response.code}"
                            )
                        } catch (_: Exception) {
                            "Erro ao carregar mensagens: ${response.code}"
                        }

                        return@withContext Result.failure(Exception(error))
                    }

                    val json = JSONObject(body)
                    val array = json.getJSONArray("messages")
                    val messages = List(array.length()) { index ->
                        array.getJSONObject(index)
                    }

                    Result.success(messages)
                }
            } catch (e: Exception) {
                Result.failure(
                    Exception(
                        e.localizedMessage
                            ?: "Não foi possível carregar as mensagens."
                    )
                )
            }
        }

    suspend fun uploadAttachment(context: Context, roomId: String, uri: Uri): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val token = SessionManager.token ?: throw IllegalStateException("Sessao nao autenticada.")
            val request = Request.Builder()
                .url("$BASE_URL/api/messages/$roomId/attachments")
                .header("Authorization", "Bearer $token")
                .post(buildAttachmentBody(context, uri))
                .build()
            client.newCall(request).execute().use { response ->
                val json = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) throw java.io.IOException(json.optString("error", "Erro HTTP ${response.code}"))
                Result.success(json.getJSONObject("message"))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildAttachmentBody(context: Context, uri: Uri): MultipartBody {
        val mime = (if (uri.scheme == "file" && uri.path?.endsWith(".jpg") == true) "image/jpeg" else context.contentResolver.getType(uri)) ?: throw IllegalArgumentException("Tipo de ficheiro desconhecido.")
        require(mime in setOf("image/jpeg", "image/png", "image/webp", "image/gif", "application/pdf")) { "Tipo de ficheiro nao suportado." }
        val bytes = readAttachment(context, uri)
        require(bytes.isNotEmpty()) { "O ficheiro esta vazio." }
        return MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", getAttachmentName(context, uri), bytes.toRequestBody(mime.toMediaType()))
            .build()
    }

    private fun getAttachmentName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment ?: "Foto_Camara.jpg"
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: "Anexo_${System.currentTimeMillis()}"
    }

    private fun readAttachment(context: Context, uri: Uri): ByteArray {
        return context.contentResolver.openInputStream(uri)?.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                require(output.size() + count <= MAX_ATTACHMENT_BYTES) { "O ficheiro excede 10 MB." }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: throw java.io.IOException("Nao foi possivel abrir o ficheiro.")
    }

    suspend fun downloadAttachment(attachmentId: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        try {
            val token = SessionManager.token ?: throw IllegalStateException("Sessao nao autenticada.")
            val id = java.util.UUID.fromString(attachmentId).toString()
            val request = Request.Builder()
                .url("$BASE_URL/api/messages/attachments/$id")
                .header("Authorization", "Bearer $token")
                .get().build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw java.io.IOException("Erro HTTP ${response.code}")
                val body = response.body ?: throw java.io.IOException("Ficheiro indisponivel.")
                require(body.contentLength() in 1L..MAX_ATTACHMENT_BYTES.toLong())
                Result.success(body.bytes())
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loadAttachmentImage(id: String): Result<Bitmap> = withContext(Dispatchers.IO) {
        downloadAttachment(id).mapCatching { bytes ->
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            require(options.outWidth > 0 && options.outHeight > 0)
            var sample = 1
            while (maxOf(options.outWidth, options.outHeight) / sample > 1024) sample *= 2
            options.inSampleSize = sample
            options.inJustDecodeBounds = false
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: throw java.io.IOException("Imagem invalida.")
        }
    }

    suspend fun saveAttachment(context: Context, id: String, destination: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        val token = SessionManager.token
        downloadAttachment(id).mapCatching { bytes ->
            check(token != null && SessionManager.token == token)
            val output = context.contentResolver.openOutputStream(destination, "wt") ?: throw java.io.IOException("Nao foi possivel guardar o ficheiro.")
            output.use { it.write(bytes) }
        }
    }

    private fun parseAttachment(json: JSONObject): MessageAttachment? {
        val data = json.optJSONObject("attachment") ?: return null
        val id = data.getString("id")
        val mime = data.optString("mimeType", data.optString("mime_type"))
        val name = data.optString("originalFilename", data.optString("original_filename", "Anexo"))
        val bytes = data.optLong("sizeBytes", data.optLong("size_bytes", 0L))
        val size = if (bytes >= 1048576) String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0) else String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
        return MessageAttachment(id = id, type = if (mime.startsWith("image/")) AttachmentType.IMAGE else AttachmentType.DOCUMENT, fileName = name, fileSize = size, url = "$BASE_URL/api/messages/attachments/$id")
    }

    fun parseMessage(json: JSONObject): ChatMessage {
        return ChatMessage(
            id = json.getString("id"),
            roomId = json.getString("room_id"),
            senderId = json.getString("sender_id"),
            senderName = if (json.getString("sender_id") == "942fc0a4-daac-487b-a818-9b3574586eb3") "PulseBot" else json.optString("sender_username", json.getString("sender_id")),
            content = json.getString("content"),
            timestamp = java.time.Instant
                .parse(json.getString("created_at"))
                .toEpochMilli(),
            sequenceNumber = 0L,
            deliveryStatus = when (json.optString("status")) {
                "read" -> DeliveryStatus.LIDA
                "delivered" -> DeliveryStatus.ENTREGUE
                else -> DeliveryStatus.ENVIADA
            },
            integrityHash = null,
            attachment = parseAttachment(json),
            isBot = json.getString("sender_id") == "942fc0a4-daac-487b-a818-9b3574586eb3"
        )
    }
}
