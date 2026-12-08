package com.greybox.projectmesh.messaging.utils

object MessageUtils {
    fun generateChatId(sender: String, receiver: String): String {
        //Create a consistent chat ID for two users
        return listOf(sender, receiver).sorted().joinToString("-")
    }
}