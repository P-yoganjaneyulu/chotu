package com.chotu.tools

import com.chotu.core.response.ChotuResponse
import com.chotu.core.response.ResultItem
import com.chotu.core.response.ResultType

interface SystemInfo {
    fun getBatteryLevel(): Int
    fun isCharging(): Boolean
    fun getRamUsage(): RamUsage
    fun getStorageUsage(): StorageUsage
    fun getScreenOn(): Boolean
    fun getNetworkType(): String
    fun isAirplaneMode(): Boolean
    fun getThermalStatus(): String
}

data class RamUsage(val total: Long, val available: Long, val used: Long)
data class StorageUsage(val total: Long, val available: Long, val used: Long)

class SystemTool(
    private val systemInfo: SystemInfo
) : ChotuTool {
    override val name = "system"

    override suspend fun execute(input: ToolInput): ChotuResponse {
        val action = input.context["action"] as? String ?: return error("No action specified")

        return try {
            when (action) {
                "status" -> {
                    val battery = systemInfo.getBatteryLevel()
                    val charging = systemInfo.isCharging()
                    val ram = systemInfo.getRamUsage()
                    val storage = systemInfo.getStorageUsage()
                    val screenOn = systemInfo.getScreenOn()
                    val network = systemInfo.getNetworkType()
                    val thermal = systemInfo.getThermalStatus()

                    val items = listOf(
                        ResultItem(ResultType.TEXT, "Battery", "$battery%${if (charging) " (charging)" else ""}"),
                        ResultItem(ResultType.TEXT, "RAM", "${ram.used / 1024 / 1024}MB / ${ram.total / 1024 / 1024}MB"),
                        ResultItem(ResultType.TEXT, "Storage", "${storage.used / 1024 / 1024 / 1024}GB / ${storage.total / 1024 / 1024 / 1024}GB"),
                        ResultItem(ResultType.TEXT, "Screen", if (screenOn) "On" else "Off"),
                        ResultItem(ResultType.TEXT, "Network", network),
                        ResultItem(ResultType.TEXT, "Thermal", thermal)
                    )

                    ChotuResponse.Answer(
                        text = "System status",
                        items = items
                    )
                }
                "battery" -> {
                    val level = systemInfo.getBatteryLevel()
                    val charging = systemInfo.isCharging()
                    ChotuResponse.Answer(
                        text = "Battery: $level%${if (charging) " (charging)" else ""}",
                        items = listOf(
                            ResultItem(ResultType.TEXT, "Level", "$level%"),
                            ResultItem(ResultType.TEXT, "Status", if (charging) "Charging" else "Not charging")
                        )
                    )
                }
                "ram" -> {
                    val ram = systemInfo.getRamUsage()
                    val percent = if (ram.total > 0) (ram.used * 100 / ram.total) else 0
                    ChotuResponse.Answer(
                        text = "RAM: ${ram.used / 1024 / 1024}MB / ${ram.total / 1024 / 1024}MB ($percent%)",
                        items = listOf(
                            ResultItem(ResultType.TEXT, "Total", "${ram.total / 1024 / 1024}MB"),
                            ResultItem(ResultType.TEXT, "Used", "${ram.used / 1024 / 1024}MB"),
                            ResultItem(ResultType.TEXT, "Available", "${ram.available / 1024 / 1024}MB")
                        )
                    )
                }
                "storage" -> {
                    val storage = systemInfo.getStorageUsage()
                    val percent = if (storage.total > 0) (storage.used * 100 / storage.total) else 0
                    ChotuResponse.Answer(
                        text = "Storage: ${storage.used / 1024 / 1024 / 1024}GB / ${storage.total / 1024 / 1024 / 1024}GB ($percent%)",
                        items = listOf(
                            ResultItem(ResultType.TEXT, "Total", "${storage.total / 1024 / 1024 / 1024}GB"),
                            ResultItem(ResultType.TEXT, "Used", "${storage.used / 1024 / 1024 / 1024}GB"),
                            ResultItem(ResultType.TEXT, "Available", "${storage.available / 1024 / 1024 / 1024}GB")
                        )
                    )
                }
                "network" -> {
                    val type = systemInfo.getNetworkType()
                    val airplane = systemInfo.isAirplaneMode()
                    ChotuResponse.Answer(
                        text = "Network: $type${if (airplane) " (airplane mode)" else ""}",
                        items = listOf(
                            ResultItem(ResultType.TEXT, "Type", type),
                            ResultItem(ResultType.TEXT, "Airplane mode", if (airplane) "On" else "Off")
                        )
                    )
                }
                "thermal" -> {
                    val status = systemInfo.getThermalStatus()
                    ChotuResponse.Answer(
                        text = "Thermal status: $status",
                        items = listOf(ResultItem(ResultType.TEXT, "Status", status))
                    )
                }
                else -> error("Unknown action: $action")
            }
        } catch (e: Exception) {
            error(e.message ?: "Unknown error")
        }
    }

    private fun error(message: String) = ChotuResponse.Error(message)
}
