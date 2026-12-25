package app.soli.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import app.soli.android.ui.AdminScreen
import app.soli.android.ui.AppViewModel
import app.soli.android.ui.AuthScreen
import app.soli.android.ui.ChatScreen
import app.soli.android.ui.FriendsScreen
import app.soli.android.ui.ProfileScreen
import app.soli.android.ui.SoliTheme
import app.soli.android.ui.StoreScreen
import app.soli.android.ui.UiState
import app.soli.android.ui.UpdateBanner
import app.soli.android.ui.UpdateDialog

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SoliTheme {
                val vm: AppViewModel = viewModel(factory = AppViewModel.factory(application))
                SoliApp(vm)
            }
        }
    }
}

@Composable
private fun SoliApp(vm: AppViewModel) {
    val state by vm.state.collectAsState()
    when {
        state.booting -> Splash()
        state.user == null -> AuthScreen(state, vm)
        else -> MainScaffold(state, vm)
    }
}

@Composable
private fun Splash() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

private data class Tab(val key: String, val label: String, val icon: ImageVector, val badge: Int = 0)

@Composable
private fun MainScaffold(state: UiState, vm: AppViewModel) {
    var tab by rememberSaveable { mutableStateOf("chat") }
    val snackbarHostState = remember { SnackbarHostState() }

    val friendsBadge = state.incomingRequests.size + state.dmUnread.values.sum()
    val tabs = buildList {
        add(Tab("chat", "Chat", Icons.Outlined.ChatBubbleOutline))
        add(Tab("friends", "Amigos", Icons.Outlined.People, friendsBadge))
        add(Tab("store", "Soli+", Icons.Outlined.Storefront))
        if (state.user?.isAdmin == true) add(Tab("admin", "Admin", Icons.Outlined.AdminPanelSettings))
        add(Tab("profile", "Perfil", Icons.Outlined.Person))
    }

    LaunchedEffect(tab) {
        when (tab) {
            "friends" -> vm.loadFriends()
            "store" -> vm.loadStore()
            "admin" -> vm.loadAdmin()
        }
    }
    LaunchedEffect(state.toast) {
        state.toast?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearToast()
        }
    }
    LaunchedEffect(state.error) {
        state.error?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearError()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t.key,
                        onClick = { tab = t.key },
                        icon = {
                            if (t.badge > 0) {
                                BadgedBox(badge = { Badge { Text(t.badge.toString()) } }) {
                                    Icon(t.icon, contentDescription = t.label)
                                }
                            } else {
                                Icon(t.icon, contentDescription = t.label)
                            }
                        },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            UpdateBanner(state, vm)
            Box(modifier = Modifier.fillMaxSize()) {
                when (tab) {
                    "chat" -> ChatScreen(state, vm)
                    "friends" -> FriendsScreen(state, vm)
                    "store" -> StoreScreen(state, vm)
                    "admin" -> AdminScreen(state, vm)
                    else -> ProfileScreen(state, vm)
                }
            }
        }
    }

    UpdateDialog(state, vm)
}
