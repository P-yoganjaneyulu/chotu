package com.chotu.mcp.tools

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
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
import java.util.TimeZone
import android.provider.AlarmClock
import java.util.Calendar

/**
 * Get calendar events.
 */
class GetCalendarEventsTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "get_calendar_events",
        description = "Get upcoming calendar events",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "days" to mapOf(
                    "type" to "integer",
                    "description" to "Number of days to look ahead (default: 7)"
                ),
                "limit" to mapOf(
                    "type" to "integer",
                    "description" to "Maximum number of events (default: 20)"
                )
            )
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) 
            != PackageManager.PERMISSION_GRANTED) {
            return ToolResult(success = false, error = "Permission denied: READ_CALENDAR")
        }

        val days = (input["days"] as? Number)?.toInt() ?: 7
        val limit = (input["limit"] as? Number)?.toInt() ?: 20

        val now = System.currentTimeMillis()
        val end = now + (days * 24 * 60 * 60 * 1000L)

        val events = withContext(Dispatchers.IO) {
            val result = mutableListOf<JSONObject>()
            val contentResolver = context.contentResolver

            val projection = arrayOf(
                CalendarContract.Events._ID,
                CalendarContract.Events.TITLE,
                CalendarContract.Events.DESCRIPTION,
                CalendarContract.Events.DTSTART,
                CalendarContract.Events.DTEND,
                CalendarContract.Events.EVENT_LOCATION,
                CalendarContract.Events.CALENDAR_DISPLAY_NAME
            )

            val selection = "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?"
            val selectionArgs = arrayOf(now.toString(), end.toString())

            contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${CalendarContract.Events.DTSTART} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext() && result.size < limit) {
                    result.add(JSONObject().apply {
                        put("id", cursor.getLong(cursor.getColumnIndexOrThrow(CalendarContract.Events._ID)))
                        put("title", cursor.getString(cursor.getColumnIndexOrThrow(CalendarContract.Events.TITLE)) ?: "No title")
                        put("description", cursor.getString(cursor.getColumnIndexOrThrow(CalendarContract.Events.DESCRIPTION)))
                        put("start", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                            .format(Date(cursor.getLong(cursor.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)))))
                        put("end", cursor.getLong(cursor.getColumnIndexOrThrow(CalendarContract.Events.DTEND)).takeIf { it > 0 }?.let {
                            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it))
                        })
                        put("location", cursor.getString(cursor.getColumnIndexOrThrow(CalendarContract.Events.EVENT_LOCATION)))
                        put("calendar", cursor.getString(cursor.getColumnIndexOrThrow(CalendarContract.Events.CALENDAR_DISPLAY_NAME)))
                    })
                }
            }
            result
        }

        return ToolResult(
            success = true,
            output = JSONObject().apply {
                put("events", JSONArray(events))
                put("count", events.size)
                put("period", "next $days days")
            }.toString()
        )
    }
}

/**
 * Create a calendar event.
 */
class CreateCalendarEventTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "create_calendar_event",
        description = "Create a new calendar event",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "title" to mapOf(
                    "type" to "string",
                    "description" to "Event title"
                ),
                "description" to mapOf(
                    "type" to "string",
                    "description" to "Event description"
                ),
                "location" to mapOf(
                    "type" to "string",
                    "description" to "Event location"
                ),
                "start_time" to mapOf(
                    "type" to "string",
                    "description" to "Start time in ISO format (e.g., 2024-01-15T10:00)"
                ),
                "end_time" to mapOf(
                    "type" to "string",
                    "description" to "End time in ISO format (e.g., 2024-01-15T11:00)"
                ),
                "all_day" to mapOf(
                    "type" to "boolean",
                    "description" to "Whether this is an all-day event"
                )
            ),
            "required" to listOf("title", "start_time")
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) 
            != PackageManager.PERMISSION_GRANTED) {
            return ToolResult(success = false, error = "Permission denied: WRITE_CALENDAR")
        }

        val title = input["title"] as? String 
            ?: return ToolResult(success = false, error = "Title required")
        val startTimeStr = input["start_time"] as? String
            ?: return ToolResult(success = false, error = "Start time required")
        val endTimeStr = input["end_time"] as? String
        val description = input["description"] as? String
        val location = input["location"] as? String
        val allDay = (input["all_day"] as? Boolean) ?: false

        val startTime = try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.getDefault()).parse(startTimeStr)?.time
                ?: return ToolResult(success = false, error = "Invalid start time format")
        } catch (e: Exception) {
            return ToolResult(success = false, error = "Invalid start time format")
        }

        val endTime = endTimeStr?.let {
            try {
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.getDefault()).parse(it)?.time
            } catch (e: Exception) {
                null
            }
        } ?: (startTime + 3600000) // Default 1 hour duration

        // Get default calendar
        val calendarId = getDefaultCalendarId()
        if (calendarId == null) {
            return ToolResult(success = false, error = "No calendar found")
        }

        val values = ContentValues().apply {
            put(CalendarContract.Events.DTSTART, startTime)
            put(CalendarContract.Events.DTEND, endTime)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DESCRIPTION, description ?: "")
            put(CalendarContract.Events.EVENT_LOCATION, location ?: "")
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
        }

        val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
        
        return if (uri != null) {
            ToolResult(
                success = true,
                output = JSONObject().apply {
                    put("action", "event_created")
                    put("event_id", ContentUris.parseId(uri))
                    put("title", title)
                    put("start", startTimeStr)
                }.toString()
            )
        } else {
            ToolResult(success = false, error = "Failed to create event")
        }
    }

    private suspend fun getDefaultCalendarId(): Long? = withContext(Dispatchers.IO) {
        val contentResolver = context.contentResolver
        val cursor = contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars.IS_PRIMARY} = 1",
            null,
            null
        )

        cursor?.use {
            if (it.moveToFirst()) {
                it.getLong(it.getColumnIndexOrThrow(CalendarContract.Calendars._ID))
            } else null
        }
    }
}

/**
 * Set a reminder using Android AlarmClock.
 */
class SetReminderTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "set_reminder",
        description = "Set a reminder using Android AlarmClock",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "message" to mapOf(
                    "type" to "string",
                    "description" to "Reminder message"
                ),
                "hour" to mapOf(
                    "type" to "integer",
                    "description" to "Hour (0-23)"
                ),
                "minutes" to mapOf(
                    "type" to "integer",
                    "description" to "Minutes (0-59)"
                ),
                "days" to mapOf(
                    "type" to "integer",
                    "description" to "Days from now (default: 0 for today)"
                )
            ),
            "required" to listOf("message", "hour", "minutes")
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val message = input["message"] as? String 
            ?: return ToolResult(success = false, error = "Message required")
        val hour = (input["hour"] as? Number)?.toInt()
            ?: return ToolResult(success = false, error = "Hour required")
        val minutes = (input["minutes"] as? Number)?.toInt() ?: 0
        val days = (input["days"] as? Number)?.toInt() ?: 0

        val calendar = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, days)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minutes)
            set(Calendar.SECOND, 0)
        }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minutes)
            putExtra(AlarmClock.EXTRA_MESSAGE, message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            return ToolResult(
                success = true,
                output = JSONObject().apply {
                    put("action", "alarm_set")
                    put("message", message)
                    put("time", SimpleDateFormat("HH:mm", Locale.getDefault()).format(calendar.time))
                }.toString()
            )
        } else {
            return ToolResult(success = false, error = "No alarm app available")
        }
    }
}

/**
 * Set an alarm using Android AlarmClock.
 */
class SetAlarmTool(private val context: Context) : LocalTool {
    override val definition = ToolDefinition(
        name = "set_alarm",
        description = "Set an alarm using Android AlarmClock",
        inputSchema = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "hour" to mapOf(
                    "type" to "integer",
                    "description" to "Hour (0-23)"
                ),
                "minutes" to mapOf(
                    "type" to "integer",
                    "description" to "Minutes (0-59)"
                ),
                "message" to mapOf(
                    "type" to "string",
                    "description" to "Alarm message (optional)"
                ),
                "days" to mapOf(
                    "type" to "array",
                    "items" to mapOf("type" to "integer"),
                    "description" to "Days of week (1=Sunday, 2=Monday, etc.)"
                )
            ),
            "required" to listOf("hour", "minutes")
        )
    )

    override suspend fun execute(input: Map<String, Any>): ToolResult {
        val hour = (input["hour"] as? Number)?.toInt()
            ?: return ToolResult(success = false, error = "Hour required")
        val minutes = (input["minutes"] as? Number)?.toInt() ?: 0
        val message = input["message"] as? String ?: "Alarm"
        val days = input["days"] as? List<*>

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minutes)
            putExtra(AlarmClock.EXTRA_MESSAGE, message)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            days?.let {
                putExtra(AlarmClock.EXTRA_DAYS, it.mapNotNull { d -> (d as? Number)?.toInt() }.toIntArray())
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            return ToolResult(
                success = true,
                output = JSONObject().apply {
                    put("action", "alarm_set")
                    put("time", String.format("%02d:%02d", hour, minutes))
                }.toString()
            )
        } else {
            return ToolResult(success = false, error = "No alarm app available")
        }
    }
}
