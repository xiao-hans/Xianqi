package com.xianqi.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianqi.music.player.SleepTimerOption
import com.xianqi.music.player.ThemeMode
import com.xianqi.music.ui.glass.GlassActionButton
import com.xianqi.music.ui.glass.GlassChip
import com.xianqi.music.ui.glass.GlassSurface
import com.xianqi.music.ui.glass.GlassTextField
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
    onOpenOnlineLiked: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
) {
    val onlineActions = actions as? OnlineActions
    var showDiagnostics by remember { mutableStateOf(false) }
    var expandCustomSources by remember { mutableStateOf(onlineActions != null && !state.online.source.builtIn) }
    val currentAccent = ThemeAccent.fromKey(state.settings.themeAccent)
    val themeModes = listOf(ThemeMode.Light, ThemeMode.Dark, ThemeMode.System)
    val themeIdx = themeModes.indexOf(state.settings.themeMode).coerceAtLeast(0)
    val heroDeep = lerp(Palette.BrandSecondary, Color.Black, if (Palette.IsDark) 0.56f else 0.14f)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            "我的",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = Palette.TextPrimary,
        )

        // Brand & unified listening stats hero card
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(heroDeep, Palette.Brand)))
                .padding(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    XianqiEmblem(
                        Modifier.size(46.dp),
                        backgroundColor = Color.White.copy(alpha = 0.22f),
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
                            "v${state.appVersion} · 在线直连 + 本地曲库 · 无广告",
                            color = Color.White.copy(alpha = 0.86f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    StatBadge("${state.online.shelf.likedSongs.size}", "在线喜欢", Modifier.weight(1f))
                    StatBadge("${state.online.shelf.customPlaylistNames.size}", "在线歌单", Modifier.weight(1f))
                    StatBadge("${state.library.tracks.size}", "本地曲库", Modifier.weight(1f))
                    StatBadge("${state.library.totalPlays}", "累计播放", Modifier.weight(1f))
                }
            }
        }

        // Quick shortcuts
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassSurface(
                shape = RoundedCornerShape(18.dp),
                liquid = false,
                elevation = 3.dp,
                modifier = Modifier
                    .weight(1f)
                    .tactileClickable(pressedScale = 0.96f, haptic = true, onClick = onOpenOnlineLiked),
            ) {
                Row(
                    Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color(0x26E03E52)),
                        contentAlignment = Alignment.Center,
                    ) {
                        XianqiIcon(XIcon.HeartFilled, color = XianqiHeartRed, size = 18.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("我喜欢的音乐", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${state.online.shelf.likedSongs.size} 首", style = MaterialTheme.typography.labelSmall, color = Palette.TextSecondary)
                    }
                }
            }
            GlassSurface(
                shape = RoundedCornerShape(18.dp),
                liquid = false,
                elevation = 3.dp,
                modifier = Modifier
                    .weight(1f)
                    .tactileClickable(enabled = actions != null, pressedScale = 0.96f, haptic = true) {
                        actions?.importAudio()
                    },
            ) {
                Row(
                    Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Palette.AccentSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        XianqiIcon(XIcon.Plus, color = Palette.Brand, size = 18.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("导入本地音乐", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("多选音频文件", style = MaterialTheme.typography.labelSmall, color = Palette.TextSecondary)
                    }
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

        if (onlineActions != null) {
            SettingsCard(title = "在线音源与服务器扩展") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill("网易云音乐 · 内置可用", Palette.TextPrimary, Palette.SearchBg, Modifier.weight(1f))
                    StatusPill("Audius · 内置可用", Palette.TextPrimary, Palette.SearchBg, Modifier.weight(1f))
                }
                Text(
                    "无需部署服务器即可使用聚合搜索、榜单、推荐与播放。如需接入自建接口，可展开下方扩展配置。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.TextSecondary,
                )
                GlassChip(
                    text = if (expandCustomSources) "收起服务器扩展" else "自定义服务器扩展",
                    selected = expandCustomSources,
                    accentSelected = expandCustomSources,
                    compact = true,
                    onClick = { expandCustomSources = !expandCustomSources },
                )
                if (expandCustomSources) {
                    val customSources = MusicSource.entries.filterNot { it.builtIn }
                    val activeCustom = state.online.source.takeIf { !it.builtIn } ?: customSources.first()
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        customSources.forEach { source ->
                            GlassChip(
                                text = source.label,
                                selected = state.online.source == source,
                                accentSelected = true,
                                compact = true,
                                onClick = { onlineActions.configure(source) },
                            )
                        }
                    }
                    GlassTextField(
                        value = if (!state.online.source.builtIn) state.online.endpoint else "",
                        onValueChange = { onlineActions.configure(activeCustom, it) },
                        placeholder = "HTTPS 服务地址（不含查询参数或凭证）",
                        leadingIcon = null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val hint = when (activeCustom) {
                        MusicSource.Netease -> "填写自建 NeteaseCloudMusicApi 根地址"
                        MusicSource.QQ -> "填写自建 musicApi 服务入口"
                        MusicSource.Xinghai -> "先配置网易云搜索服务，再填写星海解析地址"
                        MusicSource.Youtube -> "填写 yt_search 服务地址，点歌后在外部打开"
                        else -> ""
                    }
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionButton(
                            text = "用该源去搜索",
                            height = 36.dp,
                            onClick = {
                                if (state.online.source.builtIn) onlineActions.configure(activeCustom)
                                onOpenSearch()
                            },
                        )
                        GlassChip(
                            text = "恢复内置聚合",
                            compact = true,
                            onClick = { onlineActions.configure(MusicSource.All) },
                        )
                    }
                }
            }
        }

        SettingsCard(title = "本地曲库与诊断") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (actions != null) {
                    GlassActionButton(
                        text = "导入音频",
                        onClick = actions::importAudio,
                        leadingIcon = { XianqiIcon(XIcon.Plus, color = Palette.OnBrand, size = 14.dp) },
                    )
                    GlassActionButton(
                        text = "导入文件夹",
                        onClick = actions::importFolder,
                        prominent = false,
                        leadingIcon = { XianqiIcon(XIcon.Folder, color = Palette.Brand, size = 14.dp) },
                    )
                    GlassChip(text = "检查文件", onClick = actions::verifyLibraryFiles)
                }
            }
            if (state.missingTrackIds.isNotEmpty()) {
                Text(
                    "检测到 ${state.missingTrackIds.size} 首音频暂时无法读取，请在曲库菜单中重新导入或移除。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Danger,
                )
            }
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
private fun StatusPill(text: String, fg: Color, bg: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun StatBadge(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(alpha = 0.84f), style = MaterialTheme.typography.labelSmall)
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
