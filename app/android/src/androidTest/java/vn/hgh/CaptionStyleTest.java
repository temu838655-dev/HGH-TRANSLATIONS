package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class CaptionStyleTest {
    @Test public void xboxDestinationsAndPlayerAssets()throws Exception{
        assertEquals("https://region.xboxlive.com",XboxHome.origin("https://region.xboxlive.com/"));
        assertEquals("/v5/sessions/home/demo",XboxHome.sessionPath("v5/sessions/home/demo"));
        for(String invalid:new String[]{"https://example.com","http://region.xboxlive.com","https://bad.xboxlive.com/other"}){
            try { XboxHome.origin(invalid);fail("Allowed "+invalid); } catch(java.io.IOException expected){}
        }
        try { XboxHome.sessionPath("v5/sessions/home/../other");fail(); } catch(java.io.IOException expected){}
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        for(String file:new String[]{"xbox.html","tv-pair.html"}){
            try(java.io.InputStream stream=context.getAssets().open(file)){ assertTrue(stream.available()>500); }
        }
    }
    @Test public void catalogSearchAndCharacterValidation()throws Exception{
        assertEquals("grand theft auto vi",GamePicker.searchTerm(" GTA 6 "));
        assertEquals("grand theft auto v",GamePicker.searchTerm("gta-v"));
        assertEquals("Jason",Gemini.characterList("[\" Jason \",\"Lucia\"]").getString(0));
        for(String invalid:new String[]{"[null]","[1]","[\"\"]","[\"Jason: Hey!\"]"}){
            try{Gemini.characterList(invalid);fail("Accepted "+invalid);}catch(java.io.IOException expected){}
        }
    }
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
        p.edit().putInt("tvSize",180).apply();
        assertEquals(180,TvSender.payload(p,"TV").getJSONObject("style").getInt("size"));
        assertEquals(145,p.getInt("size",0));
        p.edit().putInt("tvColor",5).putInt("tvStroke",2).putInt("tvPosition",0)
            .putBoolean("tvBold",false).putBoolean("tvHandwriting",true).apply();
        JSONObject tv=TvSender.payload(p,"TV").getJSONObject("style");
        assertEquals("#80D4FF",tv.getString("color"));
        assertEquals(2,tv.getInt("width"));
        assertEquals(0,tv.getInt("position"));
        assertFalse(tv.getBoolean("bold"));
        assertTrue(tv.getBoolean("handwriting"));
        assertEquals(2,p.getInt("captionColor",-1));
        assertEquals(3,style.getInt("width"));
        assertEquals("#FFE04A",style.getString("color"));
        assertEquals("#000000",style.getString("outline"));
        p.edit().clear().apply();
    }
    @Test public void tvRequiresApprovalAndExpiresCaptions()throws Exception{
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        TvSender.Session session=new TvSender.Session(line->TvSender.payload(SettingsPanel.prefs(context),line));
        JSONObject pair=new JSONObject(session.route("POST","/tv/pair",10));
        String code=pair.getString("code"),token=pair.getString("session");
        String poll="/tv/caption?session="+token;
        assertTrue(code.matches("[0-9]{8}"));
        assertTrue(token.matches("[A-Za-z0-9_-]{32}"));
        assertNull(session.route("POST","/tv/pair",11));
        assertNull(session.route("GET","/tv/caption?session=bad",12));
        session.approve("wrong",13);
        session.publish("Private",14);
        JSONObject pending=new JSONObject(session.route("GET",poll,15));
        assertFalse(pending.getBoolean("ready"));
        assertFalse(pending.has("text"));
        session.approve(code,16);
        assertEquals("",new JSONObject(session.route("GET",poll,17)).getString("text"));
        session.publish("Đợi đã!",20);
        JSONObject shown=new JSONObject(session.route("GET",poll,6019));
        assertTrue(shown.getBoolean("ready"));
        assertEquals("Đợi đã!",shown.getString("text"));
        JSONObject cleared=new JSONObject(session.route("GET",poll,6020));
        assertEquals("",cleared.getString("text"));
        assertTrue(cleared.getLong("seq")>shown.getLong("seq"));
        assertNull(session.route("POST","/tv/disconnect?session=bad",6021));
        assertNotNull(session.route("POST","/tv/disconnect?session="+token,6022));
        assertNull(session.route("GET",poll,6023));
        JSONObject next=new JSONObject(session.route("POST","/tv/pair",7000));
        assertFalse(token.equals(next.getString("session")));
        session.approve(next.getString("code"),187000);
        assertNull(session.route("GET","/tv/caption?session="+next.getString("session"),187001));
    }
}
