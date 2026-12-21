package com.hnnujw.course

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hnnujw.course.manager.AppThemeCoordinator
import com.hnnujw.course.manager.UserManager
import com.hnnujw.course.ui.screen.TeachingEvaluationScreen
import com.hnnujw.course.ui.system.GlassToastHost
import com.hnnujw.course.ui.system.GlassWindowHost
import com.hnnujw.course.ui.theme.CourseSelectorTheme

/**
 * 教务系统「学生评价 / 教学评价」宿主页（xspjgl/xspj_cxXspj*，gnmkdm=N401605）。
 *
 * 复用已登录的教务会话；支持选择评价等级、使用「一键优秀」、保存草稿，
 * 并在用户二次确认后正式提交。
 */
class TeachingEvaluationActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppThemeCoordinator.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UserManager.getInstance().init(applicationContext)
        val user = UserManager.getInstance()
        val school = user.getCurrentSchool()
        val accountKey = user.getCurrentAccountStorageKey()
        setContent {
            CourseSelectorTheme {
                val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                GlassWindowHost(Modifier.fillMaxSize()) {
                    TeachingEvaluationScreen(
                        school = school,
                        accountKey = accountKey,
                        onBack = { finish() }
                    )
                    GlassToastHost(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = navInset + 24.dp)
                    )
                }
            }
        }
    }
}
