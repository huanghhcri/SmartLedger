package com.smartledger.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartledger.ui.components.UpdatePromptContent
import com.smartledger.ui.theme.SmartLedgerColors
import com.smartledger.ui.theme.ThemeManager
import com.smartledger.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    onBack: () -> Unit = {},
    onNavigateToFeedback: () -> Unit = {},
    onNavigateToPrivacy: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("smart_ledger", Context.MODE_PRIVATE)

    // 深色模式状态
    val themeMode by ThemeManager.themeMode
    var autoBackupEnabled by remember {
        mutableStateOf(prefs.getBoolean("auto_backup", true))
    }
    var debugToastsEnabled by remember {
        mutableStateOf(prefs.getBoolean("debug_toasts", false))
    }
    var confirmUncertain by remember {
        mutableStateOf(prefs.getBoolean("confirm_uncertain", true))
    }
    var confirmAllAuto by remember {
        mutableStateOf(prefs.getBoolean("confirm_all_auto", false))
    }

    // 检查更新状态（版本号读安装包，勿写死）
    val appVersionLabel = remember {
        com.smartledger.util.UpdateChecker.currentVersionLabel(context)
    }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<com.smartledger.util.UpdateChecker.UpdateInfo?>(null) }
    var showNoUpdate by remember { mutableStateOf(false) }
    var noUpdateMessage by remember { mutableStateOf("") }
    var updateError by remember { mutableStateOf<String?>(null) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(0) }
    var pendingInstallFile by remember { mutableStateOf<java.io.File?>(null) }
    val coroutineScope = rememberCoroutineScope()
    fun startApkDownload(info: com.smartledger.util.UpdateChecker.UpdateInfo) {
        updateError = null
        isDownloadingUpdate = true
        downloadProgress =
            com.smartledger.util.UpdateChecker.partialDownloadPercent(context, info)
        coroutineScope.launch {
            when (val result =
                com.smartledger.util.UpdateChecker.downloadApk(context, info) { p ->
                    downloadProgress = p
                }
            ) {
                is com.smartledger.util.UpdateChecker.DownloadResult.Success -> {
                    isDownloadingUpdate = false
                    updateResult = null
                    val ok = com.smartledger.util.UpdateChecker.installApk(
                        context, result.apkFile
                    )
                    if (!ok) {
                        pendingInstallFile = result.apkFile
                        Toast.makeText(
                            context,
                            "请允许安装未知应用后点「继续安装」",
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            "请按提示完成安装",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                is com.smartledger.util.UpdateChecker.DownloadResult.NeedBrowser -> {
                    isDownloadingUpdate = false
                    com.smartledger.util.UpdateChecker.openDownloadPage(context, info)
                    updateResult = null
                }
                is com.smartledger.util.UpdateChecker.DownloadResult.Failed -> {
                    isDownloadingUpdate = false
                    updateError = result.message
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(SmartLedgerColors.bg)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // ═══ 顶部栏 ═══
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "返回", tint = SmartLedgerColors.fg)
                    }
                    Text(
                        text = "设置",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmartLedgerColors.fg
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }

            // ═══ 外观 ═══
            item {
                SectionTitle("外观")
            }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .border(1.dp, SmartLedgerColors.border, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    colors = CardDefaults.cardColors(containerColor = SmartLedgerColors.surface)
                ) {
                    Column {
                        ThemeOption(
                            label = "跟随系统",
                            selected = themeMode == ThemeMode.SYSTEM,
                            onClick = {
                                ThemeManager.setTheme(ThemeMode.SYSTEM)
                                prefs.edit().putString("theme_mode", "SYSTEM").apply()
                            }
                        )
                        DividerLine()
                        ThemeOption(
                            label = "浅色模式",
                            selected = themeMode == ThemeMode.LIGHT,
                            onClick = {
                                ThemeManager.setTheme(ThemeMode.LIGHT)
                                prefs.edit().putString("theme_mode", "LIGHT").apply()
                            }
                        )
                        DividerLine()
                        ThemeOption(
                            label = "深色模式",
                            selected = themeMode == ThemeMode.DARK,
                            onClick = {
                                ThemeManager.setTheme(ThemeMode.DARK)
                                prefs.edit().putString("theme_mode", "DARK").apply()
                            }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }

            // ═══ 数据 ═══
            item {
                SectionTitle("数据")
            }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .border(1.dp, SmartLedgerColors.border, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    colors = CardDefaults.cardColors(containerColor = SmartLedgerColors.surface)
                ) {
                    Column {
                        SwitchItem(
                            label = "自动备份",
                            description = "每周自动备份一次，只保留近 30 天的备份文件",
                            checked = autoBackupEnabled,
                            onCheckedChange = { enabled ->
                                autoBackupEnabled = enabled
                                prefs.edit().putBoolean("auto_backup", enabled).apply()
                                if (enabled) {
                                    com.smartledger.util.AutoBackupScheduler.schedule(context)
                                    Toast.makeText(context, "已开启每周自动备份", Toast.LENGTH_SHORT).show()
                                } else {
                                    com.smartledger.util.AutoBackupScheduler.cancel(context)
                                    Toast.makeText(context, "已关闭自动备份", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        DividerLine()
                        SwitchItem(
                            label = "调试提示",
                            description = "自动记账时弹出 Toast 提示（排查问题用）",
                            checked = debugToastsEnabled,
                            onCheckedChange = { enabled ->
                                debugToastsEnabled = enabled
                                prefs.edit().putBoolean("debug_toasts", enabled).apply()
                            }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }

            item { SectionTitle("桌面与快捷") }
            item {
                var ballEnabled by remember { mutableStateOf(com.smartledger.service.FloatBallPrefs.isEnabled(context)) }
                var ballSize by remember { mutableIntStateOf(com.smartledger.service.FloatBallPrefs.sizeDp(context)) }
                var waitingOverlay by remember { mutableStateOf(false) }
                val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                        if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                            if (waitingOverlay) {
                                waitingOverlay = false
                                if (com.smartledger.service.FloatBallPrefs.canDraw(context)) {
                                    com.smartledger.service.FloatBallPrefs.setEnabled(context, true)
                                }
                            }
                            ballEnabled = com.smartledger.service.FloatBallPrefs.isEnabled(context)
                            ballSize = com.smartledger.service.FloatBallPrefs.sizeDp(context)
                            com.smartledger.service.FloatBallService.sync(context)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .border(1.dp, SmartLedgerColors.border, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    colors = CardDefaults.cardColors(containerColor = SmartLedgerColors.surface)
                ) {
                    Column {
                        SwitchItem(
                            label = "悬浮球",
                            description = "在其他应用界面显示快捷入口，可查看今日支出并记一笔。默认关闭。",
                            checked = ballEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && !com.smartledger.service.FloatBallPrefs.canDraw(context)) {
                                    waitingOverlay = true
                                    context.startActivity(
                                        Intent(
                                            android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                } else {
                                    ballEnabled = enabled
                                    com.smartledger.service.FloatBallPrefs.setEnabled(context, enabled)
                                    com.smartledger.service.FloatBallService.sync(context)
                                }
                            }
                        )
                        if (ballEnabled) {
                            DividerLine()
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Text(
                                    "大小 ${ballSize}",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = SmartLedgerColors.fg
                                )
                                Slider(
                                    value = ballSize.toFloat(),
                                    onValueChange = { ballSize = it.toInt() },
                                    onValueChangeFinished = {
                                        com.smartledger.service.FloatBallPrefs.setSizeDp(context, ballSize)
                                        com.smartledger.service.FloatBallService.sync(context)
                                    },
                                    valueRange = 40f..64f
                                )
                            }
                        }
                        DividerLine()
                        var widgetEnabled by remember {
                            mutableStateOf(com.smartledger.widget.LedgerWidgetProvider.isEnabled(context))
                        }
                        SwitchItem(
                            label = "桌面小组件",
                            description = "在主屏幕显示今日支出和本月剩余预算。关闭后，已添加到桌面的小组件不会被移除，仅停止显示金额。",
                            checked = widgetEnabled,
                            onCheckedChange = { enabled ->
                                widgetEnabled = enabled
                                com.smartledger.widget.LedgerWidgetProvider.setEnabled(context, enabled)
                                if (enabled) {
                                    com.smartledger.widget.LedgerWidgetProvider.requestPin(context)
                                }
                            }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }

            // ═══ 自动记账 ═══
            item {
                SectionTitle("自动记账")
            }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .border(1.dp, SmartLedgerColors.border, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    colors = CardDefaults.cardColors(containerColor = SmartLedgerColors.surface)
                ) {
                    Column {
                        SwitchItem(
                            label = "模糊账单需确认",
                            description = "金额截断、券类推送等不确定时，先弹窗确认并可改金额",
                            checked = confirmUncertain,
                            onCheckedChange = { enabled ->
                                confirmUncertain = enabled
                                prefs.edit().putBoolean("confirm_uncertain", enabled).apply()
                            }
                        )
                        DividerLine()
                        SwitchItem(
                            label = "全部自动记账需确认",
                            description = "微信/支付宝/银行卡等所有识别结果都先确认再入账",
                            checked = confirmAllAuto,
                            onCheckedChange = { enabled ->
                                confirmAllAuto = enabled
                                prefs.edit().putBoolean("confirm_all_auto", enabled).apply()
                            }
                        )
                        DividerLine()
                        MenuSettingItem(
                            label = "通知使用权",
                            onClick = { openNotificationListenerSettings(context) }
                        )
                        DividerLine()
                        MenuSettingItem(
                            label = "悬浮窗权限",
                            onClick = {
                                try {
                                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                                        data = android.net.Uri.fromParts("package", context.packageName, null)
                                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    })
                                } catch (_: Exception) {}
                            }
                        )
                        DividerLine()
                        MenuSettingItem(
                            label = "电池优化",
                            onClick = {
                                try {
                                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    })
                                } catch (_: Exception) {}
                            }
                        )
                    }
                }
            }

            // 自动记账故障提示
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .clickable { openNotificationListenerSettings(context) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = SmartLedgerColors.accentDim)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = null,
                            tint = SmartLedgerColors.accent,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "没有自动记账？",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = SmartLedgerColors.fg
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "1. 安装或更新 App 后：系统会强制关闭通知使用权，需重新开启一次（Android 限制，无法跳过）。\n" +
                                    "2. 日常杀后台导致断开：打开应用会先尝试重连。仍无效时，点下面打开「智能记账」这一项，把开关关掉再打开。\n" +
                                    "3. 请允许自启动和后台高耗电，并在最近任务里锁定本应用。",
                                style = MaterialTheme.typography.bodySmall,
                                color = SmartLedgerColors.fgSecondary,
                                lineHeight = 20.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "点此去开启 / 开关通知使用权 →",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = SmartLedgerColors.accent
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }

            // ═══ 关于 ═══
            item {
                SectionTitle("关于")
            }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .border(1.dp, SmartLedgerColors.border, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    colors = CardDefaults.cardColors(containerColor = SmartLedgerColors.surface)
                ) {
                    Column {
                        MenuSettingItem(
                            label = "反馈建议",
                            onClick = onNavigateToFeedback
                        )
                        DividerLine()
                        MenuSettingItem(
                            label = "隐私政策",
                            onClick = onNavigateToPrivacy
                        )
                        DividerLine()
                        MenuSettingItem(
                            label = "检查更新",
                            subtitle = if (isCheckingUpdate) "检查中..." else null,
                            onClick = {
                                if (!isCheckingUpdate) {
                                    isCheckingUpdate = true
                                    coroutineScope.launch {
                                        when (val result =
                                            com.smartledger.util.UpdateChecker.checkUpdate(context)
                                        ) {
                                            is com.smartledger.util.UpdateChecker.CheckResult.HasUpdate -> {
                                                updateResult = result.info
                                            }
                                            is com.smartledger.util.UpdateChecker.CheckResult.UpToDate -> {
                                                noUpdateMessage =
                                                    "当前版本 ${result.currentVersion} 已是最新（线上 ${result.latestTag}），无需更新。"
                                                showNoUpdate = true
                                            }
                                            is com.smartledger.util.UpdateChecker.CheckResult.Failed -> {
                                                updateError = result.message
                                            }
                                        }
                                        isCheckingUpdate = false
                                    }
                                }
                            }
                        )
                        DividerLine()
                        MenuSettingItem(
                            label = "版本号",
                            subtitle = appVersionLabel,
                            onClick = { }
                        )
                    }
                }
            }
        }
    }

    // ═══ 检查更新结果弹窗 ═══
    updateResult?.let { info ->
        if (!isDownloadingUpdate && updateError == null) {
            com.smartledger.ui.components.SmartLedgerDialog(
                onDismissRequest = { updateResult = null },
                iconTint = SmartLedgerColors.accent,
                title = "发现新版本 ${info.versionName}",
                text = null,
                scrollable = true,
                content = {
                    UpdatePromptContent(
                        currentVersion = appVersionLabel,
                        latestVersion = info.versionName,
                        releaseNotes = info.releaseNotes,
                        stronglyRecommend = com.smartledger.util.UpdateChecker.isFarBehind(
                            appVersionLabel,
                            info.versionName,
                        ),
                    )
                },
                confirmText = if (info.apkUrl.isNullOrBlank()) "前往下载页" else "应用内下载",
                onConfirm = {
                    if (info.apkUrl.isNullOrBlank()) {
                        com.smartledger.util.UpdateChecker.openDownloadPage(context, info)
                        updateResult = null
                    } else {
                        startApkDownload(info)
                    }
                },
                dismissText = "稍后再说",
                onDismiss = { updateResult = null }
            )
        }
    }

    // ═══ 下载进度 ═══
    if (isDownloadingUpdate) {
        com.smartledger.ui.components.SmartLedgerDialog(
            onDismissRequest = { },
            iconTint = SmartLedgerColors.accent,
            title = "正在下载更新",
            text = "已下载 $downloadProgress%，请保持网络畅通…",
            confirmText = null,
            dismissText = "",
            content = {
                LinearProgressIndicator(
                    progress = downloadProgress / 100f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = SmartLedgerColors.accent,
                    trackColor = SmartLedgerColors.border
                )
            }
        )
    }

    // 授权安装未知应用后可继续
    pendingInstallFile?.let { apk ->
        com.smartledger.ui.components.SmartLedgerDialog(
            onDismissRequest = { pendingInstallFile = null },
            iconTint = SmartLedgerColors.accent,
            title = "安装更新",
            text = "安装包已下载完成。若已允许安装未知应用，请点击继续安装。",
            confirmText = "继续安装",
            onConfirm = {
                val ok = com.smartledger.util.UpdateChecker.installApk(context, apk)
                if (ok) {
                    pendingInstallFile = null
                    Toast.makeText(context, "请按提示完成安装", Toast.LENGTH_SHORT).show()
                } else {
                    updateError = "仍未获得安装权限，请在系统设置中允许本应用安装未知应用。"
                }
            },
            dismissText = "取消",
            onDismiss = { pendingInstallFile = null }
        )
    }

    if (showNoUpdate) {
        com.smartledger.ui.components.SmartLedgerDialog(
            onDismissRequest = { showNoUpdate = false },
            iconTint = SmartLedgerColors.income,
            title = "已是最新版本",
            text = noUpdateMessage.ifBlank {
                "当前版本 $appVersionLabel 已是最新，无需更新。"
            },
            confirmText = "好的",
            onConfirm = { showNoUpdate = false }
        )
    }

    updateError?.let { msg ->
        val retryInfo = updateResult?.takeIf { !it.apkUrl.isNullOrBlank() }
        val cachedPct = retryInfo?.let {
            com.smartledger.util.UpdateChecker.partialDownloadPercent(context, it)
        } ?: 0
        com.smartledger.ui.components.SmartLedgerDialog(
            onDismissRequest = { updateError = null },
            iconTint = SmartLedgerColors.expense,
            title = if (retryInfo != null) "下载失败" else "检查更新失败",
            text = if (retryInfo != null && cachedPct > 0) {
                "$msg\n\n已下载 ${cachedPct}%，重新下载将从断点继续。"
            } else {
                msg
            },
            confirmText = if (retryInfo != null) "重新下载" else "好的",
            onConfirm = {
                if (retryInfo != null) {
                    startApkDownload(retryInfo)
                } else {
                    updateError = null
                }
            },
            dismissText = if (retryInfo != null) "取消" else "",
            onDismiss = { updateError = null }
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = SmartLedgerColors.fgSecondary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)
    )
}

@Composable
private fun ThemeOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = SmartLedgerColors.fg,
            modifier = Modifier.weight(1f)
        )
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = SmartLedgerColors.accent,
                unselectedColor = SmartLedgerColors.fgSecondary
            )
        )
    }
}

@Composable
private fun SwitchItem(
    label: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = SmartLedgerColors.fg
            )
            Text(
                description,
                modifier = Modifier.padding(top = 3.dp),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = SmartLedgerColors.fgSecondary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                checkedTrackColor = SmartLedgerColors.accent,
                uncheckedThumbColor = androidx.compose.ui.graphics.Color.White,
                uncheckedTrackColor = SmartLedgerColors.border
            )
        )
    }
}

@Composable
private fun MenuSettingItem(
    label: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = SmartLedgerColors.fg
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    modifier = Modifier.padding(top = 3.dp),
                    fontSize = 13.sp,
                    color = SmartLedgerColors.fgSecondary
                )
            }
        }
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = SmartLedgerColors.fgSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun DividerLine() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = SmartLedgerColors.border,
        thickness = 0.5.dp
    )
}

private fun openNotificationListenerSettings(context: Context) {
    com.smartledger.service.ListenerStatus.openListenerSettings(context)
}
