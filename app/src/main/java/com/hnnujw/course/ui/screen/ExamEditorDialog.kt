package com.hnnujw.course.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hnnujw.course.manager.ExamEntry
import com.hnnujw.course.ui.system.GlassDatePickerDialog
import com.hnnujw.course.ui.system.GlassTimeRangePickerDialog
import com.hnnujw.course.ui.system.SystemDestructiveButton
import com.hnnujw.course.ui.system.SystemDialog
import com.hnnujw.course.ui.system.SystemPrimaryButton
import com.hnnujw.course.ui.system.SystemSecondaryButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 添加 / 修改一场考试。
 *
 * 教务那边只给一段自由文本（"2026-01-15 09:00~11:00"），所以日期、时间拆成两个字段让用户填，
 * 外加滚轮日期与时间选择器兜底；保存时再拼回一段文本，考试倒计时仍按 [com.hnnujw.course.schedule.ExamCountdown]
 * 的正则解析，不需要额外格式约定。
 */
@Composable
internal fun ExamEditorDialog(
    initial: ExamEntry,
    onDismiss: () -> Unit,
    onSave: (ExamEntry) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val exam = initial.exam
    var courseName by remember { mutableStateOf(exam.courseName) }
    var date by remember { mutableStateOf(examDateText(exam.examTime)) }
    var timeRange by remember { mutableStateOf(examTimeText(exam.examTime)) }
    var examType by remember { mutableStateOf(exam.examName) }
    var location by remember { mutableStateOf(exam.location) }
    var seat by remember { mutableStateOf(exam.seatNumber) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val dateValid = examDateRegex.containsMatchIn(date)
    val canSave = courseName.isNotBlank() && dateValid

    SystemDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initial.manual) "添加考试" else "修改考试",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        confirmButton = {
            SystemPrimaryButton(
                text = "保存",
                onClick = {
                    val composedTime = listOf(date.trim(), timeRange.trim())
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    onSave(
                        initial.copy(
                            exam = exam.copy(
                                courseName = courseName.trim(),
                                examTime = composedTime,
                                location = location.trim(),
                                seatNumber = seat.trim(),
                                // 监考教师不再让用户填，也不再展示（含教务同步来的值）：
                                // 这里保持 exam 原样的 teacher，仅用于本地覆盖表指纹匹配。
                                examName = examType.trim()
                            )
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = canSave
            )
        },
        dismissButton = {
            SystemSecondaryButton(
                text = "取消",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SchoolFormField(
                label = "课程名称",
                value = courseName,
                onValueChange = { courseName = it },
                placeholder = "如 高等数学"
            )
            SchoolFormField(
                label = "考试日期",
                value = date,
                onValueChange = { date = it },
                placeholder = "如 2026-01-15",
                helper = "格式：年-月-日",
                error = if (date.isNotBlank() && !dateValid) "日期格式应为 2026-01-15" else null
            )
            SystemSecondaryButton(
                text = "用日历选择日期",
                onClick = { showDatePicker = true },
                modifier = Modifier.fillMaxWidth(),
                compact = true
            )
            SchoolFormField(
                label = "考试时间",
                value = timeRange,
                onValueChange = { timeRange = it },
                placeholder = "如 09:00~11:00",
                helper = "留空表示只知道日期"
            )
            SystemSecondaryButton(
                text = "用滚轮选择时间",
                onClick = { showTimePicker = true },
                modifier = Modifier.fillMaxWidth(),
                compact = true
            )
            SchoolFormField(
                label = "考试类型",
                value = examType,
                onValueChange = { examType = it },
                placeholder = "如 期末考试 / 期中考试"
            )
            SchoolFormField(
                label = "考试地点",
                value = location,
                onValueChange = { location = it },
                placeholder = "如 教学楼 A302"
            )
            SchoolFormField(
                label = "座位号",
                value = seat,
                onValueChange = { seat = it },
                placeholder = "选填"
            )
            if (onDelete != null) {
                SystemDestructiveButton(
                    text = "删除这场考试",
                    onClick = onDelete,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showDatePicker) {
        GlassDatePickerDialog(
            onConfirm = { millis ->
                date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(millis))
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
            initialMillis = examDateMillis(date),
            title = "选择考试日期"
        )
    }

    if (showTimePicker) {
        val start = examTimeHits(timeRange).getOrNull(0) ?: "09:00"
        val end = examTimeHits(timeRange).getOrNull(1) ?: "11:00"
        GlassTimeRangePickerDialog(
            initialStart = start,
            initialEnd = end,
            onConfirm = { newStart, newEnd ->
                timeRange = if (newEnd.isBlank()) newStart else "$newStart~$newEnd"
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false },
            title = "选择考试时间"
        )
    }
}

private val examDateRegex = Regex("\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}")
private val examTimeRegex = Regex("\\d{1,2}:\\d{2}")

/** 从自由文本里取日期部分；取不到返回空串。 */
internal fun examDateText(raw: String): String {
    val match = examDateRegex.find(raw) ?: return ""
    val parts = match.value.split('-', '/', '.')
    if (parts.size != 3) return ""
    val month = parts[1].toIntOrNull() ?: return ""
    val day = parts[2].toIntOrNull() ?: return ""
    return String.format(Locale.ROOT, "%s-%02d-%02d", parts[0], month, day)
}

/** 从自由文本里取时间部分，统一成 "HH:mm~HH:mm"；取不到返回空串。 */
internal fun examTimeText(raw: String): String {
    val hits = examTimeHits(raw)
    return when (hits.size) {
        0 -> ""
        1 -> hits[0]
        else -> "${hits[0]}~${hits[1]}"
    }
}

private fun examTimeHits(raw: String): List<String> =
    examTimeRegex.findAll(raw).map { it.value.padStart(5, '0') }.toList()

private fun examDateMillis(raw: String): Long {
    if (!examDateRegex.containsMatchIn(raw)) return System.currentTimeMillis()
    return runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(examDateText(raw))?.time
    }.getOrNull() ?: System.currentTimeMillis()
}
