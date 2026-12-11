package com.ssjq.english.ai.embed

/** 嵌入式提示的种类，决定缓存分组、字数上限与超时时间 */
enum class EmbeddedTipKind {
    /** 首页每日一句：每天每个词库只生成一次 */
    HOME_DAILY,

    /** 单词详情的助记与易混词辨析：按单词长期缓存 */
    WORD_DETAIL,

    /** 测验答错后的一句话辨析：按题目缓存 */
    WRONG_ANSWER,

    /** 单词详情里短语用法的讲解：按单词缓存，与助记分开存，互不影响 */
    PHRASE_DETAIL,

    /** 疯狂刷题的出题建议：每天每个词库只生成一次 */
    QUIZ_PLAN,

    /** 测验结束的一句话复盘：按词库 + 当天 + 题量缓存 */
    SESSION_SUMMARY,

    /** 例句听力题缺少词库例句时生成的英文例句：按单词长期缓存 */
    SENTENCE_GEN,
}

/**
 * 嵌入式 AI 的可用状态。
 *
 * 界面据此决定显示什么：只有 [AVAILABLE] 才发起推理，
 * 其余状态一律退回静态文案，不出现空白也不报错。
 */
enum class EmbeddedAiAvailability {
    /** 引擎已注册、权重就绪、用户没有关闭嵌入式提示 */
    AVAILABLE,

    /** 用户在设置里整体关闭了嵌入式提示 */
    DISABLED,

    /** 权重还没下载完或校验不通过 */
    MODEL_MISSING,

    /** 没有注册本地推理引擎（异常环境） */
    ENGINE_MISSING,
}

/**
 * 一条已经落地的提示。
 *
 * [day] 是生成当天的日期标记，首页每日一句靠它跨天失效；
 * [createdAt] 用于缓存超量时淘汰最旧的条目。
 */
data class EmbeddedTipEntry(
    val key: String,
    val kind: String,
    val text: String,
    val day: String,
    val createdAt: Long,
)

/**
 * 缓存里一条命中的结果。
 *
 * [fromCache] 为 true 表示直接读的本地缓存，界面不需要再等推理。
 */
data class EmbeddedTipResult(
    val text: String,
    val fromCache: Boolean,
)

/**
 * 就地提问的上下文：把用户当前正在看的单词或题目带进提问。
 *
 * [presetQuestion] 是入口默认填入的问题，用户可以改成自己的问法。
 */
data class EmbeddedAskContext(
    val title: String,
    val presets: List<String>,
    /** 发给模型的背景信息，由调用方按单词或题目拼好 */
    val background: String,
)
