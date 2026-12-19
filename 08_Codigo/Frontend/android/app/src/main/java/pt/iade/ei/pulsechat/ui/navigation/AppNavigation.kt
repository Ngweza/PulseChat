package pt.iade.ei.pulsechat.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import pt.iade.ei.pulsechat.data.network.PulseSocketManager
import pt.iade.ei.pulsechat.data.network.MessagesApi
import pt.iade.ei.pulsechat.data.repository.ChatRepository
import org.json.JSONObject
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import pt.iade.ei.pulsechat.data.network.SessionManager
import pt.iade.ei.pulsechat.ui.screens.archived.ArchivedChatsScreen
import pt.iade.ei.pulsechat.ui.screens.auth.LoginScreen
import pt.iade.ei.pulsechat.ui.screens.auth.RegisterScreen
import pt.iade.ei.pulsechat.ui.screens.chat.ChatRoomScreen
import pt.iade.ei.pulsechat.ui.screens.chat.SharedMediaScreen
import pt.iade.ei.pulsechat.ui.screens.contacts.ContactsScreen
import pt.iade.ei.pulsechat.ui.screens.group.GroupDetailsScreen
import pt.iade.ei.pulsechat.ui.screens.home.HomeScreen
import pt.iade.ei.pulsechat.ui.screens.profile.ProfileSettingsScreen
import pt.iade.ei.pulsechat.ui.screens.search.SearchScreen
import pt.iade.ei.pulsechat.ui.screens.splash.SplashScreen
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object Screen {
    const val SPLASH = "splash"
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val HOME = "home"
    const val CHAT = "chat/{roomId}/{roomName}"
    const val CONTACTS = "contacts"
    const val GROUP_DETAILS = "group_details/{groupId}"
    const val PROFILE = "profile"
    const val SEARCH = "search"
    const val SHARED_MEDIA = "shared_media/{roomId}/{roomName}"
    const val ARCHIVED_CHATS = "archived_chats"

    fun createChatRoute(roomId: String, roomName: String): String {
        val encodedName = URLEncoder.encode(roomName, StandardCharsets.UTF_8.toString())
        return "chat/$roomId/$encodedName"
    }

    fun createGroupDetailsRoute(groupId: String): String {
        return "group_details/$groupId"
    }

    fun createSharedMediaRoute(roomId: String, roomName: String = "Conversa"): String {
        val encodedName = URLEncoder.encode(roomName, StandardCharsets.UTF_8.toString())
        return "shared_media/$roomId/$encodedName"
    }
}

@Composable
fun AppNavigation(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    startDestination: String = Screen.LOGIN
) {
    val notificationContext = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(Unit) {
        PulseSocketManager.client.incomingMessages.collect { (token, raw) ->
            if (SessionManager.token == token) {
                runCatching { MessagesApi.parseMessage(JSONObject(raw)) }.onSuccess { message ->
                    ChatRepository.mergeMessages(message.roomId, listOf(message))
                }.onFailure { error ->
                    android.util.Log.e("AppNavigation", "Erro ao receber mensagem", error)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        PulseSocketManager.client.conversationEvents.collect { (token, event, _) ->
            if (SessionManager.token == token && event == "conversation_request_received") {
                android.widget.Toast.makeText(notificationContext, "Recebeste um novo pedido de conversa.", android.widget.Toast.LENGTH_LONG).show()
            }

            if (SessionManager.token == token && event == "conversation_request_accepted") {
                val result = ChatRepository.refreshRooms()
                if (SessionManager.token == token) {
                    result.onFailure { android.util.Log.e("AppNavigation", "Erro ao atualizar conversas", it) }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        PulseSocketManager.client.connectionStatus.collect { status ->
            val token = SessionManager.token
            if (token != null && status == pt.iade.ei.pulsechat.data.network.ConnectionStatus.CONNECTED) {
                val result = ChatRepository.refreshRooms()
                if (SessionManager.token == token) {
                    result.onFailure { android.util.Log.e("AppNavigation", "Erro ao sincronizar conversas", it) }
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier
    ) {
        // 1. SplashScreen
        composable(Screen.SPLASH) {
            SplashScreen(
                onNavigateToHome = {
                    navController.navigate(Screen.HOME) {
                        popUpTo(Screen.SPLASH) { inclusive = true }
                    }
                },
                onNavigateToLogin = {
                    navController.navigate(Screen.LOGIN) {
                        popUpTo(Screen.SPLASH) { inclusive = true }
                    }
                }
            )
        }

        // 2. LoginScreen
        composable(Screen.LOGIN) {
            LoginScreen(
                onLoginSuccess = { token ->
                    SessionManager.token = token

                    navController.navigate(Screen.HOME) {
                        popUpTo(Screen.LOGIN) {
                            inclusive = true
                        }
                    }
                },
                onNavigateToRegister = {
                    navController.navigate(Screen.REGISTER)
                }
            )
        }

        // 3. RegisterScreen
        composable(Screen.REGISTER) {
            RegisterScreen(
                onRegisterSuccess = {
                    navController.navigate(Screen.HOME) {
                        popUpTo(Screen.LOGIN) { inclusive = true }
                    }
                },
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        // 4. HomeScreen (Lista de conversas)
        composable(Screen.HOME) {
            HomeScreen(
                onConversationSelected = { conversation ->
                    navController.navigate(Screen.createChatRoute(conversation.id, conversation.title))
                },
                onNavigateToContacts = {
                    navController.navigate(Screen.CONTACTS)
                },
                onNavigateToProfile = {
                    navController.navigate(Screen.PROFILE)
                },
                onNavigateToSearch = {
                    navController.navigate(Screen.SEARCH)
                },
                onNavigateToArchived = {
                    navController.navigate(Screen.ARCHIVED_CHATS)
                }
            )
        }

        // 5. ChatRoomScreen
        composable(
            route = Screen.CHAT,
            arguments = listOf(
                navArgument("roomId") { type = NavType.StringType },
                navArgument("roomName") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val roomId = backStackEntry.arguments?.getString("roomId") ?: ""
            val rawRoomName = backStackEntry.arguments?.getString("roomName") ?: ""
            val roomName = URLDecoder.decode(rawRoomName, StandardCharsets.UTF_8.toString())

            ChatRoomScreen(
                roomId = roomId,
                roomName = roomName,
                onNavigateBack = {
                    navController.popBackStack()
                },
                onOpenGroupDetails = { id ->
                    navController.navigate(Screen.createGroupDetailsRoute(id))
                },
                onOpenSharedMedia = { id ->
                    navController.navigate(Screen.createSharedMediaRoute(id, roomName))
                }
            )
        }

        // 6. ContactsScreen
        composable(Screen.CONTACTS) {
            ContactsScreen(
                onContactSelected = { contact ->
                    contact.roomId?.let { roomId -> navController.navigate(Screen.createChatRoute(roomId, contact.name)) }
                },
                onCreateGroupClicked = {
                    navController.navigate(Screen.createGroupDetailsRoute("new_group"))
                },
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        // 7. GroupDetailsScreen
        composable(
            route = Screen.GROUP_DETAILS,
            arguments = listOf(
                navArgument("groupId") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId") ?: ""

            GroupDetailsScreen(
                groupId = groupId,
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        // 8. ProfileSettingsScreen
        composable(Screen.PROFILE) {
            ProfileSettingsScreen(
                onLogout = {
                    pt.iade.ei.pulsechat.data.network.PulseSocketManager.client.disconnect()
                    pt.iade.ei.pulsechat.data.repository.ChatRepository.clearSession()
                    SessionManager.token = null
                    SessionManager.userId = null
                    SessionManager.username = null
                    navController.navigate(Screen.LOGIN) {
                        popUpTo(0) { inclusive = true }
                    }
                },
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        // 9. SearchScreen (Ecrã de Pesquisa Global e por Username)
        composable(Screen.SEARCH) {
            SearchScreen(
                onNavigateToChat = { roomId, title ->
                    navController.navigate(Screen.createChatRoute(roomId, title))
                },
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        // 10. SharedMediaScreen (Ecrã de Ficheiros Partilhados da Conversa)
        composable(
            route = Screen.SHARED_MEDIA,
            arguments = listOf(
                navArgument("roomId") { type = NavType.StringType },
                navArgument("roomName") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val roomId = backStackEntry.arguments?.getString("roomId") ?: ""
            val rawRoomName = backStackEntry.arguments?.getString("roomName") ?: ""
            val roomName = URLDecoder.decode(rawRoomName, StandardCharsets.UTF_8.toString())

            SharedMediaScreen(
                roomId = roomId,
                roomName = roomName,
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        // 11. ArchivedChatsScreen (Ecrã de Conversas Arquivadas)
        composable(Screen.ARCHIVED_CHATS) {
            ArchivedChatsScreen(
                onConversationSelected = { conversation ->
                    navController.navigate(Screen.createChatRoute(conversation.id, conversation.title))
                },
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
    }
}
