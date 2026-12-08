package com.greybox.projectmesh.server

import android.content.ContentResolver
import android.net.Uri
import com.greybox.projectmesh.extension.UriNameAndSize
import com.greybox.projectmesh.extension.getUriNameAndSize
import com.greybox.projectmesh.user.UserRepository
import com.greybox.projectmesh.util.NotificationHelper
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.kodein.di.DI
import java.net.InetAddress
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class AppServerFileOfferTest {
    @get:Rule
    val receiveDir = TemporaryFolder()

    // Every request the server under test sends as a client.
    private val sent = LinkedBlockingQueue<Request>()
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
                httpClient =
                    OkHttpClient
                        .Builder()
                        .addInterceptor { chain ->
                            sent.put(chain.request())
                            chain.proceed(chain.request())
                        }.build(),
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

    @Test
    fun `an offer goes out with an empty body`() {
        mockkStatic("com.greybox.projectmesh.extension.ContentResolverExtensionKt")
        every { any<ContentResolver>().getUriNameAndSize(any()) } returns UriNameAndSize("a.txt", 1)

        server.addOutgoingTransfer(mockk<Uri>(), InetAddress.getLoopbackAddress(), requestSentTime = 1, toPort = server.localPort)

        val offer = sent.poll(5, TimeUnit.SECONDS)
        assertNotNull(offer)
        assertEquals(0L, offer!!.body?.contentLength())
    }

    @Test
    fun `an offer whose file name is not a plain name is rejected and not listed`() {
        val client = OkHttpClient()
        for (name in listOf("..%2F..%2Fdatabases%2Fmesh", "..", "dir%2Ffile.txt", "dir%5Cfile.txt", "%20")) {
            val offer =
                Request
                    .Builder()
                    .url("http://127.0.0.1:${server.localPort}/send?id=1&filename=$name&size=1&from=127.0.0.1")
                    .post(ByteArray(0).toRequestBody())
                    .build()

            client.newCall(offer).execute().use { assertEquals(name, 400, it.code) }
        }
        assertEquals(emptyList<AppServer.IncomingTransferInfo>(), server.incomingTransfers.value)
    }
}
