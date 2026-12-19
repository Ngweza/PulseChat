package pt.iade.ei.pulsechat.ui.screens.contacts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pt.iade.ei.pulsechat.data.models.Contact
import pt.iade.ei.pulsechat.data.network.UsersApi
import pt.iade.ei.pulsechat.data.network.ConversationsApi
import pt.iade.ei.pulsechat.data.network.PulseSocketManager
import pt.iade.ei.pulsechat.data.network.SessionManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pt.iade.ei.pulsechat.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    onContactSelected: (Contact) -> Unit,
    onCreateGroupClicked: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var contacts by remember { mutableStateOf(emptyList<Contact>()) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf(emptyList<Contact>()) }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }

    var sentRequests by remember { mutableStateOf(emptyList<pt.iade.ei.pulsechat.data.models.ConversationRequest>()) }
    var receivedRequests by remember { mutableStateOf(emptyList<pt.iade.ei.pulsechat.data.models.ConversationRequest>()) }
    var processingRequest by remember { mutableStateOf(false) }
    var requestError by remember { mutableStateOf<String?>(null) }
    var selectedUser by remember { mutableStateOf<Contact?>(null) }
    var showReceivedRequests by remember { mutableStateOf(false) }
    val requestScope = rememberCoroutineScope()

    val token = SessionManager.token
    var conversationRefresh by remember { mutableStateOf(0) }

    LaunchedEffect(token) {
        PulseSocketManager.client.conversationEvents.collect { (eventToken, _, _) ->
            if (token != null && eventToken == token && SessionManager.token == token) {
                conversationRefresh++
            }
        }
    }

    LaunchedEffect(token) {
        PulseSocketManager.client.connectionStatus.collect { status ->
            if (token != null && SessionManager.token == token && status == pt.iade.ei.pulsechat.data.network.ConnectionStatus.CONNECTED) {
                conversationRefresh++
            }
        }
    }

    LaunchedEffect(searchQuery, token) {
        searchResults = emptyList()
        searchError = null
        isSearching = false
        val query = searchQuery.trim()
        if (query.length !in 3..50 || token == null) return@LaunchedEffect
        isSearching = true
        delay(400)
        val result = UsersApi.searchUsers(query)
        if (SessionManager.token == token && searchQuery.trim() == query) {
            searchResults = result.getOrDefault(emptyList())
            searchError = if (result.isFailure) "Erro ao pesquisar utilizadores." else null
            isSearching = false
        }
    }

    LaunchedEffect(token, conversationRefresh) {
        if (token == null) {
            contacts = emptyList()
            return@LaunchedEffect
        }
        val result = ConversationsApi.getContacts()
        if (SessionManager.token == token) {
            result.onSuccess { contacts = it }
            if (result.isFailure) {
                android.util.Log.e("ContactsScreen", "Erro ao carregar contactos", result.exceptionOrNull())
            }
        }
    }

    LaunchedEffect(token, conversationRefresh) {
        if (token == null) return@LaunchedEffect
        val sent = ConversationsApi.getSentRequests()
        val received = ConversationsApi.getReceivedRequests()
        if (SessionManager.token == token) {
            sent.onSuccess { sentRequests = it }
            received.onSuccess { receivedRequests = it }
            if (sent.isFailure || received.isFailure) requestError = "Erro ao carregar pedidos de conversa."
        }
    }

    fun sendConversationRequest(contact: Contact) {
        if (processingRequest || token == null) return
        processingRequest = true
        requestError = null
        requestScope.launch {
            try {
                val result = ConversationsApi.sendRequest(contact.id)
                if (SessionManager.token == token) {
                    result.onSuccess { sentRequests = listOf(it) + sentRequests.filterNot { request -> request.id == it.id } }
                    result.onFailure { requestError = it.message ?: "Erro ao enviar pedido." }
                    selectedUser = null
                }
            } finally {
                processingRequest = false
            }
        }
    }

    fun acceptConversationRequest(request: pt.iade.ei.pulsechat.data.models.ConversationRequest) {
        if (processingRequest || token == null) return
        processingRequest = true
        requestError = null
        requestScope.launch {
            try {
                val result = ConversationsApi.acceptRequest(request.id)
                if (SessionManager.token == token) {
                    result.onSuccess { roomId ->
                        receivedRequests = receivedRequests.filterNot { it.id == request.id }
                        val username = request.senderUsername ?: "Contacto"
                        val contact = Contact(id = request.senderId, name = username, username = username, roomId = roomId)
                        contacts = contacts.filterNot { it.id == contact.id } + contact
                        showReceivedRequests = false
                        onContactSelected(contact)
                    }
                    result.onFailure { requestError = it.message ?: "Erro ao aceitar pedido." }
                }
            } finally {
                processingRequest = false
            }
        }
    }

    fun rejectConversationRequest(request: pt.iade.ei.pulsechat.data.models.ConversationRequest) {
        if (processingRequest || token == null) return
        processingRequest = true
        requestError = null
        requestScope.launch {
            try {
                val result = ConversationsApi.rejectRequest(request.id)
                if (SessionManager.token == token) {
                    result.onSuccess { receivedRequests = receivedRequests.filterNot { it.id == request.id } }
                    result.onFailure { requestError = it.message ?: "Erro ao rejeitar pedido." }
                }
            } finally {
                processingRequest = false
            }
        }
    }

    val filteredContacts = if (searchQuery.isBlank()) contacts else searchResults

    selectedUser?.let { contact ->
        AlertDialog(
            onDismissRequest = { if (!processingRequest) selectedUser = null },
            title = { Text("Pedido de conversa") },
            text = { Text("Pretendes enviar um pedido de conversa a ${contact.username}?") },
            confirmButton = {
                TextButton(enabled = !processingRequest, onClick = { sendConversationRequest(contact) }) {
                    Text(if (processingRequest) "A enviar..." else "Enviar pedido", color = RoyalBlue)
                }
            },
            dismissButton = {
                TextButton(enabled = !processingRequest, onClick = { selectedUser = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showReceivedRequests) {
        AlertDialog(
            onDismissRequest = { if (!processingRequest) showReceivedRequests = false },
            title = { Text("Pedidos recebidos") },
            text = {
                val pending = receivedRequests.filter { it.status == "pending" }
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    if (pending.isEmpty()) item { Text("Nao tens pedidos pendentes.") }
                    items(pending, key = { it.id }) { request ->
                        Text(request.senderUsername ?: "Utilizador", fontWeight = FontWeight.Bold)
                        Row {
                            TextButton(enabled = !processingRequest, onClick = { acceptConversationRequest(request) }) { Text("Aceitar", color = RoyalBlue) }
                            TextButton(enabled = !processingRequest, onClick = { rejectConversationRequest(request) }) { Text("Rejeitar", color = MaterialTheme.colorScheme.error) }
                        }
                        HorizontalDivider()
                    }
                    requestError?.let { error -> item { Text(error, color = MaterialTheme.colorScheme.error) } }
                }
            },
            confirmButton = { TextButton(enabled = !processingRequest, onClick = { showReceivedRequests = false }) { Text("Fechar") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Contactos",
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = Color(0xFF0F172A)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Voltar",
                            tint = Color(0xFF0F172A)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PureWhite)
            )
        },
        containerColor = PureWhite,
        modifier = modifier
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
        ) {
            requestError?.let { error ->
                Text(text = error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                TextButton(onClick = { requestError = null }) { Text("Fechar") }
            }

            OutlinedButton(onClick = { showReceivedRequests = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Pedidos recebidos (${receivedRequests.count { it.status == "pending" }})", color = RoyalBlue)
            }

            // Barra de pesquisa
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text("Pesquisar utilizadores...", color = Color(0xFF94A3B8), fontSize = 14.sp)
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = Color(0xFF64748B)
                    )
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = SoftGraySurface,
                    unfocusedContainerColor = SoftGraySurface,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                shape = RoundedCornerShape(24.dp)
            )

            // Carrossel horizontal no topo com avatares circulares de contactos frequentes
            Text(
                text = "FREQUENTES",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF94A3B8),
                modifier = Modifier.padding(vertical = 6.dp)
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(contacts, key = { "freq_${it.id}" }) { contact ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(60.dp)
                            .clickable { onContactSelected(contact) }
                    ) {
                        Box {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(RoyalBlueContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = contact.name.take(1).uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    color = RoyalBlue
                                )
                            }

                            if (contact.isOnline) {
                                Box(
                                    modifier = Modifier
                                        .size(13.dp)
                                        .clip(CircleShape)
                                        .background(OnlineGreen)
                                        .align(Alignment.BottomEnd)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = contact.name.split(" ").firstOrNull() ?: contact.name,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF0F172A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Botão/Cartão de ação destacado: "Criar novo grupo"
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onCreateGroupClicked() },
                colors = CardDefaults.cardColors(containerColor = RoyalBlueContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(RoyalBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.GroupAdd,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Text(
                        text = "Criar novo grupo",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = RoyalBlueDark
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "TODOS OS UTILIZADORES",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF94A3B8),
                modifier = Modifier.padding(bottom = 8.dp)
            )

            // Lista vertical alfabética de utilizadores
            if (filteredContacts.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when {
                        isSearching -> "A pesquisar utilizadores..."
                        searchError != null -> searchError.orEmpty()
                        searchQuery.isBlank() -> "Ainda nao tens contactos"
                        searchQuery.trim().length !in 3..50 -> "Introduz entre 3 e 50 caracteres"
                        else -> "Nenhum utilizador encontrado"
                    },
                        fontSize = 14.sp,
                        color = Color(0xFF64748B)
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filteredContacts, key = { it.id }) { contact ->
                        ContactRow(
                            contact = if (searchQuery.isBlank()) contact else contact.copy(statusMessage = when {
                                contacts.any { it.id == contact.id } -> "Abrir conversa"
                                sentRequests.any { it.receiverId == contact.id && it.status == "pending" } -> "Pedido enviado"
                                receivedRequests.any { it.senderId == contact.id && it.status == "pending" } -> "Pedido recebido"
                                else -> "Enviar pedido"
                            }),
                            onClick = {
                                val existing = contacts.firstOrNull { it.id == contact.id }
                                if (existing != null) onContactSelected(existing)
                                else if (!processingRequest && sentRequests.none { it.receiverId == contact.id && it.status == "pending" } && receivedRequests.none { it.senderId == contact.id && it.status == "pending" }) selectedUser = contact
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ContactRow(
    contact: Contact,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE2E8F0)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = contact.name.take(1).uppercase(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = Color(0xFF334155)
                )
            }

            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(if (contact.isOnline) OnlineGreen else Color(0xFFCBD5E1))
                    .align(Alignment.BottomEnd)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = contact.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A)
            )
            Text(
                text = contact.statusMessage,
                fontSize = 12.sp,
                color = Color(0xFF64748B),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun ContactsScreenPreview() {
    PulseChatTheme {
        ContactsScreen(
            onContactSelected = {},
            onCreateGroupClicked = {},
            onNavigateBack = {}
        )
    }
}
