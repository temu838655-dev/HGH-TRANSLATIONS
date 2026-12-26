package vn.hgh;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.*;
import android.graphics.drawable.GradientDrawable;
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
    EditText game;
    Spinner speaker,speed;
    CheckBox bilingual;
    Spinner provider;
    TextView status;
    FrameLayout root;
    GameScreen screen;
    Button start,pairButton;
    volatile boolean playing;
    static final int[] keys={96,97,99,100,21,22,19,20,102,103,106,107,108,109,-1,KeyEvent.KEYCODE_BUTTON_MODE};
    EditText field(String hint){
        float d=getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xff141419);bg.setCornerRadius(10*d);bg.setStroke(Math.max(1,Math.round(.75f*d)),0x26ffffff);
        EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);e.setSaveEnabled(false);
        e.setTextColor(0xfff4f2ed);e.setHintTextColor(0xff9b9a9f);e.setTextSize(14);
        e.setBackground(bg);e.setPadding(Math.round(14*d),Math.round(12*d),Math.round(14*d),Math.round(12*d));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=Math.round(8*d);
        fields.addView(e,lp);return e;
    }
    Spinner pick(String... names){
        float d=getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xff141419);bg.setCornerRadius(10*d);bg.setStroke(Math.max(1,Math.round(.75f*d)),0x26ffffff);
        Spinner v=new Spinner(this);
        v.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));
        v.setBackground(bg);v.setMinimumHeight(Math.round(46*d));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=Math.round(8*d);
        fields.addView(v,lp);return v;
    }
    Button button(String label){
        float d=getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xff1c1c23);bg.setCornerRadius(12*d);bg.setStroke(Math.max(1,Math.round(.75f*d)),0x26ffffff);
        Button v=new Button(this);v.setText(label);v.setAllCaps(false);
        v.setTextColor(0xfff4f2ed);v.setTextSize(14);v.setBackground(bg);v.setMinimumHeight(Math.round(46*d));
        return v;
    }
    static void safeArea(View view){
        if(android.os.Build.VERSION.SDK_INT>=30){
            view.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets edges=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(edges.left,edges.top,edges.right,edges.bottom);
                return insets;
            });
        }else{
            int res=view.getResources().getIdentifier("status_bar_height","dimen","android");
            int top=res>0?view.getResources().getDimensionPixelSize(res):0;
            view.setPadding(0,top,0,0);
        }
    }
    private GradientDrawable dusk(){
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TR_BL,
            new int[]{0xff503a2d,0xff211e21,0xff0f1016,0xff161418,0xff35251d});
        return bg;
    }
    final class GameScreen extends FrameLayout {
        final FrameLayout videoArea=new FrameLayout(Play.this);
        final GoldPad controls=new GoldPad(Play.this);
        final SurfaceView video=new SurfaceView(Play.this);
        final FrameLayout toolbar=new FrameLayout(Play.this);
        View gameHeader,quickTools,modeRow;
        final FrameLayout bubble=new FrameLayout(Play.this);
        private final android.os.Handler bubbleHandler=new android.os.Handler(android.os.Looper.getMainLooper());
        private final Runnable collapseTask=this::collapseToolbar;
        private boolean bubbleCollapsed;
        private boolean wasLandscape;
        int videoWidth,videoHeight;
        GameScreen(int width,int height){
            super(Play.this);
            setBackground(dusk());
            addView(videoArea);
            addView(controls,new FrameLayout.LayoutParams(-1,-1,Gravity.BOTTOM));
            videoArea.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
            setupBubble();
            videoSize(width,height);
        }
        private void setupBubble(){
            float d=getResources().getDisplayMetrics().density;
            int size=Math.round(48*d);
            android.graphics.drawable.GradientDrawable ring=new android.graphics.drawable.GradientDrawable();
            ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            ring.setColor(0xd80b0b10);
            ring.setStroke(Math.max(1,Math.round(1.5f*d)),0xffe8cb93);
            bubble.setBackground(ring);
            bubble.setElevation(10*d);
            bubble.setContentDescription("Mở thanh công cụ");
            ImageView icon=new ImageView(Play.this);
            icon.setImageResource(R.drawable.hghmark);
            icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
            android.graphics.drawable.GradientDrawable clip=new android.graphics.drawable.GradientDrawable();
            clip.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            icon.setBackground(clip);
            icon.setClipToOutline(true);
            int pad=Math.round(4*d);
            FrameLayout.LayoutParams ilp=new FrameLayout.LayoutParams(size-pad*2,size-pad*2,Gravity.CENTER);
            bubble.addView(icon,ilp);
            bubble.setVisibility(View.GONE);
            bubble.setAlpha(0.48f);
            bubble.setOnTouchListener(new View.OnTouchListener(){
                float startX,startY,downX,downY;
                boolean moved;
                @Override public boolean onTouch(View v,MotionEvent e){
                    switch(e.getActionMasked()){
                        case MotionEvent.ACTION_DOWN:
                            v.animate().cancel();
                            v.setAlpha(0.96f);
                            startX=v.getX();startY=v.getY();
                            downX=e.getRawX();downY=e.getRawY();
                            moved=false;
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            float dx=e.getRawX()-downX,dy=e.getRawY()-downY;
                            if(Math.hypot(dx,dy)>8*d)moved=true;
                            float nx=Math.max(0,Math.min(getWidth()-v.getWidth(),startX+dx));
                            float ny=Math.max(0,Math.min(getHeight()-v.getHeight(),startY+dy));
                            v.setX(nx);v.setY(ny);
                            return true;
                        case MotionEvent.ACTION_UP:
                            if(!moved){expandToolbar();return true;}
                            float margin=10*d;
                            float targetX=(v.getX()+v.getWidth()/2f<getWidth()/2f)?margin:(getWidth()-v.getWidth()-margin);
                            v.animate().x(targetX).alpha(0.48f).setDuration(220).start();
                            return true;
                        case MotionEvent.ACTION_CANCEL:
                            v.animate().alpha(0.48f).setDuration(180).start();
                            return true;
                    }
                    return false;
                }
            });
            FrameLayout.LayoutParams blp=new FrameLayout.LayoutParams(size,size,Gravity.TOP|Gravity.END);
            blp.rightMargin=Math.round(10*d);
            blp.topMargin=Math.round(72*d);
            addView(bubble,blp);
        }
        void scheduleCollapse(){
            bubbleHandler.removeCallbacks(collapseTask);
            if(!controls.portrait&&toolbar.getVisibility()==View.VISIBLE)
                bubbleHandler.postDelayed(collapseTask,5000L);
        }
        void collapseToolbar(){
            if(controls.portrait||bubbleCollapsed)return;
            bubbleCollapsed=true;
            toolbar.animate().cancel();
            toolbar.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setDuration(180)
                .withEndAction(()->{if(bubbleCollapsed)toolbar.setVisibility(View.GONE);}).start();
            bubble.bringToFront();
            bubble.setVisibility(View.VISIBLE);
            bubble.setScaleX(0.7f);bubble.setScaleY(0.7f);bubble.setAlpha(0f);
            bubble.animate().scaleX(1f).scaleY(1f).alpha(0.48f).setDuration(220).start();
        }
        void expandToolbar(){
            bubbleCollapsed=false;
            bubbleHandler.removeCallbacks(collapseTask);
            bubble.animate().cancel();
            bubble.setVisibility(View.GONE);
            toolbar.animate().cancel();
            toolbar.setVisibility(View.VISIBLE);
            toolbar.setAlpha(0f);toolbar.setScaleX(0.92f);toolbar.setScaleY(0.92f);
            toolbar.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start();
            scheduleCollapse();
        }
        @Override public boolean dispatchTouchEvent(MotionEvent ev){
            if(!controls.portrait&&!bubbleCollapsed&&toolbar.getVisibility()==View.VISIBLE){
                int[] loc=new int[2];toolbar.getLocationOnScreen(loc);
                float rx=ev.getRawX(),ry=ev.getRawY();
                if(rx>=loc[0]&&rx<=loc[0]+toolbar.getWidth()&&ry>=loc[1]&&ry<=loc[1]+toolbar.getHeight())
                    scheduleCollapse();
            }
            return super.dispatchTouchEvent(ev);
        }
        @Override protected void onDetachedFromWindow(){
            bubbleHandler.removeCallbacks(collapseTask);
            super.onDetachedFromWindow();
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
            boolean isLand=!tall;
            if(isLand!=wasLandscape){
                wasLandscape=isLand;
                bubbleHandler.removeCallbacks(collapseTask);
                if(tall){
                    bubbleCollapsed=false;
                    bubble.setVisibility(View.GONE);
                    toolbar.setVisibility(View.VISIBLE);
                    toolbar.setAlpha(1f);toolbar.setScaleX(1f);toolbar.setScaleY(1f);
                }else{
                    bubbleCollapsed=false;
                    bubble.setVisibility(View.GONE);
                    toolbar.setVisibility(View.VISIBLE);
                    toolbar.setAlpha(1f);toolbar.setScaleX(1f);toolbar.setScaleY(1f);
                    post(this::scheduleCollapse);
                }
            }
            if(toolbar.getParent()!=null)toolbar.getLayoutParams().width=Math.max(1,w-Math.round(16*density));
            // Keep the image and touch targets disjoint in portrait. The same
            // controls move back to the header when the phone rotates.
            int top=tall?px(quickTools==null?56:94):0;
            int dock=tall&&quickTools!=null?px(54):0;
            int wanted=(int)Math.min(w*(double)videoHeight/videoWidth,h*.47);
            int padHeight=tall?Math.max(0,Math.min((int)(440*density),h-top-dock-wanted)):h;
            if(controls.getVisibility()==GONE)padHeight=0;
            int area=Math.max(1,tall?h-padHeight-top-dock:h);
            if(quickTools!=null){
                int available=Math.max(1,w-px(16));
                int leftWidth=Math.min(px(258),available/2);
                gameHeader.getLayoutParams().width=tall?available:leftWidth;
                LayoutParams quick=(LayoutParams)quickTools.getLayoutParams();
                quick.gravity=Gravity.TOP|(tall?Gravity.CENTER_HORIZONTAL:Gravity.END);
                quick.width=tall?Math.min(available,px(376)):Math.max(1,Math.min(px(320),available-leftWidth));
                quick.topMargin=tall?top+area-px(1):0;
                LayoutParams modes=(LayoutParams)modeRow.getLayoutParams();
                modes.width=Math.min(available,px(348));
                modes.gravity=Gravity.TOP|(tall?Gravity.CENTER_HORIZONTAL:Gravity.END);
            }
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
    private boolean cleanLaunch;
    private LinearLayout connectingOverlay;
    private TextView connectingText,liveGamePill;

    static String findPairedHost(android.content.Context ctx,String preferred){
        SharedPreferences ps=ctx.getSharedPreferences("ps",0);
        if(preferred!=null){
            String p=preferred.trim();
            if(!p.isEmpty()&&(ps.contains("PS5:"+p)||ps.contains("PS4:"+p)))return p;
        }
        String fallbackPs4="";
        for(String k:ps.getAll().keySet()){
            if(k.startsWith("PS5:")&&k.length()>4)return k.substring(4);
            if(fallbackPs4.isEmpty()&&k.startsWith("PS4:")&&k.length()>4)fallbackPs4=k.substring(4);
        }
        return !fallbackPs4.isEmpty()?fallbackPs4:(preferred==null?"":preferred.trim());
    }
    boolean isCatalogLaunch(){return getIntent().getBooleanExtra("catalog",false);}
    boolean isPlayingNow(){return playing;}
    boolean hasPairedConsole(){
        String ip=findPairedHost(this,host==null?"":host.getText().toString().trim());
        if(ip.isEmpty())return false;
        SharedPreferences ps=getSharedPreferences("ps",0);
        return ps.contains("PS5:"+ip)||ps.contains("PS4:"+ip);
    }
    void onGameChanged(String id){
        if(spoken!=null)spoken.changeGame(id);
        if(live!=null)live.reloadGameRegion(id);
        String title=SettingsPanel.prefs(this).getString("title."+id,id.equals("default")?"Chọn game":id);
        if(gameTitle!=null)gameTitle.setText(title);
        if(liveGamePill!=null)liveGamePill.setText(title+"  ⌄");
    }
    void launchInstantPlay(){
        String ip=findPairedHost(this,host.getText().toString().trim());
        SharedPreferences saved=getSharedPreferences("ps",0);
        boolean ps5=saved.contains("PS5:"+ip), ps4=saved.contains("PS4:"+ip);
        if(ip.isEmpty()||(!ps5&&!ps4)){
            Toast.makeText(this,"Hãy ghép nối PlayStation trước khi chơi",Toast.LENGTH_SHORT).show();
            wizard(1);
            return;
        }
        cleanLaunch=true;
        host.setText(ip);
        SettingsPanel.prefs(this).edit().putString("connect.host",ip).apply();
        model.setSelection(ps5?0:1);
        SharedPreferences cp=SettingsPanel.prefs(this);
        int q=cp.getInt("connect.quality",0),f=cp.getInt("connect.fps",0);
        int height=q==1?540:q==3?1080:720;
        int frame=f==2?60:30;
        quality.setSelection((height==540?2:height==1080?4:0)+(frame==60?1:0));
        int[] kbpsMap={0,3000,6000,10000,15000};
        int bIdx=cp.getInt("connect.bitrate",0);
        if(bIdx>0&&bIdx<kbpsMap.length)bitrate.setText(String.valueOf(kbpsMap[bIdx]));
        showConnectingOverlay("Đang kết nối tới "+(ps5?"PS5":"PS4")+" · "+ip+"…");
        attempt=0;
        connect(false);
    }
    private void showConnectingOverlay(String msg){
        if(modernPanel!=null)modernPanel.setVisibility(View.GONE);
        form.setVisibility(View.GONE);
        if(connectingOverlay==null){
            float d=getResources().getDisplayMetrics().density;
            connectingOverlay=new LinearLayout(this);
            connectingOverlay.setOrientation(LinearLayout.VERTICAL);
            connectingOverlay.setGravity(Gravity.CENTER);
            connectingOverlay.setBackground(dusk());
            connectingOverlay.setPadding(Math.round(28*d),Math.round(28*d),Math.round(28*d),Math.round(28*d));
            ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.hghmark);
            mark.setScaleType(ImageView.ScaleType.CENTER_CROP);
            android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(16*d);bg.setColor(0xff000000);bg.setStroke(Math.max(1,Math.round(d)),0x59d9b675);
            mark.setBackground(bg);mark.setClipToOutline(true);
            connectingOverlay.addView(mark,new LinearLayout.LayoutParams(Math.round(64*d),Math.round(64*d)));
            ProgressBar bar=new ProgressBar(this);bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xffffd28c));
            LinearLayout.LayoutParams blp=new LinearLayout.LayoutParams(Math.round(38*d),Math.round(38*d));
            blp.topMargin=Math.round(18*d);
            connectingOverlay.addView(bar,blp);
            connectingText=new TextView(this);
            connectingText.setTextColor(0xfff4f2ed);connectingText.setTextSize(16);
            connectingText.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(-1,-2);
            tlp.topMargin=Math.round(14*d);
            connectingOverlay.addView(connectingText,tlp);
            Button cancelBtn=button("Quay lại");
            styleOption(cancelBtn,false);
            cancelBtn.setOnClickListener(v->{stopPlay();finish();});
            LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(Math.round(180*d),-2);
            clp.topMargin=Math.round(22*d);
            connectingOverlay.addView(cancelBtn,clp);
            root.addView(connectingOverlay,new FrameLayout.LayoutParams(-1,-1));
        }
        connectingText.setText(msg);
        connectingOverlay.setVisibility(View.VISIBLE);
    }
    protected void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=new FrameLayout(this);root.setBackgroundColor(0xff09090c);safeArea(root);setContentView(root);
        form=new ScrollView(this);root.addView(form);fields=new LinearLayout(this);fields.setPadding(48,48,48,72);fields.setOrientation(LinearLayout.VERTICAL);form.addView(fields);
        status=new TextView(this);status.setTextSize(16);status.setTextColor(0xffd9b675);fields.addView(status);
        status.setText("Remote Play · Bật Remote Play trên console, chọn Liên kết thiết bị.");
        String initialHost=findPairedHost(this,getIntent().getStringExtra("host"));
        host=field("IPv4 của PlayStation");host.setText(initialHost);
        model=pick("PS5","PS4");
        if(!initialHost.isEmpty()){
            SharedPreferences psSaved=getSharedPreferences("ps",0);
            if(psSaved.contains("PS4:"+initialHost)&&!psSaved.contains("PS5:"+initialHost))model.setSelection(1);
        }
        account=field("PSN Account ID · Base64 8 byte");
        pin=field("Mã liên kết 8 số");pin.setInputType(18);
        pairButton=button("Ghép và lưu trên máy");styleOption(pairButton,true);fields.addView(pairButton);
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
        if(getIntent().getBooleanExtra("connectDashboard",false)){
            SharedPreferences cp=SettingsPanel.prefs(this);
            int q=cp.getInt("connect.quality",0),f=cp.getInt("connect.fps",0);
            int height=q==1?540:q==3?1080:720;
            int frame=f==2?60:30;
            int index=(height==540?2:height==1080?4:0)+(frame==60?1:0);
            quality.setSelection(index);
            String remote=cp.getString("connect.location","home");
            if(!remote.equals("home")){
                wan.setText(cp.getString("connect.wan",""));
                mesh.setText(cp.getString("connect.vpn",""));
            }
        }
        bitrate=field("Bitrate kb/s · để trống để tự chọn");bitrate.setInputType(2);
        if(getIntent().getBooleanExtra("connectDashboard",false)){
            int[] kbpsMap={0,3000,6000,10000,15000};
            int bIdx=SettingsPanel.prefs(this).getInt("connect.bitrate",0);
            if(bIdx>0&&bIdx<kbpsMap.length)bitrate.setText(String.valueOf(kbpsMap[bIdx]));
        }
        language=pick("Tắt dịch trực tiếp","Nguồn · Anh","Nguồn · Nhật","Nguồn · Trung","Nguồn · Hàn","Đọc Vietsub");
        band=pick("Phụ đề dưới","Phụ đề giữa","Phụ đề trên");
        bilingual=new CheckBox(this);bilingual.setText("Phụ đề OCR song ngữ");fields.addView(bilingual);
        voice=new CheckBox(this);voice.setText("Đọc phụ đề");fields.addView(voice);
        provider=pick("Dịch trên máy","Gửi chữ OCR tới Gemini","Gửi chữ OCR tới OpenAI","Gửi chữ OCR tới Groq");
        provider.setTag("psTranslationProvider");
        Button engine=button("Cách dịch và khóa cá nhân");fields.addView(engine);
        engine.setOnClickListener(v->SettingsPanel.show(this,"engine"));
        game=field("Mã gói game · mặc định default");
        GamePicker picker=new GamePicker(this);
        currentPicker=picker;
        speaker=pick(SettingsPanel.VOICES);
        String[] rates=new String[13];
        for(int i=0;i<rates.length;i++)rates[i]=String.format(java.util.Locale.US,"Tốc độ đọc · %.1f×",(8+i)/10f);
        speed=pick(rates);
        android.content.SharedPreferences options=SettingsPanel.prefs(this);
        boolean narration=options.getBoolean("narration",false);
        boolean readVoice=narration||options.getBoolean("voice",true);
        game.setText(options.getString("game","default"));
        language.setSelection(narration?5:1);
        provider.setSelection(options.getBoolean("groq",false)?3:options.getBoolean("openAI",false)?2:options.getBoolean("gemini",false)?1:0);
        voice.setChecked(readVoice);
        bilingual.setChecked(options.getBoolean("bilingual",false));
        speaker.setSelection(readVoice?options.getInt("speaker",0):0);
        speed.setSelection(Math.round(options.getFloat("speed",1f)*10)-8);
        boolean catalogMode=getIntent().getBooleanExtra("catalog",false);
        cleanLaunch=catalogMode||getIntent().getBooleanExtra("connectDashboard",false)||getIntent().getBooleanExtra("autoStart",false);
        if(catalogMode)root.post(picker::show);
        Button settings=button("Tay cầm · Đổi nút và vùng chết");fields.addView(settings);
        settings.setOnClickListener(v->new PadSettings(this).edit(this));
        start=button("Bắt đầu chơi");fields.addView(start);start.setOnClickListener(v->{attempt=0;connect(false);});
        Button cancel=button("Dừng kết nối");fields.addView(cancel);cancel.setOnClickListener(v->stopPlay());
        if(getIntent().getBooleanExtra("translate",false))translationUI(picker);
        if(translationBar!=null||(b==null&&getIntent().getBooleanExtra("autoStart",false))){
            String ip=host.getText().toString().trim();
            SharedPreferences saved=getSharedPreferences("ps",0);
            boolean ps4=saved.contains("PS4:"+ip), ps5=saved.contains("PS5:"+ip);
            if(ps4&&!ps5)model.setSelection(1);
            if(ps4!=ps5){
                status.setText("Đang kết nối…");
                if(translationBar==null)showConnectingOverlay("Đang kết nối tới "+(ps5?"PS5":"PS4")+" · "+ip+"…");
                root.post(()->{if(!isFinishing()&&!isDestroyed())start.performClick();});
            }else status.setText(ps4?"Chọn PS4 hoặc PS5 để bắt đầu":"Ghép PlayStation trước khi bắt đầu");
        }
        Button forget=button("Quên máy đã ghép");fields.addView(forget);
        forget.setOnClickListener(v->{getSharedPreferences("ps",0).edit().remove(tag()).apply();status.setText("Đã xóa thông tin ghép");});
        if(getIntent().getBooleanExtra("pairWizard",false)){wizard(1);}
        else{
            buildModernPanel();
            form.setVisibility(View.GONE);
            if(translationBar==null&&!cleanLaunch)modernPanel.setVisibility(View.VISIBLE);
        }
    }
    private ScrollView modernPanel;
    private TextView modernStatus,modernHost;
    private void buildModernPanel(){
        if(modernPanel!=null)return;
        float d=getResources().getDisplayMetrics().density;
        modernPanel=new ScrollView(this);
        modernPanel.setFillViewport(true);
        modernPanel.setBackground(dusk());
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Math.round(20*d),Math.round(18*d),Math.round(20*d),Math.round(28*d));
        modernPanel.addView(body);

        TextView back=new TextView(this);
        back.setText("‹  Quay lại");back.setTextColor(0xffd9b675);back.setTextSize(15);
        back.setPadding(0,Math.round(4*d),Math.round(12*d),Math.round(14*d));
        back.setOnClickListener(v->finish());
        body.addView(back);

        TextView title=new TextView(this);
        title.setText("Chơi trên điện thoại");
        title.setTextColor(0xfff4f2ed);title.setTextSize(22);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        body.addView(title);

        LinearLayout card=new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Math.round(18*d),Math.round(16*d),Math.round(18*d),Math.round(16*d));
        android.graphics.drawable.GradientDrawable cardBg=new android.graphics.drawable.GradientDrawable();
        cardBg.setColor(0xee302d2c);cardBg.setCornerRadius(21*d);
        cardBg.setStroke(Math.max(1,Math.round(d*.75f)),0x26d9b675);
        card.setBackground(cardBg);
        LinearLayout.LayoutParams cardLp=new LinearLayout.LayoutParams(-1,-2);
        cardLp.topMargin=Math.round(14*d);
        body.addView(card,cardLp);

        modernHost=new TextView(this);
        String ipText=host.getText().toString().trim();
        modernHost.setText(model.getSelectedItem()+" · "+(ipText.isEmpty()?"Chưa chọn máy":ipText));
        modernHost.setTextColor(0xffd9b675);modernHost.setTextSize(14);
        card.addView(modernHost);

        modernStatus=new TextView(this);
        modernStatus.setText(status.getText());
        modernStatus.setTextColor(0xffe5e2dc);modernStatus.setTextSize(15);
        modernStatus.setPadding(0,Math.round(8*d),0,0);
        card.addView(modernStatus);

        status.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int b,int c){}
            public void afterTextChanged(android.text.Editable s){
                if(modernStatus!=null)modernStatus.setText(s);
                if(connectingText!=null)connectingText.setText(s);
                if(modernHost!=null&&host!=null&&model!=null){
                    String ip=host.getText().toString().trim();
                    modernHost.setText(model.getSelectedItem()+" · "+(ip.isEmpty()?"Chưa chọn máy":ip));
                }
            }
        });

        // Translation provider selector (re-parented cleanly from legacy form into Sleek v3 card)
        LinearLayout provCard=new LinearLayout(this);
        provCard.setOrientation(LinearLayout.VERTICAL);
        provCard.setPadding(Math.round(14*d),Math.round(12*d),Math.round(14*d),Math.round(12*d));
        provCard.setBackground(blue());
        LinearLayout.LayoutParams pvLp=new LinearLayout.LayoutParams(-1,-2);
        pvLp.topMargin=Math.round(12*d);
        TextView pvLbl=new TextView(this);
        pvLbl.setText("Nguồn dịch phụ đề");pvLbl.setTextColor(0xff9b9a9f);pvLbl.setTextSize(12);
        provCard.addView(pvLbl);
        if(provider.getParent()!=null)((ViewGroup)provider.getParent()).removeView(provider);
        provCard.addView(provider);
        body.addView(provCard,pvLp);

        Button playBtn=button("Bắt đầu chơi");styleOption(playBtn,true);
        playBtn.setOnClickListener(v->{attempt=0;connect(false);});
        body.addView(playBtn);

        Button pairBtn=button("Ghép máy mới");styleOption(pairBtn,false);
        pairBtn.setOnClickListener(v->wizard(1));
        body.addView(pairBtn);

        Button wakeBtn=button("Đánh thức máy (Wake)");styleOption(wakeBtn,false);
        wakeBtn.setOnClickListener(v->{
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
        body.addView(wakeBtn);

        Button engineBtn=button("Cách dịch & khóa API");styleOption(engineBtn,false);
        engineBtn.setOnClickListener(v->SettingsPanel.show(this,"engine"));
        body.addView(engineBtn);

        Button padBtn=button("Tay cầm ảo");styleOption(padBtn,false);
        padBtn.setOnClickListener(v->new PadSettings(this).edit(this));
        body.addView(padBtn);

        Button demoBtn=button("Thử H.264 và Vietsub");styleOption(demoBtn,false);
        demoBtn.setOnClickListener(v->{
            language.setSelection(5);band.setSelection(0);
            showVideo(generation.incrementAndGet(),"",false,new byte[0],720,30,0);
        });
        body.addView(demoBtn);

        Button forgetBtn=button("Quên máy đã ghép");styleOption(forgetBtn,false);
        forgetBtn.setOnClickListener(v->{getSharedPreferences("ps",0).edit().remove(tag()).apply();status.setText("Đã xóa thông tin ghép");});
        body.addView(forgetBtn);

        root.addView(modernPanel,new FrameLayout.LayoutParams(-1,-1));
        modernPanel.setVisibility(View.GONE);
    }
    private int wizardPage;
    private String found="";
    private boolean looking;
    private TextView guide(String text,int size,int tint){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(tint);
        v.setPadding(0,22,0,22);fields.addView(v);return v;
    }
    private void styleOption(Button b,boolean primary){
        float density=getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable shape=new android.graphics.drawable.GradientDrawable();
        shape.setCornerRadius((primary?28:17)*density);
        if(primary){
            shape.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
            shape.setColors(new int[]{0xffffdfa0,0xfff3a155});
        }else shape.setColor(0xef302d2e);
        shape.setStroke(Math.max(1,Math.round(density*.75f)),primary?0x66f5e2ba:0x26ffffff);
        b.setBackground(shape);
        b.setTextColor(primary?0xff16120b:0xfff4f2ed);
        b.setMinHeight(Math.round((primary?52:48)*density));
        b.setPadding(Math.round(14*density),8,Math.round(14*density),8);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.topMargin=Math.round(10*density);b.setLayoutParams(params);
    }
    private Button option(String title,Runnable click){
        Button b=button(title);b.setAllCaps(false);styleOption(b,title.equals("Tiếp tục")||title.equals("Tìm máy"));fields.addView(b);
        b.setOnClickListener(v->click.run());return b;
    }
    private void findMachines(){
        if(looking)return;
        looking=true;found="";wizard(1);
        new Thread(()->{
            String response=Main.discover(getApplicationContext(),"");
            runOnUiThread(()->{
                looking=false;found=response;
                if(!isDestroyed()&&!isFinishing()&&wizardPage==1)wizard(1);
            });
        }).start();
    }
    private void wizard(int step){
        if(modernPanel!=null)modernPanel.setVisibility(View.GONE);
        if(connectingOverlay!=null)connectingOverlay.setVisibility(View.GONE);
        form.setVisibility(View.VISIBLE);
        wizardPage=step;fields.removeAllViews();form.scrollTo(0,0);
        root.setBackground(dusk());
        int pad=Math.round(20*getResources().getDisplayMetrics().density);
        fields.setPadding(pad,pad,pad,pad);
        option(step==1?"‹  Kết nối":"‹  Quay lại",()->{
            if(!pairButton.isEnabled())return;
            if(step==1)finish();else {pin.setText("");wizard(step-1);}
        });
        guide("① Tìm máy    ② Tài khoản    ③ Mã liên kết",13,0xffffd393);
        guide("Bước "+step+" · "+new String[]{"","Tìm máy chơi game","Tài khoản PSN","Mã trên máy"}[step],20,0xfff4f2ed);
        status.setText("");
        if(step==1){
            guide("Bật Remote Play. Để điện thoại và PlayStation cùng mạng Wi-Fi.",14,0xff9b9a9f);
            option(looking?"Đang tìm máy…":"Tìm máy",this::findMachines).setEnabled(!looking);
            guide("Loại máy",13,0xffd9b675);fields.addView(model);
            for(String line:found.split("\n")){
                String ip=line.split(" ")[0];
                if(android.util.Patterns.IP_ADDRESS.matcher(ip).matches())
                    option(line,()->{host.setText(ip);wizard(2);});
                else if(!line.isEmpty())guide(line,16,0xffffffff);
            }
            for(String key:new java.util.ArrayList<>(getSharedPreferences("ps",0).getAll().keySet())){
                if(!key.startsWith("PS4:")&&!key.startsWith("PS5:"))continue;
                final String oldKey=key;
                final String prefix=key.substring(0,4);
                final String oldIp=key.substring(4);
                LinearLayout row=new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                Button pick=button("Đã ghép · "+oldKey);
                styleOption(pick,false);
                pick.setOnClickListener(v->{
                    SettingsPanel.prefs(this).edit().putString("connect.host",oldIp).apply();finish();
                });
                row.addView(pick,new LinearLayout.LayoutParams(0,-2,1f));

                Button editIp=button("Đổi IP");
                styleOption(editIp,false);
                editIp.setPadding(px(10),0,px(10),0);
                editIp.setOnClickListener(v->{
                    EditText input=new EditText(this);
                    input.setSingleLine(true);
                    input.setText(oldIp);
                    input.setHint("IPv4 mới của "+prefix.substring(0,3));
                    new android.app.AlertDialog.Builder(this,android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                        .setTitle("Đổi IP (không cần ghép lại)")
                        .setView(input)
                        .setPositiveButton("Lưu",(d,w)->{
                            String newIp=input.getText().toString().trim();
                            if(newIp.contains(":")||!android.util.Patterns.IP_ADDRESS.matcher(newIp).matches()){
                                Toast.makeText(this,"IPv4 không hợp lệ",Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if(newIp.equals(oldIp))return;
                            try{
                                byte[] cred=storage(oldKey,null);
                                if(cred==null){
                                    Toast.makeText(this,"Không đọc được khóa ghép cũ",Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                storage(prefix+newIp,cred);
                                getSharedPreferences("ps",0).edit().remove(oldKey).apply();
                                android.content.SharedPreferences sp=SettingsPanel.prefs(this);
                                if(oldIp.equals(sp.getString("connect.host",""))){
                                    sp.edit().putString("connect.host",newIp).apply();
                                }
                                host.setText(newIp);
                                Toast.makeText(this,"Đã đổi IP sang "+newIp,Toast.LENGTH_SHORT).show();
                                wizard(1);
                            }catch(Exception ex){
                                Toast.makeText(this,"Lỗi lưu IP mới",Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton("Hủy",null).show();
                });
                LinearLayout.LayoutParams elp=new LinearLayout.LayoutParams(-2,-2);elp.leftMargin=px(6);
                row.addView(editIp,elp);

                Button del=button("Xóa");
                styleOption(del,false);
                del.setTextColor(0xffff8a80);
                del.setPadding(px(10),0,px(10),0);
                del.setOnClickListener(v->{
                    new android.app.AlertDialog.Builder(this,android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                        .setTitle("Xóa máy đã ghép?")
                        .setMessage("Xóa thông tin ghép của "+oldKey+" khỏi điện thoại?")
                        .setPositiveButton("Xóa",(d,w)->{
                            getSharedPreferences("ps",0).edit().remove(oldKey).apply();
                            android.content.SharedPreferences sp=SettingsPanel.prefs(this);
                            if(oldIp.equals(sp.getString("connect.host",""))){
                                sp.edit().remove("connect.host").apply();
                            }
                            wizard(1);
                        })
                        .setNegativeButton("Hủy",null).show();
                });
                LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-2,-2);dlp.leftMargin=px(6);
                row.addView(del,dlp);

                LinearLayout.LayoutParams rlp=new LinearLayout.LayoutParams(-1,-2);rlp.topMargin=px(8);
                fields.addView(row,rlp);
            }
            LinearLayout manual=new LinearLayout(this);manual.setOrientation(LinearLayout.VERTICAL);
            manual.setVisibility(host.length()==0&&found.isEmpty()?View.GONE:View.VISIBLE);
            option("Nhập địa chỉ bằng tay  ⌄",()->manual.setVisibility(manual.isShown()?View.GONE:View.VISIBLE));
            TextView help=new TextView(this);help.setText("Cài đặt → Mạng → Xem trạng thái kết nối. Nhập địa chỉ IPv4 của máy.");
            help.setTextColor(0xffd2eaff);manual.addView(help);
            if(host.getParent()!=null)((ViewGroup)host.getParent()).removeView(host);
            manual.addView(host);fields.addView(manual);
            option("Tiếp tục",()->{
                String ip=host.getText().toString().trim();
                if(ip.contains(":")||!android.util.Patterns.IP_ADDRESS.matcher(ip).matches()){
                    manual.setVisibility(View.VISIBLE);host.setError("Nhập IPv4 hợp lệ");return;
                }
                wizard(2);
            });
            if(!looking&&found.isEmpty()){findMachines();return;}
        }else if(step==2){
            guide(tag()+"\nNhập PSN Account ID dạng Base64 của người chơi. Không nhập mật khẩu.",16,0xffd2eaff);
            fields.addView(account);
            option("Tiếp tục",()->{
                try{if(Base64.decode(account.getText().toString().trim(),Base64.DEFAULT).length==8){wizard(3);return;}}
                catch(IllegalArgumentException ignored){}
                account.setError("Account ID cần đúng 8 byte Base64");
            });
        }else{
            guide(model.getSelectedItemPosition()==0?"Cài đặt → Hệ thống → Remote Play → Liên kết thiết bị":"Cài đặt → Cài đặt kết nối Remote Play → Thêm thiết bị",16,0xffd2eaff);
            fields.addView(pin);styleOption(pairButton,true);fields.addView(pairButton);
        }
        fields.addView(status);
    }
    String tag(){return model.getSelectedItem()+":"+host.getText().toString().trim();}
    byte[] storage(String name,byte[] save)throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        if(!store.containsAlias("hgh.ps")){
            KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder("hgh.ps",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());g.generateKey();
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
        java.util.List<String> hosts=new java.util.ArrayList<>();
        boolean away=!"home".equals(SettingsPanel.prefs(this).getString("connect.location","home"));
        if(!away)hosts.add(ip);
        for(EditText entry:new EditText[]{wan,mesh}){
            String s=entry.getText().toString().trim();
            if(s.isEmpty()||pairing)continue;
            if(s.length()>253||!s.matches("[a-zA-Z0-9.-]+")){status.setText("Địa chỉ phải là tên miền hoặc IPv4");return;}
            hosts.add(s);
        }
        if(away||hosts.isEmpty())hosts.add(ip);
        String route=hosts.get(attempt%hosts.size());
        if(!pairing&&provider.getSelectedItemPosition()!=0&&!gameId().matches("[a-zA-Z0-9_-]{1,64}")){
            status.setText("Mã game gồm 1–64 chữ Latin, số, dấu - hoặc _");return;
        }
        if(!pairing&&provider.getSelectedItemPosition()!=0&&language.getSelectedItemPosition()==0){
            status.setText("Chọn ngôn ngữ trước khi dịch");return;
        }
        if(!pairing&&provider.getSelectedItemPosition()!=0&&language.getSelectedItemPosition()!=5){
            boolean anyKey=Gemini.has(this)||OpenAI.has(this)||CompatChat.hasGroq(this);
            if(!anyKey){
                int pIdx=provider.getSelectedItemPosition();
                String pName=pIdx==3?"Groq":pIdx==2?"OpenAI":"Gemini";
                status.setText("Mở Cách dịch để thêm khóa "+pName+" hoặc chọn dịch trên máy.");
                return;
            }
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
        pin.setText("");provider.setEnabled(false);start.setEnabled(false);pairButton.setEnabled(false);
        int ticket=generation.incrementAndGet();
        status.setText(pairing?"Đang ghép…":"Đang kết nối…");
        worker.execute(()->{
            try{
                if(pairing){
                    byte[] user=Base64.decode(id,Base64.DEFAULT);
                    if(user.length!=8){finishPlay(ticket,"Account ID cần đúng 8 byte");return;}
                    byte[] registered=pair(ip,ps5,user,Integer.parseInt(code));
                    if(registered==null){finishPlay(ticket,"Ghép thất bại. Kiểm tra mã, tài khoản và IP.");return;}
                    if(ticket==generation.get()){
                        storage(name,registered);
                        SettingsPanel.prefs(this).edit().putString("connect.host",ip).apply();
                        runOnUiThread(()->{
                            if(ticket!=generation.get()||isFinishing()||isDestroyed())return;
                            boolean leave=wizardPage==3;
                            stopPlay();
                            status.setText("Đã ghép. Chọn chất lượng và bắt đầu.");
                            welcome=new PairWelcome(this,()->{if(leave)finish();});
                        });
                    }
                    Arrays.fill(registered,(byte)0);return;
                }
                byte[] data=storage(name,null);
                if(data==null){finishPlay(ticket,"Hãy ghép console trước");return;}
                if(attempt==0&&SettingsPanel.prefs(this).getBoolean("connect.autoWake",true)){
                    try{wake(route,ps5,data);}catch(Exception ignored){}
                }
                runOnUiThread(()->{if(ticket==generation.get())showVideo(ticket,route,ps5,data,nextHeight,nextFps,nextRate);});
            }catch(Exception ex){finishPlay(ticket,"Kiểm tra Account ID và thông tin ghép máy");}
        });
    }
    private LinearLayout translationBar,connectionCard;
    private TextView consoleBadge;
    private ProgressBar connecting;
    private View blackout;
    private float normalBrightness;
    boolean hasPicture;
    private int px(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private android.graphics.drawable.GradientDrawable blue(){
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xe82b292a);bg.setCornerRadius(px(21));bg.setStroke(Math.max(1,px(1)/2),0x66d6b98b);return bg;
    }
    private TextView tool(String title,View.OnClickListener click){
        TextView v=new TextView(this);v.setGravity(Gravity.CENTER);v.setText(title);v.setTextColor(0xffd9b675);
        v.setTextSize(14);v.setMinHeight(px(48));v.setPadding(px(2),px(5),px(2),px(5));
        v.setOnClickListener(click);return v;
    }
    private void addTool(LinearLayout row,String title,View.OnClickListener click){
        TextView v=tool(title,click);
        v.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        row.addView(v,new LinearLayout.LayoutParams(0,px(64),1));
    }
    private void toggleBlackout(){
        WindowManager.LayoutParams params=getWindow().getAttributes();
        if(blackout!=null){
            root.removeView(blackout);blackout=null;params.screenBrightness=normalBrightness;
        }else{
            normalBrightness=params.screenBrightness;params.screenBrightness=.01f;
            blackout=new View(this);blackout.setBackgroundColor(0xff000000);
            blackout.setContentDescription("Chạm để bật màn hình");
            blackout.setOnClickListener(v->toggleBlackout());root.addView(blackout);
            Toast.makeText(this,"Chạm để bật lại. Không khóa điện thoại.",Toast.LENGTH_SHORT).show();
        }
        getWindow().setAttributes(params);
    }
    private void voiceMenu(View anchor){
        PopupMenu popup=new PopupMenu(this,anchor);Menu menu=popup.getMenu();
        menu.add("Giọng nhân vật").setOnMenuItemClickListener(v->{SettingsPanel.show(this,"cast");return true;});
        menu.add("Tiếng game trên điện thoại").setCheckable(true).setChecked(!gameMuted)
            .setOnMenuItemClickListener(v->{gameMuted=!gameMuted;return true;});
        SharedPreferences vp=SettingsPanel.prefs(this);
        boolean tvPaired=TvSender.paired();
        menu.add(tvPaired?"Đọc trên loa TV":"Đọc trên loa TV · chưa ghép TV")
            .setCheckable(tvPaired).setChecked(tvPaired&&vp.getBoolean("tvSpeak",true)).setEnabled(tvPaired)
            .setOnMenuItemClickListener(v->{vp.edit().putBoolean("tvSpeak",!vp.getBoolean("tvSpeak",true)).apply();return true;});
        for(boolean enabled:new boolean[]{true,false}){
            menu.add(enabled?"Đọc trên điện thoại":"Tắt đọc").setCheckable(true).setChecked(voice.isChecked()==enabled)
                .setOnMenuItemClickListener(v->{
                    voice.setChecked(enabled);SettingsPanel.prefs(this).edit().putBoolean("voice",enabled).apply();
                    if(live!=null)live.setVoice(enabled);return true;
                });
        }
        menu.add("Cài đặt giọng đọc").setOnMenuItemClickListener(v->{SettingsPanel.show(this,"voice");return true;});
        popup.show();
    }
    private android.graphics.drawable.GradientDrawable sheetBox(int fill,int stroke,int radiusDp){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
        d.setColor(fill);d.setCornerRadius(px(radiusDp));d.setStroke(Math.max(1,px(1)/2),stroke);return d;
    }
    private android.graphics.drawable.GradientDrawable goldPill(int radiusDp){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            new int[]{0xfff3dfb6,0xffd9b675,0xffa98140});
        d.setCornerRadius(px(radiusDp));return d;
    }
    private Switch goldSwitch(String title,String key,boolean def,SharedPreferences prefs){
        Switch s=new Switch(this);s.setText(title);s.setTextColor(0xfff4f2ed);s.setTextSize(14);
        s.setMinHeight(px(46));s.setChecked(prefs.getBoolean(key,def));
        s.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean(key,on).apply());
        return s;
    }
    private void frameMenu(View anchor){
        SharedPreferences prefs=SettingsPanel.prefs(this);
        android.app.Dialog dialog=new android.app.Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll=new ScrollView(this);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(px(16),px(14),px(16),px(22));
        android.graphics.drawable.GradientDrawable sheetBg=new android.graphics.drawable.GradientDrawable();
        sheetBg.setColor(0xf8111116);sheetBg.setCornerRadii(new float[]{px(20),px(20),px(20),px(20),0,0,0,0});
        sheetBg.setStroke(Math.max(1,px(1)/2),0x33ffffff);
        body.setBackground(sheetBg);scroll.addView(body);

        // Header: Chỉnh khung | Đặt lại | ×
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading=new TextView(this);heading.setText("Chỉnh khung");heading.setTextSize(20);
        heading.setTextColor(0xfff7f4ee);heading.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        TextView resetBtn=tool("Đặt lại",v->{
            if(live!=null)live.resetToDefaultRegion();
            else OcrRegion.clearForGame(prefs,gameId());
            Toast.makeText(this,"Đã khôi phục vùng OCR mặc định (90% × 30%)",Toast.LENGTH_SHORT).show();
        });
        resetBtn.setTextSize(13);resetBtn.setTextColor(0xfff4f2ed);
        resetBtn.setBackground(sheetBox(0xff23232b,0x26ffffff,16));resetBtn.setPadding(px(14),px(0),px(14),px(0));
        resetBtn.setMinHeight(px(36));header.addView(resetBtn);
        TextView closeBtn=tool("×",v->dialog.dismiss());closeBtn.setTextSize(20);closeBtn.setTextColor(0xffb5b3ba);
        closeBtn.setBackground(sheetBox(0xff23232b,0x26ffffff,18));closeBtn.setMinHeight(px(36));
        LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(px(36),px(36));clp.leftMargin=px(8);
        header.addView(closeBtn,clp);
        body.addView(header);

        // Segmented tabs: Chỉnh khung | Hiển thị trên TV
        LinearLayout tabs=new LinearLayout(this);tabs.setBackground(sheetBox(0xff0b0b0f,0x22ffffff,12));
        tabs.setPadding(px(3),px(3),px(3),px(3));
        LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(-1,-2);tlp.topMargin=px(12);tlp.bottomMargin=px(12);
        body.addView(tabs,tlp);
        LinearLayout scan=new LinearLayout(this);scan.setOrientation(LinearLayout.VERTICAL);
        LinearLayout tv=new LinearLayout(this);tv.setOrientation(LinearLayout.VERTICAL);tv.setVisibility(View.GONE);
        body.addView(scan);body.addView(tv);

        TextView tabScan=tool("Chỉnh khung",null),tabTv=tool("Hiển thị trên TV",null);
        tabScan.setTextSize(13);tabTv.setTextSize(13);tabScan.setMinHeight(px(38));tabTv.setMinHeight(px(38));
        tabs.addView(tabScan,new LinearLayout.LayoutParams(0,px(38),1));
        tabs.addView(tabTv,new LinearLayout.LayoutParams(0,px(38),1));
        Runnable[] showTab={null};
        showTab[0]=()->{
            boolean isScan=scan.getVisibility()==View.VISIBLE;
            tabScan.setBackground(isScan?sheetBox(0xff2f2e36,0x33d9b675,9):null);
            tabTv.setBackground(!isScan?sheetBox(0xff2f2e36,0x33d9b675,9):null);
            tabScan.setTextColor(isScan?0xfff7f4ee:0xff9b9a9f);
            tabTv.setTextColor(!isScan?0xfff7f4ee:0xff9b9a9f);
        };
        tabScan.setOnClickListener(v->{scan.setVisibility(View.VISIBLE);tv.setVisibility(View.GONE);showTab[0].run();});
        tabTv.setOnClickListener(v->{scan.setVisibility(View.GONE);tv.setVisibility(View.VISIBLE);showTab[0].run();});
        showTab[0].run();

        // Tab 1: Chỉnh khung (photo-5)
        LinearLayout previewBox=new LinearLayout(this);previewBox.setOrientation(LinearLayout.VERTICAL);
        previewBox.setGravity(Gravity.CENTER);previewBox.setPadding(px(16),px(18),px(16),px(18));
        previewBox.setBackground(sheetBox(0xff191920,0x22ffffff,14));
        TextView previewState=new TextView(this);previewState.setGravity(Gravity.CENTER);
        previewState.setTextColor(0xfff4f2ed);previewState.setTextSize(15);
        previewState.setText(live!=null&&hasPicture?"Đang nhận hình từ PlayStation":"Chưa có hình từ PlayStation");
        previewBox.addView(previewState);
        LinearLayout frameHint=new LinearLayout(this);frameHint.setOrientation(LinearLayout.VERTICAL);
        frameHint.setPadding(px(10),px(6),px(10),px(6));
        frameHint.setBackground(sheetBox(0x1fd9b675,0xffd9b675,8));
        TextView frameTag=new TextView(this);frameTag.setText("Phụ đề");frameTag.setTextSize(11);
        frameTag.setTextColor(0xff16120b);frameTag.setBackground(goldPill(5));
        frameTag.setPadding(px(6),px(2),px(6),px(2));
        frameHint.addView(frameTag,new LinearLayout.LayoutParams(-2,-2));
        TextView frameDesc=new TextView(this);frameDesc.setText("Vùng mặc định 90% × 30% (cách đáy 5%) · tự tìm vị trí phụ đề");
        frameDesc.setTextSize(12);frameDesc.setTextColor(0xffe8cb93);frameDesc.setPadding(0,px(4),0,0);
        frameHint.addView(frameDesc);
        LinearLayout.LayoutParams flp=new LinearLayout.LayoutParams(-1,-2);flp.topMargin=px(12);
        previewBox.addView(frameHint,flp);
        scan.addView(previewBox);

        LinearLayout tipCard=new LinearLayout(this);tipCard.setOrientation(LinearLayout.VERTICAL);
        tipCard.setPadding(px(12),px(10),px(12),px(10));
        tipCard.setBackground(sheetBox(0x18e06c5c,0x44e06c5c,12));
        TextView tipTitle=new TextView(this);tipTitle.setText("Tránh kéo khung to cả màn hình");
        tipTitle.setTextColor(0xfff09a8e);tipTitle.setTextSize(13);
        tipTitle.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        tipCard.addView(tipTitle);
        TextView tipBody=new TextView(this);tipBody.setText("Kéo khung vừa đủ vùng phụ đề để quét nhanh và dịch chính xác hơn.");
        tipBody.setTextColor(0xffc7b5b3);tipBody.setTextSize(12);tipBody.setPadding(0,px(2),0,0);
        tipCard.addView(tipBody);
        LinearLayout.LayoutParams tiplp=new LinearLayout.LayoutParams(-1,-2);tiplp.topMargin=px(10);
        scan.addView(tipCard,tiplp);

        TextView edit=tool("Kéo và thay đổi cỡ khung",v->{dialog.dismiss();editScanArea();});
        edit.setEnabled(live!=null&&hasPicture);edit.setAlpha(edit.isEnabled()?1:.45f);
        edit.setBackground(sheetBox(0xff23232b,0x33d9b675,12));
        LinearLayout.LayoutParams elp=new LinearLayout.LayoutParams(-1,px(46));elp.topMargin=px(10);
        scan.addView(edit,elp);

        LinearLayout readCard=new LinearLayout(this);readCard.setOrientation(LinearLayout.VERTICAL);
        readCard.setPadding(px(14),px(12),px(14),px(12));
        readCard.setBackground(sheetBox(0xff191920,0x22ffffff,14));
        TextView readTitle=new TextView(this);readTitle.setText("Chữ đọc được trong khung");
        readTitle.setTextColor(0xffe8cb93);readTitle.setTextSize(13);readCard.addView(readTitle);
        TextView read=new TextView(this);read.setTextColor(0xffb5b3ba);read.setTextSize(13);
        read.setPadding(0,px(4),0,px(6));
        read.setText(live!=null&&hasPicture?live.detected():"Đang chờ hình từ PlayStation.");
        readCard.addView(read);
        readCard.addView(goldSwitch("Tự động tìm vị trí phụ đề",OcrRegion.PREF_AUTO_DETECT,true,prefs));
        readCard.addView(goldSwitch("Chữ hiện dần","progressive",false,prefs));
        LinearLayout.LayoutParams rclp=new LinearLayout.LayoutParams(-1,-2);rclp.topMargin=px(10);
        scan.addView(readCard,rclp);
        scan.addView(tool("Nhận diện chữ / Tần suất quét OCR…",v->SettingsPanel.show(this,"ocr")));

        // Tab 2: Hiển thị trên TV (photo-3 & photo-4)
        TextView notice=new TextView(this);notice.setTextColor(TvSender.paired()?0xff34c77b:0xff9b9a9f);notice.setTextSize(12);
        notice.setText(TvSender.paired()?"● Đã ghép TV":"Chưa nối TV: tùy chỉnh vẫn được lưu và áp dụng ngay khi nối.");
        tv.addView(notice);

        LinearLayout tvPreview=new LinearLayout(this);tvPreview.setOrientation(LinearLayout.VERTICAL);
        tvPreview.setGravity(Gravity.CENTER);tvPreview.setPadding(px(14),px(18),px(14),px(18));
        tvPreview.setBackground(sheetBox(0xff101118,0x22ffffff,14));
        CaptionView sample=new CaptionView(this);
        sample.setText("Lucia: Đi thôi, sắp trễ rồi!");
        sample.setGravity(Gravity.CENTER);
        tvPreview.addView(sample,new LinearLayout.LayoutParams(-2,-2));
        TvSender.applyPreviewTheme(this,sample,prefs);
        LinearLayout.LayoutParams tvplp=new LinearLayout.LayoutParams(-1,-2);tvplp.topMargin=px(8);
        tv.addView(tvPreview,tvplp);

        TextView themeLbl=new TextView(this);themeLbl.setText("Kiểu nền phụ đề TV (10 mẫu)");
        themeLbl.setTextColor(0xffb5b3ba);themeLbl.setTextSize(13);themeLbl.setPadding(0,px(10),0,px(6));
        tv.addView(themeLbl);
        HorizontalScrollView themeScroll=new HorizontalScrollView(this);themeScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout themeRow=new LinearLayout(this);themeRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView[] themeChips=new TextView[TvSender.THEME_NAMES.length];
        Runnable refreshThemes=()->{
            int curTheme=Math.max(0,Math.min(10,prefs.getInt("tvTheme",0)));
            for(int i=0;i<themeChips.length;i++){
                boolean sel=curTheme==i;
                themeChips[i].setBackground(sheetBox(sel?0xffd9b675:0xff23232b,sel?0xfff3dfb6:0x26ffffff,14));
                themeChips[i].setTextColor(sel?0xff16120b:0xfff4f2ed);
            }
            TvSender.applyPreviewTheme(this,sample,prefs);
        };
        for(int i=0;i<TvSender.THEME_NAMES.length;i++){
            final int ti=i;
            TextView chip=new TextView(this);
            chip.setText(TvSender.THEME_NAMES[i]);chip.setTextSize(12);chip.setSingleLine(true);
            chip.setPadding(px(12),px(7),px(12),px(7));
            chip.setOnClickListener(v->{prefs.edit().putInt("tvTheme",ti).apply();refreshThemes.run();});
            themeChips[i]=chip;
            LinearLayout.LayoutParams tclp=new LinearLayout.LayoutParams(-2,-2);tclp.rightMargin=px(6);
            themeRow.addView(chip,tclp);
        }
        refreshThemes.run();
        themeScroll.addView(themeRow);
        tv.addView(themeScroll);

        LinearLayout testRow=new LinearLayout(this);testRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView showTest=tool("▶  Hiển thị thử trên TV",v->{
            if(TvSender.paired())TvSender.send(this,"HGH Translator · Lucia: Đi thôi, sắp trễ rồi!");
            else Toast.makeText(this,"Ghép TV trước khi gửi thử",Toast.LENGTH_SHORT).show();
        });
        showTest.setTextColor(0xff16120b);showTest.setBackground(sheetBox(0xfff4f2ed,0xffffffff,18));
        showTest.setMinHeight(px(40));showTest.setPadding(px(16),0,px(16),0);
        testRow.addView(showTest,new LinearLayout.LayoutParams(-2,px(40)));
        TextView speakTest=tool("Đọc thử",v->{
            if(live!=null)live.setVoice(true);
            Toast.makeText(this,"Đã bật đọc phụ đề thử",Toast.LENGTH_SHORT).show();
        });
        speakTest.setTextColor(0xfff4f2ed);speakTest.setBackground(sheetBox(0xff23232b,0x26ffffff,18));
        speakTest.setMinHeight(px(40));speakTest.setPadding(px(14),0,px(14),0);
        LinearLayout.LayoutParams slp=new LinearLayout.LayoutParams(-2,px(40));slp.leftMargin=px(8);
        testRow.addView(speakTest,slp);
        LinearLayout.LayoutParams trlp=new LinearLayout.LayoutParams(-1,-2);trlp.topMargin=px(10);
        tv.addView(testRow,trlp);

        tv.addView(goldSwitch("Đè lên phụ đề gốc","tvCoverOriginal",false,prefs));

        // Slider Cỡ chữ
        LinearLayout sizeRow=new LinearLayout(this);sizeRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView sizeLbl=new TextView(this);sizeLbl.setText("Cỡ chữ");sizeLbl.setTextColor(0xffb5b3ba);sizeLbl.setTextSize(13);
        TextView sizeVal=new TextView(this);int curSize=prefs.getInt("tvSize",prefs.getInt("size",100));
        sizeVal.setText(curSize+"%");sizeVal.setTextColor(0xffe8cb93);sizeVal.setTextSize(13);
        sizeRow.addView(sizeLbl,new LinearLayout.LayoutParams(0,-2,1));sizeRow.addView(sizeVal);
        tv.addView(sizeRow);
        SeekBar sizeBar=new SeekBar(this);sizeBar.setMax(150);sizeBar.setProgress(Math.max(0,Math.min(150,curSize-50)));
        sizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int val,boolean user){
                int pct=val+50;sizeVal.setText(pct+"%");
                if(user){
                    prefs.edit().putInt("tvSize",pct).putInt("size",pct).apply();
                    TvSender.applyPreviewTheme(Play.this,sample,prefs);
                }
            }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        tv.addView(sizeBar);

        // Màu chữ swatches (matching CaptionView.NAMES indices)
        TextView colorLbl=new TextView(this);colorLbl.setText("Màu chữ");colorLbl.setTextColor(0xffb5b3ba);
        colorLbl.setTextSize(13);colorLbl.setPadding(0,px(8),0,px(6));tv.addView(colorLbl);
        int[] swatchIdx={0,2,3,5,4,1};
        int[] swatchHex={0xffffffff,0xffffe04a,0xffff9948,0xff80d4ff,0xff74ffcb,0xff111111};
        LinearLayout swatches=new LinearLayout(this);swatches.setGravity(Gravity.CENTER_VERTICAL);
        View[] dots=new View[swatchIdx.length];
        Runnable refreshDots=()->{
            int cur=CaptionView.index(prefs,"tvColor",CaptionView.index(prefs,"captionColor",0));
            for(int i=0;i<swatchIdx.length;i++){
                boolean sel=cur==swatchIdx[i];
                dots[i].setBackground(sheetBox(swatchHex[i],sel?0xfff3dfb6:0x33ffffff,16));
                dots[i].setScaleX(sel?1.12f:1f);dots[i].setScaleY(sel?1.12f:1f);
            }
        };
        for(int i=0;i<swatchIdx.length;i++){
            final int ci=swatchIdx[i];
            View dot=new View(this);
            LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(px(30),px(30));dlp.rightMargin=px(12);
            dot.setOnClickListener(v->{prefs.edit().putInt("tvColor",ci).putInt("captionColor",ci).apply();refreshDots.run();});
            swatches.addView(dot,dlp);dots[i]=dot;
        }
        refreshDots.run();tv.addView(swatches);

        // Font toggle: Hiện đại | Viết tay
        LinearLayout fonts=new LinearLayout(this);fonts.setBackground(sheetBox(0xff0b0b0f,0x22ffffff,10));
        fonts.setPadding(px(3),px(3),px(3),px(3));
        LinearLayout.LayoutParams fllp=new LinearLayout.LayoutParams(-1,-2);fllp.topMargin=px(12);
        TextView modern=tool("Hiện đại",null),hand=tool("Viết tay",null);
        modern.setTextSize(13);hand.setTextSize(13);modern.setMinHeight(px(34));hand.setMinHeight(px(34));
        fonts.addView(modern,new LinearLayout.LayoutParams(0,px(34),1));
        fonts.addView(hand,new LinearLayout.LayoutParams(0,px(34),1));
        Runnable refreshFonts=()->{
            boolean hw=prefs.getBoolean("tvHandwriting",prefs.getBoolean("handwriting",false));
            modern.setBackground(!hw?sheetBox(0xff2f2e36,0x33d9b675,7):null);
            hand.setBackground(hw?sheetBox(0xff2f2e36,0x33d9b675,7):null);
            modern.setTextColor(!hw?0xfff7f4ee:0xff9b9a9f);
            hand.setTextColor(hw?0xfff7f4ee:0xff9b9a9f);
        };
        modern.setOnClickListener(v->{prefs.edit().putBoolean("tvHandwriting",false).putBoolean("handwriting",false).apply();refreshFonts.run();});
        hand.setOnClickListener(v->{prefs.edit().putBoolean("tvHandwriting",true).putBoolean("handwriting",true).apply();refreshFonts.run();});
        refreshFonts.run();tv.addView(fonts,fllp);

        tv.addView(goldSwitch("Chữ đậm","tvBold",true,prefs));

        // Độ dày viền
        LinearLayout strokeRow=new LinearLayout(this);strokeRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView strokeLbl=new TextView(this);strokeLbl.setText("Độ dày viền");strokeLbl.setTextColor(0xffb5b3ba);strokeLbl.setTextSize(13);
        TextView strokeVal=new TextView(this);int curStroke=prefs.getInt("captionStroke",1);
        strokeVal.setText(curStroke+" dp");strokeVal.setTextColor(0xffe8cb93);strokeVal.setTextSize(13);
        strokeRow.addView(strokeLbl,new LinearLayout.LayoutParams(0,-2,1));strokeRow.addView(strokeVal);
        tv.addView(strokeRow);
        SeekBar strokeBar=new SeekBar(this);strokeBar.setMax(4);strokeBar.setProgress(Math.max(0,Math.min(4,curStroke)));
        strokeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int val,boolean user){
                strokeVal.setText(val+" dp");
                if(user)prefs.edit().putInt("captionStroke",val).putInt("tvStroke",val).apply();
            }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        tv.addView(strokeBar);

        tv.addView(goldSwitch("Hiện cả câu tiếng Anh","bilingual",false,prefs));
        tv.addView(goldSwitch("Thoại cũ (giữ câu trước ở phía trên)","historyLine",false,prefs));
        tv.addView(tool("Cỡ chữ, màu và kết nối TV",v->SettingsPanel.show(this,"tv")));
        tv.addView(tool("Chữ, viền và kiểu phụ đề",v->SettingsPanel.show(this,"captions")));

        TextView doneBtn=tool("✓  Xong, bắt đầu dịch",v->dialog.dismiss());
        doneBtn.setTextColor(0xff151008);doneBtn.setTextSize(15);
        doneBtn.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        doneBtn.setBackground(goldPill(22));
        LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-1,px(48));dlp.topMargin=px(12);
        body.addView(doneBtn,dlp);

        dialog.setContentView(scroll);Window window=dialog.getWindow();window.setGravity(Gravity.BOTTOM);
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();window.setLayout(-1,-2);
    }
    private TextView gameTitle;
    GamePicker currentPicker;
    void chooseLiveGame(){currentPicker.show();}
    private final SharedPreferences.OnSharedPreferenceChangeListener livePreferences=(prefs,key)->{
        if(translationBar==null||key==null)return;
        if(key.equals("game")||key.equals("gameTitle")||key.startsWith("style.")){
            String id=prefs.getString("game","default");
            gameTitle.setText(prefs.getString("gameTitle","Chọn game"));
            game.setText(id);
            if(spoken!=null)spoken.changeGame(id);
            if(live!=null){
                if(key.equals("game"))live.reloadGameRegion(id);
                else live.resetDialogue();
            }
        }
        if(key.equals("voice")){
            voice.setChecked(prefs.getBoolean(key,false));
            if(live!=null)live.setVoice(voice.isChecked());
        }
        if(key.equals("speaker"))speaker.setSelection(prefs.getInt(key,0));
        if(key.equals("speed"))speed.setSelection(Math.round(prefs.getFloat(key,1)*10)-8);
        if(key.equals("bilingual"))bilingual.setChecked(prefs.getBoolean(key,false));
        if(key.equals("frequency")||key.equals("quickLine"))if(live!=null)live.updateTiming(prefs);
    };
    private void translationUI(GamePicker picker){
        currentPicker=picker;
        portrait.setChecked(true);
        form.setVisibility(View.GONE);if(modernPanel!=null)modernPanel.setVisibility(View.GONE);root.setBackgroundColor(0xff09090c);
        root.setBackground(dusk());
        translationBar=new LinearLayout(this);translationBar.setOrientation(LinearLayout.VERTICAL);
        translationBar.setPadding(px(10),px(5),px(10),px(4));
        root.addView(translationBar);
        LinearLayout top=new LinearLayout(this);top.setBackground(blue());top.setGravity(Gravity.CENTER_VERTICAL);
        translationBar.addView(top,-1,px(50));
        top.addView(tool("❮",v->finish()),px(48),-1);
        TextView title=tool(SettingsPanel.prefs(this).getString("gameTitle","Chọn game"),v->{
            picker.show();
        });
        gameTitle=title;SettingsPanel.prefs(this).registerOnSharedPreferenceChangeListener(livePreferences);
        title.setSingleLine();title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        top.addView(tool("Vùng quét",v->{if(live!=null)subtitleTools(v);else frameMenu(v);}),px(84),-1);
        consoleBadge=tool("",v->frameMenu(v));top.addView(consoleBadge,px(78),-1);
        FrameLayout middle=new FrameLayout(this);
        translationBar.addView(middle,new LinearLayout.LayoutParams(-1,0,1));
        connectionCard=new LinearLayout(this);connectionCard.setOrientation(LinearLayout.VERTICAL);
        connectionCard.setGravity(Gravity.CENTER);connectionCard.setPadding(px(16),px(18),px(16),px(16));connectionCard.setBackground(blue());
        ScrollView scroll=new ScrollView(this);scroll.addView(connectionCard);
        FrameLayout.LayoutParams box=new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER);box.setMargins(px(22),0,px(22),0);
        middle.addView(scroll,box);
        ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.hghmark);
        android.graphics.drawable.GradientDrawable iconBg=new android.graphics.drawable.GradientDrawable();
        iconBg.setCornerRadius(px(14));iconBg.setColor(0xff000000);iconBg.setStroke(Math.max(1,px(1)/2),0x59d9b675);
        icon.setBackground(iconBg);icon.setClipToOutline(true);
        connectionCard.addView(icon,px(64),px(64));
        connecting=new ProgressBar(this);
        connecting.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xffffcd82));
        connectionCard.addView(connecting,px(36),px(36));
        status.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        status.setPadding(0,px(8),0,px(8));
        fields.removeView(status);status.setGravity(Gravity.CENTER);connectionCard.addView(status,-1,-2);
        TextView retry=tool("Thử lại",v->{if(!playing&&start.isEnabled())start.performClick();});
        connectionCard.addView(retry,-1,-2);
        TextView hint=new TextView(this);hint.setTextColor(0xffcec8c1);hint.setGravity(Gravity.CENTER);
        hint.setText("Kiểm tra máy đã bật Remote Play, cùng mạng Wi-Fi và đúng địa chỉ IP.");
        connectionCard.addView(hint);
        connectionCard.addView(tool("Đổi máy hoặc ghép nối",v->{
            startActivity(new android.content.Intent(this,Play.class).putExtra("host",host.getText().toString()).putExtra("pairWizard",true));
            finish();
        }),-1,-2);
        status.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable value){
                boolean busy=!start.isEnabled()||value.toString().contains("nối lại sau");
                hint.setVisibility(busy?View.GONE:View.VISIBLE);connecting.setVisibility(busy?View.VISIBLE:View.GONE);retry.setVisibility(busy?View.GONE:View.VISIBLE);
                consoleBadge.setText("○ "+model.getSelectedItem());
                title.setText(SettingsPanel.prefs(Play.this).getString("gameTitle","Chọn game"));
            }
        });
        status.setText("Chọn máy đã ghép để dịch.");
        TextView waiting=tool("Đang đợi câu thoại…",v->SettingsPanel.show(this,"captions"));
        waiting.setTag("waitingLine");
        GradientDrawable bubble=blue();bubble.setColor(0xe308080c);waiting.setBackground(bubble);
        waiting.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);waiting.setTextSize(17);waiting.setTextColor(0xfff8eee3);
        LinearLayout.LayoutParams waitLp=new LinearLayout.LayoutParams(-1,-2);
        waitLp.bottomMargin=px(8);translationBar.addView(waiting,waitLp);
        LinearLayout tools=new LinearLayout(this);tools.setBackground(blue());tools.setBaselineAligned(false);
        translationBar.addView(tools,-1,px(64));
        addTool(tools,"⌗\nKhung",this::frameMenu);
        addTool(tools,"Aa\nChữ",v->SettingsPanel.show(this,"captions"));
        addTool(tools,"▣\nTV",v->SettingsPanel.show(this,"tv"));
        addTool(tools,"♪\nGiọng",this::voiceMenu);
        addTool(tools,"☾\nTắt màn",v->toggleBlackout());
        addTool(tools,"⚙\nCài đặt",v->SettingsPanel.show(this,"settings"));
    }
    void showVideo(int ticket,String ip,boolean ps5,byte[] key,int h,int fps,int rate){
        pad=new PadSettings(this);
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
        playing=true;form.setVisibility(View.GONE);
        if(modernPanel!=null)modernPanel.setVisibility(View.GONE);
        if(connectingOverlay!=null)connectingOverlay.setVisibility(View.GONE);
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
        if(translationBar!=null){
            screen.controls.setVisibility(View.GONE);
            FrameLayout.LayoutParams layout=new FrameLayout.LayoutParams(-1,-1);
            layout.bottomMargin=px(68);
            root.addView(screen,0,layout);
        }else root.addView(screen);
        int lang=language.getSelectedItemPosition();
        boolean hasAnyKey=Gemini.has(this)||OpenAI.has(this)||CompatChat.hasGroq(this);
        boolean autoFromDashboard=(getIntent().getBooleanExtra("connectDashboard",false)||getIntent().getBooleanExtra("translate",false)||cleanLaunch)&&hasAnyKey;
        if(!ip.isEmpty()&&(provider.getSelectedItemPosition()!=0||autoFromDashboard)&&lang>0&&lang<5){
            int pSel=provider.getSelectedItemPosition();
            int mode=pSel==3?Spoken.MODE_GROQ:pSel==2?Spoken.MODE_OPENAI:pSel==1?Spoken.MODE_GEMINI
                :(CompatChat.hasGroq(this)&&!Gemini.has(this)&&!OpenAI.has(this)?Spoken.MODE_GROQ
                :!Gemini.has(this)&&OpenAI.has(this)?Spoken.MODE_OPENAI:Spoken.MODE_GEMINI);
            spoken=new Spoken(this,gameId(),mode);
        }
        if(lang>0)live=new LiveText(this,view,screen.videoArea,lang,!ip.isEmpty()&&voice.isChecked(),new int[]{70,38,5}[band.getSelectedItemPosition()]);
        if(translationBar!=null)return;
        GoldPad controls=screen.controls;
        int padAlphaPct=SettingsPanel.prefs(this).getInt("connect.padAlpha",55);
        controls.setAlpha(Math.max(0.15f,Math.min(1f,padAlphaPct/100f)));
        final float d=getResources().getDisplayMetrics().density;
        final int btnSz=Math.round(38*d);
        final int gap=Math.round(6*d);
        FrameLayout toolbar=screen.toolbar;
        toolbar.removeAllViews();
        toolbar.setBackgroundColor(0x00000000);
        toolbar.setPadding(0,0,0,0);

        final android.graphics.drawable.GradientDrawable darkPill=new android.graphics.drawable.GradientDrawable();
        darkPill.setColor(0xcc141419);darkPill.setCornerRadius(20*d);
        darkPill.setStroke(Math.max(1,Math.round(d*0.9f)),0x40ffffff);

        // Top row: Left cluster (exit, gamepad, game pill) + Right cluster (circular glass icon toggles)
        LinearLayout topRow=new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        final boolean[] voiceOn={voice.isChecked()};
        final boolean[] ccOn={true};

        TextView exitBtn=glassCircle("✕",false,btnSz,d);
        exitBtn.setContentDescription("Kết thúc");
        exitBtn.setOnClickListener(v->{
            stopPlay();
            if(cleanLaunch)finish();
        });
        topRow.addView(exitBtn,circleLp(btnSz,0,gap));

        final TextView padBtn=glassCircle("🎮",controls.getVisibility()==View.VISIBLE,btnSz,d);
        padBtn.setContentDescription(controls.getVisibility()==View.VISIBLE?"Ẩn nút":"Hiện nút");
        padBtn.setOnClickListener(v->{
            boolean hide=controls.getVisibility()==View.VISIBLE;
            controls.setVisibility(hide?View.GONE:View.VISIBLE);
            if(hide)controls.reset();
            padBtn.setContentDescription(hide?"Hiện nút":"Ẩn nút");styleGlassCircle(padBtn,!hide,d);
        });
        topRow.addView(padBtn,circleLp(btnSz,0,gap));

        // Game selector pill
        String savedTitle=SettingsPanel.prefs(this).getString("title."+gameId(),"");
        String gameLabel=savedTitle.isEmpty()?(gameId().equals("default")?"Chọn game":gameId()):savedTitle;
        final TextView gamePill=new TextView(this);
        liveGamePill=gamePill;
        gamePill.setText(gameLabel+"  ⌄");
        gamePill.setTextColor(0xfff4f2ed);gamePill.setTextSize(12);
        gamePill.setSingleLine(true);
        gamePill.setEllipsize(android.text.TextUtils.TruncateAt.END);
        gamePill.setGravity(Gravity.CENTER_VERTICAL);
        gamePill.setPadding(Math.round(12*d),0,Math.round(10*d),0);
        gamePill.setBackground(darkPill);
        gamePill.setOnClickListener(v->{
            if(currentPicker!=null)chooseLiveGame();
            else SettingsPanel.show(this,"profiles");
        });
        LinearLayout.LayoutParams gpLp=new LinearLayout.LayoutParams(0,btnSz,1f);
        gpLp.rightMargin=gap;
        gamePill.setMaxWidth(Math.round(160*d));
        topRow.addView(gamePill,gpLp);



        // Right cluster inside a clean HorizontalScrollView so narrow portrait never clips
        android.widget.HorizontalScrollView rightScroll=new android.widget.HorizontalScrollView(this);
        rightScroll.setHorizontalScrollBarEnabled(false);
        rightScroll.setFillViewport(true);
        rightScroll.setBackground(blue());
        LinearLayout rightRow=new LinearLayout(this);
        rightRow.setOrientation(LinearLayout.HORIZONTAL);
        rightRow.setGravity(Gravity.CENTER);
        rightScroll.addView(rightRow);

        TextView ocrBtn=glassCircle("▣",false,btnSz,d);
        ocrBtn.setContentDescription("Chỉnh vùng quét OCR");
        ocrBtn.setOnClickListener(v->editScanArea());
        rightRow.addView(ocrBtn,circleLp(btnSz,0,gap));

        final TextView ccBtn=glassCircle("CC",true,btnSz,d);
        ccBtn.setContentDescription("Phụ đề và vùng dịch");
        ccBtn.setOnClickListener(v->subtitleTools(v));
        ccBtn.setOnLongClickListener(v->{
            ccOn[0]=!ccOn[0];
            if(live!=null)live.setVisible(ccOn[0]);
            else{
                TextView caption=screen.videoArea.findViewWithTag("captions");
                if(caption!=null)caption.setVisibility(ccOn[0]?View.VISIBLE:View.INVISIBLE);
            }
            styleGlassCircle(ccBtn,ccOn[0],d);
            return true;
        });
        rightRow.addView(ccBtn,circleLp(btnSz,0,gap));

        final TextView soundBtn=glassCircle(voiceOn[0]?"🔊":"🔇",voiceOn[0],btnSz,d);
        soundBtn.setContentDescription("Thuyết minh");
        soundBtn.setOnClickListener(v->{
            voiceOn[0]=!voiceOn[0];
            voice.setChecked(voiceOn[0]);
            if(live!=null)live.setVoice(voiceOn[0]);
            soundBtn.setText(voiceOn[0]?"🔊":"🔇");
            styleGlassCircle(soundBtn,voiceOn[0],d);
        });
        rightRow.addView(soundBtn,circleLp(btnSz,0,gap));

        TextView aaBtn=glassCircle("AA",false,btnSz,d);
        aaBtn.setContentDescription("Cỡ chữ và kiểu phụ đề");
        aaBtn.setOnClickListener(v->SettingsPanel.show(this,"captions"));
        rightRow.addView(aaBtn,circleLp(btnSz,0,gap));

        TextView brightBtn=glassCircle("☀",false,btnSz,d);
        brightBtn.setContentDescription("Độ sáng và tăng sáng vùng tối");
        brightBtn.setOnClickListener(v->showBrightnessDialog());
        rightRow.addView(brightBtn,circleLp(btnSz,0,gap));

        TextView rotateBtn=glassCircle("↻",false,btnSz,d);
        rotateBtn.setContentDescription("rotateGameplay");
        rotateBtn.setOnClickListener(v->{controls.reset();portrait.toggle();applyOrientation();});
        rightRow.addView(rotateBtn,circleLp(btnSz,0,gap));

        TextView moreBtn=glassCircle("⚙",false,btnSz,d);
        moreBtn.setContentDescription("Âm thanh, độ sáng và điều khiển");
        moreBtn.setOnClickListener(v->playTools(v,controls));
        rightRow.addView(moreBtn,circleLp(btnSz,0,0));

        screen.gameHeader=topRow;
        screen.quickTools=rightScroll;
        toolbar.addView(topRow,new FrameLayout.LayoutParams(-1,px(44),Gravity.START|Gravity.TOP));
        toolbar.addView(rightScroll,new FrameLayout.LayoutParams(-1,px(44),Gravity.END|Gravity.TOP));

        // Second row on the right: "Dịch hết chữ: TẮT/BẬT" + "⚡ Dịch menu: BẬT/TẮT" (default ON)
        LinearLayout subRow=new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        screen.modeRow=subRow;
        FrameLayout.LayoutParams subLp=new FrameLayout.LayoutParams(-1,-2);
        subLp.topMargin=px(49);

        final android.content.SharedPreferences tPrefs=SettingsPanel.prefs(this);
        final boolean[] menuOn={tPrefs.getBoolean("autoMenuOn",true)};
        final boolean[] allTextOn={false};

        final TextView allTextBtn=new TextView(this);
        final TextView menuBtn=new TextView(this);
        Runnable syncModePills=()->{
            allTextBtn.setText("Dịch hết chữ");
            allTextBtn.setSelected(allTextOn[0]);
            allTextBtn.setTextColor(allTextOn[0]?0xff16120b:0xfff4f2ed);
            allTextBtn.setTypeface(allTextOn[0]?android.graphics.Typeface.DEFAULT_BOLD:android.graphics.Typeface.DEFAULT);
            if(allTextOn[0]){
                android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xffffe2a7,0xffffb260});
                bg.setCornerRadius(18*d);bg.setStroke(Math.max(1,Math.round(d*0.9f)),0x99ffffff);
                allTextBtn.setBackground(bg);
            }else{
                android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
                bg.setColor(0xcc141419);bg.setCornerRadius(18*d);
                bg.setStroke(Math.max(1,Math.round(d*0.9f)),0x40ffffff);
                allTextBtn.setBackground(bg);
            }

            menuBtn.setText("Dịch menu");
            menuBtn.setSelected(menuOn[0]);
            menuBtn.setTextColor(menuOn[0]?0xff16120b:0xfff4f2ed);
            menuBtn.setTypeface(menuOn[0]?android.graphics.Typeface.DEFAULT_BOLD:android.graphics.Typeface.DEFAULT);
            if(menuOn[0]){
                android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xffffe2a7,0xffffb260});
                bg.setCornerRadius(18*d);bg.setStroke(Math.max(1,Math.round(d*0.9f)),0x99ffffff);
                menuBtn.setBackground(bg);
            }else{
                android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
                bg.setColor(0xcc141419);bg.setCornerRadius(18*d);
                bg.setStroke(Math.max(1,Math.round(d*0.9f)),0x40ffffff);
                menuBtn.setBackground(bg);
            }
        };

        allTextBtn.setTextSize(12);allTextBtn.setSingleLine(true);allTextBtn.setGravity(Gravity.CENTER);
        allTextBtn.setPadding(Math.round(13*d),Math.round(6*d),Math.round(13*d),Math.round(6*d));
        allTextBtn.setOnClickListener(v->{
            allTextOn[0]=!allTextOn[0];
            if(allTextOn[0])menuOn[0]=false;
            tPrefs.edit().putBoolean("autoMenuOn",menuOn[0]).apply();
            syncModePills.run();
            if(live!=null){
                if(allTextOn[0]){
                    live.setRegion(-1);live.setVisible(true);ccOn[0]=true;styleGlassCircle(ccBtn,true,d);
                    live.scanNow();
                    Toast.makeText(this,"Dịch hết chữ: BẬT",Toast.LENGTH_SHORT).show();
                }else{
                    live.restoreGameOrBandRegion(new int[]{70,38,5}[band.getSelectedItemPosition()]);
                    live.scanNow();
                    Toast.makeText(this,"Dịch hết chữ: TẮT",Toast.LENGTH_SHORT).show();
                }
            }else{
                Toast.makeText(this,"Chọn ngôn ngữ dịch trước khi chơi để quét chữ",Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams allLp=new LinearLayout.LayoutParams(0,px(34),1.15f);
        allLp.rightMargin=gap;
        subRow.addView(allTextBtn,allLp);

        menuBtn.setTextSize(12);menuBtn.setSingleLine(true);menuBtn.setGravity(Gravity.CENTER);
        menuBtn.setPadding(Math.round(14*d),Math.round(6*d),Math.round(14*d),Math.round(6*d));
        menuBtn.setOnClickListener(v->{
            menuOn[0]=!menuOn[0];
            if(menuOn[0])allTextOn[0]=false;
            tPrefs.edit().putBoolean("autoMenuOn",menuOn[0]).apply();
            syncModePills.run();
            if(live!=null){
                if(menuOn[0]){
                    live.setRegion(-2);live.setVisible(true);ccOn[0]=true;styleGlassCircle(ccBtn,true,d);
                    live.scanNow();
                    Toast.makeText(this,"Dịch menu: BẬT",Toast.LENGTH_SHORT).show();
                }else{
                    live.restoreGameOrBandRegion(new int[]{70,38,5}[band.getSelectedItemPosition()]);
                    live.scanNow();
                    Toast.makeText(this,"Dịch menu: TẮT",Toast.LENGTH_SHORT).show();
                }
            }else{
                Toast.makeText(this,"Chọn ngôn ngữ dịch trước khi chơi để dịch menu",Toast.LENGTH_SHORT).show();
            }
        });
        subRow.addView(menuBtn,new LinearLayout.LayoutParams(0,px(34),1f));
        for(TextView pill:new TextView[]{allTextBtn,menuBtn}){
            pill.setPadding(px(3),0,px(3),0);
            pill.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        allTextPill=allTextBtn;

        final TextView pingPill=new TextView(this);
        pingPill.setText("● --ms");
        pingPill.setTextSize(11);
        pingPill.setSingleLine(true);
        pingPill.setGravity(Gravity.CENTER);
        pingPill.setTextColor(0xff9b9a9f);
        pingPill.setPadding(Math.round(10*d),Math.round(5*d),Math.round(10*d),Math.round(5*d));
        android.graphics.drawable.GradientDrawable pingBg=new android.graphics.drawable.GradientDrawable();
        pingBg.setColor(0xcc141419);pingBg.setCornerRadius(16*d);
        pingBg.setStroke(Math.max(1,Math.round(d*0.9f)),0x33ffffff);
        pingPill.setBackground(pingBg);
        LinearLayout.LayoutParams pingLp=new LinearLayout.LayoutParams(-2,Math.round(30*d));
        pingLp.leftMargin=gap;
        subRow.addView(pingPill,pingLp);
        pingBadge=pingPill;
        startPingLoop();
        syncModePills.run();

        toolbar.addView(subRow,subLp);

        FrameLayout.LayoutParams bar=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        bar.topMargin=Math.round(6*d);
        bar.leftMargin=Math.round(8*d);bar.rightMargin=Math.round(8*d);
        screen.addView(toolbar,bar);
    }

    private TextView allTextPill, pingBadge;
    private boolean l3Down, r3Down;
    private long lastHotkeyAt;
    private final android.os.Handler pingHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable pingTick=new Runnable(){
        public void run(){
            if(!playing||isFinishing()||isDestroyed())return;
            final String targetHost=host!=null?host.getText().toString().trim():"";
            if(!targetHost.isEmpty()){
                new Thread(()->{
                    int rtt=-1;
                    long t0=android.os.SystemClock.elapsedRealtime();
                    try(java.net.Socket s=new java.net.Socket()){
                        s.connect(new java.net.InetSocketAddress(targetHost,9295),1200);
                        rtt=(int)Math.max(1L,android.os.SystemClock.elapsedRealtime()-t0);
                    }catch(Exception ignored){
                        // Port 9295 may refuse connection immediately (which still proves LAN reachability + RTT)
                        long dt=android.os.SystemClock.elapsedRealtime()-t0;
                        if(dt<900)rtt=(int)Math.max(1L,dt);
                    }
                    final int ms=rtt;
                    runOnUiThread(()->{
                        if(pingBadge==null||isDestroyed())return;
                        if(ms>0){
                            pingBadge.setText("● "+ms+"ms");
                            pingBadge.setTextColor(ms<=30?0xff34c77b:ms<=75?0xffe8cb93:0xffff6b6b);
                        }else{
                            pingBadge.setText("● --ms");
                            pingBadge.setTextColor(0xff9b9a9f);
                        }
                    });
                },"hgh-ping").start();
            }
            pingHandler.postDelayed(this,4000);
        }
    };
    private void startPingLoop(){
        pingHandler.removeCallbacks(pingTick);
        pingHandler.postDelayed(pingTick,1500);
    }

    private TextView glassCircle(String icon,boolean active,int size,float d){
        TextView v=new TextView(this);
        v.setText(icon);v.setTextSize(icon.equals("CC")||icon.equals("AA")?12:17);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        styleGlassCircle(v,active,d);
        return v;
    }
    private void styleGlassCircle(TextView v,boolean active,float d){
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(active?0x55d9b675:0xbb141419);
        bg.setStroke(Math.max(1,Math.round(d*(active?1.6f:0.9f))),active?0xfff0d08a:0x40ffffff);
        v.setBackground(bg);
        v.setTextColor(active?0xffffefc9:0xfff4f2ed);
    }
    private LinearLayout.LayoutParams circleLp(int size,int left,int right){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(size,size);
        lp.leftMargin=left;lp.rightMargin=right;
        return lp;
    }
    private void showBrightnessDialog(){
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
            }).show();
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
        TextView caption=target.videoArea.findViewWithTag("captions");
        if(caption==null)return;
        float oldPadAlpha=target.controls.getAlpha();
        int padVisibility=target.controls.getVisibility();
        if(padVisibility==View.VISIBLE)target.controls.setAlpha(Math.min(oldPadAlpha,0.55f));
        target.toolbar.setVisibility(View.INVISIBLE);
        int oldVisibility=caption.getVisibility();
        caption.setVisibility(View.INVISIBLE);
        editor=new RoiEditor(this,session.region(),target.video,null,selection->{
            if(translationBar!=null)translationBar.setVisibility(View.VISIBLE);
            target.removeView(editor);editor=null;
            target.toolbar.setVisibility(View.VISIBLE);
            target.controls.setAlpha(oldPadAlpha);
            target.controls.setVisibility(padVisibility);
            caption.setVisibility(oldVisibility);
            if(selection!=null&&live==session)session.setRegion(selection);
        });
        if(translationBar!=null)translationBar.setVisibility(View.GONE);
        target.addView(editor,new FrameLayout.LayoutParams(-1,-1));
    }

    private void subtitleTools(View anchor){
        TextView text=screen.videoArea.findViewWithTag("captions");
        if(text==null){Toast.makeText(this,"Chọn ngôn ngữ dịch trước khi chơi",Toast.LENGTH_SHORT).show();return;}
        final TextView captions=text;
        PopupMenu popup=new PopupMenu(this,anchor);
        Menu menu=popup.getMenu();
        boolean visible=captions.getVisibility()==View.VISIBLE;
        if(live!=null){
            SharedPreferences sp=SettingsPanel.prefs(this);
            boolean autoDetect=OcrRegion.isAutoDetectEnabled(sp);
            menu.add("Chỉnh vùng quét").setOnMenuItemClickListener(v->{editScanArea();return true;});
            menu.add("Khôi phục vùng mặc định (90% × 30%)").setOnMenuItemClickListener(v->{
                if(live!=null){live.resetToDefaultRegion();live.setVisible(true);}
                Toast.makeText(this,"Đã khôi phục vùng OCR mặc định (90% × 30%)",Toast.LENGTH_SHORT).show();
                return true;
            });
            menu.add("Tự động tìm vị trí phụ đề").setCheckable(true).setChecked(autoDetect).setOnMenuItemClickListener(v->{
                boolean nextVal=!OcrRegion.isAutoDetectEnabled(sp);
                sp.edit().putBoolean(OcrRegion.PREF_AUTO_DETECT,nextVal).apply();
                Toast.makeText(this,nextVal?"Đã bật tự động tìm vị trí phụ đề":"Đã tắt tự động tìm vị trí phụ đề",Toast.LENGTH_SHORT).show();
                return true;
            });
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
        menu.add("Phụ đề trên TV").setOnMenuItemClickListener(v->{SettingsPanel.show(this,"tv");return true;});
        menu.add("Kiểu chữ và viền…").setOnMenuItemClickListener(v->{SettingsPanel.show(this,"captions");return true;});
        GameDatabase.Stats dbStats=GameDatabase.stats(this,gameId());
        menu.add("Dữ liệu game · "+dbStats.sessionDbHits+" câu 0 token / "+dbStats.sessionAiCalls+" AI")
            .setOnMenuItemClickListener(v->{SettingsPanel.show(this,"profiles");return true;});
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
            if(!surface.isValid())return;
            MediaFormat fmt=MediaFormat.createVideoFormat("video/avc",h*16/9,h);
            fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,2097152);
            fmt.setInteger(MediaFormat.KEY_PRIORITY,0);
            runOnUiThread(()->{
                if(generation.get()!=ticket)return;
                SharedPreferences cp=SettingsPanel.prefs(Play.this);
                int br=cp.getInt("connect.brightness",0);
                boolean shadow=cp.getBoolean("connect.shadowBoost",false);
                float target=shadow?1.0f:br==1?0.78f:br==2?0.95f:br==3?0.38f:-1f;
                if(target>=0f&&blackout==null){
                    WindowManager.LayoutParams lp=getWindow().getAttributes();
                    lp.screenBrightness=target;
                    getWindow().setAttributes(lp);
                }
            });
            codec=MediaCodec.createDecoderByType("video/avc");codec.configure(fmt,surface,null,0);codec.start();
            int minBuf=AudioTrack.getMinBufferSize(48000,12,2);
            track=new AudioTrack(AudioManager.STREAM_MUSIC,48000,12,2,Math.max(65536,minBuf*2),AudioTrack.MODE_STREAM);
            track.play();
            ByteBuffer pcm=ByteBuffer.allocateDirect(23040);
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            boolean received=false;
            long last=0,frame=System.nanoTime();int slot=-1;float volume=-1;
            while(ticket==generation.get()){
                long now=System.nanoTime();
                boolean didWork=false;
                float desired=gameMuted?0f:duck?.2f:1f;
                if(volume!=desired){volume=desired;track.setVolume(volume);}
                if(now-frame>15000000000L){reason="Không nhận được hình trong 15 giây";break;}
                if(ptr!=0 && now-last>=8000000){
                    input(ptr,mapPad(buttons|hat,pad.mapping,pad.chords)|touch,slx!=0?slx:lx,sly!=0?sly:ly,srx!=0?srx:rx,sry!=0?sry:ry,Math.max(tl,lt),Math.max(tr,rt));
                    last=now;
                }
                boolean audioClosed=false;
                for(int a=0;a<4;a++){
                    pcm.clear();int n=ptr==0?0:read(ptr,1,pcm);
                    if(n<0){audioClosed=true;break;}
                    if(n>0){pcm.limit(n);track.write(pcm,n,AudioTrack.WRITE_NON_BLOCKING);didWork=true;}
                    else break;
                }
                if(audioClosed)break;
                if(slot<0)slot=codec.dequeueInputBuffer(0);
                if(slot>=0){
                    ByteBuffer buf=codec.getInputBuffer(slot);buf.clear();
                    int n;
                    if(sample==null)n=read(ptr,0,buf);
                    else if(now-frame>=33333333){buf.put(sample);n=sample.length;}
                    else n=0;
                    if(n<0)break;
                    if(n>0){codec.queueInputBuffer(slot,0,n,now/1000,0);slot=-1;frame=now;didWork=true;}
                }
                int out;
                while((out=codec.dequeueOutputBuffer(info,0))>=0){
                    didWork=true;
                    codec.releaseOutputBuffer(out,true);
                    if(!received){
                        received=true;
                        runOnUiThread(()->{
                            if(generation.get()!=ticket)return;
                            hasPicture=true;if(!ip.isEmpty())PlayerPoints.award(this,"play");
                            if(translationBar!=null){
                                connectionCard.setVisibility(View.GONE);translationBar.findViewWithTag("waitingLine").setVisibility(View.GONE);
                                consoleBadge.setText("● "+model.getSelectedItem());
                            }
                        });
                    }
                }
                if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    MediaFormat actual=codec.getOutputFormat();
                    int width=actual.getInteger(MediaFormat.KEY_WIDTH),height=actual.getInteger(MediaFormat.KEY_HEIGHT);
                    runOnUiThread(()->{
                        if(generation.get()==ticket&&screen!=null){
                            screen.videoSize(width,height);
                        }
                    });
                }
                if(!didWork)Thread.sleep(1);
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
                    IssueLog.add(this,IssueLog.Kind.LINK);status.setText("Đang nối lại…");
                    root.postDelayed(()->{if(token==generation.get())connect(false,profile);},wait);
                }else status.setText(failure);
            });
        }
    }
    private PairWelcome welcome;
    void finishPlay(int id,String text){runOnUiThread(()->{if(id==generation.get()){stopPlay();status.setText(text);}});}
    void stopPlay(){
        hasPicture=false;
        if(blackout!=null)toggleBlackout();
        if(translationBar!=null){connectionCard.setVisibility(View.VISIBLE);translationBar.findViewWithTag("waitingLine").setVisibility(View.VISIBLE);}
        if(playing)TvSender.clearCaption();
        if(editor!=null)editor.cancel();
        if(spoken!=null){spoken.close();spoken=null;}
        if(live!=null){live.close();live=null;}
        generation.incrementAndGet();playing=false;buttons=touch=hat=lx=ly=rx=ry=lt=rt=0;
        l3Down=false;r3Down=false;pingHandler.removeCallbacks(pingTick);pingBadge=null;allTextPill=null;
        slx=sly=srx=sry=tl=tr=0;
        if(screen!=null){root.removeView(screen);screen=null;setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);}
        if(wizardPage>0){
            form.setVisibility(View.VISIBLE);
            if(modernPanel!=null)modernPanel.setVisibility(View.GONE);
            if(connectingOverlay!=null)connectingOverlay.setVisibility(View.GONE);
        }else{
            form.setVisibility(View.GONE);
            if(cleanLaunch&&translationBar==null){
                if(modernPanel!=null)modernPanel.setVisibility(View.GONE);
                if(connectingOverlay!=null)connectingOverlay.setVisibility(View.VISIBLE);
            }else if(modernPanel!=null){
                modernPanel.setVisibility(translationBar==null?View.VISIBLE:View.GONE);
            }
        }
        provider.setEnabled(true);start.setEnabled(true);pairButton.setEnabled(true);status.setText("Đã dừng");
    }
    public boolean dispatchKeyEvent(KeyEvent e){
        if(playing&&(e.isFromSource(InputDevice.SOURCE_GAMEPAD)||e.isFromSource(InputDevice.SOURCE_DPAD))){
            if(screen!=null)screen.collapseToolbar();
            int code=e.getKeyCode();
            if(code==KeyEvent.KEYCODE_BUTTON_THUMBL)l3Down=e.getAction()==KeyEvent.ACTION_DOWN;
            else if(code==KeyEvent.KEYCODE_BUTTON_THUMBR)r3Down=e.getAction()==KeyEvent.ACTION_DOWN;
            if(l3Down&&r3Down&&e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0){
                long now=android.os.SystemClock.elapsedRealtime();
                if(now-lastHotkeyAt>700L){
                    lastHotkeyAt=now;
                    if(allTextPill!=null)allTextPill.performClick();
                }
            }
            for(int i=0;i<keys.length;i++)if(code==keys[i]){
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
        if(screen!=null)screen.collapseToolbar();
        lx=axis(e,0);ly=axis(e,1);rx=axis(e,11);ry=axis(e,14);
        lt=(int)(255*Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER),e.getAxisValue(MotionEvent.AXIS_BRAKE)));
        rt=(int)(255*Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER),e.getAxisValue(MotionEvent.AXIS_GAS)));
        int x=axis(e,15),y=axis(e,16);hat=(x<0?16:x>0?32:0)|(y<0?64:y>0?128:0);return true;
    }
    @Override protected void onUserLeaveHint(){
        super.onUserLeaveHint();
        if(playing&&hasPicture&&android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.O){
            try{
                enterPictureInPictureMode(new android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(new android.util.Rational(16,9)).build());
            }catch(Exception ignored){}
        }
    }
    @Override public void onPictureInPictureModeChanged(boolean inPip,android.content.res.Configuration newConfig){
        super.onPictureInPictureModeChanged(inPip,newConfig);
        if(screen!=null){
            if(inPip){
                screen.controls.setVisibility(View.GONE);
                screen.toolbar.setVisibility(View.GONE);
                screen.bubble.setVisibility(View.GONE);
            }else{
                if(translationBar==null)screen.controls.setVisibility(View.VISIBLE);
                screen.toolbar.setVisibility(View.VISIBLE);
                screen.bubble.setVisibility(View.GONE);
            }
        }
    }
    public void onBackPressed(){if(blackout!=null)toggleBlackout();else if(translationBar!=null&&editor==null)finish();else if(wizardPage>1&&pairButton.isEnabled()){pin.setText("");wizard(wizardPage-1);}else if(editor!=null)editor.cancel();else if(playing){stopPlay();if(cleanLaunch)finish();}else super.onBackPressed();}
    protected void onStop(){super.onStop();if(welcome!=null){welcome.close();welcome=null;}if(android.os.Build.VERSION.SDK_INT<android.os.Build.VERSION_CODES.N||!isInPictureInPictureMode())stopPlay();}
    protected void onDestroy(){stopPlay();SettingsPanel.prefs(this).unregisterOnSharedPreferenceChangeListener(livePreferences);generation.incrementAndGet();worker.shutdown();super.onDestroy();}
}
