package com.chotu.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chotu.ui.components.BottomPillDock
import com.chotu.voice.VoiceState
import com.chotu.ui.foundation.ChotuColors
import com.chotu.ui.model.ChatMessage
import com.chotu.ui.model.MessageType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatSessionScreen(
    sessionId: String,
    onNavigateBack: () -> Unit,
    onOpenDrawer: () -> Unit,
    viewModel: HomeViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val listState = rememberLazyListState()

    var inputText by rememberSaveable { mutableStateOf("") }
    var isFocused by remember { mutableStateOf(false) }

    // Start LLM session when entering chat (like ChatGPT/Gemini)
    LaunchedEffect(Unit) {
        viewModel.onEnterChat()
    }

    // Clean up when leaving chat
    DisposableEffect(Unit) {
        onDispose {
            viewModel.onLeaveChat()
        }
    }

    // Auto-scroll to bottom when new messages arrive
    LaunchedEffect(uiState.messages.size, uiState.isTyping) {
        if (uiState.messages.isNotEmpty() || uiState.isTyping) {
            val targetIndex = uiState.messages.size + if (uiState.isTyping) 1 else 0
            if (targetIndex > 0) {
                listState.animateScrollToItem(targetIndex - 1)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Chat",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = ChotuColors.DEEP_ESPRESSO
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        onNavigateBack()
                    }) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Back",
                            tint = ChotuColors.DEEP_ESPRESSO
                        )
                    }
                },
                actions = {
                    // Menu button to open drawer (session history)
                    IconButton(onClick = onOpenDrawer) {
                        Icon(
                            imageVector = Icons.Default.Menu,
                            contentDescription = "Session history",
                            tint = ChotuColors.DEEP_ESPRESSO
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ChotuColors.CREAM
                )
            )
        },
        containerColor = ChotuColors.CREAM
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Chat messages
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 16.dp)
            ) {
                items(uiState.messages) { message ->
                    ChatBubble(message = message)
                }

                // Typing indicator
                if (uiState.isTyping) {
                    item {
                        TypingIndicator()
                    }
                }
            }

            // Input pill at bottom
            BottomPillDock(
                hintText = "Ask anything...",
                inputText = inputText,
                isFocused = isFocused,
                isActive = uiState.voiceState is VoiceState.Listening || uiState.voiceState is VoiceState.Processing,
                onTextChange = { inputText = it },
                onFocusChange = { isFocused = it },
                onMicClick = { viewModel.onPillTapped() },
                onSendClick = {
                    if (inputText.isNotBlank()) {
                        viewModel.onSendText(inputText)
                        inputText = ""
                    }
                }
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ChatBubble(message: ChatMessage) {
    val alignment = if (message.isUser) Alignment.CenterEnd else Alignment.CenterStart
    val bubbleColor = when {
        message.isUser -> ChotuColors.CHOTU_SAFFRON
        message.type == MessageType.ERROR -> ChotuColors.STATUS_CORAL.copy(alpha = 0.15f)
        else -> ChotuColors.WHITE
    }
    val textColor = when {
        message.isUser -> ChotuColors.WHITE
        message.type == MessageType.ERROR -> ChotuColors.STATUS_CORAL
        else -> ChotuColors.DEEP_ESPRESSO
    }
    val bubbleShape = if (message.isUser) {
        RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp)
    } else {
        RoundedCornerShape(20.dp, 20.dp, 20.dp, 4.dp)
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = alignment
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 300.dp),
            shape = bubbleShape,
            color = bubbleColor,
            shadowElevation = 1.dp
        ) {
            Text(
                text = message.text,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = textColor
            )
        }
    }
}

@Composable
private fun TypingIndicator() {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 4.dp),
            color = ChotuColors.WHITE,
            shadowElevation = 1.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                repeat(3) { index ->
                    val infiniteTransition = rememberInfiniteTransition(label = "typing")
                    val alpha by infiniteTransition.animateFloat(
                        initialValue = 0.3f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(
                                durationMillis = 600,
                                delayMillis = index * 200
                            ),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "dot$index"
                    )
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                ChotuColors.ESPRESSO.copy(alpha = alpha)
                            )
                    )
                }
            }
        }
    }
}
