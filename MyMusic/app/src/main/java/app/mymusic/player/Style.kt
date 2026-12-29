package app.mymusic.player

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.*
import android.graphics.drawable.*
import android.view.*
import android.widget.*
import android.text.TextUtils
import androidx.core.graphics.PathParser
import kotlin.math.*

const val white=-1
const val bg=0xff121212.toInt()
const val surface=0xff242424.toInt()
const val ink=0xff0b100d.toInt()
const val gray=0xffb3b3b3.toInt()
const val green=0xff1ed760.toInt()
const val muted=0xff383838.toInt()
const val match=-1
const val wrap=-2
val Int.dp:Int get()=(this*Resources.getSystem().displayMetrics.density).roundToInt()
fun rect(c:Int,r:Int=0)=GradientDrawable().apply{setColor(c);cornerRadius=r.dp.toFloat()}
fun grad(c1:Int,c2:Int,r:Int=0,angle:GradientDrawable.Orientation=GradientDrawable.Orientation.TL_BR)=
    GradientDrawable(angle,intArrayOf(c1,c2)).apply{cornerRadius=r.dp.toFloat()}
fun Context.row(vertical:Boolean=false)=LinearLayout(this).apply{
    orientation=if(vertical)LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
    gravity=Gravity.CENTER_VERTICAL
}
fun Context.col()=row(true)
fun <T:View> LinearLayout.put(v:T,w:Int=match,h:Int=wrap,weight:Float=0f,m:Int=0):T {
    addView(v,LinearLayout.LayoutParams(w,h,weight).apply{setMargins(m.dp,0,m.dp,0)})
    return v
}
fun View.pad(x:Int,y:Int=0,right:Int=x,bottom:Int=y){setPadding(x.dp,y.dp,right.dp,bottom.dp)}
fun LinearLayout.gap(h:Int){put(Space(context),match,h.dp)}
fun Context.txt(label:String,size:Int=15,color:Int=white,bold:Boolean=false,lines:Int=1)=TextView(this).apply{
    text=label;textSize=size.toFloat();setTextColor(color);includeFontPadding=false
    if(bold)typeface=Typeface.create("sans-serif",Typeface.BOLD)
    gravity=Gravity.CENTER_VERTICAL
    maxLines=lines
    ellipsize=TextUtils.TruncateAt.END
}
fun <T:View>T.tap(block:()->Unit):T{
    isFocusable=true;isClickable=true
    foreground=RippleDrawable(ColorStateList.valueOf(0x24ffffff),null,rect(white,9))
    setOnClickListener{block()}
    return this
}
fun Context.pill(label:String,active:Boolean=true,action:()->Unit)=txt(label,14,if(active)ink else white,true).apply{
    gravity=Gravity.CENTER;pad(17,10);background=rect(if(active)green else surface,40)
}.tap(action)
fun Context.art(radius:Int=6)=ImageView(this).apply{
    background=rect(surface,radius);clipToOutline=true;scaleType=ImageView.ScaleType.CENTER_CROP
}
fun Context.ic(name:String,label:String,color:Int=white,size:Int=23,box:Int=44,action:(()->Unit)?=null)=ImageView(this).apply{
    contentDescription=label
    setImageDrawable(Glyph(name,color))
    val p=((box-size)/2).dp;setPadding(p,p,p,p)
    scaleType=ImageView.ScaleType.FIT_CENTER
    if(action!=null)tap(action)
}
fun LinearLayout.icon(name:String,label:String,color:Int=white,size:Int=23,box:Int=44,action:(()->Unit)?=null)=
    put(context.ic(name,label,color,size,box,action),box.dp,box.dp)
fun Context.toast(text:String)=Toast.makeText(this,text,Toast.LENGTH_SHORT).show()
fun Context.caption(title:String,sub:String,titleColor:Int=white,size:Int=16)=col().apply{
    put(txt(title,size,titleColor,true));gap(4);put(txt(sub,13,gray))
}
fun View.shown(yes:Boolean){visibility=if(yes)View.VISIBLE else View.GONE}

private val glyphs=mapOf(
    "phone" to "M7 2H17Q19 2 19 4V20Q19 22 17 22H7Q5 22 5 20V4Q5 2 7 2ZM10 18H14",
    "bluetooth" to "M5 6L18 17L11 22V2L18 7L5 18",
    "headphones" to "M3 15V12A9 9 0 0 1 21 12V15M3 14H8V21H5Q3 21 3 19ZM21 14H16V21H19Q21 21 21 19Z",
    "speaker" to "M3 9H7L12 5V19L7 15H3ZM16 8Q20 12 16 16M19 5Q26 12 19 19",
    "home" to "M3 10L12 2.7 21 10V21H15V14H9V21H3Z",
    "search" to "M18 10.5A7.5 7.5 0 1 0 3 10.5A7.5 7.5 0 1 0 18 10.5M16 16L21.5 21.5",
    "library" to "M4 3V21M9 3V21M14 4L20 20",
    "play" to "M6 2.8L21 12L6 21.2Z",
    "pause" to "M5 3H10V21H5ZM14 3H19V21H14Z",
    "next" to "M4 4L16 12L4 20ZM17 4H20V20H17Z",
    "prev" to "M20 4L8 12L20 20ZM4 4H7V20H4Z",
    "more" to "M12 5h0.01M12 12h0.01M12 19h0.01",
    "heart" to "M12 21C10 19 2 13 2 8C2 2 9 1 12 6C15 1 22 2 22 8C22 13 14 19 12 21Z",
    "plus" to "M4 12H20M12 4V20",
    "back" to "M20 12H4M11 5L4 12L11 19",
    "right" to "M9 6L15 12L9 18",
    "down" to "M5 9L12 16L19 9",
    "up" to "M5 15L12 8L19 15",
    "close" to "M5 5L19 19M5 19L19 5",
    "check" to "M3 12L9 18L21 5",
    "shuffle" to "M3 6H5C11 6 13 18 19 18H21M18 15L21 18L18 21M3 18H5Q7 18 9.5 14.8M14 9Q16 6 19 6H21M18 3L21 6L18 9",
    "repeat" to "M3 12V10Q3 5 8 5H20L17 2M20 5L17 8M21 12V14Q21 19 16 19H4L7 22M4 19L7 16",
    "folder" to "M2 19V5H10L12 7H22V19Z",
    "queue" to "M3 5H21M3 11H14M3 17H11M16 15L21 18L16 21Z",
    "list" to "M4 5H20M4 12H20M4 19H14",
    "note" to "M10 17V5L21 3V15M10 9L21 7M10 17a3.7 3 0 1 1 0 -0.1M21 15a3.7 3 0 1 1 0 -0.1",
    "disc" to "M21.5 12A9.5 9.5 0 1 1 2.5 12A9.5 9.5 0 1 1 21.5 12M14 12A2 2 0 1 1 10 12A2 2 0 1 1 14 12M6 11Q6 7 11 6",
    "artist" to "M16.5 7.5a4.5 4.5 0 1 0 -9 0a4.5 4.5 0 1 0 9 0M4 21Q4 15 12 15Q20 15 20 21Z",
    "settings" to "M4 6H7M11 6H20M4 12H13M17 12H20M4 18H7M11 18H20M9 4V8M15 10V14M9 16V20",
    "eq" to "M3 10V14M8 5V19M13 8V16M18 3V21M22 10V14",
    "clock" to "M21 12A9 9 0 1 0 3 12A9 9 0 1 0 21 12M12 6V12L16 14",
    "lyrics" to "M3 4H21V17H11L6 21V17H3ZM7 9H17M7 13H14",
    "sort" to "M4 6H20M4 12H15M4 18H10",
    "speed" to "M4 18A9.5 9.5 0 1 1 20 18ZM12 14L17 9M12 14h0.02",
    "moon" to "M20.6 14.2A9 9 0 0 1 9.8 3.4A9 9 0 1 0 20.6 14.2Z",
    "reload" to "M20 5V10H15M20 10A8 8 0 1 0 19.3 16"
)
abstract class ArtDrawable:Drawable(){
    val brush=Paint(Paint.ANTI_ALIAS_FLAG)
    override fun setAlpha(alpha:Int){brush.alpha=alpha}
    override fun setColorFilter(filter:ColorFilter?){brush.colorFilter=filter}
    @Deprecated("Deprecated in Java") override fun getOpacity()=PixelFormat.TRANSLUCENT
    override fun getIntrinsicWidth()=96
    override fun getIntrinsicHeight()=96
    override fun draw(c:Canvas){
        val n=c.save()
        val side=min(bounds.width(),bounds.height()).toFloat()
        c.translate(bounds.exactCenterX()-side/2,bounds.exactCenterY()-side/2)
        c.scale(side/24,side/24)
        paint(c)
        c.restoreToCount(n)
    }
    abstract fun paint(c:Canvas)
}
class Glyph(val name:String,col:Int=white):ArtDrawable(){
    val path=PathParser.createPathFromPathData(glyphs[name.removeSuffix("F").removeSuffix("1")]?:glyphs.getValue("note"))
    init{
        brush.color=col
        brush.style=if(name.endsWith("F")||name in listOf("play","pause","next","prev"))Paint.Style.FILL else Paint.Style.STROKE
        brush.strokeCap=Paint.Cap.ROUND;brush.strokeJoin=Paint.Join.ROUND
        brush.strokeWidth=when(name){"more"->3.6f;"library","eq"->2.5f;else->1.9f}
    }
    override fun paint(c:Canvas){
        c.drawPath(path!!,brush)
        if(name=="repeat1"){brush.style=Paint.Style.FILL;brush.textSize=9f;brush.isFakeBoldText=true;c.drawText("1",9.5f,15f,brush);brush.style=Paint.Style.STROKE}
    }
}
val palette=intArrayOf(0xff238565.toInt(),0xff8b58cb.toInt(),0xffb74356.toInt(),0xff267992.toInt(),0xffb75524.toInt(),0xff3753bb.toInt(),0xffb37027.toInt())
fun tint(key:String)=palette[(key.hashCode() and Int.MAX_VALUE)%palette.size]
class RecordArt(val seed:String,val branded:Boolean=false):ArtDrawable(){
    val tone=if(branded)green else tint(seed)
    override fun paint(c:Canvas){
        val b=brush
        b.style=Paint.Style.FILL
        b.shader=LinearGradient(0f,0f,23f,24f,tone,0xff121720.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,24f,24f,b)
        b.shader=null
        b.color=0x26ffffff
        c.drawCircle(0f,22f,12f,b)
        val s=c.save()
        c.rotate(-26f,12f,12f)
        b.shader=LinearGradient(0f,0f,24f,24f,intArrayOf(0xff030505.toInt(),0xff333638.toInt(),0xff090a0a.toInt(),0xff222225.toInt()),null,Shader.TileMode.CLAMP)
        c.drawCircle(12f,12f,9.1f,b)
        b.shader=null
        b.style=Paint.Style.STROKE;b.strokeWidth=.08f;b.color=0x31ffffff
        repeat(10){c.drawCircle(12f,12f,4f+it*.48f,b)}
        b.style=Paint.Style.FILL;b.color=tone
        c.drawCircle(12f,12f,3.45f,b)
        b.color=ink;c.drawCircle(12f,12f,.7f,b)
        c.restoreToCount(s)
    }
}
