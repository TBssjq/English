package com.ssjq.english.data

import android.content.Context
import androidx.core.content.edit
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object UserManager {

    private const val PREF_NAME = "user_manager"
    private const val KEY_USERNAME = "username"
    private const val KEY_FIRST_LAUNCH = "first_launch"
    private const val KEY_DARK_THEME = "dark_theme"

    /** 深色模式三态持久化键：system / light / dark 字符串，取代旧的布尔键 */
    private const val KEY_DARK_THEME_MODE = "dark_theme_mode"
    private const val DARK_MODE_SYSTEM = "system"
    private const val DARK_MODE_LIGHT = "light"
    private const val DARK_MODE_DARK = "dark"
    private const val KEY_GLASS_EFFECT = "glass_effect"
    private const val KEY_LAST_STUDY_DB = "last_study_db"
    private const val KEY_CURRENT_BOOK = "current_book"
    private const val KEY_ANNOUNCEMENT_SEEN = "announcement_seen_key"

    private const val KEY_QUIZ_RECORDS = "quiz_records"
    private const val KEY_QUIZ_PROGRESS = "quiz_progress"
    private const val KEY_LAST_VERSION_CODE = "last_version_code"
    private const val KEY_DAILY_GOAL = "daily_goal"

    /** 每日学习目标可选项（单词数） */
    val DAILY_GOAL_OPTIONS = listOf(10, 20, 30, 50, 100)

    const val DEFAULT_DAILY_GOAL = 20

    @Volatile
    private var appContext: Context? = null
    private val _darkThemeFlow = MutableStateFlow<Boolean?>(null)
    val darkThemeFlow: StateFlow<Boolean?> = _darkThemeFlow.asStateFlow()
    private val _glassEffectFlow = MutableStateFlow(true)
    val glassEffectFlow: StateFlow<Boolean> = _glassEffectFlow.asStateFlow()

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
        _darkThemeFlow.value = darkThemeMode()
        _glassEffectFlow.value = glassEffectEnabled()
    }

    /**
     * 惰性取 SharedPreferences。
     * 旧实现用 `lateinit var prefs`，init 之前调用任一方法都会抛
     * UninitializedPropertyAccessException 直接崩溃。
     */
    private val prefs: SharedPreferences
        get() = appContext?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            ?: error("UserManager 未初始化，请先调用 init(context)")

    fun isFirstLaunch(): Boolean {
        return prefs.getBoolean(KEY_FIRST_LAUNCH, true)
    }

    fun markLaunched() {
        prefs.edit { putBoolean(KEY_FIRST_LAUNCH, false) }
    }

    /**
     * 上一次已经展示过的公告标识（[com.ssjq.english.data.NoticeData.seenKey]）。
     * 用标识而不是布尔值：作者换一条公告后，老用户仍然会看到新公告。
     */
    fun announcementSeenKey(): String? = prefs.getString(KEY_ANNOUNCEMENT_SEEN, null)

    fun setAnnouncementSeenKey(key: String) {
        prefs.edit { putString(KEY_ANNOUNCEMENT_SEEN, key) }
    }

    fun getUsername(): String? {
        return prefs.getString(KEY_USERNAME, null)
    }

    fun setUsername(username: String) {
        prefs.edit { putString(KEY_USERNAME, username.trim()) }
    }

    fun hasUsername(): Boolean {
        return getUsername()?.isNotBlank() == true
    }

    fun isRegistered(): Boolean {
        return !isFirstLaunch() && hasUsername()
    }

    /**
     * 暗色主题偏好（三态持久化）：
     * - null：跟随系统实时值
     * - true：强制暗色
     * - false：强制亮色
     *
     * 旧实现用「布尔键是否存在」表达三态，键名与值都是布尔，设备上就只剩一个
     * dark_theme=true/false 的开关：既无法把「跟随系统」与「浅色」区分开，
     * 整行点击也只会在深浅之间来回跳，永远回不到跟随系统。
     * 现在显式存 system / light / dark 字符串，旧布尔键仍兼容读取（升级用户不丢偏好）。
     */
    fun darkThemeMode(): Boolean? {
        val mode = prefs.getString(KEY_DARK_THEME_MODE, null)
        if (mode != null) {
            return when (mode) {
                DARK_MODE_DARK -> true
                DARK_MODE_LIGHT -> false
                else -> null
            }
        }
        // 兼容旧版本：布尔键存在即视为用户显式选择过
        if (!prefs.contains(KEY_DARK_THEME)) return null
        return prefs.getBoolean(KEY_DARK_THEME, false)
    }

    fun setDarkThemeMode(enabled: Boolean?) {
        prefs.edit {
            putString(
                KEY_DARK_THEME_MODE,
                when (enabled) {
                    true -> DARK_MODE_DARK
                    false -> DARK_MODE_LIGHT
                    null -> DARK_MODE_SYSTEM
                },
            )
            // 迁移完成后清掉旧布尔键，避免两套状态长期并存互相覆盖
            remove(KEY_DARK_THEME)
        }
        _darkThemeFlow.value = enabled
    }

    /**
     * 玻璃特效开关。关闭后不再启用折射、饱和度增强与色散，只保留较弱模糊，
     * 供低端设备或用户主动省电时使用。默认开启。
     */
    fun glassEffectEnabled(): Boolean = prefs.getBoolean(KEY_GLASS_EFFECT, true)

    fun setGlassEffectEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_GLASS_EFFECT, enabled) }
        _glassEffectFlow.value = enabled
    }

    /** 当前版本是否已做过升级处理（只读判断，不落标记） */
    fun isVersionChecked(versionCode: Long): Boolean =
        prefs.getLong(KEY_LAST_VERSION_CODE, 0L) == versionCode

    /**
     * 记录当前运行的版本号，返回 true 表示这是升级后的第一次启动。
     * 调用方据此刷新由 assets 派生、但不受版本约束的缓存。
     */
    fun markVersionChecked(versionCode: Long): Boolean {
        val last = prefs.getLong(KEY_LAST_VERSION_CODE, 0L)
        if (last == versionCode) return false
        prefs.edit { putLong(KEY_LAST_VERSION_CODE, versionCode) }
        return true
    }

    /** 每日学习目标（单词数），默认 20 */
    fun getDailyGoal(): Int {
        val goal = prefs.getInt(KEY_DAILY_GOAL, DEFAULT_DAILY_GOAL)
        return if (goal > 0) goal else DEFAULT_DAILY_GOAL
    }

    fun setDailyGoal(goal: Int) {
        require(goal > 0) { "每日目标必须大于 0" }
        prefs.edit { putInt(KEY_DAILY_GOAL, goal) }
    }

    /** 旧键：早期版本用 lastStudyDb 记录学习词库，新版本以 currentBook 为准 */
    fun getLastStudyDb(): String? = prefs.getString(KEY_LAST_STUDY_DB, null)
        ?.removeSuffix(".db")

    fun setLastStudyDb(dbName: String) {
        val name = dbName.removeSuffix(".db")
        prefs.edit { putString(KEY_LAST_STUDY_DB, name) }
    }

    /**
     * 当前选定的学习词库。老版本只写过 lastStudyDb，升级后读取时兼容一次。
     * 返回 null 表示用户尚未选择词库。
     */
    fun getCurrentBook(): String? =
        prefs.getString(KEY_CURRENT_BOOK, null)?.removeSuffix(".db")
            ?: getLastStudyDb()

    fun setCurrentBook(dbName: String) {
        val name = dbName.removeSuffix(".db")
        prefs.edit {
            putString(KEY_CURRENT_BOOK, name)
            putString(KEY_LAST_STUDY_DB, name)
        }
    }

    fun clearCurrentBook() {
        prefs.edit {
            remove(KEY_CURRENT_BOOK)
            remove(KEY_LAST_STUDY_DB)
        }
    }

    /** 解析刷题记录数组；损坏内容按空数组处理 */
    private fun parseQuizRecords(): org.json.JSONArray {
        val raw = prefs.getString(KEY_QUIZ_RECORDS, null) ?: return org.json.JSONArray()
        return runCatching { org.json.JSONArray(raw) }.getOrDefault(org.json.JSONArray())
    }

    /**
     * 保存刷题记录
     * @param record JSON 格式的记录字符串
     */
    @Synchronized
    fun saveQuizRecord(record: String) {
        val records = parseQuizRecords()
        val obj = org.json.JSONObject(record)
        records.put(obj)

        // 只保留最近 100 条记录
        val trimmed = org.json.JSONArray()
        val from = (records.length() - 100).coerceAtLeast(0)
        for (i in from until records.length()) {
            trimmed.put(records.get(i))
        }
        prefs.edit { putString(KEY_QUIZ_RECORDS, trimmed.toString()) }
    }

    /** 读取全部刷题记录（JSON 数组字符串），无记录或损坏时返回 "[]" */
    fun getQuizRecords(): String = parseQuizRecords().toString()

    /** 保存测验断点；同参数下次进入时用它重建同一套题并回到原题号 */
    fun saveQuizProgress(json: String) {
        prefs.edit { putString(KEY_QUIZ_PROGRESS, json) }
    }

    fun getQuizProgress(): String? = prefs.getString(KEY_QUIZ_PROGRESS, null)

    fun clearQuizProgress() {
        prefs.edit { remove(KEY_QUIZ_PROGRESS) }
    }

    /** 最近一次测验记录，用于结果页回顾与对比 */
    fun getLastQuizRecord(): QuizRecordSummary? {
        val arr = parseQuizRecords()
        if (arr.length() == 0) return null
        val o = arr.optJSONObject(arr.length() - 1) ?: return null
        return QuizRecordSummary(
            timestamp = o.optLong("timestamp", 0L),
            accuracy = o.optInt("accuracy", 0),
            total = o.optInt("totalQuestions", 0),
            correct = o.optInt("correctCount", 0),
        )
    }
}

/** 测验记录摘要，避免界面层直接解析 JSON */
data class QuizRecordSummary(
    val timestamp: Long,
    val accuracy: Int,
    val total: Int,
    val correct: Int,
)

/**
 * 深色模式三态的纯逻辑：跟随系统 → 深色 → 浅色 → 跟随系统。
 *
 * 旧实现整行点击写的是 `setDarkThemeMode(mode != true)`，值域只有 true/false，
 * 循环退化成 跟随系统 → 深色 → 浅色 → 深色 ……，一旦离开「跟随系统」就再也回不去。
 * 抽成纯函数既保证三态闭环，也能在 JVM 单测里直接验证。
 */
object ThemePreference {

    /** 三态循环的下一态 */
    fun next(current: Boolean?): Boolean? = when (current) {
        null -> true
        true -> false
        false -> null
    }

    /** 设置页展示用的文案 */
    fun label(current: Boolean?): String = when (current) {
        true -> "深色"
        false -> "浅色"
        null -> "跟随系统"
    }
}
