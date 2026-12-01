package com.example.kursovoi_project

import org.junit.Assert.*
import org.junit.Test

class RecoveryRulesTest {
    @Test fun extractsOnlyTrustedFragment() {
        val link="https://gethubaboba.github.io/AI_Calendar_App_Personal/reset-password/#token=test_value-123"
        assertEquals("test_value-123",recoveryToken(link))
        for (bad in listOf(link.replace("https:","http:"),link.replace("gethubaboba.github.io","evil.example"),
            link.replace("#token","?token"),link+"&token=other",link.replace("test_value-123",""),link.replace("reset-password/","auth/"))) {
            assertThrows(IllegalArgumentException::class.java) {recoveryToken(bad)}
        }
    }
    @Test fun passwordLimitsUseUtf8Bytes() {
        validatePassword("Я".repeat(36),"Я".repeat(36))
        assertThrows(IllegalArgumentException::class.java) {validatePassword("Я".repeat(37),"Я".repeat(37))}
        assertThrows(IllegalArgumentException::class.java) {validatePassword("123456789012","different")}
    }
}
