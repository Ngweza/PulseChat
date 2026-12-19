package pt.iade.ei.pulsechat.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import pt.iade.ei.pulsechat.data.models.Contact

object UsersApi {
    private const val BASE_URL = "http://10.0.2.2:8080"
    private val client = OkHttpClient()

    suspend fun searchUsers(query: String): Result<List<Contact>> =
        withContext(Dispatchers.IO) {
            try {
                val token = SessionManager.token
                    ?: throw IllegalStateException("Sessao nao autenticada.")

                require(query.trim().length in 3..50)

                val url = "$BASE_URL/api/users/search".toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("q", query.trim())
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw java.io.IOException("Erro HTTP ${response.code}")
                    }

                    val array = JSONObject(response.body?.string().orEmpty())
                        .getJSONArray("users")

                    Result.success(List(array.length()) { index ->
                        val user = array.getJSONObject(index)
                        val username = user.getString("username")
                        Contact(
                            id = user.getString("id"),
                            name = username,
                            username = username, statusMessage = "@$username"
                        )
                    })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
