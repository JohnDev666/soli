package app.soli.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Snackbar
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import app.soli.android.ui.AdminScreen
import app.soli.android.ui.AppViewModel
import app.soli.android.ui.AuthScreen
import app.soli.android.ui.BrandLogo
import app.soli.android.ui.ChatScreen
import app.soli.android.ui.FriendsScreen
import app.soli.android.ui.ProfileScreen
import app.soli.android.ui.SoliTheme
import app.soli.android.ui.StoreScreen
import app.soli.android.ui.UiState
import app.soli.android.ui.UpdateBanner
import app.soli.android.ui.UpdateDialog
import app.soli.android.ui.MandatoryUpdateScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: AppViewModel = viewModel(factory = AppViewModel.factory(application))
            val state by vm.state.collectAsState()
            val dark = when (state.themeMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            LaunchedEffect(dark) {
                val controller = WindowCompat.getInsetsController(this@MainActivity.window, this@MainActivity.window.decorView)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
            SoliTheme(darkTheme = dark) {
                SoliApp(state, vm)
            }
        }
    }
}

@Composable
private fun SoliApp(state: UiState, vm: AppViewModel) {
    when {
        state.booting -> Splash()
        // Abaixo da versão mínima: bloqueia tudo até atualizar.
        state.mandatoryUpdate != null -> MandatoryUpdateScreen(state, vm)
        state.user == null -> AuthScreen(state, vm)
        else -> MainScaffold(state, vm)
    }
}

@Composable
private fun Splash() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BrandLogo(88.dp)
            Spacer(Modifier.height(16.dp))
            Text("Soli", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "carregando…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(22.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                strokeWidth = 2.5.dp,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private data class Tab(val key: String, val label: String, val icon: ImageVector, val badge: Int = 0)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MainScaffold(state: UiState, vm: AppViewModel) {
    var tab by rememberSaveable { mutableStateOf("chat") }
    val snackbarHostState = remember { SnackbarHostState() }
    var snackbarIsError by remember { mutableStateOf(false) }
    // Com edge-to-edge no Android 15 o adjustResize não encolhe a tela sozinho:
    // o imePadding sobe o conteúdo acima do teclado e a barra de abas some enquanto digita.
    val imeVisible = WindowInsets.isImeVisible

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
            snackbarIsError = false
            snackbarHostState.showSnackbar(it)
            vm.clearToast()
        }
    }
    LaunchedEffect(state.error) {
        state.error?.let {
            snackbarIsError = true
            snackbarHostState.showSnackbar(it)
            vm.clearError()
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = if (snackbarIsError) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.inverseSurface,
                    contentColor = if (snackbarIsError) MaterialTheme.colorScheme.onErrorContainer
                    else MaterialTheme.colorScheme.inverseOnSurface,
                )
            }
        },
        bottomBar = {
            if (!imeVisible) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t.key,
                            onClick = { tab = t.key },
                            icon = {
                                if (t.badge > 0) {
                                    BadgedBox(badge = {
                                        Badge { Text(if (t.badge > 99) "99+" else t.badge.toString()) }
                                    }) {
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
                Crossfade(targetState = tab, label = "tab-transition") { current ->
                    when (current) {
                        "chat" -> ChatScreen(state, vm)
                        "friends" -> FriendsScreen(state, vm)
                        "store" -> StoreScreen(state, vm)
                        "admin" -> AdminScreen(state, vm)
                        else -> ProfileScreen(state, vm)
                    }
                }
            }
        }
    }

    UpdateDialog(state, vm)
}
