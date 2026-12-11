package com.ssjq.english.data

/**
 * 错题本移出策略：错题必须累计答对 [CLEAR_THRESHOLD] 次才允许移出错题本。
 *
 * 旧实现里「测验答对一次」「词卡点认识」「错题本手动删除」三条路径都是无条件删除，
 * 一次侥幸答对或一次误触就把错题从本子里抹掉，复习闭环失效。
 * 这里把阈值判定抽成纯函数：SharedPreferences 依赖无法在 JVM 单测里跑，
 * 抽出来才能对边界（缺省值、超阈值、恰好达标）做断言。
 *
 * 口径：
 * - 计数表示「连续累计答对次数」，再次答错由 [UserLibrary.addWrong] 清零重新累计；
 * - 旧数据没有计数时按 0 处理（升级后老错题仍需答对 5 次才能移出）；
 * - 计数上限就是阈值，超出部分截断，避免历史脏数据导致 `remaining` 变负。
 */
object WrongBookPolicy {

    /** 移出错题本所需的累计答对次数 */
    const val CLEAR_THRESHOLD: Int = 5

    /** 规范化计数：null / 负数 / 超过阈值 统一落到 0..[CLEAR_THRESHOLD] */
    fun normalize(raw: Int?): Int = (raw ?: 0).coerceIn(0, CLEAR_THRESHOLD)

    /** 再答对一次后的计数（到达阈值即停住，不会继续累加） */
    fun afterCorrect(raw: Int?): Int = (normalize(raw) + 1).coerceAtMost(CLEAR_THRESHOLD)

    /** 是否已达到移出条件 */
    fun shouldClear(raw: Int?): Boolean = normalize(raw) >= CLEAR_THRESHOLD

    /** 还差几次答对才能移出；已达标返回 0 */
    fun remaining(raw: Int?): Int = CLEAR_THRESHOLD - normalize(raw)

    /** 进度文案：错题本列表与提示语共用，避免各处口径不一致 */
    fun progressText(raw: Int?): String {
        val count = normalize(raw)
        return "已答对 $count/$CLEAR_THRESHOLD" +
            if (count >= CLEAR_THRESHOLD) "，可移出" else "，还需 ${CLEAR_THRESHOLD - count} 次"
    }
}
