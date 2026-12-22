package com.ppf.fluxo.ui.equalizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ppf.fluxo.domain.model.EqualizerBand
import java.util.Locale
import kotlin.math.roundToInt

// A partir de este número de bandas los controles se compactan para que quepan
private const val COMPACT_BAND_COUNT = 10

// Paso de ajuste manual: 100 milibelios = 1 dB
private const val LEVEL_STEP_MB = 100

/** Pantalla del ecualizador dinámico: presets del dispositivo y una banda por slider vertical. */
@Composable
fun EqualizerScreen(
    viewModel: EqualizerViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bands by viewModel.bands.collectAsState()
    val presets by viewModel.presets.collectAsState()
    val selectedPreset by viewModel.selectedPreset.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp)
    ) {
        // Botón de atrás arriba a la izquierda
        Row(modifier = Modifier.fillMaxWidth()) {
            TextButton(
                onClick = onBack,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "←  Atrás",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Título de la pantalla en texto primario
        Text(
            text = "Ecualizador",
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Fila horizontal scrollable de presets del dispositivo
        if (presets.isNotEmpty()) {
            PresetRow(
                presets = presets,
                selectedPreset = selectedPreset,
                onPresetSelected = viewModel::selectPreset
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (bands.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "El ecualizador no está disponible en este dispositivo",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            // Una columna por banda; el peso reparte el ancho según el número de bandas
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                bands.forEach { band ->
                    BandControl(
                        band = band,
                        compact = bands.size >= COMPACT_BAND_COUNT,
                        onLevelChange = { level ->
                            viewModel.updateBandLevel(band.index, level)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** Fila horizontal scrollable con los presets del ecualizador. */
@Composable
private fun PresetRow(
    presets: List<String>,
    selectedPreset: String?,
    onPresetSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        presets.forEach { preset ->
            val isSelected = preset == selectedPreset
            Surface(
                onClick = { onPresetSelected(preset) },
                shape = RoundedCornerShape(50),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surface
                },
                contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            ) {
                Text(
                    text = preset,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/** Columna de una banda: valor en dB, slider vertical y frecuencia central. */
@Composable
private fun BandControl(
    band: EqualizerBand,
    compact: Boolean,
    onLevelChange: (Short) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Valor actual en dB en color primario
        Text(
            text = formatDb(band.currentLevel),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = if (compact) 10.sp else 12.sp
            ),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )

        Spacer(modifier = Modifier.height(8.dp))

        VerticalBandSlider(
            band = band,
            onLevelChange = onLevelChange,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Frecuencia central en texto secundario
        Text(
            text = formatFrequency(band.centerFreqHz),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (compact) 10.sp else 11.sp
            ),
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

/** Slider vertical dibujado con Canvas y controlado por gestos de toque y arrastre. */
@Composable
private fun VerticalBandSlider(
    band: EqualizerBand,
    onLevelChange: (Short) -> Unit,
    modifier: Modifier = Modifier,
    sliderHeight: Dp = 220.dp
) {
    val minLevel = band.minLevel.toInt()
    val maxLevel = band.maxLevel.toInt()
    val range = (maxLevel - minLevel).coerceAtLeast(1)

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val thumbInnerColor = MaterialTheme.colorScheme.onPrimary
    val zeroLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)

    // Callbacks y nivel siempre actualizados dentro de los gestos
    val latestOnLevelChange by rememberUpdatedState(onLevelChange)

    Box(
        modifier = modifier
            .height(sliderHeight)
            .pointerInput(minLevel, maxLevel) {
                detectTapGestures { offset ->
                    latestOnLevelChange(levelForY(offset.y, minLevel, maxLevel))
                }
            }
            .pointerInput(minLevel, maxLevel) {
                detectDragGestures(
                    onDragStart = { offset ->
                        latestOnLevelChange(levelForY(offset.y, minLevel, maxLevel))
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        latestOnLevelChange(
                            levelForY(change.position.y, minLevel, maxLevel)
                        )
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val inset = 11.dp.toPx()
            val top = inset
            val bottom = size.height - inset
            val centerX = size.width / 2f
            val thumbRadius = 9.dp.toPx()
            val trackWidth = 6.dp.toPx()

            val fraction = ((band.currentLevel.toFloat() - minLevel) / range)
                .coerceIn(0f, 1f)
            val thumbY = bottom - fraction * (bottom - top)

            // Línea de referencia de 0 dB si el rango incluye el nivel neutro
            if (minLevel < 0 && maxLevel > 0) {
                val zeroFraction = (0f - minLevel) / range
                val zeroY = bottom - zeroFraction * (bottom - top)
                drawLine(
                    color = zeroLineColor,
                    start = Offset(centerX - 12.dp.toPx(), zeroY),
                    end = Offset(centerX + 12.dp.toPx(), zeroY),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Riel completo (nivel inactivo)
            drawLine(
                color = trackColor,
                start = Offset(centerX, top),
                end = Offset(centerX, bottom),
                strokeWidth = trackWidth,
                cap = StrokeCap.Round
            )

            // Parte activa: desde el pulgar hasta el nivel mínimo
            drawLine(
                color = primaryColor,
                start = Offset(centerX, thumbY),
                end = Offset(centerX, bottom),
                strokeWidth = trackWidth,
                cap = StrokeCap.Round
            )

            // Pulgar
            drawCircle(
                color = primaryColor,
                radius = thumbRadius,
                center = Offset(centerX, thumbY)
            )
            drawCircle(
                color = thumbInnerColor,
                radius = thumbRadius * 0.4f,
                center = Offset(centerX, thumbY)
            )
        }
    }
}

/** Convierte la posición vertical del toque en un nivel de banda (mB) redondeado a 1 dB. */
private fun PointerInputScope.levelForY(y: Float, minLevel: Int, maxLevel: Int): Short {
    val inset = 11.dp.toPx()
    val usableHeight = (size.height - 2f * inset).coerceAtLeast(1f)
    val fraction = (1f - (y - inset) / usableHeight).coerceIn(0f, 1f)
    val rawLevel = minLevel + fraction * (maxLevel - minLevel)
    val stepped = ((rawLevel / LEVEL_STEP_MB).roundToInt() * LEVEL_STEP_MB)
        .coerceIn(minLevel, maxLevel)
    return stepped.toShort()
}

/** Formatea un nivel en milibelios como decibelios con signo: "+3dB", "-2dB", "0dB". */
private fun formatDb(levelMillibels: Short): String {
    val db = levelMillibels / 100f
    val number = if (db == db.toInt().toFloat()) {
        db.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", db)
    }
    val sign = if (db > 0f) "+" else ""
    return "$sign${number}dB"
}

/** Formatea una frecuencia central: "60Hz", "230Hz", "1kHz", "3.6kHz". */
private fun formatFrequency(centerFreqHz: Int): String {
    if (centerFreqHz < 1000) return "${centerFreqHz}Hz"
    val khz = centerFreqHz / 1000f
    return if (khz == khz.toInt().toFloat()) {
        "${khz.toInt()}kHz"
    } else {
        String.format(Locale.US, "%.1fkHz", khz)
    }
}
