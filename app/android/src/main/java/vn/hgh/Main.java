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

    private static final int GOLD=0xffffcb77, INK=0xff241808, SUB=0xffc6c4be;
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
        t.setTypeface(bold?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
        return t;
    }
    private RippleDrawable panel(boolean active,int radius){
        int[] colors=active?new int[]{0xffffe5a4,0xffffc65c,0xfff6a735}
                :new int[]{0xff17436a,0xff0d2344,0xff081730};
        GradientDrawable fill=new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors);
        float edge=getResources().getDisplayMetrics().density;
        int border=Math.max(1,Math.round(edge*.85f));
        fill.setCornerRadius(dp(radius)-border);
        GradientDrawable outline=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                active?new int[]{0xfffff1bd,0xffffa829,0xffffeaae}:
                    new int[]{0xff7eeaff,0xff215484,0xff317cb6});
        outline.setCornerRadius(dp(radius));
        LayerDrawable chrome=new LayerDrawable(new Drawable[]{outline,fill});
        chrome.setLayerInset(1,border,border,border,border);
        return new RippleDrawable(ColorStateList.valueOf(0x44ffda90),chrome,null);
    }
    private void interact(View v,View.OnClickListener click){
        v.setOnClickListener(click);v.setFocusable(true);
    }
    private LinearLayout card(String icon,String title,String detail,boolean primary,View.OnClickListener click){
        LinearLayout row=stack(false);row.setBackground(panel(primary,18));row.setMinimumHeight(dp(detail==null?52:66));
        row.setPadding(dp(15),dp(8),dp(10),dp(8));
        add(row,new HomeGlyph(this,icon,primary?INK:GOLD),27,27,0,0);
        LinearLayout words=stack(true);
        add(row,words,0,-2,13,0);
        add(words,label(title,16,primary?INK:Color.WHITE,true),-1,-2,0,0);
        if(detail!=null)add(words,label(detail,13,SUB,false),-1,-2,0,1);
        add(row,new HomeGlyph(this,"arrow",primary?INK:GOLD),17,17,4,0);
        interact(row,click);
        return row;
    }
    private TextView tile(LinearLayout parent,String icon,String title,boolean right,View.OnClickListener click){
        LinearLayout cell=stack(true);cell.setBackground(panel(false,18));
        cell.setPadding(dp(14),dp(11),dp(12),dp(12));
        add(parent,cell,0,-1,right?10:0,0);
        LinearLayout top=stack(false);add(cell,top,-1,-2,0,0);
        add(top,new HomeGlyph(this,icon,GOLD),24,24,0,0);
        add(top,new Space(this),0,1,0,0);
        add(top,new HomeGlyph(this,"arrow",SUB),15,15,0,0);
        add(cell,label(title,16,Color.WHITE,true),-1,-2,0,6);
        TextView info=label("",13,GOLD,false);info.setSingleLine(true);info.setEllipsize(TextUtils.TruncateAt.END);
        add(cell,info,-1,-2,0,1);
        interact(cell,click);
        return info;
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        prefs=SettingsPanel.prefs(this);
        host=prefs.getString("connect.host","");
        getWindow().setStatusBarColor(0xff0b0b10);getWindow().setNavigationBarColor(0xff0b0b10);
        FrameLayout canvas=new FrameLayout(this);
        canvas.setBackgroundColor(0xff0b0b10);
        ImageView mountains=new ImageView(this);
        mountains.setImageResource(R.drawable.hghbackdrop);
        mountains.setScaleType(ImageView.ScaleType.CENTER_CROP);canvas.addView(mountains);
        View shade=new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xda041631,0xce04376a,0xec041328}));canvas.addView(shade);
        ScrollView scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        int content=Math.min(getResources().getDisplayMetrics().widthPixels,dp(590));
        canvas.addView(scroll,new FrameLayout.LayoutParams(content,-1,Gravity.CENTER_HORIZONTAL));
        Play.safeArea(scroll);
        setContentView(canvas);
        LinearLayout page=stack(true);
        page.setPadding(dp(14),dp(20),dp(14),dp(80));
        scroll.addView(page);

        LinearLayout header=stack(false);
        add(page,header,-1,-2,0,0);
        ImageView mark=new ImageView(this);
        mark.setImageResource(R.drawable.hghmark);
        GradientDrawable box=new GradientDrawable();box.setCornerRadius(dp(14));box.setColor(Color.BLACK);
        mark.setBackground(box);mark.setClipToOutline(true);
        add(header,mark,50,50,0,0);
        LinearLayout brand=stack(true);
        add(header,brand,0,-2,11,0);
        TextView title=label("HGH Translator",25,Color.WHITE,true);
        title.setAutoSizeTextTypeUniformWithConfiguration(15,25,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        title.setSingleLine(true);title.setShadowLayer(dp(5),0,1,Color.BLACK);
        add(brand,title,-1,34,0,0);
        TextView tag=label("Tiếng Việt trong từng màn chơi",15,0xffffdfad,false);
        tag.setShadowLayer(dp(4),0,1,Color.BLACK);
        add(brand,tag,-1,-2,0,0);
        FrameLayout gear=new FrameLayout(this);gear.setContentDescription("Cài đặt");gear.setBackground(panel(false,16));
        gear.addView(new HomeGlyph(this,"settings",GOLD),new FrameLayout.LayoutParams(dp(25),dp(25),Gravity.CENTER));
        interact(gear,v->SettingsPanel.show(this,"settings"));add(header,gear,46,46,6,0);

        hero(page);
        LinearLayout console=stack(true);console.setBackground(panel(false,24));
        console.setPadding(dp(9),dp(9),dp(9),dp(9));
        add(page,console,-1,-2,0,18);
        LinearLayout tabs=stack(false);
        translate=label("Dịch",15,Color.WHITE,true);narrate=label("Thuyết minh",15,Color.WHITE,true);
        translate.setGravity(Gravity.CENTER);narrate.setGravity(Gravity.CENTER);
        add(tabs,translate,0,43,0,0);add(tabs,narrate,0,43,4,0);
        interact(translate,v->mode(false));interact(narrate,v->mode(true));
        add(console,tabs,-1,-2,0,0);
        LinearLayout connection=stack(false);connection.setPadding(dp(8),0,dp(6),0);
        current=label("",13,SUB,false);current.setMaxLines(2);
        add(connection,current,0,-2,0,0);
        LinearLayout scan=stack(false);
        add(scan,new HomeGlyph(this,"scan",GOLD),21,21,0,0);
        add(scan,label("Dò máy",14,GOLD,true),-2,-2,6,0);
        interact(scan,v->discoverDialog());
        add(connection,scan,-2,44,4,0);
        add(console,connection,-1,-2,0,0);
        LinearLayout play=card("gamepad","Ghép và chơi PS4 / PS5",null,true,v->startActivity(new Intent(this,ConnectDashboard.class)));
        if(android.os.Build.VERSION.SDK_INT>=28){
            play.setOutlineSpotShadowColor(0xffeb9e31);
            play.setOutlineAmbientShadowColor(0xffffca64);
        }
        play.setElevation(dp(6));add(console,play,-1,-2,0,0);
        add(console,card("xbox","Xbox One / Series X|S",null,false,
                v->startActivity(new Intent(this,Xbox.class))),-1,-2,0,7);

        add(page,card("tv","Phụ đề trên TV","Samsung · LG · Android TV · Trình duyệt",false,
                v->SettingsPanel.show(this,"tv")),-1,-2,0,12);
        add(page,card("video","Dịch video trên web","YouTube hoặc trang khác: dịch phụ đề, thuyết minh, OCR",false,
                v->startActivity(new Intent(this,WebVideo.class))),-1,-2,0,9);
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
        startActivity(new Intent(this,Play.class).putExtra("host",host).putExtra("catalog",catalog));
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
        LinearLayout item=stack(true);item.setGravity(Gravity.CENTER);
        HomeGlyph glyph=new HomeGlyph(this,icon,Color.WHITE);
        FrameLayout bubble=new FrameLayout(this);bubble.setBackground(panel(false,26));
        bubble.addView(glyph,new FrameLayout.LayoutParams(dp(27),dp(27),Gravity.CENTER));
        add(item,bubble,52,52,0,0);
        TextView caption=label(title,14,Color.WHITE,true);caption.setGravity(Gravity.CENTER);
        add(item,caption,-1,-2,0,6);add(row,item,0,-2,0,0);
        interact(item,v->click.run());
    }
    private void hero(LinearLayout page){
        LinearLayout profile=stack(true);profile.setBackground(panel(false,22));
        profile.setPadding(dp(18),dp(12),dp(18),dp(12));add(page,profile,-1,-2,0,16);
        LinearLayout top=stack(false);add(profile,top,-1,-2,0,0);
        nickname=label("",20,Color.WHITE,true);add(top,nickname,0,-2,0,0);
        TextView edit=label("Sửa tên",15,GOLD,true);edit.setGravity(Gravity.CENTER);
        add(top,edit,76,48,0,0);
        interact(edit,v->{
            EditText input=new EditText(this);input.setSingleLine();input.setText(prefs.getString("nickname",""));
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(26)});
            new AlertDialog.Builder(this).setTitle("Tên người chơi").setView(input)
                .setNegativeButton("Hủy",null).setPositiveButton("Lưu",(d,w)->
                prefs.edit().putString("nickname",input.getText().toString().trim()).apply()).show();
        });
        setup=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        setup.setMax(2);setup.setProgressTintList(ColorStateList.valueOf(0xff55deff));
        add(profile,setup,-1,9,0,2);
        remaining=label("",16,GOLD,true);remaining.setGravity(Gravity.CENTER);
        add(page,remaining,-1,54,0,4);interact(remaining,v->before());
        FrameLayout sky=new FrameLayout(this);add(page,sky,-1,-2,0,0);
        GradientDrawable orbit=new GradientDrawable();orbit.setShape(GradientDrawable.OVAL);
        orbit.setStroke(dp(1),0xaa6ceaff);
        View ring=new View(this);ring.setBackground(orbit);
        sky.addView(ring,new FrameLayout.LayoutParams(-1,dp(86),Gravity.CENTER));
        LinearLayout row=stack(false);sky.addView(row,-1,-2);
        shortcut(row,"tv","Phụ đề TV",()->SettingsPanel.show(this,"tv"));
        ImageView pad=new ImageView(this);pad.setImageResource(R.drawable.pocket);
        pad.setAdjustViewBounds(true);pad.setContentDescription("Bắt đầu dịch");
        row.addView(pad,new LinearLayout.LayoutParams(0,-2,1.85f));interact(pad,v->before());
        shortcut(row,"video","Dịch video",()->startActivity(new Intent(this,WebVideo.class)));
        TextView start=label("Bắt đầu dịch",29,Color.WHITE,true);start.setGravity(Gravity.CENTER);
        add(page,start,-1,-2,0,6);interact(start,v->before());
        TextView hint=label("Dịch và thuyết minh tiếng Việt",15,0xff98e6ff,false);
        hint.setGravity(Gravity.CENTER);add(page,hint,-1,-2,0,3);
    }
    private String method(){
        boolean ai=prefs.getBoolean("openAI",false);
        if(!ai&&!prefs.getBoolean("gemini",false))return "Dịch trên máy";
        boolean key=(ai?GeminiKeys.openAI(this):GeminiKeys.get(this)).has();
        return (ai?"OpenAI":"Gemini")+(!key?" · Chưa có khóa":
            prefs.getString(ai?"openAIModel":"geminiModel","").isEmpty()?" · Chưa chọn model":" · Có khóa");
    }
    private void before(){
        android.app.Dialog sheet=new android.app.Dialog(this);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll=new ScrollView(this);LinearLayout body=stack(true);scroll.addView(body);
        body.setBackground(panel(false,28));body.setPadding(dp(16),dp(4),dp(16),dp(26));
        TextView handle=label("━━",16,SUB,true);handle.setGravity(Gravity.CENTER);add(body,handle,-1,24,0,0);
        LinearLayout top=stack(false);add(body,top,-1,-2,0,4);
        add(top,label("Trước khi chơi",26,Color.WHITE,true),0,-2,0,0);
        TextView close=label("×",26,Color.WHITE,false);close.setContentDescription("Đóng");
        close.setGravity(Gravity.CENTER);close.setBackground(panel(false,24));add(top,close,48,48,0,0);
        interact(close,v->sheet.dismiss());add(body,label(remaining.getText().toString(),15,GOLD,true),-1,-2,0,10);
        Runnable connect=()->startActivity(new Intent(this,ConnectDashboard.class));
        String[][] rows={{"Máy chơi game",machines()==0?"Chưa ghép nối":"Đã ghép "+machines()+" máy","Ghép nối"},
            {"Game",selectedGame()?prefs.getString("gameTitle","Mặc định"):"Chưa chọn game","Chọn"},
            {"Cách dịch",method(),"Sửa"},{"Phụ đề trên TV",TvSender.paired()?"Đã ghép TV":"TV tùy chọn","Nối"}};
        Runnable[] links={connect,()->openPlay(true),()->SettingsPanel.show(this,"engine"),()->SettingsPanel.show(this,"tv")};
        for(int i=0;i<rows.length;i++){
            String[] r=rows[i];Runnable link=links[i];
            LinearLayout line=stack(false);line.setPadding(dp(10),dp(12),dp(8),dp(12));
            line.setBackground(panel(false,16));add(body,line,-1,-2,0,10);
            LinearLayout words=stack(true);add(line,words,0,-2,0,0);
            add(words,label(r[0],13,0xff97daff,true),-1,-2,0,0);
            add(words,label(r[1],16,Color.WHITE,true),-1,-2,0,4);
            TextView action=label(r[2],14,INK,true);action.setBackground(panel(true,24));action.setGravity(Gravity.CENTER);
            add(line,action,94,48,4,0);interact(line,v->{sheet.dismiss();link.run();});
        }
        TextView go=label("Vẫn vào chơi",18,INK,true);go.setGravity(Gravity.CENTER);go.setBackground(panel(true,28));
        add(body,go,-1,56,0,16);interact(go,v->{sheet.dismiss();connect.run();});
        sheet.setContentView(scroll);Window w=sheet.getWindow();w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setGravity(Gravity.BOTTOM);sheet.show();w.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels,dp(590)),-2);
    }
    private void refresh(){
        String name=prefs.getString("nickname","");
        nickname.setText(name.isEmpty()?"Đặt tên của bạn":name);
        int done=(machines()>0?1:0)+(selectedGame()?1:0);
        setup.setProgress(done);
        remaining.setText(done==2?"Xem thiết lập trước khi chơi  ›":"Còn "+(2-done)+" bước trước khi chơi  ›");
        boolean narration=prefs.getBoolean("narration",false);
        narrate.setSelected(narration);translate.setSelected(!narration);
        narrate.setBackground(narration?panel(true,20):null);
        translate.setBackground(narration?null:panel(true,20));
        narrate.setTextColor(narration?INK:SUB);translate.setTextColor(narration?SUB:INK);
        int count=getSharedPreferences("ps",0).getAll().size();
        current.setText(!host.isEmpty()?host:count==0?"Chưa ghép PlayStation":"Đã ghép "+count+" máy");
        engine.setText(narration?"Đọc tiếng Việt":prefs.getBoolean("openAI",false)?"OpenAI · PS":prefs.getBoolean("gemini",false)?"Google Gemini":"Dịch trên máy");
        voice.setText(String.format(Locale.US,"%s · %.1f×",narration||prefs.getBoolean("voice",false)?"Đã bật":"Tắt",prefs.getFloat("speed",1f)));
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
        scan.setOnClickListener(v->{
            String addr=ip.getText().toString().trim();
            matches.removeAllViews();
            if(!addr.isEmpty()&&!valid(addr)){result.setText("IPv4 không hợp lệ");return;}
            scan.setEnabled(false);result.setText("Đang dò…");
            new Thread(()->{
                String msg=discover(addr);
                runOnUiThread(()->{
                    if(isDestroyed()||!dialog.isShowing())return;
                    scan.setEnabled(true);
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
        scan.performClick();
    }
    private static boolean valid(String addr){
        return !addr.contains(":")&&android.util.Patterns.IP_ADDRESS.matcher(addr).matches();
    }
 static String discover(String addr){
  Set<String> found=new LinkedHashSet<>();
  try(DatagramSocket socket=new DatagramSocket()){
   socket.setBroadcast(true);
   InetAddress target=InetAddress.getByName(addr.isEmpty()?"255.255.255.255":addr);
   for(boolean ps5:new boolean[]{false,true}){
    byte[] data=search(ps5).getBytes(StandardCharsets.US_ASCII);
    socket.send(new DatagramPacket(data,data.length,target,port(ps5)));
   }
   long end=android.os.SystemClock.elapsedRealtime()+2200;
   socket.setSoTimeout(250);
   while(android.os.SystemClock.elapsedRealtime()<end){
    DatagramPacket p=new DatagramPacket(new byte[2048],2048);
    try{socket.receive(p);}catch(SocketTimeoutException ex){continue;}
    int k=status(new String(p.getData(),0,p.getLength(),StandardCharsets.US_ASCII));
    if(k!=0)found.add(p.getAddress().getHostAddress()+(k==620?" · Đang nghỉ":" · Đang bật"));
   }
  }catch(Exception e){return "Lỗi mạng · "+e.getMessage();}
  return found.isEmpty()?"Không tìm thấy máy. Thử nhập IPv4.":String.join("\n",found);
 }
 public boolean onKeyDown(int key,KeyEvent event){
  if(KeyEvent.isGamepadButton(key)){
   Toast.makeText(this,"Tay cầm · "+KeyEvent.keyCodeToString(key),Toast.LENGTH_SHORT).show();return true;
  }
  return super.onKeyDown(key,event);
 }
}
