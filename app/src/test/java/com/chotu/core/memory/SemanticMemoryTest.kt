package com.chotu.core.memory

import com.chotu.BaseCoroutinesTest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for SemanticMemory.
 * Tests user profile management and preferences.
 */
class SemanticMemoryTest : BaseCoroutinesTest() {

    private lateinit var semanticMemory: SemanticMemory
    private lateinit var semanticDao: SemanticDao

    @Before
    override fun setUp() {
        super.setUp()
        
        semanticDao = mockk(relaxed = true)
        semanticMemory = SemanticMemory(semanticDao)
    }

    // ==========================================================================
    // Profile Management Tests
    // ==========================================================================

    @Test
    fun `getProfile returns existing profile`() = runTest {
        val profile = UserProfileEntity(
            id = 1,
            displayName = "Test User",
            language = "hi",
            preferredVlmModel = "gemini-2.0-flash"
        )
        coEvery { semanticDao.getProfile() } returns profile
        
        val result = semanticMemory.getProfile()
        
        assertTrue(result is DbResult.Success)
        val data = (result as DbResult.Success).data
        assertEquals("Test User", data.displayName)
        assertEquals("hi", data.language)
    }

    @Test
    fun `getProfile creates default when not exists`() = runTest {
        coEvery { semanticDao.getProfile() } returns null
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        
        val result = semanticMemory.getProfile()
        
        assertTrue(result is DbResult.Success)
        val data = (result as DbResult.Success).data
        assertEquals(1, data.id)
        assertEquals("hi", data.language) // Default language
    }

    @Test
    fun `getProfile returns Error on exception`() = runTest {
        coEvery { semanticDao.getProfile() } throws Exception("Database error")
        
        val result = semanticMemory.getProfile()
        
        assertTrue(result is DbResult.Error)
    }

    // ==========================================================================
    // Language Update Tests
    // ==========================================================================

    @Test
    fun `updateLanguage updates language successfully`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.updateLanguage(any()) } returns Unit
        
        val result = semanticMemory.updateLanguage("en")
        
        assertTrue(result is DbResult.Success)
        coVerify { semanticDao.updateLanguage("en") }
    }

    @Test
    fun `updateLanguage returns Error on exception`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.updateLanguage(any()) } throws Exception("Update failed")
        
        val result = semanticMemory.updateLanguage("fr")
        
        assertTrue(result is DbResult.Error)
    }

    // ==========================================================================
    // Display Name Update Tests
    // ==========================================================================

    @Test
    fun `updateDisplayName updates name successfully`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.updateDisplayName(any()) } returns Unit
        
        val result = semanticMemory.updateDisplayName("John Doe")
        
        assertTrue(result is DbResult.Success)
        coVerify { semanticDao.updateDisplayName("John Doe") }
    }

    @Test
    fun `updateDisplayName handles empty name`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.updateDisplayName(any()) } returns Unit
        
        val result = semanticMemory.updateDisplayName("")
        
        assertTrue(result is DbResult.Success)
    }

    // ==========================================================================
    // VLM Model Update Tests
    // ==========================================================================

    @Test
    fun `updateVlmModel updates model successfully`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.updateVlmModel(any()) } returns Unit
        
        val result = semanticMemory.updateVlmModel("claude-3-5-sonnet")
        
        assertTrue(result is DbResult.Success)
        coVerify { semanticDao.updateVlmModel("claude-3-5-sonnet") }
    }

    @Test
    fun `updateVlmModel supports different models`() = runTest {
        val models = listOf(
            "gemini-2.0-flash",
            "gpt-4o",
            "claude-3-5-sonnet",
            "qwen-2.5-vl"
        )
        
        models.forEach { model ->
            coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
            coEvery { semanticDao.updateVlmModel(model) } returns Unit
            
            val result = semanticMemory.updateVlmModel(model)
            assertTrue(result is DbResult.Success)
        }
    }

    // ==========================================================================
    // Vegetarian Preference Tests
    // ==========================================================================

    @Test
    fun `updateIsVegetarian updates to true`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.updateVegetarian(any()) } returns Unit
        
        val result = semanticMemory.updateIsVegetarian(true)
        
        assertTrue(result is DbResult.Success)
        coVerify { semanticDao.updateVegetarian(true) }
    }

    @Test
    fun `updateIsVegetarian updates to false`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.updateVegetarian(any()) } returns Unit
        
        val result = semanticMemory.updateIsVegetarian(false)
        
        assertTrue(result is DbResult.Success)
        coVerify { semanticDao.updateVegetarian(false) }
    }

    // ==========================================================================
    // Seat Preference Tests
    // ==========================================================================

    @Test
    fun `updateSeatPreference updates preference`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.updateSeatPreference(any()) } returns Unit
        
        val result = semanticMemory.updateSeatPreference("window")
        
        assertTrue(result is DbResult.Success)
        coVerify { semanticDao.updateSeatPreference("window") }
    }

    @Test
    fun `updateSeatPreference supports different options`() = runTest {
        val options = listOf("window", "aisle", "middle")
        
        options.forEach { option ->
            coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
            coEvery { semanticDao.updateSeatPreference(option) } returns Unit
            
            val result = semanticMemory.updateSeatPreference(option)
            assertTrue(result is DbResult.Success)
        }
    }

    // ==========================================================================
    // Home City Tests
    // ==========================================================================

    @Test
    fun `updateHomeCity updates city`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.updateHomeCity(any()) } returns Unit
        
        val result = semanticMemory.updateHomeCity("Mumbai")
        
        assertTrue(result is DbResult.Success)
        coVerify { semanticDao.updateHomeCity("Mumbai") }
    }

    // ==========================================================================
    // Frequent Apps Tests
    // ==========================================================================

    @Test
    fun `updateFrequentApps updates apps list`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.updateFrequentApps(any()) } returns Unit
        
        val apps = """["whatsapp", "instagram", "twitter"]"""
        
        val result = semanticMemory.updateFrequentApps(apps)
        
        assertTrue(result is DbResult.Success)
        coVerify { semanticDao.updateFrequentApps(apps) }
    }

    // ==========================================================================
    // Onboarding Tests
    // ==========================================================================

    @Test
    fun `hasSeenOnboarding returns false initially`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.hasSeenOnboarding() } returns false
        
        val result = semanticMemory.hasSeenOnboarding()
        
        assertTrue(result is DbResult.Success)
        assertFalse((result as DbResult.Success).data)
    }

    @Test
    fun `hasSeenOnboarding returns true after completion`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.hasSeenOnboarding() } returns true
        
        val result = semanticMemory.hasSeenOnboarding()
        
        assertTrue(result is DbResult.Success)
        assertTrue((result as DbResult.Success).data)
    }

    @Test
    fun `setOnboardingComplete marks onboarding done`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.setOnboardingComplete() } returns Unit
        
        val result = semanticMemory.setOnboardingComplete()
        
        assertTrue(result is DbResult.Success)
        coVerify { semanticDao.setOnboardingComplete() }
    }

    // ==========================================================================
    // Batch Update Tests
    // ==========================================================================

    @Test
    fun `updateProfileFields updates multiple fields atomically`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.updateProfile(
            displayName = any(),
            language = any(),
            preferredVlmModel = any(),
            isVegetarian = any(),
            seatPreference = any(),
            homeCity = any(),
            frequentApps = any(),
            hasSeenOnboarding = any()
        ) } returns Unit
        
        val result = semanticMemory.updateProfileFields(
            displayName = "New User",
            language = "en",
            isVegetarian = true
        )
        
        assertTrue(result is DbResult.Success)
        coVerify { 
            semanticDao.updateProfile(
                displayName = "New User",
                language = "en",
                preferredVlmModel = null,
                isVegetarian = true,
                seatPreference = null,
                homeCity = null,
                frequentApps = null,
                hasSeenOnboarding = null
            )
        }
    }

    @Test
    fun `updateProfileFields handles null for unchanged fields`() = runTest {
        coEvery { semanticDao.insertOrUpdate(any()) } returns Unit
        coEvery { semanticDao.updateProfile(
            displayName = any(),
            language = any(),
            preferredVlmModel = any(),
            isVegetarian = any(),
            seatPreference = any(),
            homeCity = any(),
            frequentApps = any(),
            hasSeenOnboarding = any()
        ) } returns Unit
        
        // Only update display name
        val result = semanticMemory.updateProfileFields(displayName = "Only Name")
        
        assertTrue(result is DbResult.Success)
        coVerify { 
            semanticDao.updateProfile(
                displayName = "Only Name",
                language = null,
                preferredVlmModel = null,
                isVegetarian = null,
                seatPreference = null,
                homeCity = null,
                frequentApps = null,
                hasSeenOnboarding = null
            )
        }
    }

    // ==========================================================================
    // UserProfileEntity Tests
    // ==========================================================================

    @Test
    fun `UserProfileEntity has correct defaults`() {
        val profile = UserProfileEntity()
        
        assertEquals(1, profile.id)
        assertEquals("hi", profile.language)
        assertEquals("gemini-2.0-flash", profile.preferredVlmModel)
        assertEquals("[]", profile.frequentApps)
        assertFalse(profile.hasSeenOnboarding)
    }

    @Test
    fun `UserProfileEntity can store all preferences`() {
        val profile = UserProfileEntity(
            id = 1,
            displayName = "Test User",
            language = "en",
            preferredVlmModel = "claude-3-5-sonnet",
            isVegetarian = true,
            seatPreference = "window",
            homeCity = "Delhi",
            frequentApps = """["app1", "app2"]""",
            hasSeenOnboarding = true,
            updatedAt = System.currentTimeMillis()
        )
        
        assertEquals("Test User", profile.displayName)
        assertEquals("en", profile.language)
        assertEquals("claude-3-5-sonnet", profile.preferredVlmModel)
        assertTrue(profile.isVegetarian!!)
        assertEquals("window", profile.seatPreference)
        assertEquals("Delhi", profile.homeCity)
        assertEquals("""["app1", "app2"]""", profile.frequentApps)
        assertTrue(profile.hasSeenOnboarding)
        assertNotNull(profile.updatedAt)
    }

    @Test
    fun `UserProfileEntity isVegetarian is nullable`() {
        val profile = UserProfileEntity()
        
        assertNull(profile.isVegetarian)
    }

    @Test
    fun `UserProfileEntity updatedAt is nullable`() {
        val profile = UserProfileEntity()
        
        assertNull(profile.updatedAt)
    }

    // ==========================================================================
    // DbResult Tests
    // ==========================================================================

    @Test
    fun `DbResult Success wraps data`() {
        val result = DbResult.Success(UserProfileEntity())
        
        assertTrue(result is DbResult.Success)
        assertNotNull((result as DbResult.Success).data)
    }

    @Test
    fun `DbResult Error wraps exception`() {
        val exception = RuntimeException("Test error")
        val result = DbResult.Error(exception)
        
        assertTrue(result is DbResult.Error)
        assertEquals("Test error", (result as DbResult.Error).exception.message)
    }
}
