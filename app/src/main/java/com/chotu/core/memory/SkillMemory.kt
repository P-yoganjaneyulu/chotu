package com.chotu.core.memory

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import javax.inject.Inject
import javax.inject.Singleton

@Entity(tableName = "skill_packs")
data class SkillPackEntity(
    @PrimaryKey val locale: String,
    val version: String,
    val packedJson: String,
    val isVerified: Boolean = false,
    val installedAt: Long = System.currentTimeMillis(),
    val lastUpdated: Long = System.currentTimeMillis()
)

@Dao
interface SkillDao {
    @Query("SELECT * FROM skill_packs WHERE locale = :locale")
    suspend fun getPackByLocale(locale: String): SkillPackEntity?

    // FIX Issue #3: Add pagination with limit and offset
    @Query("SELECT * FROM skill_packs ORDER BY lastUpdated DESC LIMIT :limit OFFSET :offset")
    suspend fun getAllPacks(limit: Int = 100, offset: Int = 0): List<SkillPackEntity>

    // Helper method to get total count for pagination
    @Query("SELECT COUNT(*) FROM skill_packs")
    suspend fun getPackCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(pack: SkillPackEntity)

    @Query("DELETE FROM skill_packs WHERE locale = :locale")
    suspend fun deleteByLocale(locale: String)
}

@Singleton
class SkillMemory @Inject constructor(
    private val skillDao: SkillDao
) {
    companion object {
        private const val DEFAULT_PAGE_SIZE = 100
        // FIX Issue #9: Define valid version pattern (semantic versioning)
        private val VERSION_PATTERN = Regex("^\\d+\\.\\d+\\.\\d+(-[a-zA-Z0-9]+)?$")
    }

    /**
     * Validate skill pack version before storing.
     * FIX Issue #9: Add version validation
     */
    private fun validateVersion(version: String): Boolean {
        return VERSION_PATTERN.matches(version)
    }

    suspend fun getPackForLocale(locale: String): SkillPackEntity? {
        return skillDao.getPackByLocale(locale)
    }

    /**
     * Save skill pack with version validation.
     * FIX Issue #9: Validate version before storing
     */
    suspend fun savePackForLocale(entity: SkillPackEntity) {
        // Validate version format
        require(validateVersion(entity.version)) { 
            "Invalid version format: ${entity.version}. Expected semantic version (e.g., 1.0.0)" 
        }
        skillDao.insertOrUpdate(entity)
    }

    // FIX Issue #3: Get paginated skill packs with default limit
    suspend fun getAllPacks(limit: Int = DEFAULT_PAGE_SIZE, offset: Int = 0): List<SkillPackEntity> = 
        skillDao.getAllPacks(limit, offset)

    // FIX Issue #3: Get total count for pagination UI
    suspend fun getPackCount(): Int = skillDao.getPackCount()

    suspend fun deletePack(locale: String) {
        skillDao.deleteByLocale(locale)
    }
}
