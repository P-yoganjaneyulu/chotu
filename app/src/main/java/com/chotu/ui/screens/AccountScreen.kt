package com.chotu.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.chotu.App
import com.chotu.R
import com.chotu.hotword.WakeWordService
import com.chotu.skill.host.RegisteredSkill
import com.chotu.ui.foundation.ChotuColors
import com.chotu.voice.PreferencesManager
import com.chotu.voice.SttProvider
import com.chotu.voice.TtsProvider

/**
 * Account screen composable.
 * 
 * Main screen for user account settings including:
 * - Voice mode configuration (STT/TTS providers)
 * - Wake word detection
 * - Privacy settings
 * - AI configuration
 * 
 * Refactored to delegate UI components to AccountComponents.kt
 * for better maintainability and testability.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    onNavigateBack: () -> Unit,
    onNavigateToMCPServers: (() -> Unit)? = null,
    viewModel: AccountViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    // Use applicationContext to avoid memory leak - Activity context held by PreferencesManager
    val prefs = remember { PreferencesManager(context.applicationContext) }

    var highQualityMode by rememberSaveable { mutableStateOf(prefs.isHighQualityModeEnabled()) }
    var wakeWordEnabled by rememberSaveable { mutableStateOf(prefs.isWakeWordEnabled()) }
    var analyticsEnabled by rememberSaveable { mutableStateOf(prefs.isAnalyticsEnabled()) }
    var sttProvider by rememberSaveable { mutableStateOf(prefs.getSttProvider()) }
    var ttsProvider by rememberSaveable { mutableStateOf(prefs.getTtsProvider()) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }

    // Skills state
    val skills by viewModel.skills.collectAsState()

    // Initialize skills on first composition
    LaunchedEffect(Unit) {
        viewModel.initializeSkills()
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        "Account",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ChotuColors.CREAM
                )
            )
        },
        containerColor = ChotuColors.CREAM
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { Spacer(modifier = Modifier.height(8.dp)) }

            // High Quality Mode
            item {
                SettingsSection(title = "Voice Mode") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "High Quality Mode",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = ChotuColors.DEEP_ESPRESSO
                                )
                            )
                            Text(
                                text = "Use Groq STT + Sarvam TTS",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                                )
                            )
                        }
                        Switch(
                            checked = highQualityMode,
                            onCheckedChange = {
                                highQualityMode = it
                                prefs.setHighQualityMode(it)
                                if (it) {
                                    sttProvider = SttProvider.GROQ
                                    ttsProvider = TtsProvider.SARVAM
                                    prefs.setSttProvider(SttProvider.GROQ)
                                    prefs.setTtsProvider(TtsProvider.SARVAM)
                                } else {
                                    sttProvider = SttProvider.ANDROID
                                    ttsProvider = TtsProvider.ANDROID
                                    prefs.setSttProvider(SttProvider.ANDROID)
                                    prefs.setTtsProvider(TtsProvider.ANDROID)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ChotuColors.CHOTU_SAFFRON,
                                checkedTrackColor = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.5f)
                            )
                        )
                    }
                }
            }

            // Wake Word Detection
            item {
                SettingsSection(title = "Wake Word") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Hey Chotu Detection",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = ChotuColors.DEEP_ESPRESSO
                                )
                            )
                            Text(
                                text = "Always listen for wake phrase",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                                )
                            )
                        }
                        Switch(
                            checked = wakeWordEnabled,
                            onCheckedChange = { enabled ->
                                wakeWordEnabled = enabled
                                prefs.setWakeWordEnabled(enabled)
                                // Apply the setting to the wake word service
                                if (enabled) {
                                    WakeWordService.start(context)
                                } else {
                                    WakeWordService.stop(context)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ChotuColors.CHOTU_SAFFRON,
                                checkedTrackColor = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.5f)
                            )
                        )
                    }
                }
            }

            // Permissions Section
            item {
                SettingsSection(title = "Permissions") {
                    SettingsItem(
                        icon = Icons.Default.Lock,
                        title = "Permissions",
                        subtitle = "Manage app permissions",
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        }
                    )
                }
            }

            // Analytics Privacy Section
            item {
                SettingsSection(title = "Privacy") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Anonymous Analytics",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = ChotuColors.DEEP_ESPRESSO
                                )
                            )
                            Text(
                                text = "Help improve Chotu by sending anonymous usage stats",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                                )
                            )
                        }
                        Switch(
                            checked = analyticsEnabled,
                            onCheckedChange = { enabled ->
                                analyticsEnabled = enabled
                                prefs.setAnalyticsEnabled(enabled)
                                App.getTracker().setAnalyticsEnabled(enabled)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ChotuColors.CHOTU_SAFFRON,
                                checkedTrackColor = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.5f)
                            )
                        )
                    }
                }
            }

            // STT Provider - Speech-to-Text
            item {
                SettingsSection(title = "Speech-to-Text (STT) - Voice Input") {
                    SttProviderSelector(
                        selectedProvider = sttProvider,
                        onProviderSelected = {
                            sttProvider = it
                            prefs.setSttProvider(it)
                        },
                        apiKey = prefs.getSttApiKey(),
                        onApiKeySaved = { prefs.setSttApiKey(it) },
                        customUrl = prefs.getSttCustomUrl(),
                        onCustomUrlSaved = { prefs.setSttCustomUrl(it) },
                        enabled = highQualityMode
                    )
                }
            }

            // TTS Provider - Text-to-Speech
            item {
                SettingsSection(title = "Text-to-Speech (TTS) - Voice Output") {
                    TtsProviderSelector(
                        selectedProvider = ttsProvider,
                        onProviderSelected = {
                            ttsProvider = it
                            prefs.setTtsProvider(it)
                        },
                        apiKey = prefs.getTtsApiKey(),
                        onApiKeySaved = { prefs.setTtsApiKey(it) },
                        customUrl = prefs.getTtsCustomUrl(),
                        onCustomUrlSaved = { prefs.setTtsCustomUrl(it) },
                        enabled = highQualityMode
                    )
                }
            }

            // AI Configuration - Groq LLM API Key
            item {
                SettingsSection(title = "AI Configuration") {
                    GroqLlmApiKeyItem(
                        currentKey = prefs.getGroqLlmApiKey(),
                        onSave = { prefs.setGroqLlmApiKey(it) }
                    )
                }
            }

            // Advanced - Custom Configuration
            item {
                SettingsSection(title = "Advanced") {
                    // Always show the toggle
                    SettingsItem(
                        icon = Icons.Default.Settings,
                        title = "Custom Configuration",
                        subtitle = if (showAdvanced) "Hide custom endpoints" else "Show custom endpoints",
                        onClick = { showAdvanced = !showAdvanced }
                    )
                    // Expandable content
                    if (showAdvanced) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Custom API endpoints allow you to use your own server for voice processing.",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier.padding(bottom = 12.dp)
                            )
                            
                            // Custom STT URL
                            OutlinedTextField(
                                value = prefs.getSttCustomUrl(),
                                onValueChange = { prefs.setSttCustomUrl(it) },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Custom STT URL") },
                                placeholder = { Text("https://your-stt-server.com") },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ChotuColors.CHOTU_SAFFRON,
                                    unfocusedBorderColor = ChotuColors.SAND_DARK
                                )
                            )
                            
                            Spacer(modifier = Modifier.height(8.dp))
                            
                            // Custom TTS URL
                            OutlinedTextField(
                                value = prefs.getTtsCustomUrl(),
                                onValueChange = { prefs.setTtsCustomUrl(it) },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Custom TTS URL") },
                                placeholder = { Text("https://your-tts-server.com") },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ChotuColors.CHOTU_SAFFRON,
                                    unfocusedBorderColor = ChotuColors.SAND_DARK
                                )
                            )
                            
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            Button(
                                onClick = { /* Settings auto-save on change */ },
                                modifier = Modifier.align(Alignment.End),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ChotuColors.CHOTU_SAFFRON
                                )
                            ) {
                                Text("Apply", color = Color.White)
                            }
                        }
                    }
                }
            }

            // Skills
            item {
                SkillsSection(
                    skills = skills,
                    onSkillToggle = { skillId, enabled ->
                        viewModel.toggleSkill(skillId, enabled)
                    }
                )
            }

            // MCP
            item {
                SettingsSection(title = "MCP") {
                    SettingsItem(
                        icon = Icons.Default.Add,
                        title = stringResource(R.string.feature_mcp_servers),
                        subtitle = stringResource(R.string.feature_mcp_servers_desc),
                        onClick = { onNavigateToMCPServers?.invoke() },
                        enabled = true,
                        showComingSoonBadge = false,
                        showActiveBadge = true
                    )
                }
            }

            // About
            item {
                SettingsSection(title = "About") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Chotu",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = ChotuColors.DEEP_ESPRESSO
                            )
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Version 1.0.0",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                            )
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Made for India",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = ChotuColors.CHOTU_SAFFRON
                            )
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
    }
}
