package pt.iade.ei.pulsechat.ui.screens.search

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pt.iade.ei.pulsechat.data.repository.ChatRepository
import pt.iade.ei.pulsechat.data.repository.SearchFilterOption
import pt.iade.ei.pulsechat.data.repository.SearchResultItem
import pt.iade.ei.pulsechat.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onNavigateToChat: (roomId: String, title: String) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(SearchFilterOption.TODOS) }
    val focusRequester = remember { FocusRequester() }

    val conversationsState by ChatRepository.conversations.collectAsState()
    val contactsState by ChatRepository.contacts.collectAsState()
    val messagesState by ChatRepository.messages.collectAsState()

    val searchResults = remember(searchQuery, selectedFilter, conversationsState, contactsState, messagesState) {
        ChatRepository.search(searchQuery, selectedFilter)
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Scaffold(
        topBar = {
            Surface(
                color = PureWhite,
                shadowElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    text = "Pesquisar conversas, @username ou mensagens...",
                                    color = Slate400,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Pesquisar",
                                    tint = RoyalBlue
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Limpar",
                                            tint = Slate500
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SoftGraySurface,
                                unfocusedContainerColor = SoftGraySurface,
                                focusedBorderColor = RoyalBlue,
                                unfocusedBorderColor = Color.Transparent
                            ),
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        TextButton(
                            onClick = onNavigateBack,
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(
                                text = "Cancelar",
                                color = RoyalBlue,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = selectedFilter == SearchFilterOption.TODOS,
                                onClick = { selectedFilter = SearchFilterOption.TODOS },
                                label = { Text("Todos", fontSize = 13.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = RoyalBlueContainer,
                                    selectedLabelColor = RoyalBlueDark
                                )
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedFilter == SearchFilterOption.UTILIZADORES_CHATS,
                                onClick = { selectedFilter = SearchFilterOption.UTILIZADORES_CHATS },
                                label = { Text("Utilizadores / Chats", fontSize = 13.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = RoyalBlueContainer,
                                    selectedLabelColor = RoyalBlueDark
                                )
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedFilter == SearchFilterOption.GRUPOS,
                                onClick = { selectedFilter = SearchFilterOption.GRUPOS },
                                label = { Text("Grupos", fontSize = 13.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = RoyalBlueContainer,
                                    selectedLabelColor = RoyalBlueDark
                                )
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedFilter == SearchFilterOption.ARQUIVADAS,
                                onClick = { selectedFilter = SearchFilterOption.ARQUIVADAS },
                                label = { Text("Arquivadas", fontSize = 13.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = RoyalBlueContainer,
                                    selectedLabelColor = RoyalBlueDark
                                )
                            )
                        }
                    }
                }
            }
        },
        containerColor = LightBg,
        modifier = modifier
    ) { paddingValues ->
        val hasContactsOrChats = searchResults.contactsAndChats.isNotEmpty()
        val hasMessages = searchResults.messages.isNotEmpty()

        if (!hasContactsOrChats && !hasMessages) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        tint = Slate300
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (searchQuery.isBlank()) "Escreva um nome, @username ou palavra para pesquisar" else "Nenhum resultado encontrado para \"$searchQuery\"",
                        fontSize = 14.sp,
                        color = Slate500
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp)
            ) {
                if (hasContactsOrChats) {
                    item {
                        Text(
                            text = "UTILIZADORES & CONVERSAS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Slate400,
                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                        )
                    }

                    items(searchResults.contactsAndChats, key = { "chat_${it.id}" }) { item ->
                        SearchContactOrChatRow(
                            item = item,
                            onClick = {
                                val destinationRoomId = item.roomId ?: "room_${item.id}"
                                onNavigateToChat(destinationRoomId, item.title)
                            }
                        )
                    }
                }

                if (hasMessages) {
                    item {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "MENSAGENS ENCONTRADAS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Slate400,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }

                    items(searchResults.messages, key = { "msg_${it.message.id}" }) { msgItem ->
                        SearchMessageRow(
                            item = msgItem,
                            searchQuery = searchQuery,
                            onClick = {
                                onNavigateToChat(msgItem.message.roomId, msgItem.roomTitle)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SearchContactOrChatRow(
    item: SearchResultItem.ContactOrChat,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, Slate200),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                item.isGroup -> RoyalBlueContainer
                                item.isArchived -> Slate200
                                else -> RoyalBlueContainer
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.isGroup) {
                        Icon(
                            imageVector = Icons.Default.Group,
                            contentDescription = null,
                            tint = RoyalBlue,
                            modifier = Modifier.size(24.dp)
                        )
                    } else {
                        Text(
                            text = item.title.take(1).uppercase(),
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = RoyalBlueDark
                        )
                    }
                }

                if (item.contact?.isOnline == true) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(OnlineGreen)
                            .align(Alignment.BottomEnd)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Slate900,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    item.username?.let { username ->
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "@$username",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = RoyalBlue
                        )
                    }

                    if (item.isArchived) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = Slate200,
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "Arquivada",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Slate500,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                item.lastMessage?.let { lastMsg ->
                    Text(
                        text = lastMsg,
                        fontSize = 13.sp,
                        color = Slate500,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            item.time?.let { timeStr ->
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = timeStr,
                    fontSize = 11.sp,
                    color = Slate400
                )
            }
        }
    }
}

@Composable
fun SearchMessageRow(
    item: SearchResultItem.MessageItem,
    searchQuery: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, Slate200),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(SoftGraySurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.ChatBubble,
                    contentDescription = null,
                    tint = RoyalBlue,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${item.senderName} em ${item.roomTitle}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Slate900,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Text(
                        text = item.formattedDate,
                        fontSize = 11.sp,
                        color = Slate400
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                val annotatedContent = remember(item.message.content, searchQuery) {
                    val fullText = item.message.content.ifBlank { item.message.attachment?.fileName ?: "" }
                    if (searchQuery.isBlank()) {
                        buildAnnotatedString { append(fullText) }
                    } else {
                        val startIndex = fullText.indexOf(searchQuery, ignoreCase = true)
                        if (startIndex >= 0) {
                            val endIndex = startIndex + searchQuery.length
                            buildAnnotatedString {
                                append(fullText.substring(0, startIndex))
                                withStyle(style = SpanStyle(background = Color(0xFFFEF08A), fontWeight = FontWeight.Bold, color = Color(0xFF854D0E))) {
                                    append(fullText.substring(startIndex, endIndex))
                                }
                                append(fullText.substring(endIndex))
                            }
                        } else {
                            buildAnnotatedString { append(fullText) }
                        }
                    }
                }

                Text(
                    text = annotatedContent,
                    fontSize = 13.sp,
                    color = Slate700,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun SearchScreenPreview() {
    PulseChatTheme {
        SearchScreen(
            onNavigateToChat = { _, _ -> },
            onNavigateBack = {}
        )
    }
}
