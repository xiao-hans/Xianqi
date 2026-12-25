package com.xianqi.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import com.xianqi.music.player.PlayerRuntimeRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSingletonTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun playerSingletonAlwaysReturnsSameInstanceAndCreatesOnce() {
        val first = AtomicReference<ExoPlayer>()
        val second = AtomicReference<ExoPlayer>()
        val looperMatch = AtomicReference<Boolean>()
        instrumentation.runOnMainSync {
            val p1 = PlayerSingleton.getOrCreate(context)
            val p2 = PlayerSingleton.getOrCreate(context.applicationContext)
            first.set(p1)
            second.set(p2)
            looperMatch.set(p1.applicationLooper === Looper.getMainLooper())
        }
        assertNotNull(first.get())
        assertSame(first.get(), second.get())
        assertEquals(true, looperMatch.get())
        assertEquals(1, PlayerSingleton.instanceCreationCount())
        assertSame(PlayerSingleton, PlayerRuntimeRegistry.currentOwner())
        assertTrue(runCatching { PlayerRuntimeRegistry.registerOwner(Any()) }.isFailure)

        val bgGet = AtomicReference<ExoPlayer>()
        val bgCurrent = AtomicReference<ExoPlayer?>()
        val worker = Thread {
            bgGet.set(PlayerSingleton.getOrCreate(context))
            bgCurrent.set(PlayerSingleton.currentOrNull())
        }
        worker.start()
        worker.join(5_000L)
        assertSame(first.get(), bgGet.get())
        assertSame(first.get(), bgCurrent.get())
        assertEquals(1, PlayerSingleton.instanceCreationCount())
    }

    @Test
    fun playbackEngineReturnsStrictSingletonBoundToPlayerSingleton() {
        val engine1 = AtomicReference<PlaybackEngine>()
        val engine2 = AtomicReference<PlaybackEngine>()
        val singletonPlayer = AtomicReference<ExoPlayer>()
        instrumentation.runOnMainSync {
            val e1 = PlaybackEngine.getInstance(context)
            val e2 = PlaybackEngine.getInstance(context.applicationContext)
            engine1.set(e1)
            engine2.set(e2)
            singletonPlayer.set(PlayerSingleton.getOrCreate(context))
        }
        assertNotNull(engine1.get())
        assertSame(engine1.get(), engine2.get())
        assertSame(engine1.get().player, engine2.get().player)
        assertSame(singletonPlayer.get(), engine1.get().player)
        assertEquals(1, PlayerSingleton.instanceCreationCount())
    }

    @Test
    fun playbackServiceUnbindAndRebindPreservesSingletonPlayerAndBinder() {
        val intent = Intent(context, PlaybackService::class.java).setAction(PlaybackService.LOCAL)

        val latch1 = CountDownLatch(1)
        val binder1 = AtomicReference<PlaybackService.Controls>()
        val conn1 = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                binder1.set(service as PlaybackService.Controls)
                latch1.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName) = Unit
        }
        val state1: StateFlow<*>
        val pos1: StateFlow<Long>
        try {
            assertTrue(context.bindService(intent, conn1, Context.BIND_AUTO_CREATE))
            assertTrue(latch1.await(10L, TimeUnit.SECONDS))
            val c1 = binder1.get()
            assertNotNull(c1)
            state1 = c1.state
            pos1 = c1.positionMs
        } finally {
            context.unbindService(conn1)
        }

        Thread.sleep(300L)

        val latch2 = CountDownLatch(1)
        val binder2 = AtomicReference<PlaybackService.Controls>()
        val conn2 = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                binder2.set(service as PlaybackService.Controls)
                latch2.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName) = Unit
        }
        try {
            assertTrue(context.bindService(intent, conn2, Context.BIND_AUTO_CREATE))
            assertTrue(latch2.await(10L, TimeUnit.SECONDS))
            val c2 = binder2.get()
            assertNotNull(c2)
            assertSame(state1, c2.state)
            assertSame(pos1, c2.positionMs)
            assertEquals(1, PlayerSingleton.instanceCreationCount())
        } finally {
            context.unbindService(conn2)
        }
    }
}
