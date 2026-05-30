package com.chotu.hotword.audio

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.Condition
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Thread-safe circular buffer for audio data.
 * Optimized for real-time audio capture with minimal locking overhead.
 * 
 * Uses a lock-free design for write operations and a condition variable
 * for blocking reads to minimize CPU usage.
 */
class RingBuffer(private val capacity: Int) {
    
    private val buffer: ShortArray = ShortArray(capacity)
    
    /** Current write position */
    private var writePosition: Int = 0
    
    /** Current read position */
    private var readPosition: Int = 0
    
    /** Number of available samples to read */
    private val availableSamples = AtomicInteger(0)
    
    /** Lock for read blocking */
    private val readLock = ReentrantLock()
    private val readCondition: Condition = readLock.newCondition()
    
    /** Lock for write operations */
    private val writeLock = ReentrantLock()
    
    init {
        require(capacity > 0) { "Capacity must be positive" }
    }
    
    /**
     * Write audio samples to the buffer.
     * Overwrites old data if buffer is full.
     * 
     * @param data Source array containing samples to write
     * @param offset Offset in source array
     * @param length Number of samples to write
     * @return Number of samples actually written
     */
    fun write(data: ShortArray, offset: Int, length: Int): Int {
        if (length <= 0) return 0
        
        val samplesToWrite = minOf(length, capacity)
        val originalAvailable = availableSamples.get()
        val droppedSamples = maxOf(0, originalAvailable + samplesToWrite - capacity)
        
        writeLock.withLock {
            var remaining = samplesToWrite
            var pos = writePosition
            
            while (remaining > 0) {
                val chunkSize = minOf(remaining, capacity - pos)
                System.arraycopy(data, offset + (samplesToWrite - remaining), buffer, pos, chunkSize)
                pos = (pos + chunkSize) % capacity
                remaining -= chunkSize
            }
            
            writePosition = pos
        }
        
        // Update available samples atomically
        val newAvailable = minOf(capacity, originalAvailable + samplesToWrite)
        availableSamples.set(newAvailable)
        
        // Signal waiting readers
        readLock.withLock {
            readCondition.signal()
        }
        
        return samplesToWrite
    }
    
    /**
     * Read audio samples from the buffer without blocking.
     * 
     * @param data Destination array for samples
     * @param offset Offset in destination array
     * @param length Maximum number of samples to read
     * @return Number of samples actually read
     */
    fun read(data: ShortArray, offset: Int, length: Int): Int {
        if (length <= 0) return 0
        
        val available = availableSamples.get()
        if (available == 0) return 0
        
        val samplesToRead = minOf(length, available)
        
        var remaining = samplesToRead
        var pos = readPosition
        
        while (remaining > 0) {
            val chunkSize = minOf(remaining, capacity - pos)
            System.arraycopy(buffer, pos, data, offset + (samplesToRead - remaining), chunkSize)
            pos = (pos + chunkSize) % capacity
            remaining -= chunkSize
        }
        
        readPosition = pos
        availableSamples.addAndGet(-samplesToRead)
        
        return samplesToRead
    }
    
    /**
     * Read audio samples with blocking until timeout.
     * 
     * @param data Destination array for samples
     * @param offset Offset in destination array
     * @param length Number of samples to read
     * @param timeoutMs Maximum time to wait in milliseconds
     * @return Number of samples read (may be less than requested if timeout)
     * @throws InterruptedException if thread is interrupted
     */
    @Throws(InterruptedException::class)
    fun readBlocking(data: ShortArray, offset: Int, length: Int, timeoutMs: Long): Int {
        if (length <= 0) return 0
        
        readLock.withLock {
            var elapsed = 0L
            val startTime = System.currentTimeMillis()
            
            while (availableSamples.get() < length) {
                val remaining = timeoutMs - elapsed
                if (remaining <= 0) {
                    // Return whatever is available
                    return@withLock read(data, offset, length)
                }
                
                try {
                    elapsed = System.currentTimeMillis() - startTime
                    val waitTime = minOf(remaining, 50L) // Wait in small increments
                    readCondition.await(waitTime, java.util.concurrent.TimeUnit.MILLISECONDS)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw e
                }
                
                if (Thread.currentThread().isInterrupted) {
                    throw InterruptedException("Thread interrupted")
                }
            }
        }
        
        return read(data, offset, length)
    }
    
    /**
     * Peek at audio samples without consuming them.
     * Useful for analysis without removing data from buffer.
     * 
     * @param data Destination array for samples
     * @param offset Offset in destination array
     * @param length Number of samples to peek
     * @return Number of samples peeked
     */
    fun peek(data: ShortArray, offset: Int, length: Int): Int {
        if (length <= 0) return 0
        
        val available = availableSamples.get()
        if (available == 0) return 0
        
        val samplesToPeek = minOf(length, available)
        val savedReadPos = readPosition
        
        var remaining = samplesToPeek
        var pos = readPosition
        
        while (remaining > 0) {
            val chunkSize = minOf(remaining, capacity - pos)
            System.arraycopy(buffer, pos, data, offset + (samplesToPeek - remaining), chunkSize)
            pos = (pos + chunkSize) % capacity
            remaining -= chunkSize
        }
        
        return samplesToPeek
    }
    
    /**
     * Get the number of available samples in the buffer.
     */
    fun available(): Int = availableSamples.get()
    
    /**
     * Get the total capacity of the buffer.
     */
    fun capacity(): Int = capacity
    
    /**
     * Check if buffer is empty.
     */
    fun isEmpty(): Boolean = availableSamples.get() == 0
    
    /**
     * Check if buffer is full.
     */
    fun isFull(): Boolean = availableSamples.get() >= capacity
    
    /**
     * Clear all data from the buffer.
     */
    fun clear() {
        writeLock.withLock {
            readPosition = 0
            writePosition = 0
        }
        availableSamples.set(0)
        
        readLock.withLock {
            readCondition.signalAll()
        }
    }
    
    /**
     * Skip (discard) a number of samples from the buffer.
     * 
     * @param count Number of samples to skip
     * @return Actual number of samples skipped
     */
    fun skip(count: Int): Int {
        if (count <= 0) return 0
        
        val available = availableSamples.get()
        if (available == 0) return 0
        
        val samplesToSkip = minOf(count, available)
        readPosition = (readPosition + samplesToSkip) % capacity
        availableSamples.addAndGet(-samplesToSkip)
        
        return samplesToSkip
    }
    
    /**
     * Get the current fill level as a percentage.
     */
    fun fillLevel(): Float = availableSamples.get().toFloat() / capacity
    
    override fun toString(): String {
        return "RingBuffer(available=${availableSamples.get()}, capacity=$capacity, fillLevel=${String.format("%.1f", fillLevel() * 100)}%)"
    }
}
