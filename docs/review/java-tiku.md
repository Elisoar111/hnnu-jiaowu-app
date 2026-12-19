# Java 程序设计教程题库（内置）

来源：`C:\Users\44516\Downloads\Documents\《Java 程序设计教程》综合练习题库.docx`（731 段）。

## 产物

- 资产：`app/src/main/assets/review/java_programming_tutorial.json`
- 题库名：`Java程序设计教程`（与 `BundledBanks.SPECS` 的 bankName 逐字一致）
- 共 434 题：单项选择题 226（ids `1`..`226`）、判断题 68（ids `j1`..`j68`）、填空题 140（ids `f1`..`f140`）
- 每条字段：id / type / stem / options / answer / chapter / explanation / source / tags

## 转换规则

- 单项选择题：题干去题号，选项由 `A．…  B．…` 一行按字母标记切开，answer 为字母。
- 判断题：映射为 `type: single` + `options: ["正确", "错误"]`，`√ → "A"`, `× → "B"`。
- 填空题：`type: "fill"`，`options: []`，`answer` 为文字答案（保留原样，仅 trim）。
- chapter 按题型分组：单项选择题 / 判断题 / 填空题；source 统一《Java 程序设计教程》综合练习题库。

## 填空题规则（新）

- `ReviewQuestion.TYPE_FILL = "fill"`，`isFill`；`normalizeType` 认 `fill` / 含「填空」/ `3`。
- `validate()`：fill 分支跳过 options 2..8 校验，只要求 answer 非空。
- 判分：`judgeAnswer` 对 fill 走 `fillAnswerMatches(expected, userAnswer)`。
- `normalizeFillAnswer`：全角→半角、转小写、去掉所有空白。
- `acceptedFillAnswers`：除标准答案外还接受括号内备选（OAK（Oak）→ Oak）、去括号备注的主答案（OAK（Oak）→ OAK；main()（main）→ main()）、引号内容（大括号"{}"→{}）、顿号/逗号分隔逐段（static、abstract、final）。
- UI：QuestionCard 对 fill 渲染 GlassTextField 输入框（onFillChange → session.setFillAnswer），答案条显示原文本答案。练习会话 `setFillAnswer` 写入文本、`canAutoAdvance` 对 fill 不自动跳。

## 内置与计数

- `BundledBanks.SPECS` 追加 `Spec("review/java_programming_tutorial.json", "Java程序设计教程", 434)`；TOTAL_QUESTION_COUNT 现为 1493（五项之和）。
- `BundledBanksTest` 与 `DemoBankAssetTest` 的 4/1059 断言同步更新为 5/1493。
- 新增 `JavaBankAssetTest.kt`：资产可解析、题数/章节数/题型分布、填空规则单测。

## 章节练习 UI（2026-12-16 改造）

- 两栏「题型 → 分组」：左栏 = 题型列表（全部章节 + 各题型），右栏 = 当前题型的分组。
- 分组规则：按原始顺序（DB rowid）每 50 题一组（`QuestionGrouping.kt`：`QUESTION_GROUP_SIZE = 50`、`buildQuestionGroups`）。226 道单选 → 5 组（第 1–50 … 第 201–226 题）；68 道判断 → 2 组；140 道填空 → 3 组；≤50 题的题型右侧直接显示「全部 N 题」。
- 选择状态：selectedGroupKeys（`QuestionGroup.key = "章节|index"`）；`PracticeLaunch.questionIds` + `ReviewDatabase.pickQuestions(qids=...)` 按 qid 白名单过滤。
- 已在 MuMu 模拟器（127.0.0.1:7555）实测：展开 → 选「单项选择题」→ 右侧 5 组；点第 1–50 题 → 当前选择：已选 1 组（50 题）/ 开始练习（50 题）；再点第 51–100 题 → 已选 2 组（100 题）。
- 截图：docs/design/2026-12-16-chapter-practice-groups.png


## UI 美化（2026-12-16，参照 apple-design HIG）

- 左栏做成带边框的侧栏面板：`ChapterTypeItem`，行高 ≥44dp，选中态左侧主色竖条 + 加粗；「全部章节」置顶。
- 右栏加组头「N 组 · 共 M 题」、提示「按题目顺序，每 50 题一组」；分组 chip 用 `GlassFilterChip`（加 `modifier` 参数与 `contentAlignment = CenterStart`），`heightIn(min = 44.dp)`，选中前加 `✓ `；底部「全选本类」链接。
- 引导文案「先选题型，再看它的分组」「每 50 题一组 · 不选 = 全部章节」；底部「当前选择：…」+ 选中后的「清空」按钮。
- 截图：docs/design/2026-12-16-chapter-practice-groups-polished.png / …-selected.png
- MuMu 实测：点单项选择题→5组；点第 1–50 题→已选 1 组（50 题）且 chip 显示 ✓；全选本类→当前选择：单项选择题（226 题）；清空→全部章节（434 题）。


## 最终修整（2026-12-16，按用户红线反馈）

- 删掉：标题行里的「全部章节 · 434 题」范围摘要、「全选本类」、「当前选择：…（N 题）」行（含「清空」）。
- 修 bug：点左栏题型会把该题型的全部分组设为已选（`selectedGroupKeys = questionGroups[name].orEmpty().map { it.key }.toSet()`），`activeChapter` 同步；「全部章节」只在 `validGroupKeys.isEmpty()` 时高亮，不再与已选题型同时高亮；点「全部章节」清空并 `activeChapter = null`。
- 分组列表从 FlowRow 胶囊改为竖向 `Column`，每行一个 `ChapterTypeItem`（第 1–50 题 / 50 …），一行一行往下。
- MuMu 实测：点「填空题」→ 3 组·共 140 题、顺序练习·填空题、开始练习（140 题）；点「第 101–140 题」→ 已选 2 组、开始练习（100 题）；点「全部章节」→ 全部章节、开始练习（434 题）。
- 截图：docs/design/2026-12-16-chapter-practice-groups-final.png


## 再精简（m00560 截图圈出）

- 删掉：整段引导「先选题型，再看它的分组 / 每 50 题一组 · 不选 = 全部章节」；左栏「全部章节 434」项；右栏组头「判断题 · 2 组 · 共 68 题」与「按题目顺序，每 50 题一组」。
- 现在展开即左栏 3 个题型（判断题 68 / 单项选择题 226 / 填空题 140），右栏直接一行一行列出该题型的分组。
- 点击题型=全选该题型全部分组（再次点同一题型=toggle 回全部章节）；初始无选择时底部为「顺序练习 · 全部章节 / 开始练习 434 题」。
- 复测：点填空题→3 组（第 1–50/51–100/101–140，y=721/842/963）；再点填空题→全部章节 434 题；点单项选择题→5 组。
- 截图：docs/design/2026-12-16-chapter-practice-groups-clean.png


## 恢复「全部章节」（m00576）

- 左栏重新加入「全部章节」项（count = ov.total）。选中「全部章节」时 (`activeChapter == null`) 右栏留空（不显示任何分组）。
- 点「全部章节」→ selectedGroupKeys = emptySet(), activeChapter = null → 底部 顺序练习 · 全部章节 / 开始练习（434 题），右栏无内容。
- 点某个题型 → 该题型全部分组选中；再点同题型 → 回全部章节。
- MuMu 复测：展开初始 = 全部章节 434 / 判断题 68 / 单项选择题 226 / 填空题 140，右侧无「第…题」；点单项选择题 → 5 组；点全部章节 → 回 434 题、右侧无内容。
- 截图：docs/design/2026-12-16-chapter-practice-groups-all-chapters.png


## 默认不全选（m00594）

- 点题型只切到该题型（activeChapter=name）并清空 selectedGroupKeys，不再默认把该题型的所有分组全选。
- selectionLabel：validGroupKeys 非空→groupSelectionLabel；否则 activeChapter ?: 全部章节。
- selectedCount：validGroupKeys 非空→按组计；activeChapter!=null→该题型题数；否则全库题数。scopeChapters 同步用于 launch.chapters。
- active 判定：全部章节 = activeChapter == null；题型 = name == activeChapter。
- 实测：点填空题→3组显示、底部「顺序练习 · 填空题 / 开始练习（140 题）」（分组不预选）；点第1–50题→已选1组50题；点第51–100题→已选2组100题；点全部章节→434题。


## 全部章节右侧汇总（m00610）

- 全部章节右侧显示「全部题型 · 共 434 题」+ 全部题型的分组汇总列表：判断题 · 第 1–50 题/第 51–68 题、单项选择题 · 第 1–50…第 201–226 题、填空题 · 第 1–50/51–100/101–140 题（带题型前缀）。
- 点击这些汇总分组可直接选中该组；全部章节 active 条件改为 activeChapter==null && validGroupKeys.isEmpty()。
- MuMu 实测：初始展开 = 全部章节 434 且右栏显示 10 个汇总分组；点单项选择题·第1–50题→已选1组/开始练习50题。
- 截图：docs/design/2026-12-16-chapter-practice-groups-all-summary.png


## 全部章节右侧按题型合并（m00623）

- 「全部章节」右侧不再列 10 个分组，而是合并成 3 个题型选项：单项选择题 226 / 判断题 68 / 填空题 140（标题「全部题型 · 共 434 题」）。
- 选择其中一个题型 = 选择那一类题型：`activeChapter = name; selectedGroupKeys = emptySet()` → 右侧切到该题型的 5/2/3 个分组；底部「顺序练习 · 单项选择题 / 开始练习（226 题）」。
- MuMu 实测：展开初始右栏 3 个题型；点「单项选择题」→ 5 组、开始练习 226 题。
- 截图：docs/design/2026-12-16-chapter-practice-groups-merged-types.png

## 答案复核与解析（2026-12-19）

- 逐题复核 434 道题的答案（单选 226、判断 68、填空 140），并按题补写 `explanation`，现在 434 题解析均非空。
- 修正第 92 题：源 docx 答案键标为 D，但 `return` 语句的正确语法是 A（`return 表达式;`）；题库 JSON 已改为 `answer: "A"`。
- 对旧版本已导入 Java 题库的安装，新增一次性原地内容补丁（`BundledBanks.syncImportedContent` → `ReviewDatabase.patchImportedQuestionContent`）：只补齐空解析，并在原答案与原题干都匹配时订正第 92 题；不删除题目，不覆盖用户自己写的解析，不动 records / wrong_book / favorites。
