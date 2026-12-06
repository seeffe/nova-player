package com.nova.player.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nova.player.ui.theme.NovaTheme
import com.nova.player.ui.theme.isAppDark

class MainActivity : ComponentActivity() {
    private val vm: LibraryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NovaTheme {
                val dark = isAppDark()
                val view = LocalView.current
                SideEffect {
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
                Surface(color = MaterialTheme.colorScheme.background) {
                    MainApp(vm)
                }
            }
        }
        handleBookIntent(intent)
        if (com.nova.player.data.SourceStore.books().isNotEmpty()) com.nova.player.data.BookStore.rescan()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleBookIntent(intent)
    }

    private fun handleBookIntent(intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_BOOK) ?: return
        intent.removeExtra(EXTRA_BOOK)
        val top = vm.stack.last()
        if (top is Route.BookRoute && top.id == id) return
        vm.stack.removeAll { it is Route.BookRoute }
        vm.push(Route.BookRoute(id))
    }

    override fun onStop() {
        super.onStop()
        com.nova.player.player.BookPlayer.saveNow()
    }

    companion object {
        const val EXTRA_BOOK = "open_book"
    }
}

object Permissions {
    fun required(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        Build.VERSION.SDK_INT >= 29 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun hasMedia(ctx: Context): Boolean = when {
        Build.VERSION.SDK_INT >= 34 -> granted(ctx, Manifest.permission.READ_MEDIA_VIDEO) ||
            granted(ctx, Manifest.permission.READ_MEDIA_AUDIO) ||
            granted(ctx, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> granted(ctx, Manifest.permission.READ_MEDIA_VIDEO) ||
            granted(ctx, Manifest.permission.READ_MEDIA_AUDIO)
        else -> granted(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun openAppSettings(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

@Composable
fun MainApp(vm: LibraryViewModel) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(Permissions.hasMedia(ctx)) }
    var asked by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        asked++
        granted = Permissions.hasMedia(ctx)
        if (granted) vm.refresh()
    }
    LifecycleResumeEffect(Unit) {
        val g = Permissions.hasMedia(ctx)
        if (g && !granted) vm.refresh()
        granted = g
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(Permissions.required()) else vm.refreshIfNeeded()
    }

    if (!granted) {
        PermissionScreen(
            showSettings = asked >= 2,
            onGrant = { launcher.launch(Permissions.required()) },
            onSettings = { Permissions.openAppSettings(ctx) },
        )
        return
    }

    val route = vm.stack.last()
    BackHandler(enabled = vm.searching || vm.stack.size > 1) {
        if (vm.searching) {
            vm.searching = false
            vm.query = ""
        } else vm.pop()
    }
    when (route) {
        Route.Home -> HomeScreen(vm)
        is Route.FolderRoute -> FolderScreen(vm, route)
        Route.Settings -> SettingsScreen(onBack = { vm.pop() }, onSources = { vm.push(Route.Sources) })
        Route.Sources -> SourcesScreen(vm)
        is Route.BookRoute -> BookScreen(vm, route.id)
    }
}

@Composable
private fun PermissionScreen(showSettings: Boolean, onGrant: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.VideoLibrary, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(24.dp))
        Text("Добро пожаловать в Nova Player", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(
            "Чтобы показать ваши видео и музыку, приложению нужен доступ к медиафайлам на устройстве.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Button(onClick = onGrant) { Text("Разрешить доступ") }
        if (showSettings) {
            TextButton(onClick = onSettings) { Text("Открыть настройки приложения") }
        }
    }
}
