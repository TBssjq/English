package com.ssjq.english.data

/**
 * 首页学习提示。
 *
 * 普通提示由软件直接生成，保证即时、离线、零推理成本；
 * [aiPrompt] 只在用户主动进入本地 AI 助手时使用。
 */
data class StudyTip(
    val title: String,
    val message: String,
    val actionLabel: String,
    val aiPrompt: String,
)

object StudyTipEngine {

    fun forHome(
        dueCount: Int,
        wrongCount: Int,
        remainingWords: Int,
        streakDays: Int,
        goalReached: Boolean,
    ): StudyTip {
        val context = buildString {
            append("今日学习情况：")
            append("待复习 $dueCount 个词，")
            append("错题本 $wrongCount 个词，")
            append("距离每日目标还差 $remainingWords 个词，")
            append("连续学习 $streakDays 天。")
        }

        return when {
            dueCount > 0 -> StudyTip(
                title = "先复习到期词",
                message = "今天有 $dueCount 个词到期，先花 10 分钟复习，记忆最划算。",
                actionLabel = "开始复习",
                aiPrompt = "$context 请用不超过三句话，给出今天最优先的复习安排。",
            )

            wrongCount > 0 -> StudyTip(
                title = "错题值得再看一眼",
                message = "错题本里有 $wrongCount 个词，挑 5 个重新过一遍，比继续刷新词更稳。",
                actionLabel = "看看错题",
                aiPrompt = "$context 请用不超过三句话，告诉我如何安排今天的错题复习。",
            )

            goalReached -> StudyTip(
                title = "今日目标已完成",
                message = if (streakDays > 0) {
                    "连续 $streakDays 天达标，保持这个节奏就很好了。"
                } else {
                    "今天的目标已经完成，剩下的时间可以轻松复习。"
                },
                actionLabel = "问问 AI",
                aiPrompt = "$context 请用不超过三句话，给我一个轻松的复习收尾建议。",
            )

            remainingWords <= 5 -> StudyTip(
                title = "只差一点",
                message = "距离今日目标还差 $remainingWords 个词，现在开始最容易完成。",
                actionLabel = "继续学习",
                aiPrompt = "$context 请用不超过三句话，鼓励我完成今天最后几个词。",
            )

            else -> StudyTip(
                title = "今天从少量开始",
                message = "先学 5 个新词就够了，开始之后通常会更顺。",
                actionLabel = "开始学习",
                aiPrompt = "$context 请用不超过三句话，帮我制定一个容易开始的今日计划。",
            )
        }
    }
}
