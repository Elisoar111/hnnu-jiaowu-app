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
     * 判题（阅卷）用的系统提示词。
     *
     * 与答疑分开：答疑是「讲给人听」，判题是「给出可解析的结论」。强制 JSON 输出，
     * 并要求多空题逐空判断、全部空正确才算整题正确，避免模型只给一段模棱两可的文字。
     */
    const val JUDGE_SYSTEM_PROMPT =
        "你是一位严谨、公正的阅卷老师，正在批改学生的填空题作答。" +
            "请判断学生的作答与参考答案在语义上是否等价：意思相同即可判对，" +
            "不要求字面完全相同；但关键概念、数值、符号写错或缺失时必须判错。" +
            "如果题目有多个空，请逐空判断，所有空都正确时整题才算正确。" +
            "只输出一个 JSON 对象，不要输出 Markdown 代码块或任何额外文字。格式：" +
            "{\"correct\": true或false, \"score\": 0到100的整数, " +
            "\"blanks\": [{\"correct\": true或false, \"reason\": \"该空简短理由\"}], " +
            "\"reason\": \"整题简短理由，说明哪里对/错\"}。" +
            "blanks 数组的长度必须等于题目空数，按空顺序排列。理由用简体中文，简洁准确。"

    /**
     * 把一道填空题拼成给「AI 判题」的阅卷材料。
     *
     * @param userAnswer 会话里存的原始作答（多空用 Unit Separator 分隔）。
     */
    fun buildJudgePrompt(question: ReviewQuestion, userAnswer: String): String = buildString {
        val count = question.blankCount()
        append("题目类型：").append(if (count >= 2) "填空题（共 $count 空）" else "填空题").append('\n')
        if (question.chapter.isNotBlank()) append("所属章节：").append(question.chapter).append('\n')
        append("题干：").append(question.stem).append('\n')
        append("标准答案：").append(question.answer).append('\n')
        if (count >= 2) {
            val expected = question.expectedFillBlanks()
            if (expected.size == count) {
                expected.forEachIndexed { index, text ->
                    append("第").append(index + 1).append("空参考答案：").append(text).append('\n')
                }
            }
        }
        append("学生作答：").append(displayFillAnswer(question, userAnswer)).append('\n')
        if (question.explanation.isNotBlank()) {
            append("题库解析（仅供参考）：").append(question.explanation).append('\n')
        }
        append("请按系统要求只输出 JSON 判题结果。")
    }.trim()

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
            append("我的作答：").append(if (question.isFill) displayFillAnswer(question, userAnswer) else userAnswer)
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
            if (userAnswer.isNotBlank()) {
                append(if (question.isFill) "\n（我填了 " else "\n（我选了 ")
                    .append(if (question.isFill) displayFillAnswer(question, userAnswer) else userAnswer).append("）")
            }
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
