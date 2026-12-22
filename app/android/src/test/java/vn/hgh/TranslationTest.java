package vn.hgh;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class TranslationTest {
    @Test public void destinationIsSharedByBothProviders()throws Exception{
        JSONObject prompt=Gemini.payload("Hello","game","natural","",java.util.Collections.emptyList(),"Tiếng Nhật");
        assertTrue(prompt.getJSONObject("systemInstruction").toString().contains("Tiếng Nhật"));
        assertTrue(OpenAI.payload("test",prompt).getString("instructions").contains("Tiếng Nhật"));
        assertTrue(Gemini.payload("Hello","game","natural").toString().contains("Tiếng Việt"));
    }
    @Test public void captionTiming(){
        assertEquals(2500,DialogueTiming.duration("Hi",2000,true));
        assertEquals(0,DialogueTiming.duration("Hi",0,true));
        assertEquals(8000,DialogueTiming.duration(new String(new char[180]),3000,true));
        assertEquals(3000,DialogueTiming.duration(new String(new char[180]),3000,false));
        assertEquals(100,DialogueTiming.interval(10));
        assertEquals(333,DialogueTiming.interval(3));
    }
    @Test public void invalidOpenAIKeyIsSkippedButServerErrorIsNotRevocation()throws Exception{
        JSONObject data=new JSONObject().put("error",new JSONObject().put("code","invalid_api_key"));
        assertTrue(GeminiKeys.failure(401,null,data,1000) instanceof GeminiKeys.Refusal);
        assertFalse(GeminiKeys.failure(500,null,data,1000) instanceof GeminiKeys.Refusal);
    }
    @Test public void pairingRejectsWrongCodeAndExpiresOnBoundary()throws Exception{
        TvSender.Session session=new TvSender.Session(line->new JSONObject().put("text",line));
        JSONObject pair=new JSONObject(session.route("POST","/tv/pair",10));
        String code=pair.getString("code");
        String poll="/tv/caption?session="+pair.getString("session");
        assertTrue(code.matches("[0-9]{8}"));
        session.approve("invalid",11);
        assertFalse(new JSONObject(session.route("GET",poll,12)).getBoolean("ready"));
        assertNull(session.route("GET","/tv/caption?session=bad",13));
        session.approve(code,180010);
        assertNull(session.route("GET",poll,180011));
    }
    @Test public void previousLineExpiresWithoutClearingNewDialogue()throws Exception{
        TvSender.Session session=new TvSender.Session(line->new JSONObject().put("text",line));
        JSONObject pair=new JSONObject(session.route("POST","/tv/pair",0));
        String poll="/tv/caption?session="+pair.getString("session");
        session.approve(pair.getString("code"),10);
        session.dialogue("Một","Hai",20);
        assertEquals("Một\nHai",new JSONObject(session.route("GET",poll,21)).getString("text"));
        session.dialogue("Hai","Ba",1020);
        assertEquals("Hai\nBa",new JSONObject(session.route("GET",poll,3020)).getString("text"));
        assertEquals("Ba",new JSONObject(session.route("GET",poll,4020)).getString("text"));
        assertEquals("Ba",new JSONObject(session.route("GET",poll,8020)).getString("text"));
        assertEquals("",new JSONObject(session.route("GET",poll,9020)).getString("text"));
    }
    @Test public void receiptRequiresAnOfferedSequenceAndALiveSession()throws Exception{
        TvSender.Session session=new TvSender.Session(line->new JSONObject().put("text",line));
        JSONObject pair=new JSONObject(session.route("POST","/tv/pair",0));
        assertTrue(pair.getBoolean("ackSupported"));
        String poll="/tv/caption?session="+pair.getString("session");
        session.approve(pair.getString("code"),10);
        session.publish("Một",20);
        assertNull(session.route("GET",poll+"&ack=1&ack=1",25));
        assertEquals("Một",new JSONObject(session.route("GET",poll+"&ack=1",30)).getString("text"));
        assertTrue(session.delivery().contains("Đang chờ"));
        session.route("GET",poll+"&ack=1",40);
        assertTrue(session.delivery().contains("đã xác nhận"));
        session.publish("Hai",50);
        assertEquals(2,new JSONObject(session.route("GET",poll+"&ack=1",60)).getInt("seq"));
        assertTrue(session.delivery().contains("Đang chờ"));
        session.route("GET",poll+"&ack=2",70);
        assertTrue(session.delivery().contains("đã xác nhận"));
        assertNull(session.route("GET",poll,15070));
        assertNotNull(session.route("POST","/tv/pair",15071));
    }
    @Test public void modelListRequiresGenerationAndSafeResourceNames()throws Exception{
        org.json.JSONArray models=new org.json.JSONArray();
        for(String name:new String[]{"models/gemini-test","models/gemini-test","models/gemini-test?x","other/gemini-test","models/gemini-embed"}){
            String method=name.endsWith("embed")?"embedContent":"generateContent";
            models.put(new JSONObject().put("name",name).put("supportedGenerationMethods",new org.json.JSONArray().put(method)));
        }
        assertArrayEquals(new String[]{"gemini-test"},Gemini.supported(new JSONObject().put("models",models)));
    }
    @Test public void contextRemainsDataAndCanBeOmitted()throws Exception{
        for(java.util.List<String> history:java.util.Arrays.asList(java.util.Collections.<String>emptyList(),java.util.Collections.singletonList("Đi thôi"))){
            JSONObject body=Gemini.payload("Wait!","Demo","natural","",history);
            JSONObject data=new JSONObject(body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text"));
            assertEquals(!history.isEmpty(),data.has("previous"));
            if(!history.isEmpty())assertEquals(history.get(0),data.getJSONArray("previous").getString(0));
        }
    }
    @Test public void openAIOnlyAcceptsCompleteAssistantText()throws Exception{
        JSONObject body=OpenAI.payload("text-test",Gemini.payload("Wait!","Game","natural"));
        assertFalse(body.getBoolean("store"));
        assertEquals("Wait!",new JSONObject(body.getString("input")).getString("line"));
        assertFalse(body.has("api_key"));
        JSONObject part=new JSONObject().put("type","output_text").put("text","Đợi đã!");
        JSONObject message=new JSONObject().put("type","message").put("role","assistant")
            .put("content",new org.json.JSONArray().put(part));
        JSONObject reply=new JSONObject().put("status","completed").put("output",new org.json.JSONArray().put(message));
        assertEquals("Đợi đã!",OpenAI.result(reply));
        part.put("type","refusal");
        try{OpenAI.result(reply);fail("Refusal returned as translation");}catch(java.io.IOException expected){}
        part.put("type","output_text");reply.put("status","incomplete");
        try{OpenAI.result(reply);fail("Truncated translation");}catch(java.io.IOException expected){}
    }
}
