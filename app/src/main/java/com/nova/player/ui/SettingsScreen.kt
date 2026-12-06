@file:OptIn(ExperimentalMaterial3Api::class)

package com.nova.player.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nova.player.BuildConfig
import com.nova.player.data.PlaybackHistory
import com.nova.player.data.Prefs
import com.nova.player.player.PlayerHolder
import com.nova.player.ui.theme.ThemeState
import com.nova.player.util.speedLabel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(onBack: () -> Unit, onSources: () -> Unit = {}) {
    val ctx = LocalContext.current
    var allFiles by remember { mutableStateOf(hasAllFiles()) }
    LifecycleResumeEffect(Unit) {
        allFiles = hasAllFiles()
        onPauseOrDispose { }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") } },
                title = { Text("Настройки") },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Group("Внешний вид")
                ChoicePref("Тема", listOf("Как в системе", "Тёмная", "Светлая"), ThemeState.mode) {
                    Prefs.theme = it
                    ThemeState.mode = it
                }
                if (Build.VERSION.SDK_INT >= 31) {
                    SwitchPref("Цвета Material You", "Цвета интерфейса из обоев (кроме плеера)", ThemeState.dynamic) {
                        Prefs.dynamicColor = it
                        ThemeState.dynamic = it
                    }
                }
            }
            item {
                Group("Библиотека")
                ListItem(
                    headlineContent = { Text("Папки и файлы") },
                    supportingContent = { Text("Откуда брать музыку и аудиокниги") },
                    modifier = Modifier.clickable { onSources() },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
            item {
                Group("Аудиокниги")
                SwitchPref("Умный откат после паузы", "Чем дольше пауза, тем дальше назад (3–30 с)", Prefs.bookAutoRewind) { Prefs.bookAutoRewind = it }
                SwitchPref("Встряхнуть — продлить таймер сна", null, Prefs.bookShake) { Prefs.bookShake = it }
                SwitchPref("Ночной автотаймер сна", "Включается сам при запуске книги ночью", Prefs.bookNightSleep) { Prefs.bookNightSleep = it }
                val hours = (18..23).toList() + (0..3).toList()
                ChoicePref("Ночь начинается в", hours.map { "$it:00" }, hours.indexOf(Prefs.bookNightFrom).coerceAtLeast(0)) { Prefs.bookNightFrom = hours[it] }
                val ends = (4..10).toList()
                ChoicePref("Ночь заканчивается в", ends.map { "$it:00" }, ends.indexOf(Prefs.bookNightTo).coerceAtLeast(0)) { Prefs.bookNightTo = ends[it] }
                val mins = listOf(10, 15, 20, 30, 45, 60)
                ChoicePref("Длительность ночного таймера", mins.map { "$it мин" }, mins.indexOf(Prefs.bookSleepMinutes).coerceAtLeast(2)) { Prefs.bookSleepMinutes = mins[it] }
                val sp = listOf(1f, 1.1f, 1.2f, 1.25f, 1.3f, 1.5f, 1.75f, 2f)
                ChoicePref("Скорость новых книг", sp.map { speedLabel(it) }, sp.indexOf(Prefs.bookDefaultSpeed).coerceAtLeast(0)) { Prefs.bookDefaultSpeed = sp[it] }
            }
            item {
                Group("Воспроизведение")
                ChoicePref(
                    "Декодер",
                    listOf("HW — аппаратный (+FFmpeg для AC3/DTS)", "HW+ — FFmpeg для звука", "SW — программный"),
                    Prefs.decoderMode,
                ) {
                    Prefs.decoderMode = it
                    if (PlayerHolder.player != null) PlayerHolder.rebuild(ctx)
                }
                SwitchPref("Продолжать с места остановки", "Запоминать позицию для каждого файла", Prefs.resume) { Prefs.resume = it }
                SwitchPref("Автовоспроизведение следующего", "Переходить к следующему файлу в папке", Prefs.autoPlayNext) {
                    Prefs.autoPlayNext = it
                    PlayerHolder.player?.pauseAtEndOfMediaItems = !it
                }
                SwitchPref("Фоновое воспроизведение видео", "Звук продолжает играть при сворачивании", Prefs.backgroundPlay) { Prefs.backgroundPlay = it }
                SwitchPref("Авто «картинка в картинке»", "Сворачивать видео в окно при выходе на рабочий стол", Prefs.autoPip) { Prefs.autoPip = it }
                ChoicePref("Шаг перемотки", listOf("5 секунд", "10 секунд", "15 секунд", "30 секунд"), listOf(5, 10, 15, 30).indexOf(Prefs.seekStep).coerceAtLeast(0)) {
                    Prefs.seekStep = listOf(5, 10, 15, 30)[it]
                }
                val speeds = listOf(1.5f, 2f, 2.5f, 3f)
                ChoicePref("Скорость при удержании", speeds.map { speedLabel(it) }, speeds.indexOf(Prefs.longPressSpeed).coerceAtLeast(1)) {
                    Prefs.longPressSpeed = speeds[it]
                }
                ChoicePref("Ориентация экрана", listOf("По видео", "Альбомная", "Портретная", "Как в системе"), Prefs.orientation) { Prefs.orientation = it }
            }
            item {
                Group("Жесты")
                SwitchPref("Яркость", "Вертикальный свайп по левой половине", Prefs.gBrightness) { Prefs.gBrightness = it }
                SwitchPref("Громкость", "Вертикальный свайп по правой половине", Prefs.gVolume) { Prefs.gVolume = it }
                SwitchPref("Перемотка свайпом", "Горизонтальный свайп с предпросмотром кадра", Prefs.gSeek) { Prefs.gSeek = it }
                SwitchPref("Двойное касание", "По краям — перемотка, в центре — пауза", Prefs.gDoubleTap) { Prefs.gDoubleTap = it }
                SwitchPref("Масштаб щипком", "Увеличение видео двумя пальцами", Prefs.gPinch) { Prefs.gPinch = it }
                SwitchPref("Ускорение удержанием", "Удерживайте палец, чтобы смотреть быстрее", Prefs.gLongPress) { Prefs.gLongPress = it }
                SwitchPref("Усиление громкости до 200%", "Свайп выше максимума громкости", Prefs.volumeBoost) { Prefs.volumeBoost = it }
                SwitchPref("Запоминать яркость", "Использовать последнюю яркость в плеере", Prefs.rememberBrightness) { Prefs.rememberBrightness = it }
            }
            item {
                Group("Субтитры")
                SliderPref("Размер", Prefs.subSize, 0.5f..2.5f, { "${(it * 100).roundToInt()}%" }) { Prefs.subSize = it }
                ChoicePref("Фон", listOf("Нет", "Полупрозрачный", "Чёрный"), Prefs.subBg) { Prefs.subBg = it }
                SwitchPref("Обводка текста", null, Prefs.subOutline) { Prefs.subOutline = it }
                SwitchPref("Жирный шрифт", null, Prefs.subBold) { Prefs.subBold = it }
                if (Build.VERSION.SDK_INT >= 30) {
                    ListItem(
                        headlineContent = { Text("Автоподгрузка субтитров") },
                        supportingContent = {
                            Text(
                                if (allFiles) "Включено: файлы .srt/.ass/.vtt рядом с видео подключаются автоматически"
                                else "Нажмите, чтобы разрешить доступ к файлам — тогда .srt рядом с видео будут подключаться сами"
                            )
                        },
                        trailingContent = { Switch(checked = allFiles, onCheckedChange = { openAllFilesSettings(ctx) }) },
                        modifier = Modifier.clickable { openAllFilesSettings(ctx) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
            item {
                Group("Данные")
                var confirm by remember { mutableStateOf(false) }
                ListItem(
                    headlineContent = { Text("Очистить историю и позиции") },
                    supportingContent = { Text("Удалить список недавних и сохранённые места остановки") },
                    modifier = Modifier.clickable { confirm = true },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
                if (confirm) {
                    AlertDialog(
                        onDismissRequest = { confirm = false },
                        title = { Text("Очистить историю?") },
                        confirmButton = { TextButton(onClick = { PlaybackHistory.clear(); confirm = false }) { Text("Очистить") } },
                        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } },
                    )
                }
            }
            item {
                Group("О приложении")
                ListItem(
                    headlineContent = { Text("Nova Player ${BuildConfig.VERSION_NAME}") },
                    supportingContent = { Text("Видео- и аудиоплеер на Media3/ExoPlayer с декодером FFmpeg") },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }
}

private fun hasAllFiles(): Boolean = Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()

private fun openAllFilesSettings(ctx: android.content.Context) {
    if (Build.VERSION.SDK_INT < 30) return
    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
    runCatching { ctx.startActivity(intent) }.onFailure {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
    }
}

@Composable
private fun Group(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 4.dp),
    )
}

@Composable
private fun SwitchPref(title: String, subtitle: String?, initial: Boolean, onChange: (Boolean) -> Unit) {
    var checked by remember { mutableStateOf(initial) }
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = { checked = it; onChange(it) }) },
        modifier = Modifier.clickable { checked = !checked; onChange(checked) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
private fun ChoicePref(title: String, options: List<String>, initial: Int, onSelect: (Int) -> Unit) {
    var selected by remember { mutableIntStateOf(initial.coerceIn(0, options.lastIndex)) }
    var open by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(options[selected], color = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable { open = true },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    options.forEachIndexed { i, label ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { selected = i; onSelect(i); open = false }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected == i, onClick = { selected = i; onSelect(i); open = false })
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun SliderPref(title: String, initial: Float, range: ClosedFloatingPointRange<Float>, label: (Float) -> String, onChange: (Float) -> Unit) {
    var value by remember { mutableFloatStateOf(initial) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(label(value), color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = { value = it }, onValueChangeFinished = { onChange(value) }, valueRange = range)
    }
}
