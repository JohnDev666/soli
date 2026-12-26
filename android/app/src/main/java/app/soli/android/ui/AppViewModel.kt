package app.soli.android.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.soli.android.BuildConfig
import app.soli.android.data.Api
import app.soli.android.data.ApiException
import app.soli.android.data.AppManifest
import app.soli.android.data.AppVersion
import app.soli.android.data.Author
import app.soli.android.data.Channel
import app.soli.android.data.DEFAULT_BASE_URL
import app.soli.android.data.DmConversation
import app.soli.android.data.DmMessage
import app.soli.android.data.Entitlement
import app.soli.android.data.Friend
import app.soli.android.data.FriendRequest
import app.soli.android.data.Gateway
import app.soli.android.data.GatewayEvent
import app.soli.android.data.Guild
import app.soli.android.data.MandatoryUpdateInfo
import app.soli.android.data.Message
import app.soli.android.data.Payment
import app.soli.android.data.Plan
import app.soli.android.data.UpdateLevel
import app.soli.android.data.UserSearchResult
import app.soli.android.data.SessionStore
import app.soli.android.data.User
import app.soli.android.data.Version
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.security.MessageDigest

data class UiState(
    val booting: Boolean = true,
    val baseUrl: String = DEFAULT_BASE_URL,
    /** "system", "dark" ou "light" (salvo no DataStore). */
    val themeMode: String = "system",
    val token: String? = null,
    val user: User? = null,
    val entitlements: List<Entitlement> = emptyList(),
    val guilds: List<Guild> = emptyList(),
    val selectedGuildId: String? = null,
    val selectedChannelId: String? = null,
    val messages: List<Message> = emptyList(),
    val loadingMessages: Boolean = false,
    val hasMoreMessages: Boolean = true,
    val typingUsers: List<String> = emptyList(),
    val unread: Map<String, Int> = emptyMap(),
    // Amigos e DMs
    val friends: List<Friend> = emptyList(),
    val incomingRequests: List<FriendRequest> = emptyList(),
    val outgoingRequests: List<FriendRequest> = emptyList(),
    val userSearch: List<UserSearchResult> = emptyList(),
    val searchLoading: Boolean = false,
    val dms: List<DmConversation> = emptyList(),
    val openDmId: String? = null,
    val dmMessages: List<DmMessage> = emptyList(),
    val loadingDmMessages: Boolean = false,
    val hasMoreDmMessages: Boolean = true,
    val dmTyping: String? = null,
    val dmUnread: Map<String, Int> = emptyMap(),
    // Atualizações e compatibilidade do app
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    val updateInfo: AppVersion? = null,
    val checkingUpdate: Boolean = false,
    val showUpdateDialog: Boolean = false,
    val downloadingUpdate: Boolean = false,
    val downloadProgress: Int = 0,
    /** Manifesto central (GitHub): endereço atual do servidor + regras de versão. */
    val manifest: AppManifest? = null,
    /** true depois de tentar buscar o manifesto (mesmo que tenha falhado). */
    val manifestChecked: Boolean = false,
    /** Nível da atualização diante de latest/recommended/minimum. */
    val updateLevel: UpdateLevel = UpdateLevel.UP_TO_DATE,
    /** Quando != null, o app está abaixo da versão mínima e é bloqueado. */
    val mandatoryUpdate: MandatoryUpdateInfo? = null,
    /** O servidor não respondeu (rede/túnel caiu). */
    val serverOffline: Boolean = false,
    val plans: List<Plan> = emptyList(),
    val myPayments: List<Payment> = emptyList(),
    val adminPayments: List<Payment> = emptyList(),
    val activePayment: Payment? = null,
    val inviteCode: String? = null,
    val savingPermissions: Boolean = false,
    val connected: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val toast: String? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SessionStore(app)
    private val api = Api()
    private val gateway = Gateway(api)
    private val json = Json { ignoreUnknownKeys = true }
    private val typingJobs = mutableMapOf<String, Job>()
    private var dmTypingJob: Job? = null
    private var searchJob: Job? = null
    private var updateCheckDone = false
    val updateAvailable: Boolean
        get() = (_state.value.updateInfo?.versionCode ?: 0) > BuildConfig.VERSION_CODE

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            bootstrap()
        }
        viewModelScope.launch {
            // Decodifica os eventos fora da thread principal: o chat não congela
            // quando chega rajada de mensagens (MutableStateFlow é thread-safe).
            gateway.events.collect { event ->
                withContext(Dispatchers.Default) { handleEvent(event) }
            }
        }
        viewModelScope.launch {
            gateway.connected.collect { c -> _state.update { it.copy(connected = c) } }
        }
    }

    // ------------------------- Manifesto e compatibilidade -------------------

    /**
     * Boot do app: restaura a sessão e, antes disso, consulta o manifesto central
     * (GitHub) — que descobre o endereço atual do servidor e as regras de versão.
     * Se o app estiver abaixo da versão mínima, para no estado de atualização
     * obrigatória (nem tenta logar: o servidor recusaria com 426).
     */
    private suspend fun bootstrap() {
        val saved = store.load()
        _state.update { it.copy(baseUrl = saved.baseUrl, themeMode = saved.themeMode) }
        api.configure(saved.baseUrl, saved.token)
        loadManifest(saved)

        if (_state.value.mandatoryUpdate != null) {
            _state.update { it.copy(booting = false) }
            return
        }

        if (saved.token != null) {
            try {
                val me = api.me()
                _state.update {
                    it.copy(
                        token = saved.token,
                        user = me.user,
                        entitlements = me.entitlements,
                        booting = false,
                    )
                }
                afterLogin()
            } catch (e: Exception) {
                if (e is ApiException && e.status == 401) store.clearToken()
                val offline = e !is ApiException
                _state.update { it.copy(booting = false, token = null, user = null, serverOffline = offline) }
            }
        } else {
            _state.update { it.copy(booting = false) }
        }
    }

    /**
     * Busca o manifesto central. Políticas de falha:
     *  - indisponível/inválido → segue o jogo (fallback aberto: NUNCA classifica
     *    como incompatível por falta de informação); as regras chegam depois via
     *    /app/version, que o servidor também informa;
     *  - server_url nova (túnel girou) → o app adota sozinho quando o endereço
     *    salvo era um túnel antigo; endereços locais (127.0.0.1/LAN) são preservados.
     */
    private suspend fun loadManifest(saved: SessionStore.Saved) {
        val manifest = api.fetchManifest()
        _state.update { it.copy(manifestChecked = true) }
        if (manifest == null) return

        val manifestUrl = manifest.serverUrl.trim()
        val savedHost = runCatching { java.net.URI(saved.baseUrl).host }.getOrNull() ?: ""
        if (manifestUrl.isNotEmpty() && savedHost.endsWith(".trycloudflare.com") &&
            normalizeBaseUrl(manifestUrl) != normalizeBaseUrl(saved.baseUrl)
        ) {
            val url = normalizeBaseUrl(manifestUrl)
            api.configure(url, saved.token)
            runCatching { store.saveBaseUrl(url) }
            _state.update { it.copy(baseUrl = url) }
        }

        _state.update { it.copy(manifest = manifest) }
        applyVersionGate(
            latest = manifest.latestClientVersion,
            recommended = manifest.recommendedClientVersion,
            minimum = manifest.minimumClientVersion,
            message = manifest.message?.takeIf { it.isNotBlank() },
            updateUrl = manifest.updateUrl ?: "/app/download",
        )
    }

    /** Classifica a versão instalada diante das regras e aplica o estado (inclusive o bloqueio). */
    private fun applyVersionGate(
        latest: String?,
        recommended: String?,
        minimum: String?,
        message: String? = null,
        updateUrl: String? = "/app/download",
    ) {
        val level = Version.resolveUpdateLevel(BuildConfig.VERSION_NAME, latest, recommended, minimum)
        val mandatory = if (level == UpdateLevel.MANDATORY) {
            MandatoryUpdateInfo(
                installed = BuildConfig.VERSION_NAME,
                minimum = minimum,
                latest = latest,
                updateUrl = updateUrl ?: "/app/download",
                message = message,
            )
        } else {
            null
        }
        _state.update { it.copy(updateLevel = level, mandatoryUpdate = mandatory) }
    }

    /** Reconsulta o manifesto (botão "verificar de novo" da tela obrigatória/erro). */
    fun retryManifest() {
        viewModelScope.launch {
            _state.update { it.copy(booting = true, error = null, manifestChecked = false) }
            bootstrap()
        }
    }

    fun clearServerOffline() {
        _state.update { it.copy(serverOffline = false) }
    }

    // ----------------------------- Autenticação -----------------------------

    fun login(login: String, password: String, baseUrl: String) {
        if (login.isBlank() || password.isBlank()) {
            _state.update { it.copy(error = "Preencha usuário e senha") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val url = normalizeBaseUrl(baseUrl)
                api.configure(url, null)
                val res = api.login(login, password)
                api.configure(url, res.token)
                store.save(url, res.token)
                _state.update {
                    it.copy(loading = false, baseUrl = url, token = res.token, user = res.user, serverOffline = false)
                }
                afterLogin()
            } catch (e: Exception) {
                // 426 do gate de versão: abre a tela de atualização obrigatória.
                if (e is ApiException && e.status == 426) {
                    _state.update { it.copy(loading = false, mandatoryUpdate = mandatoryInfoFrom(e)) }
                    return@launch
                }
                val offline = e !is ApiException
                _state.update {
                    it.copy(
                        loading = false,
                        serverOffline = offline,
                        error = if (offline) null else friendly(e),
                    )
                }
            }
        }
    }

    fun register(username: String, email: String, password: String, displayName: String?, baseUrl: String) {
        if (username.isBlank() || email.isBlank() || password.isBlank()) {
            _state.update { it.copy(error = "Preencha usuário, e-mail e senha") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val url = normalizeBaseUrl(baseUrl)
                api.configure(url, null)
                val res = api.register(username, email, password, displayName)
                api.configure(url, res.token)
                store.save(url, res.token)
                _state.update {
                    it.copy(loading = false, baseUrl = url, token = res.token, user = res.user, serverOffline = false)
                }
                afterLogin()
            } catch (e: Exception) {
                // 426 do gate de versão: abre a tela de atualização obrigatória.
                if (e is ApiException && e.status == 426) {
                    _state.update { it.copy(loading = false, mandatoryUpdate = mandatoryInfoFrom(e)) }
                    return@launch
                }
                val offline = e !is ApiException
                _state.update {
                    it.copy(
                        loading = false,
                        serverOffline = offline,
                        error = if (offline) null else friendly(e),
                    )
                }
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            runCatching { api.logout() }
            gateway.disconnect()
            store.clearToken()
            api.configure(_state.value.baseUrl, null)
            // Manifesto e regras de compatibilidade sobrevivem ao logout:
            // são do app, não da sessão.
            _state.value = UiState(
                baseUrl = _state.value.baseUrl,
                themeMode = _state.value.themeMode,
                manifest = _state.value.manifest,
                manifestChecked = _state.value.manifestChecked,
                updateLevel = _state.value.updateLevel,
                mandatoryUpdate = _state.value.mandatoryUpdate,
                booting = false,
            )
        }
    }

    /** "system", "dark" ou "light": aplica na hora e guarda para as próximas aberturas. */
    fun setThemeMode(mode: String) {
        if (mode != "system" && mode != "dark" && mode != "light") return
        _state.update { it.copy(themeMode = mode) }
        viewModelScope.launch { runCatching { store.saveThemeMode(mode) } }
    }

    private suspend fun afterLogin() {
        gateway.connect()
        try {
            val me = api.me()
            _state.update { it.copy(user = me.user, entitlements = me.entitlements) }
            loadGuilds()
            runCatching { refreshSocial() }
            checkForUpdate(silent = true)
        } catch (e: Exception) {
            showError(e)
        }
    }

    // ------------------------------- Servidores -----------------------------

    private suspend fun loadGuilds() {
        val res = api.guilds()
        _state.update { it.copy(guilds = res.guilds) }
        val current = _state.value.selectedGuildId
        if (current == null || res.guilds.none { it.id == current }) {
            res.guilds.firstOrNull()?.let { selectGuild(it.id) }
        }
    }

    fun selectGuild(id: String) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    selectedGuildId = id,
                    selectedChannelId = null,
                    messages = emptyList(),
                    typingUsers = emptyList(),
                )
            }
            try {
                val res = api.guild(id)
                _state.update { s ->
                    s.copy(guilds = s.guilds.map { if (it.id == id) res.guild else it })
                }
                res.guild.channels.firstOrNull()?.let { selectChannel(it.id) }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    private fun refreshSelectedGuild() {
        val id = _state.value.selectedGuildId ?: return
        viewModelScope.launch {
            val res = runCatching { api.guild(id) }.getOrNull() ?: return@launch
            var selectFirst: String? = null
            _state.update { s ->
                val visible = res.guild.channels
                val stillVisible =
                    s.selectedChannelId != null && visible.any { it.id == s.selectedChannelId }
                if (!stillVisible) selectFirst = visible.firstOrNull()?.id
                s.copy(
                    guilds = s.guilds.map { if (it.id == id) res.guild else it },
                    // Se o canal aberto deixou de ser visível (ou foi restrito), sai dele.
                    selectedChannelId = if (stillVisible) s.selectedChannelId else null,
                    messages = if (stillVisible) s.messages else emptyList(),
                    typingUsers = if (stillVisible) s.typingUsers else emptyList(),
                )
            }
            selectFirst?.let { selectChannel(it) }
        }
    }

    fun createGuild(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            try {
                val g = api.createGuild(name.trim()).guild
                _state.update {
                    it.copy(
                        guilds = it.guilds + g,
                        toast = "Servidor criado! Convite: ${g.inviteCode ?: "-"}",
                    )
                }
                selectGuild(g.id)
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun joinInvite(code: String) {
        val c = code.trim().lowercase().substringAfterLast("/")
        if (c.isBlank()) return
        viewModelScope.launch {
            try {
                val g = api.joinInvite(c).guild
                _state.update { s ->
                    s.copy(
                        guilds = if (s.guilds.any { it.id == g.id }) s.guilds else s.guilds + g,
                        toast = "Você entrou em ${g.name}",
                    )
                }
                selectGuild(g.id)
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun createChannel(name: String) {
        val guildId = _state.value.selectedGuildId ?: return
        if (name.isBlank()) return
        viewModelScope.launch {
            try {
                val ch = api.createChannel(guildId, name.trim()).channel
                _state.update { s ->
                    s.copy(
                        guilds = s.guilds.map { g ->
                            if (g.id == guildId && g.channels.none { it.id == ch.id }) {
                                g.copy(channels = g.channels + ch)
                            } else g
                        },
                        toast = "Canal #${ch.name} criado",
                    )
                }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun createInvite() {
        val guildId = _state.value.selectedGuildId ?: return
        viewModelScope.launch {
            try {
                _state.update { it.copy(inviteCode = api.createInvite(guildId).code) }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun clearInviteCode() {
        _state.update { it.copy(inviteCode = null) }
    }

    // --------------------------------- Cargos -------------------------------

    fun createRole(name: String, color: String, manageMessages: Boolean = false) {
        val guildId = _state.value.selectedGuildId ?: return
        if (name.isBlank()) return
        viewModelScope.launch {
            try {
                val res = api.createRole(guildId, name.trim(), color, manageMessages)
                _state.update { s ->
                    s.copy(
                        guilds = s.guilds.map { g ->
                            if (g.id == guildId && g.roles.none { it.id == res.role.id }) {
                                g.copy(roles = g.roles + res.role, roleLimit = res.roleLimit ?: g.roleLimit)
                            } else g
                        },
                        toast = "Cargo \"${res.role.name}\" criado",
                    )
                }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    /** Liga/desliga "pode apagar mensagens de outros" em um cargo. */
    fun setRoleManageMessages(roleId: String, manageMessages: Boolean) {
        val guildId = _state.value.selectedGuildId ?: return
        viewModelScope.launch {
            try {
                val res = api.updateRoleManageMessages(roleId, manageMessages)
                _state.update { s ->
                    s.copy(
                        guilds = s.guilds.map { g ->
                            if (g.id != guildId) g
                            else g.copy(
                                roles = g.roles.map { if (it.id == roleId) res.role else it },
                                members = g.members.map { m ->
                                    m.copy(roles = m.roles.map { if (it.id == roleId) res.role else it })
                                },
                            )
                        },
                    )
                }
                // Recalcula os canais: a permissão efetiva pode ter mudado.
                refreshSelectedGuild()
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    /** Ajusta uma exceção de permissão do canal (cargo ou "@todos"). */
    fun setChannelOverwrite(channelId: String, targetId: String, allow: Int, deny: Int) {
        val guildId = _state.value.selectedGuildId ?: return
        if (_state.value.savingPermissions) return
        viewModelScope.launch {
            _state.update { it.copy(savingPermissions = true) }
            try {
                val res = api.setChannelOverwrite(channelId, targetId, allow, deny)
                _state.update { s ->
                    s.copy(
                        savingPermissions = false,
                        guilds = s.guilds.map { g ->
                            if (g.id != guildId) g
                            else g.copy(
                                channels = g.channels.map { if (it.id == channelId) res.channel else it },
                            )
                        },
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(savingPermissions = false) }
                showError(e)
            }
        }
    }

    fun deleteRole(roleId: String) {
        val guildId = _state.value.selectedGuildId ?: return
        viewModelScope.launch {
            try {
                api.deleteRole(roleId)
                _state.update { s ->
                    s.copy(
                        guilds = s.guilds.map { g ->
                            if (g.id == guildId) {
                                g.copy(
                                    roles = g.roles.filterNot { it.id == roleId },
                                    members = g.members.map { m ->
                                        m.copy(roles = m.roles.filterNot { it.id == roleId })
                                    },
                                )
                            } else g
                        },
                        toast = "Cargo apagado",
                    )
                }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun toggleMemberRole(userId: String, roleId: String, assign: Boolean) {
        val guildId = _state.value.selectedGuildId ?: return
        viewModelScope.launch {
            try {
                val res = if (assign) api.assignRole(guildId, userId, roleId)
                else api.removeRole(guildId, userId, roleId)
                _state.update { s ->
                    s.copy(
                        guilds = s.guilds.map { g ->
                            if (g.id == guildId) {
                                g.copy(
                                    members = g.members.map { m ->
                                        if (m.id == userId) m.copy(roles = res.roles) else m
                                    },
                                )
                            } else g
                        },
                    )
                }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    // ------------------------------- Mensagens ------------------------------

    fun selectChannel(id: String) {
        _state.update {
            it.copy(
                selectedChannelId = id,
                messages = emptyList(),
                hasMoreMessages = true,
                typingUsers = emptyList(),
                unread = it.unread - id,
            )
        }
        viewModelScope.launch {
            _state.update { it.copy(loadingMessages = true) }
            try {
                val res = api.messages(id, limit = 50)
                if (_state.value.selectedChannelId == id) {
                    _state.update {
                        it.copy(
                            messages = res.messages,
                            hasMoreMessages = res.messages.size >= 50,
                            loadingMessages = false,
                        )
                    }
                }
            } catch (e: Exception) {
                _state.update { it.copy(loadingMessages = false) }
                showError(e)
            }
        }
    }

    fun loadOlderMessages() {
        val s = _state.value
        val channelId = s.selectedChannelId ?: return
        val oldest = s.messages.firstOrNull()?.id ?: return
        if (s.loadingMessages || !s.hasMoreMessages) return
        viewModelScope.launch {
            _state.update { it.copy(loadingMessages = true) }
            try {
                val res = api.messages(channelId, before = oldest, limit = 50)
                _state.update { st ->
                    if (st.selectedChannelId != channelId) st
                    else st.copy(
                        messages = res.messages + st.messages,
                        hasMoreMessages = res.messages.size >= 50,
                        loadingMessages = false,
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(loadingMessages = false) }
                showError(e)
            }
        }
    }

    private fun nextLocalId(): String =
        "local-${System.currentTimeMillis()}-${(1000..9999).random()}"

    /**
     * Envia com eco local (a mensagem aparece na hora como "enviando…").
     * Se falhar, fica marcada como "falhou" e pode ser reenviada tocando nela.
     */
    fun sendMessage(text: String, image: Pair<ByteArray, String>?) {
        val s = _state.value
        val channelId = s.selectedChannelId ?: return
        val me = s.user ?: return
        if (text.isBlank() && image == null) return
        val localId = nextLocalId()
        val echo = Message(
            id = localId,
            channelId = channelId,
            author = Author(id = me.id, username = me.username, displayName = me.displayName),
            content = text,
            createdAt = System.currentTimeMillis(),
            pending = true,
            localImage = image?.first,
            localImageMime = image?.second,
        )
        _state.update { st ->
            if (st.selectedChannelId == channelId) st.copy(messages = st.messages + echo) else st
        }
        viewModelScope.launch {
            try {
                val attachmentUrl = image?.let { uploadImage(it) }
                val res = api.sendMessage(channelId, text, attachmentUrl)
                // Troca o eco local pela mensagem do servidor em uma única atualização.
                _state.update { st ->
                    if (st.selectedChannelId != channelId) st
                    else {
                        val rest = st.messages.filterNot { it.id == localId }
                        val merged = if (rest.any { it.id == res.message.id }) rest else rest + res.message
                        st.copy(messages = merged)
                    }
                }
            } catch (e: Exception) {
                _state.update { st ->
                    st.copy(
                        messages = st.messages.map {
                            if (it.id == localId) it.copy(pending = false, failed = true) else it
                        },
                    )
                }
                showError(e)
            }
        }
    }

    fun retryMessage(id: String) {
        val msg = _state.value.messages.firstOrNull { it.id == id } ?: return
        if (!msg.failed) return
        _state.update { st -> st.copy(messages = st.messages.filterNot { it.id == id }) }
        if (_state.value.selectedChannelId == msg.channelId) {
            sendMessage(msg.content, msg.localImage?.let { it to (msg.localImageMime ?: "image/jpeg") })
        }
    }

    private suspend fun uploadImage(image: Pair<ByteArray, String>): String {
        val ext = when (image.second) {
            "image/png" -> "png"
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        return api.upload(image.first, image.second, "foto.$ext").url
    }

    fun deleteMessage(id: String) {
        viewModelScope.launch {
            try {
                api.deleteMessage(id)
                _state.update { s -> s.copy(messages = s.messages.filterNot { it.id == id }) }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    /** Edita o texto de uma mensagem própria (o servidor marca como editada). */
    fun editMessage(id: String, content: String) {
        val text = content.trim()
        if (text.isEmpty()) return
        viewModelScope.launch {
            try {
                replaceMessage(api.editMessage(id, text).message)
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    /** Liga/desliga a reação do usuário em uma mensagem do canal. */
    fun toggleReaction(id: String, emoji: String) {
        viewModelScope.launch {
            try {
                replaceMessage(api.toggleMessageReaction(id, emoji).message)
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    private fun replaceMessage(msg: Message) {
        _state.update { s ->
            if (msg.channelId != s.selectedChannelId) s
            else s.copy(messages = s.messages.map { if (it.id == msg.id) msg else it })
        }
    }

    fun sendTyping() {
        val channelId = _state.value.selectedChannelId ?: return
        gateway.sendTyping(channelId)
    }

    private fun appendMessage(msg: Message) {
        _state.update { s ->
            when {
                s.messages.any { it.id == msg.id } -> s
                msg.channelId == s.selectedChannelId -> s.copy(messages = s.messages + msg)
                msg.author.id == s.user?.id -> s
                else -> s.copy(unread = s.unread + (msg.channelId to ((s.unread[msg.channelId] ?: 0) + 1)))
            }
        }
    }

    // ------------------------------ Amigos e DMs ----------------------------

    private suspend fun refreshSocial() {
        val f = api.friends()
        val d = api.dms()
        _state.update { s ->
            s.copy(
                friends = f.friends,
                incomingRequests = f.incoming,
                outgoingRequests = f.outgoing,
                dms = d.dms,
            )
        }
    }

    fun loadFriends() {
        viewModelScope.launch {
            try {
                refreshSocial()
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    /** Busca usuários com um pequeno atraso (debounce) para não disparar a cada tecla. */
    fun searchUsers(query: String) {
        searchJob?.cancel()
        val q = query.trim().removePrefix("@")
        if (q.isEmpty()) {
            _state.update { it.copy(userSearch = emptyList(), searchLoading = false) }
            return
        }
        searchJob = viewModelScope.launch {
            _state.update { it.copy(searchLoading = true, userSearch = emptyList()) }
            delay(250)
            try {
                val res = api.searchUsers(q)
                _state.update { it.copy(userSearch = res.users, searchLoading = false) }
            } catch (e: Exception) {
                _state.update { it.copy(searchLoading = false) }
                showError(e)
            }
        }
    }

    fun sendFriendRequest(username: String) {
        val name = username.trim().removePrefix("@")
        if (name.isEmpty()) return
        viewModelScope.launch {
            try {
                val res = api.sendFriendRequest(name)
                val target = res.friendship.user
                _state.update { s ->
                    s.copy(
                        toast = if (res.autoAccepted) {
                            "Pedido aceito! Vocês agora são amigos."
                        } else {
                            "Pedido enviado para @${target.username}."
                        },
                        userSearch = s.userSearch.map {
                            if (it.id == target.id) {
                                it.copy(relation = if (res.autoAccepted) "friend" else "outgoing")
                            } else it
                        },
                    )
                }
                refreshSocial()
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun acceptFriendRequest(id: String) {
        viewModelScope.launch {
            try {
                api.acceptFriendRequest(id)
                _state.update { it.copy(toast = "Agora vocês são amigos!") }
                refreshSocial()
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun declineFriendRequest(id: String, wasOutgoing: Boolean = false) {
        viewModelScope.launch {
            try {
                api.declineFriendRequest(id)
                _state.update { it.copy(toast = if (wasOutgoing) "Pedido cancelado." else "Pedido recusado.") }
                refreshSocial()
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun removeFriend(userId: String) {
        viewModelScope.launch {
            try {
                api.removeFriend(userId)
                _state.update { s ->
                    s.copy(
                        friends = s.friends.filterNot { it.id == userId },
                        toast = "Amizade desfeita.",
                    )
                }
                refreshSocial()
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    /** Abre (ou cria) a conversa direta com um amigo e entra nela. */
    fun openDmWithUser(userId: String) {
        viewModelScope.launch {
            try {
                val dm = api.openDm(userId).dm
                _state.update { s ->
                    s.copy(dms = listOf(dm) + s.dms.filterNot { it.id == dm.id })
                }
                openDm(dm.id)
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun openDm(dmId: String) {
        dmTypingJob?.cancel()
        _state.update {
            it.copy(
                openDmId = dmId,
                dmMessages = emptyList(),
                hasMoreDmMessages = true,
                dmTyping = null,
                dmUnread = it.dmUnread - dmId,
                loadingDmMessages = true,
            )
        }
        viewModelScope.launch {
            try {
                val res = api.dmMessages(dmId, limit = 50)
                if (_state.value.openDmId == dmId) {
                    _state.update {
                        it.copy(
                            dmMessages = res.messages,
                            hasMoreDmMessages = res.messages.size >= 50,
                            loadingDmMessages = false,
                        )
                    }
                }
            } catch (e: Exception) {
                _state.update { it.copy(loadingDmMessages = false) }
                showError(e)
            }
        }
    }

    fun closeDm() {
        dmTypingJob?.cancel()
        _state.update { it.copy(openDmId = null, dmMessages = emptyList(), dmTyping = null) }
    }

    fun loadOlderDmMessages() {
        val s = _state.value
        val dmId = s.openDmId ?: return
        val oldest = s.dmMessages.firstOrNull()?.id ?: return
        if (s.loadingDmMessages || !s.hasMoreDmMessages) return
        viewModelScope.launch {
            _state.update { it.copy(loadingDmMessages = true) }
            try {
                val res = api.dmMessages(dmId, before = oldest, limit = 50)
                _state.update { st ->
                    if (st.openDmId != dmId) st
                    else st.copy(
                        dmMessages = res.messages + st.dmMessages,
                        hasMoreDmMessages = res.messages.size >= 50,
                        loadingDmMessages = false,
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(loadingDmMessages = false) }
                showError(e)
            }
        }
    }

    fun sendDm(dmId: String, text: String, image: Pair<ByteArray, String>?) {
        val s = _state.value
        val me = s.user ?: return
        if (text.isBlank() && image == null) return
        val localId = nextLocalId()
        val echo = DmMessage(
            id = localId,
            dmId = dmId,
            author = Author(id = me.id, username = me.username, displayName = me.displayName),
            content = text,
            createdAt = System.currentTimeMillis(),
            pending = true,
            localImage = image?.first,
            localImageMime = image?.second,
        )
        _state.update { st ->
            if (st.openDmId == dmId) st.copy(dmMessages = st.dmMessages + echo) else st
        }
        viewModelScope.launch {
            try {
                val attachmentUrl = image?.let { uploadImage(it) }
                val res = api.sendDmMessage(dmId, text, attachmentUrl)
                _state.update { st ->
                    var next = st
                    if (next.openDmId == dmId) {
                        val rest = next.dmMessages.filterNot { it.id == localId }
                        val merged = if (rest.any { it.id == res.message.id }) rest else rest + res.message
                        next = next.copy(dmMessages = merged)
                    }
                    withDmMessage(next, res.message)
                }
            } catch (e: Exception) {
                _state.update { st ->
                    st.copy(
                        dmMessages = st.dmMessages.map {
                            if (it.id == localId) it.copy(pending = false, failed = true) else it
                        },
                    )
                }
                showError(e)
            }
        }
    }

    fun retryDmMessage(id: String) {
        val s = _state.value
        val msg = s.dmMessages.firstOrNull { it.id == id } ?: return
        if (!msg.failed) return
        _state.update { st -> st.copy(dmMessages = st.dmMessages.filterNot { it.id == id }) }
        if (_state.value.openDmId == msg.dmId) {
            sendDm(msg.dmId, msg.content, msg.localImage?.let { it to (msg.localImageMime ?: "image/jpeg") })
        }
    }

    fun deleteDmMessage(id: String) {
        viewModelScope.launch {
            try {
                api.deleteDmMessage(id)
                _state.update { s -> s.copy(dmMessages = s.dmMessages.filterNot { it.id == id }) }
                runCatching { refreshSocial() }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun editDmMessage(id: String, content: String) {
        val text = content.trim()
        if (text.isEmpty()) return
        viewModelScope.launch {
            try {
                replaceDmMessage(api.editDmMessage(id, text).message)
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun toggleDmReaction(id: String, emoji: String) {
        viewModelScope.launch {
            try {
                replaceDmMessage(api.toggleDmReaction(id, emoji).message)
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    private fun replaceDmMessage(msg: DmMessage) {
        _state.update { s ->
            val messages =
                if (msg.dmId == s.openDmId) s.dmMessages.map { if (it.id == msg.id) msg else it }
                else s.dmMessages
            val dms = s.dms.map { d ->
                if (d.id == msg.dmId && d.lastMessage?.id == msg.id) d.copy(lastMessage = msg) else d
            }
            s.copy(dmMessages = messages, dms = dms)
        }
    }

    fun sendDmTyping(dmId: String) {
        gateway.sendDmTyping(dmId)
    }

    private fun withDmMessage(s: UiState, msg: DmMessage): UiState {
        var changed = false
        val updated = s.dms.map { d ->
            if (d.id == msg.dmId) {
                val cur = d.lastMessage
                if (cur == null || msg.id > cur.id) {
                    changed = true
                    d.copy(lastMessage = msg)
                } else d
            } else d
        }
        if (!changed) return s
        val sorted = updated.sortedByDescending { it.lastMessage?.createdAt ?: it.createdAt }
        return s.copy(dms = sorted)
    }

    private fun appendDmMessage(msg: DmMessage) {
        if (_state.value.dms.none { it.id == msg.dmId }) {
            // Primeira mensagem de uma conversa que ainda não estava na lista.
            viewModelScope.launch { runCatching { refreshSocial() } }
        }
        _state.update { s ->
            var st = withDmMessage(s, msg)
            if (st.dmMessages.any { it.id == msg.id }) return@update st
            st = if (msg.dmId == st.openDmId) {
                st.copy(dmMessages = st.dmMessages + msg)
            } else if (msg.author.id != st.user?.id) {
                st.copy(dmUnread = st.dmUnread + (msg.dmId to ((st.dmUnread[msg.dmId] ?: 0) + 1)))
            } else st
            st
        }
    }

    // --------------------------------- Loja / Pix ---------------------------

    fun loadStore() {
        viewModelScope.launch {
            try {
                val plans = api.plans().plans
                val mine = api.myPayments().payments
                val ent = api.entitlements().entitlements
                _state.update { it.copy(plans = plans, myPayments = mine, entitlements = ent) }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun startPayment(planCode: String) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            try {
                val p = api.createPayment(planCode).payment
                _state.update { s ->
                    s.copy(
                        loading = false,
                        activePayment = p,
                        myPayments = listOf(p) + s.myPayments.filterNot { it.id == p.id },
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false) }
                showError(e)
            }
        }
    }

    fun refreshActivePayment() {
        val id = _state.value.activePayment?.id ?: return
        viewModelScope.launch {
            try {
                val mine = api.myPayments().payments
                val fresh = mine.firstOrNull { it.id == id }
                _state.update { s ->
                    s.copy(
                        myPayments = mine,
                        activePayment = if (fresh != null && s.activePayment?.id == id) {
                            s.activePayment.copy(status = fresh.status, paidAt = fresh.paidAt)
                        } else s.activePayment,
                        toast = if (fresh?.status == "pending") {
                            "Ainda aguardando confirmação do administrador."
                        } else s.toast,
                    )
                }
                if (fresh?.status == "paid") {
                    val me = api.me()
                    _state.update { it.copy(entitlements = me.entitlements) }
                }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun dismissPayment() {
        _state.update { it.copy(activePayment = null) }
    }

    // --------------------------------- Admin --------------------------------

    fun loadAdmin() {
        viewModelScope.launch {
            try {
                _state.update { it.copy(adminPayments = api.adminPayments().payments) }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun confirmPayment(id: String) {
        viewModelScope.launch {
            try {
                val res = api.confirmPayment(id)
                _state.update { s ->
                    s.copy(
                        adminPayments = s.adminPayments.map {
                            if (it.id == id) it.copy(status = res.payment.status, paidAt = res.payment.paidAt) else it
                        },
                        toast = if (res.alreadyPaid) "Esse pagamento já tinha sido confirmado."
                        else "Pagamento confirmado e benefício liberado!",
                    )
                }
                loadAdmin()
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun cancelPayment(id: String) {
        viewModelScope.launch {
            try {
                api.cancelPayment(id)
                _state.update { s ->
                    s.copy(
                        adminPayments = s.adminPayments.map { if (it.id == id) it.copy(status = "canceled") else it },
                        toast = "Cobrança cancelada.",
                    )
                }
                loadAdmin()
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    // ------------------------------ Atualizações ----------------------------

    /**
     * Consulta /app/version e compara com a versão instalada.
     * Na primeira verificação da sessão (ou quando chamada manualmente) abre o diálogo
     * de atualização se houver versão mais nova.
     */
    fun checkForUpdate(silent: Boolean = true) {
        if (_state.value.checkingUpdate) return
        viewModelScope.launch {
            _state.update { it.copy(checkingUpdate = true) }
            try {
                val info = api.appVersion()
                // Regras de compatibilidade informadas pelo próprio servidor
                // (fallback quando o manifesto não respondeu).
                applyVersionGate(info.version, info.recommendedClientVersion, info.minimumClientVersion)
                val available = info.versionCode > BuildConfig.VERSION_CODE &&
                    _state.value.mandatoryUpdate == null
                val autoOpen = available && (!updateCheckDone || !silent)
                _state.update { s ->
                    s.copy(
                        updateInfo = info,
                        checkingUpdate = false,
                        showUpdateDialog = if (autoOpen) true else s.showUpdateDialog,
                        toast = if (!silent) {
                            if (available) "Nova versão ${info.version} disponível!"
                            else "Você já está na versão mais recente (${BuildConfig.VERSION_NAME})."
                        } else s.toast,
                    )
                }
                updateCheckDone = true
            } catch (e: Exception) {
                _state.update { it.copy(checkingUpdate = false) }
                if (!silent) showError(e)
            }
        }
    }

    fun openUpdateDialog() {
        if (_state.value.updateInfo == null) {
            checkForUpdate(silent = false)
        } else {
            _state.update { it.copy(showUpdateDialog = true) }
        }
    }

    fun closeUpdateDialog() {
        _state.update { it.copy(showUpdateDialog = false) }
    }

    /** Baixa o APK novo do servidor, confere o SHA-256 e abre o instalador do Android. */
    fun downloadAndInstallUpdate() {
        val info = _state.value.updateInfo ?: return
        if (_state.value.downloadingUpdate) return
        val url = info.apkUrl
        if (url == null) {
            _state.update {
                it.copy(toast = "O APK da versão ${info.version} ainda não foi publicado no servidor.")
            }
            return
        }
        val app = getApplication<Application>()
        viewModelScope.launch {
            _state.update { it.copy(downloadingUpdate = true, downloadProgress = 0) }
            try {
                val dir = File(app.cacheDir, "updates").apply { mkdirs() }
                val file = File(dir, "soli-${info.version}.apk")
                api.download(url, file) { pct -> _state.update { it.copy(downloadProgress = pct) } }
                if (info.sha256 != null && !info.sha256.equals(sha256Hex(file), ignoreCase = true)) {
                    file.delete()
                    throw IllegalStateException("O arquivo baixado está corrompido (hash diferente). Tente de novo.")
                }
                _state.update {
                    it.copy(
                        downloadingUpdate = false,
                        downloadProgress = 100,
                        toast = "Download concluído. Confirme a instalação na tela que abrir.",
                    )
                }
                launchInstaller(app, file)
            } catch (e: Exception) {
                _state.update { it.copy(downloadingUpdate = false) }
                showError(e)
            }
        }
    }

    private fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun launchInstaller(app: Application, apk: File) {
        try {
            val uri: Uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", apk)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(intent)
        } catch (e: Exception) {
            showError(IllegalStateException("Não foi possível abrir o instalador: ${e.message}"))
        }
    }

    /**
     * Fluxo da tela de atualização obrigatória: garante as informações do APK
     * (as rotas de atualização são liberadas pelo gate) e usa o mesmo download
     * + instalador do diálogo normal, com verificação de SHA-256.
     */
    fun downloadMandatoryUpdate() {
        if (_state.value.downloadingUpdate) return
        viewModelScope.launch {
            try {
                if (_state.value.updateInfo == null) {
                    val info = api.appVersion()
                    _state.update { it.copy(updateInfo = info) }
                }
                downloadAndInstallUpdate()
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    // ------------------------------- Gateway --------------------------------

    private fun handleEvent(event: GatewayEvent) {
        when (event.type) {
            "message.create" -> {
                runCatching { json.decodeFromJsonElement<Message>(event.data) }
                    .getOrNull()?.let { appendMessage(it) }
            }

            "message.update" -> {
                runCatching { json.decodeFromJsonElement<Message>(event.data) }
                    .getOrNull()?.let { replaceMessage(it) }
            }

            "message.delete" -> {
                val id = (event.data as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull ?: return
                _state.update { s -> s.copy(messages = s.messages.filterNot { it.id == id }) }
            }

            "channel.create" -> {
                val ch = runCatching { json.decodeFromJsonElement<Channel>(event.data) }.getOrNull() ?: return
                _state.update { s ->
                    s.copy(
                        guilds = s.guilds.map { g ->
                            if (g.id == ch.guildId && g.channels.none { it.id == ch.id }) {
                                g.copy(channels = g.channels + ch)
                            } else g
                        },
                    )
                }
            }

            "member.join", "member.leave", "member.update", "role.create", "role.delete" -> {
                val guildId = (event.data as? JsonObject)?.get("guildId")?.jsonPrimitive?.contentOrNull
                if (guildId != null && guildId == _state.value.selectedGuildId) refreshSelectedGuild()
            }

            // Cargos/permissões mudaram: recarrega canais (com as permissões novas) e o resto do servidor.
            "guild.refresh" -> {
                val guildId = (event.data as? JsonObject)?.get("guildId")?.jsonPrimitive?.contentOrNull
                if (guildId != null && guildId == _state.value.selectedGuildId) refreshSelectedGuild()
            }

            "typing.start" -> {
                val obj = event.data as? JsonObject ?: return
                val channelId = obj["channelId"]?.jsonPrimitive?.contentOrNull ?: return
                val userId = obj["userId"]?.jsonPrimitive?.contentOrNull ?: return
                val s = _state.value
                if (channelId != s.selectedChannelId || userId == s.user?.id) return
                val name = s.guilds.firstOrNull { it.id == s.selectedGuildId }
                    ?.members?.firstOrNull { it.id == userId }?.displayName ?: "Alguém"
                _state.update { it.copy(typingUsers = (it.typingUsers - name) + name) }
                typingJobs[name]?.cancel()
                typingJobs[name] = viewModelScope.launch {
                    delay(4000)
                    _state.update { it.copy(typingUsers = it.typingUsers - name) }
                }
            }

            "friends.update" -> {
                viewModelScope.launch { runCatching { refreshSocial() } }
            }

            "dm.message.create" -> {
                runCatching { json.decodeFromJsonElement<DmMessage>(event.data) }
                    .getOrNull()?.let { appendDmMessage(it) }
            }

            "dm.message.update" -> {
                runCatching { json.decodeFromJsonElement<DmMessage>(event.data) }
                    .getOrNull()?.let { replaceDmMessage(it) }
            }

            "dm.message.delete" -> {
                val obj = event.data as? JsonObject ?: return
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return
                _state.update { s -> s.copy(dmMessages = s.dmMessages.filterNot { it.id == id }) }
                viewModelScope.launch { runCatching { refreshSocial() } }
            }

            "dm.typing" -> {
                val obj = event.data as? JsonObject ?: return
                val dmId = obj["dmId"]?.jsonPrimitive?.contentOrNull ?: return
                val userId = obj["userId"]?.jsonPrimitive?.contentOrNull ?: return
                val s = _state.value
                if (dmId != s.openDmId || userId == s.user?.id) return
                val name = s.dms.firstOrNull { it.id == dmId }?.user?.displayName ?: "Alguém"
                _state.update { it.copy(dmTyping = name) }
                dmTypingJob?.cancel()
                dmTypingJob = viewModelScope.launch {
                    delay(4000)
                    _state.update { if (it.openDmId == dmId) it.copy(dmTyping = null) else it }
                }
            }

            "payment.update" -> {
                val p = runCatching { json.decodeFromJsonElement<Payment>(event.data) }.getOrNull() ?: return
                _state.update { s ->
                    s.copy(
                        myPayments = s.myPayments.map {
                            if (it.id == p.id) it.copy(status = p.status, paidAt = p.paidAt) else it
                        },
                        activePayment = if (s.activePayment?.id == p.id) {
                            s.activePayment.copy(status = p.status, paidAt = p.paidAt)
                        } else s.activePayment,
                        toast = if (p.status == "paid") "Pagamento confirmado! Benefício liberado." else s.toast,
                    )
                }
                if (p.status == "paid") {
                    viewModelScope.launch {
                        runCatching { api.me() }.getOrNull()?.let { me ->
                            _state.update { it.copy(entitlements = me.entitlements) }
                        }
                    }
                }
            }
        }
    }

    // -------------------------------- Utilidades ----------------------------

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun clearToast() {
        _state.update { it.copy(toast = null) }
    }

    private fun showError(e: Throwable) {
        // O servidor rejeitou a versão (426): em vez de snackbar, abre a tela
        // de atualização obrigatória — o cliente não confia só em si mesmo.
        if (e is ApiException && e.status == 426) {
            _state.update { it.copy(mandatoryUpdate = mandatoryInfoFrom(e), error = null) }
            return
        }
        _state.update { it.copy(error = friendly(e)) }
    }

    private fun mandatoryInfoFrom(e: ApiException) = MandatoryUpdateInfo(
        installed = e.installedVersion ?: BuildConfig.VERSION_NAME,
        minimum = e.minimumVersion,
        latest = null,
        updateUrl = e.updateUrl ?: "/app/download",
        message = e.message,
    )

    private fun friendly(e: Throwable): String = when (e) {
        is ApiException -> e.message ?: "Erro ${e.status}"
        is IOException -> "Não foi possível conectar ao servidor. Ele está rodando?"
        else -> e.message ?: "Erro inesperado"
    }

    private fun normalizeBaseUrl(raw: String): String {
        var url = raw.trim().ifEmpty { DEFAULT_BASE_URL }
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "http://$url"
        return url.trimEnd('/')
    }

    companion object {
        fun factory(app: Application) = viewModelFactory {
            initializer { AppViewModel(app) }
        }
    }
}
