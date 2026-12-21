package com.hnnujw.course.evaluation

/** 教务「学生评价」列表中的一个教学班。 */
data class EvaluationCourse(
    val jxbId: String,
    val kchId: String,
    val jghId: String,
    val xsdm: String,
    val tjzt: String,
    val pjztLabel: String,
    val courseName: String,
    val teacherName: String,
    val className: String,
    val studentTypeName: String,
    val collegeName: String,
    val titleName: String,
    val timeText: String,
    val sfcjlrjs: String,
    val pjmbmcbId: String = ""
)

/** 一个评分等级选项（优秀 / 良好 / 中等 / 及格 / 不及格）。 */
data class EvaluationOption(
    val label: String,
    val valueId: String,
    val score: String,
    val selected: Boolean = false
)

/**
 * 一条评价指标。
 *
 * [key] 是页面内稳定标识（面板-一级指标-行号），用于本地选择状态；
 * 与教务系统的 `data-pjzbxm_id` 等字段无关。
 */
data class EvaluationRow(
    val key: String,
    val pjzbxmId: String,
    val pfdjdmbId: String,
    val zsmbmcbId: String,
    val prompt: String,
    val required: Boolean,
    val options: List<EvaluationOption>,
    val isSubjective: Boolean = false,
    val xzgs: Int = 1,
    val initialSubjectiveText: String = ""
)

data class EvaluationSection(
    val pjzbxmId: String,
    val title: String,
    val rows: List<EvaluationRow>
)

data class EvaluationPanel(
    val pjmbmcbId: String,
    val pjdxdm: String,
    val xspfbId: String,
    val fxzgf: String,
    val title: String,
    val commentPlaceholder: String,
    val commentMaxLength: Int,
    val commentRequired: Boolean,
    val sections: List<EvaluationSection>,
    val initialComment: String = ""
)

/** 教学评价详情页（`xspj_cxXspjDisplay.html`）解析结果。 */
data class EvaluationDetail(
    val ztpjbl: String,
    val jszdpjbl: String,
    val xykzpjbl: String,
    val jxbId: String,
    val kchId: String,
    val jghId: String,
    val xsdm: String,
    val panels: List<EvaluationPanel>,
    val tjzt: String = ""
) {
    val rows: List<EvaluationRow>
        get() = panels.flatMap { panel -> panel.sections.flatMap { it.rows } }

    /** 客观题（可选项）总数与已选数量。 */
    fun progress(selections: Map<String, String>): Pair<Int, Int> {
        val objective = rows.filter { it.options.isNotEmpty() }
        val answered = objective.count { selections[it.key] != null }
        return answered to objective.size
    }

    fun initialSelections(): Map<String, String> = buildMap {
        rows.forEach { row ->
            row.options.firstOrNull { it.selected }?.let { put(row.key, it.valueId) }
        }
    }

    fun initialSubjectiveTexts(): Map<String, String> = buildMap {
        rows.forEach { row ->
            if (row.isSubjective && row.initialSubjectiveText.isNotBlank()) {
                put(row.key, row.initialSubjectiveText)
            }
        }
    }

    fun initialComments(): Map<String, String> = buildMap {
        panels.forEach { panel ->
            if (panel.initialComment.isNotBlank()) put(panel.pjmbmcbId, panel.initialComment)
        }
    }

    /**
     * 「一键优秀」：每一行都选第一个「优秀」选项（找不到时退回 95 分档，再退回第一项）。
     * 只生成选择映射，不涉及评语，也不提交。
     */
    fun excellentSelection(): Map<String, String> = buildMap {
        rows.forEach { row ->
            if (row.options.isEmpty()) return@forEach
            val best = row.options.firstOrNull { it.label.contains("优秀") || it.score == "95" }
                ?: row.options.first()
            put(row.key, best.valueId)
        }
    }
}
