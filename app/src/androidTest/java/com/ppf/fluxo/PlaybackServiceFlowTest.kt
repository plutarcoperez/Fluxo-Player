package com.ppf.fluxo

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.ppf.fluxo.data.local.FluxoDatabase
import com.ppf.fluxo.data.local.TrackEntity
import com.ppf.fluxo.service.PlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Verifica el botón/comando personalizado "Dame Flow" expuesto a Android Auto. */
@RunWith(AndroidJUnit4::class)
class PlaybackServiceFlowTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun <T> awaitFutureOnMain(block: () -> ListenableFuture<T>): T {
        val latch = CountDownLatch(1)
        val resultRef = AtomicReference<T>()
        val errorRef = AtomicReference<Throwable?>()
        instrumentation.runOnMainSync {
            try {
                val future = block()
                future.addListener(
                    {
                        try {
                            resultRef.set(future.get())
                        } catch (error: Throwable) {
                            errorRef.set(error)
                        }
                        latch.countDown()
                    },
                    MoreExecutors.directExecutor()
                )
            } catch (error: Throwable) {
                errorRef.set(error)
                latch.countDown()
            }
        }
        assertTrue("Tiempo de espera agotado", latch.await(15, TimeUnit.SECONDS))
        errorRef.get()?.let { error -> throw error }
        return resultRef.get()
    }

    private fun <T> onMain(block: () -> T): T {
        val ref = AtomicReference<T>()
        val errorRef = AtomicReference<Throwable?>()
        instrumentation.runOnMainSync {
            try {
                ref.set(block())
            } catch (error: Throwable) {
                errorRef.set(error)
            }
        }
        errorRef.get()?.let { error -> throw error }
        return ref.get()
    }

    /** Genera un WAV PCM silencioso válido para que ExoPlayer pueda reproducirlo sin errores. */
    private fun writeSilentWav(file: File, durationMs: Int = 250) {
        val sampleRate = 8_000
        val sampleCount = sampleRate * durationMs / 1_000
        val dataSize = sampleCount * 2
        val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray())
        buffer.putInt(36 + dataSize)
        buffer.put("WAVE".toByteArray())
        buffer.put("fmt ".toByteArray())
        buffer.putInt(16)
        buffer.putShort(1) // PCM
        buffer.putShort(1) // mono
        buffer.putInt(sampleRate)
        buffer.putInt(sampleRate * 2) // byte rate
        buffer.putShort(2) // block align
        buffer.putShort(16) // bits per sample
        buffer.put("data".toByteArray())
        buffer.putInt(dataSize)
        file.writeBytes(buffer.array())
    }

    @Test
    fun dameFlowButtonAndCommandAreAvailableAndActivateFlow() {
        val context = instrumentation.targetContext
        val database = FluxoDatabase.getInstance(context)
        val trackDao = database.trackDao()
        val fileA = File(context.cacheDir, "flow_test_a.wav")
        val fileB = File(context.cacheDir, "flow_test_b.wav")
        writeSilentWav(fileA)
        writeSilentWav(fileB)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
            trackDao.replaceAll(
                listOf(
                    TrackEntity(
                        id = 101L,
                        title = "Flow Track A",
                        artist = "Artista A",
                        album = "Álbum A",
                        duration = 250L,
                        uri = Uri.fromFile(fileA).toString(),
                        artworkUri = null,
                        path = fileA.absolutePath
                    ),
                    TrackEntity(
                        id = 102L,
                        title = "Flow Track B",
                        artist = "Artista B",
                        album = "Álbum B",
                        duration = 250L,
                        uri = Uri.fromFile(fileB).toString(),
                        artworkUri = null,
                        path = fileB.absolutePath
                    )
                )
            )
        }

        val sessionToken = SessionToken(
            context,
            ComponentName(context, PlaybackService::class.java)
        )
        val browser = awaitFutureOnMain {
            MediaBrowser.Builder(context, sessionToken).buildAsync()
        }

        try {
            val flowAction = PlaybackService.CUSTOM_COMMAND_DAME_FLOW

            // El botón personalizado llega al controlador con el comando Dame Flow
            val customLayout = onMain { browser.customLayout }
            assertTrue(
                "El layout personalizado debe incluir el botón Dame Flow",
                customLayout.any { button ->
                    button.sessionCommand?.customAction == flowAction &&
                        button.displayName.toString() == "Dame Flow"
                }
            )

            // El comando personalizado está autorizado para el controlador
            val sessionCommand = SessionCommand(flowAction, Bundle.EMPTY)
            val availableCommands = onMain { browser.availableSessionCommands }
            assertTrue(
                "El comando personalizado Dame Flow debe estar disponible",
                availableCommands.contains(sessionCommand)
            )

            // Al ejecutar el comando se genera y reproduce la cola del Modo Flow
            val result = awaitFutureOnMain {
                browser.sendCustomCommand(sessionCommand, Bundle.EMPTY)
            }
            assertEquals(SessionResult.RESULT_SUCCESS, result.resultCode)

            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline &&
                onMain { browser.mediaItemCount } < 2
            ) {
                Thread.sleep(100)
            }
            assertEquals(2, onMain { browser.mediaItemCount })
            assertTrue(
                "El Modo Flow debe activar shuffle",
                onMain { browser.shuffleModeEnabled }
            )
            val activeId = onMain { browser.currentMediaItem?.mediaId }
            assertTrue("La pista activa debe ser del Flow", activeId in setOf("101", "102"))
        } finally {
            instrumentation.runOnMainSync {
                browser.stop()
                browser.shuffleModeEnabled = false
                browser.clearMediaItems()
                browser.release()
            }
            runBlocking(Dispatchers.IO) { database.clearAllTables() }
            fileA.delete()
            fileB.delete()
        }
    }
}
