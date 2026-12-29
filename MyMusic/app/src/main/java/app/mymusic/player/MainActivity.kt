package app.mymusic.player

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.provider.MediaStore
import android.provider.Settings
import android.text.*
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.recyclerview.widget.*
import androidx.core.view.*
import kotlin.math.*

data class Page(val kind:String,val label:String="",val id:Long=-99,val filter:String="")
data class Cell(val title:String,val detail:String,val song:Song?,val glyph:String?,val click:()->Unit,val more:(()->Unit)?=null,val selected:Boolean=false)
@androidx.annotation.OptIn(UnstableApi::class)
class MainActivity:Activity(){
    lateinit var head:LinearLayout
    lateinit var list:RecyclerView
    lateinit var mini:FrameLayout
    lateinit var nav:LinearLayout
    val db by lazy { Library(applicationContext) }
    val main=Handler(Looper.getMainLooper())
    var service:MusicService?=null
    val p get()=service?.p
    val now get()=service?.song
    var songs=listOf<Song>()
    var index=mapOf<String,Song>()
    var likes=setOf<String>()
    var fetching=true
    var issue=false
    var generation=0
    var currentTab=0
    val stack=mutableListOf<Page>()
    val page get()=stack.lastOrNull() ?: Page(listOf("home","search","library")[currentTab])
    var searchQuery=""
    var player:PlayerSheet?=null
    var bottom:Dialog?=null
    var lrcSong:Song?=null
    var lastKey=""
    var lastPlaying=false
    var miniBar:ProgressBar?=null
    private var miniOutput:TextView?=null
    internal var output:AudioOutput?=null
        private set
    private val routes by lazy {
        OutputMonitor(this){route ->
            output=route
            miniOutput?.renderRoute(route,13)
            player?.showOutput(route)
        }
    }
    var miniPlay:ImageView?=null
    var miniHeart:ImageView?=null
    var observed=false
    var bound=false
    var foreground=false
    var searchBox:EditText?=null
    val allowed get()=checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO)==PackageManager.PERMISSION_GRANTED
    val reload=Runnable{scan()}
    val observer=object:ContentObserver(main){
        override fun onChange(selfChange:Boolean){
            main.removeCallbacks(reload);main.postDelayed(reload,750)
        }
    }
    val conn=object:ServiceConnection{
        override fun onServiceConnected(name:ComponentName,binder:IBinder) {
            val s=(binder as MusicService.Link).service
            service=s
            s.ui={update()}
            s.restore(index)
            update(true)
        }
        override fun onServiceDisconnected(name:ComponentName){service=null;update(true)}
    }
    private val progress=object:Runnable{
        override fun run(){
            val audio=p
            if(audio!=null && audio.duration>0)miniBar?.progress=(audio.currentPosition*1000/audio.duration).toInt()
            player?.progress()
            if(foreground)main.postDelayed(this,if(player!=null)350 else 950)
        }
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        setContentView(R.layout.main)
        window.setDecorFitsSystemWindows(false)
        val root=findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root){v,ins->
            val b=ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(b.left,b.top,b.right,b.bottom);ins
        }
        head=findViewById(R.id.head);list=findViewById(R.id.list);mini=findViewById(R.id.mini);nav=findViewById(R.id.nav)
        list.layoutManager=LinearLayoutManager(this)
        list.itemAnimator=null
        currentTab=state?.getInt("tab")?:0
        lrcSong=null
        pendingUri=state?.getString("uri")
        onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT){back()}
        draw()
    }
    var pendingUri:String?=null
    override fun onSaveInstanceState(out:Bundle){out.putInt("tab",currentTab);out.putString("uri",lrcSong?.key?:pendingUri);super.onSaveInstanceState(out)}
    override fun onStart(){
        super.onStart()
        foreground=true
        if(allowed)prepare() else draw()
        main.post(progress)
    }
    fun prepare(){
        if(!bound)bound=bindService(Intent(this,MusicService::class.java).setAction("app.mymusic.BIND"),conn,BIND_AUTO_CREATE)
        if(!observed){
            contentResolver.registerContentObserver(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),true,observer)
            observed=true
        }
        scan()
    }
    fun scan(){
        if(!allowed)return
        val run=++generation
        disk.execute {
            val result=runCatching { querySongs() }
            val all=result.getOrDefault(emptyList())
            val map=all.associateBy{it.key}
            val saved=db.keys(0).toSet()
            main.post {
                if(isDestroyed || run!=generation)return@post
                val refresh=fetching || songs!=all || likes!=saved || issue!=result.isFailure
                issue=result.isFailure;fetching=false
                songs=all;index=map;likes=saved
                service?.restore(index)
                if(refresh)draw()
                update(true)
            }
        }
    }
    override fun onStop(){
        foreground=false
        routes.watch(null,false)
        main.removeCallbacks(progress);main.removeCallbacks(reload)
        service?.save()
        service?.ui=null
        if(bound){unbindService(conn);bound=false;service=null}
        if(observed){contentResolver.unregisterContentObserver(observer);observed=false}
        super.onStop()
    }
    override fun onDestroy(){
        bottom?.dismiss();player?.dismiss()
        generation++
        main.removeCallbacksAndMessages(null)
        disk.execute{db.close()}
        super.onDestroy()
    }
    override fun onTrimMemory(level:Int){super.onTrimMemory(level);if(level>=20)covers.evictAll()}
    override fun onRequestPermissionsResult(req:Int,permissions:Array<out String>,results:IntArray){
        super.onRequestPermissionsResult(req,permissions,results)
        if(allowed){draw();prepare()}else draw()
    }
    fun go(next:Page){hideKeys();stack+=next;draw()}
    fun tab(n:Int){hideKeys();currentTab=n;stack.clear();draw()}
    fun hideKeys(){currentFocus?.let{getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken,0);it.clearFocus()}}
    fun back(){
        when {
            stack.isNotEmpty()->{stack.removeAt(stack.lastIndex);draw()}
            currentTab==1 && searchQuery.isNotEmpty()->searchBox?.setText("")
            currentTab!=0->tab(0)
            else->moveTaskToBack(true)
        }
    }
    @Deprecated("System navigation") override fun onBackPressed()=back()
    fun update(force:Boolean=false){
        val k=now?.key?:""
        val changed=k!=lastKey
        val active=service?.playing==true
        routes.watch(service?.outputTrack,foreground && p?.isPlaying==true)
        if(force || changed){
            lastKey=k
            buildMini()
        }
        if(force || changed || active!=lastPlaying){
            lastPlaying=active
            miniPlay?.setImageDrawable(Glyph(if(active)"pause" else "play"))
            miniPlay?.contentDescription=if(active)"Pause" else "Play"
            (list.adapter as? Feed)?.highlight()
        }
        player?.update(force || changed)
    }
    fun buildMini(){
        mini.removeAllViews();mini.pad(0)
        miniBar=null;miniHeart=null;miniPlay=null;miniOutput=null
        val song=now?:return
        val box=col().apply{background=grad(0xff254238.toInt(),0xff1c322b.toInt(),9)}
        val line=box.put(row(),match,wrap).apply{minimumHeight=57.dp}
        line.pad(8,0,3,0)
        line.put(art(5),42.dp,42.dp).cover(song)
        val details=line.put(caption(song.title,song.artist,size=14),0,wrap,1f,10)
        details.pad(0,6)
        miniOutput=details.put(txt("",11,0xff8ff3b7.toInt(),true)).apply {
            pad(0,3,0,0)
            renderRoute(output,13)
        }
        miniHeart=line.icon(if(song.key in likes)"heartF" else "heart","Like song",if(song.key in likes)green else white,20,42){like(song)}
        miniPlay=line.icon(if(service?.playing==true)"pause" else "play","Play or pause",white,24,44){service?.toggle()}
        miniBar=box.put(ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{
            max=1000;progressTintList=android.content.res.ColorStateList.valueOf(white)
            progressBackgroundTintList=android.content.res.ColorStateList.valueOf(0x46ffffff)
            progressDrawable=android.graphics.drawable.LayerDrawable(arrayOf(rect(0x46ffffff),android.graphics.drawable.ClipDrawable(rect(white),Gravity.START,1))).apply{
                setId(0,android.R.id.background);setId(1,android.R.id.progress)
            }
        },match,2.dp,0f,8)
        box.tap{showPlayer()}
        mini.pad(8,3,8,5);mini.addView(box)
    }
    fun showPlayer(){
        if(now==null || player!=null)return
        player=PlayerSheet(this).also{it.open()}
    }
    fun play(items:List<Song>,i:Int,shuffle:Boolean=false){
        val s=service ?: return toast("Getting the player ready. Tap again in a moment.")
        if(items.isEmpty())return
        s.start(items,i,shuffle)
        update(true)
    }
    fun like(song:Song){
        val id=song.key
        if(id in likes){db.drop(0,id);likes=likes-id;toast("Removed from Liked Songs")}
        else{db.add(0,id);likes=likes+id;toast("Added to Liked Songs")}
        update(true)
        if(page.kind in setOf("home","library","saved","playlists"))draw(true)
    }
    fun names(count:Int)=if(count==1)"1 song" else "$count songs"
    fun saved(id:Long)=db.keys(id).mapNotNull(index::get)
    fun feed(rows:List<Any>,keep:Boolean=false){
        val state=if(keep)list.layoutManager?.onSaveInstanceState() else null
        list.adapter=Feed(rows)
        if(state!=null)list.layoutManager?.onRestoreInstanceState(state) else list.scrollToPosition(0)
    }
    inner class Holder(v:View):RecyclerView.ViewHolder(v){
        var art:ImageView?=null
        var title:TextView?=null
        var detail:TextView?=null
        var more:ImageView?=null
    }
    inner class Feed(val rows:List<Any>):RecyclerView.Adapter<Holder>(){
        override fun getItemCount()=rows.size
        override fun getItemViewType(pos:Int)=if(rows[pos] is Cell)0 else pos+1
        override fun onCreateViewHolder(parent:ViewGroup,type:Int):Holder{
            if(type>0){
                val v=rows[type-1] as View
                (v.parent as? ViewGroup)?.removeView(v)
                v.layoutParams=RecyclerView.LayoutParams(match,wrap)
                return Holder(v)
            }
            val r=row().apply{pad(17,0,5,0);layoutParams=RecyclerView.LayoutParams(match,70.dp)}
            val h=Holder(r)
            h.art=r.put(art(),50.dp,50.dp)
            val mid=r.put(col(),0,wrap,1f,12)
            h.title=mid.put(txt("",16,white,true))
            mid.gap(4)
            h.detail=mid.put(txt("",13,gray))
            h.more=r.icon("more","More options",gray,21,44)
            return h
        }
        fun highlight(){
            if(list.isComputingLayout){list.post{if(list.adapter===this)highlight()};return}
            for(i in 0 until list.childCount){
                val h=list.getChildViewHolder(list.getChildAt(i)) as? Holder ?: continue
                val cell=rows.getOrNull(h.bindingAdapterPosition) as? Cell ?:continue
                h.title?.setTextColor(if(cell.glyph==null && cell.song?.key==now?.key || cell.selected)green else white)
            }
        }
        override fun onBindViewHolder(h:Holder,i:Int){
            val cell=rows[i] as? Cell ?: return
            val a=h.art!!
            a.tag=null;a.pad(0);a.background=rect(surface,if(cell.glyph=="artist")30 else 6)
            if(cell.song!=null && (cell.glyph==null || cell.glyph in listOf("artist","disc","list"))){
                a.cover(cell.song)
            }else{
                a.background=if(cell.glyph=="heartF")grad(0xff4824d9.toInt(),0xffa8ddc6.toInt(),6) else grad(tint(cell.title),surface,6)
                a.pad(12,12);a.setImageDrawable(Glyph(cell.glyph?:"note"))
            }
            h.title!!.text=cell.title
            h.title!!.setTextColor(if(cell.glyph==null && cell.song!=null && cell.song.key==now?.key || cell.selected)green else white)
            h.detail!!.text=cell.detail;h.detail!!.shown(cell.detail.isNotEmpty())
            h.itemView.tap(cell.click)
            h.more!!.apply{
                setImageDrawable(Glyph(if(cell.more!=null)"more" else "right",gray))
                contentDescription="Options for "+cell.title
                if(cell.more!=null)tap(cell.more) else {setOnClickListener(null);isClickable=false;isFocusable=false;foreground=null;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO}
                if(cell.more!=null)importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
            }
        }
    }
    fun navbar(){
        nav.removeAllViews()
        listOf("Home","Search","Your Library").forEachIndexed{i,label->
            val active=i==currentTab
            val c=if(active)white else gray
            val item=nav.put(col(),0,match,1f)
            item.gravity=Gravity.CENTER
            item.icon(listOf(if(active)"homeF" else "home","search","library")[i],label,c,25,31)
            item.put(txt(label,11,c,active),wrap,wrap)
            item.tap{tab(i)}
        }
    }
    fun header(title:String,leading:Boolean=false):LinearLayout{
        val line=head.put(row(),match,68.dp)
        line.pad(if(leading)5 else 18,3,8,0)
        if(leading)line.icon("back","Back"){back()}
        line.put(txt(title,if(leading)22 else 28,white,true),0,wrap,1f)
        return line
    }
    fun draw(keep:Boolean=false){
        head.removeAllViews();nav.removeAllViews();searchBox=null
        nav.shown(allowed && !fetching);mini.shown(allowed)
        head.setBackgroundColor(bg)
        if(!allowed){onboard();return}
        if(fetching){feed(listOf(section("Reading your music…")));return}
        navbar()
        val pg=page
        when(pg.kind){
            "home"->home(keep)
            "search"->search()
            "library"->library(keep)
            "settings"->settings()
            "albums","artists","folders","playlists"->groups(pg,keep)
            else->tracks(pg,keep)
        }
    }
    override fun onActivityResult(req:Int,result:Int,data:Intent?){
        super.onActivityResult(req,result,data)
        if(req!=36 || result!=RESULT_OK)return
        val key=lrcSong?.key?:pendingUri?:return
        val uri=data?.data?:return
        if(uri.scheme!="content")return
        runCatching{contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
        prefs.edit().putString("lrc$key",uri.toString()).apply()
        player?.loadLyrics()
        toast("Lyrics linked")
    }
    fun pickLyrics(song:Song){
        lrcSong=song;pendingUri=song.key
        val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        runCatching { startActivityForResult(intent,36) }.onFailure{toast("No file picker available")}
    }
}
