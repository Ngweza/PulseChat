package pt.iade.ei.pulsechat.ui.screens.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import pt.iade.ei.pulsechat.data.network.RoomsApi
import pt.iade.ei.pulsechat.data.network.ConnectionStatus
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pt.iade.ei.pulsechat.data.models.Conversation
import pt.iade.ei.pulsechat.data.network.PulseSocketManager
import pt.iade.ei.pulsechat.data.repository.ChatRepository
import pt.iade.ei.pulsechat.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onConversationSelected: (Conversation) -> Unit,
    onNavigateToContacts: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onNavigateToSearch: () -> Unit = {},
    onNavigateToArchived: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val socketClient = PulseSocketManager.client

    val connectionStatus by socketClient.connectionStatus.collectAsState()

    val conversationsState by ChatRepository.conversations.collectAsState()

    val activeConversations = remember(conversationsState) {
        conversationsState.filter { !it.isArchived }
    }

    val archivedCount = remember(conversationsState) {
        conversationsState.count { it.isArchived }
    }

    LaunchedEffect(Unit) {
        socketClient.connect()
        ChatRepository.refreshRooms().onFailure { error ->
            android.util.Log.e("HomeScreen", "Erro ao carregar salas", error)
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var newGroupName by remember { mutableStateOf("") }
    var createGroupError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedConversationForMenu by remember { mutableStateOf<Conversation?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 4.dp)
                    ) {
                        Text(
                            text = "Mensagens",
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            color = Slate900
                        )


                    }
                },
                actions = {
                    IconButton(onClick = onNavigateToSearch) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Pesquisar",
                            tint = RoyalBlue,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = LightBg)
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Surface(
                color = PureWhite,
                tonalElevation = 0.dp,
                shadowElevation = 8.dp
            ) {
                Column {
                    HorizontalDivider(color = Slate200, thickness = 1.dp)
                    NavigationBar(
                        containerColor = PureWhite,
                        tonalElevation = 0.dp
                    ) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(Icons.Default.ChatBubble, contentDescription = "Conversas") },
                            label = { Text("Conversas", fontWeight = FontWeight.SemiBold) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = RoyalBlue,
                                selectedTextColor = RoyalBlue,
                                indicatorColor = RoyalBlueContainer
                            )
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = {
                                selectedTab = 1
                                onNavigateToContacts()
                            },
                            icon = { Icon(Icons.Default.Group, contentDescription = "Contactos") },
                            label = { Text("Contactos", fontWeight = FontWeight.SemiBold) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = RoyalBlue,
                                selectedTextColor = RoyalBlue,
                                indicatorColor = RoyalBlueContainer
                            )
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = {
                                selectedTab = 2
                                onNavigateToProfile()
                            },
                            icon = { Icon(Icons.Default.Person, contentDescription = "Perfil") },
                            label = { Text("Perfil", fontWeight = FontWeight.SemiBold) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = RoyalBlue,
                                selectedTextColor = RoyalBlue,
                                indicatorColor = RoyalBlueContainer
                            )
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    newGroupName = ""
                    createGroupError = null
                    showCreateGroupDialog = true
                },
                containerColor = RoyalBlue,
                contentColor = Color.White,
                shape = CircleShape,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                },
                text = {
                    Text(
                        text = "Nova Conversa",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            )
        },
        containerColor = LightBg,
        modifier = modifier
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
        ) {
            // Barra de pesquisa arredondada (CircleShape) no topo com ícone de lupa
            Surface(
                shape = CircleShape,
                color = PureWhite,
                border = BorderStroke(1.dp, Slate200),
                shadowElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .clip(CircleShape)
                    .clickable { onNavigateToSearch() }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Pesquisar",
                        tint = Slate500,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Pesquisar conversas, @username...",
                        color = Slate400,
                        fontSize = 14.sp
                    )
                }
            }

            // Lista de conversas com Banner de Arquivadas no topo
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                // Banner / Item Fixo no topo: Conversas Arquivadas
                item {
                    Card(
                        onClick = onNavigateToArchived,
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        border = BorderStroke(1.dp, Slate200),
                        shape = RoundedCornerShape(16.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(RoyalBlueContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Archive,
                                    contentDescription = "Conversas Arquivadas",
                                    tint = RoyalBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Text(
                                text = "Conversas Arquivadas",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Slate900,
                                modifier = Modifier.weight(1f)
                            )

                            if (archivedCount > 0) {
                                Badge(
                                    containerColor = RoyalBlue,
                                    contentColor = Color.White
                                ) {
                                    Text(
                                        text = "$archivedCount",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (activeConversations.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Nenhuma conversa ativa",
                                fontSize = 14.sp,
                                color = Slate500
                            )
                        }
                    }
                } else {
                    items(activeConversations, key = { it.id }) { conversation ->
                        ConversationRow(
                            conversation = conversation,
                            onClick = { onConversationSelected(conversation) },
                            onLongClick = { selectedConversationForMenu = conversation },
                            onArchive = {
                                ChatRepository.archiveConversation(conversation.id)
                                scope.launch {
                                    snackbarHostState.showSnackbar("Conversa arquivada")
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // Modal / Dropdown Menu for Long Press Archive
    selectedConversationForMenu?.let { conversation ->
        AlertDialog(
            onDismissRequest = { selectedConversationForMenu = null },
            title = { Text(conversation.title, fontWeight = FontWeight.Bold) },
            text = { Text("O que pretende fazer com esta conversa?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        ChatRepository.archiveConversation(conversation.id)
                        selectedConversationForMenu = null
                        scope.launch {
                            snackbarHostState.showSnackbar("Conversa arquivada")
                        }
                    }
                ) {
                    Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Arquivar conversa", color = RoyalBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedConversationForMenu = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showCreateGroupDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateGroupDialog = false
            },
            title = {
                Text("Criar novo grupo", fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = newGroupName,
                        onValueChange = {
                            newGroupName = it
                            createGroupError = null
                        },
                        label = {
                            Text("Nome do grupo")
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    createGroupError?.let { error ->
                        Text(
                            text = error,
                            color = ErrorRed,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newGroupName.isBlank()) {
                            createGroupError = "Escreve um nome para o grupo."
                        } else {
                            scope.launch {
                                val result = RoomsApi.createRoom(
                                    newGroupName.trim()
                                )

                                result.onSuccess {
                                    ChatRepository.refreshRooms().onFailure { error ->
                                        snackbarHostState.showSnackbar(error.message ?: "Erro ao atualizar salas.")
                                    }
                                    showCreateGroupDialog = false
                                    newGroupName = ""
                                }.onFailure { error ->
                                    createGroupError = error.message
                                        ?: "Não foi possível criar o grupo."
                                }
                            }
                        }
                    }
                ) {
                    Text("Criar", fontWeight = FontWeight.Bold, color = RoyalBlue)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreateGroupDialog = false
                    }
                ) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConversationRow(
    conversation: Conversation,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onArchive: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, Slate200),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    showMenu = true
                    onLongClick()
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar circular (52.dp) com iniciais ou ícone de grupo
            Box {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(
                            if (conversation.isGroup) RoyalBlueContainer else Color(0xFFE2E8F0)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (conversation.isGroup) {
                        Icon(
                            imageVector = Icons.Default.Group,
                            contentDescription = null,
                            tint = RoyalBlue,
                            modifier = Modifier.size(26.dp)
                        )
                    } else {
                        Text(
                            text = conversation.title.take(1).uppercase(),
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = RoyalBlueDark
                        )
                    }
                }

                // Bolinha verde de estado online
                Box(
                    modifier = Modifier
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(OnlineGreen)
                        .align(Alignment.BottomEnd)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Coluna central: Nome e pré-visualização em 1 linha
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = conversation.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Slate900,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = conversation.lastMessage,
                    fontSize = 13.sp,
                    color = Slate500,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Coluna direita: Hora alinhada à direita e badge circular azul para mensagens não lidas
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = conversation.lastMessageTime,
                    fontSize = 12.sp,
                    color = if (conversation.unreadCount > 0) RoyalBlue else Slate400,
                    fontWeight = if (conversation.unreadCount > 0) FontWeight.Bold else FontWeight.Normal
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (conversation.unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(RoyalBlue),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${conversation.unreadCount}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Mais opções",
                                tint = Slate400,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Arquivar conversa") },
                                leadingIcon = {
                                    Icon(Icons.Default.Archive, contentDescription = null, tint = RoyalBlue)
                                },
                                onClick = {
                                    showMenu = false
                                    onArchive()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun HomeScreenPreview() {
    PulseChatTheme {
        HomeScreen(
            onConversationSelected = {},
            onNavigateToContacts = {},
            onNavigateToProfile = {},
            onNavigateToSearch = {},
            onNavigateToArchived = {}
        )
    }
}
