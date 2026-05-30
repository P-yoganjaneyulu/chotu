package com.chotu.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.chotu.AppStateManager
import com.chotu.ui.components.*
import com.chotu.ui.foundation.*
import com.chotu.voice.PreferencesManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    preferencesManager: PreferencesManager,
    onComplete: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { 6 }) // 6 pages now: Identity, Promise, SetAssistant, API Key, FirstTask, Permissions
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Hilt EntryPoint for AppStateManager
    val appStateManager = remember {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            OnboardingScreenEntryPoint::class.java
        ).appStateManager()
    }
    
    // Permission states
    var microphoneGranted by remember { mutableStateOf(false) }
    var overlayGranted by remember { mutableStateOf(false) }
    var shizukuInstalled by remember { mutableStateOf(false) }
    var shizukuGranted by remember { mutableStateOf(false) }
    var showShizukuHelp by remember { mutableStateOf(false) }
    
    // Progressive permission rationale dialog state
    var showRationale by remember { mutableStateOf(false) }
    var currentRationale by remember { mutableStateOf("") }
    var showDenialDialog by remember { mutableStateOf(false) }
    var denialPermissionType by remember { mutableStateOf("") }
    
    // Function to check all permissions
    fun checkPermissions() {
        microphoneGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        overlayGranted = Settings.canDrawOverlays(context)
        shizukuInstalled = appStateManager.isShizukuInstalled()
        shizukuGranted = appStateManager.checkShizukuPermission()
    }
    
    // Check permissions initially
    LaunchedEffect(Unit) {
        checkPermissions()
    }
    
    // Use lifecycle observer to detect when app returns from settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Re-check permissions when app resumes (user returned from settings)
                checkPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    
    // Permission launchers with denial detection
    val microphoneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        microphoneGranted = isGranted
        if (!isGranted) {
            denialPermissionType = "microphone"
            showDenialDialog = true
        }
    }
    
    val allPermissionsGranted = microphoneGranted && overlayGranted
    
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Progress Dots
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(6) { index ->
                    val isActive = pagerState.currentPage == index
                    // Minimum touch target of 48dp for accessibility
                    Box(modifier = Modifier.size(48.dp)) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(if (isActive) 10.dp else 8.dp),
                            shape = CircleShape,
                            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ) {}
                    }
                }
            }
            
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                when (page) {
                    0 -> Step1Identity()
                    1 -> Step3Promise()
                    2 -> Step4SetAssistant(
                        onOpenVoiceSettings = {
                            // Open voice input settings
                            val intent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
                            context.startActivity(intent)
                        },
                        onSkip = {
                            // Just continue to next step
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        }
                    )
                    3 -> Step5ApiKey(
                        preferencesManager = preferencesManager,
                        onSkip = {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        }
                    )
                    4 -> Step5FirstTask(onComplete = onComplete)
                    5 -> Step6Permissions(
                        onComplete = onComplete,
                        microphoneGranted = microphoneGranted,
                        overlayGranted = overlayGranted,
                        shizukuInstalled = shizukuInstalled,
                        shizukuGranted = shizukuGranted,
                        showShizukuHelp = showShizukuHelp,
                        showRationale = showRationale,
                        currentRationale = currentRationale,
                        showDenialDialog = showDenialDialog,
                        denialPermissionType = denialPermissionType,
                        onDismissDenialDialog = { showDenialDialog = false },
                        onRequestMicrophone = { microphoneLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onRequestOverlay = { 
                            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                            context.startActivity(intent)
                        },
                        onRequestShizuku = {
                            if (!shizukuInstalled) {
                                val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                                    "market://details?id=moe.shizuku.privileged.api"))
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                if (intent.resolveActivity(context.packageManager) != null) {
                                    context.startActivity(intent)
                                } else {
                                    val webIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                                        "https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api"))
                                    webIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(webIntent)
                                }
                            } else if (!shizukuGranted) {
                                appStateManager.requestShizukuPermission()
                            }
                        },
                        onShowShizukuHelp = { showShizukuHelp = true },
                        onPermissionDenied = { permissionType ->
                            denialPermissionType = permissionType
                            showDenialDialog = true
                        }
                    )
                }
            }
            
            // Bottom Action
            if (pagerState.currentPage < 5) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(24.dp)
                ) {
                    Button(
                        onClick = {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text(
                            when (pagerState.currentPage) {
                                0 -> ChotuUI.WELCOME_CTA
                                1 -> ChotuUI.PROMISE_CTA
                                else -> ChotuUI.CONTINUE
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Step1Identity() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(modifier = Modifier.height(48.dp))
        Text(
            text = ChotuUI.WELCOME_TITLE,
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center
        )
        Text(
            text = ChotuUI.WELCOME_NAME,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = ChotuUI.WELCOME_TAGLINE,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun Step3Promise() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(64.dp))
        Spacer(modifier = Modifier.height(32.dp))
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = ChotuUI.PROMISE_TITLE,
                    style = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.primary)
                )
                Spacer(modifier = Modifier.height(24.dp))
                PromiseItem(ChotuUI.PROMISE_1_TITLE, ChotuUI.PROMISE_1_BODY)
                Spacer(modifier = Modifier.height(16.dp))
                PromiseItem(ChotuUI.PROMISE_2_TITLE, ChotuUI.PROMISE_2_BODY)
                Spacer(modifier = Modifier.height(16.dp))
                PromiseItem(ChotuUI.PROMISE_3_TITLE, ChotuUI.PROMISE_3_BODY)
            }
        }
    }
}

@Composable
private fun PromiseItem(title: String, body: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(text = title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            Text(text = body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Step4SetAssistant(
    onOpenVoiceSettings: () -> Unit,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(64.dp))
        
        // Assistant icon
        Surface(
            modifier = Modifier.size(80.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = "Microphone",
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        Text(
            text = ChotuUI.SET_ASSISTANT_TITLE, 
            style = MaterialTheme.typography.headlineSmall, 
            textAlign = TextAlign.Center
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Text(
            text = "Set Chotu as your default voice assistant to activate it hands-free with \"Hey Chotu\" or by long-pressing the home button.", 
            style = MaterialTheme.typography.bodyMedium, 
            color = MaterialTheme.colorScheme.onSurfaceVariant, 
            textAlign = TextAlign.Center
        )
        
        Spacer(modifier = Modifier.height(32.dp))
        
        // Info card
        ElevatedCard(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "How it works:",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Text("1. ", style = MaterialTheme.typography.bodySmall)
                    Text("Tap the button below to open settings", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.Top) {
                    Text("2. ", style = MaterialTheme.typography.bodySmall)
                    Text("Select 'Chotu' under Voice assistant", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.Top) {
                    Text("3. ", style = MaterialTheme.typography.bodySmall)
                    Text("Enable 'From screen' or 'Always'", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        
        Spacer(modifier = Modifier.weight(1f))
        
        // Primary button - Open Settings
        Button(
            onClick = onOpenVoiceSettings,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(ChotuUI.SET_ASSISTANT_CTA)
        }
        
        Spacer(modifier = Modifier.height(12.dp))
        
        // Skip button
        TextButton(
            onClick = onSkip,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(ChotuUI.SET_ASSISTANT_SKIP)
        }
    }
}

@Composable
private fun Step5FirstTask(onComplete: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(64.dp))
        Text(text = ChotuUI.FIRST_TASK_TITLE, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(48.dp))
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(modifier = Modifier.height(24.dp))
                Text(text = ChotuUI.INPUT_PLACEHOLDER, color = MaterialTheme.colorScheme.outline)
                Spacer(modifier = Modifier.height(32.dp))
                FilledIconButton(onClick = onComplete, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.Send, contentDescription = "Mic")
                }
            }
        }
    }
}

/**
 * Step 5: Groq API Key configuration.
 * This is critical for LLM-as-Router to work.
 */
@Composable
private fun Step5ApiKey(
    preferencesManager: PreferencesManager,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    var apiKey by remember { mutableStateOf(preferencesManager.getGroqLlmApiKey()) }
    var showKey by remember { mutableStateOf(false) }
    var isValid by remember { mutableStateOf<Boolean?>(null) }
    
    // Validate API key format (should start with gsk_)
    fun validateKey(key: String): Boolean {
        return key.startsWith("gsk_") && key.length > 20
    }
    
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(48.dp))
        
        // Key icon
        Surface(
            modifier = Modifier.size(80.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "API Key",
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        Text(
            text = "Groq API Key",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Text(
            text = "To enable AI-powered voice responses, Chotu needs a Groq API key. This is optional but recommended for the best experience.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        
        Spacer(modifier = Modifier.height(24.dp))
        
        // API Key input field
        OutlinedTextField(
            value = apiKey,
            onValueChange = { 
                apiKey = it
                isValid = if (it.isBlank()) null else validateKey(it)
            },
            label = { Text("API Key (required)") },
            placeholder = { Text("gsk_...") },
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(
                        imageVector = if (showKey) Icons.Default.Info else Icons.Default.Lock,
                        contentDescription = if (showKey) "Hide" else "Show"
                    )
                }
            },
            isError = isValid == false,
            modifier = Modifier.fillMaxWidth()
        )
        
        // Validation message
        isValid?.let { valid ->
            if (!valid && apiKey.isNotBlank()) {
                Text(
                    text = "Invalid API key format. Should start with 'gsk_'",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        // Get API Key link
        TextButton(
            onClick = {
                val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://console.groq.com/keys"))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(intent)
                } catch (e: Exception) {
                    // Handle if no browser available
                }
            }
        ) {
            Text("Get a free API key")
        }
        
        Spacer(modifier = Modifier.weight(1f))
        
        // Save button
        Button(
            onClick = {
                if (apiKey.isNotBlank()) {
                    preferencesManager.setGroqLlmApiKey(apiKey)
                }
                onSkip()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (apiKey.isBlank()) "Skip" else "Save & Continue")
        }
        
        if (apiKey.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = onSkip,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Skip")
            }
        }
    }
}

@Composable
private fun Step6Permissions(
    onComplete: () -> Unit,
    microphoneGranted: Boolean,
    overlayGranted: Boolean,
    shizukuInstalled: Boolean,
    shizukuGranted: Boolean,
    showShizukuHelp: Boolean,
    onRequestMicrophone: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestShizuku: () -> Unit,
    onShowShizukuHelp: () -> Unit,
    showRationale: Boolean = false,
    currentRationale: String = "",
    showDenialDialog: Boolean = false,
    denialPermissionType: String = "",
    onDismissDenialDialog: () -> Unit = {},
    onPermissionDenied: (String) -> Unit = {}
) {
    val context = LocalContext.current
    
    // Progressive permission rationale dialog
    if (showRationale) {
        AlertDialog(
            onDismissRequest = { 
                if (!microphoneGranted) {
                    onRequestMicrophone()
                } else if (!overlayGranted) {
                    onRequestOverlay()
                }
            },
            title = { Text("Permission Required") },
            text = { Text(currentRationale) },
            confirmButton = {
                TextButton(onClick = {
                    if (!microphoneGranted) {
                        onRequestMicrophone()
                    } else if (!overlayGranted) {
                        onRequestOverlay()
                    }
                }) {
                    Text("Continue")
                }
            }
        )
    }
    
    if (showShizukuHelp) {
        ShizukuHelpDialog(onDismiss = onShowShizukuHelp)
        return
    }

    // Permission denial dialog - shows consequences of denying permissions
    if (showDenialDialog) {
        AlertDialog(
            onDismissRequest = onDismissDenialDialog,
            title = { Text("Permission Required") },
            text = {
                Column {
                    Text(
                        when (denialPermissionType) {
                            "microphone" -> "Microphone permission is required for voice commands. Without it, you can still type your commands but voice input won't work."
                            "overlay" -> "Overlay permission is required for the floating assistant. Without it, the assistant won't be able to display on top of other apps."
                            else -> "This permission is required for Chotu to work properly."
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "You can grant this permission later in Settings > Apps > Chotu > Permissions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissDenialDialog) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    onDismissDenialDialog()
                    when (denialPermissionType) {
                        "microphone" -> {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = android.net.Uri.fromParts("package", context.packageName, null)
                            }
                            context.startActivity(intent)
                        }
                    }
                }) {
                    Text("Open Settings")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(modifier = Modifier.size(80.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Spacer(modifier = Modifier.height(32.dp))
        Text(text = "Final Steps", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(16.dp))
        
        // Permission status
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Microphone", style = MaterialTheme.typography.bodyMedium)
            Text(
                if (microphoneGranted) "✓ Granted" else "✗ Required",
                style = MaterialTheme.typography.bodyMedium,
                color = if (microphoneGranted) ChotuColors.CHOTU_GOLD else ChotuColors.STATUS_CORAL
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Overlay", style = MaterialTheme.typography.bodyMedium)
            Text(
                if (overlayGranted) "✓ Granted" else "✗ Required",
                style = MaterialTheme.typography.bodyMedium,
                color = if (overlayGranted) ChotuColors.CHOTU_GOLD else ChotuColors.STATUS_CORAL
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        
        // Shizuku permission status (optional)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Shizuku (God Mode)", style = MaterialTheme.typography.bodyMedium)
                IconButton(onClick = onShowShizukuHelp, modifier = Modifier.size(20.dp)) {
                    Icon(
                        Icons.Default.Info, 
                        contentDescription = "Shizuku Help",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                when {
                    !shizukuInstalled -> "Not Installed"
                    shizukuGranted -> "✓ Ready"
                    else -> "Optional"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    !shizukuInstalled -> ChotuColors.ESPRESSO.copy(alpha = 0.6f)
                    shizukuGranted -> ChotuColors.CHOTU_GOLD
                    else -> ChotuColors.ESPRESSO.copy(alpha = 0.6f)
                }
            )
        }
        
        if (!shizukuInstalled || !shizukuGranted) {
            TextButton(
                onClick = onRequestShizuku,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (!shizukuInstalled) "Install Shizuku for God Mode" else "Enable Shizuku"
                )
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        Text(text = "Enable permissions to start using Chotu AI.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(32.dp))
        
        // Request permissions button - progressive with rationale
        Button(
            onClick = {
                if (!microphoneGranted) {
                    onRequestMicrophone()
                } else if (!overlayGranted) {
                    onRequestOverlay()
                } else {
                    onComplete()
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                when {
                    !microphoneGranted -> "Grant Microphone Permission"
                    !overlayGranted -> "Grant Overlay Permission"
                    else -> "Get Started"
                }
            )
        }
        
        if (microphoneGranted && overlayGranted) {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onComplete, modifier = Modifier.fillMaxWidth()) {
                Text("Skip")
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun OnboardingScreenPreview() {
    // Preview requires PreferencesManager - not available in compose preview
    // Use device/emulator to test
}

@Composable
private fun ShizukuHelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("How to Enable Shizuku (God Mode)") },
        text = {
            Column {
                Text(
                    """
                    Shizuku gives Chotu advanced system permissions for:

                    • Faster screenshot capture
                    • Background automation
                    • System-level operations

                    To enable:
                    
                    1. Install Shizuku from Play Store
                    2. Open Shotu → Settings → Developer Options
                    3. Enable "Wireless debugging"
                    4. Copy the pairing code
                    5. In Shizuku, tap "Pair" and enter code
                    6. Return here and tap "Enable Shizuku"

                    This step is optional but recommended.
                    """.trimIndent(),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Got it")
            }
        }
    )
}

/**
 * Hilt EntryPoint for accessing AppStateManager in Compose screens.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface OnboardingScreenEntryPoint {
    fun appStateManager(): AppStateManager
}
