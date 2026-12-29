package app.mymusic.player

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.Equalizer
import android.os.*
import android.widget.Toast
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.session.*
import kotlin.math.*

@androidx.annotation.OptIn(UnstableApi::class)
class MusicService:MediaSessionService(){
    inner class Link:Binder(){val service get()=this@MusicService}
    lateinit var p:ExoPlayer
        private set
    private lateinit var session:MediaSession
    private val main=Handler(Looper.getMainLooper())
    private val db by lazy { Library(this) }
    private val attrs=AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
    var library=emptyMap<String,Song>()
    private var shuttingDown=false
    private var primaryOutput:OutputRenderers?=null
    private var incomingOutput:OutputRenderers?=null
    internal val outputTrack get()=primaryOutput?.track
    var ui:(()->Unit)?=null
        set(value){
            field=value
            if(value!=null)shuttingDown=false
            updateIdleStop()
        }
    // Media3's foreground timeout only changes notification priority.
    // End the started service as well when the last visible client leaves it idle.
    private val idleStop=Runnable {
        if(ui==null && !p.isPlaying && !shuttingDown)stopPlayback()
    }
    private fun updateIdleStop(){
        if(shuttingDown || ui!=null || p.isPlaying)main.removeCallbacks(idleStop)
        else if(!main.hasCallbacks(idleStop))main.postDelayed(idleStop,30_000L)
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        super.onStartCommand(intent,flags,startId)
        updateIdleStop()
        return START_NOT_STICKY
    }
    override fun onTaskRemoved(rootIntent:Intent?){
        stopPlayback()
    }
    private fun stopPlayback(){
        if(shuttingDown)return
        save(queue=true)
        shuttingDown=true
        main.removeCallbacksAndMessages(null)
        deadline=0L
        sleepEnd=false
        p.pauseAtEndOfMediaItems=false
        cancelFade()
        pauseAllPlayersAndStopSelf()
        p.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }
    val song get()=library[p.currentMediaItem?.mediaId]
    val playing get()=p.playWhenReady && p.playbackState!=Player.STATE_ENDED && p.playerError==null
    private var recorded:String?=null
    private var errors=0
    private var lastSave=0L
    private var loaded=false
    var deadline=0L
        private set
    var sleepEnd=false
        private set
    var fadeSeconds=0
        private set
    private var incoming:ExoPlayer?=null
    private var target=-1
    private var fadeStart=0L
    private var fadeBlocked=false
    var effect:Equalizer?=null
        private set
    private var incomingEq:Equalizer?=null
    private var effectId=0

    override fun onBind(intent:Intent?):IBinder? = if(intent?.action=="app.mymusic.BIND") Link() else super.onBind(intent)
    override fun onGetSession(controllerInfo:MediaSession.ControllerInfo)=session
    private fun make(primary:Boolean):ExoPlayer {
        val buffers=DefaultLoadControl.Builder().setBufferDurationsMs(3500,13000,350,850).build()
        val output=OutputRenderers(this){ if(!shuttingDown)ui?.invoke() }
        if(primary)primaryOutput=output else incomingOutput=output
        return ExoPlayer.Builder(this,output).setLoadControl(buffers).setAudioAttributes(attrs,primary)
            .setHandleAudioBecomingNoisy(primary).setWakeMode(C.WAKE_MODE_LOCAL).build().apply{
                setPlaybackSpeed(prefs.getFloat("rate",1f))
            }
    }
    override fun onCreate() {
        super.onCreate()
        p=make(true)
        fadeSeconds=prefs.getInt("fade",0)
        p.repeatMode=prefs.getInt("repeat",0)
        p.shuffleModeEnabled=prefs.getBoolean("shuffle",false)
        val intent=Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        session=MediaSession.Builder(this,p).setSessionActivity(PendingIntent.getActivity(this,1,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        addSession(session)
        p.addListener(listener)
        setForegroundServiceTimeoutMs(30_000)
    }
    fun restore(index:Map<String,Song>) {
        library=index
        if(loaded || index.isEmpty())return
        loaded=true
        val keys=prefs.getString("queue",null)?.split('\n') ?: return
        val songs=keys.mapNotNull { index[it] }
        if(songs.isEmpty())return
        val current=prefs.getString("current","")
        val saved=prefs.getInt("ix",0)
        val sel=if(songs.getOrNull(saved)?.key==current)saved else songs.indexOfFirst{it.key==current}.coerceAtLeast(0)
        val pos=if(songs[sel].key==current)prefs.getLong("position",0L) else 0L
        p.setMediaItems(songs.map{it.item()},sel,pos)
        ui?.invoke()
    }
    fun save(queue:Boolean=false){
        if(!loaded || shuttingDown)return
        val edit=prefs.edit().putString("current",p.currentMediaItem?.mediaId)
            .putLong("position",if(p.playbackState==Player.STATE_ENDED)0 else p.currentPosition)
            .putInt("ix",p.currentMediaItemIndex).putFloat("rate",p.playbackParameters.speed)
            .putBoolean("shuffle",p.shuffleModeEnabled).putInt("repeat",p.repeatMode)
        if(queue)edit.putString("queue",(0 until p.mediaItemCount).joinToString("\n"){p.getMediaItemAt(it).mediaId})
        edit.apply()
    }
    fun start(songs:List<Song>,i:Int,shuffle:Boolean=false){
        if(songs.isEmpty())return
        loaded=true
        errors=0
        cancelFade()
        p.shuffleModeEnabled=shuffle
        p.setMediaItems(songs.map { it.item() },i,0)
        p.prepare()
        p.play()
    }
    fun toggle(){
        if(playing){ p.pause();return }
        if(p.mediaItemCount==0)return
        if(p.playbackState==Player.STATE_ENDED)p.seekToDefaultPosition(if(p.shuffleModeEnabled)p.currentMediaItemIndex else 0)
        if(p.playbackState==Player.STATE_IDLE)p.prepare()
        p.play()
    }
    private val sleep=Runnable { p.pause(); timer(0) }
    fun timer(minutes:Int){
        main.removeCallbacks(sleep)
        sleepEnd=minutes==-1
        p.pauseAtEndOfMediaItems=sleepEnd
        deadline=if(minutes>0) SystemClock.elapsedRealtime()+minutes*60000L else 0
        if(minutes>0)main.postDelayed(sleep,minutes*60000L)
        if(sleepEnd)cancelFade()
        ui?.invoke()
    }
    fun fade(seconds:Int){
        cancelFade()
        fadeSeconds=seconds
        prefs.edit().putInt("fade",seconds).apply()
        wake()
    }
    fun equalizer(id:Int):Equalizer? {
        if(id<=0)return null
        return runCatching{
            val eq=Equalizer(0,id)
            val max=eq.bandLevelRange[1].toInt()
            val min=eq.bandLevelRange[0].toInt()
            for(i in 0 until eq.numberOfBands.toInt())eq.setBandLevel(i.toShort(),prefs.getInt("band$i",0).coerceIn(min,max).toShort())
            eq.enabled=prefs.getBoolean("eq",false)
            eq
        }.getOrNull()
    }
    fun requestEq():Equalizer? {
        val id=p.audioSessionId
        if(id==effectId && effect!=null)return effect
        effect?.release()
        effectId=id
        effect=equalizer(id)
        return effect
    }
    fun setEq(enabled:Boolean){
        prefs.edit().putBoolean("eq",enabled).apply()
        runCatching{effect?.enabled=enabled;incomingEq?.enabled=enabled}
    }
    fun band(i:Int,value:Int){
        runCatching{
            effect?.setBandLevel(i.toShort(),value.toShort())
            incomingEq?.setBandLevel(i.toShort(),value.toShort())
            prefs.edit().putInt("band$i",value).apply()
        }
    }
    private fun history(){
        val key=p.currentMediaItem?.mediaId ?: return
        if(p.isPlaying && recorded!=key){
            recorded=key
            errors=0
            disk.execute {db.played(key)}
        }
    }
    private val listener=object:Player.Listener{
        override fun onAudioSessionIdChanged(audioSessionId:Int){
            if(!shuttingDown && prefs.getBoolean("eq",false))requestEq()
        }
        override fun onPlayerError(error:PlaybackException){
            cancelFade()
            val ix=p.currentMediaItemIndex
            val shouldResume=p.playWhenReady
            if(++errors==1)Toast.makeText(this@MusicService,"Couldn’t play this file. Check its format or storage.",Toast.LENGTH_SHORT).show()
            main.post {
                if(!shuttingDown && p.playerError!=null && ix==p.currentMediaItemIndex && shouldResume && errors<min(4,p.mediaItemCount) && p.hasNextMediaItem()){
                    p.seekToNextMediaItem();p.prepare();p.play()
                }
            }
        }
        override fun onPlayWhenReadyChanged(playWhenReady:Boolean,reason:Int){
            if(!playWhenReady && sleepEnd && reason==Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)timer(0)
        }
        override fun onPositionDiscontinuity(oldPosition:Player.PositionInfo,newPosition:Player.PositionInfo,reason:Int){
            if(reason==Player.DISCONTINUITY_REASON_AUTO_TRANSITION && incoming?.isPlaying==true && newPosition.mediaItemIndex==target){
                // Fallback when a slow main thread misses the last mixing tick.
                val resume=incoming!!.currentPosition
                cancelFade()
                if(resume>0)p.seekTo(resume)
            }else if(reason!=Player.DISCONTINUITY_REASON_INTERNAL)cancelFade()
            fadeBlocked=false
        }
        override fun onEvents(player:Player,events:Player.Events){
            if(player!==p || shuttingDown)return
            updateIdleStop()
            if(!p.isPlaying || events.containsAny(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,Player.EVENT_REPEAT_MODE_CHANGED,Player.EVENT_PLAYBACK_PARAMETERS_CHANGED))cancelFade()
            if(events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION))recorded=null
            if(events.contains(Player.EVENT_TIMELINE_CHANGED) && target>=0 && p.nextMediaItemIndex!=target)cancelFade()
            history()
            save(events.contains(Player.EVENT_TIMELINE_CHANGED) && p.currentTimeline.windowCount==p.mediaItemCount)
            ui?.invoke()
            wake()
        }
    }
    private fun cancelFade(){
        if(incoming!=null){
            incomingEq?.release();incomingEq=null
            incoming?.release();incoming=null;incomingOutput=null
            p.volume=1f
        }
        target=-1;fadeStart=0
    }
    private fun wake(){
        main.removeCallbacks(tick)
        if(p.isPlaying)main.postDelayed(tick,if(incoming!=null)45 else 450)
    }
    private val tick=object:Runnable{
        override fun run(){
            if(!p.isPlaying)return
            val now=SystemClock.elapsedRealtime()
            if(deadline>0 && now>=deadline){sleep.run();return}
            if(now-lastSave>10000){save();lastSave=now}
            if(fadeSeconds>0 && !sleepEnd && !fadeBlocked){
                runCatching{mix()}.onFailure{cancelFade();fadeBlocked=true}
            }
            if(p.isPlaying)main.postDelayed(this,if(incoming!=null)45L else 500L)
        }
    }
    private fun mix(){
        val next=p.nextMediaItemIndex
        if(next<0 || next==p.currentMediaItemIndex || p.duration<1800 || p.repeatMode==Player.REPEAT_MODE_ONE){cancelFade();return}
        val other=library[p.getMediaItemAt(next).mediaId] ?: return
        val left=p.duration-p.currentPosition
        val span=minOf(fadeSeconds*1000L,p.duration/2,other.duration/2)
        if(span<500 || left>span+1600L || left<=0)return
        if(incoming==null){
            target=next
            val candidate=make(false)
            incoming=candidate
            candidate.volume=0f
            candidate.playbackParameters=p.playbackParameters
            candidate.setMediaItem(p.getMediaItemAt(next))
            candidate.prepare()
        }
        val second=incoming ?: return
        if(second.playerError!=null){cancelFade();fadeBlocked=true;return}
        if(second.playbackState!=Player.STATE_READY || left>span)return
        if(fadeStart==0L){
            if(left<280){cancelFade();fadeBlocked=true;return}
            if(prefs.getBoolean("eq",false))incomingEq=equalizer(second.audioSessionId)
            fadeStart=left
            second.play()
        }
        if(!second.isPlaying)return
        val ratio=(1f-left.toFloat()/fadeStart).coerceIn(0f,1f)
        p.volume=cos(ratio*1.5707963f)
        second.volume=sin(ratio*1.5707963f)
        if(left<120*p.playbackParameters.speed)promote(second)
    }
    private fun promote(second:ExoPlayer){
        val old=p
        val ix=target
        val all=List(old.mediaItemCount){old.getMediaItemAt(it)}
        if(ix>0)second.addMediaItems(0,all.subList(0,ix))
        if(ix+1<all.size)second.addMediaItems(all.subList(ix+1,all.size))
        second.repeatMode=old.repeatMode
        second.shuffleModeEnabled=old.shuffleModeEnabled
        second.setHandleAudioBecomingNoisy(true)
        second.volume=1f
        incoming=null;target=-1;fadeStart=0
        old.removeListener(listener)
        old.pause()
        effect?.release();effect=incomingEq;incomingEq=null
        effectId=second.audioSessionId
        primaryOutput=incomingOutput;incomingOutput=null
        p=second
        p.addListener(listener)
        session.setPlayer(p)
        old.release()
        p.setAudioAttributes(attrs,true)
        recorded=null;history();save();ui?.invoke()
    }
    override fun onDestroy(){
        save()
        shuttingDown=true
        ui=null
        cancelFade()
        main.removeCallbacksAndMessages(null)
        effect?.release()
        p.removeListener(listener)
        session.release()
        p.release()
        disk.execute{db.close()}
        super.onDestroy()
    }
}
