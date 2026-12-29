package app.mymusic.player

import android.media.AudioDeviceInfo
import android.os.Looper
import android.content.Intent
import androidx.media3.exoplayer.source.SilenceMediaSource
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.ShadowAudioTrack
import java.time.Duration

// Give Robolectric's unbounded audio buffer the backpressure of a physical output.
// Otherwise the entire track can be consumed before the first routing callback.
@org.robolectric.annotation.Implements(android.media.AudioTrack::class)
class ClockedTrack: ShadowAudioTrack() {
    var accepted=0L
    var began=0L
    @org.robolectric.annotation.Implementation
    override fun native_write_native_bytes(buffer:java.nio.ByteBuffer, offset:Int, count:Int, format:Int, blocking:Boolean):Int {
        val now=android.os.SystemClock.elapsedRealtime()
        if(began==0L)began=now
        // SilenceMediaSource is 44.1 kHz stereo PCM16. Allow a 250 ms hardware queue.
        val available=((now-began+250L)*44100/1000)*4-accepted
        val n=minOf(count.toLong(),available.coerceAtLeast(0)).toInt()
        if(n==0)return 0
        val written=super.native_write_native_bytes(buffer,offset,n,format,blocking)
        if(written>0)accepted+=written
        return written
    }
    @org.robolectric.annotation.Implementation
    override fun getPlaybackHeadPosition():Int {
        if(began==0L)return 0
        return minOf(accepted/4,(android.os.SystemClock.elapsedRealtime()-began)*44100/1000).toInt()
    }
}
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[33],shadows=[ClockedTrack::class])
class LiveOutputTest {
    @Test fun homeKeepsPlayingButSwipeStops(){
        val driver=Robolectric.buildService(MusicService::class.java).create()
        val service=driver.get()
        val main=shadowOf(Looper.getMainLooper())
        var route:AudioOutput?=null
        val screen=OutputMonitor(service){
            route=it
            println("route="+it+" state="+service.p.playbackState+" position="+service.p.currentPosition+" playing="+service.p.isPlaying)
        }
        fun switchTo(type:Int){
            ShadowAudioTrack.setRoutedDevice(AudioDeviceInfoBuilder.newBuilder().setType(type).build())
        }
        try{
            switchTo(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
            service.ui={screen.watch(service.outputTrack,service.p.isPlaying)}
            service.p.setMediaSource(SilenceMediaSource.Factory().setDurationUs(120_000_000L).createMediaSource())
            service.p.prepare()
            service.p.play()
            for(i in 0..230){
                main.idleFor(Duration.ofMillis(20))
                if(service.p.playerError!=null)throw service.p.playerError!!
                if(service.p.isPlaying && route?.icon=="phone" && service.outputTrack!=null)break
                Thread.sleep(10)
            }
            assertTrue("Playing state: "+service.p.playbackState, service.p.isPlaying)
            assertNotNull(service.outputTrack)
            assertEquals("phone",route?.icon)
            // Both Android test devices have port id zero. Disconnect the speaker before attaching the headset.
            ShadowAudioTrack.setRoutedDevice(null)
            switchTo(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            main.idleFor(Duration.ofMillis(100))
            for (i in 0..50){
                if (service.p.playerError!=null)throw service.p.playerError!!
                if(route?.icon=="bluetooth" && service.p.isPlaying)break
                main.idleFor(Duration.ofMillis(20))
                Thread.sleep(10)
            }
            assertEquals("actual type="+service.outputTrack?.routedDevice?.type+" state="+service.p.playbackState,"bluetooth",route?.icon)
            screen.watch(null,false)
            service.ui=null
            main.idleFor(Duration.ofSeconds(32))
            assertTrue(service.p.isPlaying)
            assertFalse(shadowOf(service).isStoppedBySelf)
            service.onTaskRemoved(Intent())
            main.idle()
            assertFalse(service.p.isPlaying)
            assertTrue(shadowOf(service).isStoppedBySelf)
        } finally {
            screen.watch(null,false)
            driver.destroy()
        }
    }
}
