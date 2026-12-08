package com.greybox.projectmesh.user

import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class UserRepositoryTest {
    private val connectedUsers = MutableStateFlow(emptyList<UserEntity>())
    private val dao: UserDao = mockk { every { observeConnectedUsers() } returns connectedUsers }
    private val repository = UserRepository(dao)

    @Test
    fun `connected user names are keyed by address and skip users without one`() =
        runTest {
            connectedUsers.value =
                listOf(
                    UserEntity(uuid = "1", name = "Pixel", address = "192.168.0.5"),
                    UserEntity(uuid = "2", name = "Galaxy", address = "192.168.0.6"),
                    UserEntity(uuid = "3", name = "Offline", address = null),
                )

            assertEquals(
                mapOf("192.168.0.5" to "Pixel", "192.168.0.6" to "Galaxy"),
                repository.connectedUserNames().first(),
            )
        }

    @Test
    fun `connected user names update when the users table changes`() =
        runTest {
            val names = repository.connectedUserNames()
            assertEquals(emptyMap<String, String>(), names.first())

            connectedUsers.value = listOf(UserEntity(uuid = "1", name = "Pixel", address = "192.168.0.5"))

            assertEquals(mapOf("192.168.0.5" to "Pixel"), names.first())
        }
}
