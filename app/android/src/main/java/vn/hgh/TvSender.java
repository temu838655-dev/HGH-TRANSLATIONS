package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.io.*;
import java.net.URI;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** One in-memory pairing. Never save the Companion bearer or the TV session. */
final class TvSender {
    interface Report { void show(String message); }
    private static final Handler ui=new Handler(Looper.getMainLooper());
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static volatile TvSender connected;
    private static boolean pairing;
    private static final class Expired extends IOException {}
    private final String base,session;
    private boolean sending;
    private JSONObject pending;
    private TvSender(String base,String session){this.base=base;this.session=session;}
    static String address(){return connected==null?"":connected.base;}
    static String origin(String raw)throws Exception{
        URI uri=new URI(raw.trim());
        if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||
                uri.getQuery()!=null||uri.getFragment()!=null||
                !(uri.getPath().isEmpty()||"/".equals(uri.getPath())))throw new IOException();
        return "https://"+uri.getRawAuthority();
    }
    static void pair(String host,String key,String code,Report report){
        if(pairing||connected!=null){report.show("Đang ghép hoặc đã kết nối. Hãy ngắt trước khi ghép lại.");return;}
        if(!code.matches("[0-9]{8}")||key.length()<24||key.contains("\r")||key.contains("\n")){
            report.show("Cần mã TV 8 số và mã Companion hợp lệ.");return;
        }
        final String base;
        try{base=origin(host);}catch(Exception e){report.show("Nhập địa chỉ HTTPS gốc, không thêm /tv/pair.");return;}
        pairing=true;
        report.show("Đang ghép TV…");
        worker.execute(()->{
            try{
                String response=post(base,"/tv/pair",key,new JSONObject().put("code",code));
                String token=new JSONObject(response).getString("session");
                if(token.isEmpty()||token.contains("\r")||token.contains("\n"))throw new IOException();
                ui.post(()->{
                    pairing=false;
                    connected=new TvSender(base,token);
                    report.show("Đã kết nối TV · "+base);
                });
            }catch(Exception e){
                ui.post(()->{pairing=false;report.show("Ghép thất bại. Kiểm tra máy chủ, mã Companion và mã TV.");});
            }
        });
    }
    static void disconnect(Report report){
        TvSender tv=connected;
        if(tv==null){report.show(pairing?"Đang ghép TV…":"Chưa kết nối TV.");return;}
        connected=null;
        report.show("Đã dừng gửi phụ đề.");
        worker.execute(()->{
            try{
                post(tv.base,"/tv/disconnect",tv.session,new JSONObject());
                ui.post(()->report.show("Đã ngắt kết nối TV."));
            }catch(Exception e){ui.post(()->report.show("Đã ngắt trên máy. Đóng trang TV để kết thúc phiên."));}
        });
    }
    static JSONObject payload(SharedPreferences p,String text)throws Exception{
        JSONObject style=new JSONObject()
                .put("size",Math.max(50,Math.min(200,p.getInt("size",100))))
                .put("color",String.format(Locale.ROOT,"#%06X",CaptionView.color(p,"captionColor",0)&0xffffff))
                .put("outline",String.format(Locale.ROOT,"#%06X",CaptionView.color(p,"captionEdge",1)&0xffffff))
                .put("width",Math.max(0,Math.min(8,p.getInt("captionStroke",1))));
        if(text.codePointCount(0,text.length())>4096)text=text.substring(0,text.offsetByCodePoints(0,4096));
        return new JSONObject().put("text",text).put("style",style);
    }
    static void test(Context context,Report report){
        TvSender tv=connected;
        if(tv==null){report.show("Hãy ghép TV trước.");return;}
        SharedPreferences p=SettingsPanel.prefs(context);
        report.show("Đang gửi thử…");
        worker.execute(()->{
            if(tv!=connected)return;
            try{
                post(tv.base,"/tv/caption",tv.session,payload(p,"Xin chào! Phụ đề tiếng Việt đã sẵn sàng."));
                ui.post(()->{if(tv==connected)report.show("Đã gửi câu thử. Kiểm tra màn hình TV.");});
            }catch(Exception e){ui.post(()->{if(tv==connected)report.show("Không gửi được. Kiểm tra mạng hoặc ghép lại.");});}
        });
    }
    static void send(Context context,String text){
        TvSender tv=connected;
        if(tv==null||text==null||text.trim().isEmpty())return;
        synchronized(tv){
            try{tv.pending=payload(SettingsPanel.prefs(context),text);}catch(Exception e){return;}
            if(tv.sending)return;
            tv.sending=true;
            worker.execute(tv::flush);
        }
    }
    private void flush(){
        JSONObject message;
        synchronized(this){message=pending;pending=null;}
        if(this==connected)try{post(base,"/tv/caption",session,message);}
        catch(Expired e){ui.post(()->{if(connected==this)connected=null;});}
        catch(IOException ignored){}
        synchronized(this){
            if(pending!=null&&this==connected)worker.execute(this::flush);else sending=false;
        }
    }
    private static String post(String base,String path,String token,JSONObject body)throws IOException{
        HttpsURLConnection conn=(HttpsURLConnection)new URL(base+path).openConnection();
        try{
            conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);
            conn.setDoOutput(true);conn.setRequestMethod("POST");
            conn.setConnectTimeout(2500);conn.setReadTimeout(3000);
            conn.setRequestProperty("Authorization","Bearer "+token);
            conn.setRequestProperty("Content-Type","application/json");
            try(OutputStream out=conn.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}
            int status=conn.getResponseCode();
            if(status==401)throw new Expired();
            if(status<200||status>=300)throw new IOException();
            if(status==204)return "";
            try(InputStream in=conn.getInputStream()){
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                byte[] buf=new byte[2048];int n;
                while((n=in.read(buf))!=-1){
                    if(data.size()+n>16384)throw new IOException();
                    data.write(buf,0,n);
                }
                return data.toString("UTF-8");
            }
        }finally{conn.disconnect();}
    }
}
