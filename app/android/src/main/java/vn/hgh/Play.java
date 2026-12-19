package vn.hgh;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.Context;
import android.media.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import android.util.Base64;
import android.security.keystore.*;
import java.nio.ByteBuffer;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class Play extends Activity {
    static { System.loadLibrary("hgh"); }
    static native byte[] pair(String host,boolean ps5,byte[] account,int pin);
    static native boolean wake(String host,boolean ps5,byte[] keys);
    static native int[] recommend(long ptr);
    static native long open(String host,boolean ps5,byte[] keys,int height,int fps,int bitrate);
    static native int read(long ptr,int audio,ByteBuffer data);
    volatile PadSettings pad;
    static native int mapPad(int mask,long map,boolean chords);
    static native void input(long ptr,int buttons,int lx,int ly,int rx,int ry,int lt,int rt);
    static native void close(long ptr);
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final AtomicInteger generation=new AtomicInteger();
    volatile int buttons,touch,lx,ly,rx,ry,lt,rt,hat;
    volatile int slx,sly,srx,sry,tl,tr;
    void addAnalog(boolean left,FrameLayout controls){
        View stick=new View(this){
            float dx,dy;
            final android.graphics.Paint paint=new android.graphics.Paint(1);
            protected void onDraw(android.graphics.Canvas c){
                float radius=getWidth()/2f;
                paint.setColor(0x55324150);c.drawCircle(radius,radius,radius,paint);
                paint.setColor(0xaa60ead1);c.drawCircle(radius+dx*radius*.65f,radius+dy*radius*.65f,radius*.32f,paint);
            }
            public boolean onTouchEvent(MotionEvent e){
                int a=e.getActionMasked();
                if(a==MotionEvent.ACTION_CANCEL||a==MotionEvent.ACTION_UP)dx=dy=0;
                else{
                    dx=e.getX()*2/getWidth()-1;dy=e.getY()*2/getHeight()-1;
                    float distance=(float)Math.max(1,Math.hypot(dx,dy));dx/=distance;dy/=distance;
                }
                if(left){slx=(int)(dx*32767);sly=(int)(dy*32767);}
                else{srx=(int)(dx*32767);sry=(int)(dy*32767);}
                invalidate();return true;
            }
        };
        stick.setContentDescription(left?"Cần trái":"Cần phải");
        int edge=left?Gravity.LEFT:Gravity.RIGHT;
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(0,0,edge|Gravity.BOTTOM);
        lp.bottomMargin=12;controls.addView(stick,lp);
        Button trigger=button(left?"L2":"R2");trigger.setAlpha(.65f);
        trigger.setOnTouchListener((v,e)->{
            int a=e.getActionMasked(),level=a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL?0:255;
            if(left)tl=level;else tr=level;
            return true;
        });
        FrameLayout.LayoutParams spec=new FrameLayout.LayoutParams(0,0,edge|Gravity.TOP);
        spec.topMargin=16;controls.addView(trigger,spec);
    }
    ScrollView form;
    LinearLayout fields;
    EditText host,account,pin,bitrate;
    EditText wan,mesh;
    CheckBox reconnect,portrait;
    int attempt;
    Spinner model,quality;
    Spinner language,band;
    CheckBox voice;
    LiveText live;
    volatile boolean duck;
    volatile Spoken spoken;
    EditText companion,token,game;
    Spinner speaker,speed;
    CheckBox stt,cloud,bilingual;
    android.speech.tts.TextToSpeech fallback;
    boolean ttsReady;
    void speakFallback(String line){
        if(ttsReady&&fallback!=null)fallback.speak(line,0,null,"vi");
    }
    TextView status;
    FrameLayout root;
    GameScreen screen;
    Button start,pairButton;
    volatile boolean playing;
    static final int[] keys={96,97,99,100,21,22,19,20,102,103,106,107,108,109,-1,KeyEvent.KEYCODE_BUTTON_MODE};
    EditText field(String hint){
        EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);e.setSaveEnabled(false);fields.addView(e);return e;
    }
    Spinner pick(String... names){
        Spinner v=new Spinner(this);
        v.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));fields.addView(v);return v;
    }
    Button button(String label){
        Button v=new Button(this);v.setText(label);v.setAllCaps(false);return v;
    }
    static void safeArea(View view){
        if(android.os.Build.VERSION.SDK_INT>=35){
            view.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets edges=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(edges.left,edges.top,edges.right,edges.bottom);
                return insets;
            });
        }
    }
    final class GameScreen extends FrameLayout {
        final FrameLayout videoArea=new FrameLayout(Play.this);
        final FrameLayout controls=new FrameLayout(Play.this);
        final SurfaceView video=new SurfaceView(Play.this);
        int videoWidth,videoHeight;
        GameScreen(int width,int height){
            super(Play.this);
            addView(videoArea);
            addView(controls,new FrameLayout.LayoutParams(-1,-1,Gravity.BOTTOM));
            videoArea.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
            videoSize(width,height);
        }
        void videoSize(int width,int height){
            if(width<=0||height<=0)return;
            videoWidth=width;videoHeight=height;
            video.getHolder().setFixedSize(width,height);
            requestLayout();
        }
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int w=MeasureSpec.getSize(widthSpec),h=MeasureSpec.getSize(heightSpec);
            float density=getResources().getDisplayMetrics().density;
            boolean tall=h>w;
            int padHeight=tall?(controls.getVisibility()==GONE?0:Math.min((int)(280*density),h*45/100)):h;
            int top=tall?(int)(48*density):0;
            int area=Math.max(1,tall?h-padHeight-top:h);
            LayoutParams panel=(LayoutParams)videoArea.getLayoutParams();
            panel.height=area;panel.topMargin=top;
            controls.getLayoutParams().height=padHeight;
            int fit=Math.max(1,Math.min(w,area*videoWidth/videoHeight));
            video.getLayoutParams().width=fit;
            video.getLayoutParams().height=Math.max(1,fit*videoHeight/videoWidth);
            // Fit two button columns and a stick on each side, even on narrow phones.
            int key=Math.max(1,Math.min((int)(46*density),Math.min((w-24)/8,(padHeight-28)/5)));
            for(int i=0;i<controls.getChildCount();i++){
                LayoutParams spec=(LayoutParams)controls.getChildAt(i).getLayoutParams();
                boolean left=(spec.gravity&Gravity.HORIZONTAL_GRAVITY_MASK)==Gravity.LEFT;
                if(i<16){
                    int pos=i<8?i%4:i<12?4+(i-8)/2:i==12||i==13?6:7;
                    spec.width=spec.height=key;
                    spec.bottomMargin=pos/2*key+12;
                    if(left)spec.leftMargin=12+(pos%2)*key;else spec.rightMargin=12+(pos%2)*key;
                }else if(i%2==0){
                    spec.width=spec.height=key*2;
                    if(left)spec.leftMargin=12+key*2;else spec.rightMargin=12+key*2;
                }else{
                    spec.width=key*2;spec.height=key;
                }
            }
            super.onMeasure(widthSpec,heightSpec);
        }
    }
    void applyOrientation(){
        setRequestedOrientation(portrait.isChecked()?ActivityInfo.SCREEN_ORIENTATION_PORTRAIT:ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }
    protected void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=new FrameLayout(this);root.setBackgroundColor(0xff091627);safeArea(root);setContentView(root);
        form=new ScrollView(this);root.addView(form);fields=new LinearLayout(this);fields.setPadding(64,60,64,80);fields.setOrientation(1);form.addView(fields);
        status=new TextView(this);status.setTextSize(18);status.setTextColor(0xff60ead1);fields.addView(status);
        status.setText("Remote Play   /   Bật Remote Play trên console, chọn Liên kết thiết bị.");
        host=field("IPv4 của PlayStation");host.setText(getIntent().getStringExtra("host"));
        model=pick("PS5","PS4");
        account=field("PSN Account ID · Base64 8 byte");
        pin=field("Mã liên kết 8 số");pin.setInputType(18);
        pairButton=button("Ghép và lưu trên máy");fields.addView(pairButton);
        pairButton.setOnClickListener(v->connect(true));
        Button wakeButton=button("Đánh thức qua LAN");fields.addView(wakeButton);
        wakeButton.setOnClickListener(v->{
            String ip=host.getText().toString().trim(),key=tag();
            boolean five=model.getSelectedItemPosition()==0;
            worker.execute(()->{
                try{
                    byte[] data=storage(key,null);
                    boolean ok=data!=null&&wake(ip,five,data);
                    runOnUiThread(()->status.setText(ok?"Đã gửi lệnh đánh thức":"Cần ghép máy và bật đánh thức từ mạng"));
                }catch(Exception e){runOnUiThread(()->status.setText("Không gửi được lệnh"));}
            });
        });
        wan=field("WAN / DDNS của console đã ghép (tùy chọn)");
        mesh=field("Địa chỉ qua VPN riêng (tùy chọn)");
        reconnect=new CheckBox(this);reconnect.setText("Thử nối lại qua LAN → WAN → VPN");reconnect.setChecked(true);fields.addView(reconnect);
        portrait=new CheckBox(this);portrait.setText("Chơi màn hình dọc");fields.addView(portrait);
        quality=pick("720p 30","720p 60","540p 30","540p 60","1080p 30","1080p 60");
        bitrate=field("Bitrate kb/s · để trống để tự chọn");bitrate.setInputType(2);
        language=pick("Tắt dịch trực tiếp","Anh → Việt","Nhật → Việt","Trung → Việt","Hàn → Việt","Đọc Vietsub");
        band=pick("Phụ đề dưới","Phụ đề giữa","Phụ đề trên");
        bilingual=new CheckBox(this);bilingual.setText("Phụ đề OCR song ngữ");fields.addView(bilingual);
        voice=new CheckBox(this);voice.setText("Giọng hệ thống cho OCR trên thiết bị");fields.addView(voice);
        stt=new CheckBox(this);stt.setText("Thay OCR bằng gửi âm thanh game tới Companion để dịch");fields.addView(stt);
        cloud=new CheckBox(this);cloud.setText("Dịch Gemini · gửi chữ OCR tới Companion và dịch vụ AI đã cấu hình");fields.addView(cloud);
        cloud.setOnCheckedChangeListener((v,on)->{if(on)stt.setChecked(false);});
        stt.setOnCheckedChangeListener((v,on)->{if(on)cloud.setChecked(false);});
        game=field("Mã gói game · mặc định default");
        new GamePicker(this);
        companion=field("https://máy-chủ-companion");token=field("Mã Companion");token.setInputType(129);
        token.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        speaker=pick("Chỉ hiện lời thoại","Bắc · Minh Quân","Bắc · Mai Anh","Trung · Quang Sơn","Trung · Ngọc Trân","Nam · Adam","Nam · Kim Thanh");
        speed=pick("Tốc độ đọc · 0.8×","Tốc độ đọc · 0.9×","Tốc độ đọc · 1.0×","Tốc độ đọc · 1.1×","Tốc độ đọc · 1.2×","Tốc độ đọc · 1.3×","Tốc độ đọc · 1.4×","Tốc độ đọc · 1.5×");
        speed.setSelection(2);
        Button settings=button("Tay cầm · Đổi nút và vùng chết");fields.addView(settings);
        settings.setOnClickListener(v->new PadSettings(this).edit(this));
        start=button("Bắt đầu chơi");fields.addView(start);start.setOnClickListener(v->{attempt=0;connect(false);});
        Button cancel=button("Dừng kết nối");fields.addView(cancel);cancel.setOnClickListener(v->stopPlay());
        Button demo=button("Thử H.264 và Vietsub");fields.addView(demo);
        demo.setOnClickListener(v->{
            language.setSelection(5);band.setSelection(0);
            showVideo(generation.incrementAndGet(),"",false,new byte[0],720,30,0);
        });
        Button forget=button("Quên máy đã ghép");fields.addView(forget);
        forget.setOnClickListener(v->{getSharedPreferences("ps",0).edit().remove(tag()).apply();status.setText("Đã xóa thông tin ghép");});
    }
    String tag(){return model.getSelectedItem()+":"+host.getText().toString().trim();}
    byte[] storage(String name,byte[] save)throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        if(!store.containsAlias("hgh.ps")){
            KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder("hgh.ps",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());g.generateKey();
        }
        java.security.Key key=store.getKey("hgh.ps",null);
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        android.content.SharedPreferences prefs=getSharedPreferences("ps",0);
        if(save!=null){
            c.init(Cipher.ENCRYPT_MODE,key);c.updateAAD(name.getBytes("UTF-8"));
            byte[] enc=c.doFinal(save);
            byte[] data=ByteBuffer.allocate(12+enc.length).put(c.getIV()).put(enc).array();
            if(!prefs.edit().putString(name,Base64.encodeToString(data,Base64.NO_WRAP)).commit())throw new java.io.IOException();
            return null;
        }
        byte[] data=Base64.decode(prefs.getString(name,""),Base64.DEFAULT);
        if(data.length!=60)return null;
        c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,data,0,12));c.updateAAD(name.getBytes("UTF-8"));
        return c.doFinal(data,12,data.length-12);
    }
    float voiceSpeed(){return (8+speed.getSelectedItemPosition())/10f;}
    String gameId(){
        String value=game.getText().toString().trim();
        return value.isEmpty()?"default":value;
    }
    void connect(boolean pairing){connect(pairing,null);}
    void connect(boolean pairing,int[] previous){
        String ip=host.getText().toString().trim(),name=tag();
        if(!android.util.Patterns.IP_ADDRESS.matcher(ip).matches()||ip.contains(":")){status.setText("Nhập IPv4 hợp lệ");return;}
        boolean ps5=model.getSelectedItemPosition()==0;
        java.util.List<String> hosts=new java.util.ArrayList<>();hosts.add(ip);
        for(EditText entry:new EditText[]{wan,mesh}){
            String s=entry.getText().toString().trim();
            if(s.isEmpty()||pairing)continue;
            if(s.length()>253||!s.matches("[a-zA-Z0-9.-]+")){status.setText("Địa chỉ phải là tên miền hoặc IPv4");return;}
            hosts.add(s);
        }
        String route=hosts.get(attempt%hosts.size());
        if(!pairing&&(stt.isChecked()||cloud.isChecked())&&!gameId().matches("[a-zA-Z0-9_-]{1,64}")){
            status.setText("Mã game gồm 1–64 chữ Latin, số, dấu - hoặc _");return;
        }
        if(!pairing&&(stt.isChecked()||cloud.isChecked())&&(!companion.getText().toString().startsWith("https://")||token.length()<24||language.getSelectedItemPosition()==0)){
            status.setText("Chọn ngôn ngữ, HTTPS và mã Companion trước");return;
        }
        int mode=quality.getSelectedItemPosition();
        int h=new int[]{720,540,1080}[mode/2],fps=mode%2==0?30:60;
        int rate;
        try{rate=bitrate.length()==0?0:Integer.parseInt(bitrate.getText().toString());if(rate!=0&&(rate<1000||rate>50000))throw new NumberFormatException();}
        catch(Exception e){status.setText("Bitrate từ 1000 đến 50000");return;}
        boolean adaptive=rate==0&&previous!=null;
        final int nextHeight=adaptive?Math.min(h,previous[0]):h;
        final int nextFps=adaptive?Math.min(fps,previous[1]):fps;
        final int nextRate=adaptive?previous[2]:rate;
        String code=pin.getText().toString(),id=account.getText().toString().trim();
        if(pairing&&!code.matches("[0-9]{8}")){status.setText("Mã liên kết cần 8 số");return;}
        pin.setText("");start.setEnabled(false);pairButton.setEnabled(false);
        int ticket=generation.incrementAndGet();
        status.setText(pairing?"Đang ghép…":"Đang mở phiên…");
        worker.execute(()->{
            try{
                if(pairing){
                    byte[] user=Base64.decode(id,Base64.DEFAULT);
                    if(user.length!=8){finishPlay(ticket,"Account ID cần đúng 8 byte");return;}
                    byte[] registered=pair(ip,ps5,user,Integer.parseInt(code));
                    if(registered==null){finishPlay(ticket,"Ghép thất bại. Kiểm tra mã, tài khoản và IP.");return;}
                    if(ticket==generation.get())storage(name,registered);
                    Arrays.fill(registered,(byte)0);finishPlay(ticket,"Đã ghép. Chọn chất lượng và bắt đầu.");return;
                }
                byte[] data=storage(name,null);
                if(data==null){finishPlay(ticket,"Hãy ghép console trước");return;}
                runOnUiThread(()->{if(ticket==generation.get())showVideo(ticket,route,ps5,data,nextHeight,nextFps,nextRate);});
            }catch(Exception ex){finishPlay(ticket,"Kiểm tra Account ID và thông tin ghép máy");}
        });
    }
    void showVideo(int ticket,String ip,boolean ps5,byte[] key,int h,int fps,int rate){
        pad=new PadSettings(this);
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
        playing=true;form.setVisibility(View.GONE);
        applyOrientation();
        screen=new GameScreen(h*16/9,h);
        SurfaceView view=screen.video;
        view.getHolder().addCallback(new SurfaceHolder.Callback(){
            boolean launched;
            public void surfaceChanged(SurfaceHolder holder,int fmt,int w,int height){}
            public void surfaceCreated(SurfaceHolder holder){
                if(launched)return;launched=true;
                Surface surface=holder.getSurface();
                worker.execute(()->stream(ticket,ip,ps5,key,h,fps,rate,surface));
            }
            public void surfaceDestroyed(SurfaceHolder holder){if(ticket==generation.get())stopPlay();}
        });
        root.addView(screen);
        if(!ip.isEmpty()&&(stt.isChecked()||cloud.isChecked())){
            try{
                String lang=new String[]{"","en","ja","zh","ko","vi"}[language.getSelectedItemPosition()];
                String preset=speaker.getSelectedItemPosition()==0?null:speaker.getSelectedItem().toString().split(" · ")[1];
                spoken=new Spoken(this,screen.videoArea,companion.getText().toString(),token.getText().toString(),lang,preset,gameId(),cloud.isChecked());
                fallback=new android.speech.tts.TextToSpeech(this,r->runOnUiThread(()->{
                    if(ticket!=generation.get()||fallback==null||r!=0)return;
                    ttsReady=fallback.setLanguage(java.util.Locale.forLanguageTag("vi-VN"))>=0;
                    fallback.setSpeechRate(voiceSpeed());
                    fallback.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener(){
                        void volume(boolean low){if(ticket==generation.get())duck=low;}
                        public void onStart(String id){volume(true);}
                        public void onDone(String id){volume(false);}
                        public void onError(String id){volume(false);}
                        public void onStop(String id,boolean interrupted){volume(false);}
                    });
                }));
            }catch(Exception e){finishPlay(ticket,"Kiểm tra cấu hình Companion");return;}
        }
        if((spoken==null||spoken.textMode)&&language.getSelectedItemPosition()>0)live=new LiveText(this,view,screen.videoArea,language.getSelectedItemPosition(),spoken==null&&voice.isChecked(),new int[]{70,38,5}[band.getSelectedItemPosition()]);
        FrameLayout controls=screen.controls;
        String[] labels={"×","○","□","△","←","→","↑","↓","L1","R1","L3","R3","☰","Share","Pad","PS"};
        for(int i=0;i<16;i++){
            final int index=i;
            Button b=button(labels[i]);b.setAlpha(.65f);b.setTextSize(12);b.setPadding(0,0,0,0);
            boolean left=i>=4&&i<=7||i==8||i==10||i==13||i==14;
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(0,0,(left?Gravity.LEFT:Gravity.RIGHT)|Gravity.BOTTOM);
            controls.addView(b,lp);
            b.setOnTouchListener((v,e)->{
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:touch|=1<<index;v.performHapticFeedback(1);break;
                    case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:touch&=~(1<<index);break;
                }return true;
            });
        }
        addAnalog(true,controls);addAnalog(false,controls);
        Button back=button("Kết thúc");back.setAlpha(.7f);back.setOnClickListener(v->stopPlay());
        Button rotate=button("↻");
        rotate.setPadding(0,0,0,0);rotate.setTextSize(22);
        rotate.setContentDescription("rotateGameplay");
        rotate.setOnClickListener(v->{
            portrait.toggle();
            applyOrientation();
        });
        Button toggle=button("Ẩn nút");toggle.setAlpha(.7f);
        toggle.setOnClickListener(v->{
            boolean hide=controls.getVisibility()==View.VISIBLE;
            controls.setVisibility(hide?View.GONE:View.VISIBLE);
            if(hide)touch=slx=sly=srx=sry=tl=tr=0;
            toggle.setText(hide?"Hiện nút":"Ẩn nút");
        });
        LinearLayout toolbar=new LinearLayout(this);
        toolbar.addView(toggle);toolbar.addView(rotate,new LinearLayout.LayoutParams((int)(48*getResources().getDisplayMetrics().density),-2));toolbar.addView(back);
        screen.addView(toolbar,new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
    }
    void stream(int ticket,String ip,boolean ps5,byte[] key,int h,int fps,int rate,Surface surface){
        MediaCodec codec=null;AudioTrack track=null;long ptr=0;
        String reason="Phiên đã kết thúc";
        try{
            if(ticket!=generation.get())return;
            byte[] sample=null;
            if(ip.isEmpty()){
                try(java.io.InputStream in=getAssets().open("sample.h264")){
                    java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();
                    byte[] chunk=new byte[8192];int len;
                    while((len=in.read(chunk))>0)data.write(chunk,0,len);
                    sample=data.toByteArray();
                }
            }else{
                ptr=open(ip,ps5,key,h,fps,rate);Arrays.fill(key,(byte)0);
                if(ptr==0)throw new IllegalStateException();
            }
            MediaFormat fmt=MediaFormat.createVideoFormat("video/avc",h*16/9,h);
            fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,2097152);
            codec=MediaCodec.createDecoderByType("video/avc");codec.configure(fmt,surface,null,0);codec.start();
            track=new AudioTrack(AudioManager.STREAM_MUSIC,48000,12,2,Math.max(16384,AudioTrack.getMinBufferSize(48000,12,2)),AudioTrack.MODE_STREAM);
            track.play();
            ByteBuffer pcm=ByteBuffer.allocateDirect(23040);
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            long last=0,frame=System.nanoTime();int slot=-1;boolean quiet=false;
            while(ticket==generation.get()){
                long now=System.nanoTime();
                if(quiet!=duck){quiet=duck;track.setVolume(quiet?.5f:1f);}
                if(now-frame>15000000000L){reason="Không nhận được hình trong 15 giây";break;}
                if(ptr!=0 && now-last>=8000000){
                    input(ptr,mapPad(buttons|hat,pad.mapping,pad.chords)|touch,slx!=0?slx:lx,sly!=0?sly:ly,srx!=0?srx:rx,sry!=0?sry:ry,Math.max(tl,lt),Math.max(tr,rt));
                    last=now;
                }
                pcm.clear();int n=ptr==0?0:read(ptr,1,pcm);
                if(n<0)break;
                if(n>0)track.write(pcm,n,AudioTrack.WRITE_NON_BLOCKING);
                Spoken speech=spoken;
                if(ptr!=0&&speech!=null)speech.poll(ptr);
                if(slot<0)slot=codec.dequeueInputBuffer(0);
                if(slot>=0){
                    ByteBuffer buf=codec.getInputBuffer(slot);buf.clear();
                    if(sample==null)n=read(ptr,0,buf);
                    else if(now-frame>=33333333){buf.put(sample);n=sample.length;}
                    else n=0;
                    if(n<0)break;
                    if(n>0){codec.queueInputBuffer(slot,0,n,now/1000,0);slot=-1;frame=now;}
                }
                int out;
                while((out=codec.dequeueOutputBuffer(info,0))>=0)codec.releaseOutputBuffer(out,true);
                if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    MediaFormat actual=codec.getOutputFormat();
                    int width=actual.getInteger(MediaFormat.KEY_WIDTH),height=actual.getInteger(MediaFormat.KEY_HEIGHT);
                    runOnUiThread(()->{
                        if(generation.get()==ticket&&screen!=null){
                            screen.videoSize(width,height);
                        }
                    });
                }
                Thread.sleep(2);
            }
        }catch(Exception ex){reason="Không mở được phiên hoặc bộ giải mã";}
        finally{
            final int[] profile=ptr!=0?recommend(ptr):null;
            if(ptr!=0){input(ptr,0,0,0,0,0,0,0);close(ptr);}
            if(codec!=null)codec.release();
            if(track!=null)track.release();
            String failure=reason;
            runOnUiThread(()->{
                if(ticket!=generation.get())return;
                stopPlay();
                if(!ip.isEmpty()&&reconnect.isChecked()&&attempt<4){
                    int wait=1000<<attempt++;
                    int token=generation.get();
                    status.setText(failure+" · nối lại sau "+wait/1000+" giây");
                    root.postDelayed(()->{if(token==generation.get())connect(false,profile);},wait);
                }else status.setText(failure);
            });
        }
    }
    void finishPlay(int id,String text){runOnUiThread(()->{if(id==generation.get()){stopPlay();status.setText(text);}});}
    void stopPlay(){
        if(spoken!=null){spoken.close();spoken=null;}
        if(fallback!=null){fallback.shutdown();fallback=null;ttsReady=false;duck=false;}
        if(live!=null){live.close();live=null;}
        generation.incrementAndGet();playing=false;buttons=touch=hat=lx=ly=rx=ry=lt=rt=0;
        slx=sly=srx=sry=tl=tr=0;
        if(screen!=null){root.removeView(screen);screen=null;setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);}form.setVisibility(View.VISIBLE);
        start.setEnabled(true);pairButton.setEnabled(true);status.setText("Đã dừng");
    }
    public boolean dispatchKeyEvent(KeyEvent e){
        if(playing&&(e.isFromSource(InputDevice.SOURCE_GAMEPAD)||e.isFromSource(InputDevice.SOURCE_DPAD))){
            for(int i=0;i<keys.length;i++)if(e.getKeyCode()==keys[i]){
                if(e.getAction()==0)buttons|=1<<i;else buttons&=~(1<<i);return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }
    int axis(MotionEvent e,int a){
        float v=e.getAxisValue(a),dead=pad.dead/100f;
        float normalized=Math.max(0,(Math.min(1,Math.abs(v))-dead)/(1-dead));
        return (int)Math.copySign(normalized*32767,v);
    }
    public boolean onGenericMotionEvent(MotionEvent e){
        if(!playing||!e.isFromSource(InputDevice.SOURCE_JOYSTICK))return super.onGenericMotionEvent(e);
        lx=axis(e,0);ly=axis(e,1);rx=axis(e,11);ry=axis(e,14);
        lt=(int)(255*Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER),e.getAxisValue(MotionEvent.AXIS_BRAKE)));
        rt=(int)(255*Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER),e.getAxisValue(MotionEvent.AXIS_GAS)));
        int x=axis(e,15),y=axis(e,16);hat=(x<0?16:x>0?32:0)|(y<0?64:y>0?128:0);return true;
    }
    public void onBackPressed(){if(playing)stopPlay();else super.onBackPressed();}
    protected void onStop(){super.onStop();stopPlay();}
    protected void onDestroy(){generation.incrementAndGet();worker.shutdown();super.onDestroy();}
}
