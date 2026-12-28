package com.hnnujw.course.utils

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.hnnujw.course.login.PasswordLoginCallback
import com.hnnujw.course.login.PasswordLoginGatewayFactory
import com.hnnujw.course.manager.SessionToken
import com.hnnujw.course.manager.UserManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** All entry points share one recovery operation; Android callbacks are serialized on main. */
object SessionRenewer {
    private val handler = Handler(Looper.getMainLooper())
    private fun onMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else handler.post(action)
    }
    private val coordinator by lazy {
        val user = UserManager.getInstance()
        SessionRecoveryCoordinator(
            sessions = user.sessionState,
            now = SystemClock::elapsedRealtime,
            canRestore = { user.currentSchool != null && user.canAutoRelogin() },
            install = { expected, cookie -> user.saveCookieIfCurrent(expected, cookie) },
            login = { _, done ->
                val school = requireNotNull(user.currentSchool)
                val gateway = PasswordLoginGatewayFactory.create(school)
                fun complete(outcome: LoginRecoveryOutcome) {
                    gateway.clearSensitiveState()
                    onMain { done(outcome) }
                }
                gateway.login(school, user.username, user.accountPassword, object : PasswordLoginCallback {
                    override fun onSuccess(cookie: String) = complete(LoginRecoveryOutcome.Cookie(cookie))
                    override fun onCaptchaRequired(imageBytes: ByteArray) = complete(LoginRecoveryOutcome.Failure(RecoveryFailure.VerificationRequired))
                    override fun onCaptchaInvalid() = complete(LoginRecoveryOutcome.Failure(RecoveryFailure.VerificationRequired))
                    override fun onInvalidCredentials() = complete(LoginRecoveryOutcome.Failure(RecoveryFailure.CredentialsRejected))
                    override fun onError(message: String) = complete(LoginRecoveryOutcome.Failure(RecoveryFailure.Network))
                })
                val cancel: () -> Unit = { gateway.clearSensitiveState() }
                cancel
            }
        )
    }

    val state get() = coordinator.state

    @JvmStatic fun canRenew(): Boolean = coordinator.canAttempt(UserManager.getInstance().sessionState.token)

    fun sessionChanged() = onMain { coordinator.sessionChanged() }

    fun request(
        expected: SessionToken,
        manual: Boolean = false,
        onDone: (SessionRecoveryResult) -> Unit = {}
    ) = onMain { coordinator.request(expected, manual, onDone) }

    /**
     * 手动刷新前先续期一次 Cookie（仅保存了密码的教务账号）。
     *
     * 用户点「刷新」的语义是「用新的登录状态重新拉取数据」：正方会话 Cookie
     * 会在服务端轮换，旧值被作废后直接重发请求只会拿到登录页。这里复用与
     * 自动恢复相同的单飞登录；没有可用的密码（Cookie 登录 / 演示模式）时
     * 立即返回 false，由调用方继续用现有会话刷新，绝不因此把页面卡住。
     *
     * @return true = 已换上新 Cookie；false = 无法续期（或续期失败）。
     */
    suspend fun refreshCookieForManualRefresh(): Boolean {
        val user = UserManager.getInstance()
        if (user.isDemoMode || !user.canAutoRelogin()) return false
        val expected = user.sessionState.token
        return suspendCancellableCoroutine { continuation ->
            request(expected, manual = true) { result ->
                if (continuation.isActive) {
                    continuation.resume(result is SessionRecoveryResult.Recovered)
                }
            }
        }
    }

    /** Compatibility for the existing background service; UI uses the typed result above. */
    @JvmStatic fun renew(context: Context, onDone: (Boolean) -> Unit) {
        request(UserManager.getInstance().sessionState.token) { onDone(it is SessionRecoveryResult.Recovered) }
    }
}
