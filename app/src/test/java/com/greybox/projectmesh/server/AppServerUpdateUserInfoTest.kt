package com.greybox.projectmesh.server

import com.greybox.projectmesh.user.UserEntity
import com.greybox.projectmesh.user.UserRepository
import com.greybox.projectmesh.util.NotificationHelper
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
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

class AppServerUpdateUserInfoTest {
    @get:Rule
    val receiveDir = TemporaryFolder()

    // Same configuration GlobalApp binds, so the body matches what pushUserInfoTo sends.
    private val json =
        Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
        }
    private val userRepository = mockk<UserRepository>()
    private lateinit var server: AppServer

    @Before
    fun setUp() {
        mockkObject(NotificationHelper)
        every { NotificationHelper.createNotificationChannel(any()) } just Runs
        coEvery { userRepository.insertOrUpdateUser(any(), any(), any()) } just Runs
        server =
            AppServer(
                appContext = mockk(relaxed = true),
                httpClient = OkHttpClient(),
                mLogger = mockk(relaxed = true),
                name = "test",
                localVirtualAddr = InetAddress.getLoopbackAddress(),
                receiveDir = receiveDir.root,
                json = json,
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

    private fun updateUserInfo(body: String) =
        Request
            .Builder()
            .url("http://127.0.0.1:${server.localPort}/updateUserInfo")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

    @Test
    fun `a pushed user record is saved`() {
        val pushed = UserEntity(uuid = "peer-uuid", name = "New name", address = "10.0.0.2", lastSeen = 5)

        OkHttpClient().newCall(updateUserInfo(json.encodeToString(UserEntity.serializer(), pushed))).execute().use {
            assertEquals(200, it.code)
        }

        coVerify(exactly = 1) { userRepository.insertOrUpdateUser("peer-uuid", "New name", "10.0.0.2") }
    }

    // OkHttp keeps the connection open after a push, so the body must be read by its
    // length and not to the end of the stream.
    @Test
    fun `the request after a pushed user record on the same connection is still served`() {
        val client = OkHttpClient()
        val pushed = UserEntity(uuid = "peer-uuid", name = "New name", address = "10.0.0.2")
        client.newCall(updateUserInfo(json.encodeToString(UserEntity.serializer(), pushed))).execute().use {
            assertEquals(200, it.code)
        }

        client.newCall(Request.Builder().url("http://127.0.0.1:${server.localPort}/ping").build()).execute().use {
            assertEquals(200, it.code)
        }
    }

    @Test
    fun `a body that is not a user record is rejected and nothing is saved`() {
        val client = OkHttpClient()
        val notUserRecords =
            listOf(
                """{"bad":"json"}""",
                """{"uuid":"peer-uuid"}""",
                "not json",
                "",
                """{"uuid":"","name":"A"}""",
                """{"uuid":"peer-uuid","name":" "}""",
            )
        for (body in notUserRecords) {
            client.newCall(updateUserInfo(body)).execute().use { assertEquals(body, 400, it.code) }
        }

        coVerify(exactly = 0) { userRepository.insertOrUpdateUser(any(), any(), any()) }
    }
}
