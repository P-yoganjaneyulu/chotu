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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.chotu.core.memory.ExecutionLogEntity
import com.chotu.core.memory.TaskHistoryEntity
import com.chotu.ui.components.ShimmerSessionDetailHeader
import com.chotu.ui.components.ShimmerLogLine
import com.chotu.ui.foundation.ChotuColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(
    sessionId: String,
    onNavigateBack: () -> Unit,
    viewModel: SessionDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var showDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(sessionId) {
        viewModel.loadSession(sessionId)
    }

    Scaffold(
        topBar = {
            TopAppBar(  // Fixed: CenterAlignedTopAppBar doesn't support actions parameter
                title = {
                    Text(
                        "Session Detail",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete session"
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
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ShimmerSessionDetailHeader()
                    Spacer(modifier = Modifier.height(24.dp))
                    repeat(5) {
                        ShimmerLogLine()
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        } else if (uiState.error != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = uiState.error!!,
                        style = MaterialTheme.typography.bodyLarge,
                        color = ChotuColors.STATUS_CORAL
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = onNavigateBack) {
                        Text("Go Back")
                    }
                }
            }
        } else if (uiState.task == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Session not found",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ChotuColors.ESPRESSO
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = onNavigateBack) {
                        Text("Go Back")
                    }
                }
            }
        } else {
            val task = uiState.task
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                SessionHeader(
                    task = task!!,
                    isActive = uiState.isActive
                )

                Divider(
                    color = ChotuColors.SAND_DARK,
                    thickness = 1.dp,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                ExecutionLogsList(
                    logs = uiState.logs,
                    isActive = uiState.isActive
                )
            }
        }
    }

    // Delete confirmation dialog
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Session?") },
            text = { Text("This action cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSession(sessionId)
                    onNavigateBack()
                }) {
                    Text("Delete", color = ChotuColors.STATUS_CORAL)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SessionHeader(
    task: TaskHistoryEntity,
    isActive: Boolean
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        color = Color.White,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Intent",
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                    )
                )
                if (isActive) {
                    PulsingIndicator()
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = task.goal,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = ChotuColors.DEEP_ESPRESSO
                )
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Duration",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                        )
                    )
                    Text(
                        text = formatDuration(task.durationMs),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Medium,
                            color = ChotuColors.DEEP_ESPRESSO
                        )
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Status",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                        )
                    )
                    Text(
                        text = if (task.success) "Success" else "Failed",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Medium,
                            color = if (task.success) ChotuColors.CHOTU_SAFFRON else ChotuColors.STATUS_CORAL
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun ExecutionLogsList(
    logs: List<ExecutionLogEntity>,
    isActive: Boolean
) {
    val listState = rememberLazyListState()

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item { Spacer(modifier = Modifier.height(8.dp)) }

        items(logs) { log ->
            LogLine(log = log)
        }

        if (isActive) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    PulsingDot()
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Processing...",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = ChotuColors.ESPRESSO.copy(alpha = 0.6f)
                        )
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun LogLine(log: ExecutionLogEntity) {
    val tagColor = when (log.tag?.uppercase() ?: "DEFAULT") {
        "SEARCH" -> ChotuColors.CHOTU_SAFFRON
        "ACTION" -> Color(0xFF2196F3)
        "CONFIRM" -> Color(0xFF9C27B0)
        "ERROR" -> ChotuColors.STATUS_CORAL
        "SYSTEM" -> ChotuColors.ESPRESSO.copy(alpha = 0.6f)
        else -> ChotuColors.ESPRESSO
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Text(
            text = "[${formatTimestamp(log.timestamp)}]",
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = ChotuColors.ESPRESSO.copy(alpha = 0.5f)
            )
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = "[${log.tag?.uppercase() ?: "DEFAULT"}]",
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = tagColor
            )
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = log.message,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = ChotuColors.DEEP_ESPRESSO
            )
        )
    }
}

@Composable
private fun PulsingIndicator() {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Surface(
        modifier = Modifier.size(12.dp),
        shape = RoundedCornerShape(6.dp),
        color = ChotuColors.CHOTU_SAFFRON.copy(alpha = alpha)
    ) {}
}

@Composable
private fun PulsingDot() {
    val infiniteTransition = rememberInfiniteTransition(label = "dot")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Box(
        modifier = Modifier
            .size(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(ChotuColors.CHOTU_SAFFRON.copy(alpha = alpha))
    )
}

private fun formatDuration(durationMs: Long): String {
    val seconds = (durationMs / 1000) % 60
    val minutes = (durationMs / (1000 * 60)) % 60
    val hours = durationMs / (1000 * 60 * 60)

    return when {
        hours > 0 -> String.format("%02d:%02d:%02d", hours, minutes, seconds)
        else -> String.format("%02d:%02d", minutes, seconds)
    }
}

private fun formatTimestamp(timestamp: Long): String {
    val formatter = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss:SS")
    return java.time.Instant.ofEpochMilli(timestamp)
        .atZone(java.time.ZoneId.systemDefault())
        .toLocalTime()
        .format(formatter)
}
