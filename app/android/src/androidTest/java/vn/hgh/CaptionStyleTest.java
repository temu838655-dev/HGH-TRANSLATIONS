package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class CaptionStyleTest {
    @Test public void promptAndSpeaker()throws Exception{
        JSONObject data=Gemini.payload("Jason: Wait!", "test", "custom","Giữ tên kỹ năng");
        assertTrue(data.getJSONObject("systemInstruction").toString().contains("Giữ tên kỹ năng"));
        assertEquals("Jason",CharacterSpeech.speaker("Jason: Wait!"));
        assertEquals("A-B",CharacterSpeech.speaker("A-B – Đi thôi!"));
        assertEquals("",CharacterSpeech.speaker("Wait!"));
    }
    @Test public void regionPixels(){
        android.graphics.RectF r=new android.graphics.RectF(.25f,.25f,.75f,.75f);
        assertEquals(new android.graphics.Rect(320,180,960,540),RoiEditor.pixels(r,1280,720));
    }
    @Test public void tvUsesSelectedStyleAndNoCredentials()throws Exception{
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        SharedPreferences p=context.getSharedPreferences("test.caption.settings",Context.MODE_PRIVATE);
        p.edit().clear().putInt("size",145).putInt("captionStroke",3).putInt("captionColor",2)
                .putInt("captionEdge",1).putString("token","private").apply();
        JSONObject message=TvSender.payload(p,"Đợi đã!");
        assertEquals("Đợi đã!",message.getString("text"));
        assertFalse(message.has("token"));
        JSONObject style=message.getJSONObject("style");
        assertEquals(145,style.getInt("size"));
        assertEquals(3,style.getInt("width"));
        assertEquals("#FFE04A",style.getString("color"));
        assertEquals("#000000",style.getString("outline"));
        p.edit().clear().apply();
    }
    @Test public void tvRequiresHttpsOrigin()throws Exception{
        assertEquals("https://example.org:8443",TvSender.origin("https://example.org:8443/"));
        for(String bad:new String[]{"http://example.org","https://u@example.org","https://example.org/tv","https://example.org?token=123"}){
            try{TvSender.origin(bad);fail("Invalid host accepted");}catch(java.io.IOException expected){}
        }
    }
}
