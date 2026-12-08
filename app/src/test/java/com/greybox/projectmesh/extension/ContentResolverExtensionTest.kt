package com.greybox.projectmesh.extension

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import org.junit.Assert.assertEquals
import org.junit.Test

class ContentResolverExtensionTest {
    private val uri = mockk<Uri> { every { scheme } returns "content" }

    private fun resolverWith(
        nameIndex: Int,
        sizeIndex: Int,
    ): ContentResolver {
        val cursor =
            mockk<Cursor> {
                every { moveToFirst() } returns true
                every { getColumnIndex(OpenableColumns.DISPLAY_NAME) } returns nameIndex
                every { getColumnIndex(OpenableColumns.SIZE) } returns sizeIndex
                every { getString(nameIndex) } returns "photo.jpg"
                every { isNull(sizeIndex) } returns false
                every { getString(sizeIndex) } returns "2048"
                every { close() } just runs
            }
        return mockk { every { query(uri, null, null, null, null) } returns cursor }
    }

    @Test
    fun `a name in the first column is read`() {
        assertEquals(UriNameAndSize("photo.jpg", 2048), resolverWith(nameIndex = 0, sizeIndex = 1).getUriNameAndSize(uri))
    }

    @Test
    fun `a size in the first column is read`() {
        assertEquals(UriNameAndSize("photo.jpg", 2048), resolverWith(nameIndex = 1, sizeIndex = 0).getUriNameAndSize(uri))
    }
}
