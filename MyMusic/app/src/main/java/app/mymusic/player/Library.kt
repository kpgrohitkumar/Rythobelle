package app.mymusic.player

import android.content.*
import android.database.sqlite.*
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import android.graphics.*
import android.util.LruCache
import android.widget.ImageView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

val Context.prefs get() = getSharedPreferences("music", Context.MODE_PRIVATE)
val disk = Executors.newSingleThreadExecutor()
val thumbs = Executors.newFixedThreadPool(2)
val covers = object: LruCache<String,Bitmap>(6 * 1024 * 1024) {
    override fun sizeOf(key:String,value:Bitmap) = value.byteCount
}
fun timeStr(ms:Long):String {
    val n=(ms/1000).coerceAtLeast(0)
    return (if(n>=3600) "${n/3600}:" else "") + (n/60%60).toString().padStart(if(n>=3600)2 else 1,'0') + ":" + (n%60).toString().padStart(2,'0')
}
data class Song(val key:String,val title:String,val artist:String,val album:String,val duration:Long,
    val folder:String,val file:String,val added:Long,val albumId:Long) {
    val uri get()=Uri.parse(key)
    val volume get()=uri.pathSegments.first()
    val storage get()=if (volume=="external_primary") "Internal" else "SD card"
    val path get()="$storage / ${folder.trimEnd('/')}"
    val albumKey get()=if(albumId<=0L || album=="Unknown album") path else "$volume-$albumId"
    fun item(): MediaItem {
        val meta=MediaMetadata.Builder().setTitle(title).setDisplayTitle(title).setArtist(artist).setAlbumTitle(album)
            .setIsPlayable(true).setIsBrowsable(false)
        if (albumId>0) meta.setArtworkUri(Uri.parse("content://media/$volume/audio/albumart/$albumId"))
        return MediaItem.Builder().setUri(uri).setMediaId(key).setMediaMetadata(meta.build()).build()
    }
}

fun Context.querySongs():List<Song> {
    val out=ArrayList<Song>()
    val fields=arrayOf("_id","title","artist","album","duration","relative_path","_display_name","date_added","album_id","volume_name","is_alarm","is_notification","is_ringtone","is_recording")
    val all=MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    contentResolver.query(all,fields,"is_pending=0 AND is_trashed=0",null,"date_added DESC, _id DESC")?.use { c->
        while(c.moveToNext()) {
            if((10..13).any { !c.isNull(it) && c.getInt(it)!=0 })continue
            fun field(index:Int) = c.getString(index)?.takeUnless { it.isBlank() || it=="<unknown>" }
            val file=field(6) ?: continue
            val vol=field(9) ?: continue
            val uri=ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(vol),c.getLong(0))
            out+=Song(uri.toString(),field(1) ?: file.substringBeforeLast('.'),field(2) ?: "Unknown artist",field(3) ?: "Unknown album",
                c.getLong(4),field(5) ?: "",file,c.getLong(7),c.getLong(8))
        }
    }
    return out
}

class Library(context:Context):SQLiteOpenHelper(context.applicationContext,"music.db",null,1) {
    override fun onCreate(d:SQLiteDatabase) {
        d.execSQL("CREATE TABLE lists(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT UNIQUE COLLATE NOCASE)")
        d.execSQL("CREATE TABLE tracks(listid INTEGER,track TEXT, UNIQUE(listid,track))")
        d.execSQL("CREATE TABLE plays(track TEXT PRIMARY KEY,played INTEGER,times INTEGER)")
    }
    override fun onUpgrade(d:SQLiteDatabase,a:Int,b:Int){}
    fun names() = buildMap<Long,String> {
        readableDatabase.rawQuery("SELECT id,name FROM lists ORDER BY name COLLATE NOCASE",null).use { c->while(c.moveToNext())put(c.getLong(0),c.getString(1)) }
    }
    fun name(name:String,id:Long?):Long {
        val cv=ContentValues().apply{put("name",name)}
        if(id==null) return writableDatabase.insertOrThrow("lists",null,cv)
        writableDatabase.update("lists",cv,"id=?",arrayOf("$id"))
        return id
    }
    fun removeList(id:Long) {
        with(writableDatabase){
            beginTransaction()
            try {
                delete("tracks","listid=?",arrayOf("$id"))
                delete("lists","id=?",arrayOf("$id"))
                setTransactionSuccessful()
            } finally { endTransaction() }
        }
    }
    fun add(id:Long,k:String) = writableDatabase.insertWithOnConflict("tracks",null,ContentValues().apply{put("listid",id); put("track",k)},SQLiteDatabase.CONFLICT_IGNORE)!=-1L
    fun drop(id:Long,k:String) { writableDatabase.delete("tracks","listid=? AND track=?",arrayOf("$id",k)) }
    fun keys(id:Long):List<String> = buildList {
        val q=when(id) {
            -1L -> "SELECT track FROM plays ORDER BY played DESC LIMIT 100"
            -2L -> "SELECT track FROM plays ORDER BY times DESC, played DESC LIMIT 50"
            else -> "SELECT track FROM tracks WHERE listid=$id ORDER BY rowid "+if(id==0L)"DESC" else "ASC"
        }
        readableDatabase.rawQuery(q,null).use { while(it.moveToNext())add(it.getString(0)) }
    }
    fun played(key:String) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO plays VALUES(?,?,COALESCE((SELECT times FROM plays WHERE track=?),0)+1)",arrayOf<Any>(key,System.currentTimeMillis(),key))
    }
}

private val misses=object: LruCache<String,Boolean>(600){}
fun ImageView.cover(song:Song,large:Boolean=false,loaded:((Bitmap)->Unit)?=null) {
    val ctx=context.applicationContext
    val side=if(large)768 else 224
    val key="$side:${song.key}"
    tag=key
    scaleType=ImageView.ScaleType.CENTER_CROP
    fun show(b:Bitmap){setImageBitmap(b);loaded?.invoke(b)}
    covers.get(key)?.let{show(it);return}
    setImageDrawable(RecordArt(song.album+song.artist+if(song.album=="Unknown album")song.title else ""))
    if(misses.get(key)==true)return
    thumbs.execute {
        if(tag!=key)return@execute
        val bmp=covers.get(key) ?: runCatching { ctx.contentResolver.loadThumbnail(song.uri,Size(side,side),null) }.getOrNull()
        if(bmp!=null) {
            covers.put(key,bmp)
            post { if(tag==key)show(bmp) }
        } else misses.put(key,true)
    }
}
fun invalidateCovers(){covers.evictAll();misses.evictAll()}
