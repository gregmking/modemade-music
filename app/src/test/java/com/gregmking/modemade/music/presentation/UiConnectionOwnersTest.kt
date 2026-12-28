package com.gregmking.modemade.music.presentation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiConnectionOwnersTest {
    @Test fun oldOwnerCannotCloseARecreatedOrParallelUi() {
        val owners = UiConnectionOwners()
        val old = Any()
        val replacement = Any()
        owners.acquire(old)
        owners.acquire(replacement)
        assertFalse(owners.release(old))
        assertFalse(owners.release(old))
        assertTrue(owners.release(replacement))
        assertFalse(owners.release(replacement))
    }

    @Test fun aLastOwnerClosesOnceAndNewOwnerIsIndependent() {
        val owners = UiConnectionOwners()
        val first = Any()
        val next = Any()
        owners.acquire(first)
        assertTrue(owners.release(first))
        owners.acquire(next)
        assertFalse(owners.release(first))
        assertTrue(owners.release(next))
    }
}
