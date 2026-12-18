package com.hnnujw.course.review.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hnnujw.course.review.PracticeSession
import com.hnnujw.course.ui.system.GlassProgressBar

/** 固定的练习进度区；题目正文滚动时，进度与考试倒计时仍然可见。 */
@Composable
internal fun PracticeProgressHeader(
    session: PracticeSession,
    version: Int,
    index: Int
) {
    val answered = remember(session, version) { session.answeredCount }
    val judged = remember(session, version) { session.judgedCount }
    val accuracy = remember(session, version) { session.accuracy }
    val scheme = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .background(scheme.surface.copy(alpha = 0.52f), RoundedCornerShape(24.dp))
            .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 题号是这一屏最该被一眼扫到的信息：大号写在最前，总数用小一号灰字跟上。
            // 「已答 N」从这里移走 —— 它和下面答题卡入口里那句「已答 x/M」是同一个数，
            // 一屏写两遍，用户先怀疑的是哪个准。
            Text(
                text = "第 ${index + 1} 题",
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "共 ${session.total} 题",
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = scheme.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f))
            when {
                session.timing.isTimed -> ExamCountdownText(
                    totalSeconds = session.timing.durationSeconds,
                    startedAt = session.startedAt
                )
                judged > 0 && !session.memorize -> AccuracyPill((accuracy * 100).toInt())
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassProgressBar(
            progress = if (session.total == 0) 0f else answered.toFloat() / session.total,
            modifier = Modifier.fillMaxWidth(),
            height = 5.dp
        )
    }
}

/** 判分后的正确率胶囊：只在已经有判定结果时出现，没答过的题不占这一格。 */
@Composable
private fun AccuracyPill(percent: Int) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text = "正确率 $percent%",
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = scheme.primary,
        modifier = Modifier
            .background(scheme.primary.copy(alpha = 0.14f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

/** 固定的底部操作栏：确认、翻页与交卷不再依赖题目正文长度。 */
@Composable
internal fun PracticeNavigationBar(
    memorize: Boolean,
    examMode: Boolean,
    isLast: Boolean,
    canGoBack: Boolean,
    needsConfirmation: Boolean,
    canConfirm: Boolean,
    onPrevious: () -> Unit,
    onConfirm: () -> Unit,
    onNext: () -> Unit,
    onSubmit: () -> Unit,
    onFinish: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .background(scheme.surface.copy(alpha = 0.58f), RoundedCornerShape(24.dp))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SecondaryAction(
            text = "上一题",
            enabled = canGoBack,
            onClick = onPrevious,
            height = ConfirmButtonHeight,
            modifier = Modifier.weight(1f)
        )
        // 中段只放当前题的主动作：考试是非末题「下一题」，非考试是未判分时
        // 「确认答案」。非末题不再塞「交卷」，避免把结束整轮练习做得比继续刷题更醒目。
        if (examMode) {
            if (isLast) {
                ConfirmButton(
                    text = "交卷",
                    enabled = true,
                    onClick = onSubmit,
                    modifier = Modifier.weight(1.5f)
                )
            } else {
                ConfirmButton(
                    text = "下一题",
                    enabled = true,
                    onClick = onNext,
                    modifier = Modifier.weight(1.5f)
                )
            }
        } else {
            if (needsConfirmation) {
                ConfirmButton(
                    text = "确认答案",
                    enabled = canConfirm,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1.25f)
                )
            }
            // 右侧 = 翻页，或最后一题的收尾（背题模式叫「完成」：它不判分，
            // 对着一个没有分数的会话说「交卷」是假话）。
            if (isLast) {
                ConfirmButton(
                    text = if (memorize) "完成" else "交卷",
                    enabled = true,
                    onClick = if (memorize) onFinish else onSubmit,
                    modifier = Modifier.weight(if (needsConfirmation) 1f else 1.5f)
                )
            } else if (needsConfirmation) {
                // 还没判分：「下一题」是次级（跳过这题），主按钮在中间那颗。
                SecondaryAction(
                    text = "下一题",
                    enabled = true,
                    onClick = onNext,
                    height = ConfirmButtonHeight,
                    modifier = Modifier.weight(1f)
                )
            } else {
                // 判过分：「下一题」是这一屏真正要点的东西。
                ConfirmButton(
                    text = "下一题",
                    enabled = true,
                    onClick = onNext,
                    modifier = Modifier.weight(1.25f)
                )
            }
        }
    }
}
