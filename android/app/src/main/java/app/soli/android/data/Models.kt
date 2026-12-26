package app.soli.android.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class User(
    val id: String,
    val username: String,
    val displayName: String,
    val isAdmin: Boolean = false,
    val isBot: Boolean = false,
)

@Serializable
data class Role(
    val id: String,
    val guildId: String,
    val name: String,
    val color: String = "#7C6CFF",
    val position: Int = 0,
    val manageMessages: Boolean = false,
)

/** Bits de permissão por canal (mesmos valores do servidor). */
object ChannelPerms {
    const val VIEW = 1
    const val SEND = 2
    const val ATTACH = 4
    const val MANAGE = 8
    const val EVERYONE = "everyone"
}

@Serializable
data class ChannelOverwrite(
    val targetId: String,
    val allow: Int = 0,
    val deny: Int = 0,
)

@Serializable
data class Member(
    val id: String,
    val username: String,
    val displayName: String,
    val roles: List<Role> = emptyList(),
)

@Serializable
data class AuthResponse(val token: String, val user: User)

@Serializable
data class Entitlement(
    val id: String,
    val planCode: String,
    val planName: String,
    val startsAt: Long,
    val endsAt: Long,
)

@Serializable
data class MeResponse(val user: User, val entitlements: List<Entitlement> = emptyList())

@Serializable
data class Channel(
    val id: String,
    val guildId: String,
    val name: String,
    val type: String = "text",
    val position: Int = 0,
    /** Permissões efetivas do usuário logado neste canal (bits de ChannelPerms). */
    val permissions: Int = 15,
    /** Só vem preenchido para o dono do servidor (para editar na tela de permissões). */
    val overwrites: List<ChannelOverwrite> = emptyList(),
)

@Serializable
data class Guild(
    val id: String,
    val name: String,
    val ownerId: String,
    val channels: List<Channel> = emptyList(),
    val members: List<Member> = emptyList(),
    val online: List<String> = emptyList(),
    val roles: List<Role> = emptyList(),
    val roleLimit: Int? = null,
    val inviteCode: String? = null,
)

@Serializable
data class RoleResponse(val role: Role, val roleLimit: Int? = null)

@Serializable
data class MemberRolesResponse(val roles: List<Role> = emptyList())

@Serializable
data class GuildsResponse(val guilds: List<Guild>)

@Serializable
data class GuildResponse(val guild: Guild)

@Serializable
data class ChannelResponse(val channel: Channel)

@Serializable
data class InviteGuild(val id: String, val name: String, val memberCount: Int = 0)

@Serializable
data class InvitePreview(val guild: InviteGuild)

@Serializable
data class InviteCodeResponse(val code: String)

@Serializable
data class Author(
    val id: String,
    val username: String,
    val displayName: String,
    val isBot: Boolean = false,
)

/** Reação de uma mensagem: emoji + ids de quem reagiu. */
@Serializable
data class Reaction(
    val emoji: String,
    val userIds: List<String> = emptyList(),
)

/** Emojis disponíveis para reação (mesma lista do servidor). */
val REACTION_EMOJIS = listOf("👍", "❤️", "😂", "😮", "😢", "🔥")

@Serializable
data class Message(
    val id: String,
    val channelId: String,
    val author: Author,
    val content: String = "",
    val attachmentUrl: String? = null,
    val createdAt: Long,
    val editedAt: Long? = null,
    val reactions: List<Reaction> = emptyList(),
    // Campos só do app (envio otimista): não vêm do servidor.
    @Transient val pending: Boolean = false,
    @Transient val failed: Boolean = false,
    @Transient val localImage: ByteArray? = null,
    @Transient val localImageMime: String? = null,
)

@Serializable
data class MessagesResponse(val messages: List<Message>)

@Serializable
data class MessageResponse(val message: Message)

@Serializable
data class UploadResponse(val url: String)

@Serializable
data class Plan(
    val code: String,
    val name: String,
    val description: String,
    val priceCents: Int,
    val durationDays: Int,
)

@Serializable
data class PlansResponse(val plans: List<Plan>)

@Serializable
data class Payment(
    val id: String,
    val planCode: String,
    val planName: String? = null,
    val amountCents: Int,
    val txid: String,
    val status: String,
    val qrPayload: String,
    val createdAt: Long,
    val expiresAt: Long,
    val paidAt: Long? = null,
    val user: User? = null,
)

@Serializable
data class PaymentResponse(val payment: Payment)

@Serializable
data class PaymentsResponse(val payments: List<Payment>)

@Serializable
data class EntitlementsResponse(val entitlements: List<Entitlement>)

@Serializable
data class ConfirmResponse(
    val payment: Payment,
    val alreadyPaid: Boolean = false,
    val entitlements: List<Entitlement> = emptyList(),
)

@Serializable
data class ErrorResponse(val error: String? = null)

// ------------------------------ Amigos e DMs --------------------------------

@Serializable
data class Friend(
    val id: String,
    val username: String,
    val displayName: String,
    val since: Long = 0,
)

@Serializable
data class FriendRequest(
    val id: String,
    val user: User,
    val createdAt: Long = 0,
)

@Serializable
data class FriendsResponse(
    val friends: List<Friend> = emptyList(),
    val incoming: List<FriendRequest> = emptyList(),
    val outgoing: List<FriendRequest> = emptyList(),
)

@Serializable
data class FriendshipRef(val id: String, val status: String, val user: User)

@Serializable
data class FriendRequestResponse(
    val friendship: FriendshipRef,
    val autoAccepted: Boolean = false,
)

@Serializable
data class UserSearchResult(
    val id: String,
    val username: String,
    val displayName: String,
    val relation: String = "none",
)

@Serializable
data class UserSearchResponse(val users: List<UserSearchResult> = emptyList())

@Serializable
data class DmMessage(
    val id: String,
    val dmId: String,
    val author: Author,
    val content: String = "",
    val attachmentUrl: String? = null,
    val createdAt: Long,
    val editedAt: Long? = null,
    val reactions: List<Reaction> = emptyList(),
    // Campos só do app (envio otimista): não vêm do servidor.
    @Transient val pending: Boolean = false,
    @Transient val failed: Boolean = false,
    @Transient val localImage: ByteArray? = null,
    @Transient val localImageMime: String? = null,
)

@Serializable
data class DmMessagesResponse(val messages: List<DmMessage> = emptyList())

@Serializable
data class DmMessageResponse(val message: DmMessage)

@Serializable
data class DmConversation(
    val id: String,
    val user: User? = null,
    val lastMessage: DmMessage? = null,
    val createdAt: Long = 0,
)

@Serializable
data class DmsResponse(val dms: List<DmConversation> = emptyList())

@Serializable
data class DmResponse(val dm: DmConversation)

// ---------------------- Atualizações do app ---------------------------------

@Serializable
data class ReleaseNote(
    val version: String,
    val date: String = "",
    val items: List<String> = emptyList(),
)

@Serializable
data class AppVersion(
    val version: String,
    val versionCode: Int,
    val apkUrl: String? = null,
    val sizeBytes: Long = 0,
    val sha256: String? = null,
    val notes: List<ReleaseNote> = emptyList(),
    /** Versão mínima compatível (gate do servidor); null = sem restrição conhecida. */
    val minimumClientVersion: String? = null,
    /** Versão a partir da qual atualizar é "recomendado" (não obrigatório). */
    val recommendedClientVersion: String? = null,
    val apiVersion: Int = 1,
)

/**
 * Manifesto central (manifest.json no GitHub): descoberta do servidor atual
 * (túnel) + regras de compatibilidade. Campos em snake_case, como publicados.
 */
@Serializable
data class AppManifest(
    @SerialName("manifest_version") val manifestVersion: Int = 1,
    val status: String = "online",
    @SerialName("server_url") val serverUrl: String = "",
    @SerialName("latest_client_version") val latestClientVersion: String? = null,
    @SerialName("recommended_client_version") val recommendedClientVersion: String? = null,
    @SerialName("minimum_client_version") val minimumClientVersion: String? = null,
    @SerialName("api_version") val apiVersion: Int = 1,
    @SerialName("minimum_api_version") val minimumApiVersion: Int = 1,
    @SerialName("update_url") val updateUrl: String? = null,
    val message: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

/** Dados da tela de atualização obrigatória (manifesto ou 426 do servidor). */
data class MandatoryUpdateInfo(
    val installed: String?,
    val minimum: String?,
    val latest: String?,
    val updateUrl: String?,
    val message: String? = null,
)
