package vn.hgh;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.View;
import android.webkit.WebView;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import java.util.function.Consumer;
import org.json.JSONException;
import org.json.JSONTokener;

/** Produces source-language text from the web page. No UI and no translation in here. */
abstract class WebSource {
    interface Sink {
        /** A new line was read. An empty line means the caption went away. */
        void text(String line);
        void status(String message);
    }

    final Handler ui=new Handler(Looper.getMainLooper());
    final Sink sink;
    boolean running;

    WebSource(Sink sink){this.sink=sink;}
    abstract void start();
    void stop(){running=false;ui.removeCallbacksAndMessages(null);}
    void close(){stop();}

    /** Copies the visible page for the region editor. Delivers a dark frame if the copy fails. */
    static void snapshot(Activity activity,View area,Consumer<Bitmap> done){
        int w=Math.max(1,area.getWidth()),h=Math.max(1,area.getHeight());
        float scale=Math.min(1f,1120f/Math.max(w,h));
        Bitmap bitmap=Bitmap.createBitmap(Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)),Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(0xff1a1a20);
        int[] at=new int[2];
        area.getLocationInWindow(at);
        try{
            PixelCopy.request(activity.getWindow(),new Rect(at[0],at[1],at[0]+w,at[1]+h),bitmap,
                    result->done.accept(bitmap),new Handler(Looper.getMainLooper()));
        }catch(IllegalArgumentException e){done.accept(bitmap);}
    }

    /** Reads the caption YouTube draws on the page, or the active HTML5 text track on other sites. */
    static final class Captions extends WebSource {
        private static final String READ="(()=>{const clean=s=>s.replace(/<[^>]+>/g,'').replace(/\\s+/g,' ').trim().slice(0,900);"
                +"const seg=document.querySelectorAll('.ytp-caption-segment');"
                +"if(seg.length)return clean(Array.from(seg,s=>s.textContent).join(' '));"
                +"for(const v of document.querySelectorAll('video'))for(const t of v.textTracks)"
                +"if(['subtitles','captions'].includes(t.kind)&&t.mode==='showing')"
                +"return clean(Array.from(t.activeCues||[],c=>c.text||'').join(' '));"
                +"return ''})()";
        private final WebView site;
        private String previous="";
        private boolean reading,seen,hinted;
        private long startedAt;

        Captions(WebView site,Sink sink){super(sink);this.site=site;}

        @Override void start(){
            running=true;previous="";reading=false;seen=false;hinted=false;
            startedAt=SystemClock.elapsedRealtime();
            ui.post(tick);
        }

        private final Runnable tick=new Runnable(){
            @Override public void run(){
                if(!running)return;
                ui.postDelayed(this,400);
                if(!seen&&!hinted&&SystemClock.elapsedRealtime()-startedAt>8000){
                    hinted=true;
                    sink.status("Chưa thấy phụ đề. Bật CC trên YouTube hoặc chọn video có phụ đề.");
                }
                if(reading)return;
                reading=true;
                site.evaluateJavascript(READ,value->{
                    reading=false;
                    if(!running||value==null)return;
                    try{
                        Object parsed=new JSONTokener(value).nextValue();
                        if(!(parsed instanceof String))return;
                        String line=((String)parsed).trim();
                        if(line.equals(previous))return;
                        previous=line;
                        if(!line.isEmpty())seen=true;
                        sink.text(line);
                    }catch(JSONException ignored){}
                });
            }
        };
    }

    /** Recognizes text inside a normalized region of the page by copying those pixels. */
    static final class Ocr extends WebSource {
        private final Activity activity;
        private final View area;
        private final RectF region;
        private final TextRecognizer reader;
        private final int interval,holdMillis;
        private Bitmap frame;
        private String previous="";
        private long signature,lastShown;
        private int misses,revision;

        private static TextRecognizer recognizerFor(String language){
            if("ja".equals(language))return TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
            if("zh".equals(language))return TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
            if("ko".equals(language))return TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
            return TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        }

        Ocr(Activity activity,View area,RectF region,String language,Sink sink){
            super(sink);
            this.activity=activity;this.area=area;this.region=new RectF(region);
            this.reader=recognizerFor(language);
            SharedPreferences prefs=SettingsPanel.prefs(activity);
            interval=DialogueTiming.interval(prefs.getInt("frequency",3));
            holdMillis=prefs.getBoolean("hold",true)?prefs.getInt("seconds",4)*1000:0;
        }

        @Override void start(){
            running=true;previous="";signature=0;misses=0;revision++;
            next();
        }

        @Override void close(){
            super.close();
            reader.close();
        }

        private void next(){
            if(running)ui.postDelayed(this::capture,interval);
        }

        private void capture(){
            if(!running)return;
            int w=area.getWidth(),h=area.getHeight();
            if(w<10||h<10||!area.isShown()){next();return;}
            int snapshot=revision;
            Rect roi=RoiEditor.pixels(region,w,h);
            float scale=Math.min(1f,1120f/Math.max(roi.width(),roi.height()));
            int cw=Math.max(1,Math.round(roi.width()*scale)),ch=Math.max(1,Math.round(roi.height()*scale));
            if(frame==null||frame.getWidth()!=cw||frame.getHeight()!=ch)
                frame=Bitmap.createBitmap(cw,ch,Bitmap.Config.ARGB_8888);
            Bitmap bitmap=frame;
            int[] at=new int[2];
            area.getLocationInWindow(at);
            Rect source=new Rect(at[0]+roi.left,at[1]+roi.top,at[0]+roi.right,at[1]+roi.bottom);
            try{
                PixelCopy.request(activity.getWindow(),source,bitmap,result->{
                    if(!running||snapshot!=revision)return;
                    if(result!=PixelCopy.SUCCESS){next();return;}
                    long hash=17;
                    for(int j=2;j<bitmap.getHeight();j+=6)
                        for(int i=2;i<bitmap.getWidth();i+=7)hash=hash*31+(bitmap.getPixel(i,j)&0xe0e0e0);
                    if(hash==signature){next();return;}
                    signature=hash;
                    reader.process(InputImage.fromBitmap(bitmap,0)).addOnCompleteListener(task->{
                        if(!running||snapshot!=revision)return;
                        String line=task.isSuccessful()?task.getResult().getText().replaceAll("\\s*\\n\\s*"," ").trim():"";
                        if(line.isEmpty()){
                            signature=0;
                            if(++misses>=2&&SystemClock.elapsedRealtime()-lastShown>=DialogueTiming.duration(previous,holdMillis,SettingsPanel.prefs(activity).getBoolean("adaptiveHold",true))&&!previous.isEmpty()){
                                previous="";
                                sink.text("");
                            }
                            next();return;
                        }
                        misses=0;
                        if(!line.equals(previous)){
                            previous=line;
                            lastShown=SystemClock.elapsedRealtime();
                            sink.text(line);
                        }
                        next();
                    });
                },ui);
            }catch(IllegalArgumentException e){next();}
        }
    }
}
