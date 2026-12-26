package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.TreeSet;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/** PS game text only. No key or fallback route is shared with Google. */
final class OpenAI {
    private static final String BASE="https://api.openai.com/v1/";
    private static String request(Context context,byte[] data)throws Exception{
        return request(context,data,null);
    }
    private static String request(Context context,byte[] data,String scope)throws Exception{
        long deadline=SystemClock.elapsedRealtime()+(data==null?10000:5500);
        return GeminiKeys.openAI(context).executeScoped(scope,credential->{
            int left=(int)(deadline-SystemClock.elapsedRealtime());
            if(left<400)throw new java.net.SocketTimeoutException();
            HttpsURLConnection conn=(HttpsURLConnection)new URL(BASE+(data==null?"models":"responses")).openConnection();
            try{
                conn.setInstanceFollowRedirects(false);
                conn.setUseCaches(false);
                conn.setConnectTimeout(Math.min(2500,left));
                conn.setReadTimeout(left);
                conn.setRequestProperty("Authorization","Bearer "+credential);
                if(data!=null){
                    conn.setRequestMethod("POST");
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type","application/json");
                    OcrBudget.prepare(conn,data.length);
                    try(OutputStream out=conn.getOutputStream()){out.write(data);}
                }
                int code=conn.getResponseCode();
                OcrBudget.status(code);
                if(code!=200){
                    JSONObject error=new JSONObject();
                    try(InputStream in=conn.getErrorStream()){if(in!=null)error=Gemini.body(in,65536);}
                    catch(Exception ignored){}
                    throw GeminiKeys.failure(code,conn.getHeaderField("Retry-After"),error,System.currentTimeMillis());
                }
                try(InputStream in=conn.getInputStream()){return Gemini.body(in,1048576).toString();}
            }finally{conn.disconnect();}
        });
    }
    static String[] models(Context context)throws Exception{
        JSONArray data=new JSONObject(request(context,null)).getJSONArray("data");
        TreeSet<String> names=new TreeSet<>();
        for(int i=0;i<data.length();i++){
            String id=data.getJSONObject(i).optString("id");
            if(id.matches("[a-zA-Z0-9._:-]{1,256}"))names.add(id);
        }
        return names.toArray(new String[0]);
    }
    static JSONObject payload(String model,JSONObject prompt)throws Exception{
        if(!model.matches("[a-zA-Z0-9._:-]{1,256}"))throw new IOException();
        String instructions=prompt.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text");
        String input=prompt.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text");
        return new JSONObject().put("model",model).put("store",false).put("instructions",instructions)
            .put("input",input).put("max_output_tokens",2048);
    }
    static String result(JSONObject reply)throws Exception{
        if(!"completed".equals(reply.optString("status")))throw new IOException();
        StringBuilder text=new StringBuilder();
        JSONArray output=reply.getJSONArray("output");
        for(int i=0;i<output.length();i++){
            JSONObject item=output.getJSONObject(i);
            if(!"message".equals(item.optString("type"))||!"assistant".equals(item.optString("role")))continue;
            JSONArray parts=item.getJSONArray("content");
            for(int j=0;j<parts.length();j++){
                JSONObject part=parts.getJSONObject(j);
                if(!"output_text".equals(part.optString("type")))throw new IOException();
                text.append(part.getString("text"));
            }
        }
        String value=text.toString().trim();
        if(value.isEmpty()||value.length()>4096)throw new IOException();
        return value;
    }
    static final String DEFAULT_MODEL="gpt-4.1-mini";
    private static final String[] FALLBACK_MODELS={"gpt-4.1-mini","gpt-4o-mini","gpt-5-mini"};
    static String selectedModel(Context context){
        String model=SettingsPanel.prefs(context).getString("openAIModel","").trim();
        return model.isEmpty()?DEFAULT_MODEL:model;
    }
    static boolean has(Context context){return GeminiKeys.openAI(context).has();}
    static String translate(Context context,String line,String game,String style,List<String> history,String destination)throws Exception{
        SharedPreferences p=SettingsPanel.prefs(context);
        List<String> brief=history;
        JSONObject prompt=Gemini.payload(line,p.getString("title."+game,game),style,p.getString("prompt."+game,""),brief,destination);
        String primary=selectedModel(context);
        java.util.ArrayList<String> candidates=new java.util.ArrayList<>();
        candidates.add(primary);
        for(String fb:FALLBACK_MODELS)if(!candidates.contains(fb))candidates.add(fb);
        Exception last=null;
        for(String model:candidates){
            try{
                JSONObject body=payload(model,prompt);
                if(model.startsWith("gpt-5")){
                    body.put("reasoning",new JSONObject().put("effort","minimal"));
                }
                return result(new JSONObject(request(context,body.toString().getBytes(StandardCharsets.UTF_8),"text:"+model)));
            }catch(GeminiKeys.Refusal refusal){
                last=refusal;
                if(refusal.global||refusal.until==Long.MAX_VALUE)throw refusal;
            }catch(IOException ex){
                last=ex;
                String msg=ex.getMessage()==null?"":ex.getMessage();
                if(!msg.contains("HTTP 404")&&!msg.contains("HTTP 400"))throw ex;
            }
        }
        throw last!=null?last:new IOException("OpenAI unavailable");
    }
}
