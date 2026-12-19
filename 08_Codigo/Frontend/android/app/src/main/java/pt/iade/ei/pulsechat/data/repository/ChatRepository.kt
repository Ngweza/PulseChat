package pt.iade.ei.pulsechat.data.repository

import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelChildren
import pt.iade.ei.pulsechat.data.models.AttachmentType
import pt.iade.ei.pulsechat.data.models.ChatMessage
import pt.iade.ei.pulsechat.data.models.Contact
import pt.iade.ei.pulsechat.data.models.Conversation
import pt.iade.ei.pulsechat.data.models.DeliveryStatus
import pt.iade.ei.pulsechat.data.models.MessageAttachment
import pt.iade.ei.pulsechat.data.network.SessionManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SearchFilterOption {
    TODOS,
    UTILIZADORES_CHATS,
    GRUPOS,
    ARQUIVADAS
}

data class SearchResultData(
    val contactsAndChats: List<SearchResultItem.ContactOrChat> = emptyList(),
    val messages: List<SearchResultItem.MessageItem> = emptyList()
)

sealed class SearchResultItem {
    data class ContactOrChat(
        val id: String,
        val roomId: String?,
        val title: String,
        val username: String?,
        val lastMessage: String?,
        val time: String?,
        val isGroup: Boolean,
        val isArchived: Boolean,
        val contact: Contact? = null
    ) : SearchResultItem()

    data class MessageItem(
        val message: ChatMessage,
        val roomTitle: String,
        val senderName: String,
        val formattedDate: String
    ) : SearchResultItem()
}

object ChatRepository {

    private val now = System.currentTimeMillis()
    private val dayMillis = 86400000L
    private val repositoryScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    // Initial contacts list
    private val initialContacts = listOf(
        Contact(
            id = "user_ana",
            name = "Ana Silva",
            username = "ana_silva",
            statusMessage = "Design & Mobile Dev 🎨",
            isOnline = true
        ),
        Contact(
            id = "user_joao",
            name = "João Santos",
            username = "joao_santos",
            statusMessage = "Kotlin Coroutines Mode 🚀",
            isOnline = true
        ),
        Contact(
            id = "user_maria",
            name = "Maria Oliveira",
            username = "maria_o",
            statusMessage = "A estudar Android M3 📱",
            isOnline = false
        ),
        Contact(
            id = "user_carlos",
            name = "Carlos Ferreira",
            username = "carlos_f",
            statusMessage = "Disponível para reuniões 💼",
            isOnline = false
        ),
        Contact(
            id = "user_beatriz",
            name = "Beatriz Lima",
            username = "beatriz_l",
            statusMessage = "UX Research & Prototyping ✨",
            isOnline = true
        )
    )

    // Initial conversations list (Active + Archived)
    private val initialConversations = mutableListOf(
        Conversation(
            id = "room_1",
            targetId = "room_1",
            title = "Sistemas Distribuídos - G4",
            lastMessage = "Enviei o PDF do relatório final",
            lastMessageTime = "14:20",
            unreadCount = 2,
            isGroup = true,
            isArchived = false
        ),
        Conversation(
            id = "room_2",
            targetId = "user_ana",
            title = "Ana Silva",
            lastMessage = "Vês a fotografia da apresentação?",
            lastMessageTime = "12:15",
            unreadCount = 0,
            isGroup = false,
            isArchived = false,
            username = "ana_silva"
        ),
        Conversation(
            id = "room_3",
            targetId = "user_joao",
            title = "João Santos",
            lastMessage = "Confere este link: https://github.com/pulsechat/app",
            lastMessageTime = "Ontem",
            unreadCount = 1,
            isGroup = false,
            isArchived = false,
            username = "joao_santos"
        ),
        Conversation(
            id = "room_archived_1",
            targetId = "room_archived_1",
            title = "Projecto Antigo Mobile",
            lastMessage = "Ficheiros finais entregues com sucesso",
            lastMessageTime = "15 Jan",
            unreadCount = 0,
            isGroup = true,
            isArchived = true
        ),
        Conversation(
            id = "room_archived_2",
            targetId = "user_carlos",
            title = "Carlos Ferreira",
            lastMessage = "Obrigado pelas notas da aula",
            lastMessageTime = "10 Jan",
            unreadCount = 0,
            isGroup = false,
            isArchived = true,
            username = "carlos_f"
        )
    )

    // Initial messages mapped by roomId
    private val initialMessages = mutableMapOf<String, MutableList<ChatMessage>>(
        "room_1" to mutableListOf(
            ChatMessage(
                id = "msg_101",
                roomId = "room_1",
                senderId = "user_joao",
                senderName = "João Santos",
                content = "Olá pessoal! Como está o progresso do trabalho?",
                timestamp = now - (dayMillis * 2),
                sequenceNumber = 1,
                deliveryStatus = DeliveryStatus.LIDA
            ),
            ChatMessage(
                id = "msg_102",
                roomId = "room_1",
                senderId = "user_ana",
                senderName = "Ana Silva",
                content = "Aqui está o esquema da arquitetura:",
                timestamp = now - (dayMillis * 2) + 100000,
                sequenceNumber = 2,
                deliveryStatus = DeliveryStatus.LIDA,
                attachment = MessageAttachment(
                    id = "att_101",
                    type = AttachmentType.IMAGE,
                    fileName = "Esquema_Arquitetura_V1.png",
                    fileSize = "1.8 MB"
                )
            ),
            ChatMessage(
                id = "msg_103",
                roomId = "room_1",
                senderId = "user_joao",
                senderName = "João Santos",
                content = "Gravei uma demonstração em vídeo:",
                timestamp = now - dayMillis,
                sequenceNumber = 3,
                deliveryStatus = DeliveryStatus.LIDA,
                attachment = MessageAttachment(
                    id = "att_102",
                    type = AttachmentType.VIDEO,
                    fileName = "Demo_Execucao.mp4",
                    fileSize = "14.2 MB",
                    duration = "0:45"
                )
            ),
            ChatMessage(
                id = "msg_104",
                roomId = "room_1",
                senderId = SessionManager.currentUser.id,
                senderName = SessionManager.currentUser.name,
                content = "Podem consultar a documentação oficial do Compose:",
                timestamp = now - (dayMillis / 2),
                sequenceNumber = 4,
                deliveryStatus = DeliveryStatus.ENTREGUE,
                sharedUrl = "https://developer.android.com/jetpack/compose"
            ),
            ChatMessage(
                id = "msg_105",
                roomId = "room_1",
                senderId = "user_ana",
                senderName = "Ana Silva",
                content = "Enviei o PDF do relatório final",
                timestamp = now - 600000,
                sequenceNumber = 5,
                deliveryStatus = DeliveryStatus.ENTREGUE,
                attachment = MessageAttachment(
                    id = "att_103",
                    type = AttachmentType.DOCUMENT,
                    fileName = "Relatorio_Final_Trabalho.pdf",
                    fileSize = "3.4 MB"
                )
            )
        ),
        "room_2" to mutableListOf(
            ChatMessage(
                id = "msg_201",
                roomId = "room_2",
                senderId = "user_ana",
                senderName = "Ana Silva",
                content = "Olá! Conseguiste rever as ecrãs do PulseChat?",
                timestamp = now - 3600000,
                sequenceNumber = 1,
                deliveryStatus = DeliveryStatus.LIDA
            ),
            ChatMessage(
                id = "msg_202",
                roomId = "room_2",
                senderId = "user_ana",
                senderName = "Ana Silva",
                content = "Vês a fotografia da apresentação?",
                timestamp = now - 1800000,
                sequenceNumber = 2,
                deliveryStatus = DeliveryStatus.LIDA,
                attachment = MessageAttachment(
                    id = "att_201",
                    type = AttachmentType.IMAGE,
                    fileName = "UI_Design_Preview.png",
                    fileSize = "920 KB"
                )
            )
        ),
        "room_3" to mutableListOf(
            ChatMessage(
                id = "msg_301",
                roomId = "room_3",
                senderId = "user_joao",
                senderName = "João Santos",
                content = "Boas! Confere este link do repositório: https://github.com/pulsechat/app",
                timestamp = now - dayMillis,
                sequenceNumber = 1,
                deliveryStatus = DeliveryStatus.LIDA,
                sharedUrl = "https://github.com/pulsechat/app"
            )
        ),
        "room_archived_1" to mutableListOf(
            ChatMessage(
                id = "msg_arc_1",
                roomId = "room_archived_1",
                senderId = "user_carlos",
                senderName = "Carlos Ferreira",
                content = "Ficheiros finais entregues com sucesso",
                timestamp = now - (dayMillis * 30),
                sequenceNumber = 1,
                deliveryStatus = DeliveryStatus.LIDA,
                attachment = MessageAttachment(
                    id = "att_arc_1",
                    type = AttachmentType.DOCUMENT,
                    fileName = "Entrega_Final_Projecto.zip",
                    fileSize = "15.0 MB"
                )
            )
        )
    )

    private val _conversations = MutableStateFlow<List<Conversation>>(emptyList())
    val conversations: StateFlow<List<Conversation>> = _conversations.asStateFlow()

    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    val contacts: StateFlow<List<Contact>> = _contacts.asStateFlow()

    private val _messages = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    val messages: StateFlow<Map<String, List<ChatMessage>>> = _messages.asStateFlow()

    fun clearSession() {
        repositoryScope.coroutineContext.cancelChildren()
        _conversations.value = emptyList()
        _contacts.value = emptyList()
        _messages.value = emptyMap()
    }

    private val roomsRefreshMutex = kotlinx.coroutines.sync.Mutex()

    suspend fun refreshRooms(): Result<Unit> {
        val token = pt.iade.ei.pulsechat.data.network.SessionManager.token ?: return Result.failure(IllegalStateException("Sessao nao autenticada."))
        return roomsRefreshMutex.withLock {
            if (pt.iade.ei.pulsechat.data.network.SessionManager.token != token) return@withLock Result.failure(IllegalStateException("Sessao alterada."))
            val result = pt.iade.ei.pulsechat.data.network.RoomsApi.getRooms()
            if (pt.iade.ei.pulsechat.data.network.SessionManager.token != token) return@withLock Result.failure(IllegalStateException("Sessao alterada."))
            result.map { rooms -> updateRooms(rooms) }
        }
    }

    fun updateRooms(rooms: List<pt.iade.ei.pulsechat.data.network.RoomInfo>) {
        val existing = _conversations.value.associateBy { it.id }
        _conversations.value = rooms.map { room ->
            existing[room.id]?.copy(title = room.name, isGroup = room.isGroup, targetId = room.contactId ?: room.id, username = room.contactUsername) ?: Conversation(id = room.id, targetId = room.contactId ?: room.id, title = room.name, lastMessage = "", lastMessageTime = "", isGroup = room.isGroup, username = room.contactUsername)
        }
    }

    fun mergeMessages(roomId: String, messages: List<ChatMessage>) {
        val current = _messages.value[roomId].orEmpty()
        val merged = (current + messages).associateBy { it.id }.values.sortedWith(compareBy<ChatMessage> { it.timestamp }.thenBy { it.id })
        _messages.value = _messages.value + (roomId to merged)
    }

    fun getActiveConversations(): List<Conversation> {
        return _conversations.value.filter { !it.isArchived }
    }

    fun getArchivedConversations(): List<Conversation> {
        return _conversations.value.filter { it.isArchived }
    }

    fun getRoomMessages(roomId: String): List<ChatMessage> {
        return _messages.value[roomId] ?: emptyList()
    }

    fun archiveConversation(roomId: String) {
        val updated = _conversations.value.map {
            if (it.id == roomId) it.copy(isArchived = true) else it
        }
        _conversations.value = updated
    }

    fun unarchiveConversation(roomId: String) {
        val updated = _conversations.value.map {
            if (it.id == roomId) it.copy(isArchived = false) else it
        }
        _conversations.value = updated
    }

    fun sendMessage(
        roomId: String,
        senderId: String = SessionManager.currentUser.id,
        senderName: String = SessionManager.currentUser.name,
        content: String,
        attachment: MessageAttachment? = null,
        sharedUrl: String? = null,
        isBot: Boolean = false
    ): ChatMessage {
        val newMessage = ChatMessage(
            id = "msg_${System.currentTimeMillis()}_${(1000..9999).random()}",
            roomId = roomId,
            senderId = senderId,
            senderName = senderName,
            content = content,
            timestamp = System.currentTimeMillis(),
            sequenceNumber = ((_messages.value[roomId]?.size ?: 0) + 1).toLong(),
            deliveryStatus = DeliveryStatus.ENVIADA,
            attachment = attachment,
            sharedUrl = sharedUrl ?: extractUrl(content),
            isBot = isBot
        )

        val roomMsgs = (_messages.value[roomId] ?: emptyList()).toMutableList()
        roomMsgs.add(newMessage)

        val updatedMap = _messages.value.toMutableMap()
        updatedMap[roomId] = roomMsgs
        _messages.value = updatedMap

        // Update conversation last message & time
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val formattedTime = timeFormat.format(Date(newMessage.timestamp))
        val lastMsgPreview = when {
            isBot -> "🤖 PulseBot: ${if (content.length > 30) content.take(30) + "..." else content}"
            attachment != null -> when (attachment.type) {
                AttachmentType.IMAGE -> "📷 Fotografia: ${attachment.fileName}"
                AttachmentType.VIDEO -> "🎥 Vídeo: ${attachment.fileName}"
                AttachmentType.DOCUMENT -> "📄 Documento: ${attachment.fileName}"
                AttachmentType.CAMERA -> "📸 Fotografia da câmara"
            }
            content.isNotBlank() -> content
            else -> "Ficheiro anexado"
        }

        val updatedConversations = _conversations.value.map { conv ->
            if (conv.id == roomId) {
                conv.copy(
                    lastMessage = lastMsgPreview,
                    lastMessageTime = formattedTime
                )
            } else conv
        }
        _conversations.value = updatedConversations

        // Se o utilizador enviou uma mensagem a mencionar @PulseBot, simula a resposta do assistente
        if (!isBot && content.contains("@PulseBot", ignoreCase = true)) {
            processPulseBotRequest(roomId, content)
        }

        return newMessage
    }

    private fun processPulseBotRequest(roomId: String, originalContent: String) {
        repositoryScope.launch {
            val textWithoutBotMention = originalContent
                .replace("(?i)@PulseBot".toRegex(), "")
                .trim()

            delay(700)

            val responseText = gerarRespostaPulseBot(textWithoutBotMention)

            sendMessage(
                roomId = roomId,
                senderId = "pulsebot_ai",
                senderName = "PulseBot",
                content = responseText,
                isBot = true
            )
        }
    }

    /**
     * Simula assincronamente a resposta do assistente @PulseBot com base nas 5 intenções
     * do modelo PyTorch do projeto.
     * Este método pode ser facilmente substituído pela chamada real à API/WebSocket no futuro.
     */
    suspend fun gerarRespostaPulseBot(texto: String): String {
        val cleanText = texto.lowercase(Locale.getDefault())

        return when {
            cleanText.contains("olá") || cleanText.contains("ola") || cleanText.contains("oi") ||
            cleanText.contains("bom dia") || cleanText.contains("boa tarde") || cleanText.contains("boa noite") ||
            cleanText.contains("boas") -> {
                "[Intenção: SAUDACAO | Confiança: 0.95]\nOlá! Sou o assistente @PulseBot. Como posso ajudar no chat?"
            }
            cleanText.contains("resumir") || cleanText.contains("resumo") -> {
                "[Intenção: RESUMIR | Confiança: 0.92]\n\n📝 Resumo contextual da conversa:\n- Discussão sobre a arquitetura e progresso das tarefas do projeto.\n- Ficheiros partilhados e documentação anexada.\n- Próximos passos e alinhamento do grupo."
            }
            cleanText.contains("pesquisar") || cleanText.contains("procurar") -> {
                "[Intenção: PESQUISAR | Confiança: 0.89]\n\n🔍 Resultados da pesquisa:\n- Encontradas referências relevantes nas mensagens e ficheiros partilhados do grupo."
            }
            cleanText.contains("decisões") || cleanText.contains("decisoes") || cleanText.contains("decisão") || cleanText.contains("decisao") -> {
                "[Intenção: CONSULTAR_DECISOES | Confiança: 0.88]\n\n📋 Decisões registadas:\n1. Adotada a arquitetura MVVM com Jetpack Compose no frontend Android.\n2. Implementado o suporte offline mock para o assistente PulseBot."
            }
            cleanText.contains("registar") || cleanText.contains("guardar") -> {
                "[Intenção: REGISTAR_INFORMACAO | Confiança: 0.90]\n\n✅ Informação registada com sucesso no histórico de contexto do PulseBot!"
            }
            else -> {
                "[Intenção: DESCONHECIDO | Confiança: 0.42]\nNão consegui identificar a intenção do seu pedido. Por favor, reformule a sua mensagem utilizando termos como 'olá', 'resumir', 'pesquisar', 'decisões' ou 'registar'."
            }
        }
    }

    private fun extractUrl(text: String): String? {
        val regex = "(https?://[\\w-]+(\\.[\\w-]+)+[/#?]?.*)".toRegex()
        return regex.find(text)?.value
    }

    fun search(query: String, filter: SearchFilterOption): SearchResultData {
        val cleanQuery = query.trim().lowercase()

        val allConversations = _conversations.value
        val allContacts = _contacts.value
        val allMessages = _messages.value.flatMap { it.value }

        // Filter contacts and chats
        val matchingContactsAndChats = mutableListOf<SearchResultItem.ContactOrChat>()

        if (filter == SearchFilterOption.TODOS || filter == SearchFilterOption.UTILIZADORES_CHATS || filter == SearchFilterOption.GRUPOS || filter == SearchFilterOption.ARQUIVADAS) {
            // Check existing conversations
            allConversations.forEach { conv ->
                val matchesQuery = cleanQuery.isEmpty() ||
                        conv.title.lowercase().contains(cleanQuery) ||
                        (conv.username != null && conv.username.lowercase().contains(cleanQuery)) ||
                        conv.lastMessage.lowercase().contains(cleanQuery)

                val matchesFilter = when (filter) {
                    SearchFilterOption.TODOS -> true
                    SearchFilterOption.UTILIZADORES_CHATS -> !conv.isGroup && !conv.isArchived
                    SearchFilterOption.GRUPOS -> conv.isGroup && !conv.isArchived
                    SearchFilterOption.ARQUIVADAS -> conv.isArchived
                }

                if (matchesQuery && matchesFilter) {
                    matchingContactsAndChats.add(
                        SearchResultItem.ContactOrChat(
                            id = conv.id,
                            roomId = conv.id,
                            title = conv.title,
                            username = conv.username,
                            lastMessage = conv.lastMessage,
                            time = conv.lastMessageTime,
                            isGroup = conv.isGroup,
                            isArchived = conv.isArchived
                        )
                    )
                }
            }

            // Check contacts without existing conversation if searching users
            if (filter == SearchFilterOption.TODOS || filter == SearchFilterOption.UTILIZADORES_CHATS) {
                allContacts.forEach { contact ->
                    val alreadyInList = matchingContactsAndChats.any { it.username == contact.username || it.title == contact.name }
                    val matchesQuery = cleanQuery.isEmpty() ||
                            contact.name.lowercase().contains(cleanQuery) ||
                            contact.username.lowercase().contains(cleanQuery)

                    if (!alreadyInList && matchesQuery) {
                        matchingContactsAndChats.add(
                            SearchResultItem.ContactOrChat(
                                id = contact.id,
                                roomId = null,
                                title = contact.name,
                                username = contact.username,
                                lastMessage = contact.statusMessage,
                                time = null,
                                isGroup = false,
                                isArchived = false,
                                contact = contact
                            )
                        )
                    }
                }
            }
        }

        // Filter messages
        val matchingMessages = mutableListOf<SearchResultItem.MessageItem>()
        if (cleanQuery.isNotEmpty() && (filter == SearchFilterOption.TODOS || filter == SearchFilterOption.UTILIZADORES_CHATS || filter == SearchFilterOption.GRUPOS)) {
            val dateFormat = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())

            allMessages.forEach { msg ->
                val room = allConversations.find { it.id == msg.roomId }
                val isArchived = room?.isArchived == true
                val isGroup = room?.isGroup == true

                val matchesFilter = when (filter) {
                    SearchFilterOption.TODOS -> true
                    SearchFilterOption.UTILIZADORES_CHATS -> !isGroup && !isArchived
                    SearchFilterOption.GRUPOS -> isGroup && !isArchived
                    SearchFilterOption.ARQUIVADAS -> isArchived
                }

                val matchesContent = msg.content.lowercase().contains(cleanQuery) ||
                        (msg.attachment?.fileName?.lowercase()?.contains(cleanQuery) == true)

                if (matchesContent && matchesFilter) {
                    matchingMessages.add(
                        SearchResultItem.MessageItem(
                            message = msg,
                            roomTitle = room?.title ?: msg.senderName,
                            senderName = msg.senderName,
                            formattedDate = dateFormat.format(Date(msg.timestamp))
                        )
                    )
                }
            }
        }

        return SearchResultData(
            contactsAndChats = matchingContactsAndChats,
            messages = matchingMessages
        )
    }

    data class SharedMediaResult(
        val mediaItems: List<SharedMediaItem.Media>,
        val docItems: List<SharedMediaItem.Doc>,
        val linkItems: List<SharedMediaItem.Link>
    )

    sealed class SharedMediaItem {
        data class Media(
            val id: String,
            val fileName: String,
            val fileSize: String,
            val type: AttachmentType,
            val duration: String?,
            val timestamp: Long,
            val monthGroup: String
        ) : SharedMediaItem()

        data class Doc(
            val id: String,
            val fileName: String,
            val fileSize: String,
            val timestamp: Long,
            val formattedDate: String
        ) : SharedMediaItem()

        data class Link(
            val id: String,
            val url: String,
            val title: String,
            val domain: String,
            val timestamp: Long,
            val formattedDate: String
        ) : SharedMediaItem()
    }

    fun getSharedMedia(roomId: String): SharedMediaResult {
        val msgs = _messages.value[roomId] ?: emptyList()

        val mediaList = mutableListOf<SharedMediaItem.Media>()
        val docList = mutableListOf<SharedMediaItem.Doc>()
        val linkList = mutableListOf<SharedMediaItem.Link>()

        val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.forLanguageTag("pt-PT"))
        val dateFormat = SimpleDateFormat("dd MMM, HH:mm", Locale.forLanguageTag("pt-PT"))

        msgs.forEach { msg ->
            val attachment = msg.attachment
            if (attachment != null) {
                when (attachment.type) {
                    AttachmentType.IMAGE, AttachmentType.VIDEO, AttachmentType.CAMERA -> {
                        val group = monthFormat.format(Date(msg.timestamp)).replaceFirstChar { it.uppercase() }
                        mediaList.add(
                            SharedMediaItem.Media(
                                id = attachment.id,
                                fileName = attachment.fileName,
                                fileSize = attachment.fileSize,
                                type = attachment.type,
                                duration = attachment.duration,
                                timestamp = msg.timestamp,
                                monthGroup = if (msg.timestamp > now - (dayMillis * 30)) "Este Mês" else group
                            )
                        )
                    }
                    AttachmentType.DOCUMENT -> {
                        docList.add(
                            SharedMediaItem.Doc(
                                id = attachment.id,
                                fileName = attachment.fileName,
                                fileSize = attachment.fileSize,
                                timestamp = msg.timestamp,
                                formattedDate = dateFormat.format(Date(msg.timestamp))
                            )
                        )
                    }
                }
            }

            val url = msg.sharedUrl ?: extractUrl(msg.content)
            if (url != null) {
                val domain = try {
                    java.net.URI(url).host?.removePrefix("www.") ?: "link"
                } catch (_: Exception) {
                    "website"
                }
                linkList.add(
                    SharedMediaItem.Link(
                        id = msg.id,
                        url = url,
                        title = when {
                            url.contains("github") -> "Repositório GitHub PulseChat"
                            url.contains("developer.android") -> "Documentação Jetpack Compose"
                            else -> "Página Web Partilhada"
                        },
                        domain = domain,
                        timestamp = msg.timestamp,
                        formattedDate = dateFormat.format(Date(msg.timestamp))
                    )
                )
            }
        }

        return SharedMediaResult(
            mediaItems = mediaList.sortedByDescending { it.timestamp },
            docItems = docList.sortedByDescending { it.timestamp },
            linkItems = linkList.sortedByDescending { it.timestamp }
        )
    }
}
