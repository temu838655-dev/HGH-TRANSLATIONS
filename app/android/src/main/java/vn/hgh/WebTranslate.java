package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Basic (on-device ML Kit) or AI (Gemini) translation. One request in flight, the newest line wins. */
final class WebTranslate {
    interface Output {
        void show(String original,String text,boolean translated);
        void status(String message,boolean error);
    }

    static final String[] LANG_LABELS={"Tự động","Anh / Latin","Nhật","Trung","Hàn"};
    static final String[] LANG_CODES={"auto","en","ja","zh","ko"};

    private final Context context;
    private final Output output;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newFixedThreadPool(2);
    private final android.util.LruCache<String,String> cache=new android.util.LruCache<>(64);
    private String sourceLang="auto";
    private String activeModelLang="en";
    private Translator local=createLocal("en");
    private volatile boolean modelReady;
    private boolean ai,closed;
    private int active;
    private String pending,last;
    private volatile int generation;
    private final OcrBudget.Failures failures=new OcrBudget.Failures();
    private GameDatabase.LookupResult partial;

    private static Translator createLocal(String code){
        return Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(code).setTargetLanguage("vi").build());
    }

    /** Instant zero-latency language detection for subtitles/OCR. */
    static String detectLanguage(String text){
        if(text==null||text.isEmpty())return "en";
        int ja=0,zh=0,ko=0;
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i);
            if((c>='\uAC00'&&c<='\uD7AF')||(c>='\u1100'&&c<='\u11FF')||(c>='\u3130'&&c<='\u318F'))ko++;
            else if((c>='\u3040'&&c<='\u309F')||(c>='\u30A0'&&c<='\u30FF'))ja++;
            else if(c>='\u4E00'&&c<='\u9FFF')zh++;
        }
        if(ko>0&&ko>=ja)return "ko";
        if(ja>0)return "ja";
        if(zh>0)return "zh";
        return "en";
    }

    static String labelFor(String code){
        for(int i=0;i<LANG_CODES.length;i++)if(LANG_CODES[i].equals(code))return LANG_LABELS[i];
        return LANG_LABELS[0];
    }

    WebTranslate(Context context,Output output){
        this.context=context.getApplicationContext();
        this.output=output;
    }

    void use(boolean value){ai=value;}

    void setLanguage(String code){
        if(code==null||code.equals(sourceLang))return;
        boolean known=false;
        for(String c:LANG_CODES)if(c.equals(code))known=true;
        if(!known)code="auto";
        sourceLang=code;
        if(!"auto".equals(code))switchModel(code);
    }

    private void switchModel(String code){
        if(code==null||"auto".equals(code)||code.equals(activeModelLang))return;
        activeModelLang=code;
        modelReady=false;
        Translator old=local;
        local=createLocal(code);
        if(old!=null)old.close();
        downloadInBackground(local,code);
    }

    private void downloadInBackground(Translator target,String code){
        String label=labelFor(code);
        target.downloadModelIfNeeded(new DownloadConditions.Builder().build()).addOnCompleteListener(task->{
            if(closed||target!=local)return;
            if(task.isSuccessful()){
                modelReady=true;
                output.status("Sẵn sàng dịch nhanh ("+label+" → Việt).",false);
            }
        });
    }

    /** Never blocks video/OCR startup: starts immediately and warms the offline model in the background (even in AI mode, as 429 fallback). */
    void prepare(Runnable ready){
        ready.run();
        String targetCode="auto".equals(sourceLang)?activeModelLang:sourceLang;
        if(!modelReady){
            if(!ai)output.status("Đang bắt đầu ngay · tải gói "+labelFor(targetCode)+" ở nền…",false);
            downloadInBackground(local,targetCode);
        }
    }

    private long lastAiSentAt;

    private final Runnable scheduled=this::next;

    private static boolean nearDuplicate(String a,String b){
        return TextDedupe.sameSubtitle(a,b);
    }

    void submit(String line){
        if(closed||TextDedupe.isNoise(line)||last!=null&&nearDuplicate(line,last))return;
        if("auto".equals(sourceLang)){
            String detected=detectLanguage(line);
            if(!detected.equals(activeModelLang))switchModel(detected);
        }
        generation++;
        last=line;
        pending=null;partial=null;
        ui.removeCallbacks(scheduled);
        // Instant 0ms return if already cached.
        String hit=cache.get(key(ai,line));
        if(hit!=null){
            pending=null;
            output.show(line,hit,true);
            return;
        }
        // Debounce rapid OCR flicker so we send one clean sentence instead of spamming API quota.
        String game=SettingsPanel.prefs(context).getString("game","default");
        if(!GameDatabase.isEnabled(context)){ready(line);return;}
        int ticket=generation;
        worker.execute(()->{
            GameDatabase.LookupResult match;
            try{match=GameDatabase.lookup(context,game,line);}
            catch(RuntimeException e){IssueLog.add(context,IssueLog.Kind.LOCAL);match=GameDatabase.LookupResult.miss();}
            final GameDatabase.LookupResult result=match;
            ui.post(()->{
                if(closed||ticket!=generation)return;
                if(result.fullHit){pending=null;output.show(line,result.text,true);}
                else {partial=result.partialHit?result:null;ready(line);}
            });
        });
    }

    private String key(boolean cloud,String line){
        SharedPreferences p=SettingsPanel.prefs(context);
        String game=p.getString("game","default");
        return (cloud?"ai:":"ml:")+activeModelLang+":"+game+":"+p.getString("style."+game,"natural")+":"+TextDedupe.normalize(line);
    }
    private void ready(String line){
        int ticket=generation;
        ui.postDelayed(()->{
            if(closed||ticket!=generation)return;
            pending=line;next();
            if(active>0&&pending!=null&&modelReady){
                ui.postDelayed(()->{
                    if(closed||ticket!=generation||pending==null||active==0)return;
                    pending=null;
                    local.translate(line).addOnCompleteListener(t->{
                        if(!closed&&ticket==generation&&t.isSuccessful())output.show(line,t.getResult(),true);
                    });
                },350);
            }
        },ai?100:0);
    }
    /** Sends the last line again, for the retry button. */
    void retry(){
        lastAiSentAt=0;
        if(last!=null&&active==0){
            String line=last;last=null;failures.clear();submit(line);
        }
    }

    /** Drops queued work and ignores whatever is still in flight. */
    void reset(){
        generation++;
        pending=null;
        last=null;
        ui.removeCallbacks(scheduled);
    }

    void close(){
        closed=true;
        generation++;
        pending=null;
        ui.removeCallbacks(scheduled);
        cache.evictAll();
        worker.shutdownNow();
        local.close();
    }

    private volatile String lastError="";

    private String translateAI(String line,String game,String style,boolean preferOpenAI,boolean preferGroq,boolean hasGemini,boolean hasOpenAI,boolean hasGroq){
        lastError="";
        int[] order=preferGroq?new int[]{2,0,1}:preferOpenAI?new int[]{1,0,2}:new int[]{0,2,1};
        for(int mode:order){
            if(mode==0&&hasGemini){
                try{return Gemini.translate(context,line,game,style);}
                catch(Exception e){if(lastError.isEmpty())lastError=GeminiKeys.shortError(e);}
            }else if(mode==1&&hasOpenAI){
                try{return OpenAI.translate(context,line,game,style,java.util.Collections.emptyList(),"Tiếng Việt");}
                catch(Exception e){if(lastError.isEmpty())lastError=GeminiKeys.shortError(e);}
            }else if(mode==2&&hasGroq){
                try{return CompatChat.translateGroq(context,line,game,style,java.util.Collections.emptyList(),"Tiếng Việt");}
                catch(Exception e){if(lastError.isEmpty())lastError=GeminiKeys.shortError(e);}
            }
        }
        return null;
    }

    private void next(){
        if(pending==null||closed||active>=1)return;
        String line=pending;
        int id=generation;
        SharedPreferences prefs=SettingsPanel.prefs(context);
        boolean hasGemini=Gemini.has(context);
        boolean hasOpenAI=OpenAI.has(context);
        boolean hasGroq=CompatChat.hasGroq(context);
        boolean hasAI=ai&&(hasGemini||hasOpenAI||hasGroq)&&OfflinePacks.online(context);
        boolean preferOpenAI=prefs.getBoolean("openAI",false);
        boolean preferGroq=prefs.getBoolean("groq",false);
        String label=preferGroq&&hasGroq?"Groq":preferOpenAI&&hasOpenAI?"OpenAI":hasGemini?"Gemini":hasGroq?"Groq":"OpenAI";
        String lang=activeModelLang;
        String cacheKey=key(hasAI,line);
        String game=prefs.getString("game","default");
        String style=prefs.getString("style."+game,"natural");
        String hit=cache.get(cacheKey);
        if(hit==null&&hasAI){
            hit=TranslationCache.get(context,"web:"+lang+":"+game,"Tiếng Việt",style,line);
            if(hit!=null)cache.put(cacheKey,hit);
        }
        if(hit!=null){
            pending=null;
            output.show(line,hit,true);
            return;
        }
        if(hasAI&&!failures.blocked(cacheKey,android.os.SystemClock.elapsedRealtime())){
            long now=android.os.SystemClock.elapsedRealtime();
            long wait=(lastAiSentAt+900L)-now;
            if(wait>0){
                ui.removeCallbacks(scheduled);
                ui.postDelayed(scheduled,wait);
                // Show offline ML Kit translation immediately while waiting to avoid blank subtitle.
                if(modelReady){
                    local.translate(line).addOnCompleteListener(t->{
                        if(!closed&&id==generation&&t.isSuccessful())output.show(line,t.getResult(),true);
                    });
                }
                return;
            }
            pending=null;
            lastAiSentAt=now;
            GameDatabase.LookupResult match=partial;
            active++;
            worker.execute(()->{
                String answer=null;
                try{
                    String missing=match==null?line:match.missingTextForAi();
                    String reply=OcrBudget.run(()->id!=generation,()->translateAI(missing,game,style,preferOpenAI,preferGroq,hasGemini,hasOpenAI,hasGroq));
                    answer=match==null?reply:match.mergeAiLines(reply);
                }catch(Exception ignored){ /* offline fallback below */ }
                String translated=answer;
                ui.post(()->{
                    active=Math.max(0,active-1);
                    if(translated!=null){
                        failures.success();
                        cache.put(cacheKey,translated);
                        TranslationCache.put(context,"web:"+lang+":"+game,"Tiếng Việt",style,line,translated);
                    }else{
                        failures.record(cacheKey,android.os.SystemClock.elapsedRealtime());
                        if(lastError.contains("429"))lastAiSentAt=android.os.SystemClock.elapsedRealtime()+4000L;
                    }
                    aiDone(id,line,translated,label);
                });
            });
        }else{
            pending=null;
            active++;
            String localKey=key(false,line);
            local.translate(line).addOnCompleteListener(task->{
                if(task.isSuccessful()){
                    modelReady=true;
                    active=Math.max(0,active-1);
                    cache.put(localKey,task.getResult());
                    finish(id,line,task.getResult(),false,label);
                }else{
                    active=Math.max(0,active-1);
                    finish(id,line,null,false,label);
                }
            });
        }
    }

    private void aiDone(int id,String line,String result,String label){
        if(closed)return;
        if(result!=null){finish(id,line,result,false,label);return;}
        if(id!=generation){next();return;}
        local.translate(line).addOnCompleteListener(task->{
            if(task.isSuccessful()){
                modelReady=true;
                finish(id,line,task.getResult(),true,label);
            }else finish(id,line,null,true,label);
        });
    }

    private void finish(int id,String line,String result,boolean aiFailed,String label){
        if(closed)return;
        if(id==generation){
            if(result!=null){
                output.show(line,result,true);
                if(aiFailed)IssueLog.add(context,IssueLog.Kind.AI);
            }else{
                output.show(line,line,false);
                IssueLog.add(context,IssueLog.Kind.MODEL);
            }
        }
        next();
    }
}
