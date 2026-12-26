package com.example.util

import android.content.Context

/** A process uses one network policy for its entire life. Read before Firebase init. */
object OfflineMode {
    @Volatile var strict = false
        private set
    var offlineOwner = ""
        private set

    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences("network_policy", Context.MODE_PRIVATE)

    fun load(context: Context) {
        val p = prefs(context)
        strict = p.getBoolean("strict", false)
        offlineOwner = p.getString("local_owner", "").orEmpty()
    }

    fun nextLaunch(context: Context, enabled: Boolean, owner: String) = prefs(context).edit()
        .putBoolean("strict", enabled).putString("local_owner", if (enabled) owner else "").commit()
}
