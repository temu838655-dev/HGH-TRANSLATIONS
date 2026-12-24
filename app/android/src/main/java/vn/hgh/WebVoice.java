package vn.hgh;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Reads translated captions aloud: VieNeu when configured, otherwise the phone's Vietnamese voice. */
final class WebVoice {
    interface Quiet {
        /** True while speech plays, so the page video can be turned down. */
        void on(boolean quiet);
        /** The phone has no usable Vietnamese voice and no VieNeu endpoint is set. */
        default void failed(String message){}
    }

    private final Context context;
    private final Quiet quiet;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final android.util.LruCache<String,byte[]> clips=new android.util.LruCache<String,byte[]>(4*1024*1024){
        @Override protected int sizeOf(String key,byte[] value){return value.length;}
    };
    private TextToSpeech tts;
    private MediaPlayer player;
    private Runnable waiting;
    private volatile int utterance;
    private boolean ready,closed;

    WebVoice(Context context,Quiet listener){
        this.context=context.getApplicationContext();
        quiet=listener;
        tts=new TextToSpeech(this.context,status->ui.post(()->{
            if(closed)return;
            if(status==TextToSpeech.SUCCESS){
                tts.setAudioAttributes(new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
                ready=tts.setLanguage(Locale.forLanguageTag("vi-VN"))>=0;
                if(!ready){
                    java.util.ArrayList<android.speech.tts.Voice> voices=CharacterSpeech.installed(tts);
                    if(!voices.isEmpty()){tts.setVoice(voices.get(0));ready=true;}
                }
            }
            if(!ready){
                if(ViNeu.url(this.context).isEmpty())
                    quiet.failed("Máy chưa có giọng đọc tiếng Việt. Cài giọng vi-VN hoặc đặt VieNeu trong Cài đặt.");
                return;
            }
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                @Override public void onStart(String id){ui.post(()->{if(!closed&&("web-"+utterance).equals(id))quiet.on(true);});}
                @Override public void onDone(String id){ui.post(()->{if(!closed&&("web-"+utterance).equals(id))quiet.on(false);});}
                @Override public void onError(String id){ui.post(()->{if(!closed&&("web-"+utterance).equals(id))quiet.on(false);});}
                @Override public void onStop(String id,boolean interrupted){ui.post(()->{if(!closed&&("web-"+utterance).equals(id))quiet.on(false);});}
            });
        }));
    }

    private float rate(){
        float value=SettingsPanel.prefs(context).getFloat("speed",1f);
        return Math.max(.8f,Math.min(2f,value));
    }

    private String lastSpokenNorm="";
    private long lastSpokenAt;

    void say(String text,String original){
        if(closed||text==null)return;
        long now=android.os.SystemClock.elapsedRealtime();
        if(!TextDedupe.isNoise(text)&&TextDedupe.sameSubtitle(text,lastSpokenNorm)&&now-lastSpokenAt<6000L){
            return;
        }
        lastSpokenNorm=text;
        lastSpokenAt=now;
        cancel();
        int ticket=utterance;
        int engine=OfflineSpeech.selectedEngine(context);
        float speed=rate();
        boolean autoEmotion=SettingsPanel.prefs(context).getBoolean("emotion",true);
        EmotionTone tone=autoEmotion?EmotionTone.detect(text,original):EmotionTone.NEUTRAL;
        float remoteRate=EmotionTone.clamp(speed*tone.rateMul,0.65f,2.0f);
        Runnable fallback=()->{
            if(ticket!=utterance||closed)return;
            utterance++;
            release();
            local(text,original);
        };
        if(engine==OfflineSpeech.ENGINE_CLOUD&&(Gemini.has(context)||OpenAI.has(context)||GeminiKeys.elevenLabs(context).has())){
            worker.execute(()->{
                if(ticket!=utterance)return;
                try{
                    String phrase=CharacterSpeech.words(text);
                    String key="cloud\n"+CloudVoice.resolveVoiceIndex(context,text,original)+"\n"+tone.code+"\n"+remoteRate+"\n"+phrase;
                    byte[] cached=clips.get(key);
                    boolean speedBaked=false;
                    byte[] wav=cached;
                    if(wav==null){
                        wav=CloudVoice.synthesize(context,text,original,remoteRate);
                        speedBaked=CloudVoice.lastSpeedBakedIn;
                    }
                    if(ticket!=utterance)return;
                    if(wav==null||wav.length<44){
                        if(SherpaRuntime.ready(context)){wav=SherpaRuntime.synthesize(context,phrase,remoteRate);speedBaked=true;}
                        if(wav==null||wav.length<44){ui.post(fallback);return;}
                    }else if(cached==null)clips.put(key,wav);
                    byte[] audio=wav;
                    final float mediaSpeed=speedBaked?1f:remoteRate;
                    ui.post(()->play(audio,ticket,tone.volumeMul,1f,mediaSpeed,fallback));
                }catch(Exception e){ui.post(fallback);}
            });
            return;
        }
        if(engine==OfflineSpeech.ENGINE_SHERPA&&SherpaRuntime.ready(context)){
            worker.execute(()->{
                if(ticket!=utterance)return;
                try{
                    String phrase=CharacterSpeech.words(text);
                    String key="sherpa\n"+remoteRate+"\n"+phrase;
                    byte[] cached=clips.get(key);
                    byte[] wav=cached!=null?cached:SherpaRuntime.synthesize(context,phrase,remoteRate);
                    if(ticket!=utterance)return;
                    if(wav==null||wav.length<44){ui.post(fallback);return;}
                    if(cached==null)clips.put(key,wav);
                    float charPitch=OfflineSpeech.selectedSherpaPitch(context);
                    float pitch=EmotionTone.clamp(charPitch*(autoEmotion?tone.pitchMul:1f),0.7f,1.35f);
                    ui.post(()->play(wav,ticket,tone.volumeMul,pitch,fallback));
                }catch(Exception e){ui.post(fallback);}
            });
            return;
        }
        int index=SettingsPanel.prefs(context).getInt("speaker",0);
        if(engine!=OfflineSpeech.ENGINE_VIENEU||index<=0||index>=SettingsPanel.VOICES.length||ViNeu.url(context).isEmpty()){
            local(text,original);
            return;
        }
        String voice=CharacterSpeech.remoteVoice(context,text,original,index);
        String emotionCode=tone.code;
        waiting=fallback;
        ui.postDelayed(fallback,800);
        worker.execute(()->{
            if(ticket!=utterance)return;
            try{
                String phrase=CharacterSpeech.words(text);
                String key=voice+"\n"+emotionCode+"\n"+remoteRate+"\n"+phrase;
                byte[] cached=clips.get(key);
                byte[] wav=cached!=null?cached:ViNeu.render(context,phrase,voice,remoteRate,emotionCode);
                if(ticket!=utterance)return;
                if(cached==null)clips.put(key,wav);
                ui.post(()->play(wav,ticket,tone.volumeMul,1f,fallback));
            }catch(Exception e){ui.post(fallback);}
        });
    }

    private void local(String text,String original){
        if(!ready||closed)return;
        CharacterSpeech.speak(context,tts,text,original,"web-"+utterance,rate());
    }

    private void play(byte[] wav,int ticket,float volumeMul,float pitchMul,Runnable fallback){
        play(wav,ticket,volumeMul,pitchMul,1f,fallback);
    }

    private void play(byte[] wav,int ticket,float volumeMul,float pitchMul,float speedMul,Runnable fallback){
        if(ticket!=utterance||closed)return;
        try{
            player=new MediaPlayer();
            player.setAudioAttributes(new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                .build());
            player.setDataSource(Spoken.source(wav));
            player.setOnPreparedListener(p->{
                if(ticket!=utterance||p!=player)return;
                ui.removeCallbacks(fallback);
                quiet.on(true);
                try{
                    if(Math.abs(pitchMul-1f)>0.02f||Math.abs(speedMul-1f)>0.02f){
                        android.media.PlaybackParams pp=p.getPlaybackParams();
                        if(Math.abs(pitchMul-1f)>0.02f)pp.setPitch(pitchMul);
                        if(Math.abs(speedMul-1f)>0.02f)pp.setSpeed(EmotionTone.clamp(speedMul,0.65f,2.0f));
                        p.setPlaybackParams(pp);
                    }
                    CharacterSpeech.volume(context,p,volumeMul);
                    p.start();
                }catch(Exception e){fallback.run();}
            });
            player.setOnErrorListener((p,what,extra)->{fallback.run();return true;});
            player.setOnCompletionListener(p->{if(ticket==utterance)stop();});
            player.prepareAsync();
        }catch(Exception e){fallback.run();}
    }

    private void release(){
        if(player!=null){CharacterSpeech.releaseVolume(player);player.release();player=null;}
        if(waiting!=null){ui.removeCallbacks(waiting);waiting=null;}
    }

    private void cancel(){
        utterance++;
        release();
        if(ready)tts.stop();
    }

    /** Cancels whatever is playing or queued. */
    void stop(){
        cancel();
        if(!closed)quiet.on(false);
    }

    void close(){
        closed=true;
        utterance++;
        release();
        worker.shutdownNow();
        clips.evictAll();
        if(tts!=null)tts.shutdown();
    }
}
