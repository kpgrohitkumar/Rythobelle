package app.mymusic.player

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import androidx.core.graphics.ColorUtils
import androidx.core.view.*
import androidx.media3.common.Player
import kotlin.math.*

class PlayerSheet(val a:MainActivity):Dialog(a,android.R.style.Theme_Material_NoActionBar){
    private val root=a.col()
    private val scroll=ScrollView(a)
    private val body=a.col()
    private val cover=a.art(10)
    private val title=a.txt("",24,white,true)
    private val artist=a.txt("",17,0xffd0d0d0.toInt())
    private val album=a.txt("",14,white,true)
    private val start=a.txt("0:00",12,0xffcccccc.toInt())
    private val end=a.txt("",12,0xffcccccc.toInt())
    private val destination=a.txt("",13,0xff9bffc2.toInt(),true,2)
    internal fun showOutput(route:AudioOutput?)=destination.renderRoute(route,16)
    private val slider=SeekBar(a)
    private val words=a.col()
    private lateinit var fav:ImageView
    private lateinit var play:ImageView
    private lateinit var shuffle:ImageView
    private lateinit var repeat:ImageView
    private lateinit var moon:ImageView
    private var dragging=false
    private var lines=emptyList<Verse>()
    private var highlighted=-1
    private var wordSerial=0
    private val p get()=a.p
    private val item get()=a.now
    private var artKey=""
    private var lastState=""
    fun open(){
        setOnDismissListener{a.player=null;wordSerial++;if(!a.isDestroyed && a.page.kind=="home")a.draw(true)}
        setContentView(root)
        window?.apply{setDecorFitsSystemWindows(false);navigationBarColor=bg;statusBarColor=Color.TRANSPARENT}
        ViewCompat.setOnApplyWindowInsetsListener(root){v,ins->
            val b=ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left,b.top,b.right,b.bottom);ins
        }
        val h=root.put(a.row(),match,54.dp)
        h.pad(7,0)
        h.icon("down","Minimize"){dismiss()}
        val center=h.put(a.col(),0,wrap,1f,6)
        center.gravity=Gravity.CENTER_HORIZONTAL
        center.put(a.txt("NOW PLAYING",10,0xffededed.toInt(),true).apply{letterSpacing=.15f},wrap,wrap)
        center.gap(3)
        center.put(album,wrap,wrap)
        h.icon("more","Song options"){item?.let{a.songOptions(it)}}
        root.put(scroll,match,0,1f)
        scroll.isVerticalScrollBarEnabled=false
        scroll.addView(body)
        body.gravity=Gravity.CENTER_HORIZONTAL
        body.pad(22,9,22,30)
        val metrics=a.resources.displayMetrics
        val side=minOf(metrics.widthPixels-48.dp,(metrics.heightPixels*.438f).toInt(),470.dp)
        body.put(cover,side,side).apply{
            elevation=6.dp.toFloat()
            contentDescription="Album artwork"
        }
        body.gap(22)
        val label=body.put(a.row())
        val name=label.put(a.col(),0,wrap,1f)
        name.put(title);name.gap(5);name.put(artist)
        title.ellipsize=android.text.TextUtils.TruncateAt.MARQUEE;title.isSingleLine=true;title.isSelected=true
        artist.tap{item?.let{dismiss();a.go(Page("artist",it.artist,filter=it.artist))}}
        fav=label.icon("heart","Like song",white,27,46){item?.let{a.like(it)}}
        body.put(destination)
        destination.pad(0,8,0,0)
        showOutput(a.output)
        body.gap(7)
        body.put(slider,match,32.dp)
        slider.apply{
            max=10000
            progressTintList=ColorStateList.valueOf(white)
            progressBackgroundTintList=ColorStateList.valueOf(0x4bffffff)
            thumbTintList=ColorStateList.valueOf(white)
            pad(7,0)
            contentDescription="Seek"
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onProgressChanged(bar:SeekBar,value:Int,user:Boolean){
                    if(user)start.text=timeStr(duration()*value/10000)
                }
                override fun onStartTrackingTouch(bar:SeekBar){dragging=true}
                override fun onStopTrackingTouch(bar:SeekBar){
                    dragging=false
                    p?.seekTo(duration()*bar.progress/10000)
                }
            })
        }
        val times=body.put(a.row())
        times.pad(3,0)
        times.put(start,0,wrap,1f)
        times.put(end,wrap,wrap)
        val ctrl=body.put(a.row(),match,87.dp)
        ctrl.gravity=Gravity.CENTER
        fun space(){ctrl.put(Space(a),0,1,1f)}
        shuffle=ctrl.icon("shuffle","Shuffle",white,23,42){p?.let{it.shuffleModeEnabled=!it.shuffleModeEnabled}}
        space()
        ctrl.icon("prev","Previous",white,32,48){p?.seekToPrevious()}
        space()
        play=ctrl.icon("play","Play",ink,36,66){a.service?.toggle()}.apply{background=rect(white,44)}
        space()
        ctrl.icon("next","Next",white,32,48){p?.let{if(it.hasNextMediaItem())it.seekToNextMediaItem() else a.toast("End of queue")}}
        space()
        repeat=ctrl.icon("repeat","Repeat",white,23,42){
            p?.let{
                it.repeatMode=when(it.repeatMode){Player.REPEAT_MODE_OFF->Player.REPEAT_MODE_ALL;Player.REPEAT_MODE_ALL->Player.REPEAT_MODE_ONE;else->Player.REPEAT_MODE_OFF}
                a.toast(listOf("Repeat off","Repeat one","Repeat all")[it.repeatMode])
            }
        }
        val tools=body.put(a.row(),match,48.dp)
        tools.icon("eq","Equalizer",white,22,42){a.equalizer()}
        tools.put(Space(a),0,1,1f)
        tools.icon("speed","Playback speed",white,22,42){a.speed()}
        tools.put(Space(a),0,1,1f)
        moon=tools.icon("moon","Sleep timer",white,22,42){a.sleepTimer()}
        tools.put(Space(a),0,1,1f)
        tools.icon("lyrics","Show lyrics",white,22,42){scroll.smoothScrollTo(0,words.top)}
        tools.put(Space(a),0,1,1f)
        tools.icon("queue","Queue",white,23,42){dismiss();a.go(Page("queue","Play queue"))}
        body.gap(16)
        body.put(words);words.pad(16,14,16,19)
        show()
        window?.setLayout(match,match)
        update(true)
        progress()
    }
    private fun duration()=p?.duration?.takeIf{it>0}?:item?.duration?:0L
    private fun backdrop(color:Int){
        val c=ColorUtils.blendARGB(color,ink,.35f)
        root.background=grad(c,bg,0,GradientDrawable.Orientation.TOP_BOTTOM)
        words.background=rect(ColorUtils.blendARGB(color,ink,.25f),13)
    }
    fun update(force:Boolean=false){
        val audio=p ?:return
        val s=item
        if(s==null){dismiss();return}
        if(s.key!=artKey){
            artKey=s.key
            album.text=s.album
            title.text=s.title
            artist.text=s.artist
            backdrop(tint(s.album+s.artist))
            cover.cover(s,true){bitmap->
                runCatching{
                    val tiny=Bitmap.createScaledBitmap(bitmap,1,1,true)
                    val avg=tiny.getPixel(0,0)
                    val hsv=FloatArray(3);Color.colorToHSV(avg,hsv)
                    hsv[1]=hsv[1].coerceIn(.25f,.85f);hsv[2]=hsv[2].coerceIn(.38f,.86f)
                    backdrop(Color.HSVToColor(hsv))
                }
            }
            scroll.scrollTo(0,0);loadLyrics()
        }
        val liked=s.key in a.likes
        val on=a.service?.playing==true
        val timer=a.sleepText()!="Off"
        val state="$liked-$on-${audio.shuffleModeEnabled}-${audio.repeatMode}-$timer"
        if(state==lastState && !force)return
        lastState=state
        fav.setImageDrawable(if(liked) Glyph("heartF",green) else Glyph("heart"))
        fav.contentDescription=if(liked)"Unlike" else "Like"
        play.setImageDrawable(Glyph(if(on)"pause" else "play",ink))
        play.contentDescription=if(on)"Pause" else "Play"
        shuffle.setImageDrawable(Glyph("shuffle",if(audio.shuffleModeEnabled)green else white))
        repeat.setImageDrawable(Glyph(if(audio.repeatMode==1)"repeat1" else "repeat",if(audio.repeatMode!=0)green else white))
        moon.setImageDrawable(Glyph("moon",if(timer)green else white))
        progress()
    }
    fun progress(){
        val pos=p?.currentPosition?:return
        val length=duration()
        if(!dragging){
            slider.progress=if(length>0)(pos*10000/length).toInt() else 0
            start.text=timeStr(pos)
        }
        end.text=timeStr(length)
        if(lines.firstOrNull()?.at?.let{it>=0}==true){
            val i=lines.indexOfLast{it.at<=pos}
            if(i!=highlighted){
                val old=highlighted;highlighted=i
                (words.getChildAt(old+1) as? TextView)?.setTextColor(0xcceeeeee.toInt())
                val line=words.getChildAt(i+1) as? TextView
                line?.setTextColor(white)
                if(line!=null && scroll.scrollY>words.top-190.dp && i>=0)scroll.smoothScrollTo(0,words.top+line.top-120.dp)
            }
        }
    }
    fun loadLyrics(){
        val s=item?:return
        val serial=++wordSerial
        lines=emptyList();highlighted=-1
        words.removeAllViews()
        val top=words.put(a.row())
        top.put(a.txt("Lyrics",20,white,true),0,wrap,1f)
        top.icon("plus","Link lyrics file",white,24,40){a.pickLyrics(s)}
        words.gap(7)
        val label=words.put(a.txt("Reading lyrics…",15,white,false,3))
        disk.execute{
            val lyrics=Lyrics.read(a.applicationContext,s)
            a.main.post{
                if(serial!=wordSerial || !isShowing || s.key!=item?.key)return@post
                if(lyrics.isEmpty()){
                    label.setText(R.string.lyrics_empty)
                    return@post
                }
                words.removeView(label)
                words.removeViewAt(1)
                val safe=lyrics.take(1200)
                lines=safe
                safe.forEach{line->
                    val view=words.put(a.txt(line.words,19,if(line.at<0)white else 0xcceeeeee.toInt(),true,12))
                    view.pad(0,8)
                    if(line.at>=0)view.tap{p?.seekTo(line.at)}
                }
                progress()
            }
        }
    }
}
