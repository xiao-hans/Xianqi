package com.xianqi.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianqi.music.library.Library
import com.xianqi.music.library.Playlist
import com.xianqi.music.library.Track
import com.xianqi.music.player.*
import com.xianqi.music.ui.glass.CapsuleShape
import com.xianqi.music.ui.glass.GlassActionButton
import com.xianqi.music.ui.glass.GlassChip
import com.xianqi.music.ui.glass.GlassCircleButton
import com.xianqi.music.ui.glass.GlassMotion
import com.xianqi.music.ui.glass.GlassTextField
import com.xianqi.music.ui.glass.LiquidGlassButton
import com.xianqi.music.ui.glass.LiquidModalContainer
import com.xianqi.music.ui.glass.LiquidProgressSlider
import com.xianqi.music.ui.glass.LiquidToggle
import com.xianqi.music.ui.glass.Palette
import com.xianqi.music.ui.glass.tactileClickable

@Composable
internal fun QueueBottomSheet(
    state: LibraryState,
    actions: LibraryActions,
    onDismiss: () -> Unit,
) {
    LiquidModalContainer(onDismiss = onDismiss, maxWidth = 520.dp) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "播放队列 (${state.entries.size})",
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = Palette.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            GlassCircleButton(
                icon = repeatIcon(state.settings.repeatMode),
                contentDescription = "循环模式",
                tint = if (state.settings.repeatMode == RepeatMode.Off) Palette.TextSecondary else Palette.Brand,
                size = 34.dp,
                iconSize = 17.dp,
                onClick = actions::cycleRepeatMode,
            )
            GlassCircleButton(
                icon = XIcon.Shuffle,
                contentDescription = "随机播放",
                tint = if (state.settings.shuffleEnabled) Palette.Brand else Palette.TextSecondary,
                size = 34.dp,
                iconSize = 17.dp,
                onClick = actions::toggleShuffle,
            )
            if (state.entries.isNotEmpty()) {
                GlassChip(text = "清空", compact = true, onClick = actions::clearQueue)
            }
        }
        HorizontalDivider(color = Palette.Divider)
        if (state.entries.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                Text("当前播放队列为空", color = Palette.TextSecondary)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 280.dp).padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(state.entries, key = { _, song -> song.id }) { index, song ->
                    val active = index == state.index
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) Palette.AccentSoft else Color.Transparent)
                            .tactileClickable(pressedScale = 0.98f, haptic = true) { actions.selectQueue(index) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (active) {
                            Box(Modifier.widthIn(min = 22.dp), contentAlignment = Alignment.Center) {
                                PlayingEqualizerBars(isPlaying = state.playRequested && state.stage == Stage.Playing, color = Palette.Brand)
                            }
                        } else {
                            Text(
                                (index + 1).toString().padStart(2, '0'),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = Palette.TextSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(min = 22.dp),
                            )
                        }
                        Text(
                            song.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = if (active) Palette.Brand else Palette.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .tactileClickable(pressedScale = 0.85f, haptic = true) { actions.removeFromQueue(index) },
                            contentAlignment = Alignment.Center,
                        ) {
                            XianqiIcon(XIcon.Close, color = Palette.TextSecondary, size = 15.dp, contentDescription = "移出队列")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TrackActionBottomSheet(
    track: Track,
    isFavorite: Boolean,
    coverBitmap: ImageBitmap?,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onEnqueue: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onEditMeta: () -> Unit,
    onImportLyrics: () -> Unit,
    onDelete: () -> Unit,
) {
    LiquidModalContainer(onDismiss = onDismiss, maxWidth = 440.dp) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TrackArtwork(track.id, displayTitle(track), coverBitmap, Modifier.size(48.dp), cornerRadius = 12.dp)
            Column(Modifier.weight(1f)) {
                Text(displayTitle(track), fontWeight = FontWeight.Bold, color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(trackSubtitle(track), style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        HorizontalDivider(color = Palette.Divider)
        Column(
            Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(top = 4.dp),
        ) {
            SheetActionRow(XIcon.PlayNext, "下一首播放", onClick = onPlayNext)
            SheetActionRow(XIcon.QueueList, "加入播放队列", onClick = onEnqueue)
            SheetActionRow(
                if (isFavorite) XIcon.HeartFilled else XIcon.HeartOutline,
                if (isFavorite) "取消收藏" else "收藏到我喜欢",
                tint = if (isFavorite) XianqiHeartRed else Palette.TextPrimary,
                onClick = onToggleFavorite,
            )
            SheetActionRow(XIcon.AddToPlaylist, "添加到歌单", onClick = onAddToPlaylist)
            SheetActionRow(XIcon.Edit, "编辑歌曲信息", onClick = onEditMeta)
            SheetActionRow(XIcon.Lyrics, if (track.lyrics.isBlank()) "导入 LRC 歌词" else "更换 LRC 歌词", onClick = onImportLyrics)
            SheetActionRow(XIcon.Trash, "从曲库移除", tint = Palette.Danger, onClick = onDelete)
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: XIcon,
    label: String,
    tint: Color = Palette.TextPrimary,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .tactileClickable(pressedScale = 0.98f, haptic = true, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        XianqiIcon(icon, color = tint, size = 20.dp)
        Text(label, color = tint, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun AudioEffectsBottomSheet(
    settings: AppSettings,
    actions: LibraryActions,
    onDismiss: () -> Unit,
) {
    LiquidModalContainer(onDismiss = onDismiss, maxWidth = 540.dp) {
        Text("音效与倍速", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Palette.TextPrimary)
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier.fillMaxWidth().heightIn(max = 310.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("播放倍速", style = MaterialTheme.typography.titleSmall, color = Palette.Brand)
                Text(
                    formatSpeed(settings.playbackSpeed),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = Palette.TextSecondary,
                )
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SupportedPlaybackSpeeds.forEach { speed ->
                    GlassChip(
                        text = formatSpeed(speed),
                        selected = settings.playbackSpeed == speed,
                        accentSelected = true,
                        onClick = { actions.setPlaybackSpeed(speed) },
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("跳过静音片段", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Palette.TextPrimary)
                    Text("自动跳过曲目开头与停顿中的空白音频", style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary)
                }
                Spacer(Modifier.width(10.dp))
                LiquidToggle(
                    checked = settings.skipSilence,
                    onCheckedChange = { actions.toggleSkipSilence() },
                )
            }

            HorizontalDivider(color = Palette.Divider)

            Text("均衡器预设", style = MaterialTheme.typography.titleSmall, color = Palette.Brand)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EqPreset.entries.forEach { preset ->
                    GlassChip(
                        text = preset.label,
                        selected = settings.eqPreset == preset,
                        accentSelected = true,
                        onClick = { actions.setEqPreset(preset) },
                    )
                }
            }

            val bands = settings.effectiveEqBands()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EqBandLabels.forEachIndexed { idx, label ->
                    val db = bands.getOrElse(idx) { 0 }
                    val frac = ((db + 12f) / 24f).coerceIn(0f, 1f)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = Palette.TextSecondary,
                            modifier = Modifier.width(44.dp),
                        )
                        LiquidProgressSlider(
                            fraction = frac,
                            enabled = true,
                            accentColor = Palette.Brand,
                            inactiveColor = Palette.Divider,
                            height = 24.dp,
                            onSeekCommit = { f -> actions.setCustomEqBand(idx, (f * 24f - 12f).toInt()) },
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${if (db > 0) "+" else ""}${db}dB",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = Palette.TextPrimary,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(44.dp),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("低音增强", style = MaterialTheme.typography.titleSmall, color = Palette.Brand)
                    Text(
                        "${settings.bassBoostStrength / 10}%",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = Palette.TextSecondary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(min = 44.dp),
                    )
                }
                LiquidProgressSlider(
                    fraction = (settings.bassBoostStrength / 1000f).coerceIn(0f, 1f),
                    enabled = true,
                    accentColor = Palette.Brand,
                    inactiveColor = Palette.Divider,
                    height = 24.dp,
                    onSeekCommit = { f -> actions.setBassBoost((f * 1000f).toInt()) },
                )
            }
            Text(
                "提示：部分模拟器虚拟声卡会忽略均衡器增益，真机与耳机下生效。",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextSecondary,
            )
        }
    }
}

@Composable
internal fun SleepTimerBottomSheet(
    current: SleepTimerState,
    onSelect: (SleepTimerOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val isDark = Palette.IsDark
    val isActive = current.option != SleepTimerOption.Off
    val gridRows = remember {
        SleepTimerOption.entries
            .filter { it != SleepTimerOption.Off }
            .sortedBy { if (it == SleepTimerOption.EndOfTrack) 1 else 0 }
            .chunked(2)
    }

    LiquidModalContainer(onDismiss = onDismiss, maxWidth = 420.dp) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            XianqiIcon(
                XIcon.Timer,
                color = if (isActive) Palette.Brand else Palette.TextSecondary,
                size = 19.dp,
            )
            Text(
                "定时关闭",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Palette.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .clip(CapsuleShape)
                    .background(if (isActive) Palette.AccentSoft else Palette.SearchBg)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = if (isActive) "运行中" else "未开启",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isActive) Palette.Brand else Palette.TextSecondary,
                )
            }
        }

        // Large tabular countdown status display inspired by Mose Time Roller.
        val readoutShape = RoundedCornerShape(18.dp)
        val readoutBg by animateColorAsState(
            targetValue = when {
                isActive -> Palette.AccentSoft
                isDark -> Color.White.copy(alpha = 0.05f)
                else -> Palette.SearchBg.copy(alpha = 0.80f)
            },
            animationSpec = GlassMotion.ColorTween,
            label = "timerReadoutBg",
        )
        val readoutBorder by animateColorAsState(
            targetValue = if (isActive) {
                Palette.Brand.copy(alpha = if (isDark) 0.45f else 0.30f)
            } else {
                Palette.CardBorder
            },
            animationSpec = GlassMotion.ColorTween,
            label = "timerReadoutBorder",
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(readoutShape)
                .background(readoutBg)
                .border(1.dp, readoutBorder, readoutShape)
                .padding(horizontal = 16.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = current.option,
                transitionSpec = {
                    fadeIn(tween(180, easing = GlassMotion.FluidEase)) togetherWith
                        fadeOut(tween(140, easing = GlassMotion.ExitEase))
                },
                label = "sleepTimerReadout",
            ) { option ->
                val primaryText = when (option) {
                    SleepTimerOption.Off -> "00:00"
                    SleepTimerOption.EndOfTrack -> "播完即停"
                    else -> {
                        val ms = if (option == current.option) current.remainingMs ?: option.durationMs else option.durationMs
                        formatCountdown(ms ?: 0L)
                    }
                }
                val secondaryText = when (option) {
                    SleepTimerOption.Off -> "选择时长后自动暂停播放"
                    SleepTimerOption.EndOfTrack -> "当前曲目结束后自动暂停"
                    else -> "已设定 ${option.label} · 到期自动暂停"
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = primaryText,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = if (option == SleepTimerOption.EndOfTrack) 26.sp else 38.sp,
                            lineHeight = if (option == SleepTimerOption.EndOfTrack) 32.sp else 44.sp,
                            letterSpacing = if (option == SleepTimerOption.EndOfTrack) 0.5.sp else 1.2.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.Bold,
                        color = if (option == SleepTimerOption.Off) Palette.TextSecondary.copy(alpha = 0.72f) else Palette.Brand,
                        maxLines = 1,
                    )
                    Text(
                        text = secondaryText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = Palette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 2-column tactile capsule grid preserving every SleepTimerOption entry.
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            gridRows.forEach { row ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { option ->
                        SleepTimerCapsule(
                            option = option,
                            selected = current.option == option,
                            onClick = {
                                onSelect(option)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            SleepTimerCapsule(
                option = SleepTimerOption.Off,
                selected = current.option == SleepTimerOption.Off,
                onClick = {
                    onSelect(SleepTimerOption.Off)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SleepTimerCapsule(
    option: SleepTimerOption,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = Palette.IsDark
    val fill by animateColorAsState(
        targetValue = when {
            selected -> Palette.AccentSoft
            isDark -> Color.White.copy(alpha = 0.06f)
            else -> Palette.SearchBg.copy(alpha = 0.85f)
        },
        animationSpec = GlassMotion.ColorTween,
        label = "timerPillFill",
    )
    val border by animateColorAsState(
        targetValue = if (selected) Palette.Brand else Palette.CardBorder,
        animationSpec = GlassMotion.ColorTween,
        label = "timerPillBorder",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) Palette.Brand else Palette.TextPrimary,
        animationSpec = GlassMotion.ColorTween,
        label = "timerPillText",
    )

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CapsuleShape)
            .background(fill)
            .border(if (selected) 1.25.dp else 0.75.dp, border, CapsuleShape)
            .tactileClickable(pressedScale = 0.96f, haptic = true, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = option.label,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Palette.Brand),
                contentAlignment = Alignment.Center,
            ) {
                XianqiIcon(XIcon.Check, color = Palette.OnBrand, size = 11.dp)
            }
        }
    }
}

@Composable
internal fun AddToPlaylistBottomSheet(
    title: String,
    library: Library,
    coverBitmap: (Long) -> ImageBitmap?,
    onDismiss: () -> Unit,
    onAppend: (Long) -> Unit,
    onCreateAndAppend: (String) -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    val error = playlistNameError(library, newName)
    LiquidModalContainer(onDismiss = onDismiss, maxWidth = 460.dp) {
        Text("添加到歌单", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Palette.TextPrimary)
        Text(title, style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        if (library.playlists.isNotEmpty()) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 180.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(library.playlists, key = { it.id }) { playlist ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .tactileClickable(pressedScale = 0.98f, haptic = true) { onAppend(playlist.id) }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PlaylistCoverArt(playlist, library, coverBitmap, Modifier.size(42.dp), cornerRadius = 10.dp)
                        Column(Modifier.weight(1f)) {
                            Text(playlist.name, fontWeight = FontWeight.Medium, color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${playlist.items.size} 首", style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = Palette.TextSecondary)
                        }
                        XianqiIcon(XIcon.Plus, color = Palette.Brand, size = 18.dp)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Palette.Divider)
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassTextField(
                value = newName,
                onValueChange = { newName = it },
                placeholder = "新建歌单并加入",
                leadingIcon = XIcon.Playlist,
                imeAction = ImeAction.Done,
                onSearch = { if (error == null) onCreateAndAppend(newName.trim()) },
                modifier = Modifier.weight(1f),
            )
            GlassActionButton(
                text = "创建",
                enabled = error == null,
                height = 46.dp,
                onClick = { onCreateAndAppend(newName.trim()) },
            )
        }
        if (newName.isNotEmpty() && error != null) {
            Text(error, color = Palette.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
internal fun LiquidConfirmModal(
    title: String,
    message: String,
    confirmText: String,
    destructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    LiquidModalContainer(onDismiss = onDismiss, maxWidth = 420.dp) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Palette.TextPrimary)
        Spacer(Modifier.height(10.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Palette.TextSecondary)
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LiquidGlassButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f).height(44.dp),
            ) {
                Text("取消", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Palette.TextPrimary)
            }
            LiquidGlassButton(
                onClick = onConfirm,
                tint = if (destructive) Palette.Danger else Palette.Brand,
                modifier = Modifier.weight(1f).height(44.dp),
            ) {
                Text(
                    confirmText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (destructive) Color.White else Palette.OnBrand,
                )
            }
        }
    }
}

@Composable
internal fun PlaylistNameDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    library: Library,
    exceptId: Long?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var input by remember(initialName) { mutableStateOf(initialName) }
    val error = playlistNameError(library, input, exceptId)
    LiquidModalContainer(onDismiss = onDismiss, maxWidth = 420.dp) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Palette.TextPrimary)
        Spacer(Modifier.height(14.dp))
        GlassTextField(
            value = input,
            onValueChange = { input = it },
            placeholder = "歌单名称",
            leadingIcon = XIcon.Playlist,
            imeAction = ImeAction.Done,
            onSearch = { if (error == null) onConfirm(input.trim()) },
        )
        if (input.isNotEmpty() && error != null) {
            Text(error, color = Palette.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LiquidGlassButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(44.dp)) {
                Text("取消", color = Palette.TextPrimary, fontWeight = FontWeight.SemiBold)
            }
            GlassActionButton(
                text = confirmLabel,
                enabled = error == null,
                height = 44.dp,
                onClick = { onConfirm(input.trim()) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun EditTrackMetaDialog(
    track: Track,
    onDismiss: () -> Unit,
    onSave: (title: String, artist: String, album: String) -> Unit,
) {
    var title by remember(track.id) { mutableStateOf(displayTitle(track)) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    LiquidModalContainer(onDismiss = onDismiss, maxWidth = 440.dp) {
        Text("编辑歌曲信息", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Palette.TextPrimary)
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassTextField(value = title, onValueChange = { title = it }, label = "歌名", placeholder = "输入歌名", leadingIcon = null, imeAction = ImeAction.Next)
            GlassTextField(value = artist, onValueChange = { artist = it }, label = "艺人", placeholder = "输入艺人", leadingIcon = null, imeAction = ImeAction.Next)
            GlassTextField(value = album, onValueChange = { album = it }, label = "专辑", placeholder = "输入专辑", leadingIcon = null, imeAction = ImeAction.Done)
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LiquidGlassButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(44.dp)) {
                Text("取消", color = Palette.TextPrimary, fontWeight = FontWeight.SemiBold)
            }
            GlassActionButton(
                text = "保存",
                enabled = title.trim().isNotEmpty(),
                height = 44.dp,
                onClick = { onSave(title.trim(), artist.trim(), album.trim()) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun AddTracksFromLibraryDialog(
    playlist: Playlist,
    tracks: List<Track>,
    coverBitmap: (Long) -> ImageBitmap?,
    onDismiss: () -> Unit,
    onAdd: (Long) -> Unit,
) {
    LiquidModalContainer(onDismiss = onDismiss, maxWidth = 460.dp) {
        Text("添加到「${playlist.name}」", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Palette.TextPrimary)
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.heightIn(max = 260.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(tracks, key = { it.id }) { track ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .tactileClickable(pressedScale = 0.98f, haptic = true) { onAdd(track.id) }
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TrackArtwork(track.id, displayTitle(track), coverBitmap(track.id), Modifier.size(38.dp), cornerRadius = 8.dp)
                    Column(Modifier.weight(1f)) {
                        Text(displayTitle(track), color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(trackSubtitle(track), style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    XianqiIcon(XIcon.Plus, color = Palette.Brand, size = 17.dp)
                }
            }
        }
    }
}
