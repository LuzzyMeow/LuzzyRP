package me.rerere.rikkahub.data.files

import android.content.Context
import androidx.core.content.edit
import kotlin.uuid.Uuid

private fun Context.chatDrafts() = getSharedPreferences("chat_text_drafts", Context.MODE_PRIVATE)

internal fun Context.readChatDraft(id: Uuid): String? = chatDrafts().getString(id.toString(), null)

internal fun Context.writeChatDraft(id: Uuid, text: String?) {
    val drafts = chatDrafts()
    val key = id.toString()
    if (drafts.getString(key, null) == text?.takeUnless(String::isBlank)) return
    drafts.edit {
        if (text.isNullOrBlank()) remove(key) else putString(key, text)
    }
}
