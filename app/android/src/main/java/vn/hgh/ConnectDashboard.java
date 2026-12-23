package vn.hgh;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class ConnectDashboard extends Activity {
 private static final int BG=0xff09090c, SURFACE=0xe6141419, BORDER=0x26ffffff, BORDER_GOLD=0x59d9b675,
   GOLD=0xffd9b675, INK=0xff16120b, WHITE=0xfff4f2ed, MUTED=0xff9b9a9f;
 private LinearLayout page;
 private String host="";
 private boolean xbox=false;
 private SharedPreferences pref;
 private AlertDialog activeDialog;
 private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 private GradientDrawable bg(int color,int radius,int stroke){
  GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));
  d.setStroke(Math.max(1,dp(.75f)),stroke);return d;
 }
 private TextView text(String s,int size,int color,boolean bold){
  TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);
  if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;
 }
 private LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
 private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
 private void add(LinearLayout parent,View v,int top){
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(top);parent.addView(v,p);
 }
 private TextView action(String label,Runnable click){
  TextView v=text(label,15,WHITE,true);v.setGravity(Gravity.CENTER_VERTICAL);
  v.setPadding(dp(16),dp(14),dp(16),dp(14));v.setMinHeight(dp(54));v.setBackground(bg(SURFACE,14,BORDER));
  v.setOnClickListener(w->click.run());return v;
 }
 private TextView goldButton(String label,Runnable click){
  TextView v=text(label,15,INK,true);v.setGravity(Gravity.CENTER);
  v.setMinHeight(dp(50));v.setBackground(bg(GOLD,12,0x66f5e2ba));v.setOnClickListener(w->click.run());return v;
 }
 private LinearLayout section(String title){
  LinearLayout box=column();box.setPadding(dp(16),dp(15),dp(16),dp(16));box.setBackground(bg(SURFACE,16,BORDER));
  add(box,text(title,16,WHITE,true),0);return box;
 }
 private void choose(LinearLayout box,String name,String description,String value){
  String selected=pref.getString("connect.location","home");
  boolean isSel=selected.equals(value);
  TextView v=text((isSel?"●  ":"○  ")+name+"\n      "+description,14,
    isSel?GOLD:WHITE,false);
  v.setPadding(dp(4),dp(11),dp(4),dp(11));
  v.setOnClickListener(w->{
   if(value.equals(pref.getString("connect.location","home")))return;
   pref.edit().putString("connect.location",value).apply();
   showPlaySheet();
  });
  add(box,v,4);
 }
 private void option(LinearLayout box,String label,String key,String[] values){
  LinearLayout line=row();TextView title=text(label,14,WHITE,false);
  line.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  Spinner spinner=new Spinner(this);spinner.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,values));
  spinner.setSelection(Math.min(values.length-1,Math.max(0,pref.getInt(key,0))));
  spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
   public void onItemSelected(android.widget.AdapterView<?> p,View v,int index,long id){pref.edit().putInt(key,index).apply();}
   public void onNothingSelected(android.widget.AdapterView<?> p){}
  });
  line.addView(spinner,new LinearLayout.LayoutParams(dp(145),dp(48)));add(box,line,5);
 }
 private void startPlay(){
  Intent i=new Intent(this,Play.class).putExtra("host",host);
  i.putExtra("connectDashboard",true);
  startActivity(i);
 }
 private void showMachines(){
  startActivity(new Intent(this,Play.class).putExtra("host",host).putExtra("pairWizard",true));
 }
 private void showDialog(View content){
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.addView(content);
  if(activeDialog!=null){activeDialog.dismiss();activeDialog=null;}
  AlertDialog dialog=new AlertDialog.Builder(this,android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
    .setView(scroll).setPositiveButton("Đóng",(d,w)->render()).create();
  activeDialog=dialog;
  dialog.setOnDismissListener(d->{if(activeDialog==dialog)activeDialog=null;});
  dialog.show();
  Window window=dialog.getWindow();if(window!=null)window.setLayout(-1,-2);
 }
 private void showPlaySheet(){
  LinearLayout content=column();content.setPadding(dp(18),dp(20),dp(18),dp(22));
  add(content,text("Chơi trên điện thoại",20,WHITE,true),0);
  LinearLayout location=section("Bạn chơi ở đâu?");
  choose(location,"Trong nhà","Cùng Wi-Fi với máy chơi game","home");
  choose(location,"Ở xa, tự động","Dùng các địa chỉ từ xa đã cấu hình","auto");
  choose(location,"Ở xa, tự nhập địa chỉ","IP / tên miền hoặc VPN riêng","manual");
  if(!pref.getString("connect.location","home").equals("home")){
   EditText wan=new EditText(this);wan.setHint("WAN / DDNS");wan.setSingleLine();
   wan.setText(pref.getString("connect.wan",""));add(location,wan,8);
   EditText vpn=new EditText(this);vpn.setHint("VPN riêng");vpn.setSingleLine();
   vpn.setText(pref.getString("connect.vpn",""));add(location,vpn,8);
   wan.addTextChangedListener(new SimpleWatcher(s->pref.edit().putString("connect.wan",s).apply()));
   vpn.addTextChangedListener(new SimpleWatcher(s->pref.edit().putString("connect.vpn",s).apply()));
  }
  add(content,location,14);
  TextView advanced=action("Hình và tay cầm  ›",()->showAdvanced());
  add(content,advanced,12);
  add(content,goldButton("Chơi",()->{
   if(activeDialog!=null)activeDialog.dismiss();
   SharedPreferences ps=getSharedPreferences("ps",0);
   boolean paired=!host.isEmpty()&&(ps.contains("PS4:"+host)||ps.contains("PS5:"+host));
   if(!paired){
    Toast.makeText(this,"Hãy ghép nối PlayStation trước khi chơi",Toast.LENGTH_SHORT).show();
    showMachines();
    return;
   }
   startActivity(new Intent(this,Play.class).putExtra("host",host).putExtra("connectDashboard",true).putExtra("autoStart",true));
  }),16);
  showDialog(content);
 }
 private void showAdvanced(){
  LinearLayout content=column();content.setPadding(dp(18),dp(18),dp(18),dp(18));
  add(content,text("Hình và tay cầm",20,WHITE,true),0);
  LinearLayout picture=section("Hình");
  option(picture,"Độ phân giải","connect.quality",new String[]{"Mặc định · 720p","540p","720p","1080p"});
  option(picture,"Tốc độ hình","connect.fps",new String[]{"Mặc định · 30 FPS","30 FPS","60 FPS"});
  add(content,picture,12);
  LinearLayout pad=section("Tay cầm");
  add(pad,action("Gán phím trong màn hình chơi",()->{
   if(activeDialog!=null)activeDialog.dismiss();
   startPlay();
   Toast.makeText(this,"Mở mục Tay cầm · Đổi nút và vùng chết trước khi bắt đầu chơi",Toast.LENGTH_LONG).show();
  }),8);
  add(content,pad,12);
  showDialog(content);
 }
 private static final class SimpleWatcher implements android.text.TextWatcher{
  final java.util.function.Consumer<String> change;
  SimpleWatcher(java.util.function.Consumer<String> f){change=f;}
  public void beforeTextChanged(CharSequence s,int start,int count,int after){}
  public void onTextChanged(CharSequence s,int start,int before,int count){change.accept(s.toString());}
  public void afterTextChanged(android.text.Editable e){}
 }
 private boolean scanning;
 private String results="";
 private void scan(){scan("");}
 private void scan(String target){
  if(scanning)return;
  scanning=true;results="";render();
  new Thread(()->{
   String found=Main.discover(getApplicationContext(),target);
   runOnUiThread(()->{
    if(isFinishing()||isDestroyed())return;
    scanning=false;results=found;render();
   });
  },"PS discovery").start();
 }
 private void translate(){
  if(xbox){startActivity(new Intent(this,Xbox.class));return;}
  startActivity(new Intent(this,Play.class).putExtra("host",host)
    .putExtra("connectDashboard",true).putExtra("translate",true));
 }
 private void render(){
  page.removeAllViews();
  LinearLayout header=row();TextView back=text("‹",28,WHITE,false);back.setPadding(dp(8),dp(4),dp(16),dp(4));
  back.setOnClickListener(v->finish());header.addView(back);
  TextView title=text("Kết nối",18,WHITE,true);title.setGravity(Gravity.CENTER);
  header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  TextView spacer=text(" ",18,WHITE,false);header.addView(spacer,new LinearLayout.LayoutParams(dp(40),-2));
  add(page,header,0);
  ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.hghmark);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
  GradientDrawable logoBg=new GradientDrawable();logoBg.setCornerRadius(dp(18));logoBg.setColor(0xff000000);
  logoBg.setStroke(Math.max(1,dp(.75f)),BORDER_GOLD);logo.setBackground(logoBg);logo.setClipToOutline(true);
  LinearLayout.LayoutParams image=new LinearLayout.LayoutParams(dp(72),dp(72));image.gravity=Gravity.CENTER_HORIZONTAL;image.topMargin=dp(24);page.addView(logo,image);
  LinearLayout tabs=row();
  tabs.setBackground(bg(0xff0d0d11,11,BORDER));tabs.setPadding(dp(3),dp(3),dp(3),dp(3));
  TextView ps=text("PS4 / PS5",14,xbox?MUTED:INK,true),xb=text("Xbox",14,xbox?INK:MUTED,true);
  ps.setGravity(Gravity.CENTER);xb.setGravity(Gravity.CENTER);
  ps.setBackground(xbox?null:bg(GOLD,8,0x66f5e2ba));xb.setBackground(xbox?bg(GOLD,8,0x66f5e2ba):null);
  tabs.addView(ps,new LinearLayout.LayoutParams(0,dp(40),1));tabs.addView(xb,new LinearLayout.LayoutParams(0,dp(40),1));
  ps.setOnClickListener(v->{xbox=false;render();});xb.setOnClickListener(v->{xbox=true;render();});
  add(page,tabs,22);
  if(!xbox){
   add(page,action(scanning?"Đang tìm PlayStation…":"Dò lại trên Wi-Fi",this::scan),14);
   if(!results.isEmpty())for(String result:results.split("\n")){
    String ip=result.split(" ")[0];
    if(!ip.contains(":")&&android.util.Patterns.IP_ADDRESS.matcher(ip).matches()){
     add(page,action(result,()->{
      host=ip;pref.edit().putString("connect.host",ip).apply();render();
     }),6);
    }else add(page,text(result,13,MUTED,false),8);
   }
  }
  add(page,action(xbox?"Xbox · Kết nối":"Ghép nối máy  ›\n"+(host.isEmpty()?"PS4 / PS5 · Chưa kết nối":"PlayStation · "+host),()->{
   if(xbox)startActivity(new Intent(this,Xbox.class));else showMachines();
  }),10);
  if(!xbox)add(page,action("Game đang chơi  ›\n"+pref.getString("gameTitle","Chọn trong kho game"),()->{
   startActivity(new Intent(this,Play.class).putExtra("host",host).putExtra("catalog",true));
  }),10);
  LinearLayout buttons=row();
  TextView captions=goldButton("Dịch khi chơi TV\nPhụ đề trên điện thoại",this::translate);
  TextView tv=action("Kết nối TV",()->SettingsPanel.show(this,"tv"));
  tv.setGravity(Gravity.CENTER);
  tv.setPadding(dp(8),dp(10),dp(8),dp(10));
  captions.setPadding(dp(10),dp(12),dp(10),dp(12));
  buttons.addView(captions,new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout.LayoutParams small=new LinearLayout.LayoutParams(dp(106),-2);small.leftMargin=dp(10);buttons.addView(tv,small);
  add(page,buttons,12);
  add(page,action("Chơi trên điện thoại",()->{
   if(xbox)startActivity(new Intent(this,Xbox.class));else showPlaySheet();
  }),10);
 }
 @Override public void onCreate(Bundle state){
  super.onCreate(state);pref=SettingsPanel.prefs(this);host=pref.getString("connect.host","");
  getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
  FrameLayout root=new FrameLayout(this);
  root.setBackgroundColor(BG);
  ImageView background=new ImageView(this);background.setImageResource(R.drawable.hghbackdrop);
  background.setScaleType(ImageView.ScaleType.CENTER_CROP);background.setAlpha(0.45f);
  root.addView(background,new FrameLayout.LayoutParams(-1,-1));
  View shade=new View(this);shade.setBackgroundColor(0xd809090c);root.addView(shade,new FrameLayout.LayoutParams(-1,-1));
  ScrollView scroll=new ScrollView(this);Play.safeArea(scroll);scroll.setFillViewport(true);root.addView(scroll);
  page=column();page.setPadding(dp(16),dp(20),dp(16),dp(30));scroll.addView(page);setContentView(root);scan();
 }
 @Override protected void onResume(){super.onResume();if(page!=null){host=pref.getString("connect.host",host);render();}}
}
