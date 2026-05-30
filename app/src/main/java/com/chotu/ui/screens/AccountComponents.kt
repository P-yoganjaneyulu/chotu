package com.chotu.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.chotu.R
import com.chotu.skill.host.RegisteredSkill
import com.chotu.ui.foundation.ChotuColors
import com.chotu.voice.SttProvider
import com.chotu.voice.TtsProvider
import kotlinx.coroutines.delay

/**
 * Validation result for API keys.
 */
data class ApiKeyValidationResult(
    val isValid: Boolean,
    val error: String? = null
)

/**
 * Validates API key format based on provider.
 */
fun validateApiKey(apiKey: String, provider: String): ApiKeyValidationResult {
    if (apiKey.isBlank()) {
        return ApiKeyValidationResult(false, "API key cannot be empty")
    }
    
    val isValid = when (provider.lowercase()) {
        "groq" -> apiKey.length >= 20
        "sarvam" -> apiKey.length >= 20
        "google" -> apiKey.length >= 30
        "elevenlabs" -> apiKey.startsWith("sk_") && apiKey.length >= 20
        else -> apiKey.length >= 10
    }
    
    return if (isValid) {
        ApiKeyValidationResult(true)
    } else {
        ApiKeyValidationResult(false, "Invalid API key format for $provider")
    }
}

/**
 * Reusable UI components for the Account screen.
 * Extracted from AccountScreen.kt to reduce complexity and improve maintainability.
 */

/**
 * A settings section container with a title and content.
 */
@Composable
fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                color = ChotuColors.CHOTU_SAFFRON
            ),
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ChotuColors.WHITE,
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 2.dp
        ) {
            Column {
                content()
            }
        }
    }
}

/**
 * A clickable settings item with icon, title, subtitle, and optional badges.
 */
@Composable
fun SettingsItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    showComingSoonBadge: Boolean = false,
    showActiveBadge: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) ChotuColors.CHOTU_SAFFRON else ChotuColors.ESPRESSO.copy(alpha = 0.4f),
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) ChotuColors.DEEP_ESPRESSO else ChotuColors.ESPRESSO.copy(alpha = 0.4f)
                )
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = if (enabled) ChotuColors.ESPRESSO.copy(alpha = 0.7f) else ChotuColors.ESPRESSO.copy(alpha = 0.3f)
                )
            )
        }
        if (enabled) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowRight,
                contentDescription = null,
                tint = ChotuColors.ESPRESSO.copy(alpha = 0.5f)
            )
        } else if (showComingSoonBadge) {
            ComingSoonBadge()
        }
        
        // Show ACTIVE badge for enabled features that are active
        if (showActiveBadge) {
            ActiveBadge()
        }
    }
}

/**
 * Coming Soon badge with saffron styling for disabled features.
 */
@Composable
fun ComingSoonBadge(
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        color = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.15f)
    ) {
        Text(
            text = stringResource(R.string.coming_soon),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Medium,
                color = ChotuColors.CHOTU_SAFFRON
            )
        )
    }
}

/**
 * Active badge with green styling for enabled features.
 */
@Composable
fun ActiveBadge(
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        color = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.2f)
    ) {
        Text(
            text = "ACTIVE",
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                color = ChotuColors.CHOTU_SAFFRON
            )
        )
    }
}

/**
 * Provider selector for STT (Speech-to-Text) providers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SttProviderSelector(
    selectedProvider: SttProvider,
    onProviderSelected: (SttProvider) -> Unit,
    apiKey: String,
    onApiKeySaved: (String) -> Unit,
    customUrl: String,
    onCustomUrlSaved: (String) -> Unit,
    enabled: Boolean
) {
    var expanded by remember { mutableStateOf(false) }
    var apiKeyState by remember { mutableStateOf(apiKey) }
    var customUrlState by remember { mutableStateOf(customUrl) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val providerName = when (selectedProvider) {
        SttProvider.GROQ -> "groq"
        SttProvider.ANDROID -> "android"
        SttProvider.CUSTOM -> "custom"
    }

    Column(modifier = Modifier.padding(16.dp)) {
        ExposedDropdownMenuBox(
            expanded = expanded && enabled,
            onExpandedChange = { if (enabled) expanded = it }
        ) {
            OutlinedTextField(
                value = when (selectedProvider) {
                    SttProvider.GROQ -> "Groq Whisper (Recommended)"
                    SttProvider.ANDROID -> "Android Default (Offline)"
                    SttProvider.CUSTOM -> "Custom Endpoint"
                },
                onValueChange = {},
                readOnly = true,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(),
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ChotuColors.CHOTU_SAFFRON,
                    unfocusedBorderColor = ChotuColors.SAND_DARK
                )
            )
            ExposedDropdownMenu(
                expanded = expanded && enabled,
                onDismissRequest = { expanded = false }
            ) {
                SttProvider.entries.forEach { provider ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                when (provider) {
                                    SttProvider.GROQ -> "Groq Whisper (Recommended)"
                                    SttProvider.ANDROID -> "Android Default (Offline)"
                                    SttProvider.CUSTOM -> "Custom Endpoint"
                                }
                            )
                        },
                        onClick = {
                            onProviderSelected(provider)
                            expanded = false
                        }
                    )
                }
            }
        }

        if (selectedProvider == SttProvider.CUSTOM && enabled) {
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = customUrlState,
                onValueChange = { customUrlState = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Custom API URL") },
                placeholder = { Text("https://your-api.com/v1/transcribe") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ChotuColors.CHOTU_SAFFRON,
                    unfocusedBorderColor = ChotuColors.SAND_DARK
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = { onCustomUrlSaved(customUrlState) },
                colors = ButtonDefaults.buttonColors(containerColor = ChotuColors.CHOTU_SAFFRON)
            ) {
                Text("Save URL")
            }
        }

        if (selectedProvider == SttProvider.GROQ && enabled) {
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = apiKeyState,
                onValueChange = { 
                    apiKeyState = it
                    errorMessage = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Groq API Key") },
                placeholder = { Text("gsk_xxx") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ChotuColors.CHOTU_SAFFRON,
                    unfocusedBorderColor = ChotuColors.SAND_DARK
                )
            )
            
            // Show validation error if any
            errorMessage?.let { error ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = ChotuColors.STATUS_CORAL
                    )
                )
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    val validation = validateApiKey(apiKeyState, providerName)
                    if (validation.isValid) {
                        onApiKeySaved(apiKeyState)
                    } else {
                        errorMessage = validation.error
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = ChotuColors.CHOTU_SAFFRON)
            ) {
                Text("Save Key")
            }
        }
    }
}

/**
 * Provider selector for TTS (Text-to-Speech) providers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TtsProviderSelector(
    selectedProvider: TtsProvider,
    onProviderSelected: (TtsProvider) -> Unit,
    apiKey: String,
    onApiKeySaved: (String) -> Unit,
    customUrl: String,
    onCustomUrlSaved: (String) -> Unit,
    enabled: Boolean
) {
    var expanded by remember { mutableStateOf(false) }
    var apiKeyState by remember { mutableStateOf(apiKey) }
    var customUrlState by remember { mutableStateOf(customUrl) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val providerName = when (selectedProvider) {
        TtsProvider.SARVAM -> "sarvam"
        TtsProvider.GOOGLE -> "google"
        TtsProvider.ELEVENLABS -> "elevenlabs"
        TtsProvider.ANDROID -> "android"
        TtsProvider.CUSTOM -> "custom"
    }

    Column(modifier = Modifier.padding(16.dp)) {
        ExposedDropdownMenuBox(
            expanded = expanded && enabled,
            onExpandedChange = { if (enabled) expanded = it }
        ) {
            OutlinedTextField(
                value = when (selectedProvider) {
                    TtsProvider.SARVAM -> "Sarvam Bulbul (Recommended)"
                    TtsProvider.GOOGLE -> "Google Cloud TTS"
                    TtsProvider.ELEVENLABS -> "ElevenLabs"
                    TtsProvider.ANDROID -> "Android Default"
                    TtsProvider.CUSTOM -> "Custom Endpoint"
                },
                onValueChange = {},
                readOnly = true,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(),
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ChotuColors.CHOTU_SAFFRON,
                    unfocusedBorderColor = ChotuColors.SAND_DARK
                )
            )
            ExposedDropdownMenu(
                expanded = expanded && enabled,
                onDismissRequest = { expanded = false }
            ) {
                TtsProvider.entries.forEach { provider ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                when (provider) {
                                    TtsProvider.SARVAM -> "Sarvam Bulbul (Recommended)"
                                    TtsProvider.GOOGLE -> "Google Cloud TTS"
                                    TtsProvider.ELEVENLABS -> "ElevenLabs"
                                    TtsProvider.ANDROID -> "Android Default"
                                    TtsProvider.CUSTOM -> "Custom Endpoint"
                                }
                            )
                        },
                        onClick = {
                            onProviderSelected(provider)
                            expanded = false
                        }
                    )
                }
            }
        }

        if (selectedProvider == TtsProvider.CUSTOM && enabled) {
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = customUrlState,
                onValueChange = { customUrlState = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Custom API URL") },
                placeholder = { Text("https://your-tts.com/speak") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ChotuColors.CHOTU_SAFFRON,
                    unfocusedBorderColor = ChotuColors.SAND_DARK
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = { onCustomUrlSaved(customUrlState) },
                colors = ButtonDefaults.buttonColors(containerColor = ChotuColors.CHOTU_SAFFRON)
            ) {
                Text("Save URL")
            }
        }

        if ((selectedProvider == TtsProvider.SARVAM || selectedProvider == TtsProvider.GOOGLE || selectedProvider == TtsProvider.ELEVENLABS) && enabled) {
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = apiKeyState,
                onValueChange = { 
                    apiKeyState = it
                    errorMessage = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("API Key") },
                placeholder = { Text("Enter API key") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ChotuColors.CHOTU_SAFFRON,
                    unfocusedBorderColor = ChotuColors.SAND_DARK
                )
            )
            
            // Show validation error if any
            errorMessage?.let { error ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = ChotuColors.STATUS_CORAL
                    )
                )
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    val validation = validateApiKey(apiKeyState, providerName)
                    if (validation.isValid) {
                        onApiKeySaved(apiKeyState)
                    } else {
                        errorMessage = validation.error
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = ChotuColors.CHOTU_SAFFRON)
            ) {
                Text("Save Key")
            }
        }
    }
}

/**
 * API Key input item with show/hide toggle and save button.
 */
@Composable
fun ApiKeyItem(
    title: String,
    subtitle: String,
    value: String,
    onSave: (String) -> Unit,
    provider: String = "groq"
) {
    var apiKey by remember { mutableStateOf(value) }
    var isVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Medium,
                        color = ChotuColors.DEEP_ESPRESSO
                    )
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                    )
                )
            }
            IconButton(onClick = { isVisible = !isVisible }) {
                Text(
                    text = if (isVisible) "Hide" else "Show",
                    style = MaterialTheme.typography.labelSmall,
                    color = ChotuColors.ESPRESSO.copy(alpha = 0.6f)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = apiKey,
            onValueChange = { 
                apiKey = it
                errorMessage = null 
            },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    "Enter API key",
                    color = ChotuColors.ESPRESSO.copy(alpha = 0.4f)
                )
            },
            visualTransformation = if (isVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ChotuColors.CHOTU_SAFFRON,
                unfocusedBorderColor = ChotuColors.SAND_DARK,
                focusedTextColor = ChotuColors.DEEP_ESPRESSO,
                unfocusedTextColor = ChotuColors.DEEP_ESPRESSO
            )
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Show validation error if any
        errorMessage?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = ChotuColors.STATUS_CORAL
                ),
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        Button(
            onClick = {
                val validation = validateApiKey(apiKey, provider)
                if (validation.isValid) {
                    onSave(apiKey)
                } else {
                    errorMessage = validation.error
                }
            },
            modifier = Modifier.align(Alignment.End),
            colors = ButtonDefaults.buttonColors(
                containerColor = ChotuColors.CHOTU_SAFFRON
            )
        ) {
            Text("Save", color = Color.White)
        }
    }
}

/**
 * API Key input for Groq LLM (used for Chotu's AI processing).
 */
@Composable
fun GroqLlmApiKeyItem(
    currentKey: String,
    onSave: (String) -> Unit
) {
    var apiKey by remember { mutableStateOf(currentKey) }
    var isVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showSaveConfirmation by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Text(
            text = "Groq LLM API Key",
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.Medium,
                color = ChotuColors.DEEP_ESPRESSO
            )
        )
        Text(
            text = "Used for natural language understanding and tool calling",
            style = MaterialTheme.typography.bodySmall.copy(
                color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
            )
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = apiKey,
            onValueChange = { 
                apiKey = it
                errorMessage = null 
            },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    "gsk_xxx",
                    color = ChotuColors.ESPRESSO.copy(alpha = 0.4f)
                )
            },
            visualTransformation = if (isVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ChotuColors.CHOTU_SAFFRON,
                unfocusedBorderColor = ChotuColors.SAND_DARK
            ),
            trailingIcon = {
                IconButton(onClick = { isVisible = !isVisible }) {
                    Text(
                        text = if (isVisible) "Hide" else "Show",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        )

        errorMessage?.let { error ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = ChotuColors.STATUS_CORAL
                )
            )
        }

        // FIX: Show save confirmation
        if (showSaveConfirmation) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Saved",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = ChotuColors.CHOTU_GOLD
                )
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = {
                val validation = validateApiKey(apiKey, "groq")
                if (validation.isValid) {
                    onSave(apiKey)
                    showSaveConfirmation = true
                    // Auto-hide confirmation after 2 seconds
                    scope.launch {
                        delay(2000)
                        showSaveConfirmation = false
                    }
                } else {
                    errorMessage = validation.error
                }
            },
            modifier = Modifier.align(Alignment.End),
            colors = ButtonDefaults.buttonColors(
                containerColor = ChotuColors.CHOTU_SAFFRON
            )
        ) {
            Text("Save", color = Color.White)
        }
    }
}

/**
 * Skills section displaying all registered skills with enable/disable toggles.
 */
@Composable
fun SkillsSection(
    skills: List<RegisteredSkill>,
    onSkillToggle: (String, Boolean) -> Unit
) {
    SettingsSection(title = "Skills") {
        if (skills.isEmpty()) {
            // Show empty state
            Text(
                text = "No skills available",
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = ChotuColors.ESPRESSO.copy(alpha = 0.6f)
                )
            )
        } else {
            skills.forEach { skill ->
                SkillToggleItem(
                    skill = skill,
                    isEnabled = skill.isEnabled,
                    onToggle = { enabled -> onSkillToggle(skill.manifest.id, enabled) }
                )
            }
        }
    }
}

/**
 * Individual skill toggle item with name, description, and switch.
 */
@Composable
private fun SkillToggleItem(
    skill: RegisteredSkill,
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = skill.manifest.name,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Medium,
                        color = ChotuColors.DEEP_ESPRESSO
                    )
                )
                if (isEnabled) {
                    ActiveBadge()
                }
            }
            Text(
                text = skill.manifest.description,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                ),
                maxLines = 2
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = isEnabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ChotuColors.CHOTU_SAFFRON,
                checkedTrackColor = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.5f)
            )
        )
    }
}
