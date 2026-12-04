package com.greybox.projectmesh.messaging.ui.models

import com.greybox.projectmesh.messaging.data.entities.Message
import java.net.InetAddress

data class ChatScreenModel(
    val deviceName: String? = null,
    val virtualAddress: InetAddress = InetAddress.getByName("192.168.0.1"),
    val allChatMessages: List<Message> = emptyList(),
    val offlineWarning: String? = null,
    // Texts of messages whose send failed since the last send. Not cleared when the
    // peer comes back online: reconnecting does not deliver them.
    val undelivered: List<String> = emptyList(),
)
