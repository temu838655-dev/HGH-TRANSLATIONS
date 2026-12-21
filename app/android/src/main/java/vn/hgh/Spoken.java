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
    final String key,language,preset;
    final TextView caption;
    final ByteBuffer pcm=ByteBuffer.allocateDirect(128000);
    volatile boolean sending,closed;
    volatile HttpsURLConnection active;
    MediaPlayer player;
    int seq;
    Spoken(Play owner,FrameLayout parent,String host,String token,String language,String preset)throws Exception{
        this.owner=owner;this.key=token;this.language=language;this.preset=preset;
        url=new URL(new URL(host),"/v1/cue");
        if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||key.length()<24)throw new IllegalArgumentException();
        caption=new TextView(owner);caption.setTextColor(-1);caption.setTextSize(18);caption.setBackgroundColor(0xb0000000);
        caption.setText("Đang chờ thoại từ game…");caption.setMaxLines(4);caption.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM);
        p.bottomMargin=45;parent.addView(caption,p);
    }
    void poll(long ptr){
        if(sending||closed)return;
        pcm.clear();int size=Play.read(ptr,2,pcm);
        if(size<=0)return;
        byte[] bytes=new byte[size];pcm.get(bytes);
        sending=true;int current=++seq;
        new Thread(()->send(bytes,current)).start();
    }
    void send(byte[] bytes,int current){
        try{
            byte[] payload=new JSONObject().put("seq",current).put("kind","pcm").put("source",language)
                .put("voice",preset).put("data",Base64.encodeToString(bytes,Base64.NO_WRAP)).toString().getBytes("UTF-8");
            HttpsURLConnection conn=(HttpsURLConnection)url.openConnection();
            active=conn;if(closed)return;
            conn.setInstanceFollowRedirects(false);conn.setDoOutput(true);conn.setUseCaches(false);
            conn.setRequestMethod("POST");conn.setConnectTimeout(4000);conn.setReadTimeout(15000);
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
            JSONObject result=new JSONObject(out.toString("UTF-8"));
            if(result.getInt("seq")!=current)return;
            String text=result.getString("text");
            byte[] wav=result.has("wav")?Base64.decode(result.getString("wav"),Base64.DEFAULT):null;
            owner.runOnUiThread(()->{
                if(closed||seq!=current)return;
                caption.setText(text);
                owner.tvCaption(text);
                if(wav!=null)play(wav);
                else if(preset!=null)owner.speakFallback(text);
                caption.postDelayed(()->{if(!closed&&seq==current)caption.setText("");},6000);
            });
        }catch(Exception e){
            owner.runOnUiThread(()->{if(!closed)caption.setText("Companion không khả dụng · thử lại ở câu sau");});
        }finally{ if(active!=null)active.disconnect();active=null;sending=false; }
    }
    void play(byte[] data){
        if(player!=null)player.release();
        owner.duck=false;
        try{
            player=new MediaPlayer();
            player.setDataSource(new MediaDataSource(){
                public long getSize(){return data.length;}
                public void close(){}
                public int readAt(long pos,byte[] dest,int offset,int count){
                    if(pos<0||pos>=data.length)return -1;
                    int size=Math.min(count,data.length-(int)pos);
                    System.arraycopy(data,(int)pos,dest,offset,size);return size;
                }
            });
            player.setOnPreparedListener(p->{if(!closed&&p==player){owner.duck=true;p.start();}});
            player.setOnCompletionListener(p->owner.duck=false);
            player.setOnErrorListener((p,a,b)->{owner.duck=false;return true;});
            player.prepareAsync();
        }catch(Exception e){owner.duck=false;}
    }
    void close(){closed=true;if(active!=null){HttpsURLConnection c=active;if(c!=null)new Thread(c::disconnect).start();}if(player!=null)player.release();owner.duck=false;}
}
