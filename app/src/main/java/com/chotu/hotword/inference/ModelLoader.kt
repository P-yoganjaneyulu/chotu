package com.chotu.hotword.inference

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/**
 * Utility class for loading TFLite models from assets or downloading from network.
 * Models are cached in the app's cache directory for faster loading.
 */
object ModelLoader {
    
    private const val TAG = "ModelLoader"
    
    /**
     * Load a model from assets, copying to cache if necessary.
     * 
     * @param context Application context
     * @param assetPath Path to model in assets (e.g., "wakeword_models/hey_chotu.tflite")
     * @return Cached model file, or null if not found
     */
    fun loadModelFromAssets(context: Context, assetPath: String): File? {
        return try {
            val cacheDir = getModelCacheDir(context)
            val modelFile = File(cacheDir, File(assetPath).name)
            
            // Check if cached version exists
            if (modelFile.exists()) {
                Log.d(TAG, "Using cached model: ${modelFile.absolutePath}")
                return modelFile
            }
            
            // Copy from assets to cache
            Log.d(TAG, "Copying model from assets: $assetPath")
            context.assets.open(assetPath).use { input ->
                FileOutputStream(modelFile).use { output ->
                    input.copyTo(output)
                }
            }
            
            modelFile
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load model from assets: $assetPath", e)
            null
        }
    }
    
    /**
     * Load model bytes directly from assets (without caching).
     * Useful for models that are small or should always use the latest version.
     * 
     * @param context Application context
     * @param assetPath Path to model in assets
     * @return Byte array of model data, or null if not found
     */
    fun loadModelBytes(context: Context, assetPath: String): ByteArray? {
        return try {
            context.assets.open(assetPath).use { input ->
                input.readBytes()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load model bytes from assets: $assetPath", e)
            null
        }
    }
    
    /**
     * Check if a model exists in assets.
     * 
     * @param context Application context
     * @param assetPath Path to model in assets
     * @return true if model exists
     */
    fun modelExistsInAssets(context: Context, assetPath: String): Boolean {
        return try {
            context.assets.open(assetPath).close()
            true
        } catch (e: Exception) {
            false
        }
    }
    
    /**
     * List all models in the wakeword_models assets directory.
     * 
     * @param context Application context
     * @return List of model file names
     */
    fun listModelsInAssets(context: Context): List<String> {
        return try {
            val files = context.assets.list("wakeword_models")?.toList() ?: emptyList()
            files.filter { it.endsWith(".tflite") }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to list models", e)
            emptyList()
        }
    }
    
    /**
     * List all available wake word models with their asset paths.
     * 
     * @param context Application context
     * @return List of model info
     */
    fun listWakeWordModels(context: Context): List<ModelInfo> {
        val available = listModelsInAssets(context)
        return available.map { name ->
            ModelInfo(
                name = name,
                assetPath = "wakeword_models/$name",
                size = getModelSize(context, "wakeword_models/$name")
            )
        }
    }
    
    /**
     * Get the size of a model file.
     */
    private fun getModelSize(context: Context, assetPath: String): Long {
        return try {
            context.assets.open(assetPath).use { it.available().toLong() }
        } catch (e: Exception) {
            0L
        }
    }
    
    /**
     * Get the model cache directory.
     * 
     * @param context Application context
     * @return Cache directory for models
     */
    fun getModelCacheDir(context: Context): File {
        val cacheDir = File(context.cacheDir, "wakeword_models")
        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
        }
        return cacheDir
    }
    
    /**
     * Clear the model cache.
     * 
     * @param context Application context
     */
    fun clearCache(context: Context) {
        val cacheDir = getModelCacheDir(context)
        cacheDir.listFiles()?.forEach { it.delete() }
        Log.d(TAG, "Model cache cleared")
    }
    
    /**
     * Get cache size in bytes.
     * 
     * @param context Application context
     * @return Total size of cached models
     */
    fun getCacheSize(context: Context): Long {
        val cacheDir = getModelCacheDir(context)
        return cacheDir.listFiles()?.sumOf { it.length() } ?: 0L
    }
    
    /**
     * Preload all required models into cache.
     * 
     * @param context Application context
     * @param onProgress Progress callback (modelName, current, total)
     * @return Number of models successfully cached
     */
    fun preloadModels(
        context: Context,
        onProgress: ((String, Int, Int) -> Unit)? = null
    ): Int {
        val modelPaths = RequiredModels.getAssetPaths()
        var loaded = 0
        
        modelPaths.forEachIndexed { index, path ->
            val modelName = File(path).name
            onProgress?.invoke(modelName, index + 1, modelPaths.size)
            
            if (loadModelFromAssets(context, path) != null) {
                loaded++
            }
        }
        
        return loaded
    }
    
    /**
     * Model information.
     */
    data class ModelInfo(
        val name: String,
        val assetPath: String,
        val size: Long
    ) {
        val sizeKB: Float get() = size / 1024f
        val sizeMB: Float get() = size / (1024f * 1024f)
    }
    
    /**
     * Required models for wake word detection.
     */
    object RequiredModels {
        const val MELSPECTROGRAM = "melspectrogram.tflite"
        const val SPEECH_EMBEDDING = "speech_embedding.tflite"
        
        val DEFAULT_WAKE_WORDS = listOf(
            "hey_chotu.tflite",
            "alexa.tflite",
            "hey_mycroft.tflite",
            "hey_rhasspy.tflite"
        )
        
        val INDIAN_WAKE_WORDS = listOf(
            "hey_chotu.tflite"  // Custom model for "hey chotu"
        )
        
        /**
         * Get all required model paths.
         */
        fun getAllModelPaths(): List<String> {
            return listOf(MELSPECTROGRAM, SPEECH_EMBEDDING) + DEFAULT_WAKE_WORDS + INDIAN_WAKE_WORDS
        }
        
        /**
         * Get asset paths for all models.
         */
        fun getAssetPaths(): List<String> {
            return getAllModelPaths().map { "wakeword_models/$it" }
        }
        
        /**
         * Get minimum required models (without which detection won't work).
         */
        fun getMinimumRequiredPaths(): List<String> {
            return listOf(
                "wakeword_models/$MELSPECTROGRAM",
                "wakeword_models/$SPEECH_EMBEDDING",
                "wakeword_models/${DEFAULT_WAKE_WORDS.first()}"  // At least one wake word model
            )
        }
        
        /**
         * Check if all required models are available.
         */
        fun checkAvailability(context: Context): ModelAvailability {
            val available = mutableListOf<String>()
            val missing = mutableListOf<String>()
            
            for (model in getAllModelPaths()) {
                if (ModelLoader.modelExistsInAssets(context, "wakeword_models/$model")) {
                    available.add(model)
                } else {
                    missing.add(model)
                }
            }
            
            return ModelAvailability(available, missing)
        }
        
        /**
         * Check minimum required models are available.
         */
        fun checkMinimumAvailability(context: Context): Boolean {
            return getMinimumRequiredPaths().all { path ->
                ModelLoader.modelExistsInAssets(context, path)
            }
        }
    }
    
    /**
     * Model availability result.
     */
    data class ModelAvailability(
        val available: List<String>,
        val missing: List<String>
    ) {
        val isComplete: Boolean get() = missing.isEmpty()
        val missingCount: Int get() = missing.size
        val availableCount: Int get() = available.size
        
        fun getMissingDescription(): String {
            return if (isComplete) {
                "All models available"
            } else {
                "Missing ${missing.size} model(s): ${missing.take(3).joinToString(", ")}${if (missing.size > 3) "..." else ""}"
            }
        }
    }
}
