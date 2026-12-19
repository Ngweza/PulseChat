package pt.iade.ei.pulsechat.ui.screens.chat

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import android.widget.Toast
import android.graphics.Bitmap
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import java.io.File
import pt.iade.ei.pulsechat.data.network.MessagesApi
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pt.iade.ei.pulsechat.data.models.AttachmentType
import pt.iade.ei.pulsechat.data.models.ChatMessage
import pt.iade.ei.pulsechat.data.models.DeliveryStatus
import pt.iade.ei.pulsechat.data.models.MessageAttachment
import pt.iade.ei.pulsechat.data.network.SessionManager
import pt.iade.ei.pulsechat.data.network.ConnectionStatus
import pt.iade.ei.pulsechat.data.network.PulseSocketManager
import pt.iade.ei.pulsechat.data.repository.ChatRepository
import pt.iade.ei.pulsechat.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRoomScreen(
    roomId: String,
    roomName: String,
    onNavigateBack: () -> Unit,
    onOpenGroupDetails: (String) -> Unit = {},
    onOpenSharedMedia: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    var isSending by remember(roomId) { mutableStateOf(false) }
    val context = LocalContext.current
    val attachmentScope = rememberCoroutineScope()
    var isUploading by remember(roomId) { mutableStateOf(false) }
    var showAttachmentSheet by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val sheetState = rememberModalBottomSheetState()
    val socketClient = PulseSocketManager.client

    // Reactive messages list from ChatRepository
    val conversations by ChatRepository.conversations.collectAsState()
    val isGroup = conversations.firstOrNull { it.id == roomId }?.isGroup ?: true
    val repositoryMessagesMap by ChatRepository.messages.collectAsState()
    val roomMessages = remember(repositoryMessagesMap, roomId) {
        ChatRepository.getRoomMessages(roomId)
    }

    val socketConnectionStatus by socketClient.connectionStatus.collectAsState()

    // ActivityResult Launchers for attachments
    fun createCameraFile(bitmap: Bitmap): File {
        val file = File.createTempFile("Foto_Camara_", ".jpg", context.cacheDir)
        try {
            file.outputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output))
            }
            return file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    fun uploadSelectedAttachment(uri: Uri, temporaryFile: File? = null) {
        if (isUploading) {
            temporaryFile?.delete()
            return
        }
        val token = SessionManager.token ?: run {
            temporaryFile?.delete()
            return
        }
        isUploading = true
        attachmentScope.launch {
            try {
                MessagesApi.uploadAttachment(context, roomId, uri).mapCatching { MessagesApi.parseMessage(it) }.onSuccess { message ->
                    if (SessionManager.token == token) ChatRepository.mergeMessages(roomId, listOf(message))
                }.onFailure { error ->
                    if (SessionManager.token == token) Toast.makeText(context, error.message ?: "Erro ao enviar anexo.", Toast.LENGTH_LONG).show()
                }
            } finally {
                temporaryFile?.delete()
                isUploading = false
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let { uploadSelectedAttachment(it) }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let { Toast.makeText(context, "O envio de videos ainda nao esta disponivel.", Toast.LENGTH_LONG).show() }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { uploadSelectedAttachment(it) }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            try {
                val file = createCameraFile(bitmap)
                uploadSelectedAttachment(Uri.fromFile(file), file)
            } catch (e: Exception) {
                Toast.makeText(context, "Erro ao preparar fotografia.", Toast.LENGTH_LONG).show()
            }
        }
    }

    LaunchedEffect(roomId, socketConnectionStatus) {
        val token = SessionManager.token
        pt.iade.ei.pulsechat.data.network.MessagesApi.getMessages(roomId).mapCatching { items ->
            items.map { pt.iade.ei.pulsechat.data.network.MessagesApi.parseMessage(it) }
        }.onSuccess { messages ->
            if (token != null && SessionManager.token == token) ChatRepository.mergeMessages(roomId, messages)
        }.onFailure { error ->
            android.util.Log.e("ChatRoomScreen", "Erro ao carregar historico", error)
        }
    }

    LaunchedEffect(roomId, socketConnectionStatus) {
        if (socketConnectionStatus == ConnectionStatus.CONNECTED) {
            socketClient.joinRoom(roomId)
        }
    }

    LaunchedEffect(roomMessages.size) {
        if (roomMessages.isNotEmpty()) {
            listState.animateScrollToItem((roomMessages.size - 1).coerceAtLeast(0))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenSharedMedia(roomId) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(RoyalBlueContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isGroup) {
                                Icon(
                                imageVector = Icons.Default.Group,
                                contentDescription = null,
                                tint = RoyalBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            } else {
                                Text(text = roomName.take(1).uppercase(), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = RoyalBlue)
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column {
                            Text(
                                text = roomName,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = Slate900,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Toca para ver ficheiros partilhados",
                                fontSize = 11.sp,
                                color = RoyalBlue
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Voltar",
                            tint = Slate900
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onOpenSharedMedia(roomId) }) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Ficheiros Partilhados",
                            tint = RoyalBlue
                        )
                    }
                    
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PureWhite)
            )
        },
        bottomBar = {
            Surface(
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Sugestão de autocompletar @PulseBot acima do campo de texto
                    AnimatedVisibility(
                        visible = inputText.contains("@") && !inputText.contains("@PulseBot "),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Surface(
                            color = Color(0xFFEEF2FF),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, Color(0xFFC7D2FE)),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clickable {
                                    val lastAtIndex = inputText.lastIndexOf('@')
                                    inputText = if (lastAtIndex != -1) {
                                        inputText.substring(0, lastAtIndex) + "@PulseBot "
                                    } else {
                                        inputText + "@PulseBot "
                                    }
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(0xFF6366F1), Color(0xFF4F46E5))
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Android,
                                        contentDescription = "PulseBot",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "@PulseBot",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF4F46E5)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color(0xFFE0E7FF)
                                        ) {
                                            Text(
                                                text = "IA",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF3730A3),
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Assistente Virtual IA • Toca para autocompletar",
                                        fontSize = 11.sp,
                                        color = Slate500
                                    )
                                }
                            }
                        }
                    }

                    // Barra de envio flutuante arredondada (26.dp)
                    Surface(
                        color = PureWhite,
                        shape = RoundedCornerShape(26.dp),
                        border = BorderStroke(1.dp, Slate200),
                        shadowElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { showAttachmentSheet = true },
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(RoyalBlueContainer)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Anexar Ficheiro",
                                    tint = RoyalBlue,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(4.dp))

                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                placeholder = {
                                    Text("Escreva uma mensagem... (ex: @PulseBot)", color = Slate400, fontSize = 14.sp)
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(20.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent
                                ),
                                maxLines = 4
                            )

                            IconButton(
                                onClick = {
                                    if (inputText.isNotBlank()) {
                                        val currentText = inputText.trim()
                                        if (!isSending) {
                                            isSending = true
                                            val token = SessionManager.token
                                            socketClient.sendMessageWithAck(roomId, currentText) { result ->
                                                isSending = false
                                                if (token != null && SessionManager.token == token) {
                                                    if (result.optBoolean("ok")) {
                                                        runCatching { pt.iade.ei.pulsechat.data.network.MessagesApi.parseMessage(result.getJSONObject("message")) }.onSuccess { message ->
                                                            ChatRepository.mergeMessages(roomId, listOf(message))
                                                            if (inputText.trim() == currentText) inputText = ""
                                                        }
                                                    } else {
                                                        android.util.Log.e("ChatRoomScreen", result.optString("error"))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = RoyalBlue,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Enviar",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        containerColor = LightBg,
        modifier = modifier
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (roomMessages.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Sem mensagens nesta sala ainda.",
                        fontSize = 14.sp,
                        color = Slate500
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(roomMessages, key = { it.id }) { message ->
                        val isFromCurrentUser = message.senderId == SessionManager.currentUser.id
                        ChatMessageBubble(
                            message = message,
                            isFromCurrentUser = isFromCurrentUser,
                            onOpenSharedMedia = { onOpenSharedMedia(roomId) }
                        )
                    }
                }
            }
        }
    }

    if (showAttachmentSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachmentSheet = false },
            sheetState = sheetState,
            containerColor = PureWhite
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "Partilhar Ficheiro",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Slate900,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    AttachmentOptionItem(
                        icon = Icons.Default.Image,
                        label = "Fotografia",
                        containerColor = Color(0xFFDBEAFE),
                        iconTint = Color(0xFF2563EB),
                        onClick = {
                            showAttachmentSheet = false
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )

                    AttachmentOptionItem(
                        icon = Icons.Default.Videocam,
                        label = "Vídeo",
                        containerColor = Color(0xFFF3E8FF),
                        iconTint = Color(0xFF9333EA),
                        onClick = {
                            showAttachmentSheet = false
                            videoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        }
                    )

                    AttachmentOptionItem(
                        icon = Icons.Default.Description,
                        label = "Documento",
                        containerColor = Color(0xFFFFEDD5),
                        iconTint = Color(0xFFEA580C),
                        onClick = {
                            showAttachmentSheet = false
                            documentPickerLauncher.launch("application/pdf")
                        }
                    )

                    AttachmentOptionItem(
                        icon = Icons.Default.PhotoCamera,
                        label = "Câmara",
                        containerColor = Color(0xFFD1FAE5),
                        iconTint = Color(0xFF059669),
                        onClick = {
                            showAttachmentSheet = false
                            cameraLauncher.launch(null)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun AttachmentOptionItem(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    iconTint: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(containerColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Slate900
        )
    }
}

@Composable
fun ChatMessageBubble(
    message: ChatMessage,
    isFromCurrentUser: Boolean,
    onOpenSharedMedia: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isBot = message.isBot

    // Balões com cantos assimétricos (18.dp e 4.dp no canto inferior do remetente/recetor)
    val bubbleShape = when {
        isBot -> RoundedCornerShape(18.dp).copy(bottomStart = CornerSize(4.dp))
        isFromCurrentUser -> RoundedCornerShape(18.dp).copy(bottomEnd = CornerSize(4.dp))
        else -> RoundedCornerShape(18.dp).copy(bottomStart = CornerSize(4.dp))
    }

    val bubbleColor = when {
        isBot -> Color(0xFFEEF2FF) // Fundo índigo suave
        isFromCurrentUser -> RoyalBlue
        else -> PureWhite
    }

    val contentColor = when {
        isBot -> Color(0xFF1E1B4B)
        isFromCurrentUser -> Color.White
        else -> Slate900
    }

    val formattedTime = remember(message.timestamp) {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        sdf.format(Date(message.timestamp))
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = if (isFromCurrentUser) Alignment.End else Alignment.Start
    ) {
        if (!isFromCurrentUser) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
            ) {
                if (isBot) {
                    Text(
                        text = "🤖 PulseBot",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF4F46E5)
                    )
                } else {
                    Text(
                        text = message.senderName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = RoyalBlue
                    )
                }
            }
        }

        Surface(
            shape = bubbleShape,
            color = bubbleColor,
            border = when {
                isBot -> BorderStroke(1.dp, Color(0xFFC7D2FE)) // Borda #C7D2FE para mensagens do PulseBot
                !isFromCurrentUser -> BorderStroke(1.dp, Slate200) // Borda subtil para mensagens recebidas
                else -> null
            },
            shadowElevation = if (isFromCurrentUser) 1.dp else 1.dp,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {

                // Badge "IA" / "PulseBot IA" para mensagens do assistente
                if (isBot) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFFE0E7FF),
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Android,
                                contentDescription = "PulseBot IA",
                                tint = Color(0xFF4F46E5),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "PulseBot IA",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF3730A3)
                            )
                        }
                    }
                }

                // Renderização de Anexos
                message.attachment?.let { attachment ->
                    Spacer(modifier = Modifier.height(2.dp))
                    AttachmentBubbleCard(
                        attachment = attachment,
                        isFromCurrentUser = isFromCurrentUser,
                        onCardClick = onOpenSharedMedia
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                // Renderização de Links Partilhados
                message.sharedUrl?.let { url ->
                    Spacer(modifier = Modifier.height(2.dp))
                    SharedUrlBubbleCard(
                        url = url,
                        isFromCurrentUser = isFromCurrentUser,
                        onCardClick = onOpenSharedMedia
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                // Texto da mensagem
                if (message.content.isNotBlank()) {
                    Text(
                        text = message.content,
                        fontSize = 14.sp,
                        color = contentColor,
                        lineHeight = 19.sp
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Rodapé (Hora e Vistos)
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formattedTime,
                        fontSize = 10.sp,
                        color = when {
                            isBot -> Color(0xFF6366F1)
                            isFromCurrentUser -> Color.White.copy(alpha = 0.8f)
                            else -> Slate400
                        }
                    )

                    if (isFromCurrentUser) {
                        DeliveryStatusIcon(
                            status = message.deliveryStatus,
                            contentColor = contentColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FullScreenAttachmentImage(bitmap: Bitmap, fileName: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            Image(bitmap = bitmap.asImageBitmap(), contentDescription = fileName, modifier = Modifier.fillMaxSize().padding(16.dp), contentScale = ContentScale.Fit)
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)) {
                Text("Fechar", color = Color.White)
            }
        }
    }
}

@Composable
fun AttachmentBubbleCard(
    attachment: MessageAttachment,
    isFromCurrentUser: Boolean,
    onCardClick: () -> Unit
) {
    val cardBg = if (isFromCurrentUser) Color.White.copy(alpha = 0.2f) else SoftGraySurface
    val textColor = if (isFromCurrentUser) Color.White else Slate900
    val subTextColor = if (isFromCurrentUser) Color.White.copy(alpha = 0.8f) else Slate500

    when (attachment.type) {
        AttachmentType.IMAGE, AttachmentType.CAMERA -> {
            val token = SessionManager.token
            var showFullImage by remember(attachment.id, token) { mutableStateOf(false) }
            var attachmentBitmap by remember(attachment.id, token) { mutableStateOf<Bitmap?>(null) }
            var imageLoading by remember(attachment.id, token) { mutableStateOf(true) }
            LaunchedEffect(attachment.id, token) {
                val result = MessagesApi.loadAttachmentImage(attachment.id)
                if (SessionManager.token == token) {
                    attachmentBitmap = result.getOrNull()
                    imageLoading = false
                }
            }
            if (showFullImage && attachmentBitmap != null) {
                FullScreenAttachmentImage(attachmentBitmap!!, attachment.fileName) { showFullImage = false }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.linearGradient(
                            colors = if (isFromCurrentUser) {
                                listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8))
                            } else {
                                listOf(Color(0xFFE2E8F0), Color(0xFFCBD5E1))
                            }
                        )
                    )
                    .clickable { if (attachmentBitmap != null) showFullImage = true else onCardClick() },
                contentAlignment = Alignment.Center
            ) {
                val preview = attachmentBitmap?.asImageBitmap()
                if (preview != null) {
                    Image(bitmap = preview, contentDescription = attachment.fileName, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                } else if (imageLoading) {
                    androidx.compose.material3.CircularProgressIndicator(color = textColor)
                } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = null,
                        tint = if (isFromCurrentUser) Color.White else RoyalBlue,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = attachment.fileName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = attachment.fileSize,
                        fontSize = 10.sp,
                        color = subTextColor
                    )
                }
            }
        }

        AttachmentType.VIDEO -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF1E3A8A), Color(0xFF2563EB))
                        )
                    )
                    .clickable { onCardClick() },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.3f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Reproduzir",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = attachment.fileName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${attachment.fileSize} ${attachment.duration?.let { "• $it" } ?: ""}",
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
            }
        }

        AttachmentType.DOCUMENT -> {
            val context = LocalContext.current
            val downloadScope = rememberCoroutineScope()
            val token = SessionManager.token
            var isDownloading by remember(attachment.id, token) { mutableStateOf(false) }
            val pdfSaveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
                if (uri != null && !isDownloading && token != null && SessionManager.token == token) {
                    isDownloading = true
                    downloadScope.launch {
                        try {
                            val result = MessagesApi.saveAttachment(context, attachment.id, uri)
                            if (SessionManager.token == token) Toast.makeText(context, if (result.isSuccess) "Documento guardado com sucesso." else "Erro ao guardar o documento. O ficheiro de destino pode estar vazio ou incompleto.", Toast.LENGTH_LONG).show()
                        } finally {
                            isDownloading = false
                        }
                    }
                }
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isDownloading && token != null) { pdfSaveLauncher.launch(attachment.fileName) }
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isFromCurrentUser) Color.White.copy(alpha = 0.3f) else RoyalBlueContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = null,
                            tint = if (isFromCurrentUser) Color.White else RoyalBlue,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = attachment.fileName,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = attachment.fileSize,
                            fontSize = 11.sp,
                            color = subTextColor
                        )
                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Guardar documento",
                        tint = textColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun SharedUrlBubbleCard(
    url: String,
    isFromCurrentUser: Boolean,
    onCardClick: () -> Unit
) {
    val cardBg = if (isFromCurrentUser) Color.White.copy(alpha = 0.2f) else SoftGraySurface
    val textColor = if (isFromCurrentUser) Color.White else Slate900
    val subTextColor = if (isFromCurrentUser) Color.White.copy(alpha = 0.8f) else RoyalBlue

    Card(
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCardClick() }
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isFromCurrentUser) Color.White.copy(alpha = 0.3f) else RoyalBlueContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Link,
                    contentDescription = null,
                    tint = if (isFromCurrentUser) Color.White else RoyalBlue,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Link Partilhado",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor
                )
                Text(
                    text = url,
                    fontSize = 11.sp,
                    color = subTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun DeliveryStatusIcon(
    status: DeliveryStatus,
    contentColor: Color
) {
    when (status) {
        DeliveryStatus.PENDENTE -> {
            Icon(
                imageVector = Icons.Default.AccessTime,
                contentDescription = "Pendente",
                modifier = Modifier.size(12.dp),
                tint = Color.White.copy(alpha = 0.7f)
            )
        }
        DeliveryStatus.ENVIADA -> {
            Icon(
                imageVector = Icons.Default.Done,
                contentDescription = "Enviada",
                modifier = Modifier.size(12.dp),
                tint = Color.White.copy(alpha = 0.8f)
            )
        }
        DeliveryStatus.PROCESSADA, DeliveryStatus.ENTREGUE, DeliveryStatus.LIDA -> {
            Icon(
                imageVector = Icons.Default.DoneAll,
                contentDescription = "Lida",
                modifier = Modifier.size(13.dp),
                tint = Color.White
            )
        }
        DeliveryStatus.FALHOU -> {
            Icon(
                imageVector = Icons.Default.Error,
                contentDescription = "Falhou",
                modifier = Modifier.size(12.dp),
                tint = Color.Red
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun ChatRoomScreenPreview() {
    PulseChatTheme {
        ChatRoomScreen(
            roomId = "room_1",
            roomName = "Sistemas Distribuídos - G4",
            onNavigateBack = {}
        )
    }
}
