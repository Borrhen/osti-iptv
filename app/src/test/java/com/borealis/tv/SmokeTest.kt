package com.borealis.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun appIdIsBorealis() {
        assertEquals("com.tntv.app", BuildConfig.APPLICATION_ID)
    }
}
