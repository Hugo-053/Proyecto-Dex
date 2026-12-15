package dev.androiddex.feature.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.androiddex.core.apps.AppInfo
import dev.androiddex.core.apps.InstalledAppsRepository
import dev.androiddex.core.system.DexHelperState
import dev.androiddex.core.system.DexSessionManager
import dev.androiddex.core.system.ShizukuTaskController
import dev.androiddex.core.window.TaskInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val ShellColors = darkColorScheme(
    primary = Color(0xFF7CC4FF),
    onPrimary = Color(0xFF00243D),
    background = Color(0xFF060A12),
    onBackground = Color(0xFFE8EDF4),
    surface = Color(0xFF0E141E),
    onSurface = Color(0xFFE8EDF4),
    surfaceVariant = Color(0xFF1A2230),
    onSurfaceVariant = Color(0xFF9AA7B8),
)

/**
 * Escritorio completo: fondo, reloj, accesos fijados, barra de tareas y cajón
 * de aplicaciones con buscador.
 */
@Composable
fun DesktopShellScreen(drawerOpen: MutableStateFlow<Boolean>, displayId: Int) {
    val open by drawerOpen.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pinnedStore = remember(context) { PinnedAppsStore(context) }
    val pinnedPackages by pinnedStore.pinned.collectAsState(initial = emptySet())
    val helperState by DexSessionManager.helperState.collectAsState()
    val taskController = remember { ShizukuTaskController() }

    var apps by remember { mutableStateOf(emptyList<AppInfo>()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var launching by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var tasks by remember { mutableStateOf(emptyList<TaskInfo>()) }
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1_000)
        }
    }

    LaunchedEffect(displayId, helperState) {
        if (helperState is DexHelperState.Connected) {
            while (true) {
                tasks = withContext(Dispatchers.IO) { taskController.listTasks(displayId) }
                delay(2_000)
            }
        } else {
            tasks = emptyList()
        }
    }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            InstalledAppsRepository(context).listLaunchableApps()
        }
        loading = false
    }

    LaunchedEffect(open) {
        if (open) {
            delay(80)
            // El buscador puede no estar asociado todavía al árbol de foco;
            // en ese caso el cajón sigue siendo usable con clic.
            try {
                searchFocus.requestFocus()
            } catch (_: IllegalStateException) {
                // Sin foco asignado; el cajón sigue funcionando con clic.
            }
            // El buscador recibe teclas inyectadas; no hace falta el teclado
            // en pantalla, que taparía el cajón en el display externo.
            keyboard?.hide()
        } else {
            query = ""
        }
    }

    LaunchedEffect(errorMessage) {
        if (errorMessage != null) {
            delay(3_000)
            errorMessage = null
        }
    }

    val pinnedApps = remember(apps, pinnedPackages) {
        val selected = if (pinnedPackages.isEmpty()) {
            defaultPins(apps)
        } else {
            apps.filter { it.packageName in pinnedPackages }
        }
        selected.ifEmpty { apps.take(4) }
    }

    val filteredApps = remember(apps, query) {
        val needle = query.trim()
        if (needle.isEmpty()) {
            apps
        } else {
            apps.filter {
                it.label.contains(needle, ignoreCase = true) ||
                    it.packageName.contains(needle, ignoreCase = true)
            }
        }
    }

    fun launchApp(packageName: String) {
        if (launching != null) return
        launching = packageName
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                DexSessionManager.launchOnDisplay(displayId, packageName)
            }
            launching = null
            if (ok) {
                drawerOpen.value = false
            } else {
                errorMessage = "No se pudo abrir $packageName"
            }
        }
    }

    MaterialTheme(colorScheme = ShellColors) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF05080F),
                            Color(0xFF0B1322),
                            Color(0xFF06090F),
                        ),
                    ),
                ),
        ) {
            Wallpaper()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 40.dp, vertical = 28.dp),
            ) {
                TopBar(now = now, helperState = helperState, displayId = displayId)

                if (helperState !is DexHelperState.Connected) {
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x33FF7373))
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Text(
                            text = "Shizuku desconectado · vuelve a Android-Dex para reconectar",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFFFB4B4),
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                if (!open) {
                    PinnedShortcuts(
                        apps = pinnedApps,
                        launching = launching,
                        onLaunch = ::launchApp,
                    )
                }

                Spacer(Modifier.weight(1f))

                if (errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFFFB4B4),
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 10.dp),
                    )
                }

                Taskbar(
                    pinnedApps = pinnedApps,
                    openTasks = tasks.filter { it.packageName != context.packageName },
                    launching = launching,
                    onHome = { drawerOpen.value = false },
                    onApps = { drawerOpen.value = true },
                    onLaunch = ::launchApp,
                    onCloseTask = { taskId ->
                        scope.launch {
                            taskController.closeTask(taskId)
                            tasks = tasks.filterNot { it.taskId == taskId }
                        }
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }

            if (open) {
                AppDrawer(
                    apps = filteredApps,
                    totalApps = apps.size,
                    loading = loading,
                    query = query,
                    onQueryChange = { query = it },
                    pinnedPackages = pinnedPackages,
                    launching = launching,
                    searchFocus = searchFocus,
                    onLaunch = ::launchApp,
                    onTogglePin = { packageName ->
                        scope.launch { pinnedStore.toggle(packageName) }
                    },
                    onClose = { drawerOpen.value = false },
                )
            }
        }
    }
}

@Composable
private fun Wallpaper() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x66457BFF), Color(0x00457BFF)),
                center = Offset(size.width * 0.18f, size.height * 0.10f),
                radius = size.minDimension * 0.80f,
            ),
            radius = size.minDimension * 0.80f,
            center = Offset(size.width * 0.18f, size.height * 0.10f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x559B6BFF), Color(0x009B6BFF)),
                center = Offset(size.width * 0.86f, size.height * 0.86f),
                radius = size.minDimension * 0.75f,
            ),
            radius = size.minDimension * 0.75f,
            center = Offset(size.width * 0.86f, size.height * 0.86f),
        )
    }
}

@Composable
private fun TopBar(now: LocalDateTime, helperState: DexHelperState, displayId: Int) {
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) {
        DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column {
            Text(
                text = "Android-Dex",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 2.sp,
            )
            Text(
                text = when (helperState) {
                    is DexHelperState.Connected -> "Escritorio en pantalla externa · display $displayId"
                    DexHelperState.Starting -> "Conectando con el móvil…"
                    DexHelperState.Disconnected -> "Sesión no iniciada"
                    is DexHelperState.Failed -> "Error de sesión"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (helperState is DexHelperState.Connected) {
                    Color(0xFF7BE3AE)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = now.format(TIME_FORMAT),
                fontSize = 58.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-2).sp,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = now.format(dateFormat)
                    .replaceFirstChar { it.titlecase(locale) },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PinnedShortcuts(
    apps: List<AppInfo>,
    launching: String?,
    onLaunch: (String) -> Unit,
) {
    Column(
        modifier = Modifier.width(230.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "FIJADAS",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 2.sp,
        )
        apps.forEach { app ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (launching == app.packageName) Color(0x332B5C8A) else Color.Transparent,
                    )
                    .clickable { onLaunch(app.packageName) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppIcon(app = app, size = 44.dp)
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Taskbar(
    pinnedApps: List<AppInfo>,
    openTasks: List<TaskInfo>,
    launching: String?,
    onHome: () -> Unit,
    onApps: () -> Unit,
    onLaunch: (String) -> Unit,
    onCloseTask: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xE60E141E))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x1A7CC4FF))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Home,
                contentDescription = "Inicio",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(19.dp),
            )
            Text(
                text = "Inicio",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        TaskbarSeparator()

        pinnedApps.forEach { app ->
            IconButton(
                onClick = { onLaunch(app.packageName) },
                modifier = Modifier.size(44.dp),
            ) {
                AppIcon(
                    app = app,
                    size = 34.dp,
                    dimmed = launching != null && launching != app.packageName,
                )
            }
        }

        openTasks.take(4).forEach { task ->
            TaskChip(task = task, onClick = {
                task.packageName?.let(onLaunch)
            }, onClose = { onCloseTask(task.taskId) })
        }

        TaskbarSeparator()

        IconButton(onClick = onApps, modifier = Modifier.size(44.dp)) {
            Icon(
                imageVector = Icons.Default.Menu,
                contentDescription = "Aplicaciones",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TaskChip(task: TaskInfo, onClick: () -> Unit, onClose: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x1AFFFFFF))
            .clickable(onClick = onClick)
            .padding(start = 9.dp, end = 3.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = (task.packageName ?: "Tarea ${task.taskId}").substringAfterLast('.').take(14),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
        TextButton(onClick = onClose) { Text("×") }
    }
}

@Composable
private fun TaskbarSeparator() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(26.dp)
            .background(Color.White.copy(alpha = 0.08f)),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppDrawer(
    apps: List<AppInfo>,
    totalApps: Int,
    loading: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    pinnedPackages: Set<String>,
    launching: String?,
    searchFocus: FocusRequester,
    onLaunch: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onClose: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF2070A10)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 56.dp, vertical = 36.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Aplicaciones",
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        text = "$totalApps apps instaladas",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.weight(1f))

                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Buscar apps") },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .width(380.dp)
                        .focusRequester(searchFocus),
                )

                TextButton(onClick = onClose) {
                    Text("Cerrar")
                }
            }

            Spacer(Modifier.height(22.dp))

            when {
                loading -> {
                    Text(
                        text = "Cargando aplicaciones…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                apps.isEmpty() -> {
                    Text(
                        text = "No hay apps que coincidan con «$query»",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 128.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(apps, key = { it.packageName }) { app ->
                            AppTile(
                                app = app,
                                pinned = app.packageName in pinnedPackages,
                                launching = launching == app.packageName,
                                onClick = { onLaunch(app.packageName) },
                                onLongClick = { onTogglePin(app.packageName) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(
    app: AppInfo,
    pinned: Boolean,
    launching: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (launching) Color(0x332B5C8A) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 8.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            AppIcon(app = app, size = 56.dp, dimmed = launching)
            if (pinned) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .border(2.dp, Color(0xFF070A10), CircleShape),
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = app.label,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AppIcon(
    app: AppInfo,
    size: Dp,
    dimmed: Boolean = false,
) {
    val shape = RoundedCornerShape(size * 0.24f)
    val image = remember(app.icon) { app.icon?.asImageBitmap() }
    val alpha = if (dimmed) 0.45f else 1f
    val locale = LocalConfiguration.current.locales[0]
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = app.label,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(Color(0x14FFFFFF))
                .padding(size * 0.08f),
            alpha = alpha,
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(Color(0xFF243044).copy(alpha = alpha)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = app.label.take(1).uppercase(locale),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private fun defaultPins(apps: List<AppInfo>): List<AppInfo> {
    val preferred = listOf("com.android.chrome", "com.android.settings")
    val preferredApps = preferred.mapNotNull { packageName ->
        apps.firstOrNull { it.packageName == packageName }
    }
    val rest = apps.filter { it.packageName !in preferred }
    return (preferredApps + rest).distinctBy { it.packageName }.take(5)
}

private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
