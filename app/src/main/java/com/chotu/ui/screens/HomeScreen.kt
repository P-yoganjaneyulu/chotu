package com.chotu.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.chotu.ui.components.BottomPillDock
import com.chotu.ui.foundation.ChotuColors
import com.chotu.ui.foundation.ChotuSpacing
import com.chotu.voice.VoiceState
import android.net.ConnectivityManager
import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * Hint messages displayed in the input pill.
 */
private val hints = listOf(
    "Ask Chotu to check HDFC stock...",
    "Order biryani from Swiggy...",
    "Set morning alarm at 6AM...",
    "Find nearest petrol pump...",
    "Send message to Mom..."
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenDrawer: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToChat: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentHintIndex by viewModel.hintIndex.collectAsState()

    var inputText by rememberSaveable { mutableStateOf("") }
    var isFocused by remember { mutableStateOf(false) }
    var isOnline by remember { mutableStateOf(true) }

    // Network monitoring
    DisposableEffect(Unit) {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                Handler(Looper.getMainLooper()).post { isOnline = true }
            }
            override fun onLost(network: android.net.Network) {
                Handler(Looper.getMainLooper()).post { isOnline = false }
            }
        }
        connectivityManager.registerDefaultNetworkCallback(networkCallback)
        val network = connectivityManager.activeNetwork
        val capabilities = connectivityManager.getNetworkCapabilities(network)
        isOnline = capabilities != null

        onDispose {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        }
    }

    // Voice state -> overlay
    LaunchedEffect(uiState.voiceState) {
        if (uiState.voiceState is VoiceState.Listening) {
            inputText = ""
        }
        when (uiState.voiceState) {
            is VoiceState.Listening -> {
                com.chotu.ui.overlay.ChotuOverlayService.show(
                    context, "Listening...",
                    onStop = { viewModel.onStopTapped() }
                )
            }
            is VoiceState.Processing -> {
                com.chotu.ui.overlay.ChotuOverlayService.update("Processing...")
            }
            is VoiceState.Speaking -> {
                com.chotu.ui.overlay.ChotuOverlayService.update("Speaking...")
            }
            is VoiceState.Paused -> {
                com.chotu.ui.overlay.ChotuOverlayService.showTakeOver(
                    message = "Paused",
                    onContinue = { viewModel.onTakeoverComplete() }
                )
            }
            is VoiceState.Error -> { /* Show in chat */ }
            VoiceState.Idle -> {
                com.chotu.ui.overlay.ChotuOverlayService.hide(context)
            }
        }
    }

    // Error snackbar
    LaunchedEffect(uiState.error) {
        uiState.error?.let { error ->
            snackbarHostState.showSnackbar(
                message = "Error: $error",
                duration = SnackbarDuration.Short
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Chotu",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = ChotuColors.DEEP_ESPRESSO,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(
                            imageVector = Icons.Default.Menu,
                            contentDescription = "Menu",
                            tint = ChotuColors.DEEP_ESPRESSO
                        )
                    }
                },
                actions = {
                    Icon(
                        imageVector = if (isOnline) Icons.Default.Wifi else Icons.Default.WifiOff,
                        contentDescription = if (isOnline) "Online" else "Offline",
                        tint = if (isOnline) ChotuColors.CHOTU_GOLD else ChotuColors.STATUS_CORAL,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    IconButton(onClick = onNavigateToAccount) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = "Account",
                            tint = ChotuColors.DEEP_ESPRESSO
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ChotuColors.CREAM
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = ChotuColors.CREAM
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Push greeting + suggestions to upper area
            Spacer(modifier = Modifier.weight(1f))

            // Gemini-style greeting
            Text(
                text = "Hello!",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = ChotuColors.DEEP_ESPRESSO
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "What should I do?",
                style = MaterialTheme.typography.bodyLarge,
                color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
            )

            Spacer(modifier = Modifier.height(32.dp))

            // Suggestion chips
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(uiState.suggestions) { suggestion ->
                    SuggestionChip(
                        text = suggestion,
                        onClick = {
                            val sessionId = viewModel.onSuggestionClicked(suggestion)
                            onNavigateToChat(sessionId)
                        }
                    )
                }
            }

            // Push input pill to bottom
            Spacer(modifier = Modifier.weight(1f))

            // Input pill
            BottomPillDock(
                hintText = hints.getOrElse(currentHintIndex) { hints[0] },
                inputText = inputText,
                isFocused = isFocused,
                isActive = uiState.voiceState is VoiceState.Listening || uiState.voiceState is VoiceState.Processing,
                onTextChange = { inputText = it },
                onFocusChange = { isFocused = it },
                onMicClick = { viewModel.onPillTapped() },
                onSendClick = {
                    if (inputText.isNotBlank()) {
                        val sessionId = viewModel.onSuggestionClicked(inputText)
                        onNavigateToChat(sessionId)
                        inputText = ""
                    }
                }
            )

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SuggestionChip(
    text: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = ChotuColors.SAND,
        shadowElevation = 2.dp
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = ChotuColors.DEEP_ESPRESSO
        )
    }
}
