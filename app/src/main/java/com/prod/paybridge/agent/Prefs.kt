package com.prod.paybridge.agent

import android.content.Context
import android.preference.PreferenceManager.getDefaultSharedPreferences

object Prefs{
    private const val KEY_SERVER = "server_url"
    private const val KEY_DEVICE = "device_id"

    fun getServerUrl(ctx: Context) =
        getDefaultSharedPreferences(ctx).getString(KEY_SERVER, "") ?: ""

    fun setServerUrl(ctx: Context, v: String) =
        getDefaultSharedPreferences(ctx).edit().putString(KEY_SERVER, v).apply()

    fun getDeviceId(ctx: Context) =
        getDefaultSharedPreferences(ctx).getString(KEY_DEVICE, "") ?: ""

    fun setDeviceId(ctx: Context, v: String) =
        getDefaultSharedPreferences(ctx).edit().putString(KEY_DEVICE, v).apply()

}