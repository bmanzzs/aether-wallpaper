package com.aether.livewall

import com.aether.livewall.model.BuiltInWallpapers
import com.aether.livewall.model.WallpaperAssignment
import com.aether.livewall.model.WallpaperSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperSelectionTest {

    private val sanctuary = BuiltInWallpapers.SANCTUARY_ID
    private val gargantua = BuiltInWallpapers.GARGANTUA_ID
    private val medusa = BuiltInWallpapers.MEDUSA_ID

    @Test
    fun setBothClearsSeparateLock() {
        val split = WallpaperAssignment(homeId = gargantua, lockId = medusa)
        val result = WallpaperSelection.setBoth(sanctuary)
        assertEquals(sanctuary, result.homeId)
        assertNull(result.lockId)
        assertEquals(sanctuary, result.effectiveLockId)
        assertFalse(result.hasSeparateLock)
    }

    @Test
    fun setHomeFromMatchedPreservesOldHomeOnLock() {
        val matched = WallpaperAssignment(homeId = sanctuary, lockId = null)
        val result = WallpaperSelection.setHome(matched, gargantua)
        assertEquals(gargantua, result.homeId)
        assertEquals(sanctuary, result.lockId)
        assertTrue(result.hasSeparateLock)
    }

    @Test
    fun setHomeToCurrentLockCollapsesBackToMatched() {
        val split = WallpaperAssignment(homeId = sanctuary, lockId = gargantua)
        val result = WallpaperSelection.setHome(split, gargantua)
        assertEquals(gargantua, result.homeId)
        assertNull(result.lockId)
        assertFalse(result.hasSeparateLock)
    }

    @Test
    fun setHomeFromSplitKeepsExistingSeparateLock() {
        val split = WallpaperAssignment(homeId = sanctuary, lockId = medusa)
        val result = WallpaperSelection.setHome(split, gargantua)
        assertEquals(gargantua, result.homeId)
        assertEquals(medusa, result.lockId)
    }

    @Test
    fun setLockDifferentCreatesSplitAndMatchingCollapses() {
        val matched = WallpaperAssignment(homeId = sanctuary, lockId = null)
        val split = WallpaperSelection.setLock(matched, gargantua)
        assertEquals(sanctuary, split.homeId)
        assertEquals(gargantua, split.lockId)
        assertTrue(split.hasSeparateLock)

        val reMatched = WallpaperSelection.setLock(split, sanctuary)
        assertEquals(sanctuary, reMatched.homeId)
        assertNull(reMatched.lockId)
        assertFalse(reMatched.hasSeparateLock)
    }

    @Test
    fun deleteSharedWallpaperResetsBothScreensToSanctuary() {
        val sharedCustom = WallpaperAssignment(homeId = "custom_a", lockId = null)
        val result = WallpaperSelection.onDelete(sharedCustom, "custom_a", sanctuary)
        assertEquals(sanctuary, result.homeId)
        assertNull(result.lockId)
        assertEquals(sanctuary, result.effectiveLockId)
        assertFalse(result.hasSeparateLock)
    }

    @Test
    fun deleteExplicitlyMatchedCustomResetsBothScreensToSanctuary() {
        val explicitSame = WallpaperAssignment(homeId = "custom_a", lockId = "custom_a")
        val result = WallpaperSelection.onDelete(explicitSame, "custom_a", sanctuary)
        assertEquals(sanctuary, result.homeId)
        assertNull(result.lockId)
    }

    @Test
    fun deleteHomeOnlyPreservesSeparateLock() {
        val split = WallpaperAssignment(homeId = "custom_a", lockId = "custom_b")
        val result = WallpaperSelection.onDelete(split, "custom_a", sanctuary)
        assertEquals(sanctuary, result.homeId)
        assertEquals("custom_b", result.lockId)
    }

    @Test
    fun deleteHomeWhenSeparateLockIsFallbackCollapsesToMatched() {
        val split = WallpaperAssignment(homeId = "custom_a", lockId = sanctuary)
        val result = WallpaperSelection.onDelete(split, "custom_a", sanctuary)
        assertEquals(sanctuary, result.homeId)
        assertNull(result.lockId)
    }

    @Test
    fun deleteLockOnlyMatchesLockBackToHome() {
        val split = WallpaperAssignment(homeId = gargantua, lockId = "custom_b")
        val result = WallpaperSelection.onDelete(split, "custom_b", sanctuary)
        assertEquals(gargantua, result.homeId)
        assertNull(result.lockId)
        assertEquals(gargantua, result.effectiveLockId)
    }

    @Test
    fun deleteUnrelatedWallpaperLeavesAssignmentUnchanged() {
        val split = WallpaperAssignment(homeId = gargantua, lockId = medusa)
        assertEquals(split, WallpaperSelection.onDelete(split, "custom_unused", sanctuary))
    }
}
