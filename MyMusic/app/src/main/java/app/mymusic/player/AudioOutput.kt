package app.mymusic.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo.*
import android.media.AudioManager
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.lang.ref.WeakReference

// Keep Media3's usual track construction, buffering, effects and focus behavior.
// The player owns the track. It can replace it at any song boundary.
@androidx.annotation.OptIn(UnstableApi::class)
internal class OutputRenderers(context:Context, private val changed:()->Unit) : DefaultRenderersFactory(context) {
    private val main=Handler(Looper.getMainLooper())
    private var latest=WeakReference<AudioTrack>(null)
    val track get()=latest.get()
    override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink =
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioTrackProvider { config,attributes,sessionId ->
                val track=DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(config,attributes,sessionId)
                main.post {
                    latest=WeakReference(track)
                    changed()
                }
                track
            }.build()
}

internal data class AudioOutput(val icon:String, val label:String)

private val mac=Regex("(?i)(?:[a-f0-9]{2}[:-]){5}[a-f0-9]{2}")
internal fun outputFor(type:Int, product:String?):AudioOutput {
    val name=product?.trim()?.takeIf{
        it.isNotEmpty() && !it.equals(Build.MODEL,true) && !it.equals(Build.DEVICE,true) &&
            !it.equals("unknown",true) && !mac.matches(it)
    }
    fun named(kind:String,icon:String):AudioOutput {
        val text=if(name.isNullOrBlank() || name.equals(kind,true))kind else "$kind · $name"
        return AudioOutput(icon,text)
    }
    return when(type){
        TYPE_BUILTIN_SPEAKER,TYPE_BUILTIN_SPEAKER_SAFE -> AudioOutput("phone","Phone speaker")
        TYPE_BUILTIN_EARPIECE -> AudioOutput("phone","Phone earpiece")
        TYPE_BLUETOOTH_A2DP,TYPE_BLUETOOTH_SCO,TYPE_BLE_HEADSET,TYPE_BLE_SPEAKER,TYPE_BLE_BROADCAST ->
            named("Bluetooth","bluetooth")
        TYPE_WIRED_HEADSET -> AudioOutput("headphones","Wired headset")
        TYPE_WIRED_HEADPHONES -> AudioOutput("headphones","Wired headphones")
        TYPE_HEARING_AID -> named("Hearing aid","headphones")
        TYPE_USB_HEADSET -> named("USB headset","headphones")
        TYPE_USB_DEVICE,TYPE_USB_ACCESSORY -> named("USB audio","speaker")
        TYPE_HDMI,TYPE_HDMI_ARC,TYPE_HDMI_EARC -> named("HDMI","speaker")
        TYPE_LINE_ANALOG,TYPE_LINE_DIGITAL,TYPE_AUX_LINE -> AudioOutput("speaker","Line out")
        TYPE_DOCK -> named("Dock","speaker")
        else -> AudioOutput("speaker",name?:"Audio output")
    }
}

// Only observe a live track while there is a visible screen to update.
// Bluetooth may be connected while music is still going to the speaker.
internal class OutputMonitor(context:Context,private val onChange:(AudioOutput?)->Unit) {
    private val manager=context.applicationContext.getSystemService(AudioManager::class.java)
    private val main=Handler(Looper.getMainLooper())
    private val music=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private var listening=false
    private var watched:AudioRouting?=null
    private var output:AudioOutput?=null
    private val routed=AudioRouting.OnRoutingChangedListener { source ->
        if(source===watched && listening)refresh()
    }
    private val recheck=Runnable { if(listening) refresh(false) }

    fun watch(track:AudioRouting?,active:Boolean){
        val next=if(active)track else null
        if(watched===next && listening==active)return
        main.removeCallbacks(recheck)
        runCatching { watched?.removeOnRoutingChangedListener(routed) }
        watched=next
        listening=active
        if(!active){publish(null);return}
        runCatching { next?.addOnRoutingChangedListener(routed,main) }
        refresh()
    }
    private fun refresh(retry:Boolean=true){
        main.removeCallbacks(recheck)
        // A new AudioTrack may not have written its first buffer yet.
        val actual=runCatching {watched?.routedDevice}.getOrNull()
        val destination=actual ?: runCatching {manager.getAudioDevicesForAttributes(music).firstOrNull()}.getOrNull()
        publish(destination?.let{outputFor(it.type,it.productName?.toString())}
            ?: AudioOutput("speaker","Output unavailable"))
        if(actual==null && retry)main.postDelayed(recheck,650L)
    }
    private fun publish(value:AudioOutput?){
        if(value!=output){output=value;onChange(value)}
    }
}

internal fun TextView.renderRoute(route:AudioOutput?,size:Int){
    if(route!=null && tag==route)return
    shown(route!=null)
    tag=route
    if(route==null)return
    text=route.label
    contentDescription="Playing on "+route.label
    val glyph=Glyph(route.icon,currentTextColor).apply { setBounds(0,0,size.dp,size.dp) }
    setCompoundDrawablesRelative(glyph,null,null,null)
    compoundDrawablePadding=4.dp
}
