package com.greybox.projectmesh.messaging.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.URI

class AttachmentNameTest {
    @Test
    fun `a file uri shows its decoded last segment`() {
        assertEquals("my notes.pdf", attachmentName(URI.create("file:///storage/emulated/0/Download/my%20notes.pdf")))
    }

    @Test
    fun `an opaque uri has no name`() {
        assertNull(attachmentName(URI.create("mailto:someone")))
    }

    @Test
    fun `a uri ending in a slash has no name`() {
        assertNull(attachmentName(URI.create("file:///storage/emulated/0/Download/")))
    }

    @Test
    fun `no uri has no name`() {
        assertNull(attachmentName(null))
    }
}
