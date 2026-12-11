package com.ssjq.english.ui.nav

/**
 * Navigation 3 类型安全路由。
 * 每个路由是一个对象/数据类，直接作为 back stack 中的 key。
 */

/** 首页 / 仪表盘：选择词库与快速入口 */
object Home

/** 词汇列表页：某词库的单词列表，按 List 分组 */
data class WordListRoute(val dbName: String)

/** 单词详情 / 学习卡片页 */
data class WordDetailRoute(val dbName: String, val wordId: String)

/** 背诵会话页：默认遍历整本词库；reviewQueue 非空时只复习指定到期单词 */
data class WordStudyRoute(
    val dbName: String,
    val startWordId: String? = null,
    val reviewQueue: List<String> = emptyList(),
)

/** 快速测验页：mode=null 时 7 种模式随机切换；非 null 时固定该模式 */
data class QuizRoute(
    val dbName: String,
    val count: Int = 20,
    val mode: String? = null,
    val sourceWords: List<com.ssjq.english.data.WordDetail> = emptyList(),
    /** 疯狂刷题的题源标识，用于退出后按同一批词恢复进度 */
    val sourceKey: String? = null,
    /** 随机模式下允许出现的题型 label（空 = 全部题型），疯狂刷题选题型后带入 */
    val allowedModes: List<String> = emptyList(),
)

/** 搜索页 */
data class SearchRoute(
    val dbName: String,
    /** 进入搜索页时预填并自动执行的关键词，供词卡查词入口使用 */
    val initialQuery: String = "",
)

/** 用户词单类型：错题本 / 收藏夹 */
enum class LibraryType { WRONG, FAVORITE }

/**
 * 用户词单页：错题本 / 收藏夹。
 * showAll 为真时进入后直接展示全部词库的条目 —— 跨词库测验的错题分散在各库，
 * 只看当前词库会让人以为没有记录。
 */
data class LibraryRoute(
    val dbName: String,
    val type: LibraryType,
    val showAll: Boolean = false,
)

/** 疯狂刷题题源类型 */
enum class CrazyQuizSource { WRONG, FAVORITE, LIBRARY }

/** 疯狂刷题路由：题源与词库由页面内部选择 */
object CrazyQuizRoute

/**
 * 本地 AI 助手页：模型下载管理与离线对话。
 *
 * [startupToken] 用来区分「首页提示词自动带入」的不同次跳转：同一个提示词再次从首页进入时
 * 需要重新自动发送，同一 token 只自动发送一次，避免页面重建后重复追加。
 */
data class LocalAiRoute(
    val initialPrompt: String = "",
    val startupToken: Long = 0L,
)

/** 每日打卡页：学习统计 / 连续天数 / 贡献热力图（即「成就」页） */
object CheckInRoute

/** 关于我页面 */
object AboutRoute

/**
 * 底部导航栏的三个顶层页签。
 * 二级页面（词库列表、单词详情等）不属于顶层，进入后底栏会隐藏。
 */
enum class MainTab {
    /** 学习：词库与学习入口 */
    STUDY,

    /** 成就：打卡统计、连续天数、成就 */
    ACHIEVEMENT,

    /** 关于作者 */
    ABOUT,
}

/**
 * 路由与字符串互转，用于 Activity 被系统回收后恢复返回栈。
 *
 * 之前 `backStack` 只在 `remember` 里，按 HOME 切后台被系统回收进程后重建，
 * 返回栈直接回到 Home，正在背诵的单词卡就丢了（实测 HOME 30 秒后返回落在首页）。
 * 这里把可复原的路由编码成稳定字符串存进 SavedState。
 *
 * `QuizRoute` 携带完整词条列表（sourceWords），无法安全序列化；
 * 重建时跳过它回到上一级页面，由用户重新发起测验。
 */
object RouteCodec {

    private fun enc(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")

    private fun dec(value: String): String = java.net.URLDecoder.decode(value, "UTF-8")

    fun encode(route: Any): String? = when (route) {
        is Home -> "home"
        is WordListRoute -> "wordlist|${enc(route.dbName)}"
        is WordDetailRoute -> "worddetail|${enc(route.dbName)}|${enc(route.wordId)}"
        is WordStudyRoute -> buildString {
            append("wordstudy|").append(enc(route.dbName))
            append('|').append(enc(route.startWordId ?: ""))
            append('|').append(route.reviewQueue.joinToString(",") { enc(it) })
        }
        is SearchRoute -> "search|${enc(route.dbName)}|${enc(route.initialQuery)}"
        is LibraryRoute -> "library|${enc(route.dbName)}|${route.type.name}|${if (route.showAll) 1 else 0}"
        is CrazyQuizRoute -> "crazy"
        is LocalAiRoute -> "localai|${route.startupToken}|${enc(route.initialPrompt)}"
        is CheckInRoute -> "checkin"
        is AboutRoute -> "about"
        else -> null
    }

    fun decode(encoded: String): Any? {
        val parts = encoded.split('|')
        return when (parts.firstOrNull()) {
            "home" -> Home
            "wordlist" -> parts.getOrNull(1)?.let { WordListRoute(dec(it)) }
            "worddetail" -> {
                val db = parts.getOrNull(1)
                val wordId = parts.getOrNull(2)
                if (db != null && wordId != null) WordDetailRoute(dec(db), dec(wordId)) else null
            }
            "wordstudy" -> {
                val db = parts.getOrNull(1) ?: return null
                val start = parts.getOrNull(2)?.takeIf { it.isNotEmpty() }?.let { dec(it) }
                val queue = parts.getOrNull(3)
                    ?.takeIf { it.isNotEmpty() }
                    ?.split(',')
                    ?.filter { it.isNotEmpty() }
                    ?.map { dec(it) }
                    ?: emptyList()
                WordStudyRoute(dec(db), start, queue)
            }
            "search" -> parts.getOrNull(1)?.let {
                SearchRoute(dec(it), parts.getOrNull(2)?.let { q -> dec(q) } ?: "")
            }
            "library" -> {
                val db = parts.getOrNull(1)
                val type = parts.getOrNull(2)?.let { runCatching { LibraryType.valueOf(it) }.getOrNull() }
                if (db != null && type != null) {
                    LibraryRoute(dec(db), type, parts.getOrNull(3) == "1")
                } else {
                    null
                }
            }
            "crazy" -> CrazyQuizRoute
            "localai" -> {
                // 兼容旧编码：旧版只有「localai|提示词」两段，没有 token
                val token = parts.getOrNull(1)?.toLongOrNull()
                if (token != null) {
                    LocalAiRoute(
                        initialPrompt = parts.getOrNull(2)?.takeIf { it.isNotEmpty() }?.let { dec(it) } ?: "",
                        startupToken = token,
                    )
                } else {
                    LocalAiRoute(
                        initialPrompt = parts.getOrNull(1)?.takeIf { it.isNotEmpty() }?.let { dec(it) } ?: "",
                    )
                }
            }
            "checkin" -> CheckInRoute
            "about" -> AboutRoute
            else -> null
        }
    }
}
