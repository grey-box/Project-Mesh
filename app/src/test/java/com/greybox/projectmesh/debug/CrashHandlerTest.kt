package com.greybox.projectmesh.debug

import android.content.Context
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

class CrashHandlerTest {
    private lateinit var original: Thread.UncaughtExceptionHandler

    @Before
    fun setUp() {
        original = Thread.UncaughtExceptionHandler { _, _ -> }
        Thread.setDefaultUncaughtExceptionHandler(original)
    }

    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(null)
    }

    // MainActivity calls init on every onCreate, so it runs again on each rotation.
    @Test
    fun `a second init keeps the handler the first one installed`() {
        val context = mockk<Context>(relaxed = true)
        CrashHandler.init(context, Any::class.java)
        val installed = Thread.getDefaultUncaughtExceptionHandler()

        CrashHandler.init(context, Any::class.java)

        assertSame(installed, Thread.getDefaultUncaughtExceptionHandler())
    }
}
