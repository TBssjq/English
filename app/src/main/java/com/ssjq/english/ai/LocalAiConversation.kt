package com.ssjq.english.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.util.Base64

/**
 * 本地 AI 对话的持久化内容。
 *
 * [messages] 为最近若干条消息，[sessionId] 标识一轮对话，
 * [consumedStartupToken] 记录已经自动发送过的启动问题标识。
 */
data class LocalAiConversation(
    val messages: List<ChatMessage> = emptyList(),
    val sessionId: String = "",
    val consumedStartupToken: Long = 0L,
)

/**
 * 对话存储的纯函数规则：条数上限、启动问题是否还需要发送。
 *
 * 不碰 Android API，便于单元测试固定行为。
 */
object LocalAiConversationPolicy {

    /** 最多保存最近 20 条消息：本地 1.7B 模型上下文有限，存太多既无用也占内存 */
    const val MAX_MESSAGES = 20

    /** 只保留最近 [MAX_MESSAGES] 条，超出丢弃最早的 */
    fun trim(messages: List<ChatMessage>): List<ChatMessage> =
        if (messages.size <= MAX_MESSAGES) messages else messages.takeLast(MAX_MESSAGES)

    /**
     * 启动问题是否还需要自动发送。
     *
     * 只有带标识进入、且该标识尚未消费时才发送；标识为零表示这次进入没有携带启动问题。
     */
    fun shouldAutoSend(initialPrompt: String, startupToken: Long, consumedToken: Long): Boolean =
        initialPrompt.isNotBlank() && startupToken != 0L && startupToken != consumedToken
}

/**
 * 对话内容的文本编解码。
 *
 * 每行一条消息，格式为「角色|Base64 文本」，正文里的换行与竖线不会破坏结构，
 * 解码失败的条目直接跳过，坏数据不会让整轮对话失效。
 */
object LocalAiConversationCodec {

    private const val HEADER = "v1"
    private const val FIELD_SEPARATOR = '|'

    fun encode(messages: List<ChatMessage>): String {
        val builder = StringBuilder(HEADER)
        for (message in LocalAiConversationPolicy.trim(messages)) {
            if (message.text.isBlank()) continue
            val payload = Base64.getEncoder().encodeToString(message.text.toByteArray(Charsets.UTF_8))
            builder.append('\n').append(message.role.name).append(FIELD_SEPARATOR).append(payload)
        }
        return builder.toString()
    }

    fun decode(raw: String?): List<ChatMessage> {
        if (raw.isNullOrBlank()) return emptyList()
        val lines = raw.split('\n')
        if (lines.firstOrNull() != HEADER) return emptyList()
        val messages = ArrayList<ChatMessage>()
        for (line in lines.drop(1)) {
            val separator = line.indexOf(FIELD_SEPARATOR)
            if (separator <= 0) continue
            val role = ChatRole.entries.firstOrNull { it.name == line.substring(0, separator) } ?: continue
            val text = runCatching {
                String(Base64.getDecoder().decode(line.substring(separator + 1)), Charsets.UTF_8)
            }.getOrNull().orEmpty()
            if (text.isBlank()) continue
            messages.add(ChatMessage(role, text))
        }
        return LocalAiConversationPolicy.trim(messages)
    }
}

/**
 * 完整 AI 对话的本地存储。
 *
 * 消息、会话标识、已消费的启动问题标识分开保存：清空对话只清消息，
 * 会话标识和消费记录保留，重新进入页面不会被同一句启动问题刷屏。
 */
object LocalAiConversationStore {

    private const val PREF_NAME = "local_ai_conversation"
    private const val KEY_MESSAGES = "messages"
    private const val KEY_SESSION_ID = "session_id"
    private const val KEY_CONSUMED_TOKEN = "consumed_startup_token"

    private fun preferences(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): LocalAiConversation {
        val prefs = preferences(context)
        val sessionId = prefs.getString(KEY_SESSION_ID, "").orEmpty().ifBlank {
            val created = newSessionId()
            prefs.edit { putString(KEY_SESSION_ID, created) }
            created
        }
        return LocalAiConversation(
            messages = LocalAiConversationCodec.decode(prefs.getString(KEY_MESSAGES, "")),
            sessionId = sessionId,
            consumedStartupToken = prefs.getLong(KEY_CONSUMED_TOKEN, 0L),
        )
    }

    fun saveMessages(context: Context, messages: List<ChatMessage>) {
        preferences(context).edit {
            putString(KEY_MESSAGES, LocalAiConversationCodec.encode(messages))
        }
    }

    fun markStartupConsumed(context: Context, startupToken: Long) {
        preferences(context).edit { putLong(KEY_CONSUMED_TOKEN, startupToken) }
    }

    /** 开始新一轮对话：换一个会话标识，消息与消费记录由调用方随后重置 */
    fun startNewSession(context: Context): String {
        val created = newSessionId()
        preferences(context).edit {
            putString(KEY_SESSION_ID, created)
            putString(KEY_MESSAGES, "")
            putLong(KEY_CONSUMED_TOKEN, 0L)
        }
        return created
    }

    private fun newSessionId(): String =
        "session-" + System.currentTimeMillis().toString(36) + "-" +
            (System.nanoTime() % 100_000L).toString(36)
}
