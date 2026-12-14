package com.smartledger.service

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * 通知监听连接状态：区分「设置里已勾选」与「binder 是否真正连着」。
 *
 * 说明（Android 系统限制）：
 * - 安装 / 覆盖更新后，系统会撤销通知使用权，应用无法静默恢复，必须用户重新打开一次。
 * - 进程被杀、binder 断开但设置仍勾选时，可用 requestRebind 自动恢复，无需用户操作。
 * - 自动巡检只 requestRebind。停用再启用组件只在用户点「恢复」时做一次，并留下标记，进程被杀也能在下次启动启用回来。
 */
object ListenerStatus {

    private const val TAG = "ListenerStatus"
    private const val PREFS = "smart_ledger"
    private const val KEY_CONNECTED = "nls_connected"
    private const val KEY_LAST_VERSION = "last_version_code"
    private const val KEY_SHOW_AFTER_UPDATE = "show_nls_after_update"
    private const val KEY_EVER_ENABLED = "nls_ever_enabled"
    private const val KEY_PENDING_IN_APP_PROMPT = "nls_pending_in_app_prompt"
    private const val KEY_LAST_FORCE_RECONNECT = "nls_last_force_reconnect"
    private const val KEY_LAST_ALIVE_AT = "nls_last_alive_at"
    private const val KEY_STUCK = "nls_stuck"
    private const val KEY_DISABLING = "nls_component_disabling"

    /** 设置里已关闭 */
    const val PROMPT_DISABLED = "disabled"
    /** 设置仍开着但连接断开 */
    const val PROMPT_RECONNECT = "reconnect"

    /** 进程内实时状态，避免仅依赖 SharedPreferences 误判 */
    private val binderConnected = AtomicBoolean(false)
    private val lastForceAt = AtomicLong(0L)

    fun isEnabledInSettings(context: Context): Boolean {
        val managerGranted = managerSaysGranted(context)
        val secure = readSecureListeners(context)
        if (ListenerRecovery.needsRegrant(managerGranted, secure.readOk, secure.flat, context.packageName)) {
            return false
        }
        if (managerGranted) return true
        return ListenerRecovery.secureListContainsListener(secure.flat, context.packageName)
    }

    /** 系统说已授权，授权名单里却没有这项。这时重连不会成功，要用户关掉再打开。 */
    fun hasAccessMismatch(context: Context): Boolean {
        val secure = readSecureListeners(context)
        return ListenerRecovery.needsRegrant(
            managerSaysGranted(context),
            secure.readOk,
            secure.flat,
            context.packageName,
        )
    }

    fun disconnectGuide(): String = ListenerRecovery.DISCONNECT_NOTICE

    /**
     * 打开系统里「智能记账」这一项的通知使用权开关。
     * Android 11 以下或该页不存在时，退回整份名单。
     */
    fun openListenerSettings(context: Context) {
        val cn = ComponentName(context, PaymentNotificationListener::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                        putExtra(
                            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                            cn.flattenToString(),
                        )
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
                return
            } catch (e: Exception) {
                Log.w(TAG, "detail listener settings unavailable", e)
            }
        }
        try {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (e: Exception) {
            Log.w(TAG, "listener settings list unavailable", e)
            try {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            } catch (e2: Exception) {
                Log.w(TAG, "app details unavailable", e2)
            }
        }
    }

    /**
     * 上次停用组件时进程被杀，标记还在，或组件停在关闭。启动时无条件启用回来。
     */
    fun healDisabledComponent(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val flagged = prefs.getBoolean(KEY_DISABLING, false)
        val cn = ComponentName(context, PaymentNotificationListener::class.java)
        val disabledByUs = try {
            context.packageManager.getComponentEnabledSetting(cn) ==
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } catch (e: Exception) {
            Log.w(TAG, "read component state failed", e)
            false
        }
        if (!flagged && !disabledByUs) return
        try {
            context.packageManager.setComponentEnabledSetting(
                cn,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            prefs.edit().putBoolean(KEY_DISABLING, false).commit()
            Log.w(TAG, "healed listener component flagged=$flagged")
        } catch (e: Exception) {
            Log.e(TAG, "healDisabledComponent failed", e)
        }
    }

    private fun managerSaysGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return false
        return try {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return false
            val cn = ComponentName(context, PaymentNotificationListener::class.java)
            nm.isNotificationListenerAccessGranted(cn)
        } catch (e: Exception) {
            Log.w(TAG, "isNotificationListenerAccessGranted failed", e)
            false
        }
    }

    private data class SecureListeners(val readOk: Boolean, val flat: String?)

    private fun readSecureListeners(context: Context): SecureListeners {
        return try {
            SecureListeners(
                readOk = true,
                flat = Settings.Secure.getString(
                    context.contentResolver,
                    "enabled_notification_listeners",
                ).orEmpty(),
            )
        } catch (e: Exception) {
            Log.w(TAG, "read enabled_notification_listeners failed", e)
            SecureListeners(readOk = false, flat = null)
        }
    }

    fun setConnected(context: Context, connected: Boolean) {
        val was = binderConnected.getAndSet(connected)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (connected) {
            prefs.edit()
                .putBoolean(KEY_CONNECTED, true)
                .putBoolean(KEY_EVER_ENABLED, true)
                .putBoolean(KEY_STUCK, false)
                .putLong(KEY_LAST_ALIVE_AT, System.currentTimeMillis())
                .apply()
        } else {
            prefs.edit().putBoolean(KEY_CONNECTED, false).apply()
        }
        // 状态未变时不刷新保活通知，避免每条系统通知都打一次 NotificationManager
        if (was == connected) return
        Log.d(TAG, "connected=$connected")
        try {
            KeepAliveService.refreshNotification(context)
        } catch (_: Exception) {
        }
    }

    /**
     * 收到任意通知即证明 binder 已通，用于自愈「假断开」文案。
     */
    fun markAliveFromNotification(context: Context) {
        if (!binderConnected.get()) {
            Log.d(TAG, "heal: notification received → mark connected")
        }
        setConnected(context, true)
        clearPendingInAppPrompt(context)
        try {
            com.smartledger.util.NotificationStyle.cancelListenerDown(context)
        } catch (_: Exception) {
        }
    }

    fun isStuck(context: Context): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_STUCK, false)
    }

    /** 重连几次仍无 binder：改文案，提示用户手动关掉再打开通知使用权。 */
    fun markStuck(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_STUCK, false)) return
        prefs.edit().putBoolean(KEY_STUCK, true).apply()
        markPendingInAppPrompt(context, PROMPT_RECONNECT)
        try {
            KeepAliveService.refreshNotification(context)
        } catch (_: Exception) {
        }
    }

    /**
     * 权限已开时确保监听在跑：只 requestRebind，不拆监听组件。
     */
    fun ensureListening(context: Context) {
        if (!isEnabledInSettings(context)) return
        try {
            KeepAliveService.start(context)
        } catch (_: Exception) {
        }
        if (isBinderConnected()) return
        requestRebind(context, force = true)
    }

    fun markEverEnabled(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_EVER_ENABLED, true)
            .apply()
    }

    fun shouldMonitorPermission(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("first_launch", true)) return false
        if (prefs.getBoolean(KEY_EVER_ENABLED, false)) return true
        if (prefs.getBoolean(KEY_SHOW_AFTER_UPDATE, false)) return true
        return isEnabledInSettings(context)
    }

    /** 本进程内 binder 是否确认已连接（最可靠） */
    fun isBinderConnected(): Boolean = binderConnected.get()

    /**
     * 是否视为「已连接」。
     * 优先看本进程 binder；SharedPreferences 仅作辅助，避免冷启动误判。
     *
     * 注意：进程被杀后 prefs 可能仍为 true，但 binder 已断 ——
     * 此时不能仅凭 prefs 显示「正在自动记录」，否则会出现假运行。
     */
    fun isConnected(context: Context): Boolean {
        if (binderConnected.get()) return true
        // 冷启动后 binder 尚未回调时：不信任旧 prefs，交给 KeepAlive 主动 rebind
        return false
    }

    /** 曾成功连接过（prefs），用于判断是否值得继续自动重连 */
    fun wasConnectedBefore(context: Context): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_CONNECTED, false)
    }

    /**
     * 保活通知用的展示态（比单纯 isConnected 更准确）。
     */
    enum class DisplayState {
        /** 设置未开 */
        NEED_PERMISSION,
        /** 已连接 */
        CONNECTED,
        /** 设置已开，正在重连 */
        RECOVERING
    }

    fun displayState(context: Context): DisplayState {
        if (!isEnabledInSettings(context)) return DisplayState.NEED_PERMISSION
        // 仅 binder 确认后才显示「正在自动记录」，避免假阳性
        if (binderConnected.get()) return DisplayState.CONNECTED
        return DisplayState.RECOVERING
    }

    fun requestRebind(context: Context, force: Boolean = false): Boolean {
        if (!isEnabledInSettings(context)) {
            setConnected(context, false)
            return false
        }
        if (!force && isConnected(context)) return false
        return try {
            val cn = ComponentName(context, PaymentNotificationListener::class.java)
            // 确保组件处于启用（曾被误 disable 时恢复）
            ensureComponentEnabled(context, cn)
            NotificationListenerService.requestRebind(cn)
            Log.d(TAG, "requestRebind issued force=$force")
            true
        } catch (e: Exception) {
            Log.e(TAG, "requestRebind failed", e)
            false
        }
    }

    fun requestRebindIfNeeded(context: Context): Boolean = requestRebind(context, force = false)

    private fun ensureComponentEnabled(context: Context, cn: ComponentName) {
        try {
            val pm = context.packageManager
            val state = pm.getComponentEnabledSetting(cn)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
                state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
            ) {
                pm.setComponentEnabledSetting(
                    cn,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
                Log.w(TAG, "NLS component was disabled, re-enabled")
            }
        } catch (e: Exception) {
            Log.w(TAG, "ensureComponentEnabled failed", e)
        }
    }

    /**
     * 用户点「恢复」时，只有 vivo、iQOO 才停用再启用组件。其它品牌只 requestRebind。
     * 自动巡检不要传 userInitiated。用户这条必须在后台线程调用。
     */
    fun repairConnection(context: Context, userInitiated: Boolean = false): Boolean {
        healDisabledComponent(context)
        if (!isEnabledInSettings(context)) {
            setConnected(context, false)
            return false
        }
        if (!userInitiated || !ListenerRecovery.allowsComponentToggle(Build.MANUFACTURER, Build.BRAND)) {
            val cn = ComponentName(context, PaymentNotificationListener::class.java)
            ensureComponentEnabled(context, cn)
            return requestRebind(context, force = true)
        }
        return forceReconnect(
            context,
            bypassCooldown = false,
            cooldownMs = ListenerRecovery.USER_COOLDOWN_MS,
        )
    }

    /**
     * 仅保留给极少数需要重置组件的调用。自动巡检禁止调用。
     * disable 之后必须在 finally 里启用，避免进程被杀时组件停在关闭状态。
     */
    fun forceReconnect(
        context: Context,
        bypassCooldown: Boolean = false,
        cooldownMs: Long = 30 * 60 * 1000L
    ): Boolean {
        if (!isEnabledInSettings(context)) {
            setConnected(context, false)
            return false
        }
        val now = System.currentTimeMillis()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = maxOf(lastForceAt.get(), prefs.getLong(KEY_LAST_FORCE_RECONNECT, 0L))
        if (!bypassCooldown && now - last < cooldownMs) {
            Log.d(TAG, "forceReconnect skipped (cooldown ${cooldownMs / 1000}s)")
            return requestRebind(context, force = true)
        }
        if (Looper.getMainLooper().isCurrentThread) {
            Log.w(TAG, "forceReconnect skipped on main thread")
            return requestRebind(context, force = true)
        }
        if (!ListenerRecovery.allowsComponentToggle(Build.MANUFACTURER, Build.BRAND)) {
            Log.w(TAG, "forceReconnect refused on ${Build.MANUFACTURER}")
            return requestRebind(context, force = true)
        }
        val cn = ComponentName(context, PaymentNotificationListener::class.java)
        val pm = context.packageManager
        // 冷却和拆解标记都在停用前写入。重开失败也不能马上再拆一次。
        prefs.edit()
            .putBoolean(KEY_DISABLING, true)
            .putLong(KEY_LAST_FORCE_RECONNECT, now)
            .commit()
        lastForceAt.set(now)
        return try {
            pm.setComponentEnabledSetting(
                cn,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
            Thread.sleep(300)
            true
        } catch (e: Exception) {
            Log.e(TAG, "forceReconnect disable failed", e)
            false
        } finally {
            try {
                pm.setComponentEnabledSetting(
                    cn,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
                Thread.sleep(200)
                NotificationListenerService.requestRebind(cn)
                prefs.edit().putBoolean(KEY_DISABLING, false).commit()
                Log.d(TAG, "forceReconnect: component re-enabled + requestRebind")
            } catch (e: Exception) {
                Log.e(TAG, "forceReconnect re-enable failed", e)
            }
        }
    }

    fun checkAppUpdated(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = currentVersionCode(context)
        val last = prefs.getLong(KEY_LAST_VERSION, -1L)
        if (last < 0) {
            prefs.edit().putLong(KEY_LAST_VERSION, current).apply()
            return false
        }
        if (current != last) {
            prefs.edit()
                .putLong(KEY_LAST_VERSION, current)
                .putBoolean(KEY_SHOW_AFTER_UPDATE, true)
                .apply()
            setConnected(context, false)
            Log.d(TAG, "App updated $last → $current, mark NLS re-grant needed")
            return true
        }
        return false
    }

    fun markNeedsRegrantAfterUpdate(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_AFTER_UPDATE, true)
            .apply()
        setConnected(context, false)
    }

    fun shouldPromptAfterUpdate(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_SHOW_AFTER_UPDATE, false)) return false
        if (isEnabledInSettings(context)) {
            clearAfterUpdatePrompt(context)
            return false
        }
        return true
    }

    fun clearAfterUpdatePrompt(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_AFTER_UPDATE, false)
            .apply()
    }

    fun checkAndRecoverIfNeeded(context: Context): Boolean {
        if (isEnabledInSettings(context)) {
            markEverEnabled(context)
            if (!isConnected(context)) {
                requestRebind(context, force = true)
                try {
                    Thread.sleep(2500)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            if (isConnected(context)) {
                clearPendingInAppPrompt(context)
                return false
            }
            markPendingInAppPrompt(context, PROMPT_RECONNECT)
            Log.w(TAG, "NLS enabled but disconnected, mark in-app prompt")
            return true
        }

        if (!shouldMonitorPermission(context)) {
            Log.d(TAG, "NLS off, skip mark (not monitoring yet)")
            return true
        }
        markPendingInAppPrompt(context, PROMPT_DISABLED)
        Log.w(TAG, "NLS disabled, mark in-app prompt")
        return true
    }

    fun markPendingInAppPrompt(context: Context, reason: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_IN_APP_PROMPT, reason)
            .apply()
    }

    fun clearPendingInAppPrompt(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PENDING_IN_APP_PROMPT)
            .apply()
    }

    fun consumePendingInAppPrompt(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val reason = prefs.getString(KEY_PENDING_IN_APP_PROMPT, null) ?: return null
        prefs.edit().remove(KEY_PENDING_IN_APP_PROMPT).apply()
        return reason
    }

    private fun currentVersionCode(context: Context): Long {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        } catch (_: PackageManager.NameNotFoundException) {
            0L
        }
    }
}
