package com.ssjq.english.ai.embed

import android.content.Context
import androidx.core.content.edit
import com.google.gson.Gson

/**
 * 提示缓存的内存容器。
 *
 * 单独拆出来是为了能脱离 Android 做单元测试：键冲突覆盖、超量淘汰、快照顺序都能固定下来。
 * 所有方法都在调用方加锁后使用，本类自身不处理线程安全。
 */
class EmbeddedTipBook(initial: List<EmbeddedTipEntry> = emptyList()) {

    private val entries = LinkedHashMap<String, EmbeddedTipEntry>()

    init {
        EmbeddedTipPolicy.prune(initial).forEach { entries[it.key] = it }
    }

    fun get(key: String): EmbeddedTipEntry? = entries[key]

    /** 写入一条并立即按上限淘汰，返回淘汰后的快照 */
    fun put(entry: EmbeddedTipEntry): List<EmbeddedTipEntry> {
        entries[entry.key] = entry
        val kept = EmbeddedTipPolicy.prune(entries.values.toList())
        if (kept.size != entries.size) {
            entries.clear()
            kept.forEach { entries[it.key] = it }
        }
        return snapshot()
    }

    fun clear() {
        entries.clear()
    }

    val size: Int
        get() = entries.size

    /** 按插入顺序快照，序列化后写盘 */
    fun snapshot(): List<EmbeddedTipEntry> = entries.values.toList()
}

/**
 * 提示缓存的持久化。
 *
 * 存 SharedPreferences 而不是数据库：条目都是短句，读取发生在组合阶段，
 * 需要一个进程内只读一次、之后全内存命中的路径。
 */
object EmbeddedTipCache {

    private const val PREF_NAME = "embedded_ai_tips"
    private const val KEY_ENTRIES = "entries"

    private val gson = Gson()
    private val lock = Any()

    @Volatile
    private var book: EmbeddedTipBook? = null

    /** 读一条缓存，未命中返回 null */
    fun read(context: Context, key: String): EmbeddedTipEntry? = synchronized(lock) {
        load(context).get(key)
    }

    /** 写一条缓存；空白内容不写，避免把失败结果固化下来 */
    fun write(context: Context, entry: EmbeddedTipEntry) {
        if (!EmbeddedTipPolicy.isUsable(entry.text)) return
        synchronized(lock) {
            val current = load(context)
            val snapshot = current.put(entry)
            persist(context, snapshot)
        }
    }

    /** 清空全部缓存，切换模型或重置设置时使用 */
    fun clear(context: Context) {
        synchronized(lock) {
            val current = load(context)
            current.clear()
            persist(context, current.snapshot())
        }
    }

    private fun load(context: Context): EmbeddedTipBook {
        book?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ENTRIES, null)
        val restored = if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { gson.fromJson(raw, Array<EmbeddedTipEntry>::class.java)?.toList() }
                .getOrNull()
                .orEmpty()
        }
        val created = EmbeddedTipBook(restored)
        book = created
        return created
    }

    private fun persist(context: Context, entries: List<EmbeddedTipEntry>) {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val payload = gson.toJson(entries.toTypedArray())
        // 缓存只是加速手段，写盘失败不能影响学习流程
        runCatching { prefs.edit { putString(KEY_ENTRIES, payload) } }
    }
}
