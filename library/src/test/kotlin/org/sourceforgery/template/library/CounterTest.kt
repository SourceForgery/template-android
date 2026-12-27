package org.sourceforgery.template.library

import org.junit.Assert.assertEquals
import org.junit.Test

class CounterTest {
    @Test
    fun incrementsAndWrapsWithoutGoingNegative() {
        assertEquals(1, increment(0))
        assertEquals(Int.MAX_VALUE, increment(Int.MAX_VALUE - 1))
        assertEquals(0, increment(Int.MAX_VALUE))
    }
}\n