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
    private final Bitmap strip=Bitmap.createBitmap(960,320,Bitmap.Config.ARGB_8888);
    private Bitmap large,customBitmap;
    private RectF custom;
    private final OcrRegion.AutoTracker autoTracker=new OcrRegion.AutoTracker();
    RectF region(){
        if(custom!=null)return new RectF(custom);
        if(band>=0&&autoTracker.isLockedNonDefault())return autoTracker.lockedRegion().toRectF();
        return RoiEditor.preset(band);
    }
    void setRegion(RectF selected){
        setRegion(-3);
        custom=new RectF(selected);
        autoTracker.reset();
        OcrRegion.saveForGame(SettingsPanel.prefs(activity),activity.gameId(),selected);
        setVisible(true);
    }
    void resetToDefaultRegion(){
        OcrRegion.clearForGame(SettingsPanel.prefs(activity),activity.gameId());
        autoTracker.reset();
        setRegion(70);
    }
    private Bitmap probeBitmap;
    private volatile OcrRegion.Box contentBounds=OcrRegion.Box.fullFrame();
    private int contentCheckTick;
    private String stableHudKey="";
    private long stableHudSince;
    private final java.util.LinkedHashMap<String,Long> staticHudCooldown=new java.util.LinkedHashMap<>();
    void reloadGameRegion(String gameId){
        autoTracker.reset();
        staticHudCooldown.clear();
        stableHudKey="";stableHudSince=0L;
        RectF saved=OcrRegion.loadSavedForGame(SettingsPanel.prefs(activity),gameId);
        if(saved!=null){
            setRegion(-3);
            custom=new RectF(saved);
        }else{
            setRegion((band==-1||band==-2)?band:70);
        }
    }
    void restoreGameOrBandRegion(int fallbackBand){
        RectF saved=OcrRegion.loadSavedForGame(SettingsPanel.prefs(activity),activity.gameId());
        if(saved!=null){
            setRegion(-3);
            custom=new RectF(saved);
        }else{
            setRegion(fallbackBand);
        }
    }
    private static boolean isStaticHudCandidate(String line){
        return line.length()<=22&&!line.contains("\n")&&!line.contains(".")&&!line.contains("?")&&!line.contains("!")&&!line.contains(":");
    }
    private int interval,holdMillis;
    private long scanStarted;
    private boolean localReady;
    private boolean voiceEnabled,warnedNoVoice;
    String detected(){return previous.isEmpty()?"Chưa nhận diện được chữ":previous;}
    void setVoice(boolean enabled){
        voiceEnabled=enabled;
        if(enabled){
            if(cloud==null||cloud.destination.equals("Tiếng Việt"))ensureTts();
        }else{waiting.clear();stopSpeech();}
    }
    private void ensureTts(){
        if(closed||tts!=null)return;
        tts=new TextToSpeech(activity,result->ui.post(()->{
            if(closed)return;
            if(result!=TextToSpeech.SUCCESS){
                ready=false;
                warnNoVoice();
                return;
            }
            tts.setAudioAttributes(new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                .build());
            ready=tts.setLanguage(Locale.forLanguageTag("vi-VN"))>=0;
            if(!ready){
                java.util.ArrayList<Voice> voices=CharacterSpeech.installed(tts);
                if(!voices.isEmpty()){
                    tts.setVoice(voices.get(0));
                    ready=true;
                }else warnNoVoice();
            }
            tts.setSpeechRate(activity.voiceSpeed());
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                public void onStart(String id){ui.post(()->{
                    if(!closed&&id.equals("live-"+utterance))activity.duck=true;
                });}
                public void onDone(String id){ui.post(()->{
                    if(id.equals("live-"+utterance))finished(utterance);
                });}
                public void onError(String id){onDone(id);}
                public void onStop(String id,boolean interrupted){onDone(id);}
            });
        }));
    }
    private void warnNoVoice(){
        if(warnedNoVoice||!voiceEnabled||!ViNeu.url(activity).isEmpty())return;
        warnedNoVoice=true;
        if(!activity.isFinishing()&&!activity.isDestroyed())
            IssueLog.add(activity,IssueLog.Kind.VOICE);
    }
    private void position(){
        int pos=SettingsPanel.prefs(activity).getInt("captionPosition",2);
        FrameLayout.LayoutParams layout=(FrameLayout.LayoutParams)overlay.getLayoutParams();
        int gravity=Gravity.CENTER_HORIZONTAL|(pos==0?Gravity.TOP:pos==1?Gravity.CENTER_VERTICAL:Gravity.BOTTOM);
        if(layout.gravity!=gravity){layout.gravity=gravity;layout.bottomMargin=pos==2?42:0;overlay.setLayoutParams(layout);}
    }
    private long lastShown,quickUntil;
    private int reads;
    private boolean quick;
    private String candidate="";
    void updateTiming(android.content.SharedPreferences prefs){
        quick=prefs.getBoolean("quickLine",false);interval=DialogueTiming.interval(prefs.getInt("frequency",3));
    }
    void resetDialogue(){
        RectF area=custom;setRegion(band);custom=area;
    }
    private String lastTranslation="";
    private int captionVersion;
    private int revision;
    void setVisible(boolean visible){
        boolean hide=SettingsPanel.prefs(activity).getBoolean("audioOnly",false);
        overlay.setVisibility(visible&&!hide?View.VISIBLE:View.GONE);
    }
    void setRegion(int value){
        waiting.clear();stopSpeech();custom=null;autoTracker.reset();contentBounds=OcrRegion.Box.fullFrame();contentCheckTick=0;stableHudKey="";stableHudSince=0L;candidate="";band=value;signature=0;previous="";lastSpokenNorm="";lastSpokenAt=0;misses=0;revision++;
        overlay.setMaxLines(value<0?10:5);
        lastTranslation="";captionVersion++;overlay.setText("");
        TvSender.clearCaption();
        if(cloud!=null)cloud.submit(null,this);
    }
    private final java.util.concurrent.ExecutorService localDb=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final Play activity;
    private final Spoken cloud;
    private boolean bilingual;
    private TextToSpeech tts;
    private final java.util.concurrent.ExecutorService speech=java.util.concurrent.Executors.newSingleThreadExecutor();
    private android.media.MediaPlayer player;
    private volatile int utterance;
    private final android.util.LruCache<String,byte[]> clips=new android.util.LruCache<String,byte[]>(8*1024*1024){
        @Override protected int sizeOf(String key,byte[] value){return value.length;}
    };
    private void stopSpeech(){
        speaking=false;utterance++;
        if(player!=null){CharacterSpeech.releaseVolume(player);player.release();player=null;}
        if(ready&&tts!=null)tts.stop();
        activity.duck=false;
    }
    private final java.util.ArrayDeque<String[]> waiting=new java.util.ArrayDeque<>();
    private boolean speaking;
    private String lastSpokenNorm="";
    private long lastSpokenAt;
    private void finished(int ticket){
        if(closed||ticket!=utterance)return;
        speaking=false;activity.duck=false;
        if(!waiting.isEmpty()){
            String[] next=waiting.removeFirst();
            playLine(next[0],next[1],true);
        }
    }
    private void readAloud(String text,String original){
        if(!voiceEnabled||(cloud!=null&&!cloud.destination.equals("Tiếng Việt")))return;
        long now=SystemClock.elapsedRealtime();
        if(!TextDedupe.isNoise(text)&&TextDedupe.sameSubtitle(text,lastSpokenNorm)&&now-lastSpokenAt<6000L){
            return;
        }
        lastSpokenNorm=text;
        lastSpokenAt=now;
        if(speaking&&!SettingsPanel.prefs(activity).getBoolean("interruptSpeech",true)){
            while(waiting.size()>=2)waiting.removeFirst();
            waiting.addLast(new String[]{text,original});
            return;
        }
        waiting.clear();
        playLine(text,original,speaking);
    }
    private void systemLine(String text,String original,float rate){
        ensureTts();
        int ticket=utterance;
        if(!ready||tts==null||CharacterSpeech.speak(activity,tts,text,original,"live-"+ticket,rate)<0)finished(ticket);
    }
    private void playLine(String text,String original,boolean busy){
        float speed=activity.voiceSpeed();
        if(busy&&SettingsPanel.prefs(activity).getBoolean("accelerate",false))speed=Math.min(2f,speed*1.2f);
        final float rate=speed;
        stopSpeech();speaking=true;
        int ticket=utterance;
        int engine=OfflineSpeech.selectedEngine(activity);
        boolean autoEmotion=SettingsPanel.prefs(activity).getBoolean("emotion",true);
        EmotionTone tone=autoEmotion?EmotionTone.detect(text,original):EmotionTone.NEUTRAL;
        float remoteRate=EmotionTone.clamp(rate*tone.rateMul,0.65f,2.0f);
        Runnable fallback=()->{
            if(ticket!=utterance||closed)return;
            stopSpeech();
            speaking=true;systemLine(text,original,rate);
        };
        if(engine==OfflineSpeech.ENGINE_CLOUD&&(Gemini.has(activity)||OpenAI.has(activity)||GeminiKeys.elevenLabs(activity).has())){
            speech.execute(()->{
                if(ticket!=utterance)return;
                try{
                    String phrase=CharacterSpeech.words(text);
                    String cacheKey="cloud\n"+CloudVoice.resolveVoiceIndex(activity,text,original)+"\n"+tone.code+"\n"+remoteRate+"\n"+phrase;
                    byte[] cached=clips.get(cacheKey);
                    boolean speedBaked=false;
                    byte[] wav=cached;
                    if(wav==null){
                        wav=CloudVoice.synthesize(activity,text,original,remoteRate);
                        speedBaked=CloudVoice.lastSpeedBakedIn;
                    }
                    if(ticket!=utterance)return;
                    if(wav==null||wav.length<44){
                        if(SherpaRuntime.ready(activity)){wav=SherpaRuntime.synthesize(activity,phrase,remoteRate);speedBaked=true;}
                        if(wav==null||wav.length<44){ui.post(fallback);return;}
                    }else if(cached==null)clips.put(cacheKey,wav);
                    byte[] audio=wav;
                    final boolean applyMediaSpeed=!speedBaked&&Math.abs(remoteRate-1f)>0.02f;
                    ui.post(()->{
                        if(ticket!=utterance||closed)return;
                        try{
                            player=new android.media.MediaPlayer();
                            player.setAudioAttributes(new android.media.AudioAttributes.Builder()
                                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build());
                            player.setDataSource(Spoken.source(audio));
                            player.setOnPreparedListener(p->{
                                if(ticket!=utterance||p!=player)return;
                                activity.duck=true;
                                try{
                                    if(applyMediaSpeed){
                                        p.setPlaybackParams(p.getPlaybackParams().setSpeed(EmotionTone.clamp(remoteRate,0.65f,2.0f)));
                                    }
                                    CharacterSpeech.volume(activity,p,tone.volumeMul);p.start();
                                }catch(Exception e){fallback.run();}
                            });
                            player.setOnErrorListener((p,what,extra)->{fallback.run();return true;});
                            player.setOnCompletionListener(p->{if(ticket==utterance){stopSpeech();finished(utterance);}});
                            player.prepareAsync();
                        }catch(Exception e){fallback.run();}
                    });
                }catch(Exception e){ui.post(fallback);}
            });
            return;
        }
        if(engine==OfflineSpeech.ENGINE_SHERPA&&SherpaRuntime.ready(activity)){
            speech.execute(()->{
                if(ticket!=utterance)return;
                try{
                    String phrase=CharacterSpeech.words(text);
                    String cacheKey="sherpa\n"+remoteRate+"\n"+phrase;
                    byte[] cached=clips.get(cacheKey);
                    byte[] wav=cached!=null?cached:SherpaRuntime.synthesize(activity,phrase,remoteRate);
                    if(ticket!=utterance)return;
                    if(wav==null||wav.length<44){ui.post(fallback);return;}
                    if(cached==null)clips.put(cacheKey,wav);
                    ui.post(()->{
                        if(ticket!=utterance||closed)return;
                        try{
                            player=new android.media.MediaPlayer();
                            player.setAudioAttributes(new android.media.AudioAttributes.Builder()
                                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build());
                            player.setDataSource(Spoken.source(wav));
                            player.setOnPreparedListener(p->{
                                if(ticket!=utterance||p!=player)return;
                                activity.duck=true;
                                try{
                                    float charPitch=CharacterSpeech.sherpaPitchForLine(activity,text,original);
                                    float finalPitch=EmotionTone.clamp(charPitch*(autoEmotion?tone.pitchMul:1f),0.7f,1.35f);
                                    if(Math.abs(finalPitch-1f)>0.02f){
                                        p.setPlaybackParams(p.getPlaybackParams().setPitch(finalPitch));
                                    }
                                    CharacterSpeech.volume(activity,p,tone.volumeMul);
                                    p.start();
                                }catch(Exception e){fallback.run();}
                            });
                            player.setOnErrorListener((p,what,extra)->{fallback.run();return true;});
                            player.setOnCompletionListener(p->{if(ticket==utterance){stopSpeech();finished(utterance);}});
                            player.prepareAsync();
                        }catch(Exception e){fallback.run();}
                    });
                }catch(Exception e){ui.post(fallback);}
            });
            return;
        }
        int index=activity.speaker.getSelectedItemPosition();
        if(engine!=OfflineSpeech.ENGINE_VIENEU||index<=0||ViNeu.url(activity).isEmpty()){
            systemLine(text,original,rate);
            return;
        }
        String voice=CharacterSpeech.remoteVoice(activity,text,original,index);
        String emotionCode=tone.code;
        ui.postDelayed(fallback,800);
        speech.execute(()->{
            if(ticket!=utterance)return;
            try{
                String phrase=CharacterSpeech.words(text);
                String cacheKey=ViNeu.url(activity)+"\n"+voice+"\n"+emotionCode+"\n"+remoteRate+"\n"+phrase;
                byte[] cached=clips.get(cacheKey);
                byte[] wav=cached!=null?cached:ViNeu.render(activity,phrase,voice,remoteRate,emotionCode);
                if(ticket!=utterance)return;
                if(cached==null)clips.put(cacheKey,wav);
                ui.post(()->{
                    if(ticket!=utterance||closed)return;
                    try{
                        player=new android.media.MediaPlayer();
                        player.setAudioAttributes(new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build());
                        player.setDataSource(Spoken.source(wav));
                        player.setOnPreparedListener(p->{
                            if(ticket!=utterance||p!=player)return;
                            ui.removeCallbacks(fallback);
                            activity.duck=true;
                            try{CharacterSpeech.volume(activity,p,tone.volumeMul);p.start();}catch(IllegalStateException e){fallback.run();}
                        });
                        player.setOnErrorListener((p,what,extra)->{fallback.run();return true;});
                        player.setOnCompletionListener(p->{if(ticket==utterance){stopSpeech();finished(utterance);}});
                        player.prepareAsync();
                    }catch(Exception e){fallback.run();}
                });
            }catch(Exception e){ui.post(fallback);}
        });
    }
    private boolean closed,ready;
    private String previous="";
    private int misses;
    private long signature;
    private long lastFrameChangeAt;
    private int band;
    LiveText(Play owner,SurfaceView surface,FrameLayout screen,int language,boolean speak,int band){
        this.band=band;
        android.content.SharedPreferences settings=SettingsPanel.prefs(owner);
        quick=settings.getBoolean("quickLine",false);
        interval=DialogueTiming.interval(settings.getInt("frequency",3));
        holdMillis=settings.getBoolean("hold",true)?settings.getInt("seconds",4)*1000:0;
        activity=owner;view=surface;
        cloud=owner.spoken;
        GameDatabase.preload(owner,owner.gameId());
        bilingual=owner.bilingual.isChecked();
        overlay=new CaptionView(owner);
        overlay.setTag("captions");
        if(owner.getIntent().getBooleanExtra("translate",false))overlay.setText("Đang đợi câu thoại…");
        overlay.setMaxLines(4);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin=42;screen.addView(overlay,lp);
        switch(language){
            case 2:reader=TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());break;
            case 3:reader=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());break;
            case 4:reader=TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());break;
            default:reader=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        }
        voiceEnabled=speak;
        RectF savedRoi=OcrRegion.loadSavedForGame(settings,owner.gameId());
        if(savedRoi!=null){
            this.band=-3;
            custom=new RectF(savedRoi);
        }
        if((speak||owner.getIntent().getBooleanExtra("translate",false))&&(cloud==null||cloud.destination.equals("Tiếng Việt")))ensureTts();
        if(language==5){translator=null;next();}
        else{
            String lang=new String[]{"","en","ja","zh","ko"}[language];
            translator=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(lang).setTargetLanguage("vi").build());
            if(cloud!=null){
                // Warm offline fallback model silently over Wi-Fi without blocking live AI translation.
                translator.downloadModelIfNeeded(new DownloadConditions.Builder().requireWifi().build());
                next();return;
            }
            // Dictionary hits must work even while the offline model is downloading.
            translator.downloadModelIfNeeded(new DownloadConditions.Builder().build()).addOnCompleteListener(t->{
                if(closed)return;
                localReady=t.isSuccessful();
                if(!localReady)IssueLog.add(activity,IssueLog.Kind.MODEL);
                else if(lastTranslation.isEmpty()){signature=0;previous="";}
            });
            next();
        }
    }
    void scanNow(){
        if(closed)return;
        ui.removeCallbacks(this);
        signature=0;
        previous="";
        ui.post(this);
    }
    private void next(){
        if(closed)return;
        int delay=(band<0||custom!=null)?Math.min(interval,200):interval;
        long spent=scanStarted==0?0:SystemClock.elapsedRealtime()-scanStarted;
        ui.removeCallbacks(this);
        ui.postDelayed(this,Math.max(24L,delay-spent));
    }
    private void refreshContentBounds(int w,int h){
        if(closed||w<64||h<64||!view.getHolder().getSurface().isValid())return;
        if(probeBitmap==null)probeBitmap=Bitmap.createBitmap(160,90,Bitmap.Config.ARGB_8888);
        try{
            PixelCopy.request(view,new Rect(0,0,w,h),probeBitmap,res->{
                if(!closed&&res==PixelCopy.SUCCESS){
                    contentBounds=OcrRegion.detectContentBounds(probeBitmap);
                }
            },ui);
        }catch(IllegalArgumentException ignored){}
    }
    private void trackStaticHud(String line,long nowMs){
        if(!isStaticHudCandidate(line)){stableHudKey="";stableHudSince=0L;return;}
        String key=TextDedupe.normalize(line);
        if(key.isEmpty())return;
        if(!key.equals(stableHudKey)){stableHudKey=key;stableHudSince=nowMs;return;}
        if(nowMs-stableHudSince>=12000L){
            if(staticHudCooldown.size()>=32){
                java.util.Iterator<String> it=staticHudCooldown.keySet().iterator();
                if(it.hasNext()){it.next();it.remove();}
            }
            staticHudCooldown.put(key,nowMs+45000L);
        }
    }
    public void run(){
        if(closed)return;
        scanStarted=SystemClock.elapsedRealtime();
        if(!activity.hasPicture){next();return;}
        android.content.SharedPreferences prefs=SettingsPanel.prefs(activity);
        boolean hide=prefs.getBoolean("audioOnly",false);
        if(hide&&overlay.getVisibility()!=View.GONE)overlay.setVisibility(View.GONE);
        position();
        interval=DialogueTiming.interval(prefs.getInt("frequency",3));
        bilingual=prefs.getBoolean("bilingual",false);
        holdMillis=prefs.getBoolean("hold",true)?prefs.getInt("seconds",4)*1000:0;
        if(view.getHeight()<10||!view.getHolder().getSurface().isValid()){next();return;}
        Rect bounds=view.getHolder().getSurfaceFrame();
        int w=bounds.width(),h=bounds.height();
        int snapshot=revision;
        boolean full=band<0;
        if(w<=0||h<=0){next();return;}
        boolean autoOn=OcrRegion.isAutoDetectEnabled(prefs);
        if(!full&&custom==null&&(contentCheckTick++%30==0))refreshContentBounds(w,h);
        if(full&&custom==null&&large==null)large=Bitmap.createBitmap(1120,630,Bitmap.Config.ARGB_8888);
        final OcrRegion.Box scanBox=(!full&&custom==null)
            ?autoTracker.nextScanBox(autoOn,false,OcrRegion.Box.preset(band))
            :OcrRegion.Box.fromRectF(region());
        final boolean probing=!full&&custom==null&&autoTracker.isProbing();
        OcrRegion.Box mapBounds=(full||custom!=null)?OcrRegion.Box.fullFrame():contentBounds;
        Rect roi=scanBox.toAndroidRect(w,h,mapBounds);
        if(custom!=null){
            float scale=Math.min(1f,1120f/Math.max(roi.width(),roi.height()));
            int cw=Math.max(1,Math.round(roi.width()*scale)),ch=Math.max(1,Math.round(roi.height()*scale));
            if(customBitmap==null||customBitmap.getWidth()!=cw||customBitmap.getHeight()!=ch)
                customBitmap=Bitmap.createBitmap(cw,ch,Bitmap.Config.ARGB_8888);
        }
        Bitmap bitmap=custom!=null?customBitmap:full?large:strip;
        int maxW=(int)(view.getWidth()*(full?.92:.72));
        overlay.setMaxWidth(maxW);
        overlay.setMinWidth(overlay.length()>0?(int)(view.getWidth()*(full?.60:.32)):0);
        try{PixelCopy.request(view,roi,bitmap,result->{
            if(closed)return;
            if(snapshot!=revision){next();return;}
            if(result!=PixelCopy.SUCCESS){overlay.setContentDescription("PixelCopy "+result);next();return;}
            long hash=17L*31+Float.floatToIntBits(scanBox.top);
            hash=hash*31+Float.floatToIntBits(scanBox.left);
            hash=hash*31+Float.floatToIntBits(scanBox.bottom);
            for(int j=2;j<bitmap.getHeight();j+=6)for(int i=2;i<bitmap.getWidth();i+=7)hash=hash*31+(bitmap.getPixel(i,j)&0xe0e0e0);
            if(hash==signature&&(!quick||reads!=1)&&!autoTracker.isConfirming()){
                if(!full&&custom==null&&autoOn&&previous.isEmpty())autoTracker.onEmptyFrame();
                else if(!full&&custom==null&&!previous.isEmpty())trackStaticHud(previous,SystemClock.elapsedRealtime());
                if(full&&custom==null&&!lastTranslation.isEmpty()&&!prefs.getBoolean("fixedCaption",false)
                        &&SystemClock.elapsedRealtime()-lastShown>=6000L){
                    previous="";lastTranslation="";captionVersion++;overlay.setText("");TvSender.clearCaption();
                    if(cloud!=null)cloud.submit(null,this);
                }
                boolean tvPowerSave=activity.getIntent().getBooleanExtra("translate",false)
                        &&lastFrameChangeAt>0L&&SystemClock.elapsedRealtime()-lastFrameChangeAt>=15000L;
                if(tvPowerSave&&!closed){ui.removeCallbacks(this);ui.postDelayed(this,Math.max(interval,650));}
                else next();
                return;
            }
            signature=hash;
            lastFrameChangeAt=SystemClock.elapsedRealtime();
            reader.process(InputImage.fromBitmap(bitmap,0)).addOnCompleteListener(task->{
                if(closed)return;
                if(snapshot!=revision){next();return;}
                String line="";
                float minTop=0f,maxBottom=1f;
                if(task.isSuccessful()&&task.getResult()!=null){
                    java.util.List<Text.TextBlock> textBlocks=task.getResult().getTextBlocks();
                    if(textBlocks!=null&&!textBlocks.isEmpty()){
                        java.util.ArrayList<OcrRegion.DetectedBlock> blocks=new java.util.ArrayList<>(textBlocks.size());
                        float bw=Math.max(1f,bitmap.getWidth()),bh=Math.max(1f,bitmap.getHeight());
                        for(Text.TextBlock tb:textBlocks){
                            String txt=tb.getText().trim().replaceAll("[ \\t]+"," ");
                            if(txt.isEmpty())continue;
                            Rect br=tb.getBoundingBox();
                            if(br!=null)blocks.add(new OcrRegion.DetectedBlock(txt,br.left/bw,br.top/bh,br.right/bw,br.bottom/bh));
                            else blocks.add(new OcrRegion.DetectedBlock(txt,0f,0f,1f,1f));
                        }
                        OcrRegion.FilteredDialogue dlg=OcrRegion.extractDialogue(blocks,probing);
                        line=dlg.text;minTop=dlg.minTop;maxBottom=dlg.maxBottom;
                    }else{
                        String rawLine=task.getResult().getText().trim().replaceAll("[ \\t]+"," ");
                        line=TextDedupe.filterHudLines(rawLine);
                    }
                }
                if(!task.isSuccessful())IssueLog.add(activity,IssueLog.Kind.OCR);
                overlay.setContentDescription("OCR "+w+"x"+h+" success="+task.isSuccessful()+" pixels="+signature);
                if(line.isEmpty()){
                    if(!full&&custom==null&&autoOn)autoTracker.onEmptyFrame();
                    stableHudKey="";stableHudSince=0L;
                    candidate="";signature=0;
                    reads=0;
                    misses++;
                    boolean isMenu=full&&custom==null;
                    long minHold=isMenu?1200L:DialogueTiming.duration(lastTranslation,holdMillis,prefs.getBoolean("adaptiveHold",true));
                    int neededMisses=isMenu?1:2;
                    if(misses>=neededMisses&&lastTranslation.isEmpty()&&overlay.length()==0&&SystemClock.elapsedRealtime()>=quickUntil){
                        previous="";
                        if(cloud!=null)cloud.submit(null,this);
                    }
                    if(misses>=neededMisses&&!prefs.getBoolean("fixedCaption",false)&&SystemClock.elapsedRealtime()>=quickUntil&&SystemClock.elapsedRealtime()-lastShown>=minHold&&!previous.isEmpty()){
                        previous="";lastTranslation="";captionVersion++;overlay.setText("");TvSender.clearCaption();
                        if(cloud!=null)cloud.submit(null,this);
                    }
                    next();return;
                }
                if(!full&&custom==null&&autoOn)autoTracker.onDialogueFound(scanBox,minTop,maxBottom);
                long nowMs=SystemClock.elapsedRealtime();
                if(!full&&custom==null&&isStaticHudCandidate(line)){
                    String normKey=TextDedupe.normalize(line);
                    Long coolUntil=staticHudCooldown.get(normKey);
                    if(coolUntil!=null){
                        if(nowMs<coolUntil){next();return;}
                        staticHudCooldown.remove(normKey);
                    }
                }
                misses=0;
                if(!full&&custom==null&&prefs.getBoolean("progressive",false)&&!TextDedupe.sameSubtitle(line,candidate)){
                    candidate=line;signature=0;next();return;
                }
                if(TextDedupe.sameSubtitle(line,previous)){
                    if(!full&&custom==null)trackStaticHud(line,nowMs);
                    if(quick&&reads==1)quickUntil=nowMs+2000;
                    reads=2;next();return;
                }
                if(!full&&custom==null)trackStaticHud(line,nowMs);
                reads=1;quickUntil=0;
                previous=line;
                if(cloud!=null){cloud.submit(line,this);next();return;}
                String source=line;
                String id=activity.gameId();
                localDb.execute(()->{
                    GameDatabase.LookupResult dbResult;
                    try{dbResult=GameDatabase.lookup(activity,id,source);}
                    catch(RuntimeException e){IssueLog.add(activity,IssueLog.Kind.LOCAL);dbResult=GameDatabase.LookupResult.miss();}
                    GameDatabase.LookupResult hit=dbResult;
                    ui.post(()->{
                        if(closed)return;
                        if(snapshot!=revision){next();return;}
                        if(hit.fullHit){show(hit.text);return;}
                        if(translator==null){show(source);return;}
                        if(!localReady){overlay.setText(source);lastTranslation="";next();return;}
                        translator.translate(source).addOnCompleteListener(t->{
                            if(closed)return;
                            if(snapshot!=revision){next();return;}
                            if(t.isSuccessful())show(t.getResult());else{IssueLog.add(activity,IssueLog.Kind.LOCAL);overlay.setText(source);lastTranslation="";next();}
                        });
                    });
                });
            });
        },ui);}catch(IllegalArgumentException e){next();}
    }
    void display(String text){display(previous,text);}
    void display(String sourceLine,String text){
        String src=(sourceLine==null||sourceLine.isEmpty())?previous:sourceLine;
        quickUntil=0;lastShown=SystemClock.elapsedRealtime();
        if(!closed){
            overlay.setGravity(TextDedupe.hasNumberedChoices(text)||TextDedupe.hasNumberedChoices(src)
                ?Gravity.START|Gravity.CENTER_VERTICAL:Gravity.CENTER);
            String shown=bilingual&&!src.equals(text)?src+"\n"+text:text;
            int version=++captionVersion;
            String old=lastTranslation;
            lastTranslation=text;
            boolean history=SettingsPanel.prefs(activity).getBoolean("historyLine",false)&&!old.isEmpty()&&!old.equals(text);
            if(history){
                android.text.SpannableString stacked=new android.text.SpannableString(old+"\n"+shown);
                stacked.setSpan(new android.text.style.RelativeSizeSpan(.75f),0,old.length(),0);
                overlay.setText(stacked);
                ui.postDelayed(()->{
                    if(!closed&&captionVersion==version)overlay.setText(shown);
                },3000);
            }else overlay.setText(shown);
            TvSender.sendDialogue(activity,history?old:"",shown);
            if(SettingsPanel.prefs(activity).getBoolean("fixedCaption",false)){
                ui.postDelayed(()->{
                    if(!closed&&version==captionVersion){overlay.setText("");lastTranslation="";if(misses>=2)previous="";captionVersion++;TvSender.clearCaption();}
                },SettingsPanel.prefs(activity).getInt("seconds",4)*1000L);
            }
            readAloud(text,src);
        }
    }
    // On network failure, try an installed ML Kit model without downloading on 5G.
    void local(String line,int id){local(line,id,null);}
    void local(String line,int id,String errHint){
        if(closed||id!=cloud.seq)return;
        if(errHint!=null)IssueLog.add(activity,errHint.contains("429")?IssueLog.Kind.LIMIT:IssueLog.Kind.AI);
        if(!cloud.destination.equals("Tiếng Việt")){
            lastShown=SystemClock.elapsedRealtime();captionVersion++;lastTranslation="";
            overlay.setText(line);TvSender.clearCaption();return;
        }
        if(translator==null){
            lastShown=SystemClock.elapsedRealtime();captionVersion++;lastTranslation="";
            overlay.setText(line);
            return;
        }
        translator.translate(line).addOnCompleteListener(t->{
            if(closed||id!=cloud.seq)return;
            if(t.isSuccessful()){
                display(line,t.getResult());
            }else{
                lastShown=SystemClock.elapsedRealtime();captionVersion++;lastTranslation="";
                overlay.setText(line);
            }
        });
    }
    private void show(String text){
        display(text);
        next();
    }
    void close(){
        closed=true;localDb.shutdownNow();waiting.clear();stopSpeech();speech.shutdownNow();clips.evictAll();ui.removeCallbacksAndMessages(null);reader.close();if(translator!=null)translator.close();
        if(tts!=null)tts.shutdown();if(probeBitmap!=null){probeBitmap.recycle();probeBitmap=null;}activity.duck=false;
    }
}
