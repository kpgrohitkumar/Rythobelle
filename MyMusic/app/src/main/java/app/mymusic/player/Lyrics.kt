package app.mymusic.player

import android.content.Context
import android.net.Uri
import java.io.InputStream
import java.util.Locale

data class Verse(val at:Long,val words:String)
object Lyrics {
    // InputStream.skipNBytes is unavailable on Android 13.
    private fun InputStream.skipFully(bytes:Long){
        var n=bytes
        while(n>0){
            val advanced=skip(n)
            if(advanced>0)n-=advanced
            else if(read()<0)throw java.io.EOFException() else n--
        }
    }
    private const val MAX=1024*1024
    private val stamp=Regex("""\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    fun parse(raw:String):List<Verse> {
        val rows=mutableListOf<Verse>()
        val offset=Regex("""(?i)\[offset:([+-]?\d+)]""").find(raw)?.groupValues?.get(1)?.toLongOrNull()?:0
        val text=raw.trim('\u0000','\uFEFF','\n',' ')
        text.lines().forEach {line->
            val words=stamp.replace(line,"").trim()
            stamp.findAll(line).forEach { m->
                val (min,sec,ms)=m.destructured
                val at=(min.toLongOrNull()?:0)*60000+sec.toLong()*1000+ms.padEnd(3,'0').toLong()-offset
                if(words.isNotEmpty())rows+=Verse(at.coerceAtLeast(0),words)
            }
        }
        return if(rows.isEmpty())text.lines().filter{it.isNotBlank()}.map{Verse(-1,it)} else rows.sortedBy{it.at}
    }
    fun read(context:Context,song:Song):List<Verse> {
        val ref=context.prefs.getString("lrc"+song.key,null)
        val picked=ref?.let {runCatching{context.contentResolver.openInputStream(Uri.parse(it))?.use { f-> String(f.readNBytes(MAX),Charsets.UTF_8) }}.getOrNull()}
        if(!picked.isNullOrBlank())return parse(picked)
        return runCatching {
            context.contentResolver.openInputStream(song.uri)?.buffered()?.use { s->
                val h=s.readNBytes(10)
                when(String(h,0,4,Charsets.ISO_8859_1)){
                    "fLaC" -> flac(s,h)
                    else -> if(String(h,0,3)=="ID3")id3(s,h) else m4a(s,h)
                }
            }?.let{parse(it)} ?: emptyList()
        }.getOrDefault(emptyList())
    }
    private fun ByteArray.num(start:Int,n:Int,shift:Int=8,le:Boolean=false):Int {
        var v=0
        for(i in 0 until n)v=(v shl shift) or (this[start+if(le)n-i-1 else i].toInt() and 255)
        return v
    }
    private fun id3(s:InputStream,h:ByteArray):String? {
        val version=h[3].toInt()
        var left=h.num(6,4,7).coerceAtMost(16000000)
        if(h[5].toInt() and 64!=0){
            val n=s.readNBytes(4).num(0,4,if(version==4)7 else 8) - if(version==4)4 else 0
            if(n !in 0..left)return null
            s.skipFully(n.toLong());left-=n+4
        }
        val frameSize=if(version==2)6 else 10
        while(left>=frameSize){
            val f=s.readNBytes(frameSize)
            if(f.size!=frameSize || f[0].toInt()==0)break
            val name=String(f,0,if(version==2)3 else 4)
            val size=if(version==2)f.num(3,3) else f.num(4,4,if(version==4)7 else 8)
            left-=frameSize+size
            if(size<=0 || left<0)break
            if((name=="USLT" || name=="TXXX" || name=="ULT" || name=="SYLT") && size in 5..MAX){
                val b=s.readNBytes(size)
                val enc=b[0].toInt()
                val cs=when(enc){0->Charsets.ISO_8859_1;1->Charsets.UTF_16;2->Charsets.UTF_16BE;else->Charsets.UTF_8}
                val width=if(enc in 1..2)2 else 1
                fun end(i:Int):Int{
                    var j=i
                    while(j+width<=b.size && b.num(j,width)!=0)j+=width
                    return j.coerceAtMost(b.size)
                }
                val begin=when(name){"SYLT"->6;"TXXX"->1;else->4}
                var i=end(begin)+width
                if(name=="TXXX" && String(b,begin,i-width-begin,cs).uppercase() !in setOf("USLT","LYRICS","UNSYNCEDLYRICS","SYNCEDLYRICS"))continue
                if(i>=b.size)continue
                if(name!="SYLT")return String(b,i,b.size-i,cs)
                if(b[4].toInt()!=2)continue
                return buildString{
                    while(i<b.size){
                        val j=end(i)
                        val line=String(b,i,j-i,cs)
                        i=j+width
                        if(i+4>b.size)break
                        val ms=b.num(i,4);i+=4
                        append(String.format(Locale.ROOT,"[%02d:%02d.%03d]%s\n",ms/60000,ms/1000%60,ms%1000,line))
                    }
                }
            }
            s.skipFully(size.toLong())
        }
        return null
    }
    private fun flac(stream:InputStream,header:ByteArray):String?{
        val s=java.io.SequenceInputStream(header.inputStream(4,6),stream)
        repeat(60){
            val h=s.readNBytes(4)
            val n=h.num(1,3)
            if(h[0].toInt() and 127==4 && n in 1..MAX){
                val b=s.readNBytes(n)
                var i=4+b.num(0,4,8,true)
                val count=b.num(i,4,8,true);i+=4
                repeat(count.coerceIn(0,2000)){
                    val len=b.num(i,4,8,true);i+=4
                    val tag=String(b,i,len,Charsets.UTF_8);i+=len
                    if(tag.substringBefore('=').uppercase() in setOf("LYRICS","UNSYNCEDLYRICS","SYNCEDLYRICS"))return tag.substringAfter('=')
                }
                return null
            }
            if(h[0].toInt()<0)return null
            s.skipFully(n.toLong())
        }
        return null
    }
    private fun m4a(s:InputStream,h:ByteArray):String? {
        if(String(h,4,4)!="ftyp")return null
        val stream=java.io.SequenceInputStream(h.inputStream(),s)
        repeat(80){
            val box=stream.readNBytes(8)
            if(box.size<8)return null
            val n=box.num(0,4)-8
            if(n<0)return null
            if(String(box,4,4)=="moov"){
                val b=stream.readNBytes(n.coerceAtMost(4*MAX))
                for(i in 0 until b.size-20)if(b[i].toInt()==-87 && String(b,i+1,3)=="lyr" && String(b,i+8,4)=="data"){
                    val length=b.num(i+4,4)-16
                    if(length in 1..MAX && i+20+length<=b.size)return String(b,i+20,length,Charsets.UTF_8)
                }
                return null
            }
            stream.skipFully(n.toLong())
        }
        return null
    }
}
