package com.borealis.tv.data

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File

class VaultTest {
    private lateinit var dir: File
    private lateinit var vault: Vault

    @Before fun setUp() {
        dir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "vault-test").apply { deleteRecursively(); mkdirs() }
        vault = Vault(dir)
    }

    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun putThenGetReturnsSamePassword() {
        vault.put(7, "s3cret-pässword")
        assertEquals("s3cret-pässword", vault.get(7))
    }

    @Test fun fileDoesNotContainPlaintext() {
        vault.put(1, "TopSecretValue123")
        val bytes = File(dir, "vault.bin").readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(bytes.contains("TopSecretValue123"))
    }

    @Test fun removeThenGetIsNull() {
        vault.put(2, "x"); vault.remove(2)
        assertNull(vault.get(2))
    }

    @Test fun twoAccountsStayIndependent() {
        vault.put(1, "one"); vault.put(2, "two")
        vault.remove(1)
        assertEquals("two", vault.get(2))
    }

    @Test fun survivesANewInstance() {
        vault.put(3, "persist")
        assertEquals("persist", Vault(dir).get(3))
    }
}
