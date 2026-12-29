package app.mymusic.player

import android.app.*
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.*
import android.widget.*
import android.os.SystemClock
import android.text.InputFilter
import androidx.core.view.*
import kotlin.math.*

fun MainActivity.sheet(title:String,body:LinearLayout.()->Unit){
    bottom?.dismiss()
    val d=Dialog(this,android.R.style.Theme_Material_Dialog_NoActionBar)
    bottom=d
    val content=col().apply{
        background=rect(0xff202020.toInt(),20);pad(12,10,12,20)
        put(View(context).apply{background=rect(0xff777777.toInt(),6)},40.dp,4.dp).apply{(layoutParams as LinearLayout.LayoutParams).gravity=Gravity.CENTER_HORIZONTAL}
        gap(8)
        val bar=put(row())
        bar.put(txt(title,20,white,true,2).apply{pad(9,6)},0,wrap,1f)
        bar.icon("close","Close",gray,21,44){d.dismiss()}
        gap(6)
        body()
    }
    val scroll=ScrollView(this).apply{addView(content);isFillViewport=false}
    d.setContentView(scroll)
    d.window?.apply{
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setGravity(Gravity.BOTTOM)
        setDimAmount(.6f)
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
    d.setCanceledOnTouchOutside(true)
    d.setOnDismissListener{if(bottom===d)bottom=null}
    d.show()
    d.window?.setLayout(min(resources.displayMetrics.widthPixels,520.dp),wrap)
}
fun LinearLayout.option(label:String,glyph:String="note",selected:Boolean=false,action:()->Unit){
    val a=context as MainActivity
    val c=if(selected)green else white
    val line=put(a.row(),match,54.dp)
    line.icon(glyph,label,c,21,42)
    line.put(a.txt(label,16,c,selected),0,wrap,1f,6)
    if(selected)line.icon("check","Selected",green,18,40)
    val popup=a.bottom
    line.tap{popup?.dismiss();action()}
}
fun MainActivity.choose(label:String,values:List<String>,selected:Int,action:(Int)->Unit){
    sheet(label){values.forEachIndexed{i,v->option(v,if(selected==i)"eq" else "right",selected==i){action(i)}}}
}
fun MainActivity.confirm(title:String,message:String,yes:()->Unit){
    AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton("Cancel",null).setPositiveButton("Confirm"){_,_->yes()}.show()
}
fun MainActivity.nameList(id:Long?=null,withSong:Song?=null){
    val field=EditText(this).apply{
        hint="Playlist name";isSingleLine=true;filters=arrayOf(InputFilter.LengthFilter(70))
        if(id!=null)setText(db.names()[id])
        selectAll()
    }
    val box=col().apply{pad(22,8);put(field)}
    val dialog=AlertDialog.Builder(this).setTitle(if(id==null)"New playlist" else "Rename playlist")
        .setView(box).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
    dialog.setOnShowListener{
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val value=field.text.toString().trim()
            if(value.isEmpty()){field.error="Enter a name";return@setOnClickListener}
            val key=runCatching{db.name(value,id)}.getOrElse{field.error="That name is already in use";return@setOnClickListener}
            if(withSong!=null)db.add(key,withSong.key)
            dialog.dismiss()
            toast(if(withSong!=null)"Added to $value" else "Playlist saved")
            draw(true)
        }
        field.requestFocus()
    }
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    dialog.show()
}
fun MainActivity.playlistOptions(id:Long,name:String){
    sheet(name){
        option("Add songs","plus"){go(Page("all","All songs"));toast("Use the menu beside a song to add it")}
        option("Rename playlist","list"){nameList(id)}
        option("Delete playlist","close"){
            confirm("Delete $name?","Your music files will stay on the phone."){
                db.removeList(id)
                if(page.id==id)back() else draw(true)
            }
        }
    }
}
fun MainActivity.addTo(song:Song){
    sheet("Add to playlist"){
        option("New playlist","plus"){nameList(withSong=song)}
        db.names().forEach{(id,title)->
            val exists=song.key in db.keys(id)
            option(title,"queue",exists){
                if(db.add(id,song.key))toast("Added to $title") else toast("Already in $title")
                if(page.kind!="search")draw(true)
            }
        }
    }
}
fun MainActivity.songOptions(s:Song,id:Long=-99,ix:Int=-1){
    sheet(s.title){
        if(ix>=0){
            val player=p
            if(ix>0)option("Move up","up"){player?.moveMediaItem(ix,ix-1);draw(true)}
            if(ix+1<(player?.mediaItemCount?:0))option("Move down","down"){player?.moveMediaItem(ix,ix+1);draw(true)}
            option("Remove from queue","close"){if(ix<(player?.mediaItemCount?:0))player?.removeMediaItem(ix);draw(true)}
        }else{
            option("Play next","next"){
                p?.let{pl->
                    if(pl.mediaItemCount==0)play(listOf(s),0) else {
                        
                        if(pl.shuffleModeEnabled){pl.shuffleModeEnabled=false;toast("Shuffle off for Play next")}
                        pl.addMediaItem(pl.currentMediaItemIndex+1,s.item())
                        toast("Playing next")
                    }
                }
            }
            option("Add to queue","queue"){
                p?.let{if(it.mediaItemCount==0)play(listOf(s),0) else it.addMediaItem(s.item());toast("Added to queue")}
            }
        }
        option(if(s.key in likes)"Remove from Liked Songs" else "Add to Liked Songs","heart",s.key in likes){like(s)}
        option("Add to playlist","plus"){addTo(s)}
        if(id>0)option("Remove from this playlist","close"){db.drop(id,s.key);draw(true)}
        option("Go to album","disc"){player?.dismiss();go(Page("album",s.album,filter=s.albumKey))}
        option("Go to artist","artist"){player?.dismiss();go(Page("artist",s.artist,filter=s.artist))}
        option("Link a lyrics file","lyrics"){pickLyrics(s)}
        if(prefs.contains("lrc"+s.key))option("Unlink lyrics file","close"){
            prefs.edit().remove("lrc"+s.key).apply();player?.loadLyrics()
        }
        option("File information","folder"){
            AlertDialog.Builder(context).setTitle(s.title)
                .setMessage("${s.artist}\n${s.album}\n\n${s.path}\n${s.file}\n\nDuration  ${timeStr(s.duration)}")
                .setPositiveButton("Done",null).show()
        }
    }
}
fun MainActivity.settings(){
    header("Settings",true)
    val rows=mutableListOf<Any>()
    rows+=section("Playback")
    rows+=Cell("Equalizer",if(prefs.getBoolean("eq",false))"On" else "Off",null,"eq",{equalizer()})
    rows+=Cell("Playback speed","${prefs.getFloat("rate",1f)}×",null,"speed",{speed()})
    rows+=Cell("Crossfade",fadeText(),null,"shuffle",{crossfade()})
    rows+=Cell("Sleep timer",sleepText(),null,"moon",{sleepTimer()})
    rows+=section("Your music")
    rows+=Cell("Refresh library",names(songs.size)+"  •  Phone and SD card",null,"reload",{rescan()})
    rows+=Cell("Clear recent searches","Remove your saved search terms",null,"search",{prefs.edit().remove("history").apply();toast("Recent searches cleared")})
    rows+=col().apply{
        pad(18,26)
        put(txt(getString(R.string.app_edition,getString(R.string.app_name)),15,white,true))
        gap(9)
        put(txt("Music stays on your device. No internet access, ads or analytics.",14,gray,false,4))
    }
    feed(rows)
}
fun MainActivity.refreshOptions(){if(page.kind=="settings")draw(true);player?.update(false)}
fun MainActivity.fadeText():String=when(val n=prefs.getInt("fade",0)){0->"Off";1->"1 second";else->"$n seconds"}
fun MainActivity.crossfade(){
    sheet("Crossfade"){
        var seconds=prefs.getInt("fade",0)
        val title=put(txt(fadeText(),19,green,true).apply{pad(10,8)})
        put(txt("Blend the end of one song into the next. Longer transitions use more battery.",14,gray,false,4).apply{pad(10,6)})
        val slider=put(SeekBar(context),match,58.dp)
        slider.max=12;slider.progress=seconds
        slider.listen{seconds=it;title.text=if(it==0)"Off" else "$it s"}
        put(pill("Save"){
            service?.fade(seconds);this@crossfade.bottom?.dismiss();refreshOptions()
        },match,48.dp)
    }
}
fun SeekBar.listen(action:(Int)->Unit){
    setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
        override fun onProgressChanged(b:SeekBar,value:Int,user:Boolean){if(user)action(value)}
        override fun onStartTrackingTouch(b:SeekBar){}
        override fun onStopTrackingTouch(b:SeekBar){}
    })
}
fun MainActivity.speed(){
    val options=listOf(.5f,.75f,.9f,1f,1.1f,1.25f,1.5f,1.75f,2f)
    choose("Playback speed",options.map{if(it==1f)"1.0×   Normal" else "$it×"},options.indexOf(p?.playbackParameters?.speed?:1f)){
        p?.setPlaybackSpeed(options[it]);prefs.edit().putFloat("rate",options[it]).apply();refreshOptions()
    }
}
fun MainActivity.sleepText():String{
    val s=service?:return "Off"
    return when{
        s.sleepEnd->"End of this song"
        s.deadline>0->timeStr(s.deadline-SystemClock.elapsedRealtime())+" left"
        else->"Off"
    }
}
fun MainActivity.sleepTimer(){
    val options=listOf(0,5,10,15,30,45,60,-1)
    choose("Sleep timer",options.map{when(it){0->"Off";-1->"End of this song";else->"$it minutes"}},when(sleepText()){"Off"->0;"End of this song"->7;else->-1}){
        service?.timer(options[it]);refreshOptions()
        toast(if(it==0)"Sleep timer off" else "Sleep timer set")
    }
}
fun MainActivity.equalizer(){
    val s=service?:return
    val eq=s.requestEq()
    if(eq==null){toast("Equalizer unavailable. Try again while playing a song.");return}
    runCatching {
        val bands=eq.numberOfBands.toInt()
        val range=eq.bandLevelRange
        val presets=List(eq.numberOfPresets.toInt()){eq.getPresetName(it.toShort())}
        sheet("Equalizer"){
            val enabled=put(Switch(context).apply{setText(R.string.eq_enabled);isChecked=eq.enabled;textSize=16f;pad(10,9)})
            enabled.setOnCheckedChangeListener{_,value->s.setEq(value);refreshOptions()}
            val modes=put(row())
            modes.put(pill("Flat",false){
                repeat(bands){s.band(it,0)}
                s.setEq(true);equalizer();refreshOptions()
            },wrap,wrap,0f,7)
            if(presets.isNotEmpty())modes.put(pill("Presets",false){
                choose("Choose a preset",presets,-1){i->
                    runCatching{
                        val live=s.requestEq()?:return@choose
                        live.usePreset(i.toShort())
                        repeat(bands){s.band(it,live.getBandLevel(it.toShort()).toInt())}
                        s.setEq(true);refreshOptions();equalizer()
                    }.onFailure{toast("Preset unavailable")}
                }
            },wrap,wrap)
            gap(12)
            repeat(bands){i->
                val hz=eq.getCenterFreq(i.toShort())/1000
                val line=put(row(),match,52.dp)
                line.pad(9,0)
                line.put(txt(if(hz>=1000)"${hz/1000f} kHz" else "$hz Hz",13,gray),65.dp,wrap)
                val bar=line.put(SeekBar(context),0,match,1f)
                val value=eq.getBandLevel(i.toShort()).toInt()
                val level=line.put(txt("${value/100f} dB",12,white),57.dp,wrap)
                bar.max=range[1]-range[0];bar.progress=value-range[0]
                bar.listen{v->
                    val adjusted=((v+range[0])/50f).roundToInt()*50
                    enabled.isChecked=true;s.band(i,adjusted)
                    level.text=context.getString(R.string.band_level,adjusted/100f)
                }
            }
        }
    }.onFailure{toast("This audio output doesn’t support the equalizer")}
}
