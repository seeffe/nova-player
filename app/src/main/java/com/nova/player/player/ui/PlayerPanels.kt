@file:OptIn(UnstableApi::class, ExperimentalLayoutApi::class)

package com.nova.player.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.nova.player.data.Prefs
import com.nova.player.player.AudioFx
import com.nova.player.player.Panel
import com.nova.player.player.PlayerActivity
import com.nova.player.player.PlayerHolder
import com.nova.player.util.channelsLabel
import com.nova.player.util.codecName
import com.nova.player.util.formatTime
import com.nova.player.util.speedLabel
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

private val PanelBg = Color(0xF5141519)
private val Muted = Color.White.copy(alpha = 0.6f)

@Composable
fun BoxScope.Panels(a: PlayerActivity) {
    val st = a.st
    var shown by remember { mutableStateOf(Panel.None) }
    if (st.panel != Panel.None) shown = st.panel
    val visible = st.panel != Panel.None

    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .pointerInput(Unit) { detectTapGestures { st.panel = Panel.None } }
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val maxH = maxHeight
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(if (landscape) Alignment.CenterEnd else Alignment.BottomCenter),
            enter = if (landscape) slideInHorizontally { it } + fadeIn() else slideInVertically { it } + fadeIn(),
            exit = if (landscape) slideOutHorizontally { it } + fadeOut() else slideOutVertically { it } + fadeOut(),
        ) {
            Surface(
                modifier = if (landscape) Modifier.fillMaxHeight().width(390.dp)
                else Modifier.fillMaxWidth().heightIn(max = maxH * 0.75f),
                color = PanelBg,
                contentColor = Color.White,
                shape = if (landscape) RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)
                else RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            ) {
                Column(
                    Modifier
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(vertical = 10.dp)
                ) {
                    when (shown) {
                        Panel.Menu -> MenuPanel(a)
                        Panel.Audio -> TracksPanel(a, C.TRACK_TYPE_AUDIO)
                        Panel.Video -> TracksPanel(a, C.TRACK_TYPE_VIDEO)
                        Panel.Subtitle -> SubtitlePanel(a)
                        Panel.Speed -> SpeedPanel(a)
                        Panel.Sleep -> SleepPanel(a)
                        Panel.Eq -> EqPanel()
                        Panel.SubStyle -> SubStylePanel(a)
                        Panel.Info -> InfoPanel(a)
                        Panel.Playlist -> PlaylistPanel(a)
                        Panel.Decoder -> DecoderPanel(a)
                        Panel.None -> {}
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelHeader(title: String, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
private fun ScrollBody(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), content = content)
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = Muted,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun TrackRow(title: String, details: String?, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (selected) Icon(Icons.Rounded.Check, null, tint = primary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = when {
                    selected -> primary
                    enabled -> Color.White
                    else -> Color.White.copy(alpha = 0.4f)
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!details.isNullOrBlank()) Text(details, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}

// ---------------------------------------------------------------------------- menu

@Composable
private fun MenuPanel(a: PlayerActivity) {
    val st = a.st
    PanelHeader("Настройки воспроизведения")
    ScrollBody {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            maxItemsInEachRow = 4,
        ) {
            Tile(Icons.Rounded.Speed, "Скорость", speedLabel(st.speed), active = st.speed != 1f) { st.panel = Panel.Speed }
            Tile(Icons.Rounded.Timer, "Таймер сна", if (st.sleepAt != 0L) "вкл" else null) { st.panel = Panel.Sleep }
            Tile(Icons.Rounded.Audiotrack, "Аудио") { st.panel = Panel.Audio }
            Tile(Icons.Rounded.Subtitles, "Субтитры") { st.panel = Panel.Subtitle }
            if (st.isVideo) Tile(Icons.Rounded.HighQuality, "Качество") { st.panel = Panel.Video }
            Tile(Icons.Rounded.Equalizer, "Эквалайзер", if (Prefs.eqEnabled) "вкл" else null) { st.panel = Panel.Eq }
            Tile(Icons.Rounded.Memory, "Декодер", PlayerActivity.DECODER_NAMES[Prefs.decoderMode], active = false) { st.panel = Panel.Decoder }
            Tile(
                if (st.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                "Повтор",
                when (st.repeatMode) {
                    Player.REPEAT_MODE_ALL -> "все"
                    Player.REPEAT_MODE_ONE -> "один"
                    else -> null
                },
            ) { a.cycleRepeat() }
            if (st.count > 1) Tile(Icons.Rounded.Shuffle, "Перемешать", if (st.shuffle) "вкл" else null) { a.toggleShuffle() }
            if (st.isVideo) Tile(Icons.Rounded.PhotoCamera, "Скриншот") { a.takeScreenshot() }
            if (st.count > 1) Tile(Icons.AutoMirrored.Rounded.PlaylistPlay, "Плейлист") { st.panel = Panel.Playlist }
            if (st.isVideo) Tile(Icons.Rounded.ClosedCaption, "Вид субтитров") { st.panel = Panel.SubStyle }
            if (st.isVideo) Tile(Icons.Rounded.Headphones, "Фон", if (st.bgAudio) "вкл" else null) { a.toggleBackground() }
            Tile(Icons.Rounded.Info, "Информация") { st.panel = Panel.Info }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Tile(icon: ImageVector, label: String, value: String? = null, active: Boolean = value != null, onClick: () -> Unit) {
    Column(
        Modifier
            .width(86.dp)
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(24.dp), tint = if (active) MaterialTheme.colorScheme.primary else Color.White)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(value ?: " ", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------- tracks

private fun languageName(code: String?): String? {
    if (code.isNullOrBlank() || code == "und") return null
    val name = Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault())
    if (name.isBlank() || name == code) return code
    return name.replaceFirstChar { it.titlecase(Locale.getDefault()) }
}

private fun trackTitle(f: Format, n: Int): String {
    val lang = languageName(f.language)
    val label = f.label?.takeIf { it.isNotBlank() }
    return when {
        label != null && lang != null && !label.contains(lang, ignoreCase = true) -> "$label ($lang)"
        label != null -> label
        lang != null -> lang
        else -> "Дорожка $n"
    }
}

private fun trackDetails(f: Format, type: Int): String = when (type) {
    C.TRACK_TYPE_AUDIO -> listOfNotNull(
        codecName(f.sampleMimeType, f.codecs),
        channelsLabel(f.channelCount),
        if (f.sampleRate > 0) "${f.sampleRate / 1000.0} кГц" else null,
        if (f.bitrate > 0) "${f.bitrate / 1000} кбит/с" else null,
    ).joinToString(" · ")
    C.TRACK_TYPE_VIDEO -> listOfNotNull(
        if (f.width > 0) "${f.width}×${f.height}" else null,
        if (f.frameRate > 0) String.format(Locale.US, "%.3g fps", f.frameRate) else null,
        codecName(f.sampleMimeType, f.codecs),
        if (f.bitrate > 0) "${f.bitrate / 1000} кбит/с" else null,
    ).joinToString(" · ")
    else -> listOfNotNull(
        codecName(f.sampleMimeType, f.codecs),
        if ((f.selectionFlags and C.SELECTION_FLAG_FORCED) != 0) "принудительные" else null,
    ).joinToString(" · ")
}

@Composable
private fun TracksPanel(a: PlayerActivity, type: Int) {
    val st = a.st
    val groups = st.tracks.groups.filter { it.type == type }
    PanelHeader(if (type == C.TRACK_TYPE_AUDIO) "Аудиодорожка" else "Качество видео")
    ScrollBody {
        if (type == C.TRACK_TYPE_VIDEO) {
            val auto = a.player?.trackSelectionParameters?.overrides?.values?.none { it.type == C.TRACK_TYPE_VIDEO } ?: true
            TrackRow("Авто", "Выбирается автоматически", auto) { PlayerHolder.autoTrack(C.TRACK_TYPE_VIDEO) }
        }
        if (groups.isEmpty()) {
            Text("Дорожки не найдены", color = Muted, modifier = Modifier.padding(22.dp))
        }
        var n = 0
        groups.forEach { g ->
            for (i in 0 until g.length) {
                n++
                val f = g.getTrackFormat(i)
                val supported = g.isTrackSupported(i)
                TrackRow(
                    title = trackTitle(f, n),
                    details = trackDetails(f, type) + if (!supported) " · не поддерживается" else "",
                    selected = g.isTrackSelected(i),
                    enabled = supported,
                ) { PlayerHolder.selectTrack(g, i) }
            }
        }
        if (type == C.TRACK_TYPE_AUDIO) {
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Color.White.copy(alpha = 0.1f))
            ActionRow(Icons.Rounded.Equalizer, "Эквалайзер") { st.panel = Panel.Eq }
            ActionRow(Icons.Rounded.Memory, "Декодер: ${PlayerActivity.DECODER_NAMES[Prefs.decoderMode]}") { st.panel = Panel.Decoder }
        }
    }
}

@Composable
private fun SubtitlePanel(a: PlayerActivity) {
    val st = a.st
    val groups = st.tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    val anySelected = groups.any { it.isSelected }
    PanelHeader("Субтитры")
    ScrollBody {
        TrackRow("Выключены", null, !anySelected) { PlayerHolder.disableTrackType(C.TRACK_TYPE_TEXT) }
        var n = 0
        groups.forEach { g ->
            for (i in 0 until g.length) {
                n++
                val f = g.getTrackFormat(i)
                val supported = g.isTrackSupported(i)
                TrackRow(
                    title = trackTitle(f, n),
                    details = trackDetails(f, C.TRACK_TYPE_TEXT) + if (!supported) " · не поддерживается" else "",
                    selected = g.isTrackSelected(i),
                    enabled = supported,
                ) { PlayerHolder.selectTrack(g, i) }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Color.White.copy(alpha = 0.1f))
        ActionRow(Icons.Rounded.FolderOpen, "Загрузить из файла…") { a.openSubtitlePicker() }
        ActionRow(Icons.Rounded.ClosedCaption, "Вид субтитров") { st.panel = Panel.SubStyle }
    }
}

// ---------------------------------------------------------------------------- speed / sleep

@Composable
private fun SpeedPanel(a: PlayerActivity) {
    val st = a.st
    PanelHeader("Скорость")
    ScrollBody {
        Text(
            speedLabel(st.speed),
            fontSize = 40.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { a.setSpeed(((st.speed - 0.05f) * 20).roundToInt() / 20f) }) { Icon(Icons.Rounded.Remove, "Медленнее") }
            Slider(
                value = st.speed,
                onValueChange = { a.setSpeed((it * 20).roundToInt() / 20f) },
                valueRange = 0.25f..4f,
                modifier = Modifier.weight(1f),
                colors = sliderColors(),
            )
            IconButton(onClick = { a.setSpeed(((st.speed + 0.05f) * 20).roundToInt() / 20f) }) { Icon(Icons.Rounded.Add, "Быстрее") }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f).forEach { s ->
                NovaChip(speedLabel(s), st.speed == s) { a.setSpeed(s) }
            }
        }
        Text(
            "Высота звука сохраняется при любой скорости. Удерживайте палец на видео для временного ускорения ${speedLabel(Prefs.longPressSpeed)}.",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun SleepPanel(a: PlayerActivity) {
    val st = a.st
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    PanelHeader("Таймер сна")
    ScrollBody {
        if (st.sleepAt > 0) {
            Text(
                "Остановится через ${formatTime(st.sleepAt - now)}",
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
            )
        }
        val options = listOf(0 to "Выключен", 5 to "5 минут", 15 to "15 минут", 30 to "30 минут", 45 to "45 минут", 60 to "1 час", 90 to "1,5 часа", 120 to "2 часа", -1 to "В конце текущего файла")
        options.forEach { (m, label) ->
            val selected = when {
                m == 0 -> st.sleepAt == 0L
                m == -1 -> st.sleepAt == -1L
                else -> false
            }
            TrackRow(label, null, selected) {
                PlayerHolder.setSleepTimer(m)
                a.showMessage(if (m == 0) "Таймер сна выключен" else "Таймер сна: $label")
                st.panel = Panel.None
            }
        }
    }
}

// ---------------------------------------------------------------------------- equalizer

@Composable
private fun EqPanel() {
    val eq = AudioFx.eq
    var enabled by remember { mutableStateOf(Prefs.eqEnabled) }
    var preset by remember { mutableIntStateOf(Prefs.eqPreset) }
    var bands by remember { mutableStateOf(AudioFx.currentBands()) }
    var bass by remember { mutableFloatStateOf(Prefs.bassStrength.toFloat()) }
    var virt by remember { mutableFloatStateOf(Prefs.virtStrength.toFloat()) }

    PanelHeader("Эквалайзер") {
        Switch(
            checked = enabled,
            onCheckedChange = {
                enabled = it
                Prefs.eqEnabled = it
                AudioFx.applyAll()
                bands = AudioFx.currentBands()
            },
            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary),
        )
    }
    ScrollBody {
        if (eq == null) {
            Text("Эквалайзер недоступен на этом устройстве", color = Muted, modifier = Modifier.padding(22.dp))
            return@ScrollBody
        }
        val presets = remember(eq) {
            runCatching { (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) } }.getOrDefault(emptyList())
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NovaChip("Свой", preset < 0, enabled) { preset = -1; Prefs.eqPreset = -1; AudioFx.applyEq(); bands = AudioFx.currentBands() }
            presets.forEachIndexed { i, name ->
                NovaChip(name, preset == i, enabled) {
                    preset = i
                    AudioFx.usePreset(i)
                    bands = AudioFx.currentBands()
                }
            }
        }
        val range = remember(eq) { runCatching { eq.bandLevelRange }.getOrNull() }
        val min = range?.getOrNull(0)?.toFloat() ?: -1500f
        val max = range?.getOrNull(1)?.toFloat() ?: 1500f
        SectionLabel("Полосы")
        bands.forEachIndexed { b, level ->
            val freq = remember(eq, b) { runCatching { eq.getCenterFreq(b.toShort()) }.getOrDefault(0) }
            Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(freqLabel(freq), modifier = Modifier.width(62.dp), style = MaterialTheme.typography.labelMedium, color = Muted)
                Slider(
                    value = level.toFloat(),
                    onValueChange = { v ->
                        AudioFx.setBand(b, v.toInt())
                        bands = bands.toMutableList().also { it[b] = v.toInt() }
                        preset = -1
                    },
                    valueRange = min..max,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    colors = sliderColors(),
                )
                Text(
                    String.format(Locale.US, "%+.0f дБ", level / 100f),
                    modifier = Modifier.width(54.dp),
                    textAlign = TextAlign.End,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        if (AudioFx.bass?.strengthSupported == true) {
            SectionLabel("Усиление басов")
            Slider(
                value = bass,
                onValueChange = { bass = it; Prefs.bassStrength = it.toInt(); AudioFx.applyBass() },
                valueRange = 0f..1000f,
                enabled = enabled,
                modifier = Modifier.padding(horizontal = 22.dp),
                colors = sliderColors(),
            )
        }
        if (AudioFx.virt?.strengthSupported == true) {
            SectionLabel("Объёмный звук")
            Slider(
                value = virt,
                onValueChange = { virt = it; Prefs.virtStrength = it.toInt(); AudioFx.applyVirt() },
                valueRange = 0f..1000f,
                enabled = enabled,
                modifier = Modifier.padding(horizontal = 22.dp),
                colors = sliderColors(),
            )
        }
        Spacer(Modifier.height(10.dp))
    }
}

private fun freqLabel(milliHz: Int): String {
    val hz = milliHz / 1000
    return if (hz >= 1000) {
        val k = hz / 1000f
        (if (k == k.roundToInt().toFloat()) k.roundToInt().toString() else String.format(Locale.getDefault(), "%.1f", k)) + " кГц"
    } else "$hz Гц"
}

// ---------------------------------------------------------------------------- subtitle style

private val subColors = listOf(
    0xFFFFFFFF.toInt(), 0xFFFFEB3B.toInt(), 0xFFFFC107.toInt(), 0xFF4DD0E1.toInt(), 0xFF8BC34A.toInt(), 0xFFF48FB1.toInt(),
)

@Composable
private fun SubStylePanel(a: PlayerActivity) {
    var size by remember { mutableFloatStateOf(Prefs.subSize) }
    var color by remember { mutableIntStateOf(Prefs.subColor) }
    var bg by remember { mutableIntStateOf(Prefs.subBg) }
    var outline by remember { mutableStateOf(Prefs.subOutline) }
    var bold by remember { mutableStateOf(Prefs.subBold) }
    var pos by remember { mutableFloatStateOf(Prefs.subPosition) }
    fun apply() = a.applySubtitleStyle()

    PanelHeader("Вид субтитров")
    ScrollBody {
        SectionLabel("Размер — ${(size * 100).roundToInt()}%")
        Slider(
            value = size,
            onValueChange = { size = it; Prefs.subSize = it; apply() },
            valueRange = 0.5f..2.5f,
            modifier = Modifier.padding(horizontal = 22.dp),
            colors = sliderColors(),
        )
        SectionLabel("Цвет")
        Row(Modifier.padding(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            subColors.forEach { c ->
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(c))
                        .border(
                            width = if (c == color) 3.dp else 1.dp,
                            color = if (c == color) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.3f),
                            shape = CircleShape,
                        )
                        .clickable { color = c; Prefs.subColor = c; apply() }
                )
            }
        }
        SectionLabel("Фон")
        Row(Modifier.padding(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Нет", "Полупрозрачный", "Чёрный").forEachIndexed { i, label ->
                NovaChip(label, bg == i) { bg = i; Prefs.subBg = i; apply() }
            }
        }
        SwitchRow("Обводка", outline) { outline = it; Prefs.subOutline = it; apply() }
        SwitchRow("Жирный шрифт", bold) { bold = it; Prefs.subBold = it; apply() }
        SectionLabel("Отступ снизу")
        Slider(
            value = pos,
            onValueChange = { pos = it; Prefs.subPosition = it; apply() },
            valueRange = 0f..0.35f,
            modifier = Modifier.padding(horizontal = 22.dp),
            colors = sliderColors(),
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 22.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary))
    }
}

// ---------------------------------------------------------------------------- info / playlist / decoder

@Composable
private fun InfoPanel(a: PlayerActivity) {
    val info = remember(a.st.index, a.st.tracks) { a.mediaInfo() }
    PanelHeader("Информация")
    ScrollBody {
        info.forEach { (k, v) ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp)) {
                Text(k, style = MaterialTheme.typography.labelMedium, color = Muted)
                Text(v, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun PlaylistPanel(a: PlayerActivity) {
    val st = a.st
    val p = a.player ?: return
    PanelHeader("Плейлист · ${st.count}")
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (st.index - 2).coerceAtLeast(0))
    LazyColumn(state = listState) {
        items(st.count) { i ->
            val item = p.getMediaItemAt(i)
            val title = item.mediaMetadata.title?.toString() ?: item.mediaId.substringAfterLast('/')
            val current = i == st.index
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { a.playAt(i) }
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (current) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.width(34.dp))
                } else {
                    Text("${i + 1}", color = Muted, modifier = Modifier.width(34.dp), style = MaterialTheme.typography.labelLarge)
                }
                Text(
                    title,
                    color = if (current) MaterialTheme.colorScheme.primary else Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun DecoderPanel(a: PlayerActivity) {
    val current = Prefs.decoderMode
    val options = listOf(
        "HW — аппаратный" to "Быстро и экономно. Аудио, которое телефон не умеет декодировать (AC3, E-AC3, DTS, TrueHD), автоматически идёт через встроенный FFmpeg.",
        "HW+ — FFmpeg для звука" to "Звук всегда через FFmpeg, видео — аппаратно. Помогает, если нет звука или он искажён.",
        "SW — программный" to "Видео через программные декодеры. Для проблемных файлов; выше нагрузка на процессор.",
    )
    PanelHeader("Декодер")
    ScrollBody {
        options.forEachIndexed { i, (title, desc) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { a.setDecoder(i); a.st.panel = Panel.None }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                RadioButton(
                    selected = current == i,
                    onClick = { a.setDecoder(i); a.st.panel = Panel.None },
                    colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary, unselectedColor = Muted),
                )
                Column(Modifier.padding(top = 10.dp, end = 8.dp)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(desc, style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
        SectionLabel("Сейчас используется")
        Text(
            "Видео: ${PlayerHolder.videoDecoder ?: "—"}\nАудио: ${PlayerHolder.audioDecoder ?: "—"}",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
        )
    }
}

// ---------------------------------------------------------------------------- shared

@Composable
private fun NovaChip(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.White.copy(alpha = 0.06f),
            labelColor = Color.White,
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
            selectedLabelColor = MaterialTheme.colorScheme.primary,
        ),
        border = null,
    )
}

@Composable
private fun sliderColors() = SliderDefaults.colors(
    thumbColor = MaterialTheme.colorScheme.primary,
    activeTrackColor = MaterialTheme.colorScheme.primary,
    inactiveTrackColor = Color.White.copy(alpha = 0.2f),
)
