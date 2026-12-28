package com.hnnujw.course.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hnnujw.course.academic.AcademicException
import com.hnnujw.course.academic.AcademicGatewayFactory
import com.hnnujw.course.academic.AcademicStatus
import com.hnnujw.course.evaluation.EvaluationCourse
import com.hnnujw.course.evaluation.EvaluationDetail
import com.hnnujw.course.evaluation.EvaluationPanel
import com.hnnujw.course.evaluation.EvaluationRow
import com.hnnujw.course.evaluation.TeachingEvaluationClient
import com.hnnujw.course.model.SchoolConfig
import com.hnnujw.course.ui.system.GlassPageScaffold
import com.hnnujw.course.ui.system.GlassTextField
import com.hnnujw.course.ui.system.GlassToaster
import com.hnnujw.course.ui.system.PagePadding
import com.hnnujw.course.ui.system.SystemCard
import com.hnnujw.course.ui.system.SystemDialog
import com.hnnujw.course.ui.system.SystemEmptyState
import com.hnnujw.course.ui.system.SystemIconButton
import com.hnnujw.course.ui.system.SystemLoadingState
import com.hnnujw.course.ui.system.SystemPrimaryButton
import com.hnnujw.course.ui.system.SystemSecondaryButton
import com.hnnujw.course.ui.theme.SemanticSuccess
import com.hnnujw.course.ui.theme.SemanticWarning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 教务「学生评价 / 教学评价」（`xspjgl/xspj_cxXspj*`，gnmkdm=N401605）。
 *
 *  - 读取可评价课程与评价指标；
 *  - 允许选择各评价等级、填写评语；
 *  - 「一键优秀」把每一行评价指标选为「优秀」，**不改动评语，也不自动保存/提交**；
 *  - 「保存草稿」只保存；「提交」经用户二次确认后才正式提交，提交后不可修改。
 */
@Composable
fun TeachingEvaluationScreen(
    school: SchoolConfig?,
    accountKey: String,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    var courses by remember(accountKey) { mutableStateOf<List<EvaluationCourse>?>(null) }
    var loadingCourses by remember(accountKey) { mutableStateOf(false) }
    var coursesError by remember(accountKey) { mutableStateOf("") }
    var needLogin by remember(accountKey) { mutableStateOf(false) }

    var openCourse by remember(accountKey) { mutableStateOf<EvaluationCourse?>(null) }
    var detail by remember(accountKey) { mutableStateOf<EvaluationDetail?>(null) }
    var detailLoading by remember(accountKey) { mutableStateOf(false) }
    var detailError by remember(accountKey) { mutableStateOf("") }
    var detailSeq by remember(accountKey) { mutableIntStateOf(0) }

    var selections by remember(accountKey) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var subjectiveTexts by remember(accountKey) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var comments by remember(accountKey) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var actionInProgress by remember(accountKey) { mutableStateOf("") }
    var showSubmitConfirm by remember(accountKey) { mutableStateOf(false) }

    fun loadCourses() {
        val target = school
        if (target == null || accountKey.isBlank()) {
            needLogin = true
            coursesError = "请先在首页登录教务账号，再回来进行教学评价"
            return
        }
        if (loadingCourses) return
        loadingCourses = true
        coursesError = ""
        scope.launch {
            try {
                val loaded = TeachingEvaluationClient.listCourses(
                    AcademicGatewayFactory.transportFor(target, accountKey)
                )
                courses = loaded
                needLogin = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if ((e as? AcademicException)?.status == AcademicStatus.SESSION_EXPIRED) {
                    needLogin = true
                    coursesError = e.message ?: "登录已失效，请重新登录"
                } else {
                    coursesError = e.message ?: "读取教学评价失败，请重试"
                }
            } finally {
                loadingCourses = false
            }
        }
    }

    fun openDetail(course: EvaluationCourse) {
        val target = school
        if (target == null || accountKey.isBlank()) {
            needLogin = true
            return
        }
        openCourse = course
        detail = null
        detailError = ""
        selections = emptyMap()
        subjectiveTexts = emptyMap()
        comments = emptyMap()
        detailLoading = true
        val seq = ++detailSeq
        scope.launch {
            try {
                val loaded = TeachingEvaluationClient.loadDetail(
                    AcademicGatewayFactory.transportFor(target, accountKey),
                    course
                )
                if (seq != detailSeq) return@launch
                detail = loaded
                selections = loaded.initialSelections()
                subjectiveTexts = loaded.initialSubjectiveTexts()
                comments = loaded.initialComments()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (seq != detailSeq) return@launch
                if ((e as? AcademicException)?.status == AcademicStatus.SESSION_EXPIRED) {
                    needLogin = true
                    detailError = e.message ?: "登录已失效，请重新登录"
                } else {
                    detailError = e.message ?: "读取评价详情失败，请重试"
                }
            } finally {
                if (seq == detailSeq) detailLoading = false
            }
        }
    }

    fun closeDetail() {
        detailSeq++
        openCourse = null
        detail = null
        detailError = ""
        detailLoading = false
        selections = emptyMap()
        subjectiveTexts = emptyMap()
        comments = emptyMap()
        actionInProgress = ""
        showSubmitConfirm = false
    }

    fun updateCourseStatus(course: EvaluationCourse, status: String, label: String) {
        val updated = course.copy(tjzt = status, pjztLabel = label)
        if (openCourse?.jxbId == course.jxbId) openCourse = updated
        courses = courses?.map { item ->
            if (item.jxbId == course.jxbId) updated else item
        }
    }

    fun saveDraft() {
        val target = school
        val loaded = detail
        val course = openCourse
        if (target == null || accountKey.isBlank() || loaded == null || course == null) return
        if (actionInProgress.isNotBlank()) return
        val invalid = runCatching {
            TeachingEvaluationClient.validate(loaded, selections, subjectiveTexts, comments)
        }.exceptionOrNull()
        if (invalid != null) {
            GlassToaster.show(invalid.message ?: "请先完成评价内容")
            return
        }
        actionInProgress = "save"
        scope.launch {
            try {
                TeachingEvaluationClient.saveDraft(
                    transport = AcademicGatewayFactory.transportFor(target, accountKey),
                    detail = loaded,
                    selections = selections,
                    subjectiveTexts = subjectiveTexts,
                    comments = comments
                )
                updateCourseStatus(course, "0", "已保存")
                GlassToaster.show("草稿已保存（未提交）")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if ((e as? AcademicException)?.status == AcademicStatus.SESSION_EXPIRED) {
                    needLogin = true
                }
                GlassToaster.show(e.message ?: "保存草稿失败，请稍后重试")
            } finally {
                actionInProgress = ""
            }
        }
    }

    fun submitEvaluation() {
        val target = school
        val loaded = detail
        val course = openCourse
        if (target == null || accountKey.isBlank() || loaded == null || course == null) return
        if (actionInProgress.isNotBlank()) return
        actionInProgress = "submit"
        scope.launch {
            try {
                TeachingEvaluationClient.submit(
                    transport = AcademicGatewayFactory.transportFor(target, accountKey),
                    detail = loaded,
                    selections = selections,
                    subjectiveTexts = subjectiveTexts,
                    comments = comments
                )
                updateCourseStatus(course, "1", "已提交")
                closeDetail()
                GlassToaster.show("教学评价已提交")
                loadCourses()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if ((e as? AcademicException)?.status == AcademicStatus.SESSION_EXPIRED) {
                    needLogin = true
                }
                GlassToaster.show(e.message ?: "提交教学评价失败，请稍后重试")
            } finally {
                actionInProgress = ""
            }
        }
    }

    LaunchedEffect(school?.id, accountKey) {
        if (courses == null && !loadingCourses) loadCourses()
    }

    BackHandler(enabled = openCourse != null) { closeDetail() }

    GlassPageScaffold(
        title = "教学评价",
        subtitle = "选择评价 · 保存草稿 · 提交",
        onBack = {
            if (openCourse != null) closeDetail() else onBack()
        },
        actions = {
            SystemIconButton(Icons.Outlined.Refresh, "刷新", onClick = {
                scope.launch {
                    // 手动刷新先用最新登录状态：正方 Cookie 轮换后旧值可能已作废。
                    com.hnnujw.course.utils.SessionRenewer.refreshCookieForManualRefresh()
                    val course = openCourse
                    if (course != null) {
                        if (!detailLoading) openDetail(course)
                    } else if (!loadingCourses) {
                        loadCourses()
                    }
                }
            })
        },
        bottomBar = {
            val loaded = detail
            if (openCourse != null && loaded != null) {
                val busy = actionInProgress.isNotBlank()
                val editable = openCourse?.tjzt != "1" && loaded.tjzt != "1"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = PagePadding, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SystemSecondaryButton(
                            text = "清空选择",
                            enabled = editable && !busy,
                            onClick = {
                                selections = emptyMap()
                                subjectiveTexts = emptyMap()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        SystemSecondaryButton(
                            text = "一键优秀",
                            enabled = editable && !busy,
                            onClick = {
                                selections = loaded.excellentSelection()
                                GlassToaster.show("已全部选择「优秀」，评语未改动，请核对后自行保存或提交")
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SystemSecondaryButton(
                            text = if (actionInProgress == "save") "保存中…" else "保存草稿",
                            enabled = editable && !busy,
                            onClick = { saveDraft() },
                            modifier = Modifier.weight(1f)
                        )
                        SystemPrimaryButton(
                            text = if (actionInProgress == "submit") "提交中…" else "提交",
                            enabled = editable && !busy,
                            onClick = {
                                val invalid = runCatching {
                                    TeachingEvaluationClient.validate(
                                        loaded, selections, subjectiveTexts, comments
                                    )
                                }.exceptionOrNull()
                                if (invalid != null) {
                                    GlassToaster.show(invalid.message ?: "请先完成评价内容")
                                } else {
                                    showSubmitConfirm = true
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PagePadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when {
                openCourse == null -> {
                    EvaluationNotice()
                    when {
                        needLogin && courses == null -> Box(
                            Modifier.fillMaxWidth().padding(top = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            SystemEmptyState(
                                title = "需要登录教务",
                                message = coursesError.ifBlank { "请先在首页登录教务账号" },
                                action = {
                                    SystemPrimaryButton(
                                        text = "重新加载",
                                        onClick = { loadCourses() },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            )
                        }
                        loadingCourses && courses == null -> Box(
                            Modifier.fillMaxWidth().padding(top = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            SystemLoadingState("正在读取教学评价…")
                        }
                        coursesError.isNotBlank() && courses == null -> Box(
                            Modifier.fillMaxWidth().padding(top = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            SystemEmptyState(
                                title = "读取失败",
                                message = coursesError,
                                action = {
                                    SystemPrimaryButton(
                                        text = "重试",
                                        onClick = { loadCourses() },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            )
                        }
                        courses != null -> {
                            if (coursesError.isNotBlank()) InlineNotice(coursesError, isError = true)
                            val list = courses.orEmpty()
                            if (list.isEmpty()) {
                                Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                                    SystemEmptyState(
                                        title = "暂无可评价课程",
                                        message = "当前学期没有需要评价的课程，或不在评价时间内。"
                                    )
                                }
                            } else {
                                list.forEach { course ->
                                    EvaluationCourseCard(course = course, onClick = { openDetail(course) })
                                }
                            }
                        }
                    }
                }
                else -> {
                    val course = openCourse
                    if (course != null) EvaluationCourseHeader(course)
                    if (course?.tjzt == "1" || detail?.tjzt == "1") {
                        InlineNotice(
                            if (course?.pjztLabel == "已评完") "该课程已评完，不能修改。"
                            else "该课程已提交，不能修改。",
                            isError = false
                        )
                    }
                    EvaluationNotice()
                    when {
                        detailLoading && detail == null -> Box(
                            Modifier.fillMaxWidth().padding(top = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            SystemLoadingState("正在读取评价指标…")
                        }
                        detailError.isNotBlank() && detail == null -> Box(
                            Modifier.fillMaxWidth().padding(top = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            SystemEmptyState(
                                title = "读取失败",
                                message = detailError,
                                action = {
                                    SystemPrimaryButton(
                                        text = "重试",
                                        onClick = { if (course != null) openDetail(course) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            )
                        }
                        detail != null -> {
                            val loaded = detail
                            if (loaded != null) {
                                if (detailError.isNotBlank()) InlineNotice(detailError, isError = true)
                                val (answered, total) = loaded.progress(selections)
                                Text(
                                    text = "已选 $answered / $total 项",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                loaded.panels.forEach { panel ->
                                    EvaluationPanelCard(
                                        panel = panel,
                                        selections = selections,
                                        subjectiveTexts = subjectiveTexts,
                                        comments = comments,
                                        onSelect = { row, valueId ->
                                            selections = selections + (row.key to valueId)
                                        },
                                        onSubjectiveChange = { row, text ->
                                            subjectiveTexts = subjectiveTexts + (row.key to text)
                                        },
                                        onCommentChange = { panelId, text ->
                                            comments = comments + (panelId to text)
                                        }
                                    )
                                }
                                Text(
                                    text = "「保存草稿」不会提交；点击「提交」并确认后才会正式提交，提交后不可修改。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSubmitConfirm) {
        SystemDialog(
            onDismissRequest = {
                if (actionInProgress.isBlank()) showSubmitConfirm = false
            },
            title = {
                Text(
                    text = "确认提交教学评价",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                SystemPrimaryButton(
                    text = "确认提交",
                    enabled = actionInProgress.isBlank(),
                    onClick = {
                        showSubmitConfirm = false
                        submitEvaluation()
                    }
                )
            },
            dismissButton = {
                SystemSecondaryButton(
                    text = "再检查一下",
                    enabled = actionInProgress.isBlank(),
                    onClick = { showSubmitConfirm = false }
                )
            }
        ) {
            Text(
                text = "提交后会把当前评价正式写入教务系统，且不能再修改。请确认评分与评语均已核对。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EvaluationNotice() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "一键优秀只改评分，不改评语。保存草稿仅保存；提交前会二次确认，提交后无法修改。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 18.sp
        )
    }
}

@Composable
private fun InlineNotice(message: String, isError: Boolean) {
    val color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = color
    )
}

@Composable
private fun EvaluationCourseCard(course: EvaluationCourse, onClick: () -> Unit) {
    SystemCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = course.courseName.ifBlank { "未命名课程" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOf(course.teacherName, course.titleName)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (course.timeText.isNotBlank()) {
                    Text(
                        text = course.timeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            StatusLabel(course.pjztLabel)
        }
    }
}

@Composable
private fun EvaluationCourseHeader(course: EvaluationCourse) {
    SystemCard {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = course.courseName.ifBlank { "未命名课程" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                StatusLabel(course.pjztLabel)
            }
            Text(
                text = listOf(course.teacherName, course.className, course.timeText)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatusLabel(label: String) {
    if (label.isBlank()) return
    val color: Color = when (label) {
        "已提交", "提交", "已评完", "已完成" -> SemanticSuccess
        "已保存" -> MaterialTheme.colorScheme.primary
        else -> SemanticWarning
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        fontWeight = FontWeight.SemiBold
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EvaluationPanelCard(
    panel: EvaluationPanel,
    selections: Map<String, String>,
    subjectiveTexts: Map<String, String>,
    comments: Map<String, String>,
    onSelect: (EvaluationRow, String) -> Unit,
    onSubjectiveChange: (EvaluationRow, String) -> Unit,
    onCommentChange: (String, String) -> Unit
) {
    SystemCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = panel.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            panel.sections.forEach { section ->
                if (section.title.isNotBlank()) {
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                section.rows.forEach { row ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = (if (row.required) "* " else "") + row.prompt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 20.sp
                        )
                        when {
                            row.options.isNotEmpty() -> {
                                val selected = selections[row.key]
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    row.options.forEach { option ->
                                        GlassFilterChip(
                                            label = option.label,
                                            selected = selected == option.valueId,
                                            compact = true,
                                            onClick = { onSelect(row, option.valueId) }
                                        )
                                    }
                                }
                            }
                            row.isSubjective -> {
                                GlassTextField(
                                    value = subjectiveTexts[row.key].orEmpty(),
                                    onValueChange = { onSubjectiveChange(row, it) },
                                    placeholder = "请输入评价内容",
                                    singleLine = false,
                                    minHeight = 80.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            else -> {
                                Text(
                                    text = "该评价项暂无可选项",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            Text(
                text = if (panel.commentRequired) "评语（必填）" else "评语（选填）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            GlassTextField(
                value = comments[panel.pjmbmcbId].orEmpty(),
                onValueChange = { onCommentChange(panel.pjmbmcbId, it.take(panel.commentMaxLength)) },
                placeholder = "${panel.commentPlaceholder}（${panel.commentMaxLength} 字以内）",
                singleLine = false,
                minHeight = 96.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
