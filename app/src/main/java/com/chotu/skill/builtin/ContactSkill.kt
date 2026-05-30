package com.chotu.skill.builtin

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.chotu.skill.IntentHandler
import com.chotu.skill.api.HostCapability
import com.chotu.skill.api.SkillContext
import com.chotu.skill.api.SkillManifest
import com.chotu.skill.api.SkillResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Contact skill that handles contact-related operations.
 * Supports searching contacts, viewing details, calling, and messaging.
 */
@Singleton
class ContactSkill @Inject constructor(
    private val context: Context
) : IntentHandler {
    
    private val json = Json { ignoreUnknownKeys = true }
    
    override val manifest = SkillManifest(
        id = "com.chotu.contact",
        name = "Contacts",
        version = "1.0.0",
        description = "Search and interact with contacts",
        permissions = listOf(HostCapability.CONTACTS.name),
        intents = listOf("call", "text", "message", "contact", "phone"),
        author = "Chotu Team"
    )
    
    override val intentKeywords = listOf(
        "call", "text", "message", "contact", "phone", "dial",
        "send message", "whatsapp", "search contact", "find contact",
        "show contact", "my contacts", "recent calls"
    )
    
    override suspend fun onInitialize(context: SkillContext) {
        // Load recent contacts if needed
    }
    
    override suspend fun onShutdown() {
        // Cleanup
    }
    
    override fun canHandle(input: String): Float {
        val lowerInput = input.lowercase()
        
        // High confidence for explicit contact actions
        val contactPatterns = listOf(
            "call", "dial", "phone", "text", "message", "whatsapp",
            "search contact", "find contact", "show contact", "who is",
            "contact", "contacts", "recent calls", "call history"
        )
        
        if (contactPatterns.any { lowerInput.contains(it) }) {
            return 0.9f
        }
        
        // Check for phone number pattern
        if (Regex("\\d{7,}").containsMatchIn(lowerInput)) {
            return 0.7f
        }
        
        // Check for known name patterns
        val namePatterns = listOf("call", "text", "message")
        if (namePatterns.any { lowerInput.contains(it) }) {
            val words = lowerInput.split(" ")
            if (words.size >= 2 && words.last().length > 2) {
                return 0.6f
            }
        }
        
        return 0f
    }
    
    override suspend fun handle(input: String, context: SkillContext): SkillResult {
        val lowerInput = input.lowercase()
        
        return when {
            lowerInput.contains("call") || lowerInput.contains("dial") -> handleCall(lowerInput, context)
            lowerInput.contains("text") || lowerInput.contains("message") || lowerInput.contains("whatsapp") -> handleMessage(lowerInput, context)
            lowerInput.contains("search") || lowerInput.contains("find") || lowerInput.contains("who is") -> handleSearch(lowerInput, context)
            lowerInput.contains("recent") || lowerInput.contains("call history") -> handleRecentCalls(context)
            else -> handleUnknown(lowerInput)
        }
    }
    
    private suspend fun handleCall(input: String, context: SkillContext): SkillResult {
        // Check permission
        if (!hasPermission(context, Manifest.permission.READ_CONTACTS)) {
            return SkillResult.speak("I need contact permission to help you make calls.")
        }
        
        // Extract contact name or number
        val query = extractContactQuery(input)
        
        if (query == null) {
            return SkillResult.speak("Who would you like to call?")
        }
        
        // Search for contact
        val contact = searchContact(query)
        
        if (contact == null) {
            return SkillResult.speak("I couldn't find a contact named $query.")
        }
        
        // Check if we have a phone number
        val phoneNumber = contact.phoneNumber
        if (phoneNumber == null) {
            return SkillResult.speak("${contact.displayName} doesn't have a phone number saved.")
        }
        
        // Open dialer
        val intent = Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:$phoneNumber")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        
        this.context.startActivity(intent)
        
        return SkillResult(
            text = "Opening dialer for ${contact.displayName}",
            data = mapOf(
                "action" to "call",
                "contact_id" to contact.id,
                "name" to contact.displayName,
                "number" to phoneNumber
            )
        )
    }
    
    private suspend fun handleMessage(input: String, context: SkillContext): SkillResult {
        if (!hasPermission(context, Manifest.permission.READ_CONTACTS)) {
            return SkillResult.speak("I need contact permission to help you send messages.")
        }
        
        val query = extractContactQuery(input)
        val message = extractMessage(input)
        
        if (query == null) {
            return SkillResult.speak("Who would you like to message?")
        }
        
        val contact = searchContact(query)
        
        if (contact == null) {
            return SkillResult.speak("I couldn't find a contact named $query.")
        }
        
        val phoneNumber = contact.phoneNumber
        if (phoneNumber == null) {
            return SkillResult.speak("${contact.displayName} doesn't have a phone number saved.")
        }
        
        // Open SMS composer
        val intent = if (input.contains("whatsapp")) {
            Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse("https://wa.me/${phoneNumber.replace(Regex("[^0-9]"), "")}${message?.let { "?text=${Uri.encode(it)}" } ?: ""}")
            }
        } else {
            Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("smsto:$phoneNumber")
                message?.let { putExtra("sms_body", it) }
            }
        }
        
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        this.context.startActivity(intent)
        
        return SkillResult(
            text = "Opening ${if (input.contains("whatsapp")) "WhatsApp" else "messages"} for ${contact.displayName}",
            data = mapOf(
                "action" to "message",
                "contact_id" to contact.id,
                "name" to contact.displayName,
                "via" to if (input.contains("whatsapp")) "whatsapp" else "sms"
            )
        )
    }
    
    private suspend fun handleSearch(input: String, context: SkillContext): SkillResult {
        if (!hasPermission(context, Manifest.permission.READ_CONTACTS)) {
            return SkillResult.speak("I need contact permission to search contacts.")
        }
        
        val query = extractContactQuery(input)
        
        if (query == null) {
            return SkillResult.speak("What name would you like to search for?")
        }
        
        val contacts = searchContacts(query, limit = 5)
        
        if (contacts.isEmpty()) {
            return SkillResult.speak("No contacts found matching '$query'.")
        }
        
        if (contacts.size == 1) {
            val contact = contacts.first()
            return SkillResult(
                text = buildContactInfo(contact),
                data = mapOf(
                    "contact_id" to contact.id,
                    "name" to contact.displayName,
                    "phone" to (contact.phoneNumber ?: "No phone number")
                )
            )
        }
        
        val options = contacts.mapIndexed { i, c -> "${i + 1}: ${c.displayName}" }.joinToString(", ")
        return SkillResult(
            text = "Found ${contacts.size} contacts: $options",
            data = mapOf("contacts" to contacts.map { it.id }.joinToString(","))
        )
    }
    
    private suspend fun handleRecentCalls(context: SkillContext): SkillResult {
        if (!hasPermission(context, Manifest.permission.READ_CALL_LOG)) {
            return SkillResult.speak("I need call log permission to show recent calls.")
        }
        
        val calls = getRecentCalls(limit = 10)
        
        if (calls.isEmpty()) {
            return SkillResult.speak("No recent calls found.")
        }
        
        val callList = calls.mapIndexed { i, call ->
            "${i + 1}: ${call.name ?: call.number} (${call.type})"
        }.joinToString(". ")
        
        return SkillResult(
            text = "Recent calls: $callList",
            data = mapOf("calls" to calls.map { it.number }.joinToString(","))
        )
    }
    
    private fun handleUnknown(input: String): SkillResult {
        return SkillResult.speak("I can help you call, text, or search contacts. What would you like to do?")
    }
    
    // ========== Helper Methods ==========
    
    private fun extractContactQuery(input: String): String? {
        // Remove action words
        val cleaned = input
            .replace(Regex("(call|dial|text|message|send|to|whatsapp)\\s*", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\d{7,}"), " ")  // Remove phone numbers from query
            .trim()
        
        return if (cleaned.length > 1) cleaned else null
    }
    
    private fun extractMessage(input: String): String? {
        // Try to extract quoted message
        val quotedMatch = Regex("[\"'](.*?)[\"']").find(input)
        if (quotedMatch != null) {
            return quotedMatch.groupValues[1]
        }
        
        // Try to extract after "that"
        if (input.contains("that")) {
            return input.substringAfter("that").trim().take(100)
        }
        
        return null
    }
    
    private suspend fun searchContact(query: String): ContactInfo? = withContext(Dispatchers.IO) {
        val contentResolver: ContentResolver = context.contentResolver
        
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.HAS_PHONE_NUMBER,
            ContactsContract.Contacts.PHOTO_URI
        )
        
        val selection = "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} LIKE ?"
        val selectionArgs = arrayOf("%$query%", "%$query%")
        
        contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID))
                val name = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY))
                val hasPhone = cursor.getInt(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.HAS_PHONE_NUMBER)) > 0
                
                var phoneNumber: String? = null
                if (hasPhone) {
                    phoneNumber = getPrimaryPhoneSync(contentResolver, id)
                }
                
                return@withContext ContactInfo(id, name, phoneNumber)
            }
        }
        
        null
    }
    
    private suspend fun searchContacts(query: String, limit: Int = 10): List<ContactInfo> = withContext(Dispatchers.IO) {
        val contacts = mutableListOf<ContactInfo>()
        val contentResolver: ContentResolver = context.contentResolver
        
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.HAS_PHONE_NUMBER
        )
        
        val selection = "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} LIKE ?"
        val selectionArgs = arrayOf("%$query%")
        
        contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )?.use { cursor ->
            while (cursor.moveToNext() && contacts.size < limit) {
                val id = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID))
                val name = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY))
                val hasPhone = cursor.getInt(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.HAS_PHONE_NUMBER)) > 0
                
                var phoneNumber: String? = null
                if (hasPhone) {
                    phoneNumber = getPrimaryPhoneSync(contentResolver, id)
                }
                
                contacts.add(ContactInfo(id, name, phoneNumber))
            }
        }
        
        contacts
    }
    
    private fun getPrimaryPhoneSync(contentResolver: ContentResolver, contactId: String): String? {
        val phoneCursor = contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(contactId),
            null
        )
        
        return phoneCursor?.use {
            if (it.moveToFirst()) {
                it.getString(it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER))
            } else null
        }
    }
    
    private suspend fun getRecentCalls(limit: Int = 10): List<RecentCall> = withContext(Dispatchers.IO) {
        val calls = mutableListOf<RecentCall>()
        val contentResolver: ContentResolver = context.contentResolver
        
        val projection = arrayOf(
            "number",
            "name",
            "date",
            "type"
        )
        
        contentResolver.query(
            Uri.parse("content://call_log/calls"),
            projection,
            null,
            null,
            "date DESC"
        )?.use { cursor ->
            while (cursor.moveToNext() && calls.size < limit) {
                val number = cursor.getString(cursor.getColumnIndexOrThrow("number"))
                val name = cursor.getString(cursor.getColumnIndexOrThrow("name"))
                val type = cursor.getInt(cursor.getColumnIndexOrThrow("type"))
                
                calls.add(RecentCall(
                    number = number,
                    name = name,
                    type = when (type) {
                        1 -> "incoming"
                        2 -> "outgoing"
                        3 -> "missed"
                        else -> "unknown"
                    }
                ))
            }
        }
        
        calls
    }
    
    private fun buildContactInfo(contact: ContactInfo): String {
        return buildString {
            append(contact.displayName)
            contact.phoneNumber?.let {
                append(". Phone: $it")
            }
        }
    }
    
    private fun hasPermission(context: SkillContext, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(
            this.context,
            permission
        ) == PackageManager.PERMISSION_GRANTED
    }
}

// ========== Data Classes ==========

data class ContactInfo(
    val id: String,
    val displayName: String,
    val phoneNumber: String?
)

data class RecentCall(
    val number: String,
    val name: String?,
    val type: String
)
