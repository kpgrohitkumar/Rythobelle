package app.mymusic.player
import java.io.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import androidx.media3.extractor.*
import androidx.media3.common.*
import android.net.Uri
import android.database.MatrixCursor
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[33])
class AudioFormatTest {
    @Test fun readSamplesInEveryFormat(){
        val dir=File("../../work/fixtures")
        val files=dir.listFiles()!!.sortedBy{it.name}
        assertEquals(6,files.size)
        for(file in files){
            val b=file.readBytes()
            fun open(offset:Long):DefaultExtractorInput{
                val source=ByteArrayInputStream(b,offset.toInt(),b.size-offset.toInt())
                return DefaultExtractorInput(DataReader { buf,off,n ->source.read(buf,off,n) },offset,b.size.toLong())
            }
            val reader=DefaultExtractorsFactory().createExtractors(Uri.fromFile(file),emptyMap()).first{e->
                try{e.sniff(open(0))}catch(_:EOFException){false}
            }
            var samples=0
            var mime=""
            val sink=object:TrackOutput by DummyTrackOutput(){
                override fun format(f:Format){mime=f.sampleMimeType?:""}
                override fun sampleMetadata(t:Long,flags:Int,size:Int,offset:Int,crypto:TrackOutput.CryptoData?){
                    if(size>0)samples++
                }
            }
            reader.init(object:ExtractorOutput{
                override fun track(id:Int,type:Int):TrackOutput=if(type==C.TRACK_TYPE_AUDIO)sink else DummyTrackOutput()
                override fun seekMap(map:SeekMap){}
                override fun endTracks(){}
            })
            var input=open(0)
            val pos=PositionHolder()
            var loops=0
            while(loops++<100000){
                when(reader.read(input,pos)){
                    Extractor.RESULT_END_OF_INPUT->break
                    Extractor.RESULT_SEEK->input=open(pos.position)
                }
            }
            reader.release()
            println("$file $samples audio samples $mime")
            assertTrue(file.name,mime.startsWith("audio/") && samples>0 && loops<100000)
        }
    }
    @Test fun internalAndRemovableMedia(){
        val data=MatrixCursor(arrayOf("_id","title","artist","album","duration","relative_path","_display_name","date_added","album_id","volume_name","is_alarm","is_notification","is_ringtone","is_recording"))
        data.addRow(arrayOf<Any?>(6,"First","Artist","Album",20000,"Music/","One.mp3",0,2,"external_primary",0,0,0,0))
        data.addRow(arrayOf<Any?>(7,null,null,null,null,"SD/","Two.wav",0,null,"1a9d-b59e",null,null,null,0))
        data.addRow(arrayOf<Any?>(8,"Alarm","Name",null,1000,"Alarms/","Alert.mp3",0,1,"external_primary",1,0,0,0))
        val context=RuntimeEnvironment.getApplication()
        val provider=object:android.content.ContentProvider(){
            override fun onCreate()=true
            override fun getType(uri:Uri)="audio/mpeg"
            override fun query(uri:Uri,projection:Array<out String>?,selection:String?,args:Array<out String>?,sort:String?)=data
            override fun insert(uri:Uri,v:android.content.ContentValues?):Uri?=null
            override fun update(uri:Uri,v:android.content.ContentValues?,q:String?,args:Array<out String>?)=0
            override fun delete(uri:Uri,q:String?,args:Array<out String>?)=0
        }
        provider.attachInfo(context,android.content.pm.ProviderInfo().apply{authority="media"})
        ShadowContentResolver.registerProviderInternal("media",provider)
        val songs=context.querySongs()
        assertEquals(2,songs.size)
        assertEquals("Two",songs[1].title)
        assertEquals("SD card",songs[1].storage)
        assertEquals("content://media/1a9d-b59e/audio/media/7",songs[1].key)
    }
}
