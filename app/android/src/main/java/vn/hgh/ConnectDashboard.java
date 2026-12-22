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
 private static final int GOLD=0xffffcc7b, WHITE=0xfffaf7f2, MUTED=0xffbdb8b1;
 private LinearLayout page;
 private String host="";
 private boolean xbox=false;
 private SharedPreferences pref;
 private AlertDialog activeDialog;
 private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 private GradientDrawable bg(int color,int radius){
  GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));
  d.setStroke(dp(1),0x665e4d39);return d;
 }
 private TextView text(String s,int size,int color,boolean bold){
  TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);
  if(bold)v.setTypeface(null,1);return v;
 }
 private LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(1);return v;}
 private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(0);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
 private void add(LinearLayout parent,View v,int top){
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(top);parent.addView(v,p);
 }
 private TextView action(String label,Runnable click){
  TextView v=text(label,17,WHITE,true);v.setGravity(Gravity.CENTER_VERTICAL);
  v.setPadding(dp(18),dp(15),dp(18),dp(15));v.setMinHeight(dp(64));v.setBackground(bg(0xf52a292b,20));
  v.setOnClickListener(w->click.run());return v;
 }
 private TextView goldButton(String label,Runnable click){
  TextView v=text(label,18,0xff241808,true);v.setGravity(Gravity.CENTER);
  v.setMinHeight(dp(60));v.setBackground(bg(GOLD,30));v.setOnClickListener(w->click.run());return v;
 }
 private LinearLayout section(String title){
  LinearLayout box=column();box.setPadding(dp(17),dp(15),dp(17),dp(17));box.setBackground(bg(0xff292829,24));
  add(box,text(title,21,WHITE,true),0);return box;
 }
 private void choose(LinearLayout box,String name,String description,String value){
  String selected=pref.getString("connect.location","home");
  TextView v=text((selected.equals(value)?"◉  ":"○  ")+name+"\n      "+description,16,
    selected.equals(value)?GOLD:WHITE,false);
  v.setPadding(dp(4),dp(12),dp(4),dp(12));
  v.setOnClickListener(w->{
   if(value.equals(pref.getString("connect.location","home")))return;
   pref.edit().putString("connect.location",value).apply();
   showPlaySheet();
  });
  add(box,v,4);
 }
 private void option(LinearLayout box,String label,String key,String[] values){
  LinearLayout line=row();TextView title=text(label,16,WHITE,false);
  line.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  Spinner spinner=new Spinner(this);spinner.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,values));
  spinner.setSelection(Math.min(values.length-1,Math.max(0,pref.getInt(key,0))));
  spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
   public void onItemSelected(android.widget.AdapterView<?> p,View v,int index,long id){pref.edit().putInt(key,index).apply();}
   public void onNothingSelected(android.widget.AdapterView<?> p){}
  });
  line.addView(spinner,new LinearLayout.LayoutParams(dp(145),dp(55)));add(box,line,5);
 }
 private void startPlay(){
  Intent i=new Intent(this,Play.class).putExtra("host",host);
  i.putExtra("connectDashboard",true);
  startActivity(i);
 }
 private void showMachines(){
  LinearLayout box=column();box.setPadding(dp(18),dp(18),dp(18),dp(18));
  add(box,text("Máy và người chơi",25,WHITE,true),0);
  LinearLayout machines=section("Máy");
  EditText address=new EditText(this);address.setSingleLine();address.setHint("IPv4 của PlayStation");
  address.setText(host);address.setInputType(InputType.TYPE_CLASS_PHONE);add(machines,address,12);
  add(machines,action("Lưu địa chỉ máy",()->{
   String ip=address.getText().toString().trim();
   if(!ip.isEmpty()&&(!android.util.Patterns.IP_ADDRESS.matcher(ip).matches()||ip.contains(":"))){
    Toast.makeText(this,"Địa chỉ IPv4 không hợp lệ",Toast.LENGTH_SHORT).show();return;
   }
   host=ip;pref.edit().putString("connect.host",host).apply();
   if(activeDialog!=null)activeDialog.dismiss();render();
  }),8);
  add(machines,action("Dò PlayStation trong Wi-Fi",()->{
   String ip=address.getText().toString().trim();
   if(!ip.isEmpty()&&!android.util.Patterns.IP_ADDRESS.matcher(ip).matches()){
    Toast.makeText(this,"Địa chỉ IPv4 không hợp lệ",Toast.LENGTH_SHORT).show();return;
   }
   TextView status=text("Đang dò máy…",14,GOLD,false);add(machines,status,5);
   status.setText("Dùng màn hình Remote Play để dò máy và ghép PSN.");
   startActivity(new Intent(this,Play.class).putExtra("host",ip));
  }),8);
  add(machines,text("PS4/PS5 không cho cài app tùy ý trực tiếp trên máy. HGH sử dụng Remote Play.",13,MUTED,false),12);
  add(box,machines,15);
  LinearLayout players=section("Người chơi đã ghép nối");
  option(players,"Khi dịch","connect.player",new String[]{"Người chơi 1","Người chơi 2"});
  option(players,"Khi chơi","connect.player",new String[]{"Người chơi 1","Người chơi 2"});
  add(box,players,12);
  showDialog(box);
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
  add(content,text("Chơi trên điện thoại",25,WHITE,true),0);
  LinearLayout location=section("⌂  Bạn chơi ở đâu?");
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
  add(content,location,16);
  TextView advanced=action("⚙  Hình và tay cầm     ▾",()->showAdvanced());
  add(content,advanced,14);
  add(content,goldButton("🎮  Chơi",()->{
   if(activeDialog!=null)activeDialog.dismiss();
   startPlay();
  }),18);
  showDialog(content);
 }
 private void showAdvanced(){
  LinearLayout content=column();content.setPadding(dp(18),dp(18),dp(18),dp(18));
  add(content,text("Hình và tay cầm",25,WHITE,true),0);
  LinearLayout picture=section("Hình");
  option(picture,"Độ phân giải","connect.quality",new String[]{"Tự động","540p","720p","1080p"});
  option(picture,"Tốc độ mạng","connect.fps",new String[]{"Tự động","30 FPS","60 FPS"});
  option(picture,"Độ sáng","connect.brightness",new String[]{"Gốc","Tối","Sáng"});
  option(picture,"Làm nét hình","connect.sharpen",new String[]{"Tắt","Bật"});
  option(picture,"Giải mã phần cứng","connect.hardware",new String[]{"Bật","Tắt"});
  add(picture,text("Tùy chọn chưa được bộ giải mã hỗ trợ sẽ chỉ lưu cấu hình.",13,MUTED,false),8);
  add(content,picture,12);
  LinearLayout pad=section("Tay cầm");
  option(pad,"Độ rung","connect.rumble",new String[]{"Tắt","Thường","Mạnh"});
  add(pad,action("Gán phím trong màn hình chơi",()->{
   if(activeDialog!=null)activeDialog.dismiss();
   startPlay();
   Toast.makeText(this,"Mở mục Tay cầm · Đổi nút và vùng chết trước khi bắt đầu chơi",Toast.LENGTH_LONG).show();
  }),8);
  option(pad,"Cỡ nút ảo","connect.buttonSize",new String[]{"Nhỏ","Vừa","Lớn"});
  TextView opacity=text("Độ rõ nút ảo",16,WHITE,false);add(pad,opacity,8);
  SeekBar bar=new SeekBar(this);bar.setMax(100);bar.setProgress(pref.getInt("connect.opacity",55));
  bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar b,int v,boolean user){if(user)pref.edit().putInt("connect.opacity",v).apply();}
   public void onStartTrackingTouch(SeekBar b){}
   public void onStopTrackingTouch(SeekBar b){}
  });add(pad,bar,4);add(content,pad,12);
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
 private void scan(){
  if(scanning)return;
  scanning=true;results="";render();
  new Thread(()->{
   String found=Main.discover("");
   runOnUiThread(()->{
    if(isFinishing()||isDestroyed())return;
    scanning=false;results=found;render();
   });
  },"PS discovery").start();
 }
 private void translate(){
  if(xbox){startActivity(new Intent(this,Xbox.class));return;}
  if(host.isEmpty()){showMachines();return;}
  startActivity(new Intent(this,Play.class).putExtra("host",host)
    .putExtra("connectDashboard",true).putExtra("translate",true));
 }
 private void render(){
  page.removeAllViews();
  LinearLayout header=row();TextView back=text("❮",27,WHITE,true);back.setPadding(dp(10),dp(8),dp(18),dp(8));
  back.setOnClickListener(v->finish());header.addView(back);
  TextView title=text("Kết nối",22,WHITE,true);title.setGravity(Gravity.CENTER);
  header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  TextView spacer=text(" ",24,WHITE,false);header.addView(spacer,new LinearLayout.LayoutParams(dp(45),-2));
  add(page,header,0);
  ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.hghmark);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
  LinearLayout.LayoutParams image=new LinearLayout.LayoutParams(dp(140),dp(140));image.gravity=Gravity.CENTER_HORIZONTAL;image.topMargin=dp(38);page.addView(logo,image);
  LinearLayout tabs=row();
  TextView ps=text("PS",20,xbox?WHITE:0xff1c1309,true),xb=text("Xbox",20,xbox?0xff1c1309:WHITE,true);
  ps.setGravity(Gravity.CENTER);xb.setGravity(Gravity.CENTER);
  ps.setBackground(bg(xbox?0xff303034:GOLD,24));xb.setBackground(bg(xbox?GOLD:0xff303034,24));
  tabs.addView(ps,new LinearLayout.LayoutParams(0,dp(52),1));tabs.addView(xb,new LinearLayout.LayoutParams(0,dp(52),1));
  ps.setOnClickListener(v->{xbox=false;render();});xb.setOnClickListener(v->{xbox=true;render();});
  add(page,tabs,18);
  if(!xbox){
   add(page,action(scanning?"Đang tìm PlayStation…":"Dò lại trên Wi-Fi",this::scan),14);
   if(!results.isEmpty())for(String result:results.split("\n")){
    String ip=result.split(" ")[0];
    if(android.util.Patterns.IP_ADDRESS.matcher(ip).matches()){
     add(page,action(result,()->{
      host=ip;pref.edit().putString("connect.host",ip).apply();render();
     }),6);
    }else add(page,text(result,15,MUTED,false),8);
   }
  }
  add(page,action(xbox?"🎮  Xbox · Kết nối":"🎮  "+(host.isEmpty()?"PS4/PS5 · Chưa kết nối":"PlayStation · "+host),()->{
   if(xbox)startActivity(new Intent(this,Xbox.class));else showMachines();
  }),10);
  add(page,action("🎮  Hồ sơ game\n       "+pref.getString("gameTitle","Chọn trong kho game"),()->{
   startActivity(new Intent(this,Play.class).putExtra("host",host).putExtra("catalog",true));
  }),10);
  LinearLayout buttons=row();
  TextView captions=goldButton("▤  Dịch khi chơi TV",this::translate);
  TextView tv=action("▣ TV",()->SettingsPanel.show(this,"tv"));
  buttons.addView(captions,new LinearLayout.LayoutParams(0,dp(65),1));
  LinearLayout.LayoutParams small=new LinearLayout.LayoutParams(dp(94),dp(65));small.leftMargin=dp(9);buttons.addView(tv,small);
  add(page,buttons,12);
  add(page,action("⚙  Thiết lập chơi và thử H.264",this::startPlay),10);
  add(page,action("🎮  Chơi trên điện thoại",()->{
   if(xbox)startActivity(new Intent(this,Xbox.class));else showPlaySheet();
  }),12);
 }
 @Override public void onCreate(Bundle state){
  super.onCreate(state);pref=SettingsPanel.prefs(this);host=pref.getString("connect.host","");
  getWindow().setStatusBarColor(0xff08080a);getWindow().setNavigationBarColor(0xff08080a);
  FrameLayout root=new FrameLayout(this);
  ImageView background=new ImageView(this);background.setImageResource(R.drawable.hghbackdrop);
  background.setScaleType(ImageView.ScaleType.CENTER_CROP);root.addView(background,new FrameLayout.LayoutParams(-1,-1));
  View shade=new View(this);shade.setBackgroundColor(0xb9000000);root.addView(shade,new FrameLayout.LayoutParams(-1,-1));
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll);
  page=column();page.setPadding(dp(17),dp(28),dp(17),dp(30));scroll.addView(page);setContentView(root);scan();
 }
 @Override protected void onResume(){super.onResume();if(page!=null)render();}
}
