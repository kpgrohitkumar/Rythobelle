
package app.mymusic.player

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.*
import android.text.TextWatcher
import android.text.Editable
import kotlin.math.*

fun MainActivity.section(title:String,more:(()->Unit)?=null)=row().apply{
    pad(17,21,17,9)
    put(txt(title,21,white,true),0,wrap,1f)
    if(more!=null)put(txt("See all",13,gray,true).apply{pad(6,6)}.tap(more),wrap,wrap)
}
fun MainActivity.message(label:String,sub:String,icon:String="note")=col().apply{
    gravity=Gravity.CENTER_HORIZONTAL;pad(30,28)
    icon(icon,label,green,42,64)
    put(txt(label,22,white,true,3).apply{gravity=Gravity.CENTER});gap(10)
    put(txt(sub,15,gray,false,6).apply{gravity=Gravity.CENTER;setLineSpacing(3.dp.toFloat(),1f)})
}
fun MainActivity.onboard(){
    val prompt=col().apply{
        pad(26,26,26,16);gravity=Gravity.CENTER_HORIZONTAL
        background=grad(0xff163f32.toInt(),bg,0,GradientDrawable.Orientation.TOP_BOTTOM)
        val mark=put(row(),wrap,36.dp)
        mark.put(ImageView(context).apply{setImageResource(R.drawable.logo)},32.dp,32.dp)
        mark.put(txt(getString(R.string.app_name),24,white,true),wrap,wrap,0f,10)
        gap(26)
        val size=min(224.dp,(resources.displayMetrics.heightPixels*.31f).toInt())
        put(art(22).apply{rotation=-7f;setImageDrawable(RecordArt(getString(R.string.app_name),true));elevation=7.dp.toFloat()},size,size)
        gap(36)
        put(txt("Your music,\nwherever you go.",31,white,true,2).apply{gravity=Gravity.CENTER})
        gap(13)
        put(txt("Allow Music and audio access to find songs on your phone and SD card.",16,gray,false,4).apply{gravity=Gravity.CENTER;setLineSpacing(3.dp.toFloat(),1f)})
        gap(25)
        val settings=prefs.getBoolean("asked",false) && !shouldShowRequestPermissionRationale(Manifest.permission.READ_MEDIA_AUDIO)
        put(pill(if(settings)"Open app settings" else "Find my music"){
            if(settings)startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName")))
            else{
                prefs.edit().putBoolean("asked",true).apply()
                requestPermissions(arrayOf(Manifest.permission.READ_MEDIA_AUDIO),3)
            }
        },match,52.dp)
        gap(16)
        put(txt("Offline  •  Ad-free  •  No account",13,gray),wrap,wrap)
    }
    feed(listOf(prompt))
}
fun MainActivity.emptyLibrary()=message(if(issue)"Couldn’t read your music" else "No songs found",
    if(issue)"Check that your storage is ready and Music and audio access is allowed, then refresh." else "Add music to your Music folder or insert your SD card. Refresh after Android finishes indexing the files.").apply{
        gap(20)
        put(pill("Refresh library"){rescan()},wrap,46.dp)
    }
fun MainActivity.rescan(){invalidateCovers();scan();toast("Checking phone and SD card…")}
fun MainActivity.home(keep:Boolean){
    val bar=header(getString(R.string.app_name))
    bar.addView(ImageView(this).apply{setImageResource(R.drawable.logo)},0,LinearLayout.LayoutParams(32.dp,32.dp).apply{rightMargin=9.dp})
    bar.icon("settings","Settings",white,25,46){go(Page("settings"))}
    head.background=grad(0xff1a392e.toInt(),bg,0,GradientDrawable.Orientation.TOP_BOTTOM)
    if(songs.isEmpty()){feed(listOf(emptyLibrary()));return}
    val rows=mutableListOf<Any>()
    val quick=col().apply{pad(16,6,16,0)}
    fun shortcut(r:LinearLayout,label:String,icon:String,one:Int,two:Int,pg:Page){
        val tile=r.put(row(),0,60.dp,1f)
        tile.background=rect(surface,7)
        tile.icon(icon,label,white,25,52).apply{background=grad(one,two,6)}
        tile.put(txt(label,14,white,true,2),0,wrap,1f,9)
        tile.tap{go(pg)}
    }
    val a=quick.put(row())
    shortcut(a,"Liked Songs","heartF",0xff4928e2.toInt(),0xff9be4cf.toInt(),Page("saved","Liked Songs",0))
    a.put(Space(this),8.dp,1)
    shortcut(a,"All songs","eq",0xff168756.toInt(),0xff0b352d.toInt(),Page("all","All songs"))
    quick.gap(8)
    val b=quick.put(row())
    shortcut(b,"Playlists","queue",0xffcc632b.toInt(),0xff6b2634.toInt(),Page("playlists","Playlists"))
    b.put(Space(this),8.dp,1)
    shortcut(b,"Folders","folder",0xff4183cd.toInt(),0xff263458.toInt(),Page("folders","Folders"))
    rows+=quick
    val recent=saved(-1)
    val most=saved(-2)
    val collection=if(recent.isEmpty())songs.distinctBy{it.albumKey} else recent
    val albums=recent.isEmpty()
    if(collection.isNotEmpty() && (!albums || collection.size>=2)){
        rows+=section(if(albums)"Your albums" else "Recently played"){go(if(albums) Page("albums","Albums") else Page("saved","Recently played",-1))}
        rows+=rail(collection,albums)
    }
    rows+=section("Recently added"){go(Page("added","Recently added"))}
    addCells(rows,songs.take(6),source=songs)
    if(most.isNotEmpty()){
        rows+=section("On repeat"){go(Page("saved","On repeat",-2))}
        rows+=rail(most,false)
    }
    val playlists=db.names()
    if(playlists.isNotEmpty()){
        rows+=section("Your playlists"){go(Page("playlists","Playlists"))}
        playlists.entries.take(4).forEach{rows+=playlistCell(it.key,it.value)}
    }
    feed(rows,keep)
}
fun MainActivity.rail(collection:List<Song>,albums:Boolean):View {
    val strip=row().apply{pad(17,0,4,0)}
    collection.take(10).forEachIndexed{i,s->
        val box=strip.put(col(),132.dp,wrap)
        box.put(art(7),132.dp,132.dp).cover(s)
        box.gap(8);box.put(txt(if(albums)s.album else s.title,15,white,true))
        box.gap(4);box.put(txt(s.artist,13,gray))
        box.tap{if(albums)go(Page("album",s.album,filter=s.albumKey)) else play(collection,i)}
        strip.put(Space(this),13.dp,1)
    }
    return HorizontalScrollView(this).apply{isHorizontalScrollBarEnabled=false;addView(strip)}
}
fun MainActivity.library(keep:Boolean){
    header("Your Library").icon("plus","Create playlist"){nameList()}
    val rows=mutableListOf<Any>()
    val liked=saved(0)
    rows+=Cell("Liked Songs",names(liked.size),null,"heartF",{go(Page("saved","Liked Songs",0))})
    rows+=Cell("All songs",names(songs.size),null,"note",{go(Page("all","All songs"))})
    fun group(k:String,title:String,icon:String,count:Int){
        rows+=Cell(title,"$count "+if(count==1)title.dropLast(1).lowercase() else title.lowercase(),null,icon,{go(Page(k,title))})
    }
    group("playlists","Playlists","queue",db.names().size)
    group("albums","Albums","disc",songs.distinctBy{it.albumKey}.size)
    group("artists","Artists","artist",songs.distinctBy{it.artist}.size)
    group("folders","Folders","folder",songs.distinctBy{it.path}.size)
    rows+=section("Listening history")
    rows+=Cell("Recently played",names(saved(-1).size),null,"clock",{go(Page("saved","Recently played",-1))})
    rows+=Cell("On repeat","Your most played songs",null,"eq",{go(Page("saved","On repeat",-2))})
    feed(rows,keep)
}
fun MainActivity.playlistCell(id:Long,label:String):Cell{
    val items=saved(id)
    return Cell(label,names(items.size),items.firstOrNull(),"list",{go(Page("saved",label,id))},{playlistOptions(id,label)})
}
fun MainActivity.groups(pg:Page,keep:Boolean){
    val line=header(pg.label,true)
    val rows=mutableListOf<Any>()
    if(pg.kind=="playlists"){
        line.icon("plus","Create playlist"){nameList()}
        rows+=Cell("New playlist","",null,"plus",{nameList()})
        rows+=Cell("Liked Songs",names(saved(0).size),null,"heartF",{go(Page("saved","Liked Songs",0))})
        db.names().forEach{(id,title)->rows+=playlistCell(id,title)}
    }else{
        val key=pg.kind.dropLast(1)
        val parts=songs.groupBy{ when(key){"artist"->it.artist;"album"->it.albumKey;else->it.path} }
        val entries=parts.map { (value,ls)->
            val s=ls.first()
            val label=when(key){"album"->s.album;"folder"->s.folder.trimEnd('/').substringAfterLast('/').ifEmpty{s.storage};else->s.artist}
            val extra=when(key){"album"->s.artist+"  •  ";"folder"->s.path+"  •  ";else->""}
            Cell(label,extra+names(ls.size),s,if(key=="album")"disc" else key,{go(Page(key,label,filter=value))})
        }
        rows.addAll(entries.sortedBy{it.title.lowercase()})
        if(entries.isEmpty())rows+=emptyLibrary()
    }
    feed(rows,keep)
}
fun MainActivity.tracks(pg:Page,keep:Boolean){
    val id=pg.id
    val label=if(id>0)db.names()[id]?:pg.label else pg.label
    val bar=header(label,true)
    val queue=pg.kind=="queue"
    val source=when(pg.kind){
        "album"->songs.filter{it.albumKey==pg.filter}
        "artist"->songs.filter{it.artist==pg.filter}
        "folder"->songs.filter{it.path==pg.filter}
        "saved"->saved(id)
        "queue"->p?.let{player->List(player.mediaItemCount){index[player.getMediaItemAt(it).mediaId]}}?.filterNotNull()?:emptyList()
        else->songs
    }
    if(id>0)bar.icon("more","Playlist options"){playlistOptions(id,label)}
    val key="sort"+pg.kind
    val sort=if(queue)0 else prefs.getInt(key,if(pg.kind=="all")1 else 0)
    val items=when(sort){1->source.sortedBy{it.title.lowercase()};2->source.sortedByDescending{it.added};3->source.sortedByDescending{it.duration};4->source.sortedBy{it.artist.lowercase()};else->source}
    val rows=mutableListOf<Any>()
    if(items.isEmpty()){
        rows+=when{
            queue->message("Queue is empty","Use the menu beside a song to add it to the queue.","queue")
            id==0L->message("Your favourites live here","Tap the heart on a song to save it here.","heart")
            id>0->message("Add your first song","Open the menu beside a song and choose Add to playlist.","plus").apply{
                put(pill("Browse songs"){go(Page("all","All songs"))},wrap,wrap)
            }
            id<0 && pg.kind=="saved"->message("Nothing here yet","Play a song to start your listening history.","clock")
            else->emptyLibrary()
        }
    }else{
        val strip=row().apply{pad(17,0,14,9)}
        val duration=items.sumOf{it.duration}/60000
        strip.put(txt(names(items.size)+"  •  "+(if(duration>59)"${duration/60} hr " else "")+"${duration%60} min",13,gray),0,wrap,1f)
        if(!queue){
            strip.icon("sort","Sort songs",gray){choose("Sort by",listOf("Original order","Song title","Newest first","Longest first","Artist"),sort){prefs.edit().putInt(key,it).apply();draw()}}
            strip.icon("shuffle","Shuffle play",green){play(items,items.indices.random(),true)}
            strip.icon("play","Play all",ink,24,46){play(items,0)}.background=rect(green,28)
        }else strip.icon("close","Clear queue",gray){confirm("Clear the queue?","This also stops playback."){p?.clearMediaItems();draw()}}
        rows+=strip
        addCells(rows,items,id,queue)
    }
    feed(rows,keep)
}
fun MainActivity.addCells(dst:MutableList<Any>,items:List<Song>,id:Long=-99,queue:Boolean=false,source:List<Song> = items){
    items.forEachIndexed{i,song->
        val sub=song.artist+if(song.duration>0)"  •  "+timeStr(song.duration) else ""
        dst+=Cell(song.title,sub,song,null,{
            if(queue){
                p?.let{it.seekToDefaultPosition(i);it.prepare();it.play()}
                draw(true)
            }else play(source,i)
        },{songOptions(song,id,if(queue)i else -1)})
    }
}
fun MainActivity.search(){
    header("Search")
    val field=head.put(row(),match,48.dp,0f,16)
    field.background=rect(white,8)
    field.icon("search","Search",ink)
    val input=field.put(EditText(this),0,match,1f)
    searchBox=input
    input.apply {
        background=null;pad(0);setTextColor(ink);setHintTextColor(0xff565656.toInt())
        hint="Songs, artists, albums";textSize=16f;isSingleLine=true
        imeOptions=EditorInfo.IME_ACTION_SEARCH
        setText(searchQuery);setSelection(searchQuery.length)
        setOnEditorActionListener{_,_,_->remember(searchQuery);hideKeys();true}
    }
    val clear=field.icon("close","Clear search",ink,20,42){input.setText("")}
    head.gap(7)
    val refresh=Runnable{if(page.kind=="search")results()}
    input.addTextChangedListener(object:TextWatcher{
        override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
        override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
        override fun afterTextChanged(it:Editable?){
        searchQuery=it.toString();clear.shown(searchQuery.isNotEmpty())
        main.removeCallbacks(refresh);main.postDelayed(refresh,160)
        }
    })
 
    clear.shown(searchQuery.isNotEmpty())
    results()
}
fun MainActivity.remember(q:String){
    if(q.isBlank())return
    val list=(listOf(q.trim())+prefs.getString("history","").orEmpty().lines()).distinct().take(8)
    prefs.edit().putString("history",list.joinToString("\n")).apply()
}
fun MainActivity.results(){
    val q=searchQuery.trim()
    val rows=mutableListOf<Any>()
    if(q.isEmpty()){
        val past=prefs.getString("history","").orEmpty().lines().filter{it.isNotBlank()}
        if(past.isNotEmpty()){
            rows+=section("Recent searches")
            past.forEach{word->rows+=Cell(word,"",null,"clock",{searchBox?.setText(word);searchBox?.setSelection(word.length)})}
            rows+=txt("Clear recent searches",14,gray,true).apply{pad(19,15)}.tap{prefs.edit().remove("history").apply();results()}
        }
        rows+=section("Browse your music")
        listOf(listOf("Songs","Artists"),listOf("Albums","Folders"),listOf("Playlists","Liked Songs")).forEachIndexed{n,pair->
            val tiles=row().apply{pad(12,5)}
            pair.forEachIndexed{m,label->
                val i=n*2+m
                val tile=tiles.put(col(),0,91.dp,1f,5)
                tile.background=grad(palette[i],androidx.core.graphics.ColorUtils.blendARGB(palette[i],ink,.5f),9)
                tile.pad(13,8)
                tile.put(txt(label,18,white,true))
                val badge=tile.put(row())
                badge.gravity=Gravity.END
                badge.icon(listOf("note","artist","disc","folder","queue","heartF")[i],label,0xbfffffff.toInt(),32,40).rotation=-14f
                tile.tap{go(Page(listOf("all","artists","albums","folders","playlists","saved")[i],label,if(i==5)0 else -99))}
            }
            rows+=tiles
        }
    }else{
        fun String.hit()=contains(q,true)
        val found=songs.filter{it.title.hit()||it.artist.hit()||it.album.hit()||it.file.hit()}
        db.names().filterValues{it.hit()}.forEach{(id,name)->rows+=playlistCell(id,name)}
        found.filter{it.artist.hit()}.distinctBy{it.artist}.take(2).forEach{s->
            rows+=Cell(s.artist,"Artist",s,"artist",{remember(q);go(Page("artist",s.artist,filter=s.artist))})
        }
        found.filter{it.album.hit()}.distinctBy{it.albumKey}.take(2).forEach{s->
            rows+=Cell(s.album,"Album  •  "+s.artist,s,"disc",{remember(q);go(Page("album",s.album,filter=s.albumKey))})
        }
        if(found.isNotEmpty()){
            rows+=section("Songs")
            found.forEachIndexed{i,s->rows+=Cell(s.title,s.artist,s,null,{remember(q);hideKeys();play(found,i)},{songOptions(s)})}
        }
        if(rows.isEmpty())rows+=message("No matches","Try a different title, artist or album.","search")
    }
    feed(rows)
}
