package com.greybox.projectmesh.messaging.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.greybox.projectmesh.messaging.data.entities.Message
import com.greybox.projectmesh.messaging.ui.models.ChatScreenModel
import com.greybox.projectmesh.ui.theme.AppTheme
import com.greybox.projectmesh.ui.theme.ProjectMeshTheme
import org.junit.Rule
import org.junit.Test

/**
 * Every row is sent by "Me". Any other sender makes the list look the peer up through
 * `GlobalApp.GlobalUserRepo`, which this test should not depend on. That leaves
 * "an incoming message while reading history does not move the list" to the
 * on-device checks.
 */
class ChatAutoScrollTest {
    @get:Rule
    val rule = createComposeRule()

    private fun messages(count: Int) =
        (1..count).map { n ->
            Message(n, n.toLong(), "Message $n", "Me", "test-chat")
        }

    @Test
    fun openingAChat_showsTheNewestMessage() {
        rule.setContent {
            ProjectMeshTheme(appTheme = AppTheme.LIGHT) {
                DisplayAllMessages(ChatScreenModel(allChatMessages = messages(40)), onClickButton = {})
            }
        }

        rule.onNodeWithText("Message 40").assertIsDisplayed()
    }

    @Test
    fun sendingAMessage_scrollsToIt() {
        val state = mutableStateOf(ChatScreenModel(allChatMessages = messages(40)))
        rule.setContent {
            ProjectMeshTheme(appTheme = AppTheme.LIGHT) {
                DisplayAllMessages(state.value, onClickButton = {})
            }
        }

        rule.runOnIdle { state.value = state.value.copy(allChatMessages = messages(41)) }

        rule.onNodeWithText("Message 41").assertIsDisplayed()
    }

    // The keyboard opening is this: the same list given less height.
    @Test
    fun shrinkingTheList_keepsTheNewestMessageVisible() {
        val height = mutableStateOf(400.dp)
        rule.setContent {
            ProjectMeshTheme(appTheme = AppTheme.LIGHT) {
                Box(Modifier.height(height.value)) {
                    DisplayAllMessages(ChatScreenModel(allChatMessages = messages(40)), onClickButton = {})
                }
            }
        }
        rule.onNodeWithText("Message 40").assertIsDisplayed()

        rule.runOnIdle { height.value = 200.dp }

        rule.onNodeWithText("Message 40").assertIsDisplayed()
    }

    @Test
    fun shrinkingTheList_whileReadingHistory_jumpsToTheNewestMessage() {
        val height = mutableStateOf(400.dp)
        rule.setContent {
            ProjectMeshTheme(appTheme = AppTheme.LIGHT) {
                Box(Modifier.height(height.value)) {
                    DisplayAllMessages(ChatScreenModel(allChatMessages = messages(40)), onClickButton = {})
                }
            }
        }
        rule.onNode(hasScrollAction()).performScrollToIndex(0)
        rule.onNodeWithText("Message 1").assertIsDisplayed()

        rule.runOnIdle { height.value = 200.dp }

        rule.onNodeWithText("Message 40").assertIsDisplayed()
    }
}
