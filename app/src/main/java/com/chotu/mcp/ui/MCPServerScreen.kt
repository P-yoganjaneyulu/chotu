package com.chotu.mcp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.chotu.mcp.MCPPreferencesManager
import com.chotu.mcp.ServerConfig
import com.chotu.ui.foundation.ChotuColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * MCP Server Configuration Screen.
 * 
 * Placeholder UI for managing MCP server connections.
 * This screen will be enabled when full MCP implementation is ready.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MCPServerScreen(
    onNavigateBack: () -> Unit,
    onTestConnection: (String, String, String?) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    val prefsManager = remember { MCPPreferencesManager(context) }
    
    var servers by remember { mutableStateOf(prefsManager.getAllServerConfigs()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var selectedServer by remember { mutableStateOf<ServerConfig?>(null) }
    
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        "MCP Servers",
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
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = ChotuColors.CHOTU_SAFFRON,
                contentColor = Color.White
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Add Server")
            }
        },
        containerColor = ChotuColors.CREAM
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Spacer(modifier = Modifier.height(8.dp)) }
            
            // Info Card
            item {
                InfoCard()
            }
            
            // Server List
            if (servers.isEmpty()) {
                item {
                    EmptyServerList(onAddClick = { showAddDialog = true })
                }
            } else {
                items(servers, key = { it.id }) { server ->
                    ServerCard(
                        server = server,
                        onTestConnection = { 
                            onTestConnection(server.serverUrl, server.name, server.apiKey)
                        },
                        onEdit = { selectedServer = server },
                        onDelete = {
                            prefsManager.deleteServerConfig(it.id)
                            servers = prefsManager.getAllServerConfigs()
                        }
                    )
                }
            }
            
            item { Spacer(modifier = Modifier.height(80.dp)) }
        }
    }
    
    // Add Server Dialog
    if (showAddDialog) {
        AddServerDialog(
            onDismiss = { showAddDialog = false },
            onSave = { serverConfig ->
                prefsManager.saveServerConfig(serverConfig)
                servers = prefsManager.getAllServerConfigs()
                showAddDialog = false
            }
        )
    }
    
    // Edit Server Dialog
    selectedServer?.let { server ->
        EditServerDialog(
            server = server,
            onDismiss = { selectedServer = null },
            onSave = { updatedConfig ->
                prefsManager.saveServerConfig(updatedConfig)
                servers = prefsManager.getAllServerConfigs()
                selectedServer = null
            }
        )
    }
}

@Composable
private fun InfoCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.1f)
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = ChotuColors.CHOTU_SAFFRON,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "MCP Foundation",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = ChotuColors.DEEP_ESPRESSO
                    )
                )
                Text(
                    text = "Model Context Protocol servers for connecting AI to tools",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                    )
                )
            }
        }
    }
}

@Composable
private fun EmptyServerList(onAddClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onAddClick),
        colors = CardDefaults.cardColors(
            containerColor = ChotuColors.WHITE
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Dns,
                contentDescription = null,
                tint = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.5f),
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "No MCP Servers",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Medium,
                    color = ChotuColors.DEEP_ESPRESSO
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Add an MCP server to connect AI to tools",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                )
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onAddClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChotuColors.CHOTU_SAFFRON
                )
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Add Server")
            }
        }
    }
}

@Composable
private fun ServerCard(
    server: ServerConfig,
    onTestConnection: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (ServerConfig) -> Unit
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = ChotuColors.WHITE
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Status indicator
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            color = if (server.isEnabled) 
                                ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.1f)
                            else 
                                ChotuColors.ESPRESSO.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(8.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (server.isEnabled) 
                            Icons.Default.CloudDone 
                        else 
                            Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = if (server.isEnabled) 
                            ChotuColors.CHOTU_SAFFRON 
                        else 
                            ChotuColors.ESPRESSO.copy(alpha = 0.5f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                
                Spacer(modifier = Modifier.width(12.dp))
                
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = server.name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Medium,
                            color = ChotuColors.DEEP_ESPRESSO
                        )
                    )
                    Text(
                        text = server.serverUrl,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = ChotuColors.ESPRESSO.copy(alpha = 0.7f)
                        ),
                        maxLines = 1
                    )
                }
                
                // Connection status
                val statusText = when {
                    server.errorMessage != null -> "Error"
                    server.lastConnected != null -> "Connected"
                    else -> "Not tested"
                }
                val statusColor = when {
                    server.errorMessage != null -> Color.Red
                    server.lastConnected != null -> ChotuColors.CHOTU_SAFFRON
                    else -> ChotuColors.ESPRESSO.copy(alpha = 0.5f)
                }
                
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = statusColor.copy(alpha = 0.1f)
                ) {
                    Text(
                        text = statusText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = statusColor
                        )
                    )
                }
            }
            
            if (server.errorMessage != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = server.errorMessage,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = Color.Red
                    ),
                    maxLines = 2
                )
            }
            
            Spacer(modifier = Modifier.height(12.dp))
            
            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onTestConnection) {
                    Icon(
                        Icons.Default.NetworkCheck,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Test")
                }
                
                TextButton(onClick = onEdit) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit")
                }
                
                TextButton(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = Color.Red
                    )
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Delete")
                }
            }
        }
    }
    
    // Delete confirmation dialog
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Server") },
            text = { Text("Are you sure you want to delete '${server.name}'?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(server)
                        showDeleteConfirm = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = Color.Red)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddServerDialog(
    onDismiss: () -> Unit,
    onSave: (ServerConfig) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<TestResult?>(null) }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add MCP Server") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Server Name") },
                    placeholder = { Text("My MCP Server") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ChotuColors.CHOTU_SAFFRON
                    )
                )
                
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Server URL") },
                    placeholder = { Text("https://mcp.example.com") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ChotuColors.CHOTU_SAFFRON
                    )
                )
                
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key (optional)") },
                    placeholder = { Text("Bearer token or API key") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = if (showApiKey) 
                        VisualTransformation.None 
                    else 
                        PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showApiKey) "Hide" else "Show"
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ChotuColors.CHOTU_SAFFRON
                    )
                )
                
                // Test result
                testResult?.let { result ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = if (result.success) 
                            Color.Green.copy(alpha = 0.1f) 
                        else 
                            Color.Red.copy(alpha = 0.1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (result.success) Icons.Default.CheckCircle else Icons.Default.Error,
                                contentDescription = null,
                                tint = if (result.success) Color.Green else Color.Red
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = result.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (result.success) Color.Green else Color.Red
                            )
                        }
                    }
                }
                
                // Test button
                val scope = rememberCoroutineScope()
                if (!isTesting && testResult == null) {
                    TextButton(
                        onClick = {
                            isTesting = true
                            // Simulate test connection
                            scope.launch {
                                delay(1000)
                                testResult = TestResult(
                                    success = serverUrl.isNotBlank(),
                                    message = if (serverUrl.isNotBlank())
                                        "Connection successful"
                                    else
                                        "Please enter a server URL"
                                )
                                isTesting = false
                            }
                        },
                        enabled = serverUrl.isNotBlank()
                    ) {
                        Icon(Icons.Default.NetworkCheck, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Test Connection")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val config = ServerConfig(
                        id = java.util.UUID.randomUUID().toString(),
                        name = name,
                        serverUrl = serverUrl,
                        apiKey = apiKey.takeIf { it.isNotBlank() }
                    )
                    onSave(config)
                },
                enabled = name.isNotBlank() && serverUrl.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChotuColors.CHOTU_SAFFRON
                )
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditServerDialog(
    server: ServerConfig,
    onDismiss: () -> Unit,
    onSave: (ServerConfig) -> Unit
) {
    var name by remember { mutableStateOf(server.name) }
    var serverUrl by remember { mutableStateOf(server.serverUrl) }
    var apiKey by remember { mutableStateOf(server.apiKey ?: "") }
    var showApiKey by remember { mutableStateOf(false) }
    var isEnabled by remember { mutableStateOf(server.isEnabled) }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Server") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Server Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ChotuColors.CHOTU_SAFFRON
                    )
                )
                
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Server URL") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ChotuColors.CHOTU_SAFFRON
                    )
                )
                
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = if (showApiKey) 
                        VisualTransformation.None 
                    else 
                        PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ChotuColors.CHOTU_SAFFRON
                    )
                )
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Enable Server",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { isEnabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ChotuColors.CHOTU_SAFFRON,
                            checkedTrackColor = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.5f)
                        )
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val updatedConfig = server.copy(
                        name = name,
                        serverUrl = serverUrl,
                        apiKey = apiKey.takeIf { it.isNotBlank() },
                        isEnabled = isEnabled
                    )
                    onSave(updatedConfig)
                },
                enabled = name.isNotBlank() && serverUrl.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChotuColors.CHOTU_SAFFRON
                )
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private data class TestResult(
    val success: Boolean,
    val message: String
)

