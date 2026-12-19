package com.xianqi.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianqi.music.player.SleepTimerOption
import com.xianqi.music.player.ThemeMode
import com.xianqi.music.ui.glass.GlassActionButton
import com.xianqi.music.ui.glass.GlassChip
import com.xianqi.music.ui.glass.GlassSurface
import com.xianqi.music.ui.glass.LiquidSegmentedControl
import com.xianqi.music.ui.glass.Palette
import com.xianqi.music.ui.glass.ThemeAccent
import com.xianqi.music.ui.glass.ThemeAccentOrb
import com.xianqi.music.ui.glass.tactileClickable

@Composable
internal fun SettingsTab(
    state: LibraryState,
    actions: LibraryActions?,
    contentPadding: PaddingValues,
    onOpenEffects: () -> Unit,
    onOpenSleepTimer: () -> Unit,
) {
    var showDiagnostics by remember { mutableStateOf(false) }
    val currentAccent = ThemeAccent.fromKey(state.settings.themeAccent)
    val themeModes = listOf(ThemeMode.Light, ThemeMode.Dark, ThemeMode.System)
    val themeIdx = themeModes.indexOf(state.settings.themeMode).coerceAtLeast(0)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            "我的",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = Palette.TextPrimary,
        )

        // Brand & Listening stats hero card
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            if (Palette.IsDark) Color(0xFF101920) else Palette.BrandSecondary,
                            Palette.Brand,
                        ),
                    ),
                )
                .padding(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    XianqiEmblem(
                        Modifier.size(46.dp),
                        backgroundColor = Color.White.copy(alpha = 0.20f),
                        waveColor = Color.White,
                    )
                    Column {
                        Text(
                            "弦栖 · Xianqi",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "v${state.appVersion} · 本地纯净模式（无账号 / 无广告）",
                            color = Color.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatBadge("${state.library.tracks.size}", "曲库曲目")
                    StatBadge("${state.library.favorites.size}", "我喜欢")
                    StatBadge("${state.library.playlists.size}", "自建歌单")
                    StatBadge("${state.library.totalPlays}", "累计播放")
                }
            }
        }

        SettingsCard(title = "外观主题与色板") {
            LiquidSegmentedControl(
                items = themeModes.map(::themeModeLabel),
                selectedIndex = themeIdx,
                onSelect = { idx -> actions?.setThemeMode(themeModes[idx]) },
                height = 40.dp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "主题强调色 · ${currentAccent.label}",
                style = MaterialTheme.typography.labelMedium,
                color = Palette.TextSecondary,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThemeAccent.entries.forEach { accent ->
                    ThemeAccentOrb(
                        accent = accent,
                        selected = accent == currentAccent,
                        onClick = { actions?.setThemeAccent(accent.key) },
                        size = 34.dp,
                    )
                }
            }
        }

        SettingsCard(title = "播放与音效") {
            SettingsActionItem(
                icon = XIcon.Equalizer,
                title = "音效与倍速",
                subtitle = "预设：${state.settings.eqPreset.label} · 倍速 ${formatSpeed(state.settings.playbackSpeed)} · 跳过静音 ${if (state.settings.skipSilence) "开" else "关"}",
                onClick = onOpenEffects,
            )
            HorizontalDivider(color = Palette.Divider)
            SettingsActionItem(
                icon = XIcon.Timer,
                title = "定时关闭",
                subtitle = if (state.sleepTimer.option == SleepTimerOption.Off) "未开启" else sleepTimerBadge(state.sleepTimer),
                onClick = onOpenSleepTimer,
            )
        }

        SettingsCard(title = "曲库与文件管理") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (actions != null) {
                    GlassActionButton(
                        text = "导入音频",
                        onClick = actions::importAudio,
                        leadingIcon = {
                            XianqiIcon(XIcon.Plus, color = Palette.OnBrand, size = 14.dp)
                        },
                    )
                    GlassActionButton(
                        text = "导入文件夹",
                        onClick = actions::importFolder,
                        prominent = false,
                        leadingIcon = {
                            XianqiIcon(XIcon.Folder, color = Palette.Brand, size = 14.dp)
                        },
                    )
                    GlassChip(
                        text = "检查文件",
                        onClick = actions::verifyLibraryFiles,
                    )
                }
            }
            if (state.missingTrackIds.isNotEmpty()) {
                Text(
                    "检测到 ${state.missingTrackIds.size} 首音频暂时无法读取，请在曲库菜单中重新导入或移除。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Danger,
                )
            }
        }

        SettingsCard(title = "在线源与本机诊断") {
            Text(
                "在线目录：已关闭（Audius 待核准 / Jamendo 仅作非商业候补）。所有诊断数据仅留在本机。",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextSecondary,
            )
            GlassChip(
                text = if (showDiagnostics) "收起本机诊断" else "查看本机诊断",
                selected = showDiagnostics,
                accentSelected = true,
                compact = true,
                onClick = { showDiagnostics = !showDiagnostics },
            )
            if (showDiagnostics) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Palette.SearchBg)
                        .padding(12.dp),
                ) {
                    Text(
                        localDiagnosticsText(state),
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TextPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatBadge(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun SettingsActionItem(
    icon: XIcon,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .tactileClickable(pressedScale = 0.98f, haptic = true, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Palette.AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            XianqiIcon(icon, color = Palette.Brand, size = 19.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Palette.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary)
        }
        XianqiIcon(XIcon.ChevronRight, color = Palette.TextSecondary, size = 18.dp)
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassSurface(
        shape = RoundedCornerShape(22.dp),
        liquid = false,
        elevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Palette.Brand,
            )
            content()
        }
    }
}
