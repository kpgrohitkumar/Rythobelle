package app.mymusic.player
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import android.view.*
import android.Manifest
import android.graphics.Canvas
import android.graphics.Bitmap
import android.widget.*
import org.junit.Assert.*
import androidx.media3.common.Player

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[33], qualifiers="w360dp-h760dp-xhdpi")
class Smoke {
    @Test fun libraryAndScreens(){
        val driver=Robolectric.buildActivity(MainActivity::class.java)
        val a=driver.create().get()
        fun checkScreen(){
            val root=a.window.decorView
            root.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1520,View.MeasureSpec.EXACTLY))
            root.layout(0,0,720,1520)
            root.draw(Canvas(Bitmap.createBitmap(720,1520,Bitmap.Config.ARGB_8888)))
            assertTrue(a.list.adapter!!.itemCount>0)
        }
        checkScreen()
        Shadows.shadowOf(a.application).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        val songs=List(12){Song("content://media/external_primary/audio/media/"+(1+it),"Title "+it,"Artist","Album",30000,"Music/","test.mp3",0L,1L)}
        a.fetching=false;a.songs=songs;a.index=songs.associateBy{it.key}
        a.draw();checkScreen()
        a.like(songs[0]);assertEquals(a.saved(0),listOf(songs[0]))
        val key=a.db.name("Weekend",null)
        assertTrue(a.db.add(key,songs[2].key));assertFalse(a.db.add(key,songs[2].key))
        a.db.name("Saturday",key)
        assertEquals(a.db.names()[key],"Saturday")
        a.db.played(songs[2].key);a.db.played(songs[2].key);a.db.played(songs[1].key)
        assertEquals(songs[2],a.saved(-2).first())
        a.tab(1);checkScreen();a.searchQuery="Title 2";a.results();checkScreen();assertEquals(2,a.list.adapter!!.itemCount)
        a.tab(2);checkScreen()
        for(k in listOf("settings","all","artists","albums","folders","playlists","saved")){
            a.go(Page(k,k,if(k=="saved")key else -99))
            checkScreen();a.back()
        }
        a.db.removeList(key);assertEquals(a.saved(key).size,0)
        driver.destroy()
    }
    @Test fun playerAndQueue(){
        val s=Robolectric.buildService(MusicService::class.java).create().get()
        val songs=List(3){Song("content://media/external_primary/audio/media/"+(1+it),"Title "+it,"Artist","Album",30000,"Music/","test.mp3",0L,1L)}
        s.restore(songs.associateBy{it.key})
        s.p.setMediaItems(songs.map{it.item()},1,9250)
        assertEquals(songs[1],s.song)
        s.p.moveMediaItem(1,0)
        assertEquals(0,s.p.currentMediaItemIndex)
        s.p.removeMediaItem(2)
        assertEquals(2,s.p.mediaItemCount)
        s.timer(-1);assertTrue(s.sleepEnd)
        s.timer(30);assertTrue(s.deadline>0)
        s.timer(0);assertFalse(s.sleepEnd)
        s.fade(5);assertEquals(5,s.fadeSeconds)
        s.save(true)
        assertEquals(songs[1].key,s.prefs.getString("current",""))
        val driver=Robolectric.buildActivity(MainActivity::class.java).create()
        val a=driver.get()
        a.service=s;a.index=s.library;a.songs=songs;a.fetching=false
        a.update(true);a.showPlayer()
        assertTrue(a.player!!.isShowing)
        a.player!!.dismiss()
        driver.destroy();s.onDestroy()
    }
}
