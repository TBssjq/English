package com.ssjq.english.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * 本地 AI 助手的对话设置。
 *
 * [contextMessageLimit] 是每次发给引擎的历史消息条数上限。
 * [systemPrompt] 为空表示不附带系统提示。
 */
data class LocalAiSettings(
    val contextMessageLimit: Int = DEFAULT_CONTEXT_LIMIT,
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val startupTipEnabled: Boolean = true,
    val startupPrompt: String = DEFAULT_STARTUP_PROMPT,
    /**
     * 是否让模型先输出思考过程。
     *
     * 默认关闭：Qwen3-1.7B 在手机上思考一轮要十几秒，且思考内容会占用
     * [NativeSamplingConfig.maxTokens]，长回答容易被截断。开启后思考内容会
     * 独立成可折叠区块，正文仍然是干净的答案。
     */
    val thinkingEnabled: Boolean = false,
    /**
     * 是否在背单词流程里嵌入 AI 提示（首页每日一句、单词详情提示、测验答错辨析）。
     *
     * 关闭后这些区块与入口整体隐藏，界面上不再出现任何模型生成的文案，
     * 只保留原本的静态提示，学习流程回到纯本地状态。
     */
    val embeddedTipsEnabled: Boolean = true,
    /**
     * 答错后是否给出一句话辨析。
     *
     * 单独一个开关：有人只想在单词详情看助记，不想在判题后被多一句话打断。
     * 总开关关闭时这个开关不起作用。
     */
    val wrongAnswerTipEnabled: Boolean = true,
) {
    companion object {
        const val MIN_CONTEXT_LIMIT = 2
        const val MAX_CONTEXT_LIMIT = 20
        const val DEFAULT_CONTEXT_LIMIT = 8
        const val MAX_PROMPT_LENGTH = 2000
        const val DEFAULT_SYSTEM_PROMPT = "你是一名英语学习助手，回答简洁准确。"
        const val DEFAULT_STARTUP_PROMPT = ""

        /** 把条数限制收敛到可选范围，越界值不会写进偏好存储 */
        fun normalizeContextLimit(value: Int): Int =
            value.coerceIn(MIN_CONTEXT_LIMIT, MAX_CONTEXT_LIMIT)

        /** 长提示截断到上限，避免整段散文被塞进本地模型 */
        fun normalizeSystemPrompt(value: String): String =
            if (value.length <= MAX_PROMPT_LENGTH) value else value.substring(0, MAX_PROMPT_LENGTH)

        fun normalizeStartupPrompt(value: String): String =
            if (value.length <= MAX_PROMPT_LENGTH) value else value.substring(0, MAX_PROMPT_LENGTH)
    }
}

/**
 * 本地 AI 设置的持久化，沿用项目的 SharedPreferences 方式（独立的偏好文件名，
 * 与背单词数据分开，清理学习记录时不会带走模型设置）。
 */
object LocalAiPreferences {

    private const val PREF_NAME = "local_ai_settings"
    private const val KEY_CONTEXT_LIMIT = "context_message_limit"
    private const val KEY_SYSTEM_PROMPT = "system_prompt"
    private const val KEY_STARTUP_TIP_ENABLED = "startup_tip_enabled"
    private const val KEY_STARTUP_PROMPT = "startup_prompt"
    private const val KEY_MODEL_SOURCE = "model_download_source"
    private const val KEY_MODEL_PROMPT_SHOWN = "model_prompt_shown"
    private const val KEY_THINKING_ENABLED = "thinking_enabled"
    private const val KEY_BALL_X = "assistant_ball_x"
    private const val KEY_BALL_Y = "assistant_ball_y"
    private const val KEY_EMBEDDED_TIPS_ENABLED = "embedded_tips_enabled"
    private const val KEY_WRONG_ANSWER_TIP_ENABLED = "wrong_answer_tip_enabled"

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    private val prefs: SharedPreferences
        get() = appContext?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            ?: error("LocalAiPreferences 未初始化，请先调用 init(context)")

    fun load(): LocalAiSettings {
        val limit = prefs.getInt(KEY_CONTEXT_LIMIT, LocalAiSettings.DEFAULT_CONTEXT_LIMIT)
        val prompt = prefs.getString(KEY_SYSTEM_PROMPT, null)
        return LocalAiSettings(
            contextMessageLimit = LocalAiSettings.normalizeContextLimit(limit),
            systemPrompt = LocalAiSettings.normalizeSystemPrompt(
                prompt ?: LocalAiSettings.DEFAULT_SYSTEM_PROMPT,
            ),
            startupTipEnabled = prefs.getBoolean(KEY_STARTUP_TIP_ENABLED, true),
            startupPrompt = LocalAiSettings.normalizeStartupPrompt(
                prefs.getString(KEY_STARTUP_PROMPT, null)
                    ?: LocalAiSettings.DEFAULT_STARTUP_PROMPT,
            ),
            thinkingEnabled = prefs.getBoolean(KEY_THINKING_ENABLED, false),
            embeddedTipsEnabled = prefs.getBoolean(KEY_EMBEDDED_TIPS_ENABLED, true),
            wrongAnswerTipEnabled = prefs.getBoolean(KEY_WRONG_ANSWER_TIP_ENABLED, true),
        )
    }

    fun save(settings: LocalAiSettings) {
        val limit = LocalAiSettings.normalizeContextLimit(settings.contextMessageLimit)
        val prompt = LocalAiSettings.normalizeSystemPrompt(settings.systemPrompt)
        val startupPrompt = LocalAiSettings.normalizeStartupPrompt(settings.startupPrompt)
        prefs.edit {
            putInt(KEY_CONTEXT_LIMIT, limit)
            putString(KEY_SYSTEM_PROMPT, prompt)
            putBoolean(KEY_STARTUP_TIP_ENABLED, settings.startupTipEnabled)
            putString(KEY_STARTUP_PROMPT, startupPrompt)
            putBoolean(KEY_THINKING_ENABLED, settings.thinkingEnabled)
            putBoolean(KEY_EMBEDDED_TIPS_ENABLED, settings.embeddedTipsEnabled)
            putBoolean(KEY_WRONG_ANSWER_TIP_ENABLED, settings.wrongAnswerTipEnabled)
        }
    }

    fun isStartupTipEnabled(): Boolean = prefs.getBoolean(KEY_STARTUP_TIP_ENABLED, true)

    /** 嵌入式 AI 提示总开关：关闭后首页每日一句、单词提示、答错辨析都不出现 */
    fun isEmbeddedTipsEnabled(): Boolean = prefs.getBoolean(KEY_EMBEDDED_TIPS_ENABLED, true)

    fun setEmbeddedTipsEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_EMBEDDED_TIPS_ENABLED, enabled) }
    }

    /** 答错辨析开关，受总开关约束 */
    fun isWrongAnswerTipEnabled(): Boolean = prefs.getBoolean(KEY_WRONG_ANSWER_TIP_ENABLED, true)

    fun setWrongAnswerTipEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_WRONG_ANSWER_TIP_ENABLED, enabled) }
    }

    /** 推理时是否输出思考过程，引擎每轮生成前读取，改设置立刻生效 */
    fun isThinkingEnabled(): Boolean = prefs.getBoolean(KEY_THINKING_ENABLED, false)

    /**
     * 首页悬浮球位置，坐标是相对可用区域的比例（0..1）。
     *
     * 存比例而不是像素，换分辨率或旋转屏幕后小球不会跑到屏幕外。
     * 返回 null 表示用户还没拖动过，此时使用默认位置。
     */
    fun loadAssistantBallPosition(): Pair<Float, Float>? {
        if (!prefs.contains(KEY_BALL_X) || !prefs.contains(KEY_BALL_Y)) return null
        return prefs.getFloat(KEY_BALL_X, 1f) to prefs.getFloat(KEY_BALL_Y, 1f)
    }

    fun saveAssistantBallPosition(x: Float, y: Float) {
        prefs.edit {
            putFloat(KEY_BALL_X, x.coerceIn(0f, 1f))
            putFloat(KEY_BALL_Y, y.coerceIn(0f, 1f))
        }
    }

    fun startupTipPrompt(): String = LocalAiSettings.normalizeStartupPrompt(
        prefs.getString(KEY_STARTUP_PROMPT, null)
            ?: LocalAiSettings.DEFAULT_STARTUP_PROMPT,
    )

    /**
     * 读用户配置的模型下载源，未配置时返回空串（表示使用 [ModelSource.DEFAULT_URL]）。
     *
     * 写入前都经过 [ModelSource.normalize] 校验，这里遇到非法历史值直接抛出，
     * 让问题暴露在配置环节，不会悄悄替换成默认源。
     */
    fun loadModelSource(): String =
        ModelSource.normalize(prefs.getString(KEY_MODEL_SOURCE, null).orEmpty())

    /** 保存模型下载源，返回规整后的地址；空串表示恢复默认源 */
    fun saveModelSource(url: String): String {
        val normalized = ModelSource.normalize(url)
        prefs.edit {
            if (normalized.isEmpty()) remove(KEY_MODEL_SOURCE) else putString(KEY_MODEL_SOURCE, normalized)
        }
        return normalized
    }

    /**
     * 首启下载提示是否已经显示过。
     *
     * 只在第一次启动缺少权重时主动提醒，之后由本地 AI 助手页面提供下载入口，
     * 避免每次冷启动都弹窗催促。
     */
    fun isModelPromptShown(): Boolean = prefs.getBoolean(KEY_MODEL_PROMPT_SHOWN, false)

    fun markModelPromptShown() {
        prefs.edit { putBoolean(KEY_MODEL_PROMPT_SHOWN, true) }
    }
}
