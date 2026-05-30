package com.chotu.skill.builtin

import com.chotu.skill.IntentHandler
import com.chotu.skill.api.SkillContext
import com.chotu.skill.api.SkillManifest
import com.chotu.skill.api.SkillResult
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Calculator skill that handles mathematical expressions.
 * Supports basic operations, percentages, and square roots.
 */
@Singleton
class CalculatorSkill @Inject constructor() : IntentHandler {
    
    private var lastResult: Double = 0.0
    private val memory: MutableList<Double> = mutableListOf()
    
    override val manifest = SkillManifest(
        id = "com.chotu.calculator",
        name = "Calculator",
        version = "1.0.0",
        description = "Perform mathematical calculations",
        permissions = emptyList(),
        intents = listOf("calculate", "math", "plus", "minus", "times", "multiply", "divide", "sqrt", "percentage", "power"),
        author = "Chotu Team"
    )
    
    override val intentKeywords = listOf(
        "calculate", "math", "plus", "minus", "times", "multiply", "divide", 
        "sqrt", "square root", "percentage", "power", "modulo", "mod"
    )
    
    override suspend fun onInitialize(context: SkillContext) {
        // Load last result from storage if available
        lastResult = context.data.getLong("last_result", 0).toDouble()
    }
    
    override suspend fun onShutdown() {
        // State will be cleared - lastResult could be persisted here
    }
    
    override fun canHandle(input: String): Float {
        val lowerInput = input.lowercase()
        
        // High confidence for explicit math requests
        val mathPatterns = listOf(
            "calculate", "math", "what is", "compute",
            "plus", "minus", "times", "multiply", "divide", "divided by",
            "sqrt", "square root", "percentage", "%", "^", "power",
            "modulo", "mod", "remainder"
        )
        
        // Check if input contains math indicators
        val hasMathIndicator = mathPatterns.any { lowerInput.contains(it) }
        if (hasMathIndicator) return 0.9f
        
        // Check for expression pattern (numbers with operators)
        val expressionPattern = Regex("[0-9]+\\s*[+\\-*/^%]\\s*[0-9]+")
        if (expressionPattern.containsMatchIn(lowerInput)) return 0.85f
        
        // Check for numbers with math words
        val numberPattern = Regex("\\d+")
        if (numberPattern.containsMatchIn(lowerInput) && 
            (lowerInput.contains("add") || lowerInput.contains("subtract") ||
             lowerInput.contains("multiply") || lowerInput.contains("divide") ||
             lowerInput.contains("take away") || lowerInput.contains("times"))) {
            return 0.8f
        }
        
        return 0f
    }
    
    override suspend fun handle(input: String, context: SkillContext): SkillResult {
        val lowerInput = input.lowercase()
        
        return try {
            when {
                lowerInput.contains("clear memory") -> handleClearMemory()
                lowerInput.contains("add to memory") || lowerInput.contains("save to memory") -> handleAddToMemory()
                lowerInput.contains("recall memory") || lowerInput.contains("what's in memory") -> handleRecallMemory()
                lowerInput.contains("clear") || lowerInput.contains("start over") -> handleClear()
                lowerInput.contains("last result") || lowerInput.contains("previous") -> handleLastResult()
                lowerInput.contains("sqrt") || lowerInput.contains("square root") -> handleSqrt(lowerInput)
                lowerInput.contains("percentage") || lowerInput.endsWith("%") -> handlePercentage(lowerInput)
                lowerInput.contains("power") || lowerInput.contains("^") -> handlePower(lowerInput)
                else -> handleCalculation(lowerInput)
            }
        } catch (e: ArithmeticException) {
            SkillResult.speak("I can't divide by zero. Please try a different calculation.")
        } catch (e: Exception) {
            SkillResult.speak("I couldn't calculate that. ${e.message}")
        }
    }
    
    private fun handleCalculation(input: String): SkillResult {
        val numbers = extractNumbers(input)
        
        if (numbers.isEmpty()) {
            return SkillResult.speak("I didn't find any numbers to calculate. Please include numbers in your request.")
        }
        
        if (numbers.size < 2) {
            return SkillResult.speak("I need at least two numbers for a calculation. You provided ${numbers.size}.")
        }
        
        val num1 = numbers[0]
        val num2 = numbers[1]
        
        val result = when {
            input.contains("plus") || input.contains("add") || input.contains("+") -> num1 + num2
            input.contains("minus") || input.contains("subtract") || input.contains("take away") || input.contains("-") -> num1 - num2
            input.contains("times") || input.contains("multiply") || input.contains("*") -> num1 * num2
            input.contains("divide") || input.contains("divided") || input.contains("/") -> {
                if (num2 == 0.0) throw ArithmeticException("Division by zero")
                num1 / num2
            }
            input.contains("modulo") || input.contains(" mod ") || input.contains("%") -> num1 % num2
            else -> return SkillResult.speak("I didn't understand the operation. Try: add, subtract, multiply, or divide.")
        }
        
        lastResult = result
        
        val operation = getOperationWord(input)
        val formattedResult = formatNumber(result)
        
        return SkillResult.speak("$num1 $operation $num2 equals $formattedResult")
    }
    
    private fun handleSqrt(input: String): SkillResult {
        val numbers = extractNumbers(input)
        
        if (numbers.isEmpty()) {
            return SkillResult.speak("What number should I find the square root of?")
        }
        
        val num = numbers[0]
        if (num < 0) {
            return SkillResult.speak("I can't find the square root of a negative number.")
        }
        
        val result = sqrt(num)
        lastResult = result
        
        return SkillResult.speak("The square root of $num is ${formatNumber(result)}")
    }
    
    private fun handlePercentage(input: String): SkillResult {
        val numbers = extractNumbers(input)
        
        // Pattern: "X percent of Y" or "what is X% of Y"
        val percentOfPattern = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:percent|%)\\s*(?:of)?\\s*(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
        val match = percentOfPattern.find(input)
        
        return if (match != null) {
            val percent = match.groupValues[1].toDouble()
            val whole = match.groupValues[2].toDouble()
            val result = (percent / 100) * whole
            lastResult = result
            SkillResult.speak("$percent percent of $whole is ${formatNumber(result)}")
        } else if (numbers.size >= 1) {
            val percent = numbers[0]
            lastResult = percent / 100
            SkillResult.speak("$percent percent equals ${formatNumber(lastResult)}")
        } else {
            SkillResult.speak("I need a number to calculate the percentage of.")
        }
    }
    
    private fun handlePower(input: String): SkillResult {
        val numbers = extractNumbers(input)
        
        if (numbers.size < 2) {
            return SkillResult.speak("I need two numbers. For example, '2 to the power of 3'.")
        }
        
        val base = numbers[0]
        val exponent = numbers[1]
        val result = base.pow(exponent)
        lastResult = result
        
        return SkillResult.speak("$base to the power of $exponent equals ${formatNumber(result)}")
    }
    
    private fun handleClearMemory(): SkillResult {
        memory.clear()
        return SkillResult.speak("Memory has been cleared.")
    }
    
    private fun handleAddToMemory(): SkillResult {
        if (lastResult == 0.0) {
            return SkillResult.speak("There's no result to save. Perform a calculation first.")
        }
        memory.add(lastResult)
        return SkillResult.speak("Added ${formatNumber(lastResult)} to memory.")
    }
    
    private fun handleRecallMemory(): SkillResult {
        if (memory.isEmpty()) {
            return SkillResult.speak("Memory is empty.")
        }
        
        val sum = memory.sum()
        val count = memory.size
        val average = sum / count
        
        return SkillResult.speak("Memory contains $count numbers. Sum: ${formatNumber(sum)}. Average: ${formatNumber(average)}.")
    }
    
    private fun handleClear(): SkillResult {
        lastResult = 0.0
        return SkillResult.speak("Calculator cleared. Ready for a new calculation.")
    }
    
    private fun handleLastResult(): SkillResult {
        return if (lastResult != 0.0) {
            SkillResult.speak("The last result was ${formatNumber(lastResult)}.")
        } else {
            SkillResult.speak("There's no previous result stored.")
        }
    }
    
    private fun extractNumbers(input: String): List<Double> {
        // Handle word numbers
        val wordNumbers = mapOf(
            "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0,
            "five" to 5.0, "six" to 6.0, "seven" to 7.0, "eight" to 8.0,
            "nine" to 9.0, "ten" to 10.0, "twenty" to 20.0, "thirty" to 30.0,
            "forty" to 40.0, "fifty" to 50.0, "sixty" to 60.0, "seventy" to 70.0,
            "eighty" to 80.0, "ninety" to 90.0, "hundred" to 100.0, "thousand" to 1000.0
        )
        
        // Extract digit numbers
        val digitPattern = Regex("-?\\d+\\.?\\d*")
        val digitMatches = digitPattern.findAll(input).map { it.value.toDouble() }.toList()
        
        // Extract word numbers
        val wordMatches = wordNumbers.entries
            .filter { input.contains(it.key) }
            .map { it.value }
        
        return (digitMatches + wordMatches).distinct()
    }
    
    private fun getOperationWord(input: String): String {
        return when {
            input.contains("plus") || input.contains("add") || input.contains("+") -> "plus"
            input.contains("minus") || input.contains("subtract") || input.contains("-") -> "minus"
            input.contains("times") || input.contains("multiply") || input.contains("*") -> "times"
            input.contains("divide") || input.contains("divided") || input.contains("/") -> "divided by"
            input.contains("modulo") || input.contains(" mod ") -> "modulo"
            else -> "equals"
        }
    }
    
    private fun formatNumber(num: Double): String {
        return if (num == num.toLong().toDouble()) {
            num.toLong().toString()
        } else {
            String.format("%.4f", num).trimEnd('0').trimEnd('.')
        }
    }
}
