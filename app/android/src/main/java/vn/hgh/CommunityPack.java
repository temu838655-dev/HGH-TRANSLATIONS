package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.ConnectivityManager;
import java.io.*;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Only the publisher authorizes uploads. Downloaded packs and learned dialogue are never uploaded. */
final class CommunityPack {
    private static final String API="https://api.github.com/repos/"+GitHubDatasetSync.REPO+"/releases";
    private static final long LIMIT=256L<<20;
    private static final ExecutorService queue=Executors.newSingleThreadExecutor();
    private static final Set<String> busy=ConcurrentHashMap.newKeySet();
    private static String hex(byte[] data){
        StringBuilder value=new StringBuilder();
        for(byte b:data)value.append(String.format(Locale.ROOT,"%02x",b&255));
        return value.toString();
    }
    static File local(Context c,String game){
        return new File(GameDatabase.importedDbFile(c,game).getParentFile(),"community.db");
    }
    static void schedule(Context context,String game,String title,boolean upload){
        if(game==null||game.isEmpty()||game.equals("default")||game.startsWith("custom-"))return;
        Context c=context.getApplicationContext();
        SharedPreferences p=SettingsPanel.prefs(c);
        if(!GitHubDatasetSync.isAutoSyncEnabled(c))return;
        String pending="publish."+game;
        if(upload&&GeminiKeys.github(c).has())p.edit().putString(pending,UUID.randomUUID().toString()).apply();
        if(!busy.add(game))return;
        queue.execute(()->{
            String request=p.getString(pending,"");
            try {
                ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
                if(cm==null||cm.isActiveNetworkMetered()||cm.getActiveNetwork()==null){
                    if(!request.isEmpty())p.edit().putString("packStatus."+game,"Chờ Wi-Fi để đăng").apply();
                    return;
                }
                String slug=GameDatabase.resolveSlug(c,game,title);
                if(!slug.matches("[a-zA-Z0-9_-]{1,100}"))return;
                String tag="dict-"+slug;
                String token=request.isEmpty()?"":GeminiKeys.github(c).firstSecret();
                if(token.isEmpty()&&System.currentTimeMillis()-p.getLong("checked."+tag,0)<21600000L)return;
                JSONObject release=GitHubDatasetSync.apiJsonAllow404("GET",API+"/tags/"+tag,token);
                if(!token.isEmpty()){
                    if(release==null)release=GitHubDatasetSync.apiJson("POST",API,token,new JSONObject()
                        .put("tag_name",tag).put("target_commitish","main").put("name","Từ điển · "+slug)
                        .put("prerelease",true).put("make_latest","false"));
                    publish(c,game,release,token);
                    if(request.equals(p.getString(pending,"")))p.edit().remove(pending).apply();
                    p.edit().putString("packStatus."+game,"Đã đăng gói từ điển lên GitHub").apply();
                }else if(release!=null&&!GeminiKeys.github(c).has())download(c,game,tag,release);
                p.edit().putLong("checked."+tag,System.currentTimeMillis()).apply();
            }catch(Exception e){
                IssueLog.add(c,IssueLog.Kind.SYNC);
                p.edit().putString("packStatus."+game,"Đang chờ thử lại qua Wi-Fi").apply();
            }finally{
                busy.remove(game);
                String newer=p.getString(pending,"");
                if(!newer.isEmpty()&&!newer.equals(request))schedule(c,game,title,false);
            }
        });
    }
    private static void publish(Context c,String game,JSONObject release,String token)throws Exception{
        File file=GameDatabase.importedDbFile(c,game);
        Set<String> uploaded=new HashSet<>();
        JSONArray assets=release.getJSONArray("assets");
        for(int j=0;j<assets.length();j++){
            JSONObject item=assets.getJSONObject(j);
            if("uploaded".equals(item.optString("state")))uploaded.add(item.getString("name"));
        }
        String url="https://uploads.github.com/repos/"+GitHubDatasetSync.REPO+"/releases/"+release.getLong("id")+"/assets?name=";
        try(PackWriter writer=new PackWriter(c,url,token,uploaded)){
            if(file.isFile()){
                try(SQLiteDatabase db=SQLiteDatabase.openDatabase(file.getPath(),null,SQLiteDatabase.OPEN_READONLY);
                    Cursor rows=db.rawQuery("SELECT src,tgt FROM entries ORDER BY rowid",null)){
                    while(rows.moveToNext())writer.row(rows.getString(0),rows.getString(1));
                }
            }
            for(Map.Entry<String,String> pair:GameDatabase.readImported(c,game).entrySet())writer.row(pair.getKey(),pair.getValue());
            writer.finish();
        }
    }
    static final class PackWriter implements Closeable {
        final Context c;final String url,token;final Set<String> uploaded;
        final JSONArray parts=new JSONArray();
        File tmp;OutputStream out;long size;MessageDigest hash;
        PackWriter(Context c,String url,String token,Set<String> uploaded){
            this.c=c;this.url=url;this.token=token;this.uploaded=uploaded;
        }
        void row(String a,String b)throws Exception{
            if(a==null||b==null||a.isEmpty()||b.isEmpty())return;
            if(secret(a)||secret(b))throw new IOException("Credential-like data");
            byte[] data=new JSONArray().put(a).put(b).toString().getBytes(StandardCharsets.UTF_8);
            if(data.length>1048576)throw new IOException("Entry too long");
            if(size+data.length+2>LIMIT)flushPart();
            if(out==null){
                tmp=File.createTempFile("dict-",".json",c.getCacheDir());
                hash=MessageDigest.getInstance("SHA-256");
                out=new java.security.DigestOutputStream(new BufferedOutputStream(new FileOutputStream(tmp),131072),hash);
                out.write('[');
            }else out.write(',');
            out.write(data);size+=data.length+1;
        }
        static boolean secret(String s){
            return s.contains("github_pat_")||s.contains("ghp_")||s.contains("sk-proj-")||
                s.contains("AIzaSy")||s.contains("gsk_")||s.contains("Bearer ");
        }
        void flushPart()throws Exception{
            if(out==null)return;
            out.write(']');out.close();out=null;
            String name=hex(hash.digest())+".json";
            if(!uploaded.contains(name))send(name);
            parts.put(new JSONObject().put("name",name).put("bytes",tmp.length()));
            uploaded.add(name);tmp.delete();size=0;
        }
        void finish()throws Exception{
            flushPart();
            if(parts.length()==0||parts.length()>900)throw new IOException("Invalid pack size");
            byte[] data=parts.toString().getBytes(StandardCharsets.UTF_8);
            tmp=File.createTempFile("index-",".json",c.getCacheDir());
            try(OutputStream f=new FileOutputStream(tmp)){f.write(data);}
            send("pack-"+System.currentTimeMillis()+".json");
        }
        void send(String name)throws Exception{
            if(!GitHubDatasetSync.isAutoSyncEnabled(c)||c.getSystemService(ConnectivityManager.class).isActiveNetworkMetered()||!GeminiKeys.github(c).has())throw new IOException();
            HttpURLConnection con=GitHubDatasetSync.open(url+name,"POST",token);
            try{
                con.setInstanceFollowRedirects(false);con.setReadTimeout(180000);
                con.setRequestProperty("Content-Type","application/json");con.setDoOutput(true);
                con.setFixedLengthStreamingMode(tmp.length());
                try(InputStream input=new FileInputStream(tmp);OutputStream target=con.getOutputStream()){
                    copy(input,target,tmp.length());
                }
                if(con.getResponseCode()!=201)throw new IOException("Upload failed");
            }finally{con.disconnect();}
        }
        public void close()throws IOException{try{if(out!=null)out.close();}finally{if(tmp!=null)tmp.delete();}}
    }
    static long copy(InputStream in,OutputStream out,long max)throws IOException{
        byte[] buf=new byte[131072];long total=0;
        for(int n;(n=in.read(buf))!=-1;){total+=n;if(total>max)throw new IOException();out.write(buf,0,n);}
        return total;
    }
    private static void download(Context c,String game,String tag,JSONObject release)throws Exception{
        String latest="";
        JSONArray assets=release.getJSONArray("assets");
        for(int i=0;i<assets.length();i++){
            String n=assets.getJSONObject(i).getString("name");
            if(n.matches("pack-[0-9]{13}\\.json")&&n.compareTo(latest)>0)latest=n;
        }
        SharedPreferences prefs=SettingsPanel.prefs(c);
        File db=local(c,game);
        if(latest.isEmpty()||db.isFile()&&latest.equals(prefs.getString("pack."+tag,"")))return;
        String base="https://github.com/"+GitHubDatasetSync.REPO+"/releases/download/"+tag+"/";
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(InputStream in=GitHubDatasetSync.open(base+latest,"GET",null).getInputStream()){copy(in,out,262144);}
        JSONArray parts=new JSONArray(out.toString("UTF-8"));
        if(parts.length()==0||parts.length()>900)throw new IOException();
        for(int i=0;i<parts.length();i++){
            JSONObject item=parts.getJSONObject(i);
            String name=item.getString("name");long bytes=item.getLong("bytes");
            if(!name.matches("[0-9a-f]{64}\\.json")||bytes<2||bytes>LIMIT)throw new IOException();
            if(!GitHubDatasetSync.isAutoSyncEnabled(c)||c.getSystemService(ConnectivityManager.class).isActiveNetworkMetered())throw new IOException();
            String step="part."+tag+"."+i;
            if(db.exists()&&name.equals(prefs.getString(step,"")))continue;
            if(c.getFilesDir().getUsableSpace()<bytes*4+(512L<<20))throw new IOException();
            File tmp=File.createTempFile("restore-",".json",c.getCacheDir());
            try{
                MessageDigest hash=MessageDigest.getInstance("SHA-256");
                try(InputStream in=GitHubDatasetSync.open(base+name,"GET",null).getInputStream();
                    OutputStream dest=new java.security.DigestOutputStream(new FileOutputStream(tmp),hash)){
                    if(copy(in,dest,bytes)!=bytes)throw new IOException();
                }
                if(!name.equals(hex(hash.digest())+".json"))throw new IOException();
                try(InputStream src=new FileInputStream(tmp)){LargeDatasetStore.importStream(db,src,false,bytes,null);}
                prefs.edit().putString(step,name).apply();
            }finally{tmp.delete();}
        }
        prefs.edit().putString("pack."+tag,latest).putString("packStatus."+game,"Đã tải từ điển cộng đồng").apply();
    }
}
