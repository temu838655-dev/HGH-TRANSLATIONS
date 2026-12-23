package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.*;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Optional direct OpenAI-compatible Vietnamese speech endpoint, independent of translation. */
final class ViNeu {
    private static final String ALIAS="hgh.vieneu.direct.v1";
    private static SharedPreferences prefs(Context context){return context.getSharedPreferences(ALIAS,Context.MODE_PRIVATE);}
    static String url(Context context){return prefs(context).getString("url","");}
    private static KeyStore store()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);return ks;
    }
    private static byte[] bytes(String value){return value.getBytes(StandardCharsets.UTF_8);}
    static synchronized void clear(Context context)throws Exception{
        if(!prefs(context).edit().clear().commit())throw new IOException();
        store().deleteEntry(ALIAS);
    }
    static synchronized void save(Context context,String url,String key)throws Exception{
        URI uri=new URI(url);
        if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||
                uri.getQuery()!=null||uri.getFragment()!=null||uri.getPath().isEmpty()||
                !key.matches("[!-~]{0,512}"))throw new IllegalArgumentException();
        KeyStore ks=store();
        if(!ks.containsAlias(ALIAS)){
            KeyGenerator generator=KeyGenerator.getInstance("AES","AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            generator.generateKey();
        }
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,ks.getKey(ALIAS,null));
        cipher.updateAAD(bytes(url));
        String encrypted=Base64.encodeToString(cipher.doFinal(bytes(key)),Base64.NO_WRAP);
        if(!prefs(context).edit().putString("url",url).putString("data",encrypted)
                .putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)).commit())throw new IOException();
    }
    private static synchronized String key(Context context,String url)throws Exception{
        SharedPreferences p=prefs(context);
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,store().getKey(ALIAS,null),
                new GCMParameterSpec(128,Base64.decode(p.getString("iv",""),Base64.NO_WRAP)));
        c.updateAAD(bytes(url));
        return new String(c.doFinal(Base64.decode(p.getString("data",""),Base64.NO_WRAP)),StandardCharsets.UTF_8);
    }
    static byte[] render(Context context,String line,String voice,float speed)throws Exception{
        return render(context,line,voice,speed,"neutral");
    }
    static byte[] render(Context context,String line,String voice,float speed,String emotion)throws Exception{
        String url=url(context);
        if(!url.startsWith("https://")||line.length()>1000)throw new IOException();
        String token=key(context,url);
        HttpsURLConnection conn=(HttpsURLConnection)new URL(url).openConnection();
        try{
            conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);
            conn.setConnectTimeout(1200);conn.setReadTimeout(3000);
            conn.setDoOutput(true);conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type","application/json; charset=utf-8");
            if(!token.isEmpty())conn.setRequestProperty("Authorization","Bearer "+token);
            JSONObject data=new JSONObject().put("model","vieneu-v3-turbo").put("voice",voice)
                    .put("input",line).put("speed",speed).put("response_format","wav");
            if(emotion!=null&&!emotion.isEmpty()&&!"neutral".equals(emotion)){
                data.put("emotion",emotion).put("style",emotion);
            }
            try(OutputStream out=conn.getOutputStream()){out.write(bytes(data.toString()));}
            if(conn.getResponseCode()!=200)throw new IOException();
            ByteArrayOutputStream audio=new ByteArrayOutputStream();
            try(InputStream in=conn.getInputStream()){
                byte[] buffer=new byte[8192];int n;
                while((n=in.read(buffer))!=-1){
                    if(audio.size()+n>4000000)throw new IOException();
                    audio.write(buffer,0,n);
                }
            }
            byte[] wav=audio.toByteArray();
            if(wav.length<44||!"RIFF".equals(new String(wav,0,4,StandardCharsets.US_ASCII))
                    ||!"WAVE".equals(new String(wav,8,4,StandardCharsets.US_ASCII)))throw new IOException();
            return wav;
        }finally{conn.disconnect();}
    }
}
