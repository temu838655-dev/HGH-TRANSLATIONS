package vn.hgh;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class Main extends Activity {
    static { System.loadLibrary("hgh"); }
    static native int port(boolean v);
    static native String search(boolean v);
    static native int status(String s);

    private static final int BG=0xff08090c,
            BORDER=0x2cffffff, BORDER_GOLD=0x77e6c98e,
            GOLD=0xffffc680, GOLD_LIGHT=0xffffdfa0, GOLD_DEEP=0xffefa054,
            INK=0xff151008, TEXT=0xfff7f4ee, SUB=0xffb4b2bc, MICRO=0xffd4b882;
    private String host="";
    private TextView translate, narrate, current, engine, voice, subtitles, game;
    private SharedPreferences prefs;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout stack(boolean vertical){
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        if(!vertical)box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }
    private void add(LinearLayout parent,View child,int width,int height,int left,int top){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(
                width>0?dp(width):width,height>0?dp(height):height,width==0?1f:0);
        lp.leftMargin=dp(left);lp.topMargin=dp(top);parent.addView(child,lp);
    }
    private TextView label(String value,int size,int color,boolean bold){
        TextView t=new TextView(this);
        t.setText(value);t.setTextColor(color);t.setTextSize(size);
        t.setTypeface(bold?Typeface.create("sans-serif-medium",Typeface.NORMAL):Typeface.DEFAULT);
        return t;
    }
    private TextView sectionLabel(String value){
        TextView t=label(value,10,MICRO,true);
        t.setLetterSpacing(0.16f);
        t.setPadding(dp(4),0,dp(4),0);
        return t;
    }
    private RippleDrawable panel(boolean active,int radius){
        return panel(active,false,radius);
    }
    private RippleDrawable panel(boolean active,boolean lit,int radius){
        float r=dp(radius);
        int rim=Math.max(1,dp(1));
        GradientDrawable outer=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                active?new int[]{0x99fff6e0,0x44f0d394,0x288a662b,0x55ffe5b0}
                        :lit?new int[]{0xbaffda93,0x40ffffff,0x35d09a66,0xaff4b467}
                        :new int[]{0x7af6dfb1,0x28ffffff,0x20be9566,0x60ffc67a});
        outer.setCornerRadius(r);
        GradientDrawable body=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                active?new int[]{GOLD_LIGHT,GOLD,GOLD_DEEP}
                        :lit?new int[]{0xd435302e,0xce1b1820,0xe01c191f}
                        :new int[]{0xd2312d2c,0xc21e1c20,0xd5151419});
        body.setCornerRadius(Math.max(0,r-rim));
        GradientDrawable sheen=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                active?new int[]{0x48ffffff,0x10ffffff,0x00ffffff}
                        :new int[]{0x29ffffff,0x06ffffff,0x00ffffff});
        sheen.setCornerRadius(Math.max(0,r-rim));
        LayerDrawable layered=new LayerDrawable(new Drawable[]{outer,body,sheen});
        layered.setLayerInset(1,rim,rim,rim,rim);
        layered.setLayerInset(2,rim,rim,rim,Math.max(rim,dp(radius/2)));
        return new RippleDrawable(ColorStateList.valueOf(active?0x2816120b:0x22e5c88c),layered,null);
    }
    private Drawable recessed(int radius){
        float r=dp(radius);
        int rim=Math.max(1,dp(1));
        GradientDrawable outer=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0x22f6dfb1,0x18ffffff,0x22d9b675});
        outer.setCornerRadius(r);
        GradientDrawable inner=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xc80a0a0f,0xc8121218});
        inner.setCornerRadius(Math.max(0,r-rim));
        LayerDrawable d=new LayerDrawable(new Drawable[]{outer,inner});
        d.setLayerInset(1,rim,rim,rim,rim);
        return d;
    }
    private FrameLayout medallion(String icon,boolean primary,int size){
        FrameLayout box=new FrameLayout(this);
        int resource=0;
        switch(icon){
            case "tv":resource=R.drawable.gem_tv;break;
            case "video":resource=R.drawable.gem_video;break;
            case "engine":resource=R.drawable.gem_engine;break;
            case "voice":resource=R.drawable.gem_voice;break;
            case "games":resource=R.drawable.gem_games;break;
            case "captions":resource=R.drawable.gem_captions;break;
        }
        if(resource!=0){
            ImageView gem=new ImageView(this);
            gem.setImageResource(resource);
            box.addView(gem,new FrameLayout.LayoutParams(-1,-1));
            return box;
        }
        GradientDrawable rim=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                primary?new int[]{0x442a1f0f,0x1216120b}:new int[]{0x66ebd09a,0x1cffffff,0x33b38b47});
        rim.setCornerRadius(dp(11));
        GradientDrawable fill=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                primary?new int[]{0x2a16120b,0x1216120b}:new int[]{0xff26242c,0xff15141a});
        fill.setCornerRadius(dp(10));
        LayerDrawable bg=new LayerDrawable(new Drawable[]{rim,fill});
        int edge=Math.max(1,dp(1));
        bg.setLayerInset(1,edge,edge,edge,edge);
        box.setBackground(bg);
        int glyphSize=Math.max(14,size-16);
        box.addView(new HomeGlyph(this,icon,primary?INK:GOLD_LIGHT),
                new FrameLayout.LayoutParams(dp(glyphSize),dp(glyphSize),Gravity.CENTER));
        return box;
    }
    private void elevate(View v,float dpVal,boolean accent){
        v.setElevation(dpVal*getResources().getDisplayMetrics().density);
        if(android.os.Build.VERSION.SDK_INT>=28){
            v.setOutlineSpotShadowColor(accent?0xaaD9B675:0xd9000000);
            v.setOutlineAmbientShadowColor(accent?0x55D9B675:0x99000000);
        }
    }
    private void interact(View v,View.OnClickListener click){
        v.setOnClickListener(click);v.setFocusable(true);
        v.setOnTouchListener((view,ev)->{
            int a=ev.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN)
                view.animate().scaleX(0.972f).scaleY(0.972f).setDuration(90).start();
            else if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)
                view.animate().scaleX(1f).scaleY(1f).setDuration(180)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
            return false;
        });
    }
    private LinearLayout card(String icon,String title,String detail,boolean primary,View.OnClickListener click){
        LinearLayout row=stack(false);row.setBackground(panel(primary,false,primary?30:20));row.setMinimumHeight(dp(detail==null?56:68));
        row.setPadding(dp(12),dp(10),dp(14),dp(10));
        elevate(row,primary?10f:5f,primary);
        add(row,medallion(icon,primary,38),38,38,0,0);
        LinearLayout words=stack(true);
        add(row,words,0,-2,13,0);
        TextView heading=label(title,17,primary?INK:TEXT,true);
        if(primary) {
            heading.setAutoSizeTextTypeUniformWithConfiguration(12,17,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            heading.setMaxLines(1);
        }
        add(words,heading,-1,primary?32:-2,0,0);
        if(detail!=null)add(words,label(detail,12,primary?0xdd2a2011:SUB,false),-1,-2,0,2);
        add(row,new HomeGlyph(this,"arrow",primary?INK:GOLD_LIGHT),15,15,8,0);
        interact(row,click);
        return row;
    }
    private TextView tile(LinearLayout parent,String icon,String title,boolean right,View.OnClickListener click){
        LinearLayout cell=stack(true);cell.setBackground(panel(false,false,20));
        cell.setPadding(dp(13),dp(13),dp(13),dp(13));
        elevate(cell,5f,false);
        add(parent,cell,0,-1,right?10:0,0);
        LinearLayout top=stack(false);add(cell,top,-1,-2,0,0);
        add(top,medallion(icon,false,34),34,34,0,0);
        add(top,new Space(this),0,1,0,0);
        add(top,new HomeGlyph(this,"arrow",SUB),13,13,0,0);
        add(cell,label(title,16,TEXT,true),-1,-2,0,6);
        TextView info=label("",13,GOLD_LIGHT,false);info.setSingleLine(true);info.setEllipsize(TextUtils.TruncateAt.END);
        add(cell,info,-1,-2,0,2);
        interact(cell,click);
        return info;
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        prefs=SettingsPanel.prefs(this);
        host=prefs.getString("connect.host","");
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        if(android.os.Build.VERSION.SDK_INT>=23){
            getWindow().getDecorView().setSystemUiVisibility(0);
        }
        FrameLayout canvas=new FrameLayout(this);
        canvas.setBackgroundColor(BG);
        ImageView mountains=new ImageView(this);
        mountains.setImageResource(R.drawable.hghbackdrop);
        mountains.setScaleType(ImageView.ScaleType.FIT_XY);
        mountains.setAlpha(0.92f);
        canvas.addView(mountains);
        View shade=new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x3808090c,0x6608090c,0x2808090c}));canvas.addView(shade);
        View bloomTop=new View(this);
        GradientDrawable gTop=new GradientDrawable();
        gTop.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        gTop.setGradientCenter(0.75f,0.10f);
        gTop.setGradientRadius(dp(340));
        gTop.setColors(new int[]{0x2ad9b675,0x10a98140,0x00000000});
        bloomTop.setBackground(gTop);
        canvas.addView(bloomTop);
        canvas.addView(new PearlAmbient(this));
        ScrollView scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        int content=Math.min(getResources().getDisplayMetrics().widthPixels,dp(560));
        canvas.addView(scroll,new FrameLayout.LayoutParams(content,-1,Gravity.CENTER_HORIZONTAL));
        Play.safeArea(scroll);
        setContentView(canvas);
        LinearLayout page=stack(true);
        page.setPadding(dp(16),dp(18),dp(16),dp(58));
        page.setClipChildren(false);page.setClipToPadding(false);
        scroll.addView(page);

        LinearLayout header=stack(false);
        add(page,header,-1,-2,0,0);
        ImageView mark=new ImageView(this);
        mark.setImageResource(R.drawable.hghmark);
        mark.setBackground(panel(false,true,14));mark.setClipToOutline(true);
        mark.setPadding(dp(1),dp(1),dp(1),dp(1));
        elevate(mark,8f,true);
        add(header,mark,46,46,0,0);
        LinearLayout brand=stack(true);
        add(header,brand,0,-2,12,0);
        TextView title=new TextView(this){
            private Shader finish;
            private float lastSize;
            @Override protected void onDraw(Canvas c){
                Paint paint=getPaint();
                float em=paint.getTextSize();
                float baseline=getBaseline();
                if(finish==null||em!=lastSize){
                    lastSize=em;
                    finish=new LinearGradient(0,baseline-em*.76f,0,baseline,
                        new int[]{0xfffffef3,0xffffdf90,0xfffff4d8,0xffee9c3b,0xffffdb86},
                        new float[]{0,.29f,.48f,.55f,1},Shader.TileMode.CLAMP);
                }
                String name=getText().toString();
                float x=getPaddingLeft();
                paint.setColor(0xff48240e);
                c.drawText(name,x+em*.04f,baseline+em*.115f,paint);
                paint.setColor(0xff93501f);
                c.drawText(name,x+em*.02f,baseline+em*.065f,paint);
                paint.setColor(Color.WHITE);
                paint.setShader(finish);
                c.drawText(name,x,baseline,paint);
                paint.setShader(null);
            }
        };
        title.setText("HGH Translator");
        title.setTypeface(Typeface.create("sans-serif-black",Typeface.NORMAL));
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setSingleLine(true);title.setLetterSpacing(-.025f);
        title.setPadding(0,0,dp(3),dp(2));
        title.setAutoSizeTextTypeUniformWithConfiguration(13,23,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        add(brand,title,-1,32,0,0);
        TextView tag=label("Hiểu từng lời thoại",12,SUB,false);
        add(brand,tag,-1,-2,0,1);
        FrameLayout gear=new FrameLayout(this);gear.setContentDescription("Cài đặt");gear.setBackground(panel(false,true,14));
        elevate(gear,6f,false);
        gear.addView(new HomeGlyph(this,"settings",GOLD_LIGHT),new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.CENTER));
        interact(gear,v->SettingsPanel.show(this,"settings"));
        LinearLayout shortcuts=stack(false);
        TextView guide=label("?",20,GOLD_LIGHT,true);
        guide.setGravity(Gravity.CENTER);guide.setBackground(panel(false,true,22));
        guide.setContentDescription("Hướng dẫn");
        interact(guide,v->before());
        add(shortcuts,guide,44,44,0,0);
        add(shortcuts,gear,44,44,8,0);
        add(shortcuts,new Mascots(this),Math.min(176,Math.max(100,(int)(content/getResources().getDisplayMetrics().density)-140)),54,10,0);
        add(page,shortcuts,-1,-2,0,10);
        header.setPadding(0,0,content/4,0);


        LinearLayout console=stack(true);console.setBackground(panel(false,true,24));
        console.setPadding(dp(14),dp(14),dp(14),dp(14));
        console.setClipChildren(false);console.setClipToPadding(false);
        elevate(console,10f,false);
        add(page,console,-1,-2,0,22);
        LinearLayout tabs=stack(false);
        tabs.setBackground(recessed(26));tabs.setPadding(dp(4),dp(4),dp(4),dp(4));
        translate=label("Dịch",14,TEXT,true);narrate=label("Thuyết minh",14,TEXT,true);
        translate.setGravity(Gravity.CENTER);narrate.setGravity(Gravity.CENTER);
        add(tabs,translate,0,42,0,0);add(tabs,narrate,0,42,2,0);
        interact(translate,v->mode(false));interact(narrate,v->mode(true));
        add(console,tabs,-1,-2,0,0);
        LinearLayout connection=stack(false);connection.setPadding(dp(4),dp(10),dp(2),dp(6));
        current=label("",12,SUB,false);current.setMaxLines(2);
        add(connection,current,0,-2,0,0);
        LinearLayout scan=stack(false);
        scan.setBackground(panel(false,false,20));scan.setPadding(dp(12),dp(0),dp(12),dp(0));
        add(scan,new HomeGlyph(this,"scan",GOLD_LIGHT),15,15,0,0);
        add(scan,label("Dò máy",12,GOLD_LIGHT,true),-2,-2,6,0);
        interact(scan,v->discoverDialog());
        add(connection,scan,-2,44,8,0);
        add(console,connection,-1,-2,0,0);
        LinearLayout play=card("gamepad","Ghép và chơi PS4 / PS5",null,true,v->startActivity(new Intent(this,ConnectDashboard.class)));
        add(console,play,-1,-2,0,4);


        add(page,card("tv","Phụ đề trên TV","Google TV · LG · Samsung",false,
                v->SettingsPanel.show(this,"tv")),-1,-2,0,8);
        add(page,card("video","Dịch video trên web","Phụ đề, giọng đọc và OCR",false,
                v->startActivity(new Intent(this,WebVideo.class))),-1,-2,0,10);

        add(page,sectionLabel("CÔNG CỤ & CẤU HÌNH"),-1,-2,0,18);
        LinearLayout methods=stack(false),media=stack(false);
        methods.setClipChildren(false);media.setClipChildren(false);
        add(page,methods,-1,-2,0,8);
        engine=tile(methods,"engine","Cách dịch",false,v->SettingsPanel.show(this,"engine"));
        voice=tile(methods,"voice","Giọng đọc",true,v->SettingsPanel.show(this,"voice"));
        add(page,media,-1,-2,0,10);
        game=tile(media,"games","Kho game",false,v->openPlay(true));
        subtitles=tile(media,"captions","Phụ đề",true,v->SettingsPanel.show(this,"captions"));
        add(page,card("profile","Hồ sơ game","Phong cách dịch và nhân vật",false,
                v->SettingsPanel.show(this,"profiles")),-1,-2,0,10);
        AppUpdater.checkIfDue(this);
    }
    private void openPlay(boolean catalog){
        if(!catalog&&!host.isEmpty())prefs.edit().putString("connect.host",host).apply();
        Intent intent=new Intent(this,Play.class).putExtra("host",host).putExtra("catalog",catalog);
        if(!catalog)intent.putExtra("pairWizard",true);
        startActivity(intent);
    }
    private void mode(boolean narration){
        prefs.edit().putBoolean("narration",narration).apply();
        refresh();
    }
    private TextView nickname,remaining;
    private ProgressBar setup;
    private boolean selectedGame(){return !"default".equals(prefs.getString("game","default"));}
    private int machines(){
        int n=0;
        for(String k:getSharedPreferences("ps",0).getAll().keySet())
            if(k.startsWith("PS5:")||k.startsWith("PS4:"))n++;
        return n;
    }
    private void hero(LinearLayout page){
        LinearLayout profile=stack(true);profile.setBackground(panel(false,true,18));
        profile.setPadding(dp(16),dp(14),dp(16),dp(15));
        elevate(profile,8f,false);
        add(page,profile,-1,-2,0,16);
        LinearLayout top=stack(false);add(profile,top,-1,-2,0,0);
        LinearLayout identity=stack(true);add(top,identity,0,-2,0,0);
        nickname=label("",17,TEXT,true);nickname.setLetterSpacing(-0.01f);add(identity,nickname,-1,-2,0,0);
        remaining=label("",12,GOLD_LIGHT,false);add(identity,remaining,-1,-2,0,3);
        interact(remaining,v->before());
        TextView edit=label("Sửa tên",12,TEXT,true);edit.setGravity(Gravity.CENTER);
        edit.setBackground(panel(false,false,10));
        edit.setPadding(dp(12),0,dp(12),0);
        add(top,edit,-2,34,8,0);
        interact(edit,v->{
            EditText input=new EditText(this);input.setSingleLine();input.setText(prefs.getString("nickname",""));
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(26)});
            new AlertDialog.Builder(this).setTitle("Tên người chơi").setView(input)
                .setNegativeButton("Hủy",null).setPositiveButton("Lưu",(d,w)->
                prefs.edit().putString("nickname",input.getText().toString().trim()).apply()).show();
        });
        setup=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        setup.setMax(2);setup.setProgressTintList(ColorStateList.valueOf(GOLD_LIGHT));
        setup.setProgressBackgroundTintList(ColorStateList.valueOf(0x28ffffff));
        add(profile,setup,-1,5,0,12);
        interact(profile,v->before());
    }
    private String method(){
        if(prefs.getBoolean("groq",false))return "Groq · "+(GeminiKeys.groq(this).has()?CompatChat.selectedGroqModel(this):"Chưa có khóa");
        boolean ai=prefs.getBoolean("openAI",false);
        if(!ai&&!prefs.getBoolean("gemini",false))return "Dịch trên máy";
        boolean key=(ai?GeminiKeys.openAI(this):GeminiKeys.get(this)).has();
        return (ai?"OpenAI":"Gemini")+(!key?" · Chưa có khóa":" · "+(ai?OpenAI.selectedModel(this):Gemini.selectedModel(this)));
    }
    private void before(){
        android.app.Dialog sheet=new android.app.Dialog(this);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll=new ScrollView(this);LinearLayout body=stack(true);scroll.addView(body);
        GradientDrawable sheetBg=new GradientDrawable();sheetBg.setColor(0xff101015);
        sheetBg.setCornerRadii(new float[]{dp(20),dp(20),dp(20),dp(20),0,0,0,0});
        sheetBg.setStroke(1,BORDER);
        body.setBackground(sheetBg);body.setPadding(dp(18),dp(8),dp(18),dp(28));
        View handle=new View(this);
        GradientDrawable bar=new GradientDrawable();bar.setColor(0x44ffffff);bar.setCornerRadius(dp(2));
        handle.setBackground(bar);
        LinearLayout.LayoutParams hlp=new LinearLayout.LayoutParams(dp(36),dp(4));
        hlp.gravity=Gravity.CENTER_HORIZONTAL;hlp.topMargin=dp(4);hlp.bottomMargin=dp(12);
        body.addView(handle,hlp);
        LinearLayout top=stack(false);add(body,top,-1,-2,0,0);
        add(top,label("Trước khi chơi",20,TEXT,true),0,-2,0,0);
        TextView close=label("×",22,SUB,false);close.setContentDescription("Đóng");
        close.setGravity(Gravity.CENTER);close.setBackground(panel(false,12));add(top,close,40,40,0,0);
        interact(close,v->sheet.dismiss());add(body,label("Kiểm tra máy, trò chơi và cách dịch trước khi bắt đầu.",13,GOLD,false),-1,-2,0,8);
        Runnable connect=()->startActivity(new Intent(this,ConnectDashboard.class));
        String[][] rows={{"Máy chơi game",machines()==0?"Chưa ghép nối":"Đã ghép "+machines()+" máy","Ghép nối"},
            {"Game",selectedGame()?prefs.getString("gameTitle","Mặc định"):"Chưa chọn game","Chọn"},
            {"Cách dịch",method(),"Sửa"},{"Phụ đề trên TV",TvSender.paired()?"Đã ghép TV":"TV tùy chọn","Nối"}};
        Runnable[] links={connect,()->openPlay(true),()->SettingsPanel.show(this,"engine"),()->SettingsPanel.show(this,"tv")};
        for(int i=0;i<rows.length;i++){
            String[] r=rows[i];Runnable link=links[i];
            LinearLayout line=stack(false);line.setPadding(dp(14),dp(12),dp(12),dp(12));
            line.setBackground(panel(false,14));add(body,line,-1,-2,0,10);
            LinearLayout words=stack(true);add(line,words,0,-2,0,0);
            add(words,label(r[0],12,SUB,false),-1,-2,0,0);
            add(words,label(r[1],14,TEXT,true),-1,-2,0,3);
            TextView action=label(r[2],13,INK,true);action.setBackground(panel(true,10));action.setGravity(Gravity.CENTER);
            add(line,action,88,38,8,0);interact(line,v->{sheet.dismiss();link.run();});
        }
        TextView go=label("Vẫn vào chơi",15,INK,true);go.setGravity(Gravity.CENTER);go.setBackground(panel(true,12));
        add(body,go,-1,48,0,16);interact(go,v->{sheet.dismiss();connect.run();});
        sheet.setContentView(scroll);Window w=sheet.getWindow();
        if(w!=null){
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
        }
        sheet.show();
        if(w!=null)w.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels,dp(560)),-2);
    }
    private void refresh(){
        if(nickname!=null){
            String name=prefs.getString("nickname","");
            nickname.setText(name.isEmpty()?"Đặt tên của bạn":name);
        }
        int done=(machines()>0?1:0)+(selectedGame()?1:0);
        if(setup!=null)setup.setProgress(done);
        if(remaining!=null)remaining.setText(done==2?"Xem thiết lập trước khi chơi  ›":"Còn "+(2-done)+" bước trước khi chơi  ›");
        boolean narration=prefs.getBoolean("narration",false);
        narrate.setSelected(narration);translate.setSelected(!narration);
        narrate.setBackground(narration?panel(true,22):null);
        translate.setBackground(narration?null:panel(true,22));
        narrate.setTextColor(narration?INK:SUB);translate.setTextColor(narration?SUB:INK);
        int count=machines();
        current.setText(!host.isEmpty()?host:count==0?"Chưa ghép PlayStation":"Đã ghép "+count+" máy");
        engine.setText(narration?"Đọc tiếng Việt":prefs.getBoolean("groq",false)?"Groq · Siêu tốc":prefs.getBoolean("openAI",false)?"OpenAI · PS":prefs.getBoolean("gemini",false)?"Google Gemini":"Dịch trên máy");
        voice.setText(String.format(Locale.US,"%s · %.1f×",narration||prefs.getBoolean("voice",true)?"Đã bật":"Tắt",prefs.getFloat("speed",1f)));
        game.setText(prefs.getString("gameTitle","Mặc định"));
        subtitles.setText(prefs.getBoolean("bilingual",false)?"Song ngữ":"Tiếng Việt");
    }
    private final SharedPreferences.OnSharedPreferenceChangeListener observe=(p,k)->refresh();
    @Override protected void onResume(){super.onResume();host=prefs.getString("connect.host",host);prefs.registerOnSharedPreferenceChangeListener(observe);refresh();}
    @Override protected void onPause(){prefs.unregisterOnSharedPreferenceChangeListener(observe);super.onPause();}
    private void discoverDialog(){
        LinearLayout box=stack(true);box.setPadding(dp(19),dp(10),dp(19),dp(6));
        add(box,label("Kết nối điện thoại và PlayStation cùng Wi-Fi. Để trống địa chỉ để tự tìm.",15,SUB,false),-1,-2,0,0);
        EditText ip=new EditText(this);ip.setSingleLine();ip.setHint("Địa chỉ IPv4");
        ip.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789."));
        ip.setText(host);
        add(box,ip,-1,-2,0,8);
        Button scan=new Button(this);scan.setText("Dò trong mạng");scan.setAllCaps(false);
        scan.setBackground(panel(true,15));scan.setTextColor(INK);
        add(box,scan,-1,48,0,6);
        TextView result=label("",15,GOLD,false);result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(box,result,-1,-2,0,10);
        LinearLayout matches=stack(true);add(box,matches,-1,-2,0,0);
        ScrollView sheet=new ScrollView(this);sheet.addView(box);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Tìm PlayStation").setView(sheet)
            .setNegativeButton("Đóng",null).setPositiveButton("Ghép máy",null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String address=ip.getText().toString().trim();
            if(!address.isEmpty()&&!valid(address)){result.setText("IPv4 không hợp lệ");return;}
            host=address;dialog.dismiss();openPlay(false);
        });
        final int[] scanToken={0};
        scan.setOnClickListener(v->{
            String addr=ip.getText().toString().trim();
            matches.removeAllViews();
            int token=++scanToken[0];
            if(!addr.isEmpty()&&!valid(addr)){result.setText("IPv4 không hợp lệ");return;}
            result.setText("Đang dò…");
            new Thread(()->{
                String msg=discover(getApplicationContext(),addr);
                runOnUiThread(()->{
                    if(isDestroyed()||!dialog.isShowing()||token!=scanToken[0])return;
                    String[] rows=msg.split("\n");
                    if(!valid(rows[0].split(" ")[0])){result.setText(msg);return;}
                    result.setText("Chọn máy để ghép");
                    for(String item:rows){
                        Button option=new Button(this);option.setText(item);option.setAllCaps(false);
                        option.setOnClickListener(t->{host=item.split(" ")[0];dialog.dismiss();openPlay(false);});
                        matches.addView(option);
                    }
                });
            }).start();
        });
        dialog.setOnDismissListener(d->scanToken[0]++);
        scan.performClick();
    }
    private static boolean valid(String addr){
        return !addr.contains(":")&&android.util.Patterns.IP_ADDRESS.matcher(addr).matches();
    }
 static String discover(String addr){return discover(null,addr);}
 static String discover(android.content.Context context,String addr){
  Set<String> found=new LinkedHashSet<>();
  Set<InetAddress> targets=new LinkedHashSet<>();
  android.net.wifi.WifiManager.MulticastLock lock=null;
  int sent=0;
  Exception lastError=null;
  try{
   if(addr!=null&&!addr.isEmpty()){
    targets.add(InetAddress.getByName(addr));
   }else{
    try{
     Enumeration<NetworkInterface> ifaces=NetworkInterface.getNetworkInterfaces();
     while(ifaces!=null&&ifaces.hasMoreElements()){
      NetworkInterface ni=ifaces.nextElement();
      if(!ni.isUp()||ni.isLoopback())continue;
      for(InterfaceAddress ia:ni.getInterfaceAddresses()){
       InetAddress b=ia.getBroadcast();
       if(b instanceof Inet4Address)targets.add(b);
      }
     }
    }catch(Exception ignored){}
    targets.add(InetAddress.getByName("255.255.255.255"));
   }
   if(context!=null){
    try{
     android.net.wifi.WifiManager wifi=(android.net.wifi.WifiManager)context.getApplicationContext().getSystemService(WIFI_SERVICE);
     if(wifi!=null){
      lock=wifi.createMulticastLock("hgh.ps.discovery");
      lock.setReferenceCounted(false);
      lock.acquire();
     }
    }catch(Exception ignored){}
   }
   try(DatagramSocket socket=new DatagramSocket()){
    socket.setBroadcast(true);
    socket.setReuseAddress(true);
    socket.setSoTimeout(250);
    long start=android.os.SystemClock.elapsedRealtime();
    long end=start+3000;
    boolean resent=false;
    for(int round=0;round<2;round++){
     if(round==1){if(resent||!found.isEmpty())break;resent=true;}
     for(InetAddress target:targets){
      for(boolean ps5:new boolean[]{false,true}){
       try{
        byte[] data=search(ps5).getBytes(StandardCharsets.US_ASCII);
        socket.send(new DatagramPacket(data,data.length,target,port(ps5)));
        sent++;
       }catch(Exception e){lastError=e;}
      }
     }
     if(round==0){
      long firstWait=Math.min(end,start+450);
      while(android.os.SystemClock.elapsedRealtime()<firstWait)
       receiveDiscovery(socket,found);
     }
    }
    while(android.os.SystemClock.elapsedRealtime()<end)
     receiveDiscovery(socket,found);
   }
  }catch(Exception e){lastError=e;}
  finally{
   if(lock!=null&&lock.isHeld())try{lock.release();}catch(Exception ignored){}
  }
  if(found.isEmpty()&&sent==0&&lastError!=null)return "Lỗi mạng · "+lastError.getMessage();
  return found.isEmpty()?"Không tìm thấy máy. Kiểm tra Remote Play và cùng Wi-Fi/LAN hoặc nhập IPv4.":String.join("\n",found);
 }
 private static void receiveDiscovery(DatagramSocket socket,Set<String> found)throws Exception{
  DatagramPacket p=new DatagramPacket(new byte[2048],2048);
  try{socket.receive(p);}catch(SocketTimeoutException ex){return;}
  String body=new String(p.getData(),0,p.getLength(),StandardCharsets.US_ASCII);
  int k=status(body);
  if(k==0)return;
  String kind="",name="";
  for(String line:body.split("\\r?\\n")){
   int sep=line.indexOf(':');
   if(sep<=0)continue;
   String h=line.substring(0,sep).trim().toLowerCase(Locale.ROOT);
   String v=line.substring(sep+1).trim();
   if("host-type".equals(h))kind=v;
   else if("host-name".equals(h))name=v;
  }
  String state=k==620?"Đang nghỉ":"Đang bật";
  String label=p.getAddress().getHostAddress()+" · "+state;
  if(!kind.isEmpty())label+=" · "+kind;
  if(!name.isEmpty())label+=" · "+name;
  found.add(label);
 }
 public boolean onKeyDown(int key,KeyEvent event){
  if(KeyEvent.isGamepadButton(key)){
   Toast.makeText(this,"Tay cầm · "+KeyEvent.keyCodeToString(key),Toast.LENGTH_SHORT).show();return true;
  }
  return super.onKeyDown(key,event);
 }
 private static final class Mascots extends View {
  private final Drawable[] icons;
  private long jumped;
  private int pair;
  Mascots(android.content.Context context){
   super(context);
   icons=new Drawable[]{context.getDrawable(R.drawable.pal0),context.getDrawable(R.drawable.pal1),
       context.getDrawable(R.drawable.pal2),context.getDrawable(R.drawable.pal3),
       context.getDrawable(R.drawable.pal4),context.getDrawable(R.drawable.pal5),context.getDrawable(R.drawable.pal6),
       context.getDrawable(R.drawable.pal7),context.getDrawable(R.drawable.pal8),context.getDrawable(R.drawable.pal9)};
   setContentDescription("Chạm để các bạn đồng hành nhảy lên");
   setOnClickListener(v->{pair=2-pair;jumped=android.os.SystemClock.uptimeMillis();invalidate();});
  }
  @Override protected void onDraw(Canvas c){
   boolean moving=android.animation.ValueAnimator.areAnimatorsEnabled()&&isShown()&&hasWindowFocus();
   long now=android.os.SystemClock.uptimeMillis();
   float step=getWidth()/4f;
   int half=(int)Math.min(step*.46f,getHeight()*.37f);
   for(int i=0;i<4;i++){
    double phase=now/440.0+i*1.55;
    float wave=moving?(float)Math.sin(phase):0;
    float t=(now-jumped-i*85)/460f;
    float hop=moving&&jumped!=0&&t>0&&t<1?(float)Math.sin(Math.PI*t):0;
    c.save();
    c.translate(step*(i+.5f),getHeight()*(.54f+wave*.058f-hop*.14f));
    c.rotate(7*wave+hop*(i%2==0?13:-13));
    c.scale(1+.065f*hop,1-.04f*wave);
    long cycle=moving?(now+i*670)%3300:1500;
    int pose=cycle<150?1:cycle>2650||hop>.5f?2:0;
    int id=i==0?4+pose:i==1?7+pose:pair+i-2;
    icons[id].setBounds(-half,-half,half,half);
    icons[id].draw(c);
    c.restore();
   }
   if(moving)postInvalidateDelayed(42);
  }
  @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)invalidate();}
 }
 private static final class PearlAmbient extends View {
  private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
  private final float[] seeds=new float[22];
  private long start=android.os.SystemClock.uptimeMillis();
  private boolean active;
  private final Runnable frame=new Runnable(){
   @Override public void run(){
    if(!active||!hasWindowFocus()||!android.animation.ValueAnimator.areAnimatorsEnabled())return;
    invalidate();
    postDelayed(this,42);
   }
  };
  @Override public void onWindowFocusChanged(boolean focus){
   super.onWindowFocusChanged(focus);removeCallbacks(frame);if(focus)post(frame);
  }
  PearlAmbient(android.content.Context context){
   super(context);
   setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
   for(int i=0;i<seeds.length;i++)seeds[i]=i*1.73f;
  }
  @Override protected void onAttachedToWindow(){
   super.onAttachedToWindow();active=true;start=android.os.SystemClock.uptimeMillis();post(frame);
  }
  @Override protected void onDetachedFromWindow(){
   active=false;removeCallbacks(frame);super.onDetachedFromWindow();
  }
  @Override protected void onDraw(Canvas c){
   int w=getWidth(),h=getHeight();
   if(w<=0||h<=0)return;
   float t=(android.os.SystemClock.uptimeMillis()-start)/1000f;
   float pulse=0.5f+0.5f*(float)Math.sin(t*0.9f);
   paint.setColor(Color.argb((int)(14+14*pulse),217,182,117));
   c.drawOval(w*0.25f,-40f,w*1.1f,240f,paint);
   for(int i=0;i<seeds.length;i++){
    float s=seeds[i];
    float x=(float)(Math.sin(s*2.1+t*0.18)*0.5+0.5)*w;
    float y=(s*73f-t*(12f+(i%4)*4.5f))%h;
    if(y<0)y+=h;
    float r=1.5f+(i%3)*1.05f;
    float alpha=0.22f+0.34f*(0.5f+0.5f*(float)Math.sin(t*1.4f+s));
    int a=(int)(Math.max(0f,Math.min(1f,alpha))*255f);
    paint.setColor(i%2==0?Color.argb(a,243,223,182):Color.argb((int)(a*0.72f),217,182,117));
    c.drawCircle(x,y,r*getResources().getDisplayMetrics().density*0.65f,paint);
   }
  }
 }
}
