package dev.phantomkeys
import org.junit.Test
import org.junit.Assert.*
import java.io.*
import java.util.zip.*

class SessionTest {
    @Test fun fullRun() {
        val s=Session(100,"key,x,y")
        s.key(110,'A',true,2)
        s.key(12100,'A',true,0)
        s.key(12101,'B',true,2)
        assertEquals(0,s.cursor)
        s.target.forEachIndexed { i,c ->
            s.key(12200+i*200L,c,true,2)
            s.key(12250+i*200L,c,false,2)
        }
        assertTrue(s.complete)
        val out=ByteArrayOutputStream()
        s.export(out,"test",30)
        val zip=ZipInputStream(out.toByteArray().inputStream())
        val files=generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
        assertEquals(4,files.size)
        assertTrue(files.getValue("keys.csv").contains("12100,A,DOWN,A,2"))
        assertTrue(files.getValue("keys.csv").contains("SPACE,UP"))
    }
}
