package com.aether.livewall.model

/**
 * Home and Lock screen wallpaper assignment.
 * A null [lockId] means Lock follows Home.
 */
data class WallpaperAssignment(
    val homeId: String,
    val lockId: String? = null
) {
    val effectiveLockId: String
        get() = lockId ?: homeId

    val hasSeparateLock: Boolean
        get() = lockId != null && lockId != homeId
}

/**
 * Pure Kotlin state transitions for Home/Lock/Both wallpaper selection and deletion.
 * Kept Android-free so every transition is directly unit-testable on the JVM.
 */
object WallpaperSelection {

    fun setHome(current: WallpaperAssignment, id: String): WallpaperAssignment {
        val preservedLock = current.lockId ?: current.homeId
        val nextLock = if (preservedLock == id) null else preservedLock
        return WallpaperAssignment(homeId = id, lockId = nextLock)
    }

    fun setLock(current: WallpaperAssignment, id: String): WallpaperAssignment {
        val nextLock = if (id == current.homeId) null else id
        return WallpaperAssignment(homeId = current.homeId, lockId = nextLock)
    }

    fun setBoth(id: String): WallpaperAssignment =
        WallpaperAssignment(homeId = id, lockId = null)

    fun onDelete(
        current: WallpaperAssignment,
        deletedId: String,
        fallbackId: String = BuiltInWallpapers.SANCTUARY_ID
    ): WallpaperAssignment {
        val homeDeleted = current.homeId == deletedId
        val lockDeleted = current.lockId == deletedId
        return when {
            homeDeleted && (current.lockId == null || lockDeleted) ->
                WallpaperAssignment(homeId = fallbackId, lockId = null)
            homeDeleted -> {
                val keptLock = current.lockId
                WallpaperAssignment(
                    homeId = fallbackId,
                    lockId = if (keptLock == fallbackId) null else keptLock
                )
            }
            lockDeleted ->
                WallpaperAssignment(homeId = current.homeId, lockId = null)
            else -> current
        }
    }
}
