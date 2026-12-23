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
    private int generation;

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

    /** Never blocks video/OCR startup: starts immediately and warms the offline model in the background. */
    void prepare(Runnable ready){
        ready.run();
        if(ai)return;
        String targetCode="auto".equals(sourceLang)?activeModelLang:sourceLang;
        if(!modelReady){
            output.status("Đang bắt đầu ngay · tải gói "+labelFor(targetCode)+" ở nền…",false);
            downloadInBackground(local,targetCode);
        }
    }

    void submit(String line){
        if(closed)return;
        if("auto".equals(sourceLang)){
            String detected=detectLanguage(line);
            if(!detected.equals(activeModelLang))switchModel(detected);
        }
        generation++;
        last=line;
        pending=line;
        next();
    }

    /** Sends the last line again, for the retry button. */
    void retry(){
        if(last!=null)submit(last);
    }

    /** Drops queued work and ignores whatever is still in flight. */
    void reset(){
        generation++;
        pending=null;
        last=null;
    }

    void close(){
        closed=true;
        generation++;
        pending=null;
        cache.evictAll();
        worker.shutdownNow();
        local.close();
    }

    private volatile String lastError="";

    private String translateAI(String line,String game,String style,boolean preferOpenAI,boolean hasGemini,boolean hasOpenAI){
        lastError="";
        if(preferOpenAI&&hasOpenAI){
            try{return OpenAI.translate(context,line,game,style,java.util.Collections.emptyList(),"Tiếng Việt");}
            catch(Exception e){lastError=GeminiKeys.shortError(e);}
            if(hasGemini){
                try{return Gemini.translate(context,line,game,style);}
                catch(Exception e){if(lastError.isEmpty())lastError=GeminiKeys.shortError(e);}
            }
            return null;
        }
        if(hasGemini){
            try{return Gemini.translate(context,line,game,style);}
            catch(Exception e){lastError=GeminiKeys.shortError(e);}
        }
        if(hasOpenAI){
            try{return OpenAI.translate(context,line,game,style,java.util.Collections.emptyList(),"Tiếng Việt");}
            catch(Exception e){if(lastError.isEmpty())lastError=GeminiKeys.shortError(e);}
        }
        return null;
    }

    private void next(){
        if(pending==null||closed||active>=2)return;
        String line=pending;
        pending=null;
        int id=generation;
        SharedPreferences prefs=SettingsPanel.prefs(context);
        boolean hasGemini=Gemini.has(context);
        boolean hasOpenAI=OpenAI.has(context);
        boolean hasAI=hasGemini||hasOpenAI;
        boolean preferOpenAI=prefs.getBoolean("openAI",false);
        String label=preferOpenAI&&hasOpenAI?"OpenAI":hasGemini?"Gemini":"OpenAI";
        String cacheKey=(ai||hasAI?"ai:":"ml:")+activeModelLang+":"+line;
        String hit=cache.get(cacheKey);
        if(hit!=null){
            output.show(line,hit,true);
            return;
        }
        if(ai||(hasAI&&!modelReady)){
            String game=prefs.getString("game","default");
            String style=prefs.getString("style."+game,"natural");
            active++;
            worker.execute(()->{
                String translated=translateAI(line,game,style,preferOpenAI,hasGemini,hasOpenAI);
                ui.post(()->{
                    active=Math.max(0,active-1);
                    if(translated!=null)cache.put(cacheKey,translated);
                    aiDone(id,line,translated,label);
                });
            });
        }else{
            active++;
            local.translate(line).addOnCompleteListener(task->{
                if(task.isSuccessful()){
                    modelReady=true;
                    active=Math.max(0,active-1);
                    cache.put(cacheKey,task.getResult());
                    finish(id,line,task.getResult(),false,label);
                }else if(hasAI){
                    String game=prefs.getString("game","default");
                    String style=prefs.getString("style."+game,"natural");
                    worker.execute(()->{
                        String translated=translateAI(line,game,style,preferOpenAI,hasGemini,hasOpenAI);
                        ui.post(()->{
                            active=Math.max(0,active-1);
                            if(translated!=null)cache.put(cacheKey,translated);
                            finish(id,line,translated,translated==null,label);
                        });
                    });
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
                if(aiFailed){
                    String reason=lastError.isEmpty()?"":" ("+lastError+")";
                    output.status(label+" lỗi"+reason+", đang dùng dịch cơ bản.",true);
                }
            }else{
                output.show(line,line,false);
                String reason=lastError.isEmpty()?"":" ("+lastError+")";
                output.status(aiFailed?label+" không khả dụng"+reason+" và chưa có gói cơ bản.":"Đang tải gói "+labelFor(activeModelLang)+"… (thêm khóa Gemini/OpenAI để dịch tức thì)",false);
            }
        }
        next();
    }
}
