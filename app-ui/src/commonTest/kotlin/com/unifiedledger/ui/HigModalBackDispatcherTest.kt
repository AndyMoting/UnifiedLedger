package com.unifiedledger.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HigModalBackDispatcherTest {
    @Test
    fun anEmptyStackDoesNotConsumeBack() {
        val dispatcher = HigModalBackDispatcher()
        assertFalse(dispatcher.hasHandlers)
        assertFalse(dispatcher.dispatchBack())
    }

    @Test
    fun dispatchBackRunsTheMostRecentlyPushedHandlerFirst() {
        val dispatcher = HigModalBackDispatcher()
        val calls = mutableListOf<String>()
        val outer = dispatcher.push { calls += "outer" }
        val inner = dispatcher.push { calls += "inner" }
        assertTrue(dispatcher.hasHandlers)

        assertTrue(dispatcher.dispatchBack())
        assertEquals(listOf("inner"), calls)
        dispatcher.remove(inner)
        assertTrue(dispatcher.hasHandlers)

        assertTrue(dispatcher.dispatchBack())
        assertEquals(listOf("inner", "outer"), calls)
        dispatcher.remove(outer)
        assertFalse(dispatcher.hasHandlers)
        assertFalse(dispatcher.dispatchBack())
    }

    @Test
    fun closingANestedModalLeavesTheOuterModalInFront() {
        val dispatcher = HigModalBackDispatcher()
        val calls = mutableListOf<String>()
        val outer = dispatcher.push { calls += "outer" }
        val middle = dispatcher.push { calls += "middle" }
        val inner = dispatcher.push { calls += "inner" }

        dispatcher.remove(inner)
        assertTrue(dispatcher.dispatchBack())
        assertEquals(listOf("middle"), calls)
        dispatcher.remove(middle)
        assertTrue(dispatcher.dispatchBack())
        assertEquals(listOf("middle", "outer"), calls)
        dispatcher.remove(outer)
        assertFalse(dispatcher.hasHandlers)
        // Removing an already-removed token is a safe no-op.
        dispatcher.remove(inner)
        dispatcher.remove(outer)
        assertFalse(dispatcher.hasHandlers)
    }

    @Test
    fun clearAndIdempotentRemovalLeaveNoHandlers() {
        val dispatcher = HigModalBackDispatcher()
        val token = dispatcher.push { error("must not run after clear") }
        dispatcher.clear()
        assertFalse(dispatcher.hasHandlers)
        assertFalse(dispatcher.dispatchBack())
        dispatcher.remove(token)
        assertFalse(dispatcher.hasHandlers)
    }
}
