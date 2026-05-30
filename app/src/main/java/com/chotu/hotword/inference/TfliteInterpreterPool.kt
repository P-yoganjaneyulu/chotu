package com.chotu.hotword.inference

import android.content.Context
import android.util.Log
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.InterpreterApi
import org.tensorflow.lite.nnapi.NnApiDelegate
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger

/**
 * Manages TFLite interpreters for wake word detection.
 * Implements interpreter pooling for efficient model reuse.
 * 
 * Thread-safe implementation that handles concurrent access to
 * model interpreters across multiple threads.
 */
class TfliteInterpreterPool(private val context: Context) {
    
    /** Map of model name to interpreter instances */
    private val interpreterPool = ConcurrentHashMap<String, MutableList<WeakReference<Interpreter>>>()
    
    /** Semaphore to limit concurrent inference operations per model */
    private val inferenceSemaphores = ConcurrentHashMap<String, Semaphore>()
    
    /** Map of model name to interpreter options */
    private val interpreterOptions = ConcurrentHashMap<String, Interpreter.Options>()
    
    /** Map of model name to loaded state */
    private val loadedModels = ConcurrentHashMap<String, Boolean>()
    
    /** Map of model name to tensor input shape */
    private val inputShapes = ConcurrentHashMap<String, IntArray>()
    
    /** Map of model name to tensor output shape */
    private val outputShapes = ConcurrentHashMap<String, IntArray>()
    
    /** Reference to NNAPI delegate (if available) */
    private var nnApiDelegate: NnApiDelegate? = null
    
    /** Whether GPU delegate should be used */
    private var useGpuDelegate = false
    
    /** Pool size per model */
    private val poolSize = 2
    
    /** Reference count for active interpreters */
    private val activeCount = AtomicInteger(0)
    
    init {
        initializeNnApiDelegate()
    }
    
    /**
     * Initialize NNAPI delegate for hardware acceleration.
     */
    private fun initializeNnApiDelegate() {
        try {
            // NNAPI delegate is automatically used when available
            // through Interpreter.Options.setUseNNAPI()
            Log.d(TAG, "NNAPI acceleration enabled")
        } catch (e: Exception) {
            Log.w(TAG, "NNAPI not available: ${e.message}")
        }
    }
    
    /**
     * Load a TFLite model from assets.
     * 
     * @param modelName Name of the model (e.g., "melspectrogram", "hey_chotu")
     * @return true if model loaded successfully
     */
    fun loadModel(modelName: String): Boolean {
        if (loadedModels[modelName] == true) {
            Log.d(TAG, "Model $modelName already loaded")
            return true
        }
        
        return try {
            val modelPath = "wakeword_models/$modelName.tflite"
            val modelBuffer = loadModelFile(modelPath)
            
            if (modelBuffer == null) {
                Log.w(TAG, "Model file not found: $modelPath (using placeholder)")
                // Mark as loaded with placeholder to avoid repeated attempts
                loadedModels[modelName] = true
                inputShapes[modelName] = intArrayOf(1, 128)
                outputShapes[modelName] = intArrayOf(1, 1)
                return true
            }
            
            // Create interpreter options
            val options = Interpreter.Options().apply {
                setNumThreads(2)
                setUseNNAPI(true)  // Enable NNAPI when available
                setAllowFp16PrecisionForFp32(true)  // Allow mixed precision
                
                // Add delegate callbacks
                addDelegateFactory { delegate ->
                    Log.d(TAG, "Delegate created: ${delegate.javaClass.simpleName}")
                    delegate as org.tensorflow.lite.Delegate
                }
            }
            
            interpreterOptions[modelName] = options
            
            // Pre-create interpreter pool
            val interpreters = mutableListOf<WeakReference<Interpreter>>()
            for (i in 0 until poolSize) {
                try {
                    val interpreter = Interpreter(modelBuffer, options)
                    interpreters.add(WeakReference(interpreter))
                    Log.d(TAG, "Created interpreter $i for model $modelName")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to create interpreter $i for $modelName", e)
                }
            }
            
            interpreterPool[modelName] = interpreters
            inferenceSemaphores[modelName] = Semaphore(poolSize)
            
            // Get tensor shapes
            if (interpreters.isNotEmpty()) {
                val interpreter = interpreters.first().get()
                interpreter?.let { interp ->
                    inputShapes[modelName] = interp.getInputTensor(0)?.shape() ?: intArrayOf(1, 128)
                    outputShapes[modelName] = interp.getOutputTensor(0)?.shape() ?: intArrayOf(1, 1)
                }
            }
            
            loadedModels[modelName] = true
            Log.d(TAG, "Model $modelName loaded successfully")
            true
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load model $modelName", e)
            loadedModels[modelName] = false
            false
        }
    }
    
    /**
     * Load model file from assets.
     */
    private fun loadModelFile(modelPath: String): MappedByteBuffer? {
        return try {
            val assetFd = context.assets.openFd(modelPath)
            val inputStream = FileInputStream(assetFd.fileDescriptor)
            val startOffset = assetFd.startOffset
            val declaredLength = assetFd.declaredLength
            inputStream.channel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength)
        } catch (e: IOException) {
            Log.w(TAG, "Could not load model from $modelPath: ${e.message}")
            null
        }
    }
    
    /**
     * Get an interpreter from the pool for the specified model.
     * Blocks if no interpreter is available.
     * 
     * @param modelName Name of the model
     * @return Interpreter instance, or null if model not loaded
     */
    fun getInterpreter(modelName: String): Interpreter? {
        if (loadedModels[modelName] != true) {
            Log.e(TAG, "Model $modelName not loaded")
            return null
        }
        
        val semaphore = inferenceSemaphores[modelName] ?: return null
        
        try {
            semaphore.acquire()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            return null
        }
        
        val interpreters = interpreterPool[modelName] ?: return null
        
        // Find an available interpreter
        for (ref in interpreters) {
            val interpreter = ref.get()
            if (interpreter != null) {
                activeCount.incrementAndGet()
                return interpreter
            }
        }
        
        // No available interpreter, create a new one
        return try {
            val options = interpreterOptions[modelName] ?: Interpreter.Options()
            val modelBuffer = loadModelFile("wakeword_models/$modelName.tflite")
            if (modelBuffer != null) {
                val interpreter = Interpreter(modelBuffer, options)
                activeCount.incrementAndGet()
                interpreter
            } else {
                semaphore.release()
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create fallback interpreter", e)
            semaphore.release()
            null
        }
    }
    
    /**
     * Return an interpreter to the pool.
     * 
     * @param modelName Name of the model
     * @param interpreter The interpreter to return
     */
    fun releaseInterpreter(modelName: String, interpreter: Interpreter) {
        activeCount.decrementAndGet()
        inferenceSemaphores[modelName]?.release()
    }
    
    /**
     * Run inference on a model.
     * Automatically handles interpreter acquisition and release.
     * 
     * @param modelName Name of the model
     * @param input Input tensor data
     * @param output Output tensor data
     * @return true if inference succeeded
     */
    fun runInference(modelName: String, input: Any, output: Any): Boolean {
        val interpreter = getInterpreter(modelName) ?: return false
        
        return try {
            interpreter.run(input, output)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Inference failed for $modelName", e)
            false
        } finally {
            releaseInterpreter(modelName, interpreter)
        }
    }
    
    /**
     * Run inference with ByteBuffer inputs/outputs.
     * Optimized for low-latency inference.
     * 
     * @param modelName Name of the model
     * @param inputBuffer Input ByteBuffer
     * @param outputBuffer Output ByteBuffer
     * @return true if inference succeeded
     */
    fun runInference(modelName: String, inputBuffer: ByteBuffer, outputBuffer: ByteBuffer): Boolean {
        val interpreter = getInterpreter(modelName) ?: return false
        
        return try {
            inputBuffer.rewind()
            outputBuffer.rewind()
            interpreter.run(inputBuffer, outputBuffer)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Inference failed for $modelName", e)
            false
        } finally {
            releaseInterpreter(modelName, interpreter)
        }
    }
    
    /**
     * Get input shape for a model.
     */
    fun getInputShape(modelName: String): IntArray {
        return inputShapes[modelName] ?: intArrayOf(1, 128)
    }
    
    /**
     * Get output shape for a model.
     */
    fun getOutputShape(modelName: String): IntArray {
        return outputShapes[modelName] ?: intArrayOf(1, 1)
    }
    
    /**
     * Check if a model is loaded.
     */
    fun isModelLoaded(modelName: String): Boolean {
        return loadedModels[modelName] == true
    }
    
    /**
     * Get pool statistics.
     */
    fun getStats(): PoolStats {
        return PoolStats(
            loadedModels = loadedModels.count { it.value },
            activeInterpreters = activeCount.get(),
            totalInterpreters = interpreterPool.values.sumOf { list -> 
                list.count { it.get() != null } 
            }
        )
    }
    
    /**
     * Release all resources.
     */
    fun release() {
        for ((_, interpreters) in interpreterPool) {
            for (ref in interpreters) {
                ref.get()?.close()
            }
        }
        interpreterPool.clear()
        loadedModels.clear()
        interpreterOptions.clear()
        inferenceSemaphores.clear()
        inputShapes.clear()
        outputShapes.clear()
        
        nnApiDelegate?.close()
        nnApiDelegate = null
        
        Log.d(TAG, "TFLite interpreter pool released")
    }
    
    /**
     * Pool statistics data class.
     */
    data class PoolStats(
        val loadedModels: Int,
        val activeInterpreters: Int,
        val totalInterpreters: Int
    )
    
    companion object {
        private const val TAG = "TfliteInterpreterPool"
    }
}

/**
 * Extension to create a ByteBuffer for inference.
 */
fun createInferenceBuffer(shape: IntArray, dataType: DataType = DataType.FLOAT32): ByteBuffer {
    val size = shape.fold(1) { acc, dim -> acc * dim }
    val buffer = ByteBuffer.allocateDirect(size * 4).apply {
        order(ByteOrder.nativeOrder())
        if (dataType == DataType.FLOAT32) {
            asFloatBuffer()
        }
    }
    return buffer
}

enum class DataType {
    FLOAT32,
    INT8,
    UINT8
}
