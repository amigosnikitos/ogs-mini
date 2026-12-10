package com.example.ogsmini.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthTest {

    private val builtIn = "BUILTIN-ID"
    private val day = Auth.DAY_MS

    @Test
    fun builtInClientIdIsUsedUnlessOwnIsGiven() {
        assertEquals(builtIn, Auth.effectiveClientId("", builtIn))
        assertEquals(builtIn, Auth.effectiveClientId("   ", builtIn))
        assertEquals(builtIn, Auth.effectiveClientId(" BUILTIN-ID ", builtIn))
        assertEquals("my-own", Auth.effectiveClientId("  my-own\n", builtIn))
        // встроенный с лишними пробелами в настройках сборки тоже чистится
        assertEquals(builtIn, Auth.effectiveClientId("", "  BUILTIN-ID "))
    }

    @Test
    fun ownClientIdHidesTheBuiltInOne() {
        // На телефоне автора в памяти лежит тот же Client ID, что встроен: в «Дополнительно» поле остаётся пустым
        assertEquals("", Auth.ownClientId(builtIn, builtIn))
        assertEquals("", Auth.ownClientId("", builtIn))
        assertEquals("other", Auth.ownClientId(" other ", builtIn))
    }

    @Test
    fun expiryIsComputedFromExpiresIn() {
        assertEquals(0L, Auth.expiresAt(1_000L, null))
        assertEquals(0L, Auth.expiresAt(1_000L, 0L))
        assertEquals(0L, Auth.expiresAt(1_000L, -5L))
        assertEquals(1_000L + 2_592_000_000L, Auth.expiresAt(1_000L, 2_592_000L))
        // нелепый срок не переполняет число
        assertTrue(Auth.expiresAt(1_000L, Long.MAX_VALUE) > 1_000L)
    }

    @Test
    fun expiredTokenIsNotSent() {
        val exp = 100 * day
        assertFalse("срок неизвестен — не гадаем", Auth.isExpired(0L, 5 * day))
        assertFalse(Auth.isExpired(exp, exp - 10 * 60_000L))
        assertTrue("за минуту до конца уже считаем просроченным", Auth.isExpired(exp, exp - 30_000L))
        assertTrue(Auth.isExpired(exp, exp))
        assertTrue(Auth.isExpired(exp, exp + day))
    }

    @Test
    fun renewalHappensEarlyAtStartup() {
        val exp = 100 * day
        assertFalse(Auth.shouldRenewEarly(0L, exp))
        assertFalse("осталось больше недели", Auth.shouldRenewEarly(exp, exp - 8 * day))
        assertTrue("осталось меньше недели", Auth.shouldRenewEarly(exp, exp - 6 * day))
        assertTrue(Auth.shouldRenewEarly(exp, exp + day))
        assertTrue(Auth.shouldRenewEarly(exp, exp - 20 * day, leadMs = 30 * day))
    }

    @Test
    fun freshTokenIsNotRenewedBecauseOf401() {
        val now = 50 * day
        assertTrue("время сохранения неизвестно", Auth.canRenewAfter401(0L, now))
        assertFalse("токену десять секунд", Auth.canRenewAfter401(now - 10_000L, now))
        assertTrue("токену больше минуты", Auth.canRenewAfter401(now - 61_000L, now))
        assertTrue("часы переведены назад", Auth.canRenewAfter401(now + day, now))
    }
}
