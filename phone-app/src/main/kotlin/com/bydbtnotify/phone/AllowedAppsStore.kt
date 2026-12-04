package com.bydbtnotify.phone

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AllowedAppsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _allowedPackages = MutableStateFlow(loadAllowed())
    val allowedPackages: StateFlow<Set<String>> = _allowedPackages.asStateFlow()

    private val _targetDeviceAddress = MutableStateFlow(prefs.getString(KEY_TARGET_ADDR, "") ?: "")
    val targetDeviceAddress: StateFlow<String> = _targetDeviceAddress.asStateFlow()

    private val _targetDeviceName = MutableStateFlow(prefs.getString(KEY_TARGET_NAME, "") ?: "")
    val targetDeviceName: StateFlow<String> = _targetDeviceName.asStateFlow()

    private fun loadAllowed(): Set<String> {
        return prefs.getStringSet(KEY_ALLOWED_PKGS, emptySet())?.toSet() ?: emptySet()
    }

    fun isAllowed(packageName: String): Boolean {
        return _allowedPackages.value.contains(packageName)
    }

    fun setAllowed(packageName: String, allowed: Boolean) {
        val next = _allowedPackages.value.toMutableSet()
        if (allowed) next.add(packageName) else next.remove(packageName)
        prefs.edit().putStringSet(KEY_ALLOWED_PKGS, next).apply()
        _allowedPackages.value = next
    }

    fun setTargetDevice(address: String, name: String) {
        prefs.edit()
            .putString(KEY_TARGET_ADDR, address)
            .putString(KEY_TARGET_NAME, name)
            .apply()
        _targetDeviceAddress.value = address
        _targetDeviceName.value = name
    }

    companion object {
        private const val PREFS_NAME = "byd_bt_notify_phone"
        private const val KEY_ALLOWED_PKGS = "allowed_packages"
        private const val KEY_TARGET_ADDR = "target_bt_address"
        private const val KEY_TARGET_NAME = "target_bt_name"

        @Volatile
        private var instance: AllowedAppsStore? = null

        fun get(context: Context): AllowedAppsStore {
            return instance ?: synchronized(this) {
                instance ?: AllowedAppsStore(context).also { instance = it }
            }
        }
    }
}
