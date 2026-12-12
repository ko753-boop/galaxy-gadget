package com.personal.sessiontimer.ui

import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.personal.sessiontimer.data.InstalledApp
import com.personal.sessiontimer.data.SettingsRepository
import com.personal.sessiontimer.data.TimerSettings
import com.personal.sessiontimer.service.SessionPhase
import com.personal.sessiontimer.util.SystemSetupState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    settings: TimerSettings,
    setupState: SystemSetupState,
    sessionPhase: SessionPhase,
    isServiceConnected: Boolean,
    installedApps: List<InstalledApp>,
    isLoadingApps: Boolean,
    onToggleMasterSwitch: (Boolean) -> Unit,
    onLimitMinutesChange: (Int) -> Unit,
    onGraceSecondsChange: (Int) -> Unit,
    onToggleMonitoredPackage: (String, Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onResolveNotificationSetup: () -> Unit,
    onRequestBatteryOptimizationExclusion: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit,
    onRefreshStatus: () -> Unit,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSelectedOnly by rememberSaveable { mutableStateOf(false) }
    var showRestrictedHelp by rememberSaveable { mutableStateOf(!setupState.isAccessibilityEnabled) }

    val installedPackageMap = remember(installedApps) {
        installedApps.associateBy { it.packageName }
    }

    val filteredApps = remember(installedApps, searchQuery, showSelectedOnly, settings.monitoredPackages) {
        val query = searchQuery.trim().lowercase()
        installedApps
            .filter { app ->
                val matchesQuery = query.isEmpty() ||
                    app.label.lowercase().contains(query) ||
                    app.packageName.lowercase().contains(query)
                val matchesSelection = !showSelectedOnly || app.packageName in settings.monitoredPackages
                matchesQuery && matchesSelection
            }
            .sortedWith(
                compareByDescending<InstalledApp> { it.packageName in settings.monitoredPackages }
                    .thenByDescending { it.isFeatured }
                    .thenBy { it.label.lowercase() }
            )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "セッションタイマー",
                        fontWeight = FontWeight.Bold,
                    )
                },
                actions = {
                    IconButton(onClick = onRefreshStatus) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "権限状態を再確認",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. マスタースイッチ
            item(key = "master_switch") {
                MasterSwitchCard(
                    enabled = settings.isServiceEnabled,
                    isAccessibilityEnabled = setupState.isAccessibilityEnabled,
                    isServiceConnected = isServiceConnected,
                    sessionPhase = sessionPhase,
                    monitoredCount = settings.monitoredPackages.size,
                    onToggle = onToggleMasterSwitch,
                )
            }

            // 2. 権限・セットアップステータス (Galaxy / One UI 対応)
            item(key = "permissions_card") {
                PermissionsSetupCard(
                    setupState = setupState,
                    showRestrictedHelp = showRestrictedHelp,
                    onToggleRestrictedHelp = { showRestrictedHelp = !showRestrictedHelp },
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onResolveNotificationSetup = onResolveNotificationSetup,
                    onRequestBatteryOptimizationExclusion = onRequestBatteryOptimizationExclusion,
                    onOpenAppDetailsSettings = onOpenAppDetailsSettings,
                )
            }

            // 3. 時間設定カード
            item(key = "timer_settings_card") {
                TimerSettingsCard(
                    limitMinutes = settings.limitMinutes,
                    graceSeconds = settings.graceSeconds,
                    onLimitMinutesChange = onLimitMinutesChange,
                    onGraceSecondsChange = onGraceSecondsChange,
                )
            }

            // 4. 監視対象アプリのヘッダー・クイック選択・検索欄
            item(key = "apps_header") {
                MonitoredAppsHeader(
                    selectedPackages = settings.monitoredPackages,
                    installedPackageMap = installedPackageMap,
                    searchQuery = searchQuery,
                    showSelectedOnly = showSelectedOnly,
                    onSearchQueryChange = { searchQuery = it },
                    onToggleSelectedOnly = { showSelectedOnly = !showSelectedOnly },
                    onTogglePackage = onToggleMonitoredPackage,
                )
            }

            if (isLoadingApps) {
                item(key = "apps_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else if (filteredApps.isEmpty()) {
                item(key = "apps_empty") {
                    Text(
                        text = if (showSelectedOnly) {
                            "選択中のインストール済みアプリはありません"
                        } else {
                            "該当するアプリが見つかりません"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp, horizontal = 4.dp),
                    )
                }
            } else {
                items(
                    items = filteredApps,
                    key = { it.packageName },
                ) { app ->
                    AppSelectionRow(
                        app = app,
                        checked = app.packageName in settings.monitoredPackages,
                        onCheckedChange = { checked ->
                            onToggleMonitoredPackage(app.packageName, checked)
                        },
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun MasterSwitchCard(
    enabled: Boolean,
    isAccessibilityEnabled: Boolean,
    isServiceConnected: Boolean,
    sessionPhase: SessionPhase,
    monitoredCount: Int,
    onToggle: (Boolean) -> Unit,
) {
    val containerColor = if (enabled && isAccessibilityEnabled) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (enabled && isAccessibilityEnabled) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val statusDescription = when {
        !enabled -> "一時停止中（マスタースイッチOFF）"
        !isAccessibilityEnabled -> "ユーザー補助サービスを有効にすると動作します"
        !isServiceConnected -> "サービス起動待機中（設定を再確認してください）"
        sessionPhase is SessionPhase.Warning -> "警告中: ${sessionPhase.appLabel}"
        sessionPhase is SessionPhase.Monitoring -> {
            val mode = if (sessionPhase.isExtended) "5分延長中" else "計測中"
            "$mode: ${sessionPhase.appLabel}"
        }

        monitoredCount == 0 -> "待機中（監視対象アプリを1つ以上選択してください）"
        else -> "監視待機中（対象: ${monitoredCount}件）"
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (enabled) "監視サービス 有効" else "監視サービス 無効",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = statusDescription,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
            )
        }
    }
}

@Composable
private fun PermissionsSetupCard(
    setupState: SystemSetupState,
    showRestrictedHelp: Boolean,
    onToggleRestrictedHelp: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onResolveNotificationSetup: () -> Unit,
    onRequestBatteryOptimizationExclusion: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit,
) {
    val notificationState = setupState.notificationState
    val notificationSubtitle = when {
        !notificationState.hasRuntimePermission -> "通知の許可が必要です（Android 13以降）"
        !notificationState.areNotificationsEnabled -> "アプリ全体の通知がオフになっています"
        !notificationState.isWarningChannelHighImportance -> "警告チャンネルの重要度を「高（ポップアップ）」にしてください"
        else -> "許可済み・ヘッドアップ通知 有効"
    }
    val notificationActionLabel = when {
        !notificationState.hasRuntimePermission -> "許可する"
        !notificationState.areNotificationsEnabled -> "通知設定"
        else -> "チャンネル設定"
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "権限・セットアップ状態",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                StatusPill(
                    isOk = setupState.isAllReady,
                    okText = "準備完了",
                    ngText = "要設定",
                )
            }

            PermissionStatusRow(
                title = "1. ユーザー補助サービス",
                subtitle = if (setupState.isAccessibilityEnabled) {
                    "有効（フォアグラウンド監視・ホーム復帰が動作可能）"
                } else {
                    "未有効 — 「インストール済みアプリ」から本アプリをオンにしてください"
                },
                isOk = setupState.isAccessibilityEnabled,
                actionLabel = "設定を開く",
                onAction = onOpenAccessibilitySettings,
            )

            HorizontalDivider()

            PermissionStatusRow(
                title = "2. 通知権限・ヘッドアップ重要度",
                subtitle = notificationSubtitle,
                isOk = notificationState.isReady,
                actionLabel = notificationActionLabel,
                onAction = onResolveNotificationSetup,
            )

            HorizontalDivider()

            PermissionStatusRow(
                title = "3. バッテリー最適化の除外",
                subtitle = if (setupState.isBatteryOptimizationIgnored) {
                    "除外済み（バックグラウンド停止を防止）"
                } else {
                    "未除外 — Galaxy / One UI では「制限なし」を推奨します"
                },
                isOk = setupState.isBatteryOptimizationIgnored,
                actionLabel = "最適化を除外",
                onAction = onRequestBatteryOptimizationExclusion,
            )

            HorizontalDivider()

            // Android 13+ APK直接インストール時の制限付き設定ヘルプ
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onToggleRestrictedHelp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "ユーザー補助がグレーアウトする場合（Android 13以降）",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = if (showRestrictedHelp) {
                                Icons.Filled.KeyboardArrowUp
                            } else {
                                Icons.Filled.KeyboardArrowDown
                            },
                            contentDescription = null,
                        )
                    }

                    AnimatedVisibility(visible = showRestrictedHelp) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "APKを直接インストールした場合、セキュリティ保護によりユーザー補助のスイッチがグレーアウトすることがあります。以下の手順で解除してください。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "1. 下のボタンから本アプリの「アプリ情報」を開く\n" +
                                    "2. 画面右上のメニュー（︙）をタップ\n" +
                                    "3. 「制限付き設定を許可」をタップして画面ロック認証を行う\n" +
                                    "4. 再度「1. ユーザー補助サービス」の設定からオンにする",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = onOpenAppDetailsSettings,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "このアプリの「アプリ情報」を開く",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    subtitle: String,
    isOk: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (isOk) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = null,
            tint = if (isOk) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!isOk) {
            Spacer(modifier = Modifier.width(8.dp))
            FilledTonalButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
private fun StatusPill(
    isOk: Boolean,
    okText: String,
    ngText: String,
) {
    val bg = if (isOk) Color(0xFF2E7D32).copy(alpha = 0.14f) else MaterialTheme.colorScheme.errorContainer
    val fg = if (isOk) Color(0xFF1B5E20) else MaterialTheme.colorScheme.onErrorContainer
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = if (isOk) okText else ngText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
        )
    }
}

@Composable
private fun TimerSettingsCard(
    limitMinutes: Int,
    graceSeconds: Int,
    onLimitMinutesChange: (Int) -> Unit,
    onGraceSecondsChange: (Int) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "タイマー設定",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            StepperSliderRow(
                label = "連続利用の制限時間",
                valueText = "${limitMinutes} 分",
                value = limitMinutes,
                min = SettingsRepository.MIN_LIMIT_MINUTES,
                max = SettingsRepository.MAX_LIMIT_MINUTES,
                onValueChange = onLimitMinutesChange,
            )

            HorizontalDivider()

            StepperSliderRow(
                label = "警告通知からホーム復帰までの猶予",
                valueText = "${graceSeconds} 秒",
                value = graceSeconds,
                min = SettingsRepository.MIN_GRACE_SECONDS,
                max = SettingsRepository.MAX_GRACE_SECONDS,
                onValueChange = onGraceSecondsChange,
            )

            Text(
                text = "※ 通知の「今回だけ5分延長」で一時延長できます。ホーム復帰・別アプリ切替が1.5秒以上続いた場合、または画面オフ時にタイマーは自動リセットされます。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StepperSliderRow(
    label: String,
    valueText: String,
    value: Int,
    min: Int,
    max: Int,
    onValueChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = { onValueChange((value - 1).coerceAtLeast(min)) },
                    enabled = value > min,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.size(32.dp),
                ) {
                    Text("−", fontWeight = FontWeight.Bold)
                }
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                OutlinedButton(
                    onClick = { onValueChange((value + 1).coerceAtMost(max)) },
                    enabled = value < max,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.size(32.dp),
                ) {
                    Text("+", fontWeight = FontWeight.Bold)
                }
            }
        }

        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt().coerceIn(min, max)) },
            valueRange = min.toFloat()..max.toFloat(),
        )
    }
}

@Composable
private fun MonitoredAppsHeader(
    selectedPackages: Set<String>,
    installedPackageMap: Map<String, InstalledApp>,
    searchQuery: String,
    showSelectedOnly: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onToggleSelectedOnly: () -> Unit,
    onTogglePackage: (String, Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "監視対象アプリ（選択中: ${selectedPackages.size}件）",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            FilterChip(
                selected = showSelectedOnly,
                onClick = onToggleSelectedOnly,
                label = { Text("選択中のみ") },
            )
        }

        // クイック選択（Instagram / Samsungインターネット）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingsRepository.FEATURED_APPS.forEach { featured ->
                val installed = installedPackageMap[featured.packageName]
                val isSelected = featured.packageName in selectedPackages
                val displayName = installed?.label ?: featured.fallbackLabel
                FilterChip(
                    selected = isSelected,
                    onClick = { onTogglePackage(featured.packageName, !isSelected) },
                    label = {
                        Text(
                            text = if (installed != null) displayName else "$displayName（未導入）",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("アプリ名・パッケージ名で検索") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Filled.Clear,
                            contentDescription = "検索語をクリア",
                        )
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
        )
    }
}

@Composable
private fun AppSelectionRow(
    app: InstalledApp,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (checked) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconImage(
                drawable = app.icon,
                contentDescription = app.label,
                modifier = Modifier.size(40.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Checkbox(
                checked = checked,
                onCheckedChange = onCheckedChange,
            )
        }
    }
}

@Composable
private fun AppIconImage(
    drawable: Drawable?,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val imageBitmap = remember(drawable) {
        drawable?.let {
            runCatching { it.toBitmap(width = 96, height = 96).asImageBitmap() }.getOrNull()
        }
    }

    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap,
            contentDescription = contentDescription,
            modifier = modifier.clip(RoundedCornerShape(10.dp)),
        )
    } else {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = contentDescription.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
