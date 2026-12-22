package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.*;
import java.net.URL;
import java.net.URLEncoder;
import java.security.KeyStore;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

// Public-client device authorization. Only the refresh grant survives this activity.
final class XboxLogin {
    interface Listener { void update(String status,String code,boolean pending,boolean signedIn); }
    private static final String BASE="https://login.microsoftonline.com/consumers/oauth2/v2.0/";
    private static final String SCOPE="XboxLive.signin offline_access";
    private static final String ALIAS="hgh.xbox.microsoft";
    private final Xbox owner;
    private final Listener listener;
    private final SharedPreferences prefs;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Future<?> job;
    private volatile int generation;
    XboxLogin(Xbox activity,Listener listener){
        owner=activity;this.listener=listener;
        prefs=activity.getSharedPreferences("microsoft",Context.MODE_PRIVATE);
    }
    static boolean valid(String id){
        return id.matches("(?i)[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}");
    }
    String client(){
        return BuildConfig.XBOX_CLIENT_ID.isEmpty()?prefs.getString("id",""):BuildConfig.XBOX_CLIENT_ID;
    }
    String transfer(String id)throws Exception{
        if(!valid(id)||!saved()||!client().equals(id))throw new IOException();
        JSONObject result=post("transfer",id,"scope","service::http://Passport.NET/purpose::PURPOSE_XBOX_CLOUD_CONSOLE_TRANSFER_TOKEN",
                "grant_type","refresh_token","refresh_token",decrypt(id));
        if(result.has("error")||result.optString("access_token").isEmpty())throw new IOException();
        return result.getString("access_token");
    }
    boolean saved(){return prefs.contains("grant")&&client().equals(prefs.getString("id",""));}
    private void update(int ticket,String status,String code,boolean pending,boolean signedIn){
        owner.runOnUiThread(()->{
            if(ticket==generation&&!owner.isDestroyed())listener.update(status,code,pending,signedIn);
        });
    }
    void cancel(){
        generation++;
        if(job!=null)job.cancel(true);
    }
    void logout(){
        cancel();
        prefs.edit().remove("grant").remove("iv").apply();
        worker.execute(()->{
            try{KeyStore ks=store();ks.deleteEntry(ALIAS);}catch(Exception ignored){}
        });
        listener.update("Đã đăng xuất khỏi ứng dụng.","",false,false);
    }
    void close(){cancel();worker.shutdown();}
    void start(String id,boolean refresh){
        if(!valid(id))throw new IllegalArgumentException();
        cancel();
        int ticket=generation;
        listener.update(refresh?"Đang kiểm tra phiên…":"Đang xin mã từ Microsoft…","",true,false);
        job=worker.submit(()->{
            try{
                JSONObject result;
                String old=null;
                if(refresh){
                    old=decrypt(id);
                    result=post("token",id,"grant_type","refresh_token","refresh_token",old,"scope",SCOPE);
                }else{
                    JSONObject device=post("devicecode",id,"scope",SCOPE);
                    if(device.has("error")){
                        update(ticket,"Microsoft từ chối yêu cầu. Kiểm tra Client ID, public client và quyền Xbox Live.","",false,false);
                        return;
                    }
                    String code=device.getString("user_code"),secret=device.getString("device_code");
                    long deadline=SystemClock.elapsedRealtime()+Math.min(900,device.getInt("expires_in"))*1000L;
                    long wait=Math.max(5,device.optInt("interval",5))*1000L;
                    update(ticket,"Trên thiết bị khác, mở microsoft.com/devicelogin và nhập mã sau. Xác nhận đúng ứng dụng của bạn.",code,true,false);
                    while(true){
                        long left=deadline-SystemClock.elapsedRealtime();
                        if(left<=0)throw new TimeoutException();
                        Thread.sleep(Math.min(wait,left));
                        if(ticket!=generation)return;
                        if(SystemClock.elapsedRealtime()>=deadline)throw new TimeoutException();
                        result=post("token",id,"grant_type","urn:ietf:params:oauth:grant-type:device_code","device_code",secret);
                        if(SystemClock.elapsedRealtime()>=deadline)throw new TimeoutException();
                        String error=result.optString("error");
                        if("slow_down".equals(error))wait+=5000;
                        else if(!"authorization_pending".equals(error))break;
                    }
                }
                if(ticket!=generation)return;
                if(result.optString("access_token").isEmpty()){
                    boolean invalid=refresh&&"invalid_grant".equals(result.optString("error"));
                    owner.runOnUiThread(()->{
                        if(ticket!=generation)return;
                        if(invalid)prefs.edit().remove("grant").remove("iv").apply();
                        listener.update("Phiên hết hạn hoặc chưa được cấp quyền. Hãy lấy mã mới.","",false,false);
                    });
                    return;
                }
                String access=result.getString("access_token");
                String token=result.optString("refresh_token",old);
                if(token==null||token.isEmpty()){
                    owner.runOnUiThread(()->{
                        if(ticket!=generation)return;
                        listener.update("Đã đăng nhập · chỉ phiên này.","",false,true);
                        owner.authorized(id,access);
                    });
                    return;
                }
                Cipher cipher=crypt(Cipher.ENCRYPT_MODE,id,null);
                String data=Base64.encodeToString(cipher.doFinal(token.getBytes("UTF-8")),Base64.NO_WRAP);
                String iv=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP);
                owner.runOnUiThread(()->{
                    if(ticket!=generation)return;
                    prefs.edit().putString("id",id).putString("grant",data).putString("iv",iv).apply();
                    listener.update("Đã đăng nhập Microsoft.","",false,true);
                    owner.authorized(id,access);
                });
            }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
            catch(TimeoutException e){update(ticket,"Mã đã hết hạn. Hãy lấy mã mới.","",false,false);}
            catch(Exception e){update(ticket,"Không thể xác thực. Kiểm tra mạng hoặc đăng nhập lại.","",false,false);}
        });
    }
    private static KeyStore store()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        return ks;
    }
    private static Cipher crypt(int mode,String id,byte[] iv)throws Exception{
        KeyStore ks=store();
        if(!ks.containsAlias(ALIAS)&&mode==Cipher.ENCRYPT_MODE){
            KeyGenerator generator=KeyGenerator.getInstance("AES","AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            generator.generateKey();
        }
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        if(iv==null)cipher.init(mode,ks.getKey(ALIAS,null));
        else cipher.init(mode,ks.getKey(ALIAS,null),new GCMParameterSpec(128,iv));
        cipher.updateAAD(id.getBytes("UTF-8"));
        return cipher;
    }
    private String decrypt(String id)throws Exception{
        Cipher cipher=crypt(Cipher.DECRYPT_MODE,id,Base64.decode(prefs.getString("iv",""),Base64.DEFAULT));
        return new String(cipher.doFinal(Base64.decode(prefs.getString("grant",""),Base64.DEFAULT)),"UTF-8");
    }
    private static JSONObject post(String endpoint,String id,String...pairs)throws Exception{
        StringBuilder body=new StringBuilder("client_id=").append(id);
        for(int i=0;i<pairs.length;i+=2)body.append('&').append(pairs[i]).append('=').append(URLEncoder.encode(pairs[i+1],"UTF-8"));
        HttpsURLConnection c=(HttpsURLConnection)new URL("transfer".equals(endpoint)?"https://login.live.com/oauth20_token.srf":BASE+endpoint).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setRequestMethod("POST");c.setDoOutput(true);c.setReadTimeout(10000);c.setConnectTimeout(5000);
            c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
            try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}
            int status=c.getResponseCode();
            if(status!=200&&status!=400&&status!=401)throw new IOException();
            try(InputStream in=status==200?c.getInputStream():c.getErrorStream()){
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] block=new byte[2048];
                int n;
                while((n=in.read(block))!=-1){
                    if(bytes.size()+n>65536)throw new IOException();
                    bytes.write(block,0,n);
                }
                return new JSONObject(bytes.toString("UTF-8"));
            }
        }finally{c.disconnect();}
    }
}
