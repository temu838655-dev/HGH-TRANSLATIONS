package vn.hgh;

import android.media.MediaDataSource;

/** Only one provider call in flight. Keep the newest pending OCR result. */
final class Spoken {
    static final int MODE_GEMINI=0, MODE_OPENAI=1, MODE_GROQ=2;
    private final Play owner;
    private final int providerMode;
    private String game,style;
    void changeGame(String id){
        seq++;pending=null;lastSubmitted="";failures.clear();recent.clear();cache.evictAll();
        game=id;style=SettingsPanel.prefs(owner).getString("style."+id,"natural");
        GameDatabase.preload(owner,id);
    }
    private final java.util.concurrent.ExecutorService dictionary=java.util.concurrent.Executors.newSingleThreadExecutor();
    private GameDatabase.LookupResult pendingHit;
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
    private volatile boolean closed;
    private final OcrBudget.Failures failures=new OcrBudget.Failures();
    volatile int seq;

    Spoken(Play owner,String game,boolean openAI){
        this(owner,game,openAI?MODE_OPENAI:MODE_GEMINI);
    }
    Spoken(Play owner,String game,int providerMode){
        destination=SettingsPanel.destination(SettingsPanel.prefs(owner));
        this.providerMode=providerMode;
        this.owner=owner;
        this.game=game;
        contextSize=Math.max(0,Math.min(10,SettingsPanel.prefs(owner).getInt("context",4)));
        style=SettingsPanel.prefs(owner).getString("style."+game,"natural");
        GameDatabase.preload(owner,game);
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
        lastSubmitted=line;
        int ticket=++seq;
        pending=null;
        pendingHit=null;
        if("Tiếng Việt".equals(destination)&&GameDatabase.isEnabled(owner)){
            final String id=game;
            dictionary.execute(()->{
                if(ticket!=seq)return;
                GameDatabase.LookupResult result;
                try{result=GameDatabase.lookup(owner,id,line);}
                catch(RuntimeException error){IssueLog.add(owner,IssueLog.Kind.LOCAL);result=GameDatabase.LookupResult.miss();}
                GameDatabase.LookupResult hit=result;
                owner.runOnUiThread(()->{
                    if(closed||ticket!=seq)return;
                    if(hit.fullHit){lastSubmitted=line;display(line,hit.text);return;}
                    queue(line,ticket,hit);
                });
            });
        }else{queue(line,ticket,null);}
    }
    private void queue(String line,int ticket,GameDatabase.LookupResult hit){
        // Let partial OCR frames settle without delaying dictionary hits.
        retryHandler.postDelayed(()->{
            if(closed||ticket!=seq)return;
            pendingHit=hit;pending=line;startPending();
            // Never let an obsolete slow request stall a fresh subtitle.
            if(active>0&&pending!=null&&"Tiếng Việt".equals(destination)){
                retryHandler.postDelayed(()->{
                    if(closed||ticket!=seq||pending==null||active==0)return;
                    pending=null;
                    target.local(line,ticket);
                },350);
            }
        },90);
    }
    private String callProvider(android.content.Context ctx,int mode,String line,String game,String style,java.util.List<String> history)throws Exception{
        if(mode==MODE_GROQ)return CompatChat.translateGroq(ctx,line,game,style,history,destination);
        if(mode==MODE_OPENAI)return OpenAI.translate(ctx,line,game,style,history,destination);
        return Gemini.translate(ctx,line,game,style,history,destination);
    }
    private boolean hasProvider(android.content.Context ctx,int mode){
        if(mode==MODE_GROQ)return CompatChat.hasGroq(ctx);
        if(mode==MODE_OPENAI)return OpenAI.has(ctx);
        return Gemini.has(ctx);
    }
    private String translateWithFallback(String line,String game,String style,java.util.List<String> history)throws Exception{
        android.content.Context ctx=owner.getApplicationContext();
        Exception first=null;
        int[] order=providerMode==MODE_GROQ?new int[]{MODE_GROQ,MODE_GEMINI,MODE_OPENAI}
            :providerMode==MODE_OPENAI?new int[]{MODE_OPENAI,MODE_GEMINI,MODE_GROQ}
            :new int[]{MODE_GEMINI,MODE_GROQ,MODE_OPENAI};
        for(int mode:order){
            if(!hasProvider(ctx,mode))continue;
            try{
                return callProvider(ctx,mode,line,game,style,history);
            }catch(Exception e){if(first==null)first=e;}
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
        java.util.List<String> history=new java.util.ArrayList<>(recent.subList(Math.max(0,recent.size()-contextSize),recent.size()));
        android.content.SharedPreferences prefs=SettingsPanel.prefs(owner);
        String promptNote=prefs.getString("prompt."+game,"");
        String cacheStyle=style+"#"+promptNote.hashCode();
        java.util.List<String> key=new java.util.ArrayList<>(history);
        key.add(game);key.add(style);key.add(promptNote);
        key.add(providerMode==MODE_GROQ?CompatChat.selectedGroqModel(owner):providerMode==MODE_OPENAI?OpenAI.selectedModel(owner):Gemini.selectedModel(owner));key.add(line);
        final boolean useGameDb="Tiếng Việt".equals(destination)&&GameDatabase.isEnabled(owner);
        GameDatabase.LookupResult fastDb=pendingHit;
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
        String failureKey=game+"|"+destination+"|"+TextDedupe.normalize(line);
        if(failures.blocked(failureKey,android.os.SystemClock.elapsedRealtime())){
            pending=null;target.local(line,current);return;
        }
        if("Tiếng Việt".equals(destination)&&(!OfflinePacks.online(owner)||nextAllowedAt-android.os.SystemClock.elapsedRealtime()>500L)){
            pending=null;lastSubmitted=line;
            target.local(line,current);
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
        final GameDatabase.LookupResult precheckedDb=fastDb;
        pool.execute(()->{
            String result=null;
            String errHint=null;
            long waitMs=0;
            boolean fromDbOnly=false;
            try{
                GameDatabase.LookupResult db=precheckedDb;
                if(useGameDb&&db==null){
                    db=GameDatabase.lookup(owner,game,line);
                }
                if(db!=null&&db.fullHit){
                    result=db.text;
                    fromDbOnly=true;
                }else if(db!=null&&db.partialHit){
                    String missingBlock=db.missingTextForAi();
                    String aiMissing=OcrBudget.run(()->closed||seq!=current,()->translateWithFallback(missingBlock,game,style,history));
                    String merged=db.mergeAiLines(aiMissing);
                    if(merged!=null){
                        result=merged;
                        String[] aiParts=aiMissing.split("\\r?\\n");
                        for(int i=0;i<db.missingIndices.length&&i<aiParts.length;i++){
                            GameDatabase.learn(owner,game,db.originalLines[db.missingIndices[i]],aiParts[i].trim());
                        }
                    }else{
                        throw new java.io.IOException("Translation line count mismatch");
                    }
                }else{
                    result=OcrBudget.run(()->closed||seq!=current,()->translateWithFallback(line,game,style,history));
                }
            }catch(Exception e){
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
            if(result!=null&&!fromDbOnly){
                TranslationCache.put(owner,game,destination,cacheStyle,line,result);
                if("Tiếng Việt".equals(destination)){
                    GameDatabase.learn(owner,game,line,result);
                }
            }
            String text=result;
            String errorText=errHint;
            long backoff=waitMs;
            final boolean wasDbHit=fromDbOnly;
            owner.runOnUiThread(()->{
                active=Math.max(0,active-1);
                if(wasDbHit)nextAllowedAt=0;
                else if(backoff>0)nextAllowedAt=android.os.SystemClock.elapsedRealtime()+backoff;
                if(closed)return;
                if(game.equals(this.game)){
                    if(text!=null)failures.success();
                    else if(errorText!=null)failures.record(failureKey,android.os.SystemClock.elapsedRealtime());
                }
                if(current==seq){
                    if(text!=null){
                        if(!wasDbHit)cache.put(key,text);
                        display(line,text);
                    }else{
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
    void close(){retryHandler.removeCallbacksAndMessages(null);cache.evictAll();recent.clear();closed=true;pending=null;target=null;pool.shutdownNow();dictionary.shutdownNow();}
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
