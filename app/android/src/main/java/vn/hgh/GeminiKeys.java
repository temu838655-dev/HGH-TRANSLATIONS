package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** One store shared by translation, character lookup and all players. Network I/O never holds its monitor. */
final class GeminiKeys {
    static final int MAX=8;
    private final String alias;
    private final SharedPreferences prefs;
    private static GeminiKeys shared,openAIKeys,elevenKeys,groqKeys,githubKeys;
    static synchronized GeminiKeys openAI(Context c){
        if(openAIKeys==null)openAIKeys=new GeminiKeys(c.getApplicationContext(),"hgh.openai.personal.v1");
        return openAIKeys;
    }
    static synchronized GeminiKeys elevenLabs(Context c){
        if(elevenKeys==null)elevenKeys=new GeminiKeys(c.getApplicationContext(),"hgh.elevenlabs.personal.v1");
        return elevenKeys;
    }
    static synchronized GeminiKeys groq(Context c){
        if(groqKeys==null)groqKeys=new GeminiKeys(c.getApplicationContext(),"hgh.groq.personal.v1");
        return groqKeys;
    }
    static synchronized GeminiKeys github(Context c){
        if(githubKeys==null)githubKeys=new GeminiKeys(c.getApplicationContext(),"hgh.github.sync.v1");
        return githubKeys;
    }
    static synchronized GeminiKeys get(Context c){
        if(shared==null)shared=new GeminiKeys(c.getApplicationContext(),"hgh.gemini.personal.v1");
        return shared;
    }
    GeminiKeys(Context context,String alias){
        this.alias=alias;
        prefs=context.getSharedPreferences(alias,Context.MODE_PRIVATE);
    }
    boolean has(){return prefs.contains("encrypted")||!prefs.getString("ids","").isEmpty();}
    private KeyStore store()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        return ks;
    }
    // Version 1 used unprefixed "encrypted" and "nonce". Keep that sealed
    // record in place as slot zero, including if the first update is a removal.
    private List<String> ids(){
        List<String> ids=new ArrayList<>();
        if(prefs.contains("encrypted"))ids.add("");
        String extra=prefs.getString("ids","");
        if(!extra.isEmpty())ids.addAll(Arrays.asList(extra.split(",")));
        return ids;
    }
    private static String encodedIds(List<String> ids){
        List<String> extras=new ArrayList<>(ids);
        extras.remove("");
        return String.join(",",extras);
    }
    private String read(String id)throws Exception{
        Cipher aes=Cipher.getInstance("AES/GCM/NoPadding");
        byte[] iv=Base64.decode(prefs.getString(id+"nonce",""),Base64.NO_WRAP);
        aes.init(Cipher.DECRYPT_MODE,store().getKey(alias,null),new GCMParameterSpec(128,iv));
        if(!id.isEmpty())aes.updateAAD(id.getBytes(StandardCharsets.UTF_8));
        byte[] encrypted=Base64.decode(prefs.getString(id+"encrypted",""),Base64.NO_WRAP);
        return new String(aes.doFinal(encrypted),StandardCharsets.UTF_8);
    }
    static String normalize(String raw){
        if(raw==null)return "";
        String key=raw.replaceAll("[\\p{Cf}\\u00A0\\uFEFF]","").trim();
        key=stripQuotes(key);
        key=key.replaceFirst("(?i)^(?:bearer\\s+|(?:gemini|google|openai|groq|elevenlabs)?[\\s_]*(?:api[\\s_]*key|khóa[\\s_]*api)\\s*[:=]\\s*)","").trim();
        return stripQuotes(key);
    }
    private static String stripQuotes(String value){
        while(value.length()>=2){
            char a=value.charAt(0),b=value.charAt(value.length()-1);
            if((a=='"'&&b=='"')||(a=='\''&&b=='\'')||(a=='`'&&b=='`')||(a=='\u201C'&&b=='\u201D')||(a=='\u2018'&&b=='\u2019'))
                value=value.substring(1,value.length()-1).trim();
            else break;
        }
        return value;
    }
    static boolean validFormat(String key){
        return key!=null&&!key.contains("://")&&key.matches("[!-~]{16,512}");
    }
    synchronized boolean add(String value)throws Exception{
        value=normalize(value);
        if(!validFormat(value))throw new IllegalArgumentException();
        List<String> ids=ids();
        for(String id:ids){
            try{if(read(id).equals(value))return false;}
            catch(Exception ignored){}
        }
        if(ids.size()>=MAX)throw new IllegalStateException();
        KeyStore ks=store();
        if(!ks.containsAlias(alias)){
            KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            gen.generateKey();
        }
        String id=UUID.randomUUID().toString()+".";
        Cipher aes=Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.ENCRYPT_MODE,ks.getKey(alias,null));
        aes.updateAAD(id.getBytes(StandardCharsets.UTF_8));
        byte[] encrypted=aes.doFinal(value.getBytes(StandardCharsets.UTF_8));
        ids.add(id);
        if(!prefs.edit().putString("ids",encodedIds(ids))
                .putString(id+"encrypted",Base64.encodeToString(encrypted,Base64.NO_WRAP))
                .putString(id+"nonce",Base64.encodeToString(aes.getIV(),Base64.NO_WRAP)).commit())throw new IOException();
        return true;
    }
    synchronized void remove(String id)throws Exception{
        List<String> ids=ids();
        if(!ids.remove(id))return;
        if(ids.isEmpty()){clear();return;}
        SharedPreferences.Editor update=prefs.edit().putString("ids",encodedIds(ids))
                .remove(id+"encrypted").remove(id+"nonce").remove(id+"until");
        if(id.equals(prefs.getString("active",null)))update.remove("active");
        if(!update.commit())throw new IOException();
    }
    synchronized void clear()throws Exception{
        try{store().deleteEntry(alias);}
        finally{if(!prefs.edit().clear().commit())throw new IOException();}
    }
    synchronized String firstSecret()throws Exception{
        for(String id:ids()){
            try{
                String v=read(id);
                if(v!=null&&!v.trim().isEmpty())return v.trim();
            }catch(Exception ignored){}
        }
        return "";
    }

    static final class Summary {
        final String id,mask;
        final long until;
        final boolean active;
        Summary(String id,String mask,long until,boolean active){
            this.id=id;this.mask=mask;this.until=until;this.active=active;
        }
        String state(long now){
            if(until==Long.MAX_VALUE)return "Khóa không hợp lệ";
            if(until>now)return "Chờ "+((until-now+999)/1000)+" giây";
            return active?"Đang dùng":"Sẵn sàng";
        }
    }
    private long until(String id){
        return Math.max(prefs.getLong("globalUntil",0),prefs.getLong(id+"until",0));
    }
    private String available(List<String> eligible){
        List<String> order=ids();
        int count=order.size();
        if(count==0)return null;
        int offset=Math.max(0,order.indexOf(prefs.getString("active",null)));
        long now=System.currentTimeMillis();
        for(int i=0;i<count;i++){
            String id=order.get((offset+i)%count);
            if(eligible.contains(id)&&until(id)<=now)return id;
        }
        return null;
    }
    synchronized List<Summary> summaries()throws Exception{
        List<Summary> result=new ArrayList<>();
        List<String> ids=ids();
        String active=available(ids);
        for(String id:ids){
            try{
                String value=read(id);
                result.add(new Summary(id,"•••• "+value.substring(value.length()-4),until(id),id.equals(active)));
            }catch(Exception broken){
                result.add(new Summary(id,"Lỗi Keystore",Long.MAX_VALUE,false));
            }
        }
        return result;
    }

    // Never retain provider error messages. They may echo request data.
    static final class Refusal extends IOException {
        final long until;
        final boolean global;
        final String cause;
        Refusal(long until,boolean global){this(until,global,"");}
        Refusal(long until,boolean global,String cause){this.until=until;this.global=global;this.cause=cause==null?"":cause;}
    }
    private static String classifyQuota(String raw){
        if(raw==null||raw.isEmpty())return "";
        String s=raw.toLowerCase(Locale.ROOT);
        if(s.contains("perday")||s.contains("per_day")||s.contains("per day")||s.contains("daily")||s.contains("rpd"))
            return "vượt hạn mức ngày (RPD)";
        if(s.contains("token"))
            return "vượt giới hạn token/phút (TPM)";
        if(s.contains("perminute")||s.contains("per_minute")||s.contains("per minute")||s.contains("rpm")||s.contains("requests"))
            return "vượt giới hạn lượt/phút (RPM)";
        return "";
    }
    private static long retryAt(String header,long now){
        if(header==null)return 0;
        try{
            long seconds=Long.parseLong(header.trim());
            return Math.addExact(now,Math.multiplyExact(1000L,seconds));
        }catch(RuntimeException ignored){
            try{return ZonedDateTime.parse(header.trim(),DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();}
            catch(RuntimeException malformed){return 0;}
        }
    }
    static IOException failure(int code,String retryAfter,JSONObject response,long now){
        JSONObject error=response.optJSONObject("error");
        JSONArray details=error==null?null:error.optJSONArray("details");
        long wait=retryAt(retryAfter,now);
        boolean global=error!=null&&"UNAVAILABLE".equals(error.optString("status"));
        String message=error==null?"":error.optString("message").toLowerCase(Locale.ROOT);
        global|=message.contains("overloaded")||message.contains("global rate limit");
        String quotaCause=classifyQuota(message);
        boolean invalid=(code==401&&error!=null&&"invalid_api_key".equals(error.optString("code")))||message.contains("api key not valid")||message.contains("invalid api key")
                ||message.contains("api key expired")||message.contains("api key has been revoked");
        for(int i=0;details!=null&&i<details.length();i++){
            JSONObject info=details.optJSONObject(i);
            if(info==null)continue;
            String reason=info.optString("reason");
            if(reason.equals("API_KEY_INVALID")||reason.equals("API_KEY_EXPIRED")||reason.equals("API_KEY_REVOKED"))invalid=true;
            if(reason.equals("SERVICE_UNAVAILABLE")||reason.equals("SERVICE_OVERLOADED")||reason.equals("GLOBAL_RATE_LIMIT_EXCEEDED")
                    ||reason.equals("SERVICE_RATE_LIMIT_EXCEEDED"))global=true;
            String delay=info.optString("retryDelay","");
            if(delay.matches("[0-9]{1,10}(\\.[0-9]{1,9})?s")){
                double seconds=Double.parseDouble(delay.substring(0,delay.length()-1));
                wait=Math.max(wait,now+(long)Math.ceil(seconds*1000));
            }
            JSONArray violations=info.optJSONArray("violations");
            for(int v=0;violations!=null&&v<violations.length();v++){
                JSONObject item=violations.optJSONObject(v);
                if(item==null)continue;
                String detected=classifyQuota(item.optString("quotaId","")+" "+item.optString("quotaMetric",""));
                if(!detected.isEmpty()&&(quotaCause.isEmpty()||detected.contains("RPD")))quotaCause=detected;
            }
        }
        if(code==429)return new Refusal(wait>now?wait:now+8000L,global,quotaCause);
        if((code==400||code==401||code==403)&&invalid)return new Refusal(Long.MAX_VALUE,false);
        return new IOException("Translation HTTP "+code);
    }
    static String shortError(Throwable e){
        if(e==null)return "không rõ lỗi";
        if(e instanceof Refusal){
            Refusal r=(Refusal)e;
            if(r.until==Long.MAX_VALUE)return "khóa không hợp lệ / bị thu hồi";
            long secs=Math.max(1,(r.until-System.currentTimeMillis()+999)/1000);
            String why=r.cause.isEmpty()?"giới hạn 429":r.cause;
            return why+", chờ "+secs+"s";
        }
        if(e instanceof java.net.SocketTimeoutException)return "quá thời gian chờ";
        if(e instanceof java.net.UnknownHostException)return "lỗi DNS / mất mạng";
        if(e instanceof javax.net.ssl.SSLException)return "lỗi SSL/TLS";
        String msg=e.getMessage();
        if(msg!=null){
            if(msg.contains("HTTP 401"))return "HTTP 401 sai khóa";
            if(msg.contains("HTTP 403"))return "HTTP 403 bị chặn quyền";
            if(msg.contains("HTTP 404"))return "HTTP 404 không thấy model";
            if(msg.contains("HTTP 400"))return "HTTP 400 yêu cầu lỗi";
            if(msg.contains("HTTP 429"))return "HTTP 429 hết hạn mức";
            if(msg.contains("HTTP 5"))return "lỗi máy chủ AI";
            if(msg.startsWith("chưa lưu")||msg.startsWith("khóa ")||msg.startsWith("đang chờ"))return msg;
            if(msg.contains("Gemini unavailable")||msg.contains("unavailable"))return "tất cả khóa đang chờ hoặc chưa hợp lệ";
        }
        return e.getClass().getSimpleName();
    }
    private static final java.util.concurrent.ConcurrentHashMap<String,Long> SCOPED_UNTIL=new java.util.concurrent.ConcurrentHashMap<>();
    synchronized void clearCooldowns(){
        SCOPED_UNTIL.clear();
        SharedPreferences.Editor ed=prefs.edit().remove("globalUntil");
        for(String id:ids()){
            ed.remove(id+"until");
        }
        ed.apply();
    }
    synchronized void markHealthy(String id){
        prefs.edit().remove("globalUntil").remove(id+"until").apply();
    }
    String diagnoseAll(boolean openAI){
        return diagnoseEndpoint(openAI?"OpenAI":"Gemini",
            openAI?"https://api.openai.com/v1/models":"https://generativelanguage.googleapis.com/v1beta/models?pageSize=5",
            openAI);
    }
    String diagnoseGroq(){
        return diagnoseEndpoint("Groq",CompatChat.GROQ_MODELS_URL,true);
    }
    private String diagnoseEndpoint(String providerName,String url,boolean bearerAuth){
        List<String> order;
        synchronized(this){order=ids();}
        if(order.isEmpty())return "Chưa lưu khóa "+providerName+" nào. Hãy dán khóa rồi bấm Thêm khóa.";
        StringBuilder out=new StringBuilder();
        for(int idx=0;idx<order.size();idx++){
            String id=order.get(idx);
            String secret;
            try{
                synchronized(this){secret=read(id);}
            }catch(Exception e){
                if(out.length()>0)out.append('\n');
                out.append("Khóa ").append(idx+1).append(": ✕ Không giải mã được từ Keystore.");
                continue;
            }
            String mask="••••"+secret.substring(Math.max(0,secret.length()-4));
            if(out.length()>0)out.append('\n');
            long start=android.os.SystemClock.elapsedRealtime();
            javax.net.ssl.HttpsURLConnection conn=null;
            try{
                conn=(javax.net.ssl.HttpsURLConnection)new java.net.URL(url).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setUseCaches(false);
                conn.setConnectTimeout(4500);
                conn.setReadTimeout(7000);
                if(bearerAuth)conn.setRequestProperty("Authorization","Bearer "+secret);
                else conn.setRequestProperty("x-goog-api-key",secret);
                int code=conn.getResponseCode();
                long ms=android.os.SystemClock.elapsedRealtime()-start;
                if(code==200){
                    markHealthy(id);
                    out.append("Khóa ").append(idx+1).append(" (").append(mask).append("): ✓ Hoạt động tốt · ").append(ms).append(" ms");
                }else{
                    String reason="";
                    try(java.io.InputStream in=conn.getErrorStream()){
                        if(in!=null){
                            JSONObject err=Gemini.body(in,16384).optJSONObject("error");
                            if(err!=null)reason=err.optString("message","").replaceAll("\\s+"," ").trim();
                        }
                    }catch(Exception ignored){}
                    if(reason.length()>90)reason=reason.substring(0,90)+"…";
                    String label;
                    if(code==401)label="✕ Sai khóa / hết hạn / bị thu hồi (HTTP 401)";
                    else if(code==403)label="⚠ Bị chặn quyền / chưa bật thanh toán (HTTP 403)";
                    else if(code==429)label="⚠ Hết hạn mức / quá giới hạn (HTTP 429)";
                    else if(code==400)label="✕ Yêu cầu hoặc khóa không hợp lệ (HTTP 400)";
                    else if(code==404)label="✕ Không tìm thấy endpoint/model (HTTP 404)";
                    else label="✕ Lỗi HTTP "+code;
                    out.append("Khóa ").append(idx+1).append(" (").append(mask).append("): ").append(label);
                    if(!reason.isEmpty())out.append("\n   → ").append(reason);
                }
            }catch(Exception e){
                out.append("Khóa ").append(idx+1).append(" (").append(mask).append("): ✕ ").append(shortError(e));
            }finally{
                if(conn!=null)conn.disconnect();
            }
        }
        return out.toString();
    }
    private synchronized String unavailableReason(){
        List<String> order=ids();
        if(order.isEmpty())return "chưa lưu khóa API";
        long now=System.currentTimeMillis();
        long global=prefs.getLong("globalUntil",0);
        if(global>now)return "đang chờ 429 · còn "+((global-now+999)/1000)+"s";
        long soonest=Long.MAX_VALUE;
        boolean anyRevoked=false;
        for(String id:order){
            long u=prefs.getLong(id+"until",0);
            if(u==Long.MAX_VALUE)anyRevoked=true;
            else if(u>now&&u<soonest)soonest=u;
        }
        if(soonest<Long.MAX_VALUE)return "đang chờ 429 · còn "+((soonest-now+999)/1000)+"s";
        if(anyRevoked)return "khóa không hợp lệ — xóa và thêm lại";
        return "tất cả khóa đang chờ hoặc chưa hợp lệ";
    }
    interface Request {String send(String credential)throws Exception;}
    String execute(Request request)throws Exception{
        return executeScoped(null,request);
    }
    /** Rotates across all keys; when scope != null, transient 429 cooldowns stay isolated to that model/service scope instead of poisoning other models or text vs TTS. */
    String executeScoped(String scope,Request request)throws Exception{
        List<String> remaining;
        synchronized(this){remaining=ids();}
        Refusal lastRefusal=null;
        long soonestWait=Long.MAX_VALUE;
        String soonestCause="";
        while(!remaining.isEmpty()){
            String id,credential;
            synchronized(this){
                id=availableScoped(remaining,scope);
                if(id==null)break;
                remaining.remove(id);
                try{credential=read(id);}
                catch(Exception broken){continue;}
                if(scope==null&&!id.equals(prefs.getString("active",null)))prefs.edit().putString("active",id).apply();
            }
            try{
                String out=request.send(credential);
                if(scope!=null)SCOPED_UNTIL.remove(alias+"|"+scope+"|"+id);
                return out;
            }catch(Refusal limit){
                lastRefusal=limit;
                if(limit.until!=Long.MAX_VALUE&&limit.until<soonestWait){
                    soonestWait=limit.until;soonestCause=limit.cause;
                }
                if(scope!=null&&!limit.global&&limit.until!=Long.MAX_VALUE){
                    SCOPED_UNTIL.put(alias+"|"+scope+"|"+id,limit.until);
                }else{
                    synchronized(this){
                        List<String> current=ids();
                        if(!current.contains(id))throw limit;
                        String field=limit.global?"globalUntil":id+"until";
                        prefs.edit().putLong(field,Math.max(limit.until,prefs.getLong(field,0))).apply();
                        String next=available(current);
                        if(next!=null&&id.equals(prefs.getString("active",null)))
                            prefs.edit().putString("active",next).apply();
                    }
                    if(limit.global)throw limit;
                }
            }
        }
        if(soonestWait<Long.MAX_VALUE)throw new Refusal(soonestWait,false,soonestCause);
        if(lastRefusal!=null)throw lastRefusal;
        throw new IOException(unavailableReason());
    }
    private String availableScoped(List<String> eligible,String scope){
        if(scope==null)return available(eligible);
        List<String> order=ids();
        int count=order.size();
        if(count==0)return null;
        int offset=Math.max(0,order.indexOf(prefs.getString("active",null)));
        long now=System.currentTimeMillis();
        for(int i=0;i<count;i++){
            String id=order.get((offset+i)%count);
            if(!eligible.contains(id))continue;
            long pers=prefs.getLong(id+"until",0);
            if(pers==Long.MAX_VALUE)continue;
            long global=prefs.getLong("globalUntil",0);
            if(global>now)continue;
            Long scoped=SCOPED_UNTIL.get(alias+"|"+scope+"|"+id);
            if(scoped!=null&&scoped>now)continue;
            return id;
        }
        return null;
    }
}
