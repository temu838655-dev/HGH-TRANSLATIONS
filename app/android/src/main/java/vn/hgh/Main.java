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

    private static final int BG=0xff09090c, SURFACE=0xe8141419, SURFACE_HIGH=0xf01c1c23,
            BORDER=0x26ffffff, BORDER_GOLD=0x59d9b675,
            GOLD=0xffd9b675, GOLD_LIGHT=0xffe8cb93, GOLD_DEEP=0xffc29b58,
            INK=0xff16120b, TEXT=0xfff4f2ed, SUB=0xff9b9a9f;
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
    private RippleDrawable panel(boolean active,int radius){
        GradientDrawable fill=active
                ? new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{GOLD_LIGHT,GOLD,GOLD_DEEP})
                : new GradientDrawable();
        if(!active)fill.setColor(SURFACE);
        float edge=getResources().getDisplayMetrics().density;
        int border=Math.max(1,Math.round(edge*.75f));
        fill.setCornerRadius(dp(radius));
        fill.setStroke(border,active?0x66f5e2ba:BORDER);
        return new RippleDrawable(ColorStateList.valueOf(active?0x2816120b:0x22d9b675),fill,null);
    }
    private void interact(View v,View.OnClickListener click){
        v.setOnClickListener(click);v.setFocusable(true);
    }
    private LinearLayout card(String icon,String title,String detail,boolean primary,View.OnClickListener click){
        LinearLayout row=stack(false);row.setBackground(panel(primary,14));row.setMinimumHeight(dp(detail==null?52:64));
        row.setPadding(dp(16),dp(10),dp(14),dp(10));
        add(row,new HomeGlyph(this,icon,primary?INK:GOLD),22,22,0,0);
        LinearLayout words=stack(true);
        add(row,words,0,-2,14,0);
        add(words,label(title,15,primary?INK:TEXT,true),-1,-2,0,0);
        if(detail!=null)add(words,label(detail,12,primary?INK:SUB,false),-1,-2,0,2);
        add(row,new HomeGlyph(this,"arrow",primary?INK:SUB),15,15,6,0);
        interact(row,click);
        return row;
    }
    private TextView tile(LinearLayout parent,String icon,String title,boolean right,View.OnClickListener click){
        LinearLayout cell=stack(true);cell.setBackground(panel(false,14));
        cell.setPadding(dp(14),dp(13),dp(14),dp(13));
        add(parent,cell,0,-1,right?10:0,0);
        LinearLayout top=stack(false);add(cell,top,-1,-2,0,0);
        add(top,new HomeGlyph(this,icon,GOLD),20,20,0,0);
        add(top,new Space(this),0,1,0,0);
        add(top,new HomeGlyph(this,"arrow",SUB),13,13,0,0);
        add(cell,label(title,14,TEXT,true),-1,-2,0,10);
        TextView info=label("",12,SUB,false);info.setSingleLine(true);info.setEllipsize(TextUtils.TruncateAt.END);
        add(cell,info,-1,-2,0,2);
        interact(cell,click);
        return info;
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        prefs=SettingsPanel.prefs(this);
        host=prefs.getString("connect.host","");
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        FrameLayout canvas=new FrameLayout(this);
        canvas.setBackgroundColor(BG);
        ImageView mountains=new ImageView(this);
        mountains.setImageResource(R.drawable.hghbackdrop);
        mountains.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mountains.setAlpha(0.55f);
        canvas.addView(mountains);
        View shade=new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xd909090c,0xba0b0b10,0xf209090c}));canvas.addView(shade);
        ScrollView scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        int content=Math.min(getResources().getDisplayMetrics().widthPixels,dp(560));
        canvas.addView(scroll,new FrameLayout.LayoutParams(content,-1,Gravity.CENTER_HORIZONTAL));
        Play.safeArea(scroll);
        setContentView(canvas);
        LinearLayout page=stack(true);
        page.setPadding(dp(16),dp(18),dp(16),dp(56));
        scroll.addView(page);

        LinearLayout header=stack(false);
        add(page,header,-1,-2,0,0);
        ImageView mark=new ImageView(this);
        mark.setImageResource(R.drawable.hghmark);
        GradientDrawable box=new GradientDrawable();box.setCornerRadius(dp(12));box.setColor(0xff000000);
        box.setStroke(Math.max(1,dp(1)/2),BORDER_GOLD);
        mark.setBackground(box);mark.setClipToOutline(true);
        add(header,mark,44,44,0,0);
        LinearLayout brand=stack(true);
        add(header,brand,0,-2,12,0);
        TextView title=label("HGH Translator",20,TEXT,true);
        title.setAutoSizeTextTypeUniformWithConfiguration(15,20,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        title.setSingleLine(true);title.setLetterSpacing(-0.01f);
        add(brand,title,-1,26,0,0);
        TextView tag=label("Tiếng Việt trong từng màn chơi",12,SUB,false);
        add(brand,tag,-1,-2,0,1);
        FrameLayout gear=new FrameLayout(this);gear.setContentDescription("Cài đặt");gear.setBackground(panel(false,12));
        gear.addView(new HomeGlyph(this,"settings",GOLD),new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.CENTER));
        interact(gear,v->SettingsPanel.show(this,"settings"));add(header,gear,42,42,8,0);

        hero(page);
        LinearLayout console=stack(true);console.setBackground(panel(false,16));
        console.setPadding(dp(12),dp(12),dp(12),dp(12));
        add(page,console,-1,-2,0,14);
        LinearLayout tabs=stack(false);
        GradientDrawable tabTrack=new GradientDrawable();
        tabTrack.setColor(0xff0d0d11);tabTrack.setCornerRadius(dp(10));tabTrack.setStroke(1,BORDER);
        tabs.setBackground(tabTrack);tabs.setPadding(dp(3),dp(3),dp(3),dp(3));
        translate=label("Dịch",14,TEXT,true);narrate=label("Thuyết minh",14,TEXT,true);
        translate.setGravity(Gravity.CENTER);narrate.setGravity(Gravity.CENTER);
        add(tabs,translate,0,38,0,0);add(tabs,narrate,0,38,2,0);
        interact(translate,v->mode(false));interact(narrate,v->mode(true));
        add(console,tabs,-1,-2,0,0);
        LinearLayout connection=stack(false);connection.setPadding(dp(4),dp(6),dp(2),dp(4));
        current=label("",12,SUB,false);current.setMaxLines(2);
        add(connection,current,0,-2,0,0);
        LinearLayout scan=stack(false);
        add(scan,new HomeGlyph(this,"scan",GOLD),17,17,0,0);
        add(scan,label("Dò máy",13,GOLD,true),-2,-2,6,0);
        interact(scan,v->discoverDialog());
        add(connection,scan,-2,40,8,0);
        add(console,connection,-1,-2,0,0);
        LinearLayout play=card("gamepad","Ghép và chơi PS4 / PS5",null,true,v->startActivity(new Intent(this,ConnectDashboard.class)));
        add(console,play,-1,-2,0,4);
        add(console,card("xbox","Xbox One / Series X|S",null,false,
                v->startActivity(new Intent(this,Xbox.class))),-1,-2,0,8);

        add(page,card("tv","Phụ đề trên TV","Samsung · LG · Android TV · Trình duyệt",false,
                v->SettingsPanel.show(this,"tv")),-1,-2,0,12);
        add(page,card("video","Dịch video trên web","YouTube hoặc trang khác: dịch phụ đề, thuyết minh, OCR",false,
                v->startActivity(new Intent(this,WebVideo.class))),-1,-2,0,10);
        LinearLayout methods=stack(false),media=stack(false),games=stack(false);
        add(page,methods,-1,-2,0,10);
        engine=tile(methods,"engine","Cách dịch",false,v->SettingsPanel.show(this,"engine"));
        voice=tile(methods,"voice","Giọng đọc",true,v->SettingsPanel.show(this,"voice"));
        add(page,media,-1,-2,0,10);
        game=tile(media,"games","Kho game",false,v->openPlay(true));
        subtitles=tile(media,"captions","Phụ đề",true,v->SettingsPanel.show(this,"captions"));
        add(page,games,-1,-2,0,10);
        tile(games,"scan","Nhận diện/OCR",false,v->SettingsPanel.show(this,"ocr")).setText("Tần suất quét");
        tile(games,"profile","Hồ sơ game",true,v->SettingsPanel.show(this,"profiles")).setText("Tuỳ chỉnh");
        add(page,card("image","Dịch phụ đề từ ảnh hoặc văn bản",null,false,
                v->startActivity(new Intent(this,Subtitles.class))),-1,-2,0,10);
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
    private void shortcut(LinearLayout row,String icon,String title,Runnable click){
        LinearLayout item=stack(false);item.setGravity(Gravity.CENTER);
        item.setBackground(panel(false,12));item.setPadding(dp(12),dp(10),dp(12),dp(10));
        add(item,new HomeGlyph(this,icon,GOLD),18,18,0,0);
        add(item,label(title,13,TEXT,true),-2,-2,8,0);
        add(row,item,0,44,0,0);
        interact(item,v->click.run());
    }
    private void hero(LinearLayout page){
        LinearLayout profile=stack(true);profile.setBackground(panel(false,16));
        profile.setPadding(dp(16),dp(14),dp(16),dp(14));add(page,profile,-1,-2,0,14);
        LinearLayout top=stack(false);add(profile,top,-1,-2,0,0);
        ImageView emblem=new ImageView(this);emblem.setImageResource(R.drawable.hghmark);
        GradientDrawable emblemBg=new GradientDrawable();emblemBg.setCornerRadius(dp(10));emblemBg.setColor(0xff000000);
        emblemBg.setStroke(1,BORDER_GOLD);emblem.setBackground(emblemBg);emblem.setClipToOutline(true);
        add(top,emblem,40,40,0,0);
        LinearLayout identity=stack(true);add(top,identity,0,-2,12,0);
        nickname=label("",16,TEXT,true);add(identity,nickname,-1,-2,0,0);
        remaining=label("",12,GOLD,false);add(identity,remaining,-1,-2,0,2);
        interact(remaining,v->before());
        TextView edit=label("Sửa tên",13,SUB,false);edit.setGravity(Gravity.CENTER);
        edit.setPadding(dp(8),0,dp(4),0);
        add(top,edit,-2,40,0,0);
        interact(edit,v->{
            EditText input=new EditText(this);input.setSingleLine();input.setText(prefs.getString("nickname",""));
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(26)});
            new AlertDialog.Builder(this).setTitle("Tên người chơi").setView(input)
                .setNegativeButton("Hủy",null).setPositiveButton("Lưu",(d,w)->
                prefs.edit().putString("nickname",input.getText().toString().trim()).apply()).show();
        });
        setup=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        setup.setMax(2);setup.setProgressTintList(ColorStateList.valueOf(GOLD));
        setup.setProgressBackgroundTintList(ColorStateList.valueOf(0x28ffffff));
        add(profile,setup,-1,4,0,12);
        LinearLayout actions=stack(false);add(profile,actions,-1,-2,0,12);
        TextView start=label("Bắt đầu dịch",15,INK,true);start.setGravity(Gravity.CENTER);
        start.setBackground(panel(true,12));
        add(actions,start,-1,46,0,0);interact(start,v->before());
        LinearLayout quick=stack(false);add(profile,quick,-1,-2,0,10);
        shortcut(quick,"tv","Phụ đề TV",()->SettingsPanel.show(this,"tv"));
        add(quick,new Space(this),8,1,0,0);
        shortcut(quick,"video","Dịch video",()->startActivity(new Intent(this,WebVideo.class)));
    }
    private String method(){
        boolean ai=prefs.getBoolean("openAI",false);
        if(!ai&&!prefs.getBoolean("gemini",false))return "Dịch trên máy";
        boolean key=(ai?GeminiKeys.openAI(this):GeminiKeys.get(this)).has();
        return (ai?"OpenAI":"Gemini")+(!key?" · Chưa có khóa":" · "+(ai?OpenAI.selectedModel(this):Gemini.selectedModel(this)));
    }
    private void before(){
        android.app.Dialog sheet=new android.app.Dialog(this);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll=new ScrollView(this);LinearLayout body=stack(true);scroll.addView(body);
        GradientDrawable sheetBg=new GradientDrawable();sheetBg.setColor(0xff101014);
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
        interact(close,v->sheet.dismiss());add(body,label(remaining.getText().toString(),13,GOLD,false),-1,-2,0,8);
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
        String name=prefs.getString("nickname","");
        nickname.setText(name.isEmpty()?"Đặt tên của bạn":name);
        int done=(machines()>0?1:0)+(selectedGame()?1:0);
        setup.setProgress(done);
        remaining.setText(done==2?"Xem thiết lập trước khi chơi  ›":"Còn "+(2-done)+" bước trước khi chơi  ›");
        boolean narration=prefs.getBoolean("narration",false);
        narrate.setSelected(narration);translate.setSelected(!narration);
        narrate.setBackground(narration?panel(true,8):null);
        translate.setBackground(narration?null:panel(true,8));
        narrate.setTextColor(narration?INK:SUB);translate.setTextColor(narration?SUB:INK);
        int count=machines();
        current.setText(!host.isEmpty()?host:count==0?"Chưa ghép PlayStation":"Đã ghép "+count+" máy");
        engine.setText(narration?"Đọc tiếng Việt":prefs.getBoolean("openAI",false)?"OpenAI · PS":prefs.getBoolean("gemini",false)?"Google Gemini":"Dịch trên máy");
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
}
