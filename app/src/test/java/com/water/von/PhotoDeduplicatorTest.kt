package com.water.von

import com.water.von.utils.PhotoDedupDecision
import com.water.von.utils.PhotoDeduplicator
import com.water.von.utils.SavedPhotoMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoDeduplicatorTest {

    @Test
    fun evaluate_savesNewWhenNoPreviousMeta() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02)
        val decision = PhotoDeduplicator.evaluate(
            station = "home",
            payloadBytes = bytes,
            lastMeta = null,
            fileExists = { true }
        )
        assertTrue(decision is PhotoDedupDecision.SaveNew)
        assertEquals(PhotoDeduplicator.sha256Hex(bytes), (decision as PhotoDedupDecision.SaveNew).sha256)
    }

    @Test
    fun evaluate_reusesExistingWhenSameStationSameHashAndFileExists() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x10, 0x20)
        val hash = PhotoDeduplicator.sha256Hex(bytes)
        val meta = SavedPhotoMeta(station = "home", sha256 = hash, relativePath = "images/IMG_20261203_070000.jpg")

        val decision = PhotoDeduplicator.evaluate(
            station = "home",
            payloadBytes = bytes,
            lastMeta = meta,
            fileExists = { it == meta.relativePath }
        )

        assertTrue(decision is PhotoDedupDecision.ReuseExisting)
        assertEquals(meta.relativePath, (decision as PhotoDedupDecision.ReuseExisting).relativePath)
    }

    @Test
    fun evaluate_savesNewWhenLocalFileDeleted() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x10, 0x20)
        val hash = PhotoDeduplicator.sha256Hex(bytes)
        val meta = SavedPhotoMeta(station = "home", sha256 = hash, relativePath = "images/IMG_missing.jpg")

        val decision = PhotoDeduplicator.evaluate(
            station = "home",
            payloadBytes = bytes,
            lastMeta = meta,
            fileExists = { false }
        )

        assertTrue(decision is PhotoDedupDecision.SaveNew)
    }

    @Test
    fun evaluate_savesNewWhenPhotoContentChanged() {
        val oldBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01)
        val newBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x02)
        val meta = SavedPhotoMeta(
            station = "home",
            sha256 = PhotoDeduplicator.sha256Hex(oldBytes),
            relativePath = "images/IMG_old.jpg"
        )

        val decision = PhotoDeduplicator.evaluate(
            station = "home",
            payloadBytes = newBytes,
            lastMeta = meta,
            fileExists = { true }
        )

        assertTrue(decision is PhotoDedupDecision.SaveNew)
        assertEquals(PhotoDeduplicator.sha256Hex(newBytes), (decision as PhotoDedupDecision.SaveNew).sha256)
    }

    @Test
    fun evaluate_savesNewWhenStationChanged() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x55)
        val meta = SavedPhotoMeta(
            station = "home",
            sha256 = PhotoDeduplicator.sha256Hex(bytes),
            relativePath = "images/IMG_home.jpg"
        )

        val decision = PhotoDeduplicator.evaluate(
            station = "site2",
            payloadBytes = bytes,
            lastMeta = meta,
            fileExists = { true }
        )

        assertTrue(decision is PhotoDedupDecision.SaveNew)
    }
}
