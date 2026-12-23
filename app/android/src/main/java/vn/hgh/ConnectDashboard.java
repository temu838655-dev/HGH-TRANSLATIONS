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
 private static final int BG=0xff08090c,
   GOLD=0xffd9b675, GOLD_LIGHT=0xfff3dfb6, GOLD_DEEP=0xffa98140,
   INK=0xff151008, WHITE=0xfff7f4ee, MUTED=0xffb4b2bc;
 private LinearLayout page;
 private String host="";
 private boolean xbox=false;
 private SharedPreferences pref;
 private AlertDialog activeDialog;
 private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 private RippleDrawable panel(boolean active,boolean lit,int radius){
  float r=dp(radius);
  int rim=Math.max(1,dp(1));
  GradientDrawable outer=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
   active?new int[]{0x99fff6e0,0x44f0d394,0x288a662b,0x55ffe5b0}
    :lit?new int[]{0x55f6dfb1,0x1effffff,0x08000000,0x33d9b675}
    :new int[]{0x33f6dfb1,0x14ffffff,0x06000000,0x24d9b675});
  outer.setCornerRadius(r);
  GradientDrawable body=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
   active?new int[]{GOLD_LIGHT,GOLD,GOLD_DEEP}
    :lit?new int[]{0xe01c1c24,0xd8121218,0xe00b0b10}
    :new int[]{0xdc17171f,0xd4101016,0xdc0b0b10});
  body.setCornerRadius(Math.max(0,r-rim));
  GradientDrawable sheen=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
   active?new int[]{0x48ffffff,0x10ffffff,0x00ffffff}
    :new int[]{0x14ffffff,0x03ffffff,0x00ffffff});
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
 private void elevate(View v,float dpVal,boolean gold){
  v.setElevation(dpVal*getResources().getDisplayMetrics().density);
  if(android.os.Build.VERSION.SDK_INT>=28){
   v.setOutlineSpotShadowColor(gold?0xaaD9B675:0xd9000000);
   v.setOutlineAmbientShadowColor(gold?0x55D9B675:0x99000000);
  }
 }
 private void press(View v){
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
  v.setPadding(dp(16),dp(14),dp(16),dp(14));v.setMinHeight(dp(56));
  v.setBackground(panel(false,false,16));elevate(v,5f,false);press(v);
  v.setOnClickListener(w->click.run());return v;
 }
 private TextView goldButton(String label,Runnable click){
  TextView v=text(label,15,INK,true);v.setGravity(Gravity.CENTER);
  v.setMinHeight(dp(52));v.setBackground(panel(true,false,14));elevate(v,10f,true);press(v);
  v.setOnClickListener(w->click.run());return v;
 }
 private LinearLayout section(String title){
  LinearLayout box=column();box.setPadding(dp(16),dp(15),dp(16),dp(16));
  box.setBackground(panel(false,true,18));elevate(box,7f,false);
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
 private void showPadLayout(){
  String[] layouts={"Mặc định","Gọn hai bên","Ngón cái cao"};
  int cur=Math.max(0,Math.min(layouts.length-1,pref.getInt("connect.padLayout",0)));
  new AlertDialog.Builder(this,android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
   .setTitle("Bố cục nút ảo")
   .setSingleChoiceItems(layouts,cur,(d,i)->{
    pref.edit().putInt("connect.padLayout",i).apply();
    d.dismiss();
    Toast.makeText(this,"Đã chọn bố cục: "+layouts[i],Toast.LENGTH_SHORT).show();
   })
   .setNegativeButton("Đóng",null)
   .show();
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
  LinearLayout content=column();content.setPadding(dp(16),dp(16),dp(16),dp(22));
  LinearLayout head=row();
  TextView title=text("Chơi trên điện thoại",21,WHITE,true);
  head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  TextView close=text("×",22,MUTED,false);close.setGravity(Gravity.CENTER);
  close.setBackground(panel(false,true,18));close.setOnClickListener(v->{if(activeDialog!=null)activeDialog.dismiss();});
  head.addView(close,new LinearLayout.LayoutParams(dp(36),dp(36)));
  add(content,head,0);

  LinearLayout location=section("Bạn chơi ở đâu?");
  choose(location,"Trong nhà","Cùng Wi-Fi với máy chơi game","home");
  choose(location,"Ở xa, tự động","Đăng nhập PSN hoặc dùng đường truyền đã cấu hình","auto");
  choose(location,"Ở xa, tự nhập địa chỉ","IP hoặc tên miền của nhà, cần mở cổng router","manual");
  if(!pref.getString("connect.location","home").equals("home")){
   EditText wan=new EditText(this);wan.setHint("WAN / DDNS");wan.setSingleLine();
   wan.setText(pref.getString("connect.wan",""));add(location,wan,8);
   EditText vpn=new EditText(this);vpn.setHint("VPN riêng");vpn.setSingleLine();
   vpn.setText(pref.getString("connect.vpn",""));add(location,vpn,8);
   wan.addTextChangedListener(new SimpleWatcher(s->pref.edit().putString("connect.wan",s).apply()));
   vpn.addTextChangedListener(new SimpleWatcher(s->pref.edit().putString("connect.vpn",s).apply()));
  }
  View div=new View(this);div.setBackgroundColor(0x22ffffff);
  LinearLayout.LayoutParams dvp=new LinearLayout.LayoutParams(-1,Math.max(1,dp(.75f)));dvp.topMargin=dp(10);
  location.addView(div,dvp);
  LinearLayout playerRow=row();playerRow.setPadding(dp(2),dp(10),dp(2),dp(2));
  TextView pLabel=text("Người chơi",14,MUTED,false);
  playerRow.addView(pLabel,new LinearLayout.LayoutParams(0,-2,1));
  int curPlayer=Math.max(1,Math.min(4,pref.getInt("connect.player",1)));
  TextView pValue=text("Người chơi "+curPlayer+"  ▾",14,GOLD_LIGHT,true);
  pValue.setPadding(dp(10),dp(6),dp(10),dp(6));
  pValue.setOnClickListener(v->{
   String[] items={"Người chơi 1","Người chơi 2","Người chơi 3","Người chơi 4"};
   new AlertDialog.Builder(this).setTitle("Chọn người chơi").setItems(items,(d,i)->{
    pref.edit().putInt("connect.player",i+1).apply();
    pValue.setText("Người chơi "+(i+1)+"  ▾");
   }).show();
  });
  playerRow.addView(pValue);
  TextView pAdd=text("+",18,INK,true);pAdd.setGravity(Gravity.CENTER);
  pAdd.setBackground(panel(true,false,16));
  pAdd.setOnClickListener(v->{
   int next=Math.min(4,pref.getInt("connect.player",1)+1);
   if(next==pref.getInt("connect.player",1))next=1;
   pref.edit().putInt("connect.player",next).apply();
   pValue.setText("Người chơi "+next+"  ▾");
   Toast.makeText(this,"Đã chuyển sang Người chơi "+next,Toast.LENGTH_SHORT).show();
  });
  LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(dp(30),dp(30));ap.leftMargin=dp(8);
  playerRow.addView(pAdd,ap);
  location.addView(playerRow);
  add(content,location,14);

  LinearLayout detailWrap=column();
  final boolean[] expanded={true};
  LinearLayout headerRow=row();headerRow.setBackground(panel(false,true,14));
  headerRow.setPadding(dp(14),dp(12),dp(14),dp(12));
  TextView accTitle=text("Hình và tay cầm",14,WHITE,true);
  headerRow.addView(accTitle,new LinearLayout.LayoutParams(0,-2,1));
  String[] resNames={"Tự động","540p","720p","1080p"};
  String[] netNames={"Tự động","3 Mbps","6 Mbps","10 Mbps","15 Mbps"};
  int qIdx=Math.min(3,Math.max(0,pref.getInt("connect.quality",0)));
  int bIdx=Math.min(4,Math.max(0,pref.getInt("connect.bitrate",0)));
  TextView accSummary=text(resNames[qIdx]+" · mạng "+netNames[bIdx].toLowerCase()+"  ⌃",12,MUTED,false);
  headerRow.addView(accSummary);
  headerRow.setOnClickListener(v->{
   expanded[0]=!expanded[0];
   detailWrap.setVisibility(expanded[0]?View.VISIBLE:View.GONE);
   accSummary.setText(resNames[Math.min(3,Math.max(0,pref.getInt("connect.quality",0)))]+" · mạng "+netNames[Math.min(4,Math.max(0,pref.getInt("connect.bitrate",0)))].toLowerCase()+(expanded[0]?"  ⌃":"  ⌄"));
  });
  add(content,headerRow,12);

  // Sub-card: Hình
  LinearLayout picture=section("Hình");
  option(picture,"Độ phân giải","connect.quality",resNames);
  option(picture,"Tốc độ hình","connect.fps",new String[]{"Mặc định · 30 FPS","30 FPS","60 FPS"});
  option(picture,"Tốc độ mạng","connect.bitrate",new String[]{"Tự động","Thấp · 3 Mbps","Vừa · 6 Mbps","Cao · 10 Mbps","Rất cao · 15 Mbps"});
  option(picture,"Độ sáng","connect.brightness",new String[]{"Gốc","Sáng nhẹ","Sáng hơn","Dịu mắt"});
  option(picture,"Làm nét hình","connect.sharpen",new String[]{"Tắt","Nhẹ","Mạnh"});
  option(picture,"Hiển thị (Upscale)","connect.upscale",new String[]{"Gốc (tối đa 1080p)","2K (nâng nét)","4K (nâng nét)"});
  Switch shadowBoost=new Switch(this);shadowBoost.setText("Tăng sáng cảnh tối (rõ góc tối)");shadowBoost.setTextColor(WHITE);shadowBoost.setTextSize(14);
  shadowBoost.setMinHeight(dp(46));shadowBoost.setChecked(pref.getBoolean("connect.shadowBoost",false));
  shadowBoost.setOnCheckedChangeListener((v,on)->pref.edit().putBoolean("connect.shadowBoost",on).apply());
  add(picture,shadowBoost,4);
  Switch autoWake=new Switch(this);autoWake.setText("Tự đánh thức PS5/PS4 đang nghỉ");autoWake.setTextColor(WHITE);autoWake.setTextSize(14);
  autoWake.setMinHeight(dp(46));autoWake.setChecked(pref.getBoolean("connect.autoWake",true));
  autoWake.setOnCheckedChangeListener((v,on)->pref.edit().putBoolean("connect.autoWake",on).apply());
  add(picture,autoWake,4);
  Switch hw=new Switch(this);hw.setText("Giải mã phần cứng");hw.setTextColor(WHITE);hw.setTextSize(14);
  hw.setMinHeight(dp(46));hw.setChecked(pref.getBoolean("connect.hwDecode",true));
  hw.setOnCheckedChangeListener((v,on)->pref.edit().putBoolean("connect.hwDecode",on).apply());
  add(picture,hw,6);
  add(picture,text("Remote Play PS5 phát gốc tối đa 1080p; chọn 2K/4K giúp tối ưu hiển thị và tăng độ nét. Chơi qua 5G cần mở port router (UDP 9295–9305, 9302) hoặc dùng VPN riêng (Tailscale).",12,MUTED,false),6);
  add(detailWrap,picture,10);

  // Sub-card: Tay cầm
  LinearLayout pad=section("Tay cầm");
  option(pad,"Độ rung","connect.vibration",new String[]{"Tắt","Nhẹ","Thường","Mạnh"});
  add(pad,action("Gán phím  ·  Tùy chỉnh  ›",()->{
   String gId=pref.getString("game","default");
   new PadSettings(this,gId).edit(this,gId);
  }),8);
  String[] layoutNames={"Mặc định","Gọn hai bên","Ngón cái cao"};
  String curLayoutName=layoutNames[Math.max(0,Math.min(layoutNames.length-1,pref.getInt("connect.padLayout",0)))];
  add(pad,action("Bố cục nút ảo  ·  "+curLayoutName+"  ›",this::showPadLayout),8);
  option(pad,"Cỡ nút ảo","connect.padSize",new String[]{"Nhỏ","Vừa","Lớn"});
  LinearLayout alphaRow=row();
  TextView alphaLbl=text("Độ rõ nút ảo",14,WHITE,false);
  int curAlpha=pref.getInt("connect.padAlpha",55);
  TextView alphaVal=text(curAlpha+"%",13,GOLD_LIGHT,true);
  alphaRow.addView(alphaLbl,new LinearLayout.LayoutParams(0,-2,1));
  alphaRow.addView(alphaVal);
  add(pad,alphaRow,10);
  SeekBar alphaBar=new SeekBar(this);alphaBar.setMax(90);alphaBar.setProgress(Math.max(0,Math.min(90,curAlpha-10)));
  alphaBar.setProgressTintList(ColorStateList.valueOf(GOLD_LIGHT));
  alphaBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar b,int val,boolean user){
    int pct=val+10;alphaVal.setText(pct+"%");
    if(user)pref.edit().putInt("connect.padAlpha",pct).apply();
   }
   public void onStartTrackingTouch(SeekBar b){}
   public void onStopTrackingTouch(SeekBar b){}
  });
  add(pad,alphaBar,4);
  add(detailWrap,pad,10);

  add(content,detailWrap,0);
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
 private View iconRow(String icon,String label,Runnable click){
  LinearLayout r=row();r.setBackground(panel(false,false,22));
  r.setPadding(dp(12),dp(12),dp(16),dp(12));r.setMinimumHeight(dp(60));
  elevate(r,5f,false);press(r);
  FrameLayout med=new FrameLayout(this);med.setBackground(panel(false,true,18));
  med.addView(new HomeGlyph(this,icon,GOLD_LIGHT),new FrameLayout.LayoutParams(dp(18),dp(18),Gravity.CENTER));
  r.addView(med,new LinearLayout.LayoutParams(dp(36),dp(36)));
  TextView t=text(label,14,WHITE,true);t.setPadding(dp(12),0,dp(8),0);
  r.addView(t,new LinearLayout.LayoutParams(0,-2,1));
  r.addView(new HomeGlyph(this,"arrow",GOLD_LIGHT),new LinearLayout.LayoutParams(dp(14),dp(14)));
  r.setOnClickListener(w->click.run());
  return r;
 }
 private void render(){
  page.removeAllViews();
  LinearLayout header=row();
  TextView back=text("‹",26,WHITE,false);back.setGravity(Gravity.CENTER);
  back.setBackground(panel(false,true,21));elevate(back,5f,false);press(back);
  back.setOnClickListener(v->finish());header.addView(back,new LinearLayout.LayoutParams(dp(42),dp(42)));
  LinearLayout mid=row();mid.setGravity(Gravity.CENTER);
  ImageView miniLogo=new ImageView(this);miniLogo.setImageResource(R.drawable.hghmark);miniLogo.setScaleType(ImageView.ScaleType.CENTER_CROP);
  miniLogo.setBackground(panel(false,true,16));miniLogo.setClipToOutline(true);miniLogo.setPadding(dp(1),dp(1),dp(1),dp(1));
  mid.addView(miniLogo,new LinearLayout.LayoutParams(dp(32),dp(32)));
  TextView title=text("Kết nối",18,WHITE,true);title.setPadding(dp(10),0,0,0);
  mid.addView(title);
  header.addView(mid,new LinearLayout.LayoutParams(0,-2,1));
  TextView spacer=text(" ",18,WHITE,false);header.addView(spacer,new LinearLayout.LayoutParams(dp(42),-2));
  add(page,header,0);
  LinearLayout tabs=row();
  tabs.setBackground(recessed(22));tabs.setPadding(dp(4),dp(4),dp(4),dp(4));
  TextView ps=text("PS4 / PS5",14,xbox?MUTED:INK,true),xb=text("Xbox",14,xbox?INK:MUTED,true);
  ps.setGravity(Gravity.CENTER);xb.setGravity(Gravity.CENTER);
  ps.setBackground(xbox?null:panel(true,false,18));xb.setBackground(xbox?panel(true,false,18):null);
  if(!xbox)elevate(ps,6f,true);else elevate(xb,6f,true);
  tabs.addView(ps,new LinearLayout.LayoutParams(0,dp(44),1));tabs.addView(xb,new LinearLayout.LayoutParams(0,dp(44),1));
  ps.setOnClickListener(v->{xbox=false;render();});xb.setOnClickListener(v->{xbox=true;render();});
  add(page,tabs,24);
  if(!xbox){
   LinearLayout scanRow=row();scanRow.setBackground(panel(false,true,22));
   scanRow.setPadding(dp(12),dp(12),dp(16),dp(12));scanRow.setMinimumHeight(dp(58));
   elevate(scanRow,5f,false);press(scanRow);
   if(scanning){
    scanRow.addView(new RadarPulse(this),new LinearLayout.LayoutParams(dp(34),dp(34)));
   }else{
    FrameLayout med=new FrameLayout(this);med.setBackground(panel(false,true,17));
    med.addView(new HomeGlyph(this,"scan",GOLD_LIGHT),new FrameLayout.LayoutParams(dp(17),dp(17),Gravity.CENTER));
    scanRow.addView(med,new LinearLayout.LayoutParams(dp(34),dp(34)));
   }
   TextView scanLbl=text(scanning?"Đang tìm PlayStation…":"Dò lại trên Wi-Fi",15,WHITE,true);
   scanLbl.setPadding(dp(12),0,dp(8),0);
   scanRow.addView(scanLbl,new LinearLayout.LayoutParams(0,-2,1));
   scanRow.addView(new HomeGlyph(this,"arrow",GOLD_LIGHT),new LinearLayout.LayoutParams(dp(14),dp(14)));
   scanRow.setOnClickListener(v->scan());
   add(page,scanRow,18);
   if(!results.isEmpty())for(String result:results.split("\n")){
    String ip=result.split(" ")[0];
    if(!ip.contains(":")&&android.util.Patterns.IP_ADDRESS.matcher(ip).matches()){
     add(page,iconRow("gamepad",result,()->{
      host=ip;pref.edit().putString("connect.host",ip).apply();render();
     }),8);
    }else add(page,text(result,13,MUTED,false),8);
   }
  }
  add(page,iconRow(xbox?"xbox":"gamepad",
   xbox?"Xbox · Kết nối":"Ghép nối máy  ›\n"+(host.isEmpty()?"PS4 / PS5 · Chưa kết nối":"PlayStation · "+host),()->{
   if(xbox)startActivity(new Intent(this,Xbox.class));else showMachines();
  }),12);
  if(!xbox)add(page,iconRow("games","Game đang chơi  ›\n"+pref.getString("gameTitle","Chọn trong kho game"),()->{
   startActivity(new Intent(this,Play.class).putExtra("host",host).putExtra("catalog",true));
  }),12);
  LinearLayout buttons=row();
  TextView captions=text("Dịch khi chơi TV\nPhụ đề trên điện thoại",15,INK,true);
  captions.setGravity(Gravity.CENTER);captions.setMinHeight(dp(62));
  captions.setBackground(panel(true,false,22));elevate(captions,10f,true);press(captions);
  captions.setPadding(dp(12),dp(12),dp(12),dp(12));
  captions.setOnClickListener(w->translate());
  LinearLayout tv=row();tv.setGravity(Gravity.CENTER);tv.setBackground(panel(false,true,22));
  tv.setMinimumHeight(dp(62));tv.setPadding(dp(10),dp(10),dp(10),dp(10));elevate(tv,5f,false);press(tv);
  tv.setOrientation(LinearLayout.VERTICAL);
  tv.addView(new HomeGlyph(this,"tv",GOLD_LIGHT),new LinearLayout.LayoutParams(dp(18),dp(18)));
  TextView tvLbl=text("Kết nối TV",12,GOLD_LIGHT,true);tvLbl.setPadding(0,dp(3),0,0);tv.addView(tvLbl);
  tv.setOnClickListener(w->SettingsPanel.show(this,"tv"));
  buttons.addView(captions,new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout.LayoutParams small=new LinearLayout.LayoutParams(dp(104),-2);small.leftMargin=dp(10);buttons.addView(tv,small);
  add(page,buttons,16);
  add(page,iconRow("gamepad","Chơi trên điện thoại",()->{
   if(xbox)startActivity(new Intent(this,Xbox.class));else showPlaySheet();
  }),12);
 }
 @Override public void onCreate(Bundle state){
  super.onCreate(state);pref=SettingsPanel.prefs(this);host=pref.getString("connect.host","");
  getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
  FrameLayout root=new FrameLayout(this);
  root.setBackgroundColor(BG);
  ImageView background=new ImageView(this);background.setImageResource(R.drawable.hghbackdrop);
  background.setScaleType(ImageView.ScaleType.CENTER_CROP);background.setAlpha(0.88f);
  root.addView(background,new FrameLayout.LayoutParams(-1,-1));
  View shade=new View(this);
  shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
   new int[]{0x4408090c,0x7708090c,0x3308090c}));
  root.addView(shade,new FrameLayout.LayoutParams(-1,-1));
  root.addView(new AmbientEmbers(this),new FrameLayout.LayoutParams(-1,-1));
  ScrollView scroll=new ScrollView(this);Play.safeArea(scroll);scroll.setFillViewport(true);scroll.setClipToPadding(false);root.addView(scroll);
  page=column();page.setPadding(dp(16),dp(18),dp(16),dp(34));page.setClipChildren(false);page.setClipToPadding(false);scroll.addView(page);setContentView(root);scan();
 }
 @Override protected void onResume(){super.onResume();if(page!=null){host=pref.getString("connect.host",host);render();}}
 private static final class RadarPulse extends View {
  private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  private long start=android.os.SystemClock.uptimeMillis();
  private boolean active;
  private final Runnable tick=new Runnable(){@Override public void run(){if(!active)return;invalidate();postDelayed(this,33);}};
  RadarPulse(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
  @Override protected void onAttachedToWindow(){super.onAttachedToWindow();active=true;start=android.os.SystemClock.uptimeMillis();post(tick);}
  @Override protected void onDetachedFromWindow(){active=false;removeCallbacks(tick);super.onDetachedFromWindow();}
  @Override protected void onDraw(Canvas c){
   float cx=getWidth()/2f,cy=getHeight()/2f,maxR=Math.min(cx,cy)-2f;
   if(maxR<=2f)return;
   float t=(android.os.SystemClock.uptimeMillis()-start)/1000f;
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.2f);
   for(int i=0;i<2;i++){
    float phase=(t*0.85f+i*0.5f)%1f;
    float r=maxR*phase;
    p.setColor(Color.argb((int)((1f-phase)*200f),217,182,117));
    c.drawCircle(cx,cy,r,p);
   }
   p.setStyle(Paint.Style.FILL);
   p.setColor(0xfff3dfb6);
   c.drawCircle(cx,cy,Math.max(3f,maxR*0.24f),p);
  }
 }
 private static final class AmbientEmbers extends View {
  private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  private final float[] seeds=new float[18];
  private long start=android.os.SystemClock.uptimeMillis();
  private boolean active;
  private final Runnable tick=new Runnable(){@Override public void run(){if(!active)return;invalidate();postDelayed(this,40);}};
  AmbientEmbers(Context c){
   super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
   for(int i=0;i<seeds.length;i++)seeds[i]=i*1.91f;
  }
  @Override protected void onAttachedToWindow(){super.onAttachedToWindow();active=true;start=android.os.SystemClock.uptimeMillis();post(tick);}
  @Override protected void onDetachedFromWindow(){active=false;removeCallbacks(tick);super.onDetachedFromWindow();}
  @Override protected void onDraw(Canvas c){
   int w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
   float t=(android.os.SystemClock.uptimeMillis()-start)/1000f;
   float d=getResources().getDisplayMetrics().density*0.6f;
   for(int i=0;i<seeds.length;i++){
    float s=seeds[i];
    float x=(float)(Math.sin(s*2.0+t*0.16)*0.5+0.5)*w;
    float y=(s*81f-t*(10f+(i%4)*4f))%h;if(y<0)y+=h;
    float a=0.20f+0.30f*(0.5f+0.5f*(float)Math.sin(t*1.3f+s));
    int alpha=(int)(a*255f);
    p.setColor(i%2==0?Color.argb(alpha,243,223,182):Color.argb((int)(alpha*0.7f),217,182,117));
    c.drawCircle(x,y,(1.5f+(i%3))*d,p);
   }
  }
 }
}
