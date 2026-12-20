package vn.hgh;

import android.media.*;
import android.util.Base64;
import android.widget.*;
import android.view.Gravity;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import java.nio.ByteBuffer;
import java.io.*;
import org.json.JSONObject;

final class Spoken {
    final Play owner;
    final URL url;
    final String key,language,preset,game;
    final boolean textMode,direct;
    final float speed;
    final boolean readAloud,emotion;
    final int historySize,hold;
    final String style,cast;
    private final java.util.ArrayDeque<String> history=new java.util.ArrayDeque<>();
    private String pending;
    private LiveText target;
    final TextView caption;
    final ByteBuffer pcm=ByteBuffer.allocateDirect(128000);
    volatile boolean sending,closed;
    volatile HttpsURLConnection active;
    MediaPlayer player;
    volatile int seq;
    Spoken(Play owner,FrameLayout parent,String host,String token,String language,String preset,String game,boolean textMode,boolean direct)throws Exception{
        android.content.SharedPreferences prefs=SettingsPanel.prefs(owner);
        this.direct=textMode&&direct;
        readAloud=owner.voice.isChecked()||preset!=null;
        emotion=prefs.getBoolean("emotion",false);
        historySize=prefs.getInt("context",0);
        hold=prefs.getBoolean("hold",true)?1000*prefs.getInt("seconds",4):2000;
        style=prefs.getString("style."+game,"natural");
        cast=prefs.getString("cast."+game,"{}");
        this.game=game;this.textMode=textMode;this.speed=owner.voiceSpeed();
        this.owner=owner;this.key=token;this.language=language;this.preset=preset;
        if(this.direct){url=null;caption=null;return;}
        url=new URL(new URL(host),"/v1/cue");
        if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||key.length()<24)throw new IllegalArgumentException();
        if(textMode){caption=null;return;}
        caption=new CaptionView(owner);
        caption.setText("Đang chờ thoại từ game…");caption.setMaxLines(4);caption.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM);
        p.bottomMargin=45;parent.addView(caption,p);
    }
    void poll(long ptr){
        if(textMode||sending||closed)return;
        pcm.clear();int size=Play.read(ptr,2,pcm);
        if(size<=0)return;
        byte[] bytes=new byte[size];pcm.get(bytes);
        sending=true;int current=++seq;
        new Thread(()->send(Base64.encodeToString(bytes,Base64.NO_WRAP),current)).start();
    }
    // OCR keeps scanning while one request runs. Keep only the latest pending cue.
    void submit(String line,LiveText output){
        target=output;
        pending=line;
        seq++;
        startPending();
    }
    private void startPending(){
        if(sending||closed||pending==null)return;
        String line=pending;
        int current=seq;
        pending=null;
        sending=true;
        new Thread(()->send(line,current)).start();
    }
    private void send(String input,int current){
        try{
            if(closed||current!=seq)return;
            if(direct){
                String text="vi".equals(language)?input:Gemini.translate(owner.getApplicationContext(),input,game,style);
                if(text==null||text.trim().isEmpty())throw new IOException();
                owner.runOnUiThread(()->{
                    if(closed||seq!=current)return;
                    target.display(text);
                    if(readAloud)owner.speakFallback(text,input);
                });
                return;
            }
            byte[] payload=new JSONObject().put("seq",current).put("kind",textMode?"text":"pcm").put("game",game).put("source",language)
                .put("engine","gemini").put("style",style).put("custom_prompt","custom".equals(style)?SettingsPanel.prefs(owner).getString("prompt."+game,""):"").put("emotion",emotion)
                .put("context",new org.json.JSONArray(history)).put("cast",new JSONObject(cast))
                .put("voice",preset).put("speed",speed).put("data",input).toString().getBytes("UTF-8");
            HttpsURLConnection conn=(HttpsURLConnection)url.openConnection();
            active=conn;if(closed)return;
            JSONObject result=request(conn,key,payload,textMode);
            if(result.getInt("seq")!=current)throw new IOException();
            String text=result.getString("text");
            if(textMode&&historySize>0&&!closed&&current==seq){
                history.addLast(input.substring(0,Math.min(250,input.length())));
                while(history.size()>historySize)history.removeFirst();
            }
            byte[] wav=result.has("wav")?Base64.decode(result.getString("wav"),Base64.DEFAULT):null;
            owner.runOnUiThread(()->{
                if(closed||seq!=current)return;
                if(textMode)target.display(text);else {caption.setText(text);TvSender.send(owner,text);}
                if(player!=null){player.release();player=null;owner.duck=false;}
                if(owner.fallback!=null)owner.fallback.stop();
                if(wav!=null)play(wav,text);
                else if(readAloud)owner.speakFallback(text,input);
                if(!textMode)caption.postDelayed(()->{if(!closed&&seq==current)caption.setText("");},hold);
            });
        }catch(Exception e){
            owner.runOnUiThread(()->{
                if(closed||seq!=current)return;
                if(textMode)target.local(input,current);
                else caption.setText("Companion không khả dụng · thử lại ở câu sau");
            });
        }finally{
            if(active!=null)active.disconnect();
            active=null;
            if(textMode)owner.runOnUiThread(()->{sending=false;startPending();});
            else sending=false;
        }
    }
    static JSONObject request(HttpsURLConnection conn,String key,byte[] payload,boolean textMode)throws Exception{
            conn.setInstanceFollowRedirects(false);conn.setDoOutput(true);conn.setUseCaches(false);
            conn.setRequestMethod("POST");conn.setConnectTimeout(textMode?2000:4000);conn.setReadTimeout(textMode?4500:15000);
            conn.setRequestProperty("Authorization","Bearer "+key);conn.setRequestProperty("Content-Type","application/json");
            try(OutputStream stream=conn.getOutputStream()){stream.write(payload);}
            if(conn.getResponseCode()!=200)throw new IOException();
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(InputStream in=conn.getInputStream()){
                byte[] block=new byte[8192];int n;
                while((n=in.read(block))>0){
                    if(out.size()+n>5500000)throw new IOException();
                    out.write(block,0,n);
                }
            }
            return new JSONObject(out.toString("UTF-8"));
    }
    static MediaDataSource source(byte[] data){
            return new MediaDataSource(){
                public long getSize(){return data.length;}
                public void close(){}
                public int readAt(long pos,byte[] dest,int offset,int count){
                    if(pos<0||pos>=data.length)return -1;
                    int size=Math.min(count,data.length-(int)pos);
                    System.arraycopy(data,(int)pos,dest,offset,size);return size;
                }
            };
    }
    void play(byte[] data,String text){
        if(player!=null)player.release();
        owner.duck=false;
        try{
            player=new MediaPlayer();
            player.setDataSource(source(data));
            player.setOnPreparedListener(p->{if(!closed&&p==player){owner.duck=true;p.start();}});
            player.setOnCompletionListener(p->owner.duck=false);
            player.setOnErrorListener((p,a,b)->{if(!closed&&player==p){owner.duck=false;owner.speakFallback(text);}return true;});
            player.prepareAsync();
        }catch(Exception e){owner.duck=false;owner.speakFallback(text);}
    }
    void close(){closed=true;if(active!=null){HttpsURLConnection c=active;if(c!=null)new Thread(c::disconnect).start();}if(player!=null)player.release();owner.duck=false;}
}
