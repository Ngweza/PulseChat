package pt.iade.ei.pulsechat.data.models

data class ConversationRequest(
    val id: String,
    val senderId: String,
    val receiverId: String,
    val status: String,
    val createdAt: String,
    val respondedAt: String? = null,
    val senderUsername: String? = null,
    val receiverUsername: String? = null
)
