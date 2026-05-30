package com.chotu.mcp.tools

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.chotu.mcp.ToolDefinition
import com.chotu.mcp.ToolResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Search contacts by name or phone number.
 */
class SearchContactsTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "search_contacts",
        description = "Search contacts by name or phone number",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "query" to mapOf(
                    "type" to "string",
                    "description" to "Search query (name or phone number)"
                ),
                "limit" to mapOf(
                    "type" to "integer",
                    "description" to "Maximum number of results (default: 10)"
                )
            ),
            "required" to listOf("query")
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) 
            != PackageManager.PERMISSION_GRANTED) {
            return ToolResult(success = false, error = "Permission denied: READ_CONTACTS")
        }

        val query = input["query"] as? String ?: return ToolResult(success = false, error = "Query required")
        val limit = (input["limit"] as? Number)?.toInt() ?: 10

        val contacts = withContext(Dispatchers.IO) {
            val result = mutableListOf<JSONObject>()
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
                while (cursor.moveToNext() && result.size < limit) {
                    val id = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID))
                    val name = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY))
                    val hasPhone = cursor.getInt(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.HAS_PHONE_NUMBER))

                    val contact = JSONObject().apply {
                        put("id", id)
                        put("name", name)
                        put("has_phone", hasPhone > 0)
                    }

                    if (hasPhone > 0) {
                        val phone = getPrimaryPhone(contentResolver, id)
                        contact.put("phone", phone)
                    }

                    result.add(contact)
                }
            }
            result
        }

        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("contacts", JSONArray(contacts))
                put("count", contacts.size)
            }.toString()
        )
    }

    private suspend fun getPrimaryPhone(contentResolver: ContentResolver, contactId: String): String? = withContext(Dispatchers.IO) {
        val phoneCursor = contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(contactId),
            null
        )

        phoneCursor?.use {
            if (it.moveToFirst()) {
                it.getString(it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER))
            } else null
        }
    }
}

/**
 * Get detailed information about a contact.
 */
class GetContactDetailsTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "get_contact_details",
        description = "Get detailed information about a contact",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "contact_id" to mapOf(
                    "type" to "string",
                    "description" to "Contact ID"
                )
            ),
            "required" to listOf("contact_id")
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) 
            != PackageManager.PERMISSION_GRANTED) {
            return ToolResult(success = false, error = "Permission denied: READ_CONTACTS")
        }

        val contactId = input["contact_id"] as? String 
            ?: return ToolResult(success = false, error = "Contact ID required")

        val contact = withContext(Dispatchers.IO) {
            val result = JSONObject()
            val contentResolver = context.contentResolver

            // Get basic info
            contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                null,
                "${ContactsContract.Contacts._ID} = ?",
                arrayOf(contactId),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    result.put("id", contactId)
                    result.put("name", cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)))
                    result.put("photo_uri", cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Contacts.PHOTO_URI)))
                }
            }

            // Get phone numbers
            val phones = mutableListOf<JSONObject>()
            contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                null,
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                arrayOf(contactId),
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    phones.add(JSONObject().apply {
                        put("number", cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)))
                        put("type", cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.TYPE)))
                    })
                }
            }
            result.put("phones", JSONArray(phones))

            // Get email addresses
            val emails = mutableListOf<JSONObject>()
            contentResolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                null,
                "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} = ?",
                arrayOf(contactId),
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    emails.add(JSONObject().apply {
                        put("email", cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.ADDRESS)))
                        put("type", cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.TYPE)))
                    })
                }
            }
            result.put("emails", JSONArray(emails))

            result
        }

        return ToolResult(success = true, output = contact.toString())
    }
}

/**
 * Get recently contacted people.
 */
class GetRecentContactsTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "get_recent_contacts",
        description = "Get recently contacted people",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "limit" to mapOf(
                    "type" to "integer",
                    "description" to "Maximum number of results (default: 10)"
                )
            )
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) 
            != PackageManager.PERMISSION_GRANTED) {
            return ToolResult(success = false, error = "Permission denied: READ_CALL_LOG")
        }

        val limit = (input["limit"] as? Number)?.toInt() ?: 10

        val contacts = withContext(Dispatchers.IO) {
            val result = mutableListOf<JSONObject>()
            val contentResolver = context.contentResolver

            contentResolver.query(
                Uri.parse("content://call_log/calls"),
                null, null, arrayOf(limit.toString()), "date DESC"
            )?.use { cursor ->
                while (cursor.moveToNext() && result.size < limit) {
                    val number = cursor.getString(cursor.getColumnIndexOrThrow("number"))
                    val date = cursor.getLong(cursor.getColumnIndexOrThrow("date"))
                    val name = cursor.getString(cursor.getColumnIndexOrThrow("name")) ?: number

                    result.add(JSONObject().apply {
                        put("name", name)
                        put("number", number)
                        put("last_contacted", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(date)))
                    })
                }
            }
            result
        }

        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("contacts", JSONArray(contacts))
                put("count", contacts.size)
            }.toString()
        )
    }
}

/**
 * Initiate a phone call to a contact.
 */
class DialContactTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "dial_contact",
        description = "Initiate a phone call to a contact",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "phone_number" to mapOf(
                    "type" to "string",
                    "description" to "Phone number to dial"
                ),
                "contact_name" to mapOf(
                    "type" to "string",
                    "description" to "Contact name to search and dial"
                )
            )
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        var phoneNumber = input["phone_number"] as? String

        // If no phone number provided, search by name
        if (phoneNumber == null) {
            val contactName = input["contact_name"] as? String
                ?: return ToolResult(success = false, error = "Phone number or contact name required")

            phoneNumber = searchContactByName(contactName)
            if (phoneNumber == null) {
                return ToolResult(success = false, error = "Contact not found: $contactName")
            }
        }

        // Open dialer with the number
        val intent = Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:$phoneNumber")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        
        try {
            context.startActivity(intent)
            return ToolResult(
                success = true,
                output = JSONObject().apply {
                    put("action", "dial")
                    put("number", phoneNumber)
                    put("message", "Dialer opened with $phoneNumber")
                }.toString()
            )
        } catch (e: Exception) {
            return ToolResult(success = false, error = "Failed to open dialer: ${e.message}")
        }
    }

    private suspend fun searchContactByName(name: String): String? = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) 
            != PackageManager.PERMISSION_GRANTED) {
            return@withContext null
        }

        val contentResolver = context.contentResolver
        val cursor = contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.HAS_PHONE_NUMBER),
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} LIKE ?",
            arrayOf("%$name%"),
            null
        )

        cursor?.use {
            if (it.moveToFirst()) {
                val id = it.getString(it.getColumnIndexOrThrow(ContactsContract.Contacts._ID))
                val hasPhone = it.getInt(it.getColumnIndexOrThrow(ContactsContract.Contacts.HAS_PHONE_NUMBER))
                
                if (hasPhone > 0) {
                    val phoneCursor = contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                        "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                        arrayOf(id),
                        null
                    )
                    return@withContext phoneCursor?.use { pc ->
                        if (pc.moveToFirst()) {
                            pc.getString(pc.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER))
                        } else null
                    }
                }
            }
        }
        null
    }
}

/**
 * Send SMS to a contact.
 */
class SendSmsTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "send_sms",
        description = "Open SMS composer with pre-filled recipient and message",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "phone_number" to mapOf(
                    "type" to "string",
                    "description" to "Recipient phone number"
                ),
                "message" to mapOf(
                    "type" to "string",
                    "description" to "SMS message content"
                ),
                "contact_name" to mapOf(
                    "type" to "string",
                    "description" to "Contact name to search for phone number"
                )
            ),
            "required" to listOf("message")
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        var phoneNumber = input["phone_number"] as? String
        val message = input["message"] as? String 
            ?: return ToolResult(success = false, error = "Message required")

        // If no phone number provided, search by name
        if (phoneNumber == null) {
            val contactName = input["contact_name"] as? String
            if (contactName != null) {
                phoneNumber = searchContactByName(contactName)
                if (phoneNumber == null) {
                    return ToolResult(success = false, error = "Contact not found: $contactName")
                }
            } else {
                return ToolResult(success = false, error = "Phone number or contact name required")
            }
        }

        // Open SMS composer
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:$phoneNumber")
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        
        try {
            context.startActivity(intent)
            return ToolResult(
                success = true,
                output = JSONObject().apply {
                    put("action", "compose_sms")
                    put("number", phoneNumber)
                    put("message_preview", message.take(50))
                }.toString()
            )
        } catch (e: Exception) {
            return ToolResult(success = false, error = "Failed to open SMS composer: ${e.message}")
        }
    }

    private suspend fun searchContactByName(name: String): String? = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) 
            != PackageManager.PERMISSION_GRANTED) {
            return@withContext null
        }

        val contentResolver = context.contentResolver
        val cursor = contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.HAS_PHONE_NUMBER),
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} LIKE ?",
            arrayOf("%$name%"),
            null
        )

        cursor?.use {
            if (it.moveToFirst()) {
                val id = it.getString(it.getColumnIndexOrThrow(ContactsContract.Contacts._ID))
                val hasPhone = it.getInt(it.getColumnIndexOrThrow(ContactsContract.Contacts.HAS_PHONE_NUMBER))
                
                if (hasPhone > 0) {
                    val phoneCursor = contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                        "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                        arrayOf(id),
                        null
                    )
                    return@withContext phoneCursor?.use { pc ->
                        if (pc.moveToFirst()) {
                            pc.getString(pc.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER))
                        } else null
                    }
                }
            }
        }
        null
    }
}
