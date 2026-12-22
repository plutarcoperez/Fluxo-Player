package com.ppf.fluxo

import android.content.ComponentName
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.ppf.fluxo.service.PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Verifica que Android Auto (MediaBrowser) recibe y puede usar los comandos next/previous. */
@RunWith(AndroidJUnit4::class)
class PlaybackServiceSkipTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun <T> awaitOnMain(block: () -> ListenableFuture<T>): T {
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

    private fun waitUntil(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(100)
        }
        assertTrue("Condición no alcanzada en $timeoutMs ms", condition())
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

    @Test
    fun browserReceivesSkipCommandsAndNextPreviousWork() {
        val context = instrumentation.targetContext
        val sessionToken = SessionToken(
            context,
            ComponentName(context, PlaybackService::class.java)
        )
        val browser = awaitOnMain {
            MediaBrowser.Builder(context, sessionToken).buildAsync()
        }

        try {
            // Primero se carga una cola de 3 elementos: ExoPlayer solo expone los comandos
            // de salto cuando existe una pista siguiente/anterior en la timeline.
            val items = listOf(
                MediaItem.fromUri("file:///sdcard/nonexistent_a.mp3"),
                MediaItem.fromUri("file:///sdcard/nonexistent_b.mp3"),
                MediaItem.fromUri("file:///sdcard/nonexistent_c.mp3")
            )
            instrumentation.runOnMainSync {
                browser.shuffleModeEnabled = false
                browser.repeatMode = Player.REPEAT_MODE_OFF
                browser.setMediaItems(items, 0, 0L)
            }
            waitUntil {
                onMain { browser.currentMediaItemIndex } == 0 &&
                    onMain { browser.mediaItemCount } == 3
            }

            // Comandos de salto expuestos al controlador (Android Auto usa MediaBrowser)
            val commands = onMain { browser.availableCommands }
            assertTrue(
                "Falta COMMAND_SEEK_TO_NEXT",
                commands.contains(Player.COMMAND_SEEK_TO_NEXT)
            )
            assertTrue(
                "Falta COMMAND_SEEK_TO_NEXT_MEDIA_ITEM",
                commands.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            )

            instrumentation.runOnMainSync { browser.seekToNextMediaItem() }
            waitUntil { onMain { browser.currentMediaItemIndex } == 1 }

            // En la pista intermedia ya existen comandos tanto de siguiente como de anterior
            val middleCommands = onMain { browser.availableCommands }
            assertTrue(
                "Falta COMMAND_SEEK_TO_PREVIOUS en pista intermedia",
                middleCommands.contains(Player.COMMAND_SEEK_TO_PREVIOUS)
            )
            assertTrue(
                "Falta COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM en pista intermedia",
                middleCommands.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            )

            instrumentation.runOnMainSync { browser.seekToNextMediaItem() }
            waitUntil { onMain { browser.currentMediaItemIndex } == 2 }

            instrumentation.runOnMainSync { browser.seekToPreviousMediaItem() }
            waitUntil { onMain { browser.currentMediaItemIndex } == 1 }

            assertEquals(3, onMain { browser.mediaItemCount })
        } finally {
            instrumentation.runOnMainSync {
                browser.clearMediaItems()
                browser.release()
            }
        }
    }
}
