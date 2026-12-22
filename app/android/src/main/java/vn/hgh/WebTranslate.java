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

    private final Context context;
    private final Output output;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Translator local=Translation.getClient(new TranslatorOptions.Builder()
            .setSourceLanguage("en").setTargetLanguage("vi").build());
    private boolean ai,busy,closed;
    private String pending,last;
    private int generation;

    WebTranslate(Context context,Output output){
        this.context=context.getApplicationContext();
        this.output=output;
    }

    void use(boolean value){ai=value;}

    /** Basic mode needs the English to Vietnamese model first. AI mode is ready at once. */
    void prepare(Runnable ready){
        if(ai){ready.run();return;}
        output.status("Đang tải gói dịch Anh → Việt…",false);
        local.downloadModelIfNeeded(new DownloadConditions.Builder().build()).addOnCompleteListener(task->{
            if(closed)return;
            if(task.isSuccessful()){ready.run();}
            else output.status("Chưa tải được gói dịch Anh → Việt. Kiểm tra mạng rồi thử lại.",true);
        });
    }

    void submit(String line){
        if(closed)return;
        last=line;
        pending=line;
        if(!busy)next();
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
        worker.shutdownNow();
        local.close();
    }

    private void next(){
        if(pending==null||closed)return;
        String line=pending;
        pending=null;
        busy=true;
        int id=generation;
        if(ai){
            SharedPreferences prefs=SettingsPanel.prefs(context);
            String game=prefs.getString("game","default");
            String style=prefs.getString("style."+game,"natural");
            worker.execute(()->{
                String translated=null;
                try{translated=Gemini.translate(context,line,game,style);}catch(Exception ignored){}
                String result=translated;
                ui.post(()->aiDone(id,line,result));
            });
        }else{
            local.translate(line).addOnCompleteListener(task->finish(id,line,task.isSuccessful()?task.getResult():null,false));
        }
    }

    private void aiDone(int id,String line,String result){
        if(closed)return;
        if(result!=null){finish(id,line,result,false);return;}
        // Gemini failed: try the installed on-device model, otherwise show the original with a notice.
        local.translate(line).addOnCompleteListener(task->{
            if(task.isSuccessful())finish(id,line,task.getResult(),true);
            else finish(id,line,null,true);
        });
    }

    private void finish(int id,String line,String result,boolean aiFailed){
        busy=false;
        if(closed)return;
        if(id==generation){
            if(result!=null){
                output.show(line,result,true);
                if(aiFailed)output.status("Gemini không khả dụng, đang dùng dịch cơ bản.",true);
            }else{
                output.show(line,line,false);
                output.status(aiFailed?"Gemini không khả dụng và chưa có gói dịch cơ bản.":"Chưa dịch được câu này.",true);
            }
        }
        next();
    }
}
