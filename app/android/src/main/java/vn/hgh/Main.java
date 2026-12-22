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
                :new int[]{0xff332c25,0xff11131a,0xff25201d};
        GradientDrawable fill=new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors);
        float edge=getResources().getDisplayMetrics().density;
        int border=Math.max(1,Math.round(edge*.85f));
        fill.setCornerRadius(dp(radius)-border);
        GradientDrawable outline=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                active?new int[]{0xfffff1bd,0xffffa829,0xffffeaae}:
                    new int[]{0xffffc45c,0xff726047,0xff403a32,0xff675642,0xffffbf63});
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
        if(state!=null)host=state.getString("host","");
        getWindow().setStatusBarColor(0xff0b0b10);getWindow().setNavigationBarColor(0xff0b0b10);
        FrameLayout canvas=new FrameLayout(this);
        canvas.setBackgroundColor(0xff0b0b10);
        ImageView mountains=new ImageView(this);
        mountains.setImageResource(R.drawable.hghbackdrop);
        mountains.setScaleType(ImageView.ScaleType.CENTER_CROP);canvas.addView(mountains);
        View shade=new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x60030208,0x88040307,0x29020105}));canvas.addView(shade);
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
        TextView title=label("HGH Translator",22,Color.WHITE,true);
        title.setAutoSizeTextTypeUniformWithConfiguration(12,23,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        title.setSingleLine(true);title.setShadowLayer(dp(5),0,1,Color.BLACK);
        add(brand,title,-1,30,0,0);
        TextView tag=label("Tiếng Việt trong từng màn chơi",13,0xffffdfad,false);
        tag.setShadowLayer(dp(4),0,1,Color.BLACK);
        add(brand,tag,-1,-2,0,0);
        FrameLayout gear=new FrameLayout(this);gear.setContentDescription("Cài đặt");gear.setBackground(panel(false,16));
        gear.addView(new HomeGlyph(this,"settings",GOLD),new FrameLayout.LayoutParams(dp(25),dp(25),Gravity.CENTER));
        interact(gear,v->SettingsPanel.show(this,"settings"));add(header,gear,46,46,6,0);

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

        add(page,card("tv","Phụ đề trên TV","Ghép màn hình và gửi phụ đề",false,
                v->SettingsPanel.show(this,"tv")),-1,-2,0,12);
        Intent tvLab=new Intent().setClassName(this,"vn.hgh.TvLab");
        if(!getPackageManager().queryIntentActivities(tvLab,0).isEmpty())
            add(page,card("tv","TV Lab · thử nghiệm LAN","Samsung, LG, Android TV",false,
                    v->startActivity(tvLab)),-1,-2,0,9);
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
        tile(games,"profile","Hồ sơ game",false,v->SettingsPanel.show(this,"profiles")).setText("Tuỳ chỉnh");
        tile(games,"scan","Ghép nối",true,v->discoverDialog()).setText("Dò PlayStation");
        add(page,card("image","Dịch phụ đề từ ảnh hoặc văn bản",null,false,
                v->startActivity(new Intent(this,Subtitles.class))),-1,-2,0,10);
    }
    private void openPlay(boolean catalog){
        startActivity(new Intent(this,Play.class).putExtra("host",host).putExtra("catalog",catalog));
    }
    private void mode(boolean narration){
        prefs.edit().putBoolean("narration",narration).apply();
        refresh();
    }
    private void refresh(){
        boolean narration=prefs.getBoolean("narration",false);
        narrate.setSelected(narration);translate.setSelected(!narration);
        narrate.setBackground(narration?panel(true,20):null);
        translate.setBackground(narration?null:panel(true,20));
        narrate.setTextColor(narration?INK:SUB);translate.setTextColor(narration?SUB:INK);
        int count=getSharedPreferences("ps",0).getAll().size();
        current.setText(!host.isEmpty()?host:count==0?"Chưa ghép PlayStation":"Đã ghép "+count+" máy");
        engine.setText(narration?"Đọc tiếng Việt":prefs.getBoolean("gemini",false)?"Google Gemini":"Dịch trên máy");
        voice.setText(String.format(Locale.US,"%s · %.1f×",narration||prefs.getBoolean("voice",false)?"Đã bật":"Tắt",prefs.getFloat("speed",1f)));
        game.setText(prefs.getString("gameTitle","Mặc định"));
        subtitles.setText(prefs.getBoolean("bilingual",false)?"Song ngữ":"Tiếng Việt");
    }
    private final SharedPreferences.OnSharedPreferenceChangeListener observe=(p,k)->refresh();
    @Override protected void onResume(){super.onResume();prefs.registerOnSharedPreferenceChangeListener(observe);refresh();}
    @Override protected void onPause(){prefs.unregisterOnSharedPreferenceChangeListener(observe);super.onPause();}
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("host",host);}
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
    }
    private static boolean valid(String addr){
        return !addr.contains(":")&&android.util.Patterns.IP_ADDRESS.matcher(addr).matches();
    }
 String discover(String addr){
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
