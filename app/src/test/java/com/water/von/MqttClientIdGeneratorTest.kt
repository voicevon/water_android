package com.water.von

import com.water.von.utils.MqttClientIdGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MqttClientIdGeneratorTest {

    @Test
    fun defaultAdminClientId_hasRolePrefixAndValidLength() {
        val id = MqttClientIdGenerator.generate("wst_adm")
        assertTrue(id.startsWith("wst_adm_"))
        assertEquals(20, id.length)
        assertTrue(id.length <= MqttClientIdGenerator.MAX_CLIENT_ID_LENGTH)
        assertTrue(id.matches(Regex("^[A-Za-z0-9_-]{1,23}$")))
    }

    @Test
    fun sameCustomPrefix_stillGeneratesDistinctClientIds() {
        val id1 = MqttClientIdGenerator.generate("wst_adm", "admin_phone")
        val id2 = MqttClientIdGenerator.generate("wst_adm", "admin_phone")
        assertNotEquals(id1, id2)
        assertTrue(id1.startsWith("admin_phon_"))
        assertTrue(id1.length <= MqttClientIdGenerator.MAX_CLIENT_ID_LENGTH)
        assertTrue(id2.length <= MqttClientIdGenerator.MAX_CLIENT_ID_LENGTH)
    }

    @Test
    fun invalidCharactersInCustomPrefix_areSanitized() {
        val id = MqttClientIdGenerator.generate("wst_adm", "  测试 / admin!@# ")
        assertTrue(id.startsWith("admin_"))
        assertTrue(id.matches(Regex("^[A-Za-z0-9_-]{1,23}$")))
    }

    @Test
    fun batchGeneration_hasZeroCollisions() {
        val generated = (1..1000).map { MqttClientIdGenerator.generate("wst_adm") }.toSet()
        assertEquals(1000, generated.size)
    }
}
