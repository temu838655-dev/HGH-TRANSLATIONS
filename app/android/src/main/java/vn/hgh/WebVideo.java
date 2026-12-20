package vn.hgh;

import android.app.Activity;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.common.model.DownloadConditions;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import java.io.*;
import java.util.concurrent.*;

public final class WebVideo extends Activity {
    private static final String READ="(()=>{for(const v of document.querySelectorAll('video')){for(const t of v.textTracks)if(['subtitles','captions'].includes(t.kind)&&t.mode==='showing')return Array.from(t.activeCues||[],c=>c.text||'').join(' ').slice(0,900).trim()}return ''})()";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private WebView site;
    private TextView output;
    private Translator local;
    private boolean active,loaded,waiting,gemini,direct;
    private String previous="",key,endpoint,game;
    private int generation;
    protected void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);
        root.setBackgroundColor(0xff111114);Play.safeArea(root);setContentView(root);
        LinearLayout bar=new LinearLayout(this);root.addView(bar);
        Button done=new Button(this);done.setText("×");done.setContentDescription("Đóng");bar.addView(done);
        done.setOnClickListener(v->finish());
        EditText url=new EditText(this);url.setHint("https://…");url.setSingleLine(true);
        bar.addView(url,new LinearLayout.LayoutParams(0,-2,1));
        Button open=new Button(this);open.setText("Mở");bar.addView(open);
        SharedPreferences settings=SettingsPanel.prefs(this);
        gemini=settings.getBoolean("gemini",false);
        endpoint=settings.getString("server","");game=settings.getString("game","default");
        EditText token=new EditText(this);token.setSaveEnabled(false);token.setInputType(129);
        token.setHint("Mã Companion cho Gemini");token.setSingleLine(true);
        direct=gemini&&Gemini.has(this);
        if(gemini&&!direct)root.addView(token);
        TextView note=new TextView(this);
        note.setText((direct?"Gửi phụ đề trực tiếp tới Google Gemini. ":gemini?"Gemini gửi phụ đề tới Companion. ":"Dịch máy. ")+"Bật phụ đề Anh trên video HTML5. Không đọc chữ trong ảnh hoặc khung nhúng khác trang.");
        note.setPadding(20,12,20,12);root.addView(note);
        site=new WebView(this);
        site.getSettings().setJavaScriptEnabled(true);
        site.getSettings().setAllowFileAccess(false);site.getSettings().setAllowContentAccess(false);
        site.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        site.setWebViewClient(new WebViewClient(){
            public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
                return !"https".equals(request.getUrl().getScheme());
            }
        });
        root.addView(site,new LinearLayout.LayoutParams(-1,0,1));
        output=new CaptionView(this);output.setMaxLines(4);
        output.setMinHeight(160);root.addView(output);
        open.setOnClickListener(v->{
            Uri target=Uri.parse(url.getText().toString().trim());
            if(!secure(target)){url.setError("Cần địa chỉ HTTPS");return;}
            if(gemini&&!direct&&(!secure(Uri.parse(endpoint))||token.length()<24)){
                output.setText("Kiểm tra địa chỉ trong Cách dịch và mã Companion");return;
            }
            key=token.getText().toString();
            generation++;previous="";output.setText("");site.loadUrl(target.toString());
            if(gemini){loaded=true;return;}
            if(local==null)local=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage("en").setTargetLanguage("vi").build());
            local.downloadModelIfNeeded(new DownloadConditions.Builder().build()).addOnCompleteListener(t->{
                loaded=t.isSuccessful();if(!loaded)output.setText("Chưa tải được gói dịch Anh → Việt");
            });
        });
    }
    private boolean secure(Uri u){return "https".equals(u.getScheme())&&u.getHost()!=null&&u.getUserInfo()==null;}
    private final Runnable tick=new Runnable(){
        public void run(){
            if(!active)return;
            ui.postDelayed(this,400);
            if(loaded&&!waiting)site.evaluateJavascript(READ,value->{
                if(!active||waiting||value==null)return;
                try{
                    Object s=new JSONTokener(value).nextValue();
                    if(!(s instanceof String))return;
                    String line=(String)s;
                    if(line.length()>900||line.equals(previous))return;
                    previous=line;
                    if(line.isEmpty()){output.setText("");return;}
                    waiting=true;int id=++generation;
                    if(gemini)worker.execute(()->remote(line,id));
                    else local.translate(line).addOnCompleteListener(t->display(id,t.isSuccessful()?t.getResult():line,t.isSuccessful()));
                }catch(JSONException ignored){}
            });
        }
    };
    private void display(int id,String text,boolean translated){
        waiting=false;
        if(id!=generation)return;
        output.setText(text);
        if(translated)TvSender.send(this,text);
    }
    private void remote(String line,int id){
        HttpsURLConnection c=null;
        try{
            if(direct){
                String translated=Gemini.translate(this,line,game,SettingsPanel.prefs(this).getString("style."+game,"natural"));
                ui.post(()->display(id,translated,true));
                return;
            }
            c=(HttpsURLConnection)new URL(new URL(endpoint),"/v1/cue").openConnection();
            c.setConnectTimeout(3000);c.setReadTimeout(5000);c.setInstanceFollowRedirects(false);
            c.setDoOutput(true);c.setRequestMethod("POST");c.setRequestProperty("Content-Type","application/json");
            c.setRequestProperty("Authorization","Bearer "+key);
            JSONObject body=new JSONObject().put("seq",id).put("data",line).put("engine","gemini").put("game",game);
            String style=SettingsPanel.prefs(this).getString("style."+game,"natural");
            body.put("style",style);
            if("custom".equals(style))body.put("custom_prompt",SettingsPanel.prefs(this).getString("prompt."+game,""));
            try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}
            try(InputStream in=c.getInputStream()){
                ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;
                while((n=in.read(buf))!=-1){if(b.size()+n>65536)throw new IOException();b.write(buf,0,n);}
                String text=new JSONObject(b.toString("UTF-8")).getString("text");
                ui.post(()->display(id,text,true));
            }
        }catch(Exception error){ui.post(()->display(id,"Gemini không khả dụng",false));}
        finally{if(c!=null)c.disconnect();}
    }
    protected void onResume(){super.onResume();active=true;site.onResume();ui.post(tick);}
    protected void onPause(){active=false;ui.removeCallbacks(tick);site.onPause();super.onPause();}
    protected void onDestroy(){generation++;site.destroy();worker.shutdownNow();if(local!=null)local.close();super.onDestroy();}
}
