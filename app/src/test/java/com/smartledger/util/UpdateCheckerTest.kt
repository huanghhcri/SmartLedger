package com.smartledger.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun oneOrTwoPatchesBehindIsNotFarBehind() {
        assertFalse(UpdateChecker.isFarBehind("v1.0.37", "v1.0.38"))
        assertFalse(UpdateChecker.isFarBehind("1.0.34", "v1.0.38"))
    }

    @Test
    fun fivePatchesOrAMinorBumpIsFarBehind() {
        assertTrue(UpdateChecker.isFarBehind("v1.0.33", "v1.0.38"))
        assertTrue(UpdateChecker.isFarBehind("1.0.38", "1.1.0"))
        assertTrue(UpdateChecker.isFarBehind("1.0.38", "2.0.0"))
    }

    @Test
    fun sameOrNewerVersionIsNotFarBehind() {
        assertFalse(UpdateChecker.isFarBehind("v1.0.38", "v1.0.38"))
        assertFalse(UpdateChecker.isFarBehind("v1.0.39", "v1.0.38"))
    }
}
