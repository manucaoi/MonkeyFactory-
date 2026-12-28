package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AppScreen
import com.example.data.GameRepository
import com.example.ui.AuthScreen
import com.example.ui.GamePlayScreen
import com.example.ui.GameViewModel
import com.example.ui.HomeLobbyScreen
import com.example.ui.InventoryScreen
import com.example.ui.RoomsScreen
import com.example.ui.SettingsScreen
import com.example.ui.ShopScreen
import com.example.ui.theme.GillaPrimoTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GillaPrimoTheme {
                GillaPrimoApp()
            }
        }
    }
}

@Composable
private fun GillaPrimoApp() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            val vm: GameViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val dbId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(dbId)
                        GameViewModel(
                            repository = GameRepository(db),
                            currentUserId = user.uid,
                            displayNameFallback = user.displayName ?: "Gilla"
                        )
                    }
                }
            )
            AuthenticatedContent(vm)
        }
    }
}

@Composable
private fun AuthenticatedContent(viewModel: GameViewModel) {
    val screen by viewModel.currentScreen.collectAsStateWithLifecycle()
    when (screen) {
        AppScreen.HOME -> HomeLobbyScreen(viewModel)
        AppScreen.ROOMS -> RoomsScreen(viewModel)
        AppScreen.SHOP -> ShopScreen(viewModel)
        AppScreen.INVENTORY -> InventoryScreen(viewModel)
        AppScreen.SETTINGS -> SettingsScreen(viewModel)
        AppScreen.PLAYING -> GamePlayScreen(viewModel)
    }
}
