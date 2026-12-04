# 第二课堂 API 覆盖对照表（含用途标注）


## 三、逐条对照（每条都标注用途）

### 活动（`activity`）— 73 条，已接入 14 条

- ⬜ `/activity/addNotice` — 活动 · 新增活动通知
- ⬜ `/activity/audit` — 活动 · 审核
- ⬜ `/activity/audit/enroll` — 活动 · 报名审核
- ⬜ `/activity/audit/list` — 活动 · 审核列表
- ⬜ `/activity/auditOld` — 活动 · 审核（旧版）
- ⬜ `/activity/comment/add` — 活动 · 评论新增
- ⬜ `/activity/comment/delete` — 活动 · 评论删除
- ⬜ `/activity/comment/list` — 活动 · 评论列表
- ⬜ `/activity/comment/tag/list` — 活动 · 评论标签列表
- ⬜ `/activity/completeReport/detail` — 活动 · 完结报告详情
- ⬜ `/activity/completeReport/detail_3_0_1` — 活动 · 完结报告详情（3.0.1）（3.0.1）
- ⬜ `/activity/delete` — 活动 · 删除
- ⬜ `/activity/detail/manger` — 活动 · （组织者视角）详情
- ✅ `/activity/detail/non-member` — 活动详情（未参加）
- ✅ `/activity/detail/participant` — 活动详情（我参加）
- ⬜ `/activity/draft/delete` — 活动 · 草稿删除
- ⬜ `/activity/draft/edit` — 活动 · 草稿编辑
- ⬜ `/activity/draft/edit/non-member` — 活动 · 草稿（未参加者视角）编辑
- ⬜ `/activity/draft/establish` — 活动 · 草稿创建
- ⬜ `/activity/draft/my-list` — 活动 · 草稿我的列表
- ⬜ `/activity/edit` — 活动 · 编辑
- ⬜ `/activity/edit/non-member` — 活动 · （未参加者视角）编辑
- ⬜ `/activity/edit/non-member_3_0_1` — 活动 · 编辑（3.0.1）
- ⬜ `/activity/edit_3_0_1` — 活动 · 接口（3.0.1）
- ⬜ `/activity/enroll/cancel/audit` — 活动 · 审核取消报名
- ⬜ `/activity/enroll/cancel/audit/list` — 活动 · 取消报名审核列表
- ⬜ `/activity/enroll/cancel/clean` — 活动 · 删除已取消的报名记录
- ⬜ `/activity/enroll/cancel/member/list` — 活动 · 取消报名成员列表
- ✅ `/activity/enroll/cancel/person` — 取消报名
- ⬜ `/activity/enroll/material/submit` — 活动 · 提交报名材料
- ⬜ `/activity/enroll/member/list` — 活动 · 报名成员列表
- ⬜ `/activity/enroll/member/list/noPage` — 活动 · 报名成员列表（不分页）
- ✅ `/activity/enroll/person` — 个人报名
- ⬜ `/activity/enroll/team` — 活动 · 团队报名
- ⬜ `/activity/establish` — 活动 · 创建
- ⬜ `/activity/establish-new_3_0_1` — 活动 · 发布活动（3.0.1 新版）（3.0.1）
- ⬜ `/activity/establish/material` — 活动 · 材料创建
- ⬜ `/activity/like` — 活动 · 点赞
- ⬜ `/activity/list` — 活动 · 列表
- ⬜ `/activity/material/define/detail` — 活动 · 报名材料定义详情
- ⬜ `/activity/material/define/list` — 活动 · 报名材料定义列表
- ✅ `/activity/material/list` — 报名需填材料
- ⬜ `/activity/material/modify` — 活动 · 材料修改
- ⬜ `/activity/material/submit/list` — 活动 · 材料提交列表
- ⬜ `/activity/member/identity` — 活动 · 成员身份
- ⬜ `/activity/member/list` — 活动 · 成员列表
- ⬜ `/activity/member/person-list` — 活动 · 成员个人列表
- ⬜ `/activity/member/teams` — 活动 · 成员团队
- ✅ `/activity/my-cancel-list` — 我取消的活动
- ✅ `/activity/my-list` — 我报名的活动
- ✅ `/activity/noticeList` — 活动须知
- ⬜ `/activity/other-list` — 活动 · 其它列表
- ⬜ `/activity/placement` — 活动 · 名次设置（活动节目）
- ⬜ `/activity/player/add` — 活动 · 选手新增
- ⬜ `/activity/processing/list` — 活动 · 进行中列表
- ⬜ `/activity/query/work` — 活动 · 查看作业（旧版）
- ✅ `/activity/query/work_3_0_1` — 查看我的作业
- ⬜ `/activity/report/submit` — 活动 · 报告提交
- ⬜ `/activity/report/submit_3_0_1` — 活动 · 报告（3.0.1）
- ⬜ `/activity/search/all/list` — 活动 · 全站搜索活动
- ✅ `/activity/search/list` — 申报页关联活动搜索
- ✅ `/activity/sign/count` — 签到统计
- ✅ `/activity/sign/in-out` — 签到 / 签退
- ⬜ `/activity/sign/map-in-out` — 活动 · 地图定位签到签退
- ✅ `/activity/sign/one/list` — 单场签到记录
- ⬜ `/activity/sign/repair` — 活动 · 签到补签
- ⬜ `/activity/sign/switch` — 活动 · 签到开关
- ⬜ `/activity/singer/add` — 活动 · 歌手新增
- ⬜ `/activity/singer/list` — 活动 · 歌手列表（活动节目）
- ✅ `/activity/submit/work_3_0_1` — 提交 / 修改作业
- ⬜ `/activity/team-merber/list` — 活动 · 团队成员列表（站点拼写为 merber）
- ⬜ `/activity/vote` — 活动 · 投票
- ⬜ `/activity/vote/info` — 活动 · 投票详情




### 思政（`ideology`）— 31 条，已接入 0 条

- ⬜ `/ideology/advanced/detail` — 思政 · 先进详情
- ⬜ `/ideology/advanced/enroll` — 思政 · 先进报名
- ⬜ `/ideology/advanced/enroll/cancel` — 思政 · 先进报名取消
- ⬜ `/ideology/advanced/enroll/delete` — 思政 · 先进报名删除
- ⬜ `/ideology/advanced/enroll/modify` — 思政 · 先进报名修改
- ⬜ `/ideology/advanced/enroll/vote` — 思政 · 先进报名投票
- ⬜ `/ideology/advanced/list` — 思政 · 先进列表
- ⬜ `/ideology/advanced/my-detail` — 思政 · 先进我的详情
- ⬜ `/ideology/advanced/my-list` — 思政 · 先进我的列表
- ⬜ `/ideology/life/attend/confirm` — 思政 · 生活参加确认
- ⬜ `/ideology/life/detail` — 思政 · 生活详情
- ⬜ `/ideology/life/list` — 思政 · 生活列表
- ⬜ `/ideology/life/my-list` — 思政 · 生活我的列表
- ⬜ `/ideology/politics/activity/list` — 思政 · 政治学习活动列表
- ⬜ `/ideology/politics/activity/my-list` — 思政 · 政治学习活动我的列表
- ⬜ `/ideology/politics/apply` — 思政 · 政治学习申请
- ⬜ `/ideology/politics/apply/info` — 思政 · 政治学习申请详情
- ⬜ `/ideology/politics/indexSearch` — 思政 · 政治学习首页搜索
- ⬜ `/ideology/politics/my-info` — 思政 · 政治学习我的信息
- ⬜ `/ideology/politics/organization/list` — 思政 · 政治学习校园组织列表
- ⬜ `/ideology/politics/transform/add` — 思政 · 政治学习转化新增
- ⬜ `/ideology/politics/transform/info` — 思政 · 政治学习转化详情
- ⬜ `/ideology/studio/detail` — 思政 · 工作室详情
- ⬜ `/ideology/studio/enroll` — 思政 · 工作室报名
- ⬜ `/ideology/studio/enroll/cancel` — 思政 · 工作室报名取消
- ⬜ `/ideology/studio/enroll/delete` — 思政 · 工作室报名删除
- ⬜ `/ideology/studio/enroll/modify` — 思政 · 工作室报名修改
- ⬜ `/ideology/studio/excellence/detail` — 思政 · 工作室优秀详情
- ⬜ `/ideology/studio/list` — 思政 · 工作室列表
- ⬜ `/ideology/studio/my-detail` — 思政 · 工作室我的详情
- ⬜ `/ideology/studio/my-list` — 思政 · 工作室我的列表

### 学生（`student`）— 24 条，已接入 7 条

- ✅ `/student/achievement/by-classify-list` — 按分类的积分
- ✅ `/student/achievement/by-term-list` — 按学期的积分
- ✅ `/student/achievement/detail` — 成绩单 / 学分总览
- ✅ `/student/achievement/detail-app` — 模块积分明细
- ✅ `/student/achievement/rank` — 排行榜
- ✅ `/student/achievement/self/rank` — 我的排名
- ⬜ `/student/major/apply` — 学生 · 专业申请
- ⬜ `/student/major/apply/detail` — 学生 · 专业申请详情
- ⬜ `/student/major/apply/edit` — 学生 · 专业申请编辑
- ⬜ `/student/my-info` — 学生 · 我的信息
- ⬜ `/student/personal-rewards-penalties` — 学生 · 个人奖惩
- ⬜ `/student/photo/update` — 学生 · 照片更新
- ⬜ `/student/query/user` — 学生 · 用户查询
- ⬜ `/student/scan/achievement/detail` — 学生 · 扫码成绩详情
- ⬜ `/student/scan/achievement/radar` — 学生 · 扫码成绩雷达图
- ⬜ `/student/user/is-receive` — 学生 · 用户是否接收
- ✅ `/student/user/my-info` — 我的信息（含 collegeId）
- ⬜ `/student/user/my-person-info` — 学生 · 用户我的个人资料
- ⬜ `/student/user/transcript` — 学生 · 用户成绩单
- ⬜ `/student/user/update-info` — 学生 · 用户修改资料
- ⬜ `/student/user/update-mobile` — 学生 · 用户换绑手机
- ⬜ `/student/user/update-person-tag` — 学生 · 用户修改个人标签
- ⬜ `/student/user/update-pwd` — 学生 · 用户改密码
- ⬜ `/student/voluntary/my/info` — 学生 · 志愿团队我的详情
除
- ⬜ `/voluntary/team/my-detail` — 志愿团队 · 团队我的详情

### 信用分（`credit`）— 17 条，已接入 0 条

- ⬜ `/credit/user/appeal-list` — 信用分 · 用户申诉列表
- ⬜ `/credit/user/appeal/audit` — 信用分 · 用户申诉审核
- ⬜ `/credit/user/appeal/audit/list` — 信用分 · 用户申诉审核列表
- ⬜ `/credit/user/appeal/detail` — 信用分 · 用户申诉详情
- ⬜ `/credit/user/appeal/member/list` — 信用分 · 用户申诉成员列表
- ⬜ `/credit/user/appeal/submit` — 信用分 · 用户申诉提交
- ⬜ `/credit/user/blackList/detail` — 信用分 · 用户黑名单详情
- ⬜ `/credit/user/blacklist/add` — 信用分 · 用户黑名单新增
- ⬜ `/credit/user/blacklist/member/list` — 信用分 · 用户黑名单成员列表
- ⬜ `/credit/user/blacklist/my/list` — 信用分 · 用户黑名单我的列表
- ⬜ `/credit/user/blacklist/relieve` — 信用分 · 用户黑名单解除
- ⬜ `/credit/user/blacklist/relieve/audit` — 信用分 · 用户黑名单解除审核
- ⬜ `/credit/user/blacklist/relieve/detail` — 信用分 · 用户黑名单解除详情
- ⬜ `/credit/user/blacklist/relieve/member/list` — 信用分 · 用户黑名单解除成员列表
- ⬜ `/credit/user/blacklist/relieve/submit` — 信用分 · 用户黑名单解除提交
- ⬜ `/credit/user/detail` — 信用分 · 用户详情
- ⬜ `/credit/user/list` — 信用分 · 用户列表

### 字典（`dict`）— 17 条，已接入 3 条

- ⬜ `/dict/activity/choice-sort` — 字典 · 活动排序
- ✅ `/dict/activity/classify/list` — 活动分类字典
- ⬜ `/dict/campus/list` — 字典 · 校园列表
- ⬜ `/dict/class/list` — 字典 · 班级列表
- ⬜ `/dict/college/list` — 字典 · 学院列表
- ⬜ `/dict/grade/partake/list` — 字典 · 年级参与列表
- ⬜ `/dict/major/list` — 字典 · 专业列表
- ⬜ `/dict/organization-list` — 字典 · 组织列表
- ⬜ `/dict/organization/choice-sort` — 字典 · 校园组织排序
- ⬜ `/dict/organization/list` — 字典 · 校园组织列表
- ✅ `/dict/project/choice-sort` — 申报排序字典
- ⬜ `/dict/school/system-para/credit/list` — 字典 · 学校系统参数信用分列表
- ✅ `/dict/school/system-para/list` — 荣誉相关系统参数
- ⬜ `/dict/system-para/list` — 字典 · 系统参数列表
- ⬜ `/dict/term/startTime` — 字典 · 学期开学时间
- ⬜ `/dict/user/search/list` — 字典 · 用户搜索列表
- ⬜ `/dict/user/tag` — 字典 · 用户标签



### 学时项目（`project`）— 11 条，已接入 3 条

- ✅ `/project/apply/add_3_0_1` — 提交奖励申报
- ⬜ `/project/apply/delete` — 学时项目 · 删除申请
- ⬜ `/project/apply/info_3_0_1` — 学时项目 · 申请（3.0.1）
- ⬜ `/project/apply/list/all` — 学时项目 · 全部申请列表
- ⬜ `/project/apply/repeal` — 学时项目 · 撤回申请
- ⬜ `/project/apply/update_3_0_1` — 学时项目 · 申请（3.0.1）
- ⬜ `/project/audit` — 学时项目 · 审核
- ✅ `/project/detail/info` — 申报项目详情
- ⬜ `/project/flow/audit` — 学时项目 · 流程审核
- ⬜ `/project/list` — 学时项目 · 列表
- ✅ `/project/request/list1` — 申报记录


### 消息（`message`）— 10 条，已接入 4 条

- ⬜ `/message/chat/follow/add` — 消息 · 私信关注新增
- ⬜ `/message/chat/follow/delete` — 消息 · 私信关注删除
- ⬜ `/message/chat/follow/list` — 消息 · 私信关注列表
- ⬜ `/message/chat/follow/search/user` — 消息 · 私信关注用户搜索
- ⬜ `/message/chat/follow/user/info` — 消息 · 私信关注用户详情
- ⬜ `/message/notice/clean` — 消息 · 通知清空
- ✅ `/message/notice/list` — 站内消息列表
- ✅ `/message/notice/read` — 标记单条已读
- ✅ `/message/notice/read-all` — 全部已读
- ✅ `/message/notice/un-read-count` — 未读数




### 实践基地（`site`）— 8 条，已接入 0 条

- ⬜ `/site/apply/add` — 实践基地 · 新增申请
- ⬜ `/site/apply/repeal` — 实践基地 · 撤回申请
- ⬜ `/site/detail` — 实践基地 · 详情
- ⬜ `/site/list` — 实践基地 · 列表
- ⬜ `/site/my/apply/detail` — 实践基地 · 我的申请详情
- ⬜ `/site/my/apply/list` — 实践基地 · 我的申请列表
- ⬜ `/site/my/tenancy/list` — 实践基地 · 我的租用列表
- ⬜ `/site/tenancy/list` — 实践基地 · 租用列表




### 公告（`announcement`）— 4 条，已接入 0 条

- ⬜ `/announcement/detail` — 公告 · 详情
- ⬜ `/announcement/list` — 公告 · 列表
- ⬜ `/announcement/list/noPage` — 公告 · 不分页列表
- ⬜ `/announcement/read` — 公告 · 标记已读



### 竞赛申报（`innovate-contest-apply`）— 4 条，已接入 0 条

- ⬜ `/innovate-contest-apply/add` — 竞赛申报 · 新增
- ⬜ `/innovate-contest-apply/delete` — 竞赛申报 · 删除
- ⬜ `/innovate-contest-apply/info` — 竞赛申报 · 详情
- ⬜ `/innovate-contest-apply/update` — 竞赛申报 · 更新



### 签到（`sign`）— 3 条，已接入 0 条

- ⬜ `/sign/record` — 签到 · 记录
- ⬜ `/sign/task/detail` — 签到 · 任务详情
- ⬜ `/sign/task/list` — 签到 · 任务列表




### 首页（`home`）— 1 条，已接入 0 条

- ⬜ `/home/page/search` — 首页 · 页面搜索


### 预警（`limitWarning`）— 1 条，已接入 0 条

- ⬜ `/limitWarning/user/warn/list` — 预警 · 用户预警列表



### 志愿签到（`voluntary-activity-sign-record`）— 1 条，已接入 0 条

- ⬜ `/voluntary-activity-sign-record/sign` — 志愿签到 · 签到
