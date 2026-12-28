package com.hnnujw.course.review.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hnnujw.course.review.PracticeSession
import com.hnnujw.course.review.AiVerdict
import com.hnnujw.course.review.ReviewQuestion
import com.hnnujw.course.review.blankCount
import com.hnnujw.course.review.displayOptions
import com.hnnujw.course.review.displayExpectedFillAnswer
import com.hnnujw.course.review.displayFillAnswer
import com.hnnujw.course.review.expectedFillBlanks
import com.hnnujw.course.review.fillAnswerMatches
import com.hnnujw.course.review.isMultiBlank
import com.hnnujw.course.review.toDisplayAnswer
import com.hnnujw.course.review.typeLabel
import com.hnnujw.course.ui.system.GlassCircleButton
import com.hnnujw.course.ui.system.GlassTextField
import com.hnnujw.course.ui.theme.SemanticSuccess

/**
 * 单题卡片：题干 + 选项 + 判分后的解析。
 *
 * 这块是纯展示：所有判定都来自 [PracticeSession]（答案、是否已判、是否正确），
 * Composable 里**不做任何判分逻辑**，也不持有作答状态。
 */
@Composable
fun QuestionCard(
    question: ReviewQuestion,
    session: PracticeSession,
    onSelect: (String) -> Unit,
    /** 填空题输入框的文字变化回调；选择题没有输入框，不会被调用。 */
    onFillChange: (String) -> Unit = {},
    /** 多空填空：第 index 空的文字变化回调。 */
    onFillBlankChange: (Int, String) -> Unit = { _, _ -> },
    onConfirm: () -> Unit,
    onUnjudge: () -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    /**
     * 背题模式：进来就直接摊开答案与解析，不要求作答。
     *
     * 与"已判分"共用同一套"揭晓"渲染（[revealed]），但**语义不同**：判分揭晓是
     * "你答完了"，背题揭晓是"我直接给你看"。落库与否由 [PracticeSession.recordsAnswers]
     * 决定，本组件不碰数据库。
     */
    memorize: Boolean = false,
    /**
     * **限时考试模式：判分后不揭晓对错与解析**。
     *
     * 考试中途看到"你答错了 + 正确答案是 C"，就等于把答案提前给了考生 ——
     * 后面几题的正确率会被这个信息污染，考试也就失去意义。所以这里只标记
     * "这题已作答"，对错与解析留到交卷后的总结页。
     *
     * 背题模式不受影响（它本来就不判分，直接摊开答案）。
     */
    hideVerdict: Boolean = false,
    /**
     * 作答版本号（见 PracticeScreen 的 answerVersion）。
     *
     * [PracticeSession] 内部是普通 Map，改它不触发快照；调用方在
     * select / judge / unjudge 后把 version+1，下面的 remember 以它为 key
     * 重新取值 —— 这是选项高亮与「确认答案」亮起的唯一驱动。
     */
    version: Int = 0,
    /** 底部固定操作栏已提供「确认答案」时传 false，避免同一动作出现两次。 */
    showConfirm: Boolean = true,
    /** 填空题 AI 判题状态（未触发过为 null）。 */
    aiJudgeState: AiJudgeUiState? = null,
    /** AI 判题失败后点「重试」。 */
    onRetryAiJudge: () -> Unit = {},
    /** AI 判题失败后点「按标准答案判分」（放弃 AI 复核，直接按精确比对判分）。 */
    onFallbackJudge: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val answer = remember(question, version) { session.answerOf(question) }
    val fillParts = remember(question, version) {
        if (question.isFill) session.fillAnswerTexts(question) else emptyList()
    }
    val judged = remember(question, version) { session.isJudged(question) }
    val correct = remember(question, version) { session.isCorrect(question) }
    // 揭晓 = 已判分 或 背题模式。选项着色、答案/解析展示都看它。
    val revealed = judged || memorize
    // 真正可以显示对错的状态：考试中途即使判过分也不揭晓。
    val revealTruth = (judged && !hideVerdict) || memorize
    val judging = aiJudgeState is AiJudgeUiState.Pending
    val aiVerdict = (aiJudgeState as? AiJudgeUiState.Done)?.verdict

    // 🔴 这里**绝不能**再挂 Modifier.verticalScroll（曾经的线上事故）。
    //
    // 本组件的调用方 PracticeScreen 已经在一个 `Column(Modifier.verticalScroll(...))` 里，
    // 而 Compose 的 ScrollNode 会把子节点按 `maxHeight = Infinity` 去测量。于是本组件
    // 自己的 ScrollNode 一收到无限高约束，就会在
    // `CheckScrollableContainerConstraintsKt.checkScrollableContainerConstraints` 里
    // 抛 IllegalArgumentException（"Vertically scrollable component was measured with an
    // infinity maximum height constraints"）—— 抛出点在**测量阶段**，Compose 接不住，
    // 直接崩进程。用户看到的就是"点开始练习 → 退回到课表页"（进程被杀后重启回主页）。
    //
    // 同轴嵌套滚动本身也没有意义：外层能滚时内层滚不动，外层滚不动时内容被裁。
    // 滚动统一由调用方承担。
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        // 题型 / 章节 / 收藏收成一行：这两条元信息比题干次要得多，各占一行会把题干
        // 顶下去两行 —— 长题干时第一屏连选项都看不到。
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                QuestionMetaChip(text = question.typeLabel(), highlighted = true)
                if (question.chapter.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    QuestionMetaChip(
                        text = question.chapter,
                        highlighted = false,
                        // 章节名可能很长：让它在星标之前截断，而不是把星标挤出屏幕。
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            GlassCircleButton(
                onClick = onToggleFavorite,
                icon = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = if (isFavorite) "取消收藏" else "收藏",
                tint = if (isFavorite) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = question.stem,
            fontSize = 17.sp,
            lineHeight = 27.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(Modifier.height(16.dp))

        // 选项。**显示序与数据序分离**（见 OptionShuffle.kt）：
        //  - 界面上的字母用 option.letter（按显示位置重新编号的 A/B/C…）；
        //  - 已选判定 / 正确项判定 / 回调全部用 option.originalLetter（题库原始字母）。
        // 乱序关闭时两者恒等，渲染结果与从前逐字一致。
        val display = remember(question, session.shuffleOptions, session.shuffleSeed) {
            displayOptions(question, session.shuffleOptions, session.shuffleSeed)
        }
        if (question.isFill) {
            // 填空题没有选项：单空一个输入框，两个及以上空位逐空各给一个输入框。
            // 判定后收起输入框，看答案条（多空另给出逐空明细）。
            if (!revealed) {
                if (question.isMultiBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        fillParts.forEachIndexed { index, text ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "第 ${index + 1} 空",
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(56.dp)
                                )
                                GlassTextField(
                                    value = text,
                                    onValueChange = { onFillBlankChange(index, it) },
                                    modifier = Modifier.weight(1f),
                                    placeholder = "请输入第 ${index + 1} 空",
                                    singleLine = true,
                                    enabled = !judging
                                )
                            }
                        }
                    }
                } else {
                    GlassTextField(
                        value = answer,
                        onValueChange = onFillChange,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = "请输入答案",
                        singleLine = true,
                        enabled = !judging
                    )
                }
            } else if (shouldShowFillBlanksReview(judged, hideVerdict) && question.isMultiBlank()) {
                // 只有"真的判过分"才进入逐空对错明细。背题模式（memorize）没有作答、
                // 也没有判分，此前会带着空的 fillParts 走到这里，把每个空显示成红色
                // 「（未填写）/ 错误」，看起来像默认判错。考试中途（hideVerdict）同理，
                // 不能提前泄露逐空对错；两种情况统一走下面的中性答案条 / 已作答提示。
                FillBlanksReview(question, fillParts, correct, aiVerdict)
            }
            Spacer(Modifier.height(10.dp))
        } else {
            display.forEach { option ->
                val picked = answer.contains(option.originalLetter)
                val isCorrectOption = question.answer.contains(option.originalLetter)
                OptionRow(
                    letter = option.letter,
                    text = option.text,
                    state = when {
                        !revealTruth && picked -> OptionState.PICKED
                        revealTruth && isCorrectOption -> OptionState.CORRECT
                        revealTruth && picked -> OptionState.WRONG
                        else -> OptionState.IDLE
                    },
                    enabled = !revealed,
                    multi = question.isMulti,
                    onClick = { onSelect(option.originalLetter) }
                )
                Spacer(Modifier.height(10.dp))
            }
        }

        // 确认
        if (!revealed) {
            if (judging) {
                Spacer(Modifier.height(4.dp))
                InlineSpinner("AI 正在判题…", Modifier.fillMaxWidth())
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "正在复核你的填空答案与标准答案是否语义等价。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (aiJudgeState is AiJudgeUiState.Failed) {
                Spacer(Modifier.height(4.dp))
                AiJudgeFailedCard(
                    message = aiJudgeState.message,
                    onRetry = onRetryAiJudge,
                    onFallback = onFallbackJudge
                )
            }
            if (!hideVerdict) {
                if (showConfirm) {
                    Spacer(Modifier.height(4.dp))
                    ConfirmButton(
                        enabled = answer.isNotBlank(),
                        // 🔴 一律叫「确认答案」。2026-10 之前这里按题型分了两种字样 ——
                        // 单选「确认答案」、多选「提交答案」。同一个动作在一页里有两个名字，
                        // 用户会以为多选那颗是"交卷"（2026-10 用户要求统一）。
                        text = "确认答案",
                        onClick = onConfirm
                    )
                } else if (question.isMulti) {
                    Text(
                        text = "多选题：选完全部答案后点底部「确认答案」。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (question.isFill) {
                    Text(
                        text = if (question.isMultiBlank()) {
                            "填空题（共 ${question.blankCount()} 空）：逐空填写后点底部「确认答案」。"
                        } else {
                            "填空题：在输入框里写出答案后点底部「确认答案」。"
                        },
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Spacer(Modifier.height(8.dp))
            if (judged && hideVerdict) {
                // 限时考试中途：只确认"这题已作答"，不给对错、不给解析。
                Text(
                    text = "已作答，交卷后查看结果。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (judged) {
                // ⚠️ 答案条里的字母必须是**显示字母** —— 用户看到的是打乱后的排列，
                // 报原始字母等于让他去数一个屏幕上不存在的顺序。
                // 判分本身走的是原始字母（PracticeSession 里），这里只是翻译给眼睛看。
                VerdictBanner(
                    correct = correct,
                    answer = if (question.isFill) displayExpectedFillAnswer(question) else toDisplayAnswer(question.answer, display),
                    userAnswer = if (question.isFill) displayFillAnswer(question, answer) else toDisplayAnswer(answer, display)
                )
                if (aiVerdict != null) {
                    Spacer(Modifier.height(10.dp))
                    AiJudgeResultCard(aiVerdict)
                }
            } else {
                // 背题模式：用户没作答，所以不判对错，直接摊开正确答案。
                AnswerBanner(answer = if (question.isFill) displayExpectedFillAnswer(question) else toDisplayAnswer(question.answer, display))
            }
            if (question.explanation.isNotBlank() && !(judged && hideVerdict)) {
                Spacer(Modifier.height(10.dp))
                // ⚠️ 已知限制：解析正文里若写死了「A 项…」这类字母引用，乱序后会对不上。
                // 解析是题库作者写的自由文本，没有可靠的办法把其中的字母引用重映射
                // （正则会把「A 股」「A4 纸」这类词一起改掉，比不改更糟）。
                // 因此乱序设置下，字母引用的解析可能错位 —— 答案条里的字母始终是对的。
                Text(
                    text = question.explanation,
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(12.dp))
            // 「问 AI」入口已改为练习页的悬浮球（2026-10 用户要求）：悬浮球常驻屏幕、
            // 可拖拽，点击弹出 AI 讲解弹窗 —— 本卡片不再放入口，两处入口会互相抢注意力。
            if (judged) {
                // 背题模式没有"判定"可撤回，就不显示「再想一下」。
                SecondaryAction(
                    text = "再想一下",
                    onClick = onUnjudge,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(Modifier.height(28.dp))
    }
}

/** 题干上方的小胶囊：题型（主色）与章节（中性）。 */
@Composable
private fun QuestionMetaChip(
    text: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text = text,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
        color = if (highlighted) scheme.primary else scheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .background(
                if (highlighted) scheme.primary.copy(alpha = 0.12f)
                else scheme.surface.copy(alpha = 0.55f),
                RoundedCornerShape(50)
            )
            .padding(horizontal = 9.dp, vertical = 4.dp)
    )
}

internal enum class OptionState { IDLE, PICKED, CORRECT, WRONG }

/**
 * 多空填空的逐空对错明细只应在「真正判过分且允许揭晓」时出现。
 *
 * 背题模式从不判分（judged=false），考试中途 hideVerdict=true —— 两者都必须
 * 保持中性展示，否则会把没作答的空判成红色错误，或在交卷前泄露答案。
 */
internal fun shouldShowFillBlanksReview(judged: Boolean, hideVerdict: Boolean): Boolean =
    judged && !hideVerdict

@Composable
private fun OptionRow(
    letter: String,
    text: String,
    state: OptionState,
    enabled: Boolean,
    multi: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    // 状态色收敛到一处：字母徽标、描边、右侧标记都读同一组值，
    // 免得出现「描边绿了、徽标还是灰的」这种半截状态。
    //
    // 🔴 PICKED 与 CORRECT 必须可区分：上一版两者都是 primaryContainer（只有
    // alpha 0.55 / 0.7 的差别），判分后看不出「这是我选的」还是「这是正确答案」。
    // 现在：选中 = 主色描边 + 半透明底，正确 = 成功绿，错误 = 错误红。
    val accent = when (state) {
        OptionState.IDLE -> scheme.outlineVariant
        OptionState.PICKED -> scheme.primary
        OptionState.CORRECT -> SemanticSuccess
        OptionState.WRONG -> scheme.error
    }
    val fill = when (state) {
        // 未选中也必须有看得见的卡片面：只给 35% 的 surface，在玻璃底上几乎等于透明，
        // 选项看起来像几行漂浮文字，不像能点的东西（2026-12 真机复查）。
        // 70% 白：真机在浅色壁纸上，55% 的卡面仍会化进背景，选项还是像「一行行字」。
        OptionState.IDLE -> scheme.surface.copy(alpha = 0.70f)
        OptionState.PICKED -> scheme.primary.copy(alpha = 0.12f)
        OptionState.CORRECT -> SemanticSuccess.copy(alpha = 0.14f)
        OptionState.WRONG -> scheme.error.copy(alpha = 0.14f)
    }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 56dp 下限：iPhone 上单行选项的可点高度约 44pt，这里留够拇指的余量。
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(fill)
            .border(
                // 0.75dp + 90% 描边：0.5dp / 60% 在真机上几乎看不见，卡片边界全靠底层阴影。
                width = if (state == OptionState.IDLE) 0.75.dp else 1.2.dp,
                color = if (state == OptionState.IDLE) accent.copy(alpha = 0.9f) else accent,
                shape = shape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(if (multi) RoundedCornerShape(9.dp) else CircleShape)
                .background(
                    when (state) {
                        OptionState.IDLE -> scheme.onSurfaceVariant.copy(alpha = 0.14f)
                        else -> accent
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = letter,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = when (state) {
                    OptionState.IDLE -> scheme.onSurfaceVariant
                    OptionState.PICKED -> scheme.onPrimary
                    else -> Color.White
                }
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = text,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        // 右侧对错标记：判分后不用再回头找「哪一条变红了」。
        if (state == OptionState.CORRECT || state == OptionState.WRONG) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = if (state == OptionState.CORRECT) Icons.Rounded.Check
                else Icons.Rounded.Close,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun VerdictBanner(correct: Boolean, answer: String, userAnswer: String) {
    val scheme = MaterialTheme.colorScheme
    // 答对用成功绿（主色是蓝的，蓝色说「对」这件事本身就不直观）。
    val color = if (correct) SemanticSuccess else scheme.error
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (correct) "回答正确" else "回答错误",
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
        if (!correct) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = "正确答案 $answer · 你的答案 $userAnswer",
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * 背题模式的答案条。
 *
 * 刻意**不判对错**（用户根本没作答，判了就是编造），只把正确答案摊开。
 * 配色走主色而非错误色，避免让人误以为"答错了"。
 */
@Composable
private fun AnswerBanner(answer: String) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.primary.copy(alpha = 0.12f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "正确答案",
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.primary
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = answer,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface
        )
    }
}

/**
 * 多空填空判分后的逐空明细：每空一行，标出对错与正确答案。
 *
 * 判定来源的优先级：AI 逐空结论 > AI 整题结论 > 精确逐空比对 > 整题结论。
 * 这样即使 AI 只给了整题对错，也不会把某空误显示成红叉。
 */
@Composable
private fun FillBlanksReview(
    question: ReviewQuestion,
    parts: List<String>,
    overallCorrect: Boolean,
    aiVerdict: AiVerdict?
) {
    val expected = remember(question) { question.expectedFillBlanks() }
    val perBlankSplit = expected.size == question.blankCount()
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        parts.forEachIndexed { index, text ->
            val aiBlank = aiVerdict?.blanks?.getOrNull(index)
            val blankCorrect = when {
                aiBlank?.correct != null -> aiBlank.correct
                aiVerdict != null -> overallCorrect
                perBlankSplit -> fillAnswerMatches(expected[index], text)
                else -> overallCorrect
            }
            val color = if (blankCorrect) SemanticSuccess else scheme.error
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(color.copy(alpha = 0.10f))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "第 ${index + 1} 空",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = color,
                        modifier = Modifier.width(52.dp)
                    )
                    Text(
                        text = text.ifBlank { "（未填写）" },
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (blankCorrect) Icons.Rounded.Check else Icons.Rounded.Close,
                        contentDescription = if (blankCorrect) "正确" else "错误",
                        tint = color,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (!blankCorrect && perBlankSplit) {
                    Text(
                        text = "正确答案：${expected[index]}",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 52.dp)
                    )
                }
                val reason = aiBlank?.reason.orEmpty()
                if (reason.isNotBlank()) {
                    Text(
                        text = "AI：$reason",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 52.dp)
                    )
                }
            }
        }
    }
}

/** AI 判题失败（网络/Key/解析失败）：给重试与退回精确判分两条路。 */
@Composable
private fun AiJudgeFailedCard(
    message: String,
    onRetry: () -> Unit,
    onFallback: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.error.copy(alpha = 0.10f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "AI 判题未完成",
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.error
        )
        Text(
            text = message.ifBlank { "请检查网络或 AI 配置后重试" },
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = scheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryAction(
                text = "重试 AI 判题",
                onClick = onRetry,
                modifier = Modifier.weight(1f)
            )
            SecondaryAction(
                text = "按标准答案判分",
                onClick = onFallback,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** AI 判题结论卡片：结论 + 得分 + 理由。 */
@Composable
private fun AiJudgeResultCard(verdict: AiVerdict) {
    val scheme = MaterialTheme.colorScheme
    val color = if (verdict.correct) SemanticSuccess else scheme.error
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.primary.copy(alpha = 0.08f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "AI 判题",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.primary,
                modifier = Modifier
                    .background(scheme.primary.copy(alpha = 0.14f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (verdict.correct) "AI 认为你的答案正确" else "AI 认为你的答案不正确",
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = color,
                modifier = Modifier.weight(1f)
            )
            verdict.score?.let { score ->
                Text(
                    text = "得分 $score",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        if (verdict.reason.isNotBlank()) {
            Text(
                text = verdict.reason,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = scheme.onSurfaceVariant
            )
        }
    }
}
