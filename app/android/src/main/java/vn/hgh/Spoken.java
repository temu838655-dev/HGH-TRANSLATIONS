package vn.hgh;

import android.media.MediaDataSource;

/** Only one provider call in flight. Keep the newest pending OCR result. */
final class Spoken {
    private final Play owner;
    private final boolean openAI;
    private String game,style;
    void changeGame(String id){
        seq++;pending=null;recent.clear();cache.evictAll();
        game=id;style=SettingsPanel.prefs(owner).getString("style."+id,"natural");
    }
    private String pending;
    private String lastSubmitted="";
    private final java.util.ArrayList<String> recent=new java.util.ArrayList<>();
    // One Spoken instance per game session. Store successful translations only.
    private final android.util.LruCache<java.util.List<String>,String> cache=new android.util.LruCache<>(64);
    private final int contextSize;
    final String destination;
    private LiveText target;
    private final java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newSingleThreadExecutor();
    private int active;
    private long nextAllowedAt;
    private boolean closed;
    int seq;

    Spoken(Play owner,String game,boolean openAI){
        destination=SettingsPanel.destination(SettingsPanel.prefs(owner));
        this.openAI=openAI;
        this.owner=owner;
        this.game=game;
        contextSize=Math.max(0,Math.min(10,SettingsPanel.prefs(owner).getInt("context",4)));
        style=SettingsPanel.prefs(owner).getString("style."+game,"natural");
    }
    void submit(String line,LiveText output){
        target=output;
        if(line==null){
            pending=null;
            lastSubmitted="";
            seq++;
            return;
        }
        if(TextDedupe.isNoise(line)||TextDedupe.sameSubtitle(line,lastSubmitted))return;
        pending=line;
        seq++;
        startPending();
    }
    private String translateWithFallback(String line,String game,String style,java.util.List<String> history)throws Exception{
        android.content.Context ctx=owner.getApplicationContext();
        Exception first=null;
        boolean primaryConfigured=openAI?OpenAI.has(ctx):Gemini.has(ctx);
        if(primaryConfigured){
            try{
                return openAI
                    ?OpenAI.translate(ctx,line,game,style,history,destination)
                    :Gemini.translate(ctx,line,game,style,history,destination);
            }catch(Exception e){
                first=e;
            }
        }
        boolean canFallback=openAI?Gemini.has(ctx):OpenAI.has(ctx);
        if(canFallback){
            try{
                return openAI
                    ?Gemini.translate(ctx,line,game,style,history,destination)
                    :OpenAI.translate(ctx,line,game,style,history,destination);
            }catch(Exception e){if(first==null)first=e;}
        }
        if(CompatChat.hasDeepSeek(ctx)){
            try{return CompatChat.translateDeepSeek(ctx,line,game,style,history,destination);}
            catch(Exception e){if(first==null)first=e;}
        }
        if(CompatChat.hasOpenRouter(ctx)){
            try{return CompatChat.translateOpenRouter(ctx,line,game,style,history,destination);}
            catch(Exception e){if(first==null)first=e;}
        }
        throw first!=null?first:new java.io.IOException("Chưa có khóa AI nào");
    }
    private final android.os.Handler retryHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean retryScheduled;
    private void startPending(){
        if(active>=1||closed||pending==null)return;
        String line=pending;
        final String game=this.game,style=this.style;
        int current=seq;
        java.util.List<String> history=new java.util.ArrayList<>(recent.subList(Math.max(0,recent.size()-2),recent.size()));
        android.content.SharedPreferences prefs=SettingsPanel.prefs(owner);
        String promptNote=prefs.getString("prompt."+game,"");
        String cacheStyle=style+"#"+promptNote.hashCode();
        java.util.List<String> key=new java.util.ArrayList<>(history);
        key.add(game);key.add(style);key.add(promptNote);
        key.add(openAI?OpenAI.selectedModel(owner):Gemini.selectedModel(owner));key.add(line);
        String cached=cache.get(key);
        if(cached==null){
            cached=TranslationCache.get(owner,game,destination,cacheStyle,line);
            if(cached!=null)cache.put(key,cached);
        }
        if(cached!=null){
            pending=null;
            lastSubmitted=line;
            display(line,cached);
            return;
        }
        long nowMono=android.os.SystemClock.elapsedRealtime();
        if(nowMono<nextAllowedAt){
            // Keep newest line queued and retry automatically when rate-limit window clears.
            if(!retryScheduled){
                retryScheduled=true;
                long delay=Math.max(150L,nextAllowedAt-nowMono);
                retryHandler.postDelayed(()->{
                    retryScheduled=false;
                    if(!closed)startPending();
                },delay);
            }
            return;
        }
        pending=null;
        lastSubmitted=line;
        active++;
        nextAllowedAt=nowMono+450L;
        pool.execute(()->{
            String result;
            String errHint=null;
            long waitMs=0;
            try{result=translateWithFallback(line,game,style,history);}
            catch(Exception e){
                result=null;
                errHint=GeminiKeys.shortError(e);
                if(e instanceof GeminiKeys.Refusal){
                    GeminiKeys.Refusal r=(GeminiKeys.Refusal)e;
                    if(r.until>System.currentTimeMillis()&&r.until!=Long.MAX_VALUE)
                        waitMs=Math.min(120000L,r.until-System.currentTimeMillis());
                }else if(errHint.contains("429")){
                    waitMs=6000L;
                }
            }
            if(result!=null){
                TranslationCache.put(owner,game,destination,cacheStyle,line,result);
            }
            String text=result;
            String errorText=errHint;
            long backoff=waitMs;
            owner.runOnUiThread(()->{
                active=Math.max(0,active-1);
                if(backoff>0)nextAllowedAt=android.os.SystemClock.elapsedRealtime()+backoff;
                if(closed)return;
                if(current==seq){
                    if(text!=null){
                        cache.put(key,text);
                        display(line,text);
                    }else{
                        lastSubmitted="";
                        target.local(line,current,errorText);
                    }
                }
                startPending();
            });
        });
    }
    private void display(String sourceLine,String text){
        if(contextSize>0){
            int count=Math.min(200,text.codePointCount(0,text.length()));
            recent.add(text.substring(0,text.offsetByCodePoints(0,count)));
            if(recent.size()>contextSize)recent.remove(0);
        }
        target.display(sourceLine,text);
    }
    void close(){retryHandler.removeCallbacksAndMessages(null);cache.evictAll();recent.clear();closed=true;pending=null;target=null;pool.shutdownNow();}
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
}
