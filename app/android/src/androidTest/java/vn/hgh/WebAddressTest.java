package vn.hgh;

import org.junit.Test;
import static org.junit.Assert.*;

public class WebAddressTest {
    @Test public void addsHttpsToBareHosts(){
        assertEquals("https://youtube.com/watch?v=1",WebVideo.address("youtube.com/watch?v=1"));
        assertEquals("https://youtube.com/watch?v=1",WebVideo.address("  youtube.com/watch?v=1 "));
        assertEquals(WebVideo.HOME,WebVideo.address(WebVideo.HOME));
        assertEquals("HTTPS://Example.com/a",WebVideo.address("HTTPS://Example.com/a"));
    }
    @Test public void refusesAnythingButHttps(){
        for(String bad:new String[]{
                "http://example.com","hello","","   ","javascript:alert(1)","data:text/html,hi",
                "file:///sdcard/a.html","https://user@example.com","https://m.youtube.com@evil.com/",
                "https://example.com\\@evil.com","two words.com","intent://scan#Intent;end"}){
            assertNull("Accepted "+bad,WebVideo.address(bad));
        }
        assertNull(WebVideo.address(null));
        StringBuilder long_=new StringBuilder("https://example.com/");
        while(long_.length()<2100)long_.append('a');
        assertNull(WebVideo.address(long_.toString()));
    }
}
