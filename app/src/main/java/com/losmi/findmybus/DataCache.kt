package com.losmi.findmybus

/**
 * Singleton object to cache large data in memory.
 * This avoids the Binder transaction size limit when passing data between activities.
 */
object DataCache {
    var announcementsJson: String? = null
}

