package app.soli.android.data

import app.soli.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Erro da API. Em 426 Upgrade Required o corpo estruturado do servidor
 * (código, versão mínima, versão instalada e link de atualização) vem
 * preenchido para o app abrir a tela de atualização obrigatória.
 */
class ApiException(
    val status: Int,
    message: String,
    val code: String? = null,
    val minimumVersion: String? = null,
    val installedVersion: String? = null,
    val updateUrl: String? = null,
) : Exception(message)

/** Cliente HTTP da API do Soli. */
class Api {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /** Cliente curto só para o manifesto (GitHub): falha rápido quando offline. */
    private val manifestClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    @Volatile
    var baseUrl: String = DEFAULT_BASE_URL
        private set

    @Volatile
    var token: String? = null
        private set

    fun configure(baseUrl: String, token: String?) {
        this.baseUrl = baseUrl.trimEnd('/')
        this.token = token
    }

    private suspend fun call(method: String, path: String, body: String? = null, auth: Boolean = true): String =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().url(baseUrl + path)
            // O servidor valida a versão do cliente (gate 426).
            builder.header(CLIENT_VERSION_HEADER, BuildConfig.VERSION_NAME)
            if (auth) token?.let { builder.header("Authorization", "Bearer $it") }
            when (method) {
                "GET" -> builder.get()
                "DELETE" -> builder.delete()
                else -> builder.method(method, (body ?: "{}").toRequestBody(JSON_MEDIA))
            }
            client.newCall(builder.build()).execute().use { res ->
                val text = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw apiException(res, text)
                text
            }
        }

    /** Traduz uma resposta de erro em ApiException, preservando o corpo do 426. */
    private fun apiException(res: okhttp3.Response, text: String): ApiException {
        val body = runCatching { json.decodeFromString<ErrorBody>(text) }.getOrNull()
        return ApiException(
            res.code,
            body?.error ?: "Erro ${res.code}",
            body?.code,
            body?.minimumClientVersion,
            body?.installedClientVersion,
            body?.updateUrl,
        )
    }

    /** Decodifica fora da thread principal (respostas grandes como servidores/histórico). */
    private suspend inline fun <reified T> get(path: String): T =
        withContext(Dispatchers.IO) { json.decodeFromString(call("GET", path)) }

    private suspend inline fun <reified T> post(path: String, bodyJson: String? = null): T =
        withContext(Dispatchers.IO) { json.decodeFromString(call("POST", path, bodyJson)) }

    // ------------------------------ Auth ------------------------------------

    suspend fun register(
        username: String,
        email: String,
        password: String,
        displayName: String?,
    ): AuthResponse = post(
        "/auth/register",
        json.encodeToString(RegisterBody(username, email, password, displayName)),
    )

    suspend fun login(login: String, password: String): AuthResponse =
        post("/auth/login", json.encodeToString(LoginBody(login, password)))

    suspend fun logout() {
        call("POST", "/auth/logout", "{}")
    }

    suspend fun me(): MeResponse = get("/auth/me")

    // ----------------------------- Guilds -----------------------------------

    suspend fun guilds(): GuildsResponse = get("/guilds")

    suspend fun createGuild(name: String): GuildResponse =
        post("/guilds", json.encodeToString(NameBody(name)))

    suspend fun guild(id: String): GuildResponse = get("/guilds/$id")

    suspend fun createChannel(guildId: String, name: String): ChannelResponse =
        post("/guilds/$guildId/channels", json.encodeToString(NameBody(name)))

    suspend fun createInvite(guildId: String): InviteCodeResponse = post("/guilds/$guildId/invites")

    suspend fun invite(code: String): InvitePreview = get("/invites/$code")

    suspend fun joinInvite(code: String): GuildResponse = post("/invites/$code/join")

    suspend fun leaveGuild(guildId: String) {
        call("POST", "/guilds/$guildId/leave", "{}")
    }

    // ------------------------------ Cargos ----------------------------------

    suspend fun createRole(
        guildId: String,
        name: String,
        color: String,
        manageMessages: Boolean = false,
    ): RoleResponse =
        post("/guilds/$guildId/roles", json.encodeToString(RoleBody(name, color, manageMessages)))

    suspend fun updateRoleManageMessages(roleId: String, manageMessages: Boolean): RoleResponse =
        json.decodeFromString(
            call("PATCH", "/roles/$roleId", json.encodeToString(RoleManageBody(manageMessages))),
        )

    suspend fun deleteRole(roleId: String) {
        call("DELETE", "/roles/$roleId")
    }

    /** Define a exceção de permissões de um cargo (ou "@todos") no canal. */
    suspend fun setChannelOverwrite(
        channelId: String,
        targetId: String,
        allow: Int,
        deny: Int,
    ): ChannelResponse =
        json.decodeFromString(
            call(
                "PUT",
                "/channels/$channelId/permissions/$targetId",
                json.encodeToString(OverwriteBody(allow, deny)),
            ),
        )

    suspend fun assignRole(guildId: String, userId: String, roleId: String): MemberRolesResponse =
        post("/guilds/$guildId/members/$userId/roles", json.encodeToString(RoleIdBody(roleId)))

    suspend fun removeRole(guildId: String, userId: String, roleId: String): MemberRolesResponse =
        json.decodeFromString(call("DELETE", "/guilds/$guildId/members/$userId/roles/$roleId"))

    // ---------------------------- Atualizações ------------------------------

    suspend fun appVersion(): AppVersion = get("/app/version")

    /**
     * Busca o manifesto central (GitHub). Retorna null em qualquer problema
     * (offline, 404, JSON inválido): indisponibilidade do manifesto NÃO
     * classifica o app como incompatível (fallback seguro).
     */
    suspend fun fetchManifest(url: String = MANIFEST_URL): AppManifest? =
        withContext(Dispatchers.IO) {
            runCatching {
                manifestClient.newCall(Request.Builder().url(url).build()).execute().use { res ->
                    if (!res.isSuccessful) return@runCatching null
                    json.decodeFromString<AppManifest>(res.body?.string().orEmpty())
                }
            }.getOrNull()
        }

    /** Baixa um arquivo do servidor (ex.: o APK novo) para [dest], informando o progresso (0..100). */
    suspend fun download(url: String, dest: java.io.File, onProgress: (Int) -> Unit): Long =
        withContext(Dispatchers.IO) {
            val full = if (url.startsWith("http://") || url.startsWith("https://")) url else baseUrl + url
            val request = Request.Builder().url(full).build()
            client.newCall(request).execute().use { res ->
                if (!res.isSuccessful) throw ApiException(res.code, "Falha no download (erro ${res.code})")
                val body = res.body ?: throw ApiException(res.code, "Resposta vazia do servidor")
                val total = body.contentLength()
                dest.parentFile?.mkdirs()
                val tmp = java.io.File(dest.parentFile, dest.name + ".part")
                var lastPct = -1
                body.byteStream().use { input ->
                    tmp.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        var readTotal = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            readTotal += n
                            if (total > 0) {
                                val pct = ((readTotal * 100) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
                if (tmp.length() == 0L) {
                    tmp.delete()
                    throw ApiException(500, "O arquivo baixado está vazio")
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                dest.length()
            }
        }

    // ---------------------------- Amigos e DMs ------------------------------

    suspend fun friends(): FriendsResponse = get("/friends")

    suspend fun searchUsers(query: String): UserSearchResponse =
        get("/users/search?q=" + java.net.URLEncoder.encode(query, "UTF-8"))

    suspend fun sendFriendRequest(username: String): FriendRequestResponse =
        post("/friends/requests", json.encodeToString(UsernameBody(username)))

    suspend fun acceptFriendRequest(id: String) {
        call("POST", "/friends/requests/$id/accept", "{}")
    }

    suspend fun declineFriendRequest(id: String) {
        call("POST", "/friends/requests/$id/decline", "{}")
    }

    suspend fun removeFriend(userId: String) {
        call("DELETE", "/friends/$userId")
    }

    suspend fun dms(): DmsResponse = get("/dms")

    suspend fun openDm(userId: String): DmResponse =
        post("/dms", json.encodeToString(UserIdBody(userId)))

    suspend fun dmMessages(dmId: String, before: String? = null, limit: Int = 50): DmMessagesResponse {
        val query = buildString {
            append("?limit=$limit")
            if (before != null) append("&before=$before")
        }
        return get("/dms/$dmId/messages$query")
    }

    suspend fun sendDmMessage(dmId: String, content: String, attachmentUrl: String?): DmMessageResponse =
        post("/dms/$dmId/messages", json.encodeToString(SendMessageBody(content, attachmentUrl)))

    suspend fun deleteDmMessage(id: String) {
        call("DELETE", "/dm-messages/$id")
    }

    suspend fun editDmMessage(id: String, content: String): DmMessageResponse =
        json.decodeFromString(call("PATCH", "/dm-messages/$id", json.encodeToString(ContentBody(content))))

    suspend fun toggleDmReaction(id: String, emoji: String): DmMessageResponse =
        json.decodeFromString(call("POST", "/dm-messages/$id/reactions", json.encodeToString(ReactionBody(emoji))))

    // ---------------------------- Mensagens ---------------------------------

    suspend fun messages(channelId: String, before: String? = null, limit: Int = 50): MessagesResponse {
        val query = buildString {
            append("?limit=$limit")
            if (before != null) append("&before=$before")
        }
        return get("/channels/$channelId/messages$query")
    }

    suspend fun sendMessage(channelId: String, content: String, attachmentUrl: String?): MessageResponse =
        post(
            "/channels/$channelId/messages",
            json.encodeToString(SendMessageBody(content, attachmentUrl)),
        )

    suspend fun deleteMessage(id: String) {
        call("DELETE", "/messages/$id")
    }

    suspend fun editMessage(id: String, content: String): MessageResponse =
        json.decodeFromString(call("PATCH", "/messages/$id", json.encodeToString(ContentBody(content))))

    suspend fun toggleMessageReaction(id: String, emoji: String): MessageResponse =
        json.decodeFromString(call("POST", "/messages/$id/reactions", json.encodeToString(ReactionBody(emoji))))

    suspend fun upload(bytes: ByteArray, mime: String, filename: String): UploadResponse =
        withContext(Dispatchers.IO) {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", filename, bytes.toRequestBody(mime.toMediaType()))
                .build()
            val builder = Request.Builder().url(baseUrl + "/upload").post(body)
            builder.header(CLIENT_VERSION_HEADER, BuildConfig.VERSION_NAME)
            token?.let { builder.header("Authorization", "Bearer $it") }
            client.newCall(builder.build()).execute().use { res ->
                val text = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw apiException(res, text)
                json.decodeFromString<UploadResponse>(text)
            }
        }

    // ------------------------------ Pix -------------------------------------

    suspend fun plans(): PlansResponse = get("/plans")

    suspend fun createPayment(planCode: String): PaymentResponse =
        post("/payments", json.encodeToString(PlanBody(planCode)))

    suspend fun myPayments(): PaymentsResponse = get("/payments/mine")

    suspend fun entitlements(): EntitlementsResponse = get("/me/entitlements")

    suspend fun adminPayments(status: String? = null): PaymentsResponse =
        get("/admin/payments" + if (status != null) "?status=$status" else "")

    suspend fun confirmPayment(id: String): ConfirmResponse = post("/admin/payments/$id/confirm")

    suspend fun cancelPayment(id: String) {
        call("POST", "/admin/payments/$id/cancel", "{}")
    }

    @kotlinx.serialization.Serializable
    private data class RegisterBody(
        val username: String,
        val email: String,
        val password: String,
        val displayName: String?,
    )

    @kotlinx.serialization.Serializable
    private data class LoginBody(val login: String, val password: String)

    @kotlinx.serialization.Serializable
    private data class NameBody(val name: String)

    @kotlinx.serialization.Serializable
    private data class PlanBody(val planCode: String)

    @kotlinx.serialization.Serializable
    private data class RoleBody(val name: String, val color: String, val manageMessages: Boolean)

    @kotlinx.serialization.Serializable
    private data class RoleManageBody(val manageMessages: Boolean)

    @kotlinx.serialization.Serializable
    private data class OverwriteBody(val allow: Int, val deny: Int)

    @kotlinx.serialization.Serializable
    private data class RoleIdBody(val roleId: String)

    @kotlinx.serialization.Serializable
    private data class SendMessageBody(val content: String, val attachmentUrl: String?)

    @kotlinx.serialization.Serializable
    private data class ContentBody(val content: String)

    @kotlinx.serialization.Serializable
    private data class ReactionBody(val emoji: String)

    @kotlinx.serialization.Serializable
    private data class UsernameBody(val username: String)

    @kotlinx.serialization.Serializable
    private data class UserIdBody(val userId: String)

    /** Corpo de erro do servidor (o 426 traz campos extras de compatibilidade). */
    @kotlinx.serialization.Serializable
    private data class ErrorBody(
        val error: String? = null,
        val code: String? = null,
        val minimumClientVersion: String? = null,
        val installedClientVersion: String? = null,
        val updateUrl: String? = null,
    )

    companion object {
        private const val CLIENT_VERSION_HEADER = "X-Client-Version"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
