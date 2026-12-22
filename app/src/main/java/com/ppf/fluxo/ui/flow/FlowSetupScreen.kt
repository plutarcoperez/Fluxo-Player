package com.ppf.fluxo.ui.flow

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ppf.fluxo.domain.model.Folder
import com.ppf.fluxo.domain.model.TimeMoment
import com.ppf.fluxo.ui.library.BreadcrumbNavigation
import com.ppf.fluxo.ui.library.buildPathStack
import com.ppf.fluxo.ui.library.getParentPath

/**
 * Pantalla de configuración del Modo Flujo: asocia las carpetas de música de la biblioteca
 * con cada momento del día usando navegación jerárquica (breadcrumb incluido). Permite
 * seleccionar carpetas en cualquier nivel; al marcar una carpeta con subcarpetas se
 * seleccionan recursivamente todas ellas. "Guardar" persiste en DataStore y "Usar
 * heurística inteligente" omite la configuración para que Fluxo adivine tus gustos
 * analizando tus carpetas.
 */
@Composable
fun FlowSetupScreen(
    viewModel: FlowViewModel,
    onComplete: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedMoment by viewModel.selectedMomentForConfig.collectAsState()
    val selectedFolders by viewModel.selectedFolders.collectAsState()

    // Navegación jerárquica interna de la configuración (null = carpeta raíz)
    var currentPath by remember { mutableStateOf<String?>(null) }
    val foldersFlow = remember(currentPath) { viewModel.getFoldersAt(currentPath) }
    val folders by foldersFlow.collectAsState(initial = emptyList())

    // Botón atrás del sistema: sube un nivel de carpeta; en la raíz sale de la configuración
    BackHandler {
        if (currentPath != null) {
            currentPath = getParentPath(currentPath)
        } else {
            onSkip()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        // Título
        Text(
            text = "Configura tu Flow",
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Selecciona las carpetas para ${selectedMoment.emoji} " +
                "${selectedMoment.displayName}. Al marcar una carpeta con subcarpetas " +
                "se seleccionan todas las que contiene.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Selector de momentos del día (pestañas horizontales desplazables)
        val moments = TimeMoment.values().toList()
        val selectedIndex = moments.indexOf(selectedMoment).coerceAtLeast(0)
        PrimaryScrollableTabRow(
            selectedTabIndex = selectedIndex,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary,
            edgePadding = 0.dp
        ) {
            moments.forEach { moment ->
                val selected = moment == selectedMoment
                Tab(
                    selected = selected,
                    onClick = {
                        viewModel.selectMomentForConfig(moment)
                        currentPath = null
                    },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    text = {
                        Text(
                            text = "${moment.emoji} ${moment.displayName}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Breadcrumb con la ruta completa si estamos dentro de una subcarpeta
        val activePath = currentPath
        if (activePath != null) {
            BreadcrumbNavigation(
                stack = buildPathStack(activePath),
                onNavigateTo = { target -> currentPath = target },
                onBack = { currentPath = getParentPath(currentPath) },
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            Spacer(modifier = Modifier.height(4.dp))
        }

        // Contador de carpetas seleccionadas
        if (selectedFolders.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "✓ ${selectedFolders.size} " +
                        (if (selectedFolders.size == 1) {
                            "carpeta seleccionada"
                        } else {
                            "carpetas seleccionadas"
                        }) +
                        " para ${selectedMoment.displayName}",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Lista de carpetas del nivel actual con casilla de selección
        if (folders.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (activePath == null) {
                        "Aún no hay carpetas de música disponibles. " +
                            "Puedes usar la heurística inteligente."
                    } else {
                        "No hay más subcarpetas en esta carpeta."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(
                    items = folders,
                    key = { folder -> folder.path }
                ) { folder ->
                    FlowFolderRow(
                        folder = folder,
                        isSelected = selectedFolders.contains(folder.path),
                        hasSelectedSubfolders = selectedFolders.any { selected ->
                            selected.startsWith("${folder.path}/")
                        },
                        onEnter = { currentPath = folder.path },
                        onToggleFolder = { viewModel.toggleFolder(folder.path) },
                        onToggleFolderRecursive = { viewModel.toggleFolderRecursive(folder.path) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Botones de acción
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Button(
                onClick = {
                    viewModel.saveConfiguration()
                    onComplete()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    text = "Guardar",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            // Omisión con "heurística inteligente": texto destacado + explicación breve
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 16.dp),
                horizontalAlignment = Alignment.End
            ) {
                TextButton(
                    onClick = {
                        viewModel.skipConfiguration()
                        onSkip()
                    }
                ) {
                    Text(
                        text = "Usar heurística inteligente",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = "Fluxo analizará tus carpetas para adivinar",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

/**
 * Fila de una carpeta en la configuración de Flow:
 * - Tocar la fila entra en la subcarpeta si tiene subcarpetas; si no, alterna su selección.
 * - La casilla marca/desmarca la carpeta; si tiene subcarpetas, la selección es recursiva.
 * - Si alguna subcarpeta está seleccionada, la casilla de la carpeta aparece marcada.
 */
@Composable
private fun FlowFolderRow(
    folder: Folder,
    isSelected: Boolean,
    hasSelectedSubfolders: Boolean,
    onEnter: () -> Unit,
    onToggleFolder: () -> Unit,
    onToggleFolderRecursive: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { if (folder.hasSubfolders) onEnter() else onToggleFolder() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = isSelected || hasSelectedSubfolders,
            onCheckedChange = {
                if (folder.hasSubfolders) {
                    onToggleFolderRecursive()
                } else {
                    onToggleFolder()
                }
            },
            colors = CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.primary,
                uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Default.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folder.name,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append("${folder.trackCount} ")
                    append(if (folder.trackCount == 1) "canción" else "canciones")
                    if (folder.hasSubfolders) {
                        append(" • ${folder.subfolderCount} ")
                        append(if (folder.subfolderCount == 1) "subcarpeta" else "subcarpetas")
                    }
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (folder.hasSubfolders) {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Ver subcarpetas",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
