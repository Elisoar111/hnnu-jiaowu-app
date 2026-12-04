package com.hnnujw.course.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hnnujw.course.manager.UserManager

class CourseReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        UserManager.getInstance().init(context)
        val scheduler = ScheduleReminderScheduler.get(context)
        if (intent.action == ScheduleReminderScheduler.ACTION) {
            scheduler.receive(intent.getStringExtra(ScheduleReminderScheduler.EXTRA_REMINDER_ID).orEmpty(),
                intent.getLongExtra(ScheduleReminderScheduler.EXTRA_REVISION, -1),
                intent.getLongExtra(ScheduleReminderScheduler.EXTRA_TRIGGER, -1))
        } else {
            // 自愈闹钟 / 开机 / 升级 / 改系统时间：本地计划表可能已经和系统里的闹钟对不上，
            // 一律推倒重排（resetAlarms 只重建闹钟，不会撤掉通知栏里已弹出的提醒）。
            scheduler.reconcile(resetAlarms = true)
        }
    }
}
