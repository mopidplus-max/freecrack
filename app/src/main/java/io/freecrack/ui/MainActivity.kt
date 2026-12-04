package io.freecrack.ui

import android.Manifest
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.freecrack.core.AppCard
import io.freecrack.core.Settings
import io.freecrack.core.Site
import io.freecrack.download.Downloads
import io.freecrack.download.Notifier
import io.freecrack.download.TaskState
import io.freecrack.download.bytes
import io.freecrack.install.ApkInfo
import io.freecrack.install.ApkInspector
import io.freecrack.install.ApkInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    private val installRequest = mutableStateOf<File?>(null)
    private val deepLink = mutableStateOf<AppCard?>(null)

    private val askNotifications = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        unlockRefreshRate()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        readInstall(intent)
        deepLink.value = cardOf(intent)

        setContent {
            FreeCrackTheme {
                Root(installRequest = installRequest, deepLink = deepLink)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        if (readInstall(intent)) return

        cardOf(intent)?.let { deepLink.value = it }
    }

    private fun readInstall(intent: Intent?): Boolean {
        val path = intent?.getStringExtra(Notifier.EXTRA_INSTALL) ?: return false
        intent.removeExtra(Notifier.EXTRA_INSTALL)
        installRequest.value = File(path)
        return true
    }

    /**
     * Максимальная частота экрана.
     *
     * Android часто держит приложение на 60 Гц, даже если панель умеет 120/144.
     * Просим систему переключить окно в самый быстрый режим при текущем
     * разрешении: preferredDisplayModeId + preferredRefreshRate, а на Android 11+
     * ещё и setFrameRate, чтобы энергосбережение не вернуло 60 обратно.
     */
    private fun unlockRefreshRate() {
        val dm = getSystemService(DisplayManager::class.java) ?: return
        val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return
        val current = display.mode ?: return
        val modes = display.supportedModes ?: return

        val sameSize = modes.filter {
            it.physicalWidth == current.physicalWidth &&
                it.physicalHeight == current.physicalHeight
        }
        val best = sameSize.ifEmpty { modes.toList() }
            .maxByOrNull { it.refreshRate } ?: return
        if (best.refreshRate <= current.refreshRate) return

        window.attributes = window.attributes.apply {
            preferredDisplayModeId = best.modeId
            preferredRefreshRate = best.refreshRate
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Window.setFrameRate появился в Android 11; зовём рефлексией,
            // чтобы не зависеть от версии android.jar при локальной сборке.
            runCatching {
                window.javaClass.getMethod(
                    "setFrameRate",
                    Float::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!,
                ).invoke(window, best.refreshRate, 0)
            }
        }
    }

    private fun cardOf(intent: Intent?): AppCard? {
        val url = intent?.dataString ?: return null
        val host = runCatching { android.net.Uri.parse(url).host.orEmpty() }.getOrDefault("")
        val site = Site.byHost(host) ?: return null
        return AppCard(site = site, title = "", url = url)
    }
}

// ---------------------------------------------------------------- корень

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Root(
    installRequest: MutableState<File?>,
    deepLink: MutableState<AppCard?>,
) {
    val vm: MainViewModel = viewModel()
    val tasks by Downloads.tasks.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    val ctx = LocalContext.current

    LaunchedEffect(deepLink.value) {
        deepLink.value?.let {
            vm.open(it)
            deepLink.value = null
        }
    }

    // первый запуск: две страницы и галочка согласия
    if (!Settings.onboarded) {
        Onboarding { Settings.completeOnboarding() }
        return
    }

    BackHandler(enabled = vm.opened != null) { vm.close() }
    BackHandler(enabled = vm.opened == null && tab != 0) { tab = 0 }

    val rail = useNavigationRail()
    val activeDownloads = tasks.count {
        it.state == TaskState.RUNNING || it.state == TaskState.RESOLVING
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            "FreeCrack",
                            fontWeight = FontWeight.Black,
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )
            },
            bottomBar = {
                if (!rail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        NavigationBarItem(
                            selected = tab == 0,
                            onClick = { tab = 0; vm.clearError() },
                            icon = { Icon(Icons.Default.Home, null) },
                            label = { Text("Главная") },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            ),
                        )
                        NavigationBarItem(
                            selected = tab == 1,
                            onClick = { tab = 1 },
                            icon = { Icon(Icons.Default.KeyboardArrowDown, null) },
                            label = {
                                Text(if (activeDownloads > 0) "Загрузки $activeDownloads" else "Загрузки")
                            },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            ),
                        )
                        NavigationBarItem(
                            selected = tab == 2,
                            onClick = { tab = 2 },
                            icon = { Icon(Icons.Default.Settings, null) },
                            label = { Text("Настройки") },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            ),
                        )
                    }
                }
            },
        ) { pad ->
            Row(Modifier.padding(pad).fillMaxSize()) {
                // на большом экране вкладки уезжают в рельсу слева
                if (rail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        Spacer(Modifier.height(8.dp))
                        NavigationRailItem(
                            selected = tab == 0,
                            onClick = { tab = 0; vm.clearError() },
                            icon = { Icon(Icons.Default.Home, null) },
                            label = { Text("Главная") },
                            colors = NavigationRailItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            ),
                        )
                        NavigationRailItem(
                            selected = tab == 1,
                            onClick = { tab = 1 },
                            icon = { DownloadsIcon(activeDownloads) },
                            label = { Text("Загрузки") },
                            colors = NavigationRailItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            ),
                        )
                        NavigationRailItem(
                            selected = tab == 2,
                            onClick = { tab = 2 },
                            icon = { Icon(Icons.Default.Settings, null) },
                            label = { Text("Настройки") },
                            colors = NavigationRailItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            ),
                        )
                    }
                }

                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        val spec = tween<IntOffset>(320, easing = FastOutSlowInEasing)
                        (slideInHorizontally(spec) { it / 6 * dir } + fadeIn(tween(220)))
                            .togetherWith(
                                slideOutHorizontally(spec) { -it / 6 * dir } + fadeOut(tween(150))
                            )
                    },
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    label = "tabs",
                ) { t ->
                    when (t) {
                        0 -> HomePane(vm, onOpen = vm::open)
                        1 -> DownloadsPane(tasks) { installRequest.value = it }
                        else -> SettingsPane(onEasyApkCheck = vm::requestEasyApkCheck)
                    }
                }
            }
        }

        // страница приложения выезжает поверх вкладок
        AnimatedContent(
            targetState = vm.opened,
            transitionSpec = {
                if (targetState != null) {
                    (slideInVertically(tween(360, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)))
                        .togetherWith(fadeOut(tween(140)))
                } else {
                    fadeIn(tween(140))
                        .togetherWith(
                            slideOutVertically(tween(320, easing = FastOutSlowInEasing)) { it } +
                                fadeOut(tween(220))
                        )
                }
            },
            modifier = Modifier.fillMaxSize(),
            label = "page",
        ) { page ->
            if (page == null) {
                Box(Modifier.fillMaxSize())
            } else {
                AppScreen(
                    page = page,
                    tasks = tasks,
                    onClose = vm::close,
                    onDownload = vm::download,
                    onInstall = { installRequest.value = it },
                )
            }
        }

        // «открываю страницу» — затемнение с индикатором
        AnimatedVisibility(
            visible = vm.opening,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
        ) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }
    }

    // easyapk просит подтвердить, что мы не робот: показываем человеку WebView
    vm.check?.let { req ->
        CheckDialog(
            url = req.url,
            onPassed = vm::onCheckPassed,
            onCancel = vm::onCheckCancelled,
        )
    }

    installRequest.value?.let { file ->
        InstallDialog(
            file = file,
            onDismiss = { installRequest.value = null },
            onConfirm = {
                ApkInstaller.install(ctx, file)
                installRequest.value = null
            },
        )
    }
}

// ---------------------------------------------------------------- установка

@Composable
private fun DownloadsIcon(count: Int) {
    if (count > 0) {
        BadgedBox(badge = { Badge { Text("$count") } }) {
            Icon(Icons.Default.KeyboardArrowDown, null)
        }
    } else {
        Icon(Icons.Default.KeyboardArrowDown, null)
    }
}

@Composable
private fun InstallDialog(file: File, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val ctx = LocalContext.current
    var info by remember(file) { mutableStateOf<ApkInfo?>(null) }
    var reading by remember(file) { mutableStateOf(true) }

    // разбор большого apk — не на главном потоке, иначе диалог «зависает»
    LaunchedEffect(file) {
        info = withContext(Dispatchers.IO) { ApkInspector.inspect(ctx, file) }
        reading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 560.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                info?.label ?: file.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (reading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Читаю apk…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (info == null) {
                    Text(
                        "Архив не читается — возможно, файл битый.",
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    val apk = info!!
                    InfoRow("Пакет", apk.packageName)
                    InfoRow("Версия", "${apk.versionName} (${apk.versionCode})")
                    InfoRow("Минимальный Android", "API ${apk.minSdk}")
                    InfoRow("Размер", apk.size.bytes())
                    if (apk.split) InfoRow("Формат", "split — ставится сессией")

                    if (apk.dangerous.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Опасные разрешения (${apk.dangerous.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                        apk.dangerous.take(10).forEach { p ->
                            Text(
                                "• $p",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (apk.permissions.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Всего разрешений: ${apk.permissions.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !reading) { Text("Установить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun InfoRow(key: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            key,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(150.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
