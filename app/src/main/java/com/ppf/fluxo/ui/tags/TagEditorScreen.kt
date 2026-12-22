package com.ppf.fluxo.ui.tags

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.ppf.fluxo.domain.model.TrackTags
import com.ppf.fluxo.util.TextFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Editor de etiquetas aislado: muestra los campos de la canción y guarda los cambios en el
 * archivo real (y en Room) tras confirmar. Si falta el permiso de almacenamiento en
 * Android 11+, ofrece abrirlo en los Ajustes del sistema.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagEditorScreen(
    trackId: Long,
    filePath: String,
    onBack: () -> Unit,
    viewModel: TagEditorViewModel,
    onTagsSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.state.collectAsState()
    val currentTags by viewModel.currentTags.collectAsState()
    val selectedCoverBytes by viewModel.selectedCoverBytes.collectAsState()
    val currentArtworkBytes by viewModel.currentArtworkBytes.collectAsState()
    val searchResults by viewModel.searchResults.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    // Leer currentTags y selectedCoverBytes aquí (estado de Compose) suscribe este ámbito a
    // los cambios en los tags o en la carátula elegida: así la barra superior y el botón
    // "Guardar cambios" se habilitan también cuando SOLO cambia la carátula
    val hasChanges = currentTags != null && (selectedCoverBytes != null || viewModel.hasChanges())

    var showSaveConfirmation by remember { mutableStateOf(false) }
    var showDiscardConfirmation by remember { mutableStateOf(false) }
    var showPermissionDialog by remember { mutableStateOf(false) }
    var showSearchReminderDialog by remember { mutableStateOf(false) }
    var showSearchResultsDialog by remember { mutableStateOf(false) }
    // Evita lanzar dos cargas seguidas (efecto inicial y vuelta desde Ajustes)
    var loadStarted by remember(trackId, filePath) { mutableStateOf(false) }

    // Carga inicial: si hay permiso lee las etiquetas; si no, muestra el aviso
    LaunchedEffect(trackId, filePath) {
        if (viewModel.hasPermission()) {
            if (!loadStarted) {
                loadStarted = true
                viewModel.loadTags(trackId, filePath)
            }
        } else {
            showPermissionDialog = true
        }
    }

    // Al volver a la pantalla (p. ej. tras conceder el permiso en Ajustes), carga las etiquetas
    DisposableEffect(lifecycleOwner, trackId, filePath) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && !loadStarted && viewModel.hasPermission()) {
                loadStarted = true
                showPermissionDialog = false
                viewModel.loadTags(trackId, filePath)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Botón atrás del sistema: confirma antes de descartar si hay cambios sin guardar
    BackHandler {
        if (hasChanges) {
            showDiscardConfirmation = true
        } else {
            onBack()
        }
    }

    // Abre la pantalla de Ajustes para conceder acceso completo al almacenamiento
    val openAllFilesAccessSettings: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appSettingsIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            try {
                context.startActivity(appSettingsIntent)
            } catch (error: Exception) {
                // Algunos fabricantes no tienen la pantalla específica por app
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    )
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Editar etiquetas") },
                navigationIcon = {
                    IconButton(onClick = {
                        if (hasChanges) {
                            showDiscardConfirmation = true
                        } else {
                            onBack()
                        }
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Atrás"
                        )
                    }
                },
                actions = {
                    if (hasChanges && state is EditorState.Loaded) {
                        IconButton(
                            onClick = { showSaveConfirmation = true },
                            enabled = state !is EditorState.Saving
                        ) {
                            Icon(
                                imageVector = Icons.Default.Save,
                                contentDescription = "Guardar",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (val currentState = state) {
                is EditorState.Loading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                is EditorState.Error -> {
                    ErrorView(
                        message = currentState.message,
                        onRetry = {
                            viewModel.clearError()
                            viewModel.loadTags(trackId, filePath)
                        },
                        onBack = onBack,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                is EditorState.Loaded, is EditorState.Saving, is EditorState.Saved -> {
                    currentTags?.let { tags ->
                        EditorContent(
                            tags = tags,
                            isSaving = currentState is EditorState.Saving,
                            onUpdateTitle = viewModel::updateTitle,
                            onCleanTitle = viewModel::cleanTitle,
                            onUpdateArtist = viewModel::updateArtist,
                            onUpdateAlbum = viewModel::updateAlbum,
                            onUpdateYear = viewModel::updateYear,
                            onUpdateGenre = viewModel::updateGenre,
                            onUpdateTrackNumber = viewModel::updateTrackNumber,
                            currentArtworkBytes = currentArtworkBytes,
                            selectedCoverBytes = selectedCoverBytes,
                            onSearchCover = { showSearchReminderDialog = true },
                            onSave = { showSaveConfirmation = true },
                            onDiscard = { viewModel.resetChanges() },
                            hasChanges = hasChanges
                        )
                    }
                }
            }
        }
    }

    // Aviso de permiso necesario (Android 11+): se mantiene visible hasta concederlo o cancelar
    if (showPermissionDialog) {
        PermissionDialog(
            onConfirm = openAllFilesAccessSettings,
            onDismiss = {
                showPermissionDialog = false
                onBack()
            }
        )
    }

    if (showSaveConfirmation) {
        AlertDialog(
            onDismissRequest = { showSaveConfirmation = false },
            title = { Text("¿Guardar cambios?") },
            text = {
                Text(
                    "Los cambios se aplicarán directamente al archivo de audio. " +
                        "Esta acción modificará el archivo original."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showSaveConfirmation = false
                    viewModel.save()
                }) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveConfirmation = false }) {
                    Text("Cancelar")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    if (showDiscardConfirmation) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirmation = false },
            title = { Text("¿Descartar cambios?") },
            text = { Text("Tienes cambios sin guardar. ¿Quieres descartarlos?") },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardConfirmation = false
                        viewModel.resetChanges()
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Descartar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirmation = false }) {
                    Text("Seguir editando")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    // Recordatorio de UX antes de buscar carátulas en internet
    if (showSearchReminderDialog) {
        AlertDialog(
            onDismissRequest = { showSearchReminderDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
            },
            title = { Text("Antes de buscar...") },
            text = {
                Text(
                    buildAnnotatedString {
                        append(
                            "Para encontrar la carátula correcta, asegúrate de que los campos de "
                        )
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Artista") }
                        append(" y ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Álbum") }
                        append(" estén bien escritos arriba. Si están mal, la búsqueda fallará.")
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    showSearchReminderDialog = false
                    viewModel.searchOnlineCovers()
                    showSearchResultsDialog = true
                }) {
                    Text("Entendido, buscar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSearchReminderDialog = false }) {
                    Text("Cancelar")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    // Resultados de la búsqueda online: cuadrícula de carátulas
    if (showSearchResultsDialog) {
        AlertDialog(
            onDismissRequest = { showSearchResultsDialog = false },
            title = { Text("Selecciona una carátula") },
            text = {
                if (isSearching) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else if (searchResults.isEmpty()) {
                    Text(
                        "No se encontraron carátulas. Intenta corregir el nombre del artista o álbum."
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.height(400.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(searchResults) { result ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clickable {
                                        viewModel.selectCover(result)
                                        showSearchResultsDialog = false
                                    },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                AsyncImage(
                                    model = result.artworkUrl,
                                    contentDescription = result.collectionName,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSearchResultsDialog = false }) {
                    Text("Cerrar")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    // Auto-navegar al guardar: avisar antes para refrescar los metadatos del reproductor
    LaunchedEffect(state) {
        if (state is EditorState.Saved) {
            onTagsSaved()
            onBack()
        }
    }
}

/** Contenido del editor: aviso, campos de etiquetas, carátula y acciones de guardar/descartar. */
@Composable
private fun EditorContent(
    tags: TrackTags,
    isSaving: Boolean,
    onUpdateTitle: (String) -> Unit,
    onCleanTitle: () -> Unit,
    onUpdateArtist: (String) -> Unit,
    onUpdateAlbum: (String) -> Unit,
    onUpdateYear: (String) -> Unit,
    onUpdateGenre: (String) -> Unit,
    onUpdateTrackNumber: (String) -> Unit,
    currentArtworkBytes: ByteArray?,
    selectedCoverBytes: ByteArray?,
    onSearchCover: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    hasChanges: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        // Aviso discreto
        Text(
            text = "Los cambios se guardan en el archivo original",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        // Campos
        TagTextField(
            label = "Título",
            value = tags.title,
            onValueChange = { newValue ->
                // Formato oración: solo la inicial de la primera palabra en mayúscula
                onUpdateTitle(TextFormatter.toSentenceCase(newValue))
            },
            icon = Icons.Default.MusicNote,
            trailingIcon = {
                // Botón mágico: limpia la "basura" del título con un toque
                IconButton(
                    onClick = onCleanTitle,
                    enabled = tags.title.isNotBlank() && !isSaving
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoFixHigh,
                        contentDescription = "Limpiar título",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        )
        Spacer(Modifier.height(16.dp))

        TagTextField(
            label = "Artista",
            value = tags.artist,
            onValueChange = { newValue ->
                onUpdateArtist(TextFormatter.toTitleCase(newValue))
            },
            icon = Icons.Default.Person
        )
        Spacer(Modifier.height(16.dp))

        TagTextField(
            label = "Álbum",
            value = tags.album,
            onValueChange = { newValue ->
                onUpdateAlbum(TextFormatter.toTitleCase(newValue))
            },
            icon = Icons.Default.Album
        )
        Spacer(Modifier.height(16.dp))

        TagTextField(
            label = "Año",
            value = tags.year,
            onValueChange = onUpdateYear,
            icon = Icons.Default.CalendarToday,
            keyboard = KeyboardType.Number
        )
        Spacer(Modifier.height(16.dp))

        TagTextField(
            label = "Género",
            value = tags.genre,
            onValueChange = { newValue ->
                onUpdateGenre(TextFormatter.toTitleCase(newValue))
            },
            icon = Icons.Default.Category
        )
        Spacer(Modifier.height(16.dp))

        TagTextField(
            label = "Número de pista",
            value = tags.trackNumber,
            onValueChange = onUpdateTrackNumber,
            icon = Icons.Default.FormatListNumbered,
            keyboard = KeyboardType.Number
        )

        Spacer(Modifier.height(24.dp))

        // Carátula del álbum: vista previa (nueva seleccionada o la actual del archivo)
        Text(
            text = "Carátula del álbum",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium
        )
        Spacer(Modifier.height(8.dp))

        val previewCoverBytes = selectedCoverBytes ?: currentArtworkBytes
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            if (previewCoverBytes != null) {
                ArtworkBytesPreview(bytes = previewCoverBytes)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Album,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Sin carátula",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        if (selectedCoverBytes != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Nueva carátula seleccionada (se guardará al confirmar)",
                color = MaterialTheme.colorScheme.secondary,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = onSearchCover,
            modifier = Modifier.fillMaxWidth(),
            enabled = !isSaving,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary
            )
        ) {
            Icon(imageVector = Icons.Default.Search, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Buscar carátula en internet")
        }

        Spacer(Modifier.height(32.dp))

        // Botón Guardar: solo habilitado si hay cambios y no se está guardando
        Button(
            onClick = onSave,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            enabled = hasChanges && !isSaving,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(imageVector = Icons.Default.Save, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Guardar cambios")
            }
        }

        if (hasChanges) {
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = onDiscard,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Descartar cambios")
            }
        }

        Spacer(Modifier.height(32.dp))
    }
}

/** Campo de texto estilizado para cada etiqueta, con su icono correspondiente. */
@Composable
private fun TagTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    icon: ImageVector,
    keyboard: KeyboardType = KeyboardType.Text,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        trailingIcon = trailingIcon,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            cursorColor = MaterialTheme.colorScheme.primary,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedLabelColor = MaterialTheme.colorScheme.primary,
            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    )
}

/** Vista de error con opciones de reintentar la carga o volver atrás. */
@Composable
private fun ErrorView(
    message: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Error,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.error
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "No se pudieron cargar las etiquetas",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRetry) {
            Text("Reintentar")
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onBack) {
            Text("Volver")
        }
    }
}

/** Diálogo que explica el permiso necesario y lleva a los Ajustes de la app. */
@Composable
private fun PermissionDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Permiso necesario") },
        text = {
            Text(
                "Para editar las etiquetas de tus archivos de música, Fluxo necesita permiso " +
                    "de acceso al almacenamiento. Se te llevará a la configuración de la app."
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text("Ir a configuración")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}

/** Muestra una carátula (bytes) decodificada como miniatura sin bloquear el hilo principal. */
@Composable
private fun ArtworkBytesPreview(
    bytes: ByteArray,
    modifier: Modifier = Modifier
) {
    val preview by produceState<ImageBitmap?>(initialValue = null, key1 = bytes) {
        value = withContext(Dispatchers.Default) {
            decodeArtworkPreview(bytes)?.asImageBitmap()
        }
    }
    val bitmap = preview
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "Carátula del álbum",
            contentScale = ContentScale.Crop,
            modifier = modifier.fillMaxSize()
        )
    } else {
        Icon(
            imageVector = Icons.Default.Album,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp)
        )
    }
}

/** Decodifica una miniatura (lado máximo [maxSize] px) de la carátula sin cargarla completa. */
private fun decodeArtworkPreview(bytes: ByteArray, maxSize: Int = 512): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        var longestSide = maxOf(bounds.outWidth, bounds.outHeight)
        while (longestSide / 2 >= maxSize) {
            sampleSize *= 2
            longestSide /= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    } catch (error: Exception) {
        null
    }
}
