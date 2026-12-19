package pt.iade.ei.pulsechat.data.models

enum class AttachmentType {
    IMAGE,
    VIDEO,
    DOCUMENT,
    CAMERA
}

data class MessageAttachment(
    val id: String,
    val type: AttachmentType,
    val fileName: String,
    val fileSize: String,
    val url: String? = null,
    val duration: String? = null,
    val localUri: String? = null
)

data class ChatMessage(
    val id: String,
    val roomId: String,
    val senderId: String,
    val senderName: String,
    val content: String,
    val timestamp: Long,
    val sequenceNumber: Long = 0L,
    val deliveryStatus: DeliveryStatus = DeliveryStatus.ENVIADA,
    val integrityHash: String? = null,
    val attachment: MessageAttachment? = null,
    val sharedUrl: String? = null,
    val isBot: Boolean = false
)

enum class DeliveryStatus {
    PENDENTE,
    ENVIADA,
    PROCESSADA,
    ENTREGUE,
    LIDA,
    FALHOU
}
