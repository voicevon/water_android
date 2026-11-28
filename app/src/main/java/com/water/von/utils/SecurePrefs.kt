package com.water.von.utils

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.concurrent.ConcurrentHashMap

/**
 * 加密首选项工具类（按文件名缓存实例，避免重复构建 MasterKey）
 * 内置异常降级机制防止 Android Keystore 异常崩溃
 */
object SecurePrefs {
    private val cache = ConcurrentHashMap<String, SharedPreferences>()

    fun get(context: Context, name: String = "mqtt_config"): SharedPreferences {
        return cache.computeIfAbsent(name) {
            val appCtx = context.applicationContext
            try {
                val masterKey = MasterKey.Builder(appCtx)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    appCtx,
                    name,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            } catch (_: Exception) {
                appCtx.getSharedPreferences(name, Context.MODE_PRIVATE)
            }
        }
    }
}
