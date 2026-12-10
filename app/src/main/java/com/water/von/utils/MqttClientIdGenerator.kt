package com.water.von.utils

import java.util.UUID

/**
 * 统一生成全局唯一且符合 MQTT 3.1.1 规范（长度 <= 23，仅含 ASCII 字母数字及 _/-）的 Client ID。
 *
 * 即使多台手机安装了同一应用、甚至管理员手动填写了相同的自定义前缀，
 * 也会强制附加 12 位（48-bit）密码学随机 hex 后缀，从根本上杜绝 Client ID 冲突互踢。
 */
object MqttClientIdGenerator {
    const val MAX_CLIENT_ID_LENGTH = 23
    private const val RANDOM_SUFFIX_LENGTH = 12
    private const val MAX_PREFIX_LENGTH = MAX_CLIENT_ID_LENGTH - 1 - RANDOM_SUFFIX_LENGTH // 10

    fun generate(
        rolePrefix: String,
        customPrefix: String = "",
        randomHexSupplier: () -> String = { UUID.randomUUID().toString().replace("-", "") }
    ): String {
        val sanitizedCustom = sanitizePrefix(customPrefix)
        val sanitizedRole = sanitizePrefix(rolePrefix).ifEmpty { "wst" }
        val effectivePrefix = (sanitizedCustom.ifEmpty { sanitizedRole }).take(MAX_PREFIX_LENGTH)
        val suffix = randomHexSupplier()
            .filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
            .lowercase()
            .padEnd(RANDOM_SUFFIX_LENGTH, '0')
            .take(RANDOM_SUFFIX_LENGTH)
        return "${effectivePrefix}_${suffix}"
    }

    private fun sanitizePrefix(raw: String): String =
        raw.trim().filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }
}
