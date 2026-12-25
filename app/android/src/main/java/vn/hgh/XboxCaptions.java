package vn.hgh;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

/** Optional on-device English captions for a user-selected Remote Play window. */
public final class XboxCaptions extends Service {
    private static final String CHANNEL="remote_captions";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final HandlerThread worker=new HandlerThread("XboxSubtitleFrames");
    private final AtomicBoolean busy=new AtomicBoolean();
    private final BroadcastReceiver lock=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){stopSelf();}
    };
    private final MediaProjection.Callback callback=new MediaProjection.Callback(){
        public void onStop(){stopSelf();}
        @Override public void onCapturedContentResize(int w,int h){
            if(!closed&&projection!=null)resize(w,h);
        }
    };
    private WindowManager wm;
    private TextView caption;
    private LinearLayout tools;
    private Button select,mute;
    private WebVoice speaker;
    private boolean voiceEnabled;
    private RoiEditor editor;
    private volatile RectF custom;
    private volatile boolean wantPreview;
    private MediaProjection projection;
    private VirtualDisplay display;
    private volatile ImageReader frames;
    private Handler background;
    private Translator translator;
    private TextRecognizer recognizer;
    private volatile boolean closed,ready;
    private boolean listening,direct;
    private String game,style;
    private final java.util.concurrent.ExecutorService network=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final OcrRegion.AutoTracker autoTracker=new OcrRegion.AutoTracker();
    private volatile OcrRegion.Box contentBounds=OcrRegion.Box.fullFrame();
    private volatile OcrRegion.Box lastScanBox=OcrRegion.Box.defaultBottom();
    private volatile boolean lastWasProbe;
    private int contentFrameCount;
    private int band,misses;
    private long last;
    private String previous="";

    @Override public IBinder onBind(Intent intent){return null;}

    @Override public int onStartCommand(Intent request,int flags,int id){
        if(request==null||"stop".equals(request.getAction())){
            stopSelf();
            return START_NOT_STICKY;
        }
        if(projection!=null)return START_NOT_STICKY;
        try{
            SharedPreferences prefs=SettingsPanel.prefs(this);
            boolean hasAnyKey=Gemini.has(this)||OpenAI.has(this)||CompatChat.hasGroq(this);
            direct=(request.getBooleanExtra("gemini",false)||prefs.getBoolean("groq",false)||prefs.getBoolean("openAI",false))&&hasAnyKey;
            promote();
            game=prefs.getString("game","default");
            style=prefs.getString("style."+game,"natural");
            GameDatabase.preload(this,game);
            RectF savedRoi=OcrRegion.loadSavedForGame(prefs,game);
            if(savedRoi!=null)custom=savedRoi;
            voiceEnabled=prefs.getBoolean("narration",false)||prefs.getBoolean("voice",true);
            speaker=new WebVoice(this,new WebVoice.Quiet(){
                @Override public void on(boolean quiet){}
                @Override public void failed(String message){
                    if(!closed&&voiceEnabled)Toast.makeText(XboxCaptions.this,message,Toast.LENGTH_LONG).show();
                }
            });
            Intent consent=request.getParcelableExtra("data");
            int result=request.getIntExtra("resultCode",0);
            if(consent==null||result!=Activity.RESULT_OK||!Settings.canDrawOverlays(this)
                    ||getSystemService(KeyguardManager.class).isKeyguardLocked()){
                stopSelf();
                return START_NOT_STICKY;
            }
            band=request.getIntExtra("band",70);
            if(band!=5&&band!=38)band=70;
            IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(lock,filter,RECEIVER_NOT_EXPORTED);
            else registerReceiver(lock,filter);
            listening=true;
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(result,consent);
            if(projection==null){stopSelf();return START_NOT_STICKY;}
            projection.registerCallback(callback,main);
            wm=getSystemService(WindowManager.class);
            showControls();
            worker.start();
            background=new Handler(worker.getLooper());
            recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            translator=Translation.getClient(new TranslatorOptions.Builder()
                    .setSourceLanguage("en").setTargetLanguage("vi").build());
            if(direct){
                caption.setText("");ready=true;
            }else translator.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                    .addOnCompleteListener(task->{
                        if(closed)return;
                        if(!task.isSuccessful()){fail("Không tải được gói Anh → Việt");return;}
                        caption.setText("");
                        ready=true;
                    });
            displaySize();
        }catch(RuntimeException e){fail("Không thể bắt đầu dịch nổi. Kiểm tra quyền chia sẻ và hiển thị.");}
        return START_NOT_STICKY;
    }

    private void promote(){
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL,"Phụ đề nổi",NotificationManager.IMPORTANCE_LOW));
        Intent cancel=new Intent(this,XboxCaptions.class).setAction("stop");
        PendingIntent action=PendingIntent.getService(this,1,cancel,PendingIntent.FLAG_IMMUTABLE);
        Notification note=new Notification.Builder(this,CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("Đang chia sẻ hình ảnh để dịch")
                .setContentText(direct?"Đang gửi chữ tới AI · không gửi hình":"Anh → Việt trên điện thoại · không lưu hình")
                .setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel,"Dừng",action).build();
        if(Build.VERSION.SDK_INT>=29)startForeground(81,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(81,note);
    }

    private void showControls(){
        int flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_SECURE;
        Button stop=new Button(this);
        stop.setText(direct?"AI · Dừng dịch":"Dừng dịch");
        stop.setAllCaps(false);
        stop.setOnClickListener(v->stopSelf());
        WindowManager.LayoutParams button=new WindowManager.LayoutParams(-2,-2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,flags,PixelFormat.TRANSLUCENT);
        button.gravity=Gravity.TOP|Gravity.END;
        tools=new LinearLayout(this);
        mute=new Button(this);
        mute.setAllCaps(false);
        mute.setText(voiceEnabled?"Tắt đọc":"Đọc");
        mute.setOnClickListener(v->{
            voiceEnabled=!voiceEnabled;
            mute.setText(voiceEnabled?"Tắt đọc":"Đọc");
            if(!voiceEnabled&&speaker!=null)speaker.stop();
        });
        select=new Button(this);
        select.setAllCaps(false);
        select.setText("Vùng quét");
        select.setOnClickListener(v->{
            if(wantPreview){resetPreview();return;}
            wantPreview=true;
            select.setText("Đang chờ hình · Hủy");
        });
        tools.addView(mute);
        tools.addView(select);
        tools.addView(stop);
        wm.addView(tools,button);
        caption=new CaptionView(this);
        caption.setMaxLines(3);
        caption.setBackgroundColor(0xee09090c);
        caption.setText("Đang chuẩn bị gói dịch Anh → Việt…");
        WindowManager.LayoutParams text=new WindowManager.LayoutParams(-2,-2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT);
        text.gravity=Gravity.CENTER_HORIZONTAL|(band==70?Gravity.TOP:Gravity.BOTTOM);
        text.alpha=.88f;
        wm.addView(caption,text);
    }

    private void resetPreview(){
        wantPreview=false;
        select.setText("Vùng quét");
    }

    // Freeze one frame locally so the rectangle maps to the actual shared window.
    private void openEditor(ImageReader source,Bitmap snapshot){
        if(closed||!wantPreview||source!=frames){busy.set(false);return;}
        resetPreview();
        editor=new RoiEditor(this,custom==null?RoiEditor.preset(band):custom,null,snapshot,selection->{
            if(selection!=null){
                custom=selection;autoTracker.reset();previous="";misses=0;
                OcrRegion.saveForGame(SettingsPanel.prefs(this),game,selection);
                caption.setText("");
            }
            wm.removeViewImmediate(editor);
            editor=null;
            caption.setVisibility(View.VISIBLE);
            tools.setVisibility(View.VISIBLE);
            busy.set(false);
        });
        try{
            int flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_SECURE;
            wm.addView(editor,new WindowManager.LayoutParams(-1,-1,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,flags,PixelFormat.TRANSLUCENT));
            tools.setVisibility(View.INVISIBLE);
            caption.setVisibility(View.INVISIBLE);
        }catch(RuntimeException failure){fail("Không thể mở vùng quét");}
    }

    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);
        if(projection!=null&&!closed&&Build.VERSION.SDK_INT<34)displaySize();
    }

    private void displaySize(){
        DisplayMetrics metrics=new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(metrics);
        resize(metrics.widthPixels,metrics.heightPixels);
    }

    // Android 14+ requires resizing the original virtual display rather than creating another.
    private void resize(int w,int h){
        if(w<=0||h<=0||closed)return;
        float scale=Math.min(1f,1280f/Math.max(w,h));
        int width=Math.max(1,Math.round(w*scale)),height=Math.max(1,Math.round(h*scale));
        ImageReader old=frames;
        if(old!=null&&old.getWidth()==width&&old.getHeight()==height)return;
        try{
            if(editor!=null)editor.cancel();
            int density=getResources().getDisplayMetrics().densityDpi;
            ImageReader next=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,3);
            frames=next;
            next.setOnImageAvailableListener(this::read,background);
            if(display==null){
                display=projection.createVirtualDisplay("Phụ đề Anh Việt",width,height,density,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,next.getSurface(),null,main);
                if(display==null)throw new IllegalStateException();
            }else{
                display.resize(width,height,density);
                display.setSurface(next.getSurface());
            }
            contentBounds=OcrRegion.Box.fullFrame();
            contentFrameCount=0;
            previous="";
            if(ready)caption.setText("");
        }catch(RuntimeException e){fail("Không thể đổi kích thước vùng dịch");}
        finally{if(old!=null&&old!=frames)background.post(old::close);}
    }

    private void read(ImageReader reader){
        if(reader!=frames||closed)return;
        try(Image image=reader.acquireLatestImage()){
            long now=SystemClock.elapsedRealtime();
            if(image==null||!ready||now-last<350||busy.get())return;
            last=now;
            int w=image.getWidth(),h=image.getHeight();
            Image.Plane plane=image.getPlanes()[0];
            if(plane.getPixelStride()!=4||h<8||w<8)return;
            ByteBuffer buf=plane.getBuffer();
            int stride=plane.getRowStride();
            if(wantPreview){
                Bitmap snapshot=cropRect(buf,stride,new Rect(0,0,w,h));
                busy.set(true);
                main.post(()->openEditor(reader,snapshot));
                return;
            }
            if(contentFrameCount++%25==0){
                final ByteBuffer probe=buf.duplicate();
                contentBounds=OcrRegion.detectContentBounds((px,py)->{
                    int off=py*stride+4*px;
                    int r=probe.get(off)&0xff,g=probe.get(off+1)&0xff,b=probe.get(off+2)&0xff;
                    return (r*77+g*150+b*29)>>8;
                },w,h);
            }
            RectF area=custom;
            boolean autoOn=OcrRegion.isAutoDetectEnabled(SettingsPanel.prefs(this));
            OcrRegion.Box scanBox=area!=null
                    ?OcrRegion.Box.fromRectF(area)
                    :autoTracker.nextScanBox(autoOn,false,OcrRegion.Box.preset(band));
            lastScanBox=scanBox;
            lastWasProbe=area==null&&autoTracker.isProbing();
            Rect roi=scanBox.toAndroidRect(w,h,area==null?contentBounds:OcrRegion.Box.fullFrame());
            Bitmap crop=cropRect(buf,stride,roi);
            busy.set(true);
            main.post(()->recognize(reader,crop));
        }catch(RuntimeException e){
            if(!closed&&reader==frames)main.post(()->fail("Không đọc được hình ảnh chia sẻ"));
        }
    }

    static Bitmap cropBand(ByteBuffer pixels,int stride,int w,int h,int y){
        return cropRect(pixels,stride,new Rect(w/12,y,w-w/12,y+h/4));
    }

    static Bitmap cropRect(ByteBuffer pixels,int stride,Rect region){
        int x=region.left,y=region.top,width=region.width(),height=region.height();
        ByteBuffer source=pixels.duplicate();
        ByteBuffer roi=ByteBuffer.allocateDirect(width*height*4);
        for(int row=0;row<height;row++){
            int offset=(y+row)*stride+4*x;
            source.limit(offset+width*4).position(offset);
            roi.put(source);
        }
        roi.flip();
        Bitmap crop=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        crop.copyPixelsFromBuffer(roi);
        return crop;
    }

    private void recognize(ImageReader reader,Bitmap bitmap){
        if(closed||reader!=frames){busy.set(false);return;}
        if(!Settings.canDrawOverlays(this)){stopSelf();return;}
        final OcrRegion.Box scannedBox=lastScanBox;
        final boolean probeMode=lastWasProbe;
        final int bw=Math.max(1,bitmap.getWidth()),bh=Math.max(1,bitmap.getHeight());
        recognizer.process(InputImage.fromBitmap(bitmap,0)).addOnCompleteListener(task->{
            if(closed||reader!=frames){busy.set(false);return;}
            String line="";
            float minTop=0f,maxBot=1f;
            if(task.isSuccessful()&&task.getResult()!=null){
                java.util.ArrayList<OcrRegion.DetectedBlock> blocks=new java.util.ArrayList<>();
                for(Text.TextBlock tb:task.getResult().getTextBlocks()){
                    Rect br=tb.getBoundingBox();
                    String txt=tb.getText()==null?"":tb.getText().trim().replaceAll("[ \\t]+"," ");
                    if(txt.isEmpty())continue;
                    if(br!=null)blocks.add(new OcrRegion.DetectedBlock(txt,br.left/(float)bw,br.top/(float)bh,br.right/(float)bw,br.bottom/(float)bh));
                    else blocks.add(new OcrRegion.DetectedBlock(txt,0f,0f,1f,1f));
                }
                OcrRegion.FilteredDialogue dlg=OcrRegion.extractDialogue(blocks,probeMode);
                line=dlg.text;minTop=dlg.minTop;maxBot=dlg.maxBottom;
            }
            if(line.isEmpty()||line.length()>900){
                autoTracker.onEmptyFrame();
                if(++misses>=2){caption.setText("");previous="";TvSender.clearCaption();if(speaker!=null)speaker.stop();}
                busy.set(false);
                return;
            }
            misses=0;
            autoTracker.onDialogueFound(scannedBox,minTop,maxBot);
            final String finalLine=line;
            if(TextDedupe.sameSubtitle(finalLine,previous)){busy.set(false);return;}
            if(GameDatabase.isEnabled(this)){
                GameDatabase.LookupResult dbHit=GameDatabase.lookup(this,game,finalLine);
                if(dbHit.fullHit){
                    previous=finalLine;
                    caption.setText(dbHit.text);
                    TvSender.send(this,dbHit.text);
                    if(voiceEnabled&&speaker!=null)speaker.say(dbHit.text,finalLine);
                    busy.set(false);
                    return;
                }
            }
            if(!direct){local(reader,finalLine);return;}
            // Keep draining the display buffer while a single text request is in flight.
            network.execute(()->{
                if(closed||reader!=frames){busy.set(false);return;}
                try{
                    android.content.Context ctx=getApplicationContext();
                    SharedPreferences prefs=SettingsPanel.prefs(ctx);
                    boolean preferGroq=prefs.getBoolean("groq",false);
                    boolean preferOpenAI=prefs.getBoolean("openAI",false);
                    int[] order=preferGroq?new int[]{2,0,1}:preferOpenAI?new int[]{1,0,2}:new int[]{0,2,1};
                    String text=null;
                    for(int mode:order){
                        if(mode==0&&Gemini.has(ctx)){
                            try{GameDatabase.recordAiCall();text=Gemini.translate(ctx,finalLine,game,style);if(text!=null&&!text.trim().isEmpty())break;}
                            catch(Exception ignored){}
                        }else if(mode==1&&OpenAI.has(ctx)){
                            try{GameDatabase.recordAiCall();text=OpenAI.translate(ctx,finalLine,game,style,java.util.Collections.emptyList(),"Tiếng Việt");if(text!=null&&!text.trim().isEmpty())break;}
                            catch(Exception ignored){}
                        }else if(mode==2&&CompatChat.hasGroq(ctx)){
                            try{GameDatabase.recordAiCall();text=CompatChat.translateGroq(ctx,finalLine,game,style,java.util.Collections.emptyList(),"Tiếng Việt");if(text!=null&&!text.trim().isEmpty())break;}
                            catch(Exception ignored){}
                        }
                    }
                    if(text==null||text.trim().isEmpty())throw new java.io.IOException();
                    GameDatabase.learn(ctx,game,finalLine,text);
                    final String finalText=text;
                    main.post(()->{
                        if(!closed&&reader==frames){
                            previous=finalLine;
                            caption.setText(finalText);
                            TvSender.send(this,finalText);
                            if(voiceEnabled&&speaker!=null)speaker.say(finalText,finalLine);
                        }
                        busy.set(false);
                    });
                }catch(Exception failure){
                    main.post(()->local(reader,finalLine));
                }
            });
        });
    }

    private void local(ImageReader reader,String line){
        if(closed||reader!=frames){busy.set(false);return;}
        translator.translate(line).addOnCompleteListener(result->{
            if(!closed&&reader==frames){
                previous=line;
                if(result.isSuccessful()){
                    String translated=result.getResult();
                    caption.setText(translated);
                    TvSender.send(this,translated);
                    if(voiceEnabled&&speaker!=null)speaker.say(translated,line);
                }else caption.setText(line+"\nChưa có bản dịch ngoại tuyến");
            }
            busy.set(false);
        });
    }

    private void fail(String message){
        if(closed)return;
        Toast.makeText(this,message,Toast.LENGTH_LONG).show();
        stopSelf();
    }

    @Override public void onDestroy(){
        closed=true;
        if(speaker!=null){speaker.close();speaker=null;}
        if(listening)unregisterReceiver(lock);
        if(projection!=null)projection.unregisterCallback(callback);
        if(display!=null)display.release();
        if(projection!=null)projection.stop();
        ImageReader lastReader=frames;
        frames=null;
        if(lastReader!=null)background.post(lastReader::close);
        network.shutdownNow();
        worker.quitSafely();
        if(recognizer!=null)recognizer.close();
        if(translator!=null)translator.close();
        if(caption!=null&&caption.isAttachedToWindow())wm.removeViewImmediate(caption);
        if(editor!=null&&editor.isAttachedToWindow())wm.removeViewImmediate(editor);
        if(tools!=null&&tools.isAttachedToWindow())wm.removeViewImmediate(tools);
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
