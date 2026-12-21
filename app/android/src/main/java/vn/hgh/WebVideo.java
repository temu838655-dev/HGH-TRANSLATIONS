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
import org.json.*;
import java.util.concurrent.*;

public final class WebVideo extends Activity {
    private static final String READ="(()=>{for(const v of document.querySelectorAll('video')){for(const t of v.textTracks)if(['subtitles','captions'].includes(t.kind)&&t.mode==='showing')return Array.from(t.activeCues||[],c=>c.text||'').join(' ').slice(0,900).trim()}return ''})()";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private WebView site;
    private TextView output;
    private Translator local;
    private boolean active,loaded,waiting,gemini;
    private String previous="",game;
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
        game=settings.getString("game","default");
        TextView note=new TextView(this);
        note.setText((gemini?"Gửi phụ đề trực tiếp tới Google Gemini. ":"Dịch máy. ")+"Bật phụ đề Anh trên video HTML5. Không đọc chữ trong ảnh hoặc khung nhúng khác trang.");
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
            if(gemini&&!Gemini.has(this)){
                output.setText("Thêm khóa Gemini hoặc chọn Dịch máy trong Cách dịch.");return;
            }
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
        try{
            String translated=Gemini.translate(this,line,game,SettingsPanel.prefs(this).getString("style."+game,"natural"));
            ui.post(()->display(id,translated,true));
        }catch(Exception error){ui.post(()->display(id,"Gemini không khả dụng",false));}
    }
    protected void onResume(){super.onResume();active=true;site.onResume();ui.post(tick);}
    protected void onPause(){active=false;ui.removeCallbacks(tick);site.onPause();super.onPause();}
    protected void onDestroy(){generation++;site.destroy();worker.shutdownNow();if(local!=null)local.close();super.onDestroy();}
}
