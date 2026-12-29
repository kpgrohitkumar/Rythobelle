package app.mymusic.player

import android.app.Service
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioRouting
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.media3.common.Player
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[33],qualifiers="w360dp-h760dp-xhdpi")
class RythobelleTest {
    private val tracks=List(2){ Song("content://media/external_primary/audio/media/"+(it+1),"Song $it","Artist","Album",60000,"Music/","s$it.mp3",0,1) }
    private fun prepared():MusicService {
        val s=Robolectric.buildService(MusicService::class.java).create().get()
        s.ui={}
        s.restore(tracks.associateBy{it.key})
        s.p.setMediaItems(tracks.map{it.item()},1,12345)
        return s
    }
    @Test fun removeFromRecentsStopsEvenWithPlayRequestedAndPreservesPosition(){
        val s=prepared()
        s.timer(10)
        s.p.playWhenReady=true
        assertTrue(s.p.playWhenReady)
        s.onTaskRemoved(Intent())
        assertFalse(s.p.playWhenReady)
        assertEquals(Player.STATE_IDLE,s.p.playbackState)
        assertTrue(shadowOf(s).isStoppedBySelf)
        assertTrue(shadowOf(s).isForegroundStopped)
        assertEquals(0L,s.deadline)
        s.onDestroy()
        val second=Robolectric.buildService(MusicService::class.java).create().get()
        second.restore(tracks.associateBy{it.key})
        assertEquals(2,second.p.mediaItemCount)
        assertEquals(1,second.p.currentMediaItemIndex)
        assertEquals(12345L,second.p.currentPosition)
        assertFalse(second.p.playWhenReady)
        second.onDestroy()
    }
    @Test fun idleTimerOnlyRunsAwayFromUiAndCancelsOnReturn(){
        val s=prepared()
        val main=shadowOf(Looper.getMainLooper())
        assertEquals(Service.START_NOT_STICKY,s.onStartCommand(null,0,1))
        main.idleFor(Duration.ofSeconds(35))
        assertFalse(shadowOf(s).isStoppedBySelf)
        s.ui=null
        main.idleFor(Duration.ofMillis(29_999))
        assertFalse(shadowOf(s).isStoppedBySelf)
        s.ui={}
        main.idleFor(Duration.ofSeconds(15))
        assertFalse(shadowOf(s).isStoppedBySelf)
        s.ui=null
        main.idleFor(Duration.ofSeconds(30))
        assertTrue(shadowOf(s).isStoppedBySelf)
        assertTrue(shadowOf(s).isForegroundStopped)
        s.onDestroy()
    }
    @Test fun deviceNamesAndPrivateFallbacks(){
        assertEquals("Phone speaker",outputFor(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,"realme").label)
        assertEquals("Bluetooth · Buds Air",outputFor(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP," Buds Air ").label)
        assertEquals("Bluetooth",outputFor(AudioDeviceInfo.TYPE_BLE_HEADSET,null).label)
        assertEquals("Bluetooth",outputFor(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,"00:01:02:03:04:05").label)
        assertEquals("Wired headphones",outputFor(AudioDeviceInfo.TYPE_WIRED_HEADPHONES,null).label)
        assertEquals("USB headset · DAC",outputFor(AudioDeviceInfo.TYPE_USB_HEADSET,"DAC").label)
    }
    private class FakeTrack(var type:Int):AudioRouting {
        var callback:AudioRouting.OnRoutingChangedListener?=null
        override fun getRoutedDevice()=AudioDeviceInfoBuilder.newBuilder().setType(type).build()
        override fun getPreferredDevice():AudioDeviceInfo?=null
        override fun setPreferredDevice(dev:AudioDeviceInfo?)=false
        override fun addOnRoutingChangedListener(l:AudioRouting.OnRoutingChangedListener,h:Handler?){callback=l}
        override fun removeOnRoutingChangedListener(l:AudioRouting.OnRoutingChangedListener){if(callback===l)callback=null}
    }
    @Test fun routeFollowsPlayingTrackAndReleasesCallbacks(){
        val app=RuntimeEnvironment.getApplication()
        assertEquals("Rythobelle",app.getString(R.string.app_name))
        assertEquals("app.mymusic.player",app.packageName)
        val events=mutableListOf<AudioOutput?>()
        val output=TextView(app)
        val monitor=OutputMonitor(app){events+=it;output.renderRoute(it,16)}
        val track=FakeTrack(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        monitor.watch(track,true)
        assertEquals("Phone speaker",events.last()?.label)
        assertEquals("Phone speaker",output.text.toString())
        val stale=track.callback!!
        track.type=AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        stale.onRoutingChanged(track)
        assertEquals("bluetooth",events.last()?.icon)
        assertTrue(output.text.startsWith("Bluetooth"))
        val next=FakeTrack(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
        monitor.watch(next,true)
        assertNull(track.callback)
        stale.onRoutingChanged(track)
        assertEquals("Wired headphones",events.last()?.label)
        monitor.watch(null,false)
        assertNull(next.callback)
        assertNull(events.last())
        assertEquals(View.GONE,output.visibility)
    }
}
