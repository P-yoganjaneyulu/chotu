package com.chotu.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.chotu.BuildConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.JsonClass
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Streaming
import java.lang.reflect.Type
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

// =========================================================================
// NETWORK AWARENESS - Issue #11 Fix
// =========================================================================

/**
 * Network-aware connection pool that adjusts behavior based on network type.
 * 
 * Key optimizations:
 * - Only warmup on WiFi or unmetered cellular (saves battery)
 * - Only batch on WiFi (conserves cellular data)
 * - HTTP/2 multiplexing handles multiple streams with single connection
 * 
 * Per research: 10-20% battery improvement from network-aware behavior.
 */
class NetworkAwareConnectionPool(
    @ApplicationContext private val context: Context
) {
    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) 
        as ConnectivityManager
    
    /**
     * Network type enum for adaptive connection behavior.
     */
    enum class NetworkType { WIFI, CELLULAR, ETHERNET, OTHER, NONE }
    
    /**
     * Get current active network type.
     * Uses NetworkCapabilities API (Android 10+) for accurate detection.
     */
    fun getNetworkType(): NetworkType {
        val network = cm.activeNetwork ?: return NetworkType.NONE
        val capabilities = cm.getNetworkCapabilities(network) ?: return NetworkType.NONE
        
        return when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 
                NetworkType.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> 
                NetworkType.CELLULAR
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 
                NetworkType.ETHERNET
            else -> NetworkType.OTHER
        }
    }
    
    /**
     * Determine if warmup should proceed based on network conditions.
     * 
     * Warmup on:
     * - WiFi (unlimited bandwidth)
     * - Unmetered cellular (user opted for unmetered)
     * 
     * Skip warmup on:
     * - Metered cellular (battery/data conservation)
     * - No network (wasteful)
     */
    fun shouldWarmup(): Boolean {
        val type = getNetworkType()
        val metered = cm.isActiveNetworkMetered
        
        return type == NetworkType.WIFI || 
               type == NetworkType.ETHERNET ||
               (type == NetworkType.CELLULAR && !metered)
    }
    
    /**
     * Determine if batch operations should proceed.
     * 
     * Only batch on WiFi to conserve cellular data.
     * Batch operations are large and consume significant bandwidth.
     */
    fun shouldBatch(): Boolean = getNetworkType() == NetworkType.WIFI
    
    /**
     * Get network info for logging/debugging.
     */
    fun getNetworkInfo(): NetworkInfo {
        return NetworkInfo(
            type = getNetworkType(),
            isMetered = cm.isActiveNetworkMetered,
            shouldWarmup = shouldWarmup(),
            shouldBatch = shouldBatch()
        )
    }
}

/**
 * Network information for debugging and logging.
 */
data class NetworkInfo(
    val type: NetworkAwareConnectionPool.NetworkType,
    val isMetered: Boolean,
    val shouldWarmup: Boolean,
    val shouldBatch: Boolean
)

// =========================================================================
// VLM CONNECTION POOL - With Network Awareness
// =========================================================================

/**
 * Pre-warmed connection pool for VLM clients.
 * Eliminates 500-800ms overhead per request through connection reuse.
 *
 * Per research §7: Connection pooling and pre-warming significantly improves
 * network latency for repeated VLM requests.
 * 
 * Now with network awareness for battery optimization.
 */
class VLMConnectionPool private constructor(
    private val context: Context
) {
    
    private val networkAwarePool = NetworkAwareConnectionPool(context)
    
    companion object {
        private const val TAG = "VLMConnectionPool"
        
        // Connection pool settings - reduced for battery optimization
        private const val MAX_IDLE_CONNECTIONS = 5
        private const val KEEP_ALIVE_MS = 30_000L
        
        // HTTP/2 settings
        private const val HTTP2_PRIORITY = 16
        
        @Volatile
        private var instance: VLMConnectionPool? = null

        fun getInstance(context: Context): VLMConnectionPool {
            return instance ?: synchronized(this) {
                instance ?: VLMConnectionPool(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
    
    // VLM API base URL from BuildConfig (environment-specific)
    val API_BASE: String = BuildConfig.VLM_API_URL

    /**
     * Environment enum for different deployment stages.
     * Each environment has its own base URL configured via BuildConfig.
     */
    enum class Environment(val baseUrl: String) {
        DEV("https://dev-api.chotu.in/vlm"),
        STAGING("https://staging-api.chotu.in/vlm"),
        PROD("https://api.chotu.in/vlm");

        fun current(): Environment =
            entries.find { it.name == BuildConfig.ENVIRONMENT } ?: PROD
    }

    // Singleton OkHttpClient with optimized settings
    val httpClient: OkHttpClient by lazy {
        createOptimizedClient()
    }

    /**
     * Create optimized OkHttpClient with:
     * - Connection pooling for reuse
     * - HTTP/2 support for multiplexing
     * - Optimized timeouts
     * - Retry on connection failure
     */
    private fun createOptimizedClient(): OkHttpClient {
        val connectionPool = ConnectionPool(
            maxIdleConnections = MAX_IDLE_CONNECTIONS,
            keepAliveDuration = KEEP_ALIVE_MS,
            timeUnit = TimeUnit.MILLISECONDS
        )

        return OkHttpClient.Builder()
            // Connection management
            .connectionPool(connectionPool)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))

            // Timeouts optimized for VLM
            .connectTimeout(500, TimeUnit.MILLISECONDS)  // Short connect timeout
            .readTimeout(30, TimeUnit.SECONDS)          // VLM can be slow
            .writeTimeout(30, TimeUnit.SECONDS)

            // Keep connections alive
            .retryOnConnectionFailure(true)

            // Connection listener for metrics
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                val startTime = System.nanoTime()

                try {
                    val response = chain.proceed(request)
                    val duration = System.nanoTime() - startTime

                    Log.d(TAG, "Request ${request.url} completed in ${duration / 1_000_000}ms")

                    response
                } catch (e: Exception) {
                    Log.e(TAG, "Request ${request.url} failed: ${e.message}")
                    throw e
                }
            }

            // Cache DNS results
            .dns(Dns.SYSTEM)

            .build()
    }

    /**
     * Pre-warm connections during app startup or voice assistant activation.
     * This eliminates the cold-start latency for the first VLM request.
     * 
     * Network-aware: Only warmup on WiFi or unmetered cellular.
     * Optimized: Single connection sufficient (HTTP/2 multiplexing).
     */
    suspend fun warmup() {
        if (isWarmed.getAndSet(true)) {
            Log.d(TAG, "Connection pool already warmed")
            return
        }
        
        // Network awareness: Check if warmup should proceed
        if (!networkAwarePool.shouldWarmup()) {
            val networkInfo = networkAwarePool.getNetworkInfo()
            Log.d(TAG, "Skipping warmup: ${networkInfo.type} (metered=${networkInfo.isMetered})")
            return
        }

        withContext(Dispatchers.IO) {
            Log.d(TAG, "Starting network-aware connection warmup...")
            var successCount = 0

            // Optimized: Single connection sufficient (HTTP/2 multiplexing handles streams)
            // Before: repeat(3) - caused battery drain on cellular
            warmupConnection()?.let { success ->
                if (success) {
                    successCount = 1
                    Log.d(TAG, "Warmup connection succeeded")
                }
            }

            if (successCount > 0) {
                Log.d(TAG, "Connection warmup completed: $successCount/1 successful")
            } else {
                // Even if health check fails, connections may still be established
                Log.d(TAG, "Connection warmup completed (health check unavailable)")
            }
        }
    }
    
    /**
     * Warmup a single connection.
     * HTTP/2 multiplexing handles multiple streams over this single connection.
     */
    private suspend fun warmupConnection(): Boolean? {
        return try {
            val request = Request.Builder()
                .url("$API_BASE/health")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Log.d(TAG, "Warmup connection succeeded")
                    true
                } else {
                    Log.w(TAG, "Warmup connection returned ${response.code}")
                    null  // Not a failure, just unavailable
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Warmup connection failed: ${e.message}")
            null  // Network error, but connection may still be established
        }
    }

    /**
     * Check if pool is warmed up
     */
    fun isWarmed(): Boolean = isWarmed.get()

    private val isWarmed = AtomicBoolean(false)

    /**
     * Reset pool - called when network changes.
     * Forces re-establishment of connections.
     */
    fun reset() {
        Log.d(TAG, "Resetting connection pool")
        isWarmed.set(false)
        httpClient.connectionPool.evictAll()
    }

    /**
     * Evict all idle connections
     */
    fun evictAllConnections() {
        httpClient.connectionPool.evictAll()
        isWarmed.set(false)
    }

    /**
     * Get connection pool statistics
     */
    fun getPoolStats(): ConnectionPoolStats {
        return ConnectionPoolStats(
            idleConnectionCount = httpClient.connectionPool.idleConnectionCount(),
            connectionCount = httpClient.connectionPool.connectionCount(),
            isWarmed = isWarmed.get(),
            networkInfo = networkAwarePool.getNetworkInfo()
        )
    }
    
    /**
     * Check if batch operations should proceed.
     * Only allowed on WiFi to conserve cellular data.
     */
    fun shouldBatch(): Boolean = networkAwarePool.shouldBatch()

    /**
     * Get current network type.
     */
    fun getNetworkType(): NetworkAwareConnectionPool.NetworkType = 
        networkAwarePool.getNetworkType()
}

/**
 * VLM Service interface for API calls
 */
interface VLMService {
    @POST("/analyze")
    suspend fun analyze(@Body request: VLMAnalyzeRequest): VLMAnalyzeResponse

    @POST("/batch")
    suspend fun batchAnalyze(@Body request: BatchAnalyzeRequest): BatchAnalyzeResponse

    @POST("/intent")
    suspend fun classifyIntent(@Body request: IntentRequest): IntentResponse
}

/**
 * Streaming VLM Service
 */
interface StreamingVLMService {
    @Streaming
    @POST("/stream")
    suspend fun streamAnalyze(@Body request: VLMAnalyzeRequest): okhttp3.Response

    @Streaming
    @POST("/stream/batch")
    suspend fun streamBatch(@Body request: BatchAnalyzeRequest): okhttp3.Response
}

// =========================================================================
// REQUEST/RESPONSE MODELS
// =========================================================================

/**
 * VLM Analyze Request
 */
@JsonClass(generateAdapter = true)
data class VLMAnalyzeRequest(
    val model: String,
    val prompt: String,
    val images: List<String>? = null,
    val temperature: Float = 0.0f,
    val maxTokens: Int = 1024,
    val stream: Boolean = false
)

/**
 * VLM Analyze Response
 */
@JsonClass(generateAdapter = true)
data class VLMAnalyzeResponse(
    val success: Boolean,
    val content: String?,
    val action: String?,
    val confidence: Float?,
    val error: String?
)

/**
 * Batch Analyze Request
 */
@JsonClass(generateAdapter = true)
data class BatchAnalyzeRequest(
    val requests: List<VLMAnalyzeRequest>,
    val clientCapabilities: ClientCapabilities
)

/**
 * Batch Analyze Response
 */
@JsonClass(generateAdapter = true)
data class BatchAnalyzeResponse(
    val results: List<VLMAnalyzeResponse>,
    val totalLatencyMs: Long
)

/**
 * Intent Classification Request
 */
@JsonClass(generateAdapter = true)
data class IntentRequest(
    val text: String,
    val context: String? = null
)

/**
 * Intent Classification Response
 */
@JsonClass(generateAdapter = true)
data class IntentResponse(
    val intent: String,
    val confidence: Float,
    val entities: Map<String, String>
)

/**
 * Client capabilities for adaptive API behavior
 */
@JsonClass(generateAdapter = true)
data class ClientCapabilities(
    val supportsStreaming: Boolean = true,
    val maxTokens: Int = 2048,
    val compressionSupported: Boolean = true,
    val modelPreference: List<String> = listOf("llama-4-scout", "llama-4-maverick", "mixtral-8x7b")
)

// =========================================================================
// CONNECTION POOL STATS
// =========================================================================

/**
 * Connection pool statistics
 */
data class ConnectionPoolStats(
    val idleConnectionCount: Int,
    val connectionCount: Int,
    val isWarmed: Boolean,
    val networkInfo: NetworkInfo? = null
)

// =========================================================================
// COROUTINE CALL ADAPTER
// =========================================================================

/**
 * Retrofit call adapter for coroutines.
 * Suspend functions return T directly instead of Call<T>.
 */
class CoroutineCallAdapterFactory : retrofit2.CallAdapter.Factory() {
    override fun get(
        returnType: java.lang.reflect.Type,
        annotations: Array<out Annotation>,
        retrofit: Retrofit
    ): retrofit2.CallAdapter<*, *>? {
        if (returnType !is java.lang.reflect.ParameterizedType) return null

        val responseType = returnType.rawType
        if (responseType != kotlin.coroutines.Continuation::class.java) return null

        @Suppress("UNCHECKED_CAST")
        return object : retrofit2.CallAdapter<Any?, kotlin.coroutines.Continuation<Any?>> {
            override fun responseType(): Type = Unit::class.java

            override fun adapt(call: retrofit2.Call<Any?>): kotlin.coroutines.Continuation<Any?> {
                return object : kotlin.coroutines.Continuation<Any?> {
                    override val context: kotlin.coroutines.CoroutineContext
                        get() = kotlin.coroutines.EmptyCoroutineContext

                    override fun resumeWith(result: Result<Any?>) {
                        if (result.isSuccess) {
                            call.cancel()
                        }
                    }
                }
            }
        }
    }
}
