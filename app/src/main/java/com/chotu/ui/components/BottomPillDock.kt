package com.chotu.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.chotu.ui.foundation.ChotuColors
import com.chotu.ui.foundation.ChotuElevation

/**
 * BottomPillDock - Reusable Voice/Text Input Dock
 * 
 * A pill-shaped bottom dock component that supports both voice input (mic button)
 * and text input with send capability.
 * 
 * Features:
 * - Voice input via mic button (🎤)
 * - Text input with send button
 * - Active/inactive states with visual feedback
 * - Material Design 3 elevation using ChotuElevation.BottomPill (8.dp)
 * - Cream background with optional active state highlighting
 * 
 * @param inputText Current text in the input field
 * @param isFocused Whether the text field currently has focus
 * @param isActive Whether the voice assistant is in active state
 * @param hintText Placeholder text shown when input is empty
 * @param onTextChange Callback when text changes
 * @param onFocusChange Callback when focus state changes
 * @param onMicClick Callback when mic button is clicked
 * @param onSendClick Callback when send button is clicked
 * @param modifier Modifier for customization
 */
@Composable
fun BottomPillDock(
    inputText: String,
    isFocused: Boolean,
    isActive: Boolean,
    hintText: String,
    onTextChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onMicClick: () -> Unit,
    onSendClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillDescription = "Voice assistant. Tap mic to speak or type and tap send"
    
    // Debounce for MIC button to prevent rapid taps
    var lastClickTime by remember { mutableStateOf(0L) }
    
    fun onMicClickDebounced() {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastClickTime < 500L) {
            return // Ignore clicks within 500ms
        }
        lastClickTime = currentTime
        onMicClick()
    }
    
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(64.dp)
            .clip(RoundedCornerShape(32.dp))
            .semantics {
                contentDescription = pillDescription
            },
        color = if (isActive) ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.1f) else ChotuColors.CREAM,
        shadowElevation = ChotuElevation.BottomPill,
        shape = RoundedCornerShape(32.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Text input field
            BasicTextField(
                value = inputText,
                onValueChange = onTextChange,
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { onFocusChange(it.isFocused) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = ChotuColors.DEEP_ESPRESSO
                ),
                cursorBrush = SolidColor(ChotuColors.CHOTU_SAFFRON),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (inputText.isNotBlank()) {
                            onSendClick()
                        }
                    }
                ),
                decorationBox = { innerTextField ->
                    Box {
                        if (inputText.isEmpty()) {
                            Text(
                                text = hintText,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    color = ChotuColors.DEEP_ESPRESSO.copy(alpha = 0.6f)
                                )
                            )
                        }
                        innerTextField()
                    }
                }
            )

            Spacer(modifier = Modifier.width(8.dp))

            // Send button (appears when there's text)
            if (inputText.isNotBlank()) {
                IconButton(
                    onClick = onSendClick,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Send,
                        contentDescription = "Send text",
                        tint = ChotuColors.CHOTU_SAFFRON
                    )
                }
            } else {
                // Mic button (appears when input is empty)
                IconButton(
                    onClick = { onMicClickDebounced() },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Voice input",
                        tint = ChotuColors.DEEP_ESPRESSO
                    )
                }
            }
        }
    }
}
