# 第二课堂 API 作用调查（逐条核实版）

> 站点：https://ekta.hnnu.edu.cn ｜ App：`com.hnnujw.course`
> **调查方法**：站点前端打成 356 个 chunk，每个接口在 chunk 里都有调用点；逐条提取 ①HTTP 方法 ②调用时传入的参数键名 ③调用处附近的站点提示文案（成功提示、校验提示、确认弹窗），据此判定它实际做什么，而不是按路径猜。
> 原始证据：`docs/.api-signals.json`（每条的调用点文件、方法、入参、文案）
> 图例：**✅ 已接入** = App 里已在调用（作用取自 App 代码）｜**⬜ 未接入** = App 没调用
> 注意：入参里混有压缩后的组件变量名（`load`、`HH` 之类），只看业务字段；「文案」是站点界面原文，最能说明用途。

## 一、模块概览

| 模块 | 接口数 | 已接入 |
| --- | --- | --- |
| 活动 | 73 | 14 |
| 思政 | 31 | 0 |
| 学生 | 25 | 7 |
| 信用分 | 17 | 0 |
| 字典 | 17 | 3 |
| 学时项目 | 11 | 3 |
| 消息 | 10 | 4 |
| 实践基地 | 8 | 0 |
| 公告 | 4 | 0 |
| 竞赛申报 | 4 | 0 |
| 签到 | 3 | 0 |
| 首页 | 1 | 0 |
| 预警 | 1 | 0 |
| 志愿签到 | 1 | 0 |

合计 **206** 条，已接入 31 条。

## 二、逐条作用


### 活动（73 条）

- ⬜ `/activity/addNotice` — **组织者给活动发通知（content 正文 + activityId）**
  - `POST` ｜ 入参 `activityId, close, QZ7o` ｜ 文案「发布成功」「内容不能为空」
- ⬜ `/activity/audit` — **审核活动申请：通过/驳回，可发学时、指定指导教师（id,status,hours,guidanceList,auditRemark）**
  - `POST` ｜ 入参 `status, guidanceList, hours, auditRemark` ｜ 文案「该申请已被通过」「该申请已被驳回」
- ⬜ `/activity/audit/enroll` — **组织者批量审核报名：通过或驳回并填理由（applyList,status,rejectReason）**
  - `POST` ｜ 入参 `applyList, activityId, openMember` ｜ 文案「驳回成功」
- ⬜ `/activity/audit/list` — **待审核活动列表（分页）**
  - `GET`
- ⬜ `/activity/auditOld` — **审核活动申请（旧版接口，入参同上）**
  - `POST` ｜ 入参 `status, guidanceList, hours, auditRemark` ｜ 文案「该申请已被通过」「该申请已被驳回」
- ⬜ `/activity/comment/add` — **发布活动评价：星级、评价标签、正文（comments,starScore,appraiseTag,parentId，支持回复）**
  - `POST` ｜ 入参 `comments, activityId, parentId, starScore, appraiseTag` ｜ 文案「评论成功」「内容不能为空」
- ⬜ `/activity/comment/delete` — **删除自己发的评论/评价**
  - `POST` ｜ 入参 `logIndexChange` ｜ 文案「删除成功」
- ⬜ `/activity/comment/list` — **活动评价列表（分页，可按评价标签筛）**
  - `GET` ｜ 入参 `appraiseTag, activityId`
- ⬜ `/activity/comment/tag/list` — **评价标签字典（打分维度）**
  - `GET` ｜ 入参 `activityId, appraiseTag`
- ⬜ `/activity/completeReport/detail` — **查看活动完结报告详情（activityId）**
  - `GET` ｜ 入参 `activityId, Qd1p`
- ⬜ `/activity/completeReport/detail_3_0_1` — **查看活动完结报告详情（3.0.1 新版）**
  - `GET` ｜ 入参 `activityId, pE8r`
- ⬜ `/activity/delete` — **删除活动（带确认弹窗，可看拒绝理由）**
  - `POST` ｜ 文案「查看理由」「重新编辑」「我知道了」
- ⬜ `/activity/detail/manger` — **活动详情——组织者/管理端视角（含审核信息）**
  - `GET`
- ✅ `/activity/detail/non-member` — **活动详情——未报名者视角**
  - `GET` ｜ 入参 `activityTeam, submitActivity`
  - App 侧用法：活动详情（未参加）
- ✅ `/activity/detail/participant` — **活动详情——已报名/参加者视角（含签到入口）**
  - `GET`
  - App 侧用法：活动详情（我参加）
- ⬜ `/activity/draft/delete` — **删除暂存（草稿）活动**
  - `POST` ｜ 入参 `status, remind, activityId` ｜ 文案「提醒成功」「查看理由」「重新编辑」
- ⬜ `/activity/draft/edit` — **编辑草稿活动：拉取回填数据**
  - `GET` ｜ 文案「任意位置」「固定位置」
- ⬜ `/activity/draft/edit/non-member` — **编辑草稿活动（未参加者模板视角）**
  - `GET` ｜ 文案「任意位置」「固定位置」
- ⬜ `/activity/draft/establish` — **保存/提交草稿活动（name,type）**
  - `POST`
- ⬜ `/activity/draft/my-list` — **我的草稿箱列表**
  - `GET` ｜ 入参 `temporaryClick, getTemporary` ｜ 文案「当前活动模板你不在此组织中，活动不可编辑！」
- ⬜ `/activity/edit` — **编辑活动：拉取回填数据**
  - `GET`
- ⬜ `/activity/edit/non-member` — **编辑活动（未参加者视角回填）**
  - `GET`
- ⬜ `/activity/edit/non-member_3_0_1` — **编辑活动（未参加者视角回填，3.0.1）**
  - `GET` ｜ 文案「任意位置」「固定位置」
- ⬜ `/activity/edit_3_0_1` — **提交活动编辑（3.0.1 新版，带 flowTemplateId 审批流）**
  - `POST` ｜ 入参 `flowTemplateId`
- ⬜ `/activity/enroll/cancel/audit` — **组织者审核「取消报名」申请（applyList,rejectReason）**
  - `POST` ｜ 入参 `applyList, rejectReason, status, activityId, openMember` ｜ 文案「驳回成功」
- ⬜ `/activity/enroll/cancel/audit/list` — **取消报名待审核列表（分页）**
  - `GET`
- ⬜ `/activity/enroll/cancel/clean` — **删除已取消的报名记录（清理名单）**
  - `POST` ｜ 入参 `applyId, deleteShow, status, remind, activityId` ｜ 文案「是否确认删除？」「删除本条暂存内容」「提醒成功」
- ⬜ `/activity/enroll/cancel/member/list` — **已取消报名的成员列表（分页，可按姓名搜）**
  - `GET` ｜ 入参 `status, searchName`
- ✅ `/activity/enroll/cancel/person` — **学生申请取消报名（不足 1 小时不可取消；需审核时提交理由）**
  - `POST` ｜ 入参 `applyInfo, countTime` ｜ 文案「报名取消申请已提交，等待审核」「已成功取消报名」「收藏模块正在升级筹备中~」
  - App 侧用法：取消报名
- ⬜ `/activity/enroll/material/submit` — **提交报名材料（personMaterial）**
  - `POST` ｜ 入参 `activityId, personMaterial, download, getmaterial` ｜ 文案「提交成功」
- ⬜ `/activity/enroll/member/list` — **报名成员列表（分页，status/searchName 筛选）**
  - `GET` ｜ 入参 `status, searchName`
- ⬜ `/activity/enroll/member/list/noPage` — **报名成员全量列表（不分页，供勾选/导出）**
  - `GET` ｜ 入参 `status, applyAdpot, applyList, relationId, activityId, applyEject`
- ✅ `/activity/enroll/person` — **个人报名（含填写材料 personMaterial）**
  - `POST` ｜ 入参 `personMaterial, openVote, openJoin`
  - App 侧用法：个人报名
- ⬜ `/activity/enroll/team` — **团队报名（团队名、队徽、成员）**
  - `POST` ｜ 入参 `teamName, teamAvatar, teamMembers, deleteMember` ｜ 文案「团队头像」
- ⬜ `/activity/establish` — **发布活动（全量表单；校验报名截止早于开始）**
  - `POST` ｜ 入参 `keyword, setAdmin, getOrganiziton` ｜ 文案「温馨提示」「知道了」「报名截止时间必须在活动开始时间之前 」
- ⬜ `/activity/establish-new_3_0_1` — **发布活动（3.0.1 新版，走流程模板）**
  - `POST` ｜ 入参 `status`
- ⬜ `/activity/establish/material` — **配置报名需填材料（字段名/类型/是否必填/是否团队字段）**
  - `POST` ｜ 入参 `activityId, materialList, filedName, filedType, isRequired, isTeam` ｜ 文案「提交成功」「请填写完毕」
- ⬜ `/activity/like` — **点赞/取消点赞活动**
  - `POST` ｜ 入参 `isLike, activityId, close, getRoot, getRoots` ｜ 文案「点赞成功」「取消成功」
- ⬜ `/activity/list` — **活动列表（分页，可按分类、排序筛选）**
  - `GET` ｜ 入参 `classifyId, sortType`
- ⬜ `/activity/material/define/detail` — **报名材料定义详情**
  - `GET` ｜ 入参 `activityId, materialId, remind, getSearch` ｜ 文案「提醒成功」
- ⬜ `/activity/material/define/list` — **报名材料定义列表**
  - `GET` ｜ 入参 `materialListClick, getTeam, activityId, materialId, isTeam` ｜ 文案「该条已提交」「请填写」
- ✅ `/activity/material/list` — **报名需填写的材料清单（含是否已提交、团队字段）**
  - `GET` ｜ 入参 `activityId, materialId, isTeam, materialListChange, Addsubmit` ｜ 文案「该条已提交」「请填写」「请上传」
  - App 侧用法：报名需填材料
- ⬜ `/activity/material/modify` — **管理材料收集：关闭/恢复收集、驳回材料（理由≤50 字）**
  - `POST` ｜ 入参 `status, addBack, materBack, download` ｜ 文案「材料已关闭收集」「材料已恢复收集」「驳回理由最多50个字」
- ⬜ `/activity/material/submit/list` — **查看指定人员/团队提交的材料**
  - `GET` ｜ 入参 `activityId, personId, teamPhoto` ｜ 文案「正在上传...」
- ⬜ `/activity/member/identity` — **查我在该活动中的身份（成员/队长等）**
  - `GET` ｜ 入参 `activityId` ｜ 文案「签到/签退成功」
- ⬜ `/activity/member/list` — **活动成员列表**
  - `GET` ｜ 入参 `deleteVote, activityId, userIds, handleType, getVotelist` ｜ 文案「投票成功」
- ⬜ `/activity/member/person-list` — **活动个人成员列表（分页）**
  - `GET`
- ⬜ `/activity/member/teams` — **活动团队列表（分组查看成员）**
  - `GET` ｜ 入参 `switchTabItem, addTab, removeTab`
- ✅ `/activity/my-cancel-list` — **我取消报名的活动**
  - 入参 `applyStatus`
  - App 侧用法：我取消的活动
- ✅ `/activity/my-list` — **我报名的活动（可按状态、身份筛）**
  - `GET` ｜ 入参 `status, identity`
  - App 侧用法：我报名的活动
- ✅ `/activity/noticeList` — **活动须知/公告列表（分页）**
  - `GET` ｜ 入参 `activityId`
  - App 侧用法：活动须知
- ⬜ `/activity/other-list` — **他人的活动参与列表（按 userId）**
  - `GET` ｜ 入参 `userId`
- ⬜ `/activity/placement` — **设置活动名次（评比类节目）**
  - `POST` ｜ 入参 `activityId` ｜ 文案「提醒成功」「查看理由」「重新编辑」
- ⬜ `/activity/player/add` — **添加参赛选手/节目（player）**
  - `POST` ｜ 入参 `activityId, userIds, handleType, getVotelist, checkALlSelect`
- ⬜ `/activity/processing/list` — **我进行中的活动列表**
  - `GET` ｜ 入参 `typeClick, watch, gwtU`
- ⬜ `/activity/query/work` — **查看作业（旧版接口，返回正文与附件）**
  - `GET` ｜ 入参 `activityId, Ufgn`
- ✅ `/activity/query/work_3_0_1` — **查看我的作业（正文+附件+星级）**
  - `GET` ｜ 入参 `activityId, getStar` ｜ 文案「请上传附件」「请填写作业」
  - App 侧用法：查看我的作业
- ⬜ `/activity/report/submit` — **提交活动完结报告（正文、经费、附件）**
  - `POST` ｜ 入参 `activityId, expenses, introduce, attachUrls, attachment` ｜ 文案「请输入活动完结报告」
- ⬜ `/activity/report/submit_3_0_1` — **提交活动完结报告（3.0.1 新版+附件）**
  - `POST` ｜ 入参 `activityId, expenses, introduce, attachment, dkjc` ｜ 文案「请上传附件」「请输入活动完结报告」
- ⬜ `/activity/search/all/list` — **全站搜索活动（按关键词、身份）**
  - `GET` ｜ 入参 `searchName, identity`
- ✅ `/activity/search/list` — **搜索活动（申报页关联活动时使用）**
  - `GET` ｜ 入参 `searchName, getRaleClick, brightenKeyword` ｜ 文案「项目开始日期必须大于本学期开始日期」
  - App 侧用法：申报页关联活动搜索
- ✅ `/activity/sign/count` — **签到统计（应到/实到等）**
  - `GET` ｜ 入参 `qutuo`
  - App 侧用法：签到统计
- ✅ `/activity/sign/in-out` — **签到/签退（扫码或手动，userId）**
  - `POST` ｜ 入参 `userId, message, showCancelButton` ｜ 文案「签到/签退成功」「扫码失败」
  - App 侧用法：签到 / 签退
- ⬜ `/activity/sign/map-in-out` — **地图定位签到/签退**
  - `POST` ｜ 入参 `onShow, onHide, getActivity` ｜ 文案「签到签退成功」
- ✅ `/activity/sign/one/list` — **单场活动的签到签退记录**
  - `POST` ｜ 入参 `userId, activityId` ｜ 文案「暂无签到签退记录！」
  - App 侧用法：单场签到记录
- ⬜ `/activity/sign/repair` — **组织者给未签到人员批量补签**
  - `POST` ｜ 入参 `activityId, userIds, setVoteSub` ｜ 文案「补签成功~」「暂未选择需要补签人员~」
- ⬜ `/activity/sign/switch` — **开关活动的签到功能/地图签到**
  - `POST` ｜ 入参 `handleType, activityId, mapClockFlag, deleteAcitivity, OpenshowVote` ｜ 文案「确定要删除该活动吗？」「删除成功」
- ⬜ `/activity/singer/add` — **设置活动协管员**
  - `POST` ｜ 入参 `activityId, userIds, handleType, setSingerSub` ｜ 文案「已成功设置协管员！」「取消成功」
- ⬜ `/activity/singer/list` — **活动协管员列表**
  - `GET` ｜ 入参 `OpenshowSinger, getSingerList`
- ✅ `/activity/submit/work_3_0_1` — **提交/修改作业（正文≤300 字 + 附件）**
  - `POST` ｜ 入参 `activityId, introduce, attachUrls, attachment` ｜ 文案「请填写作业」「记得交作业哟~」
  - App 侧用法：提交 / 修改作业
- ⬜ `/activity/team-merber/list` — **活动团队成员列表**
  - `GET` ｜ 入参 `checkSelectAuditing`
- ⬜ `/activity/vote` — **给选手/节目投票**
  - `GET` ｜ 入参 `openJoin, votemember, activityId, playerId, playerType, eMNC` ｜ 文案「投票成功」
- ⬜ `/activity/vote/info` — **投票详情（票数、我的投票）**
  - `GET` ｜ 入参 `openJoin, votemember, activityId, playerId, playerType, eMNC` ｜ 文案「投票成功」

### 思政（31 条）

- ⬜ `/ideology/advanced/detail` — **思政·先进典型详情**
  - `GET`
- ⬜ `/ideology/advanced/enroll` — **报名先进典型评选（作品描述、海报、附件）**
  - `POST` ｜ 入参 `desc, logo, attachment` ｜ 文案「请上传海报」「请上传附件」「请对作品进行描述」
- ⬜ `/ideology/advanced/enroll/cancel` — **撤销先进典型报名**
  - `POST` ｜ 入参 `modifyStudio, goShowProjeft, showDelte` ｜ 文案「撤销成功」「是否确认删除？」「删除成功」
- ⬜ `/ideology/advanced/enroll/delete` — **删除先进典型报名记录**
  - `POST` ｜ 入参 `message, logIndexChange` ｜ 文案「删除成功」「查看理由」「重新编辑」
- ⬜ `/ideology/advanced/enroll/modify` — **修改先进典型报名材料**
  - `POST` ｜ 入参 `desc, logo, attachment, o8qh` ｜ 文案「上传附件」
- ⬜ `/ideology/advanced/enroll/vote` — **给先进典型作品投票**
  - `POST` ｜ 入参 `Fb2E` ｜ 文案「投票成功」
- ⬜ `/ideology/advanced/list` — **先进典型列表（studio/接收状态筛选）**
  - `GET` ｜ 入参 `studiolist, receiveYes, JQHQ` ｜ 文案「确认成功」
- ⬜ `/ideology/advanced/my-detail` — **我的先进典型报名详情**
  - `GET` ｜ 入参 `desc, logo, attachment`
- ⬜ `/ideology/advanced/my-list` — **我的先进典型报名列表（可撤销）**
  - `GET` ｜ 文案「是否确定撤销报名?」「撤销成功」
- ⬜ `/ideology/life/attend/confirm` — **确认参加思政·生活类活动（含会议地点、开始时间）**
  - `POST` ｜ 入参 `d6yn, backgroundImage` ｜ 文案「确认成功」「开始时间：」「会议地点：」
- ⬜ `/ideology/life/detail` — **思政·生活类活动详情**
  - `GET` ｜ 入参 `TransferDom, XHeader, XButton`
- ⬜ `/ideology/life/list` — **思政·生活类活动列表**
  - `GET` ｜ 文案「确认成功」
- ⬜ `/ideology/life/my-list` — **我参加的生活类活动**
  - `GET`
- ⬜ `/ideology/politics/activity/list` — **政治学习活动列表（按分类/排序）**
  - `GET` ｜ 入参 `classifyId, sortType`
- ⬜ `/ideology/politics/activity/my-list` — **我参加的政治学习活动**
  - `GET` ｜ 入参 `status`
- ⬜ `/ideology/politics/apply` — **提交政治学习/团组织申请（identityData）**
  - `GET` ｜ 入参 `identityData`
- ⬜ `/ideology/politics/apply/info` — **政治学习申请详情**
  - `GET` ｜ 入参 `N38a, TransferDom`
- ⬜ `/ideology/politics/indexSearch` — **政治学习首页搜索（keyword）**
  - `GET` ｜ 入参 `keyword, A85T`
- ⬜ `/ideology/politics/my-info` — **我的政治学习信息（所属党/团组织、申请详情）**
  - `GET` ｜ 入参 `Vapo, XHeader, XButton, organizationId, applyDetail, created`
- ⬜ `/ideology/politics/organization/list` — **党团组织列表（选择团组织/党组织）**
  - `GET` ｜ 入参 `openOrganization, changeOrganization` ｜ 文案「请选择团组织」「请选择党组织」「请上传附件」
- ⬜ `/ideology/politics/transform/add` — **提交组织关系转接申请（标题、内容、附件）**
  - `POST` ｜ 入参 `transformInfo, attachment` ｜ 文案「请上传附件」「请输入内容」「请输入标题」
- ⬜ `/ideology/politics/transform/info` — **组织关系转接详情**
  - `GET` ｜ 入参 `BkSC, Do7l`
- ⬜ `/ideology/studio/detail` — **思政工作室详情**
  - `GET`
- ⬜ `/ideology/studio/enroll` — **报名思政工作室（作品描述+附件）**
  - `POST` ｜ 入参 `desc, attachment, Xrph, hcHF` ｜ 文案「请上传附件」「请对作品进行描述」「请输入内容」
- ⬜ `/ideology/studio/enroll/cancel` — **撤销思政工作室报名**
  - `POST` ｜ 入参 `modifyStudio, goShowProjeft, showDelte` ｜ 文案「撤销成功！」「是否确认删除？」「删除成功！」
- ⬜ `/ideology/studio/enroll/delete` — **删除思政工作室报名**
  - `POST` ｜ 入参 `message, logIndexChange` ｜ 文案「删除成功！」「查看理由」「重新编辑」
- ⬜ `/ideology/studio/enroll/modify` — **修改思政工作室报名材料**
  - `POST` ｜ 入参 `desc, attachment, ZFlY` ｜ 文案「修改成功」「请上传附件」「请填写内容」
- ⬜ `/ideology/studio/excellence/detail` — **思政工作室优秀作品详情**
  - `GET` ｜ 入参 `msrc, src, MDWI`
- ⬜ `/ideology/studio/list` — **思政工作室列表**
  - `GET` ｜ 入参 `receiveYes, JQHQ` ｜ 文案「确认成功」
- ⬜ `/ideology/studio/my-detail` — **我的思政工作室报名详情（报名成功/待审核）**
  - `GET` ｜ 入参 `c5Oo, fe4w` ｜ 文案「报名成功」「作品已提交成功，等待管理员审核」
- ⬜ `/ideology/studio/my-list` — **我的思政工作室报名列表（可撤销）**
  - `GET` ｜ 文案「是否确定撤销报名？」「撤销成功！」

### 学生（25 条）

- ✅ `/student/achievement/by-classify-list` — **按模块分类的积分明细**
  - `GET` ｜ 入参 `unique`
  - App 侧用法：按分类的积分
- ✅ `/student/achievement/by-term-list` — **按学期的积分明细**
  - `GET` ｜ 入参 `bqnK, cS1t`
  - App 侧用法：按学期的积分
- ✅ `/student/achievement/detail` — **学分总览（我的/全校对比 max、userValue、schoolValue）**
  - `GET` ｜ 入参 `max, userValue, schoolValue`
  - App 侧用法：成绩单 / 学分总览
- ✅ `/student/achievement/detail-app` — **学分总览（App 端版本）**
  - `GET` ｜ 入参 `max, userValue, schoolValue`
  - App 侧用法：模块积分明细
- ✅ `/student/achievement/rank` — **积分排行榜（按等级 level 分档）**
  - `GET` ｜ 入参 `level`
  - App 侧用法：排行榜
- ✅ `/student/achievement/self/rank` — **我的排名（含等级区间）**
  - `GET` ｜ 入参 `level, getLevel, showLevel, showAll`
  - App 侧用法：我的排名
- ⬜ `/student/major/apply` — **提交转专业申请（院系、专业、班级、原因）**
  - `POST` ｜ 入参 `openSchool, getCampus` ｜ 文案「请填写申请原因」「请选择班级」「请选择专业」
- ⬜ `/student/major/apply/detail` — **转专业申请详情**
  - `GET` ｜ 入参 `D1eD`
- ⬜ `/student/major/apply/edit` — **修改转专业申请**
  - `POST` ｜ 入参 `detailData` ｜ 文案「请填写申请原因」「请选择班级」「请选择专业」
- ⬜ `/student/my-info` — **我的资料（可改手机号、头像等）**
  - `GET` ｜ 入参 `editMobile, mobile, toChangeMobile, Z58W, dVSE` ｜ 文案「修改手机号」「是否确定修改您的手机号，将作为您找回密码使用。」
- ⬜ `/student/personal-rewards-penalties` — **个人奖惩记录**
  - `GET` ｜ 入参 `a6Hp, XHeader, hourDataPlaceholder, Datetime`
- ⬜ `/student/photo/update` — **上传/更新校园卡照片（cardPhoto）**
  - `POST` ｜ 入参 `cardPhoto, deleteImage, max, userValue`
- ⬜ `/student/query/user` — **按身份查询用户（身份码登录）**
  - `GET` ｜ 入参 `identity`
- ⬜ `/student/scan/achievement/detail` — **扫码查看某人的学分详情（schoolId,userId）**
  - `GET` ｜ 入参 `schoolId, userId, cardPhoto, girl, HnjR`
- ⬜ `/student/scan/achievement/radar` — **扫码查看某人的能力雷达图**
  - `GET` ｜ 入参 `schoolId, userId`
- ⬜ `/student/user/is-receive` — **设置是否接收通知/消息**
  - `POST` ｜ 入参 `isReceive, myInforData, editMobile, mobile` ｜ 文案「修改手机号」「是否确定修改您的手机号，将作为您找回密码使用。」
- ✅ `/student/user/my-info` — **我的账号信息**
  - `GET`
  - App 侧用法：我的信息（含 collegeId）
- ⬜ `/student/user/my-person-info` — **我的个人资料（政治面貌、民族、专业等）**
  - `GET` ｜ 入参 `cropAvatar` ｜ 文案「共青团员」「中共党员」「其他党派」
- ⬜ `/student/user/transcript` — **成绩单（scoreStatus 控制是否含分数）**
  - `GET` ｜ 入参 `scoreStatus`
- ⬜ `/student/user/update-info` — **修改个人资料（政治面貌、性别、民族、专业）**
  - `POST` ｜ 入参 `politics, getNationList, showMajorName` ｜ 文案「共青团员」「中共党员」「其他党派」
- ⬜ `/student/user/update-mobile` — **换绑手机号（旧号+验证码+新号）**
  - `POST` ｜ 入参 `oldMobile, countryCode, code, newMobile, YABy` ｜ 文案「手机号码已更改！」「请填写新手机号」「请填写验证码」
- ⬜ `/student/user/update-person-tag` — **修改个人标签（personTag）**
  - `POST` ｜ 入参 `personTag`
- ⬜ `/student/user/update-pwd` — **修改密码（旧密码+新密码两次）**
  - `POST` ｜ 入参 `oldPwd, newPwd, newPwdRepeat` ｜ 文案「密码已更改，请重新登陆！」「两次密码输入不一致」「请确认新密码」
- ⬜ `/student/voluntary/my/info` — **我的志愿信息（学时单位、头像）**
  - `GET` ｜ 入参 `dsHR, schoolHourunit, myAvatar`
- ⬜ `/voluntary/team/my-detail` — **我所在志愿团队详情（启用/取消招募）**
  - `GET` ｜ 入参 `enableRecruit, teamId, openRecruit` ｜ 文案「是否取消招募」「取消成功」「是否启用招募」

### 信用分（17 条）

- ⬜ `/credit/user/appeal-list` — **信用分申诉列表（可按姓名搜）**
  - `GET` ｜ 入参 `searchName`
- ⬜ `/credit/user/appeal/audit` — **审核信用分申诉（可通过/驳回并恢复学时）**
  - `POST` ｜ 入参 `applyList, status, isRecoverHours, setAuditing` ｜ 文案「审核成功」「批量超过限制,已为您默认选择前200条」
- ⬜ `/credit/user/appeal/audit/list` — **信用分申诉审核列表**
  - `GET`
- ⬜ `/credit/user/appeal/detail` — **信用分申诉详情**
  - `GET` ｜ 入参 `modifyProject, FOOq` ｜ 文案「申请时间」
- ⬜ `/credit/user/appeal/member/list` — **申诉相关人员列表**
  - `GET` ｜ 入参 `relationId, status, searchName`
- ⬜ `/credit/user/appeal/submit` — **提交信用分申诉（需说明内容）**
  - `POST` ｜ 入参 `Y0Rp` ｜ 文案「请简要说明申诉内容」
- ⬜ `/credit/user/blackList/detail` — **黑名单详情（被拉黑提示与理由）**
  - `GET` ｜ 入参 `sourceType, message` ｜ 文案「你已经被拉黑，暂无权限发布哦~」「请输入添加黑名单理由」「操作成功」
- ⬜ `/credit/user/blacklist/add` — **添加黑名单（选人员+原因）**
  - `POST` ｜ 入参 `getType, keyWord` ｜ 文案「添加成功」「请输入原因」「请选择类型」
- ⬜ `/credit/user/blacklist/member/list` — **黑名单成员列表**
  - `GET` ｜ 入参 `searchName`
- ⬜ `/credit/user/blacklist/my/list` — **我管理的黑名单（按类型）**
  - `GET` ｜ 入参 `blacklistType` ｜ 文案「黑名单管理」
- ⬜ `/credit/user/blacklist/relieve` — **解除黑名单（带说明）**
  - `POST` ｜ 入参 `blacklist, auditRemark, openMember` ｜ 文案「操作成功」
- ⬜ `/credit/user/blacklist/relieve/audit` — **审核解除黑名单申请**
  - `POST` ｜ 入参 `applyList, status, cancelrecject` ｜ 文案「审核成功」
- ⬜ `/credit/user/blacklist/relieve/detail` — **解除黑名单申请详情**
  - `GET` ｜ 入参 `applyId, blacklistId, applyInfo, isAdd` ｜ 文案「提交成功」「请填写理由哦~」「确认删除此条？」
- ⬜ `/credit/user/blacklist/relieve/member/list` — **解除黑名单相关人员列表**
  - `GET` ｜ 入参 `searchName`
- ⬜ `/credit/user/blacklist/relieve/submit` — **提交解除黑名单申请（理由+附件）**
  - `POST` ｜ 入参 `blacklistId, applyInfo, applyId, isAdd, getType, keyWord` ｜ 文案「提交成功」「请输入申请理由」
- ⬜ `/credit/user/detail` — **我的信用分详情**
  - `GET`
- ⬜ `/credit/user/list` — **信用分用户列表（可按姓名搜）**
  - `GET` ｜ 入参 `searchName`

### 字典（17 条）

- ⬜ `/dict/activity/choice-sort` — **活动排序方式字典**
  - `GET` ｜ 入参 `myInforData`
- ✅ `/dict/activity/classify/list` — **活动分类字典（支持 parentId 二级）**
  - `GET` ｜ 入参 `parentId, practiceShowBack, getClassify` ｜ 文案「交通费用：」「元、保险费用」
  - App 侧用法：活动分类字典
- ⬜ `/dict/campus/list` — **校区字典**
  - `GET` ｜ 入参 `changeSchool` ｜ 文案「请选择院系」「请选择专业」「请选择班级」
- ⬜ `/dict/class/list` — **班级字典（按专业）**
  - `GET` ｜ 入参 `majorId, changeGrade, My7R` ｜ 文案「转专业」
- ⬜ `/dict/college/list` — **学院/院系字典**
  - `GET` ｜ 入参 `getGrade, getOrganiziton, location`
- ⬜ `/dict/grade/partake/list` — **参与年级字典**
  - `GET` ｜ 入参 `getOrganiziton, location, changeClassify`
- ⬜ `/dict/major/list` — **专业字典（按学院）**
  - `GET` ｜ 入参 `collegeId, changeMajor, openGrade, getClass`
- ⬜ `/dict/organization-list` — **组织列表（发布活动时选主办组织）**
  - `GET` ｜ 入参 `flowTemplateId, temp, dateFormatTime, goReport` ｜ 文案「当前活动模板你不在此组织中，活动不可编辑！」
- ⬜ `/dict/organization/choice-sort` — **组织排序方式字典**
  - `GET`
- ⬜ `/dict/organization/list` — **组织字典（支持 parentId 层级）**
  - `GET` ｜ 入参 `location, changeClassify, parentId`
- ✅ `/dict/project/choice-sort` — **申报项目排序字典**
  - `GET`
  - App 侧用法：申报排序字典
- ⬜ `/dict/school/system-para/credit/list` — **学分系统参数（按 key 取）**
  - `GET` ｜ 入参 `getContent, goRouter`
- ✅ `/dict/school/system-para/list` — **学校系统参数（成员角色、审核人等）**
  - `GET` ｜ 入参 `keyWord, fieldType, valueList, initAuditor` ｜ 文案「安全负责人」「财务负责人」「宣传负责人」
  - App 侧用法：荣誉相关系统参数
- ⬜ `/dict/system-para/list` — **通用系统参数字典**
  - `GET` ｜ 入参 `keyWord, addBack, comments, activityId` ｜ 文案「请至少选一个标签进行评价」「请至少输入5个字~」「评论成功」
- ⬜ `/dict/term/startTime` — **本学期开学时间（日期选择的下限）**
  - `GET` ｜ 入参 `cropAttch` ｜ 文案「正在上传...」
- ⬜ `/dict/user/search/list` — **按姓名/学号搜人（选成员、拉黑等场景）**
  - `GET` ｜ 入参 `keyword, addMember` ｜ 文案「是否确认删除？」
- ⬜ `/dict/user/tag` — **用户标签字典/更新个人标签**
  - `GET` ｜ 入参 `updateTags, personTag`

### 学时项目（11 条）

- ✅ `/project/apply/add_3_0_1` — **提交学时项目申报（起止日期、总结报告、证明材料）**
  - `POST` ｜ 入参 `getTermDate` ｜ 文案「请上传证明材料」「请输入总结报告」「请选择项目结束日期」
  - App 侧用法：提交奖励申报
- ⬜ `/project/apply/delete` — **删除项目申报记录**
  - `POST` ｜ 入参 `logIndexChange` ｜ 文案「删除成功」「申请拒绝理由」「重新编辑」
- ⬜ `/project/apply/info_3_0_1` — **项目申报详情（可编辑态）**
  - `GET` ｜ 入参 `modifyProject, openEditItem, change`
- ⬜ `/project/apply/list/all` — **全部项目申报列表（含他人/待审）**
  - `GET`
- ⬜ `/project/apply/repeal` — **撤销项目申报**
  - `POST` ｜ 入参 `modifyProject, goShowProjeft, showDelte` ｜ 文案「撤销成功」「是否确认删除？」「删除成功」
- ⬜ `/project/apply/update_3_0_1` — **修改项目申报**
  - `POST` ｜ 入参 `getTermDate` ｜ 文案「修改失败」「请上传证明材料」「请输入总结报告」
- ⬜ `/project/audit` — **审核项目申报（通过/驳回、发学时、可带备注）**
  - `POST` ｜ 入参 `status, hours, joinNumber, remark` ｜ 文案「该申请已被通过」「该申请已被驳回」
- ✅ `/project/detail/info` — **项目详情（附件、审核信息）**
  - `GET` ｜ 入参 `cropAttch, url` ｜ 文案「正在上传...」
  - App 侧用法：申报项目详情
- ⬜ `/project/flow/audit` — **按审批流审核项目（多级流程）**
  - `POST` ｜ 入参 `status, hours, joinNumber, remark, openPassconfirm` ｜ 文案「该申请已被通过」「该申请已被驳回」
- ⬜ `/project/list` — **项目列表**
  - `GET` ｜ 入参 `HSOs`
- ✅ `/project/request/list1` — **我的项目申报记录（可撤销）**
  - `GET` ｜ 文案「是否确定撤销申请」「撤销成功」
  - App 侧用法：申报记录

### 消息（10 条）

- ⬜ `/message/chat/follow/add` — **关注用户/动态**
  - `POST` ｜ 入参 `Deleteguanzhu, deleteSquare` ｜ 文案「关注成功！」「取消成功！」「确定删除该动态吗？」
- ⬜ `/message/chat/follow/delete` — **取消关注**
  - `POST` ｜ 入参 `deleteSquare, backClick, subComment` ｜ 文案「取消成功！」「确定删除该动态吗？」「删除成功」
- ⬜ `/message/chat/follow/list` — **我的关注列表**
  - `GET` ｜ 入参 `slot, staticStyle, color`
- ⬜ `/message/chat/follow/search/user` — **按姓名/学号搜索用户（关注用）**
  - `GET` ｜ 入参 `nameOrCode, showNoProject, search, VPDP` ｜ 文案「请输入姓名/学号搜索」
- ⬜ `/message/chat/follow/user/info` — **被关注用户的信息**
  - `GET` ｜ 入参 `HBDx, ZYFQ`
- ⬜ `/message/notice/clean` — **清空通知**
  - `POST` ｜ 入参 `noMore, showNone, status, pullupStatus, pulldownStatus, pulldownConfig` ｜ 文案「清空成功」
- ✅ `/message/notice/list` — **通知列表**
  - `GET`
  - App 侧用法：站内消息列表
- ✅ `/message/notice/read` — **标记通知已读**
  - `POST` ｜ 入参 `Reason, date`
  - App 侧用法：标记单条已读
- ✅ `/message/notice/read-all` — **全部已读**
  - `POST` ｜ 入参 `emptyNotice, noMore, showNone, status` ｜ 文案「确定清空所有通知吗？」「清空成功」
  - App 侧用法：全部已读
- ✅ `/message/notice/un-read-count` — **未读通知数**
  - `GET` ｜ 入参 `readNotice, emptyNotice` ｜ 文案「确定清空所有通知吗？」「清空成功」
  - App 侧用法：未读数

### 实践基地（8 条）

- ⬜ `/site/apply/add` — **申请使用实践基地（理由、使用时间、附件）**
  - `POST` ｜ 入参 `getTermDate, cropAttch` ｜ 文案「请输入申请理由」「请选择使用时间」「正在上传...」
- ⬜ `/site/apply/repeal` — **撤销实践基地申请**
  - `POST` ｜ 入参 `siteId, tbasStatusClick, someLoad`
- ⬜ `/site/detail` — **实践基地详情（可用时段、已用数量）**
  - `GET` ｜ 入参 `useTime, isHas, isChoose, useAmountIn, useAmount, useDate`
- ⬜ `/site/list` — **实践基地列表（按日期查）**
  - `GET` ｜ 入参 `useDate`
- ⬜ `/site/my/apply/detail` — **我的基地申请详情**
  - `GET` ｜ 入参 `img, onChange`
- ⬜ `/site/my/apply/list` — **我的基地申请列表（可撤销）**
  - `GET` ｜ 入参 `status` ｜ 文案「是否确定撤销申请」「撤销成功」
- ⬜ `/site/my/tenancy/list` — **我的基地租用记录**
  - `GET` ｜ 入参 `applyId, getsitedetail, img`
- ⬜ `/site/tenancy/list` — **基地租用记录（按基地+日期）**
  - `GET` ｜ 入参 `siteId, useDate`

### 公告（4 条）

- ⬜ `/announcement/detail` — **公告详情**
  - `GET` ｜ 入参 `tysv, XHeader, filters`
- ⬜ `/announcement/list` — **公告列表**
  - `GET`
- ⬜ `/announcement/list/noPage` — **公告全量列表（首页轮播/签到页用）**
  - `GET` ｜ 入参 `alertSuccess, scan, getBanner` ｜ 文案「签到/签退成功」
- ⬜ `/announcement/read` — **标记公告已读**
  - `POST` ｜ 入参 `tysv, XHeader, filters, dateFormat, isRead, noticeInfor`

### 竞赛申报（4 条）

- ⬜ `/innovate-contest-apply/add` — **提交创新创业竞赛申报（团队、简介、附件）**
  - `POST` ｜ 入参 `teamId, intro, attachment, PELT` ｜ 文案「请上传附件」「请输入项目简介」「请选择团队」
- ⬜ `/innovate-contest-apply/delete` — **删除竞赛申报**
  - `POST` ｜ 入参 `competitionName, message` ｜ 文案「删除成功」「申请拒绝理由」「重新编辑」
- ⬜ `/innovate-contest-apply/info` — **竞赛申报详情（总结报告、附件）**
  - `GET` ｜ 入参 `modifyProject, competitionName, showContent, competitionInfo` ｜ 文案「总结报告」「我知道了」「总结报告说明」
- ⬜ `/innovate-contest-apply/update` — **修改竞赛申报**
  - `POST` ｜ 入参 `teamId, intro, attachment, NRxu` ｜ 文案「请上传附件」「请输入项目简介」「请选择团队」

### 签到（3 条）

- ⬜ `/sign/record` — **位置打卡（提交照片 image）**
  - `POST` ｜ 入参 `image` ｜ 文案「打卡成功」「照片不能为空」「内容不能为空」
- ⬜ `/sign/task/detail` — **打卡任务详情（地址、拖拽范围）**
  - `GET` ｜ 入参 `addresname, draggable`
- ⬜ `/sign/task/list` — **打卡任务列表（按日期）**
  - `GET` ｜ 入参 `dateClick, lqek`

### 首页（1 条）

- ⬜ `/home/page/search` — **首页搜索（关键词）**
  - `GET` ｜ 入参 `watch, searth`

### 预警（1 条）

- ⬜ `/limitWarning/user/warn/list` — **我的预警消息列表（学时不足等提醒）**
  - `GET` ｜ 入参 `loadStudy` ｜ 文案「暂无预警消息」

### 志愿签到（1 条）

- ⬜ `/voluntary-activity-sign-record/sign` — **志愿活动签到（经纬度+时间段）**
  - `POST` ｜ 入参 `activityId, timeSlicingId, longitude, latitude, comutStatus, background` ｜ 文案「打卡成功」「打卡时间  」

## 三、值得优先接入 App 的（按对学生的价值排序）

1. **活动报名名单**：`/activity/enroll/member/list`、`/activity/member/person-list`、`/activity/team-merber/list` —— 组织者/班长看谁报了名
2. **活动评价**：`/activity/comment/add`、`/activity/comment/list`、`/activity/comment/tag/list` —— 五星 + 标签评价，活动结束后用
3. **签到管理**：`/activity/sign/repair`（补签）、`/activity/sign/switch`（开关签到）、`/activity/sign/count`（已有）
4. **学分与排名**：`/student/achievement/rank`、`/student/user/transcript`（成绩单）
5. **站点预警**：`/limitWarning/user/warn/list` —— 学时不足提醒，适合做 App 通知
6. **公告**：`/announcement/list`、`/announcement/detail`、`/announcement/read` —— 站点有公告模块，App 完全没有
7. **志愿签到**：`/voluntary-activity-sign-record/sign`、`/sign/record`（位置打卡，带经纬度）
8. **申报新增**：`/innovate-contest-apply/add`（竞赛）、`/project/apply/add_3_0_1`（已有申报记录但无新增入口给用户自助）
9. **个人资料维护**：`/student/user/update-info`、`/student/user/update-mobile`、`/student/user/update-pwd` —— 现在改资料只能跳网页

## 四、暂不建议接入

- 组织者/管理员类：`/activity/audit*`、`/activity/establish*`、`/activity/draft/*`、`/credit/user/blacklist/*` —— 学生端没有这些权限
- 同一功能的新旧并存：`/activity/auditOld`、`/activity/query/work`、`/activity/submit/work`，优先用 `_3_0_1` 新版

## 五、说明

1. 作用判定属于**静态取证**（调用点代码 + 站点提示语），真实返回结构仍需抓一次响应确认，接入前建议先跑一遍。
2. 站点有拼写错误 `manger`（组织者视角）、`merber`（团队成员），是路径原文，不是笔误。
3. 入参键名来自压缩代码，个别是组件内部变量，仅供参考。
