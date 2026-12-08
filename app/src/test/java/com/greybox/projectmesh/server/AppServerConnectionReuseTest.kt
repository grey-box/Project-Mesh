package com.greybox.projectmesh.server

import com.greybox.projectmesh.user.UserRepository
import com.greybox.projectmesh.util.NotificationHelper
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.kodein.di.DI
import java.net.InetAddress

class AppServerConnectionReuseTest {
    @get:Rule
    val receiveDir = TemporaryFolder()

    private lateinit var server: AppServer

    @Before
    fun setUp() {
        mockkObject(NotificationHelper)
        every { NotificationHelper.createNotificationChannel(any()) } just Runs
        every { NotificationHelper.showFileReceivedNotification(any(), any()) } just Runs
        val userRepository = mockk<UserRepository>()
        coEvery { userRepository.getUserByIp(any()) } returns null
        server =
            AppServer(
                appContext = mockk(relaxed = true),
                httpClient = OkHttpClient(),
                mLogger = mockk(relaxed = true),
                name = "test",
                localVirtualAddr = InetAddress.getLoopbackAddress(),
                receiveDir = receiveDir.root,
                json = Json,
                db = mockk(relaxed = true),
                di = DI {},
                userRepository = userRepository,
            )
        server.start()
    }

    @After
    fun tearDown() {
        server.stop()
        unmockkAll()
    }

    // OkHttp reuses one connection per peer, so the chat message announcing a file
    // travels on the connection its offer just used.
    @Test
    fun `the request after a file offer on the same connection is still served`() {
        val client = OkHttpClient()
        val base = "http://127.0.0.1:${server.localPort}"
        val offer =
            Request
                .Builder()
                .url("$base/send?id=1&filename=a.txt&size=1&from=127.0.0.1")
                .post("""{"id":1,"name":"a.txt"}""".toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
        client.newCall(offer).execute().use { assertEquals(200, it.code) }

        client.newCall(Request.Builder().url("$base/ping").build()).execute().use { response ->
            assertEquals(200, response.code)
        }
    }
}
