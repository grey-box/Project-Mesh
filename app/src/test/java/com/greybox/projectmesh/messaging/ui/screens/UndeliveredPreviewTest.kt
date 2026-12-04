package com.greybox.projectmesh.messaging.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class UndeliveredPreviewTest {
    @Test
    fun `text within the limit is shown whole`() {
        assertEquals("hello", undeliveredPreview("hello", maxCodePoints = 5))
    }

    @Test
    fun `text over the limit is cut and marked with an ellipsis`() {
        assertEquals("hello…", undeliveredPreview("hello world", maxCodePoints = 5))
    }

    @Test
    fun `an emoji at the cut is kept whole`() {
        // Each emoji is two Chars. A Char-based cut at 3 would keep "ab" plus half of 😀.
        assertEquals("ab😀…", undeliveredPreview("ab😀😀", maxCodePoints = 3))
    }
}
