package com.hnnujw.course.review

/**
 * AI 答疑的提示词构造。
 *
 * 单独成文件的原因：提示词是产品文案与教学口径，不是网络协议。它需要能独立演进
 * （例如以后增加“只讲错因”“简答题评分要点”），不该和 SSE、重试逻辑挤在一个
 * 对象里。所有函数都是纯函数，JVM 单测可直接覆盖。
 *
 * 内容口径按 DeepSeek 官方文档（2026-12 核对）：不带 tools 的普通多轮问答，
 * 历史消息只需回传 `role` + `content`，不需要也不应该回传 `reasoning_content`。
 * 详见 <https://api-docs.deepseek.com/zh-cn/guides/thinking_mode>。
 */
internal object AiPrompts {

    /**
     * 最多带多少条历史消息（约 4 轮问答）。
     *
     * 8 条足够覆盖一道题的追问（讲不清 → 追问 → 再纠错…），又不会把请求撑爆。
     * 再长对单题讲解也没意义，用户早就该换下一题了。
     */
    const val HISTORY_LIMIT = 8

    /** 预填到输入框里的题干最大字数，超出部分截断。 */
    const val PREFILL_STEM_LIMIT = 60

    /**
     * 系统提示词。
     *
     * 明确“以题库给出的正确答案为准、发现疑点只指出不擅自改答案”，避免模型在
     * 题库答案有争议时直接推翻答案误导学生；同时要求控制篇幅，减少无谓 token。
     */
    const val SYSTEM_PROMPT =
        "你是一位耐心的学习助手，正在为学生讲解一道练习题。" +
            "请用简体中文回答，条理清晰、直接给出结论，不要寒暄。" +
            "格式要求：先给一句话结论，再用简短的分点展开；篇幅控制在 300 字以内。" +
            "以题目给出的正确答案为准；若你认为题目或答案可能有误，请明确指出疑点，" +
            "不要擅自改动答案，也不要编造题目未提供的信息。"

    /**
     * 把一道题拼成给模型的提问文本。
     *
     * @param userAnswer 用户本次所选；为空表示用户还没作答就问 AI。
     * @param extraPrompt 用户自己补的追问，可空。
     */
    fun buildQuestionPrompt(
        question: ReviewQuestion,
        userAnswer: String = "",
        extraPrompt: String = ""
    ): String = buildString {
        append("题目类型：").append(question.typeLabel()).append('\n')
        if (question.chapter.isNotBlank()) append("所属章节：").append(question.chapter).append('\n')
        append("题干：").append(question.stem).append('\n')
        if (question.options.isNotEmpty()) {
            append("选项：\n")
            question.options.forEachIndexed { i, opt ->
                append(('A' + i)).append(". ").append(opt).append('\n')
            }
        }
        append("正确答案：").append(question.answer).append('\n')
        if (userAnswer.isNotBlank()) {
            val right = judgeAnswer(question, userAnswer)
            append("我的作答：").append(userAnswer)
                .append(if (right) "（回答正确）" else "（回答错误）").append('\n')
            if (!right) {
                append("请重点分析：我为什么会选错，以及正确选项为什么对。\n")
            } else {
                append("请简要确认我的思路为什么正确，并补充关键点或易错点。\n")
            }
        }
        if (question.explanation.isNotBlank()) {
            append("题库已有解析（可参考但请用自己的话讲）：").append(question.explanation).append('\n')
        }
        if (extraPrompt.isNotBlank()) {
            append("我还想问：").append(extraPrompt).append('\n')
        }
        if (userAnswer.isBlank()) {
            append("请帮我讲解这道题的考查点和解题思路。")
        }
    }.trim()

    /**
     * 输入框里的预填文案：让用户“看到哪题就聊哪题”，在末尾补上自己的问题即可。
     *
     * 只放题干摘要 + 我的作答，不放正确答案：答案由 [buildQuestionPrompt] 在真正发
     * 请求时附给模型，输入框里提前剧透会让用户以为自己已经知道答案了。
     */
    fun buildPrefillText(question: ReviewQuestion, userAnswer: String = ""): String =
        buildString {
            append(
                if (question.stem.length > PREFILL_STEM_LIMIT) {
                    question.stem.take(PREFILL_STEM_LIMIT) + "…"
                } else {
                    question.stem
                }
            )
            if (userAnswer.isNotBlank()) append("\n（我选了 ").append(userAnswer).append("）")
            append("\n\n我想问：")
        }

    /**
     * 把输入框里预填的题干部分剥掉，只留用户自己写的补充。
     *
     * 做法是原样重建 [buildPrefillText] 的前缀再按长度截掉——比找最后一个
     * “我想问：”稳，用户正文里再写一次也不会误伤。
     */
    fun stripPrefill(input: String, question: ReviewQuestion, userAnswer: String = ""): String {
        val prefix = buildPrefillText(question, userAnswer)
        return input.removePrefix(prefix).trim()
    }
}
