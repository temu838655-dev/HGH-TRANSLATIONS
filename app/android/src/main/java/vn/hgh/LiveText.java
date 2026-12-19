package vn.hgh;

import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.speech.tts.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.common.model.DownloadConditions;
import java.util.Locale;

final class LiveText implements Runnable {
    private final SurfaceView view;
    private final TextView overlay;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final TextRecognizer reader;
    private final Translator translator;
    private final Bitmap bitmap=Bitmap.createBitmap(800,148,Bitmap.Config.ARGB_8888);
    private final Play activity;
    private final Spoken cloud;
    private final boolean bilingual;
    private TextToSpeech tts;
    private boolean closed,ready;
    private String previous="";
    private int misses;
    private long signature;
    private final int band;
    LiveText(Play owner,SurfaceView surface,FrameLayout screen,int language,boolean speak,int band){
        this.band=band;
        activity=owner;view=surface;
        cloud=owner.spoken;
        bilingual=owner.bilingual.isChecked();
        overlay=new TextView(owner);
        overlay.setTag("captions");
        overlay.setTextColor(Color.WHITE);overlay.setTextSize(17);overlay.setGravity(Gravity.CENTER);
        overlay.setBackgroundColor(0xb0000000);overlay.setPadding(10,5,10,5);overlay.setMaxLines(4);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin=42;screen.addView(overlay,lp);
        switch(language){
            case 2:reader=TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());break;
            case 3:reader=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());break;
            case 4:reader=TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());break;
            default:reader=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        }
        if(speak)tts=new TextToSpeech(owner,result->ui.post(()->{
            if(closed||result!=0)return;
            ready=tts.setLanguage(Locale.forLanguageTag("vi-VN"))>=0;
            tts.setSpeechRate(owner.voiceSpeed());
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                public void onStart(String id){if(!closed)activity.duck=true;}
                public void onDone(String id){activity.duck=false;}
                public void onError(String id){activity.duck=false;}
                public void onStop(String id,boolean interrupted){activity.duck=false;}
            });
        }));
        if(language==5){translator=null;next();}
        else{
            String lang=new String[]{"","en","ja","zh","ko"}[language];
            translator=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(lang).setTargetLanguage("vi").build());
            if(cloud!=null){next();return;}
            overlay.setText("Đang tải mô hình dịch…");
            translator.downloadModelIfNeeded(new DownloadConditions.Builder().build()).addOnCompleteListener(t->{
                if(closed)return;
                if(t.isSuccessful()){overlay.setText("");next();}
                else overlay.setText("Chưa tải được mô hình dịch");
            });
        }
    }
    private void next(){if(!closed)ui.postDelayed(this,320);}
    public void run(){
        if(closed)return;
        if(view.getHeight()<10||!view.getHolder().getSurface().isValid()){next();return;}
        Rect bounds=view.getHolder().getSurfaceFrame();
        int w=bounds.width(),h=bounds.height(),y=h*band/100;
        overlay.setMaxWidth((int)(view.getWidth()*.68));
        try{PixelCopy.request(view,new Rect(w/12,y,w-w/12,Math.min(h,y+h/4)),bitmap,result->{
            if(closed)return;
            if(result!=PixelCopy.SUCCESS){overlay.setContentDescription("PixelCopy "+result);next();return;}
            long hash=17;
            for(int j=2;j<148;j+=5)for(int i=2;i<800;i+=6)hash=hash*31+(bitmap.getPixel(i,j)&0xe0e0e0);
            if(hash==signature){next();return;}signature=hash;
            reader.process(InputImage.fromBitmap(bitmap,0)).addOnCompleteListener(task->{
                if(closed)return;
                String line=task.isSuccessful()?task.getResult().getText().trim():"";
                overlay.setContentDescription("OCR "+w+"x"+h+" success="+task.isSuccessful()+" pixels="+signature);
                if(line.isEmpty()){
                    signature=0;
                    if(++misses==2){
                        previous="";overlay.setText("");
                        if(cloud!=null)cloud.submit(null,this);
                    }
                    next();return;
                }
                misses=0;
                if(line.equals(previous)){next();return;}
                previous=line;
                if(cloud!=null){cloud.submit(line,this);next();return;}
                if(translator==null){show(line);return;}
                translator.translate(line).addOnCompleteListener(t->{
                    if(closed)return;
                    if(t.isSuccessful())show(t.getResult());else{previous="";signature=0;next();}
                });
            });
        },ui);}catch(IllegalArgumentException e){next();}
    }
    void display(String text){
        if(!closed)overlay.setText(bilingual&&!previous.equals(text)?previous+"\n"+text:text);
    }
    // On network failure, try an installed ML Kit model without downloading on 5G.
    void local(String line,int id){
        if(closed||id!=cloud.seq)return;
        if(translator==null){
            display(line);
            if(cloud.preset!=null)activity.speakFallback(line);
            return;
        }
        translator.translate(line).addOnCompleteListener(t->{
            if(closed||id!=cloud.seq)return;
            if(t.isSuccessful()){
                display(t.getResult());
                if(cloud.preset!=null)activity.speakFallback(t.getResult());
            }else overlay.setText(line+"\nChưa có bản dịch ngoại tuyến");
        });
    }
    private void show(String text){
        display(text);
        if(ready)tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,"live");
        next();
    }
    void close(){
        closed=true;ui.removeCallbacks(this);reader.close();if(translator!=null)translator.close();
        if(tts!=null)tts.shutdown();activity.duck=false;
    }
}
