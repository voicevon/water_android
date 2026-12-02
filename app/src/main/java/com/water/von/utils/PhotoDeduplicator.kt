package com.water.von.utils

import java.security.MessageDigest

data class SavedPhotoMeta(
    val station: String,
    val sha256: String,
    val relativePath: String
)

sealed class PhotoDedupDecision {
    /** 内容与本地最新照片一致且文件仍存在，跳过重复落盘与日志，直接复用已有路径 */
    data class ReuseExisting(val relativePath: String, val sha256: String) : PhotoDedupDecision()

    /** 新照片或本地文件已缺失，需要落盘并更新元数据 */
    data class SaveNew(val sha256: String) : PhotoDedupDecision()
}

object PhotoDeduplicator {
    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    fun evaluate(
        station: String,
        payloadBytes: ByteArray,
        lastMeta: SavedPhotoMeta?,
        fileExists: (relativePath: String) -> Boolean
    ): PhotoDedupDecision {
        val hash = sha256Hex(payloadBytes)
        if (lastMeta != null &&
            lastMeta.station == station &&
            lastMeta.sha256 == hash &&
            lastMeta.relativePath.isNotEmpty() &&
            fileExists(lastMeta.relativePath)
        ) {
            return PhotoDedupDecision.ReuseExisting(lastMeta.relativePath, hash)
        }
        return PhotoDedupDecision.SaveNew(hash)
    }
}
