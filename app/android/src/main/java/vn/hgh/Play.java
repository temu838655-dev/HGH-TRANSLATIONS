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
    volatile boolean gameMuted;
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
    CheckBox stt,cloud,bilingual,useCompanion;
    android.speech.tts.TextToSpeech fallback;
    boolean ttsReady;
    void speakFallback(String line){speakFallback(line,line);}
    void speakFallback(String line,String source){
        if(ttsReady&&fallback!=null)CharacterSpeech.speak(this,fallback,line,source,"vi");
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
        final GoldPad controls=new GoldPad(Play.this);
        final SurfaceView video=new SurfaceView(Play.this);
        final LinearLayout toolbar=new LinearLayout(Play.this);
        int videoWidth,videoHeight;
        GameScreen(int width,int height){
            super(Play.this);
            setBackgroundColor(0xff090910);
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
            controls.portrait=tall;
            if(toolbar.getParent()!=null)toolbar.getLayoutParams().width=Math.max(1,Math.min(w,(int)(335*density)));
            int top=tall?(int)(50*density):0;
            int wanted=(int)Math.min(w*(double)videoHeight/videoWidth,h*.47);
            int padHeight=tall?Math.max(0,Math.min((int)(440*density),h-top-wanted)):h;
            if(controls.getVisibility()==GONE)padHeight=0;
            int area=Math.max(1,tall?h-padHeight-top:h);
            LayoutParams panel=(LayoutParams)videoArea.getLayoutParams();
            panel.height=area;panel.topMargin=top;
            controls.getLayoutParams().height=padHeight;
            int fit=Math.max(1,Math.min(w,area*videoWidth/videoHeight));
            video.getLayoutParams().width=fit;
            video.getLayoutParams().height=Math.max(1,fit*videoHeight/videoWidth);
            super.onMeasure(widthSpec,heightSpec);
        }
    }
    void applyOrientation(){
        setRequestedOrientation(portrait.isChecked()?ActivityInfo.SCREEN_ORIENTATION_PORTRAIT:ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }
    protected void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=new FrameLayout(this);root.setBackgroundColor(0xff141416);safeArea(root);setContentView(root);
        form=new ScrollView(this);root.addView(form);fields=new LinearLayout(this);fields.setPadding(64,60,64,80);fields.setOrientation(1);form.addView(fields);
        status=new TextView(this);status.setTextSize(18);status.setTextColor(0xffffd48c);fields.addView(status);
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
        voice=new CheckBox(this);voice.setText("Đọc bằng giọng hệ thống nếu không chọn giọng máy chủ");fields.addView(voice);
        stt=new CheckBox(this);stt.setText("Thay OCR bằng gửi âm thanh game tới Companion để dịch");fields.addView(stt);
        cloud=new CheckBox(this);cloud.setText("Dịch Gemini · gửi chữ OCR tới Companion và dịch vụ AI đã cấu hình");fields.addView(cloud);
        boolean personal=Gemini.has(this);
        useCompanion=new CheckBox(this);
        useCompanion.setText("Gửi chữ qua Companion thay cho khóa cá nhân để dùng giọng máy chủ và TV");
        useCompanion.setVisibility(View.GONE);
        if(personal){
            cloud.setText("Dịch Gemini · gửi chữ OCR trực tiếp tới Google bằng khóa cá nhân");
            fields.addView(useCompanion);
        }
        cloud.setOnCheckedChangeListener((v,on)->{
            if(on)stt.setChecked(false);
            useCompanion.setVisibility(personal&&on?View.VISIBLE:View.GONE);
        });
        stt.setOnCheckedChangeListener((v,on)->{if(on)cloud.setChecked(false);});
        game=field("Mã gói game · mặc định default");
        GamePicker picker=new GamePicker(this);
        companion=field("https://máy-chủ-companion");token=field("Mã Companion");token.setInputType(129);
        token.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        speaker=pick("Không dùng giọng máy chủ","Bắc · Minh Quân","Bắc · Mai Anh","Trung · Quang Sơn","Trung · Ngọc Trân","Nam · Adam","Nam · Kim Thanh");
        String[] rates=new String[13];
        for(int i=0;i<rates.length;i++)rates[i]=String.format(java.util.Locale.US,"Tốc độ đọc · %.1f×",(8+i)/10f);
        speed=pick(rates);
        android.content.SharedPreferences options=SettingsPanel.prefs(this);
        boolean narration=options.getBoolean("narration",false);
        boolean readVoice=narration||options.getBoolean("voice",false);
        game.setText(options.getString("game","default"));
        companion.setText(options.getString("server",""));
        language.setSelection(narration?5:1);
        cloud.setChecked(options.getBoolean("gemini",false));
        voice.setChecked(readVoice);
        bilingual.setChecked(options.getBoolean("bilingual",false));
        speaker.setSelection(readVoice?options.getInt("speaker",0):0);
        speed.setSelection(Math.round(options.getFloat("speed",1f)*10)-8);
        if(getIntent().getBooleanExtra("catalog",false))root.post(picker::show);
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
    private boolean directGemini(){
        return cloud.isChecked()&&!useCompanion.isChecked()&&Gemini.has(this);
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
        if(!pairing&&(stt.isChecked()||cloud.isChecked())&&language.getSelectedItemPosition()==0){
            status.setText("Chọn ngôn ngữ trước khi dịch");return;
        }
        if(!pairing&&(stt.isChecked()||cloud.isChecked()&&!directGemini())&&(!companion.getText().toString().startsWith("https://")||token.length()<24)){
            status.setText("Chọn ngôn ngữ, HTTPS và mã Companion trước");return;
        }
        if(!pairing&&!gameId().equals(SettingsPanel.prefs(this).getString("game","default"))&&gameId().matches("[a-zA-Z0-9_-]{1,64}")){
            SettingsPanel.select(this,gameId(),gameId().equals("default")?"Mặc định":gameId());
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
                spoken=new Spoken(this,screen.videoArea,companion.getText().toString(),token.getText().toString(),lang,preset,gameId(),cloud.isChecked(),directGemini());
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
        GoldPad controls=screen.controls;
        Button back=GoldPad.key(this,"Kết thúc",12,true);
        back.setOnClickListener(v->stopPlay());
        Button rotate=GoldPad.key(this,"↻",22,false);
        rotate.setContentDescription("rotateGameplay");
        rotate.setOnClickListener(v->{
            controls.reset();portrait.toggle();applyOrientation();
        });
        Button toggle=GoldPad.key(this,"Ẩn nút",12,false);
        toggle.setOnClickListener(v->{
            boolean hide=controls.getVisibility()==View.VISIBLE;
            controls.setVisibility(hide?View.GONE:View.VISIBLE);
            if(hide)controls.reset();
            toggle.setText(hide?"Hiện nút":"Ẩn nút");
        });
        Button subtitles=GoldPad.key(this,"CC",14,false);
        subtitles.setContentDescription("Phụ đề và vùng dịch");
        subtitles.setOnClickListener(v->subtitleTools(v));
        Button more=GoldPad.key(this,"•••",14,false);
        more.setContentDescription("Âm thanh, độ sáng và điều khiển");
        more.setOnClickListener(v->playTools(v,controls));
        int dp=Math.round(Play.this.getResources().getDisplayMetrics().density*42);
        LinearLayout toolbar=screen.toolbar;
        // Mixed font sizes must not shift fixed-height buttons below the toolbar.
        toolbar.setBaselineAligned(false);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        for(Button keyButton:new Button[]{back,subtitles,more,rotate,toggle}){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(
                0,dp,keyButton==toggle||keyButton==back?1.55f:1f);
            keyButton.setSingleLine(true);
            if(keyButton==toggle||keyButton==back)
                keyButton.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            lp.leftMargin=dp/17;lp.rightMargin=dp/17;
            toolbar.addView(keyButton,lp);
        }
        FrameLayout.LayoutParams bar=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        bar.topMargin=dp/12;screen.addView(toolbar,bar);
    }

    private void playTools(View anchor,GoldPad controls){
        PopupMenu popup=new PopupMenu(this,anchor);
        Menu items=popup.getMenu();
        items.add(gameMuted?"Bật tiếng game":"Tắt tiếng game").setOnMenuItemClickListener(v->{gameMuted=!gameMuted;return true;});
        items.add("Độ sáng màn hình").setOnMenuItemClickListener(v->{
            SeekBar slider=new SeekBar(this);slider.setMax(100);
            float original=getWindow().getAttributes().screenBrightness;
            slider.setProgress(original<0?50:Math.round(original*100));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onStartTrackingTouch(SeekBar bar){}
                public void onStopTrackingTouch(SeekBar bar){}
                public void onProgressChanged(SeekBar bar,int value,boolean fromUser){
                    WindowManager.LayoutParams params=getWindow().getAttributes();
                    params.screenBrightness=Math.max(.05f,value/100f);getWindow().setAttributes(params);
                }
            });
            new android.app.AlertDialog.Builder(this).setTitle("Độ sáng màn hình")
                .setView(slider).setPositiveButton("Xong",null).setNeutralButton("Tự động",(dialog,i)->{
                    WindowManager.LayoutParams params=getWindow().getAttributes();
                    params.screenBrightness=-1;getWindow().setAttributes(params);
                }).show();return true;
        });
        for(int percent:new int[]{45,70,100}){
            items.add("Độ hiện nút · "+percent+"%").setOnMenuItemClickListener(v->{controls.setAlpha(percent/100f);return true;});
        }
        items.add("Tay cầm đang kết nối").setOnMenuItemClickListener(v->{
            new android.app.AlertDialog.Builder(this).setTitle("Tay cầm").setMessage(PadSettings.devices()+"\n\nKết nối Bluetooth hoặc USB. Đổi nút và vùng chết trong phần thiết lập trước khi chơi.")
                .setPositiveButton("Xong",null).show();return true;
        });
        popup.show();
    }

    private RoiEditor editor;
    private void editScanArea(){
        if(live==null||screen==null||editor!=null)return;
        GameScreen target=screen;
        LiveText session=live;
        int padVisibility=target.controls.getVisibility();
        target.controls.reset();
        if(padVisibility==View.VISIBLE)target.controls.setVisibility(View.INVISIBLE);
        target.toolbar.setVisibility(View.INVISIBLE);
        TextView caption=target.videoArea.findViewWithTag("captions");
        int oldVisibility=caption.getVisibility();
        caption.setVisibility(View.INVISIBLE);
        editor=new RoiEditor(this,session.region(),target.video,null,selection->{
            target.removeView(editor);editor=null;
            target.toolbar.setVisibility(View.VISIBLE);
            target.controls.setVisibility(padVisibility);
            caption.setVisibility(oldVisibility);
            if(selection!=null&&live==session)session.setRegion(selection);
        });
        target.addView(editor,new FrameLayout.LayoutParams(-1,-1));
    }

    private void subtitleTools(View anchor){
        TextView text=screen.videoArea.findViewWithTag("captions");
        if(text==null&&spoken!=null)text=spoken.caption;
        if(text==null){Toast.makeText(this,"Chọn ngôn ngữ dịch trước khi chơi",Toast.LENGTH_SHORT).show();return;}
        final TextView captions=text;
        PopupMenu popup=new PopupMenu(this,anchor);
        Menu menu=popup.getMenu();
        boolean visible=captions.getVisibility()==View.VISIBLE;
        if(live!=null){
            menu.add("Chỉnh vùng quét").setOnMenuItemClickListener(v->{editScanArea();return true;});
            String[] labels={"Dịch hết chữ","Dịch menu","Phụ đề dưới","Phụ đề giữa","Phụ đề trên"};
            int[] regions={-1,-2,70,38,5};
            for(int i=0;i<labels.length;i++){
                final int region=regions[i];
                menu.add(labels[i]).setOnMenuItemClickListener(v->{
                    if(live!=null){live.setRegion(region);live.setVisible(true);}
                    return true;
                });
            }
        }
        menu.add(visible?"Ẩn phụ đề":"Hiện phụ đề").setOnMenuItemClickListener(v->{
            if(live!=null)live.setVisible(!visible);
            else captions.setVisibility(visible?View.INVISIBLE:View.VISIBLE);
            return true;
        });
        menu.add("Kiểu chữ và viền…").setOnMenuItemClickListener(v->{SettingsPanel.show(this,"captions");return true;});
        for(int size:new int[]{14,18,22,26}){
            menu.add("Cỡ chữ · "+size).setOnMenuItemClickListener(v->{SettingsPanel.prefs(this).edit().putInt("size",Math.round(size*100f/17)).apply();return true;});
        }
        popup.show();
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
            long last=0,frame=System.nanoTime();int slot=-1;float volume=-1;
            while(ticket==generation.get()){
                long now=System.nanoTime();
                float desired=gameMuted?0f:duck?.5f:1f;
                if(volume!=desired){volume=desired;track.setVolume(volume);}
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
        if(editor!=null)editor.cancel();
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
    public void onBackPressed(){if(editor!=null)editor.cancel();else if(playing)stopPlay();else super.onBackPressed();}
    protected void onStop(){super.onStop();stopPlay();}
    protected void onDestroy(){generation.incrementAndGet();worker.shutdown();super.onDestroy();}
}
