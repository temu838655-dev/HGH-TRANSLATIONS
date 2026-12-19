package vn.hgh;
import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.widget.*;
import android.view.*;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import java.net.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
public class Main extends Activity {
 static { System.loadLibrary("hgh"); }
 static native int port(boolean v);
 static native String search(boolean v);
 static native int status(String s);
 TextView result;
 TextToSpeech voice;
 boolean ready;
 static final int MINT=0xff72f4d8, LILAC=0xffc3b7ff, MUTED=0xffc1c8df;
 int dp(int amount){return Math.round(getResources().getDisplayMetrics().density*amount);}
 GradientDrawable surface(int from,int to,int radius){
  GradientDrawable background=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{from,to});
  background.setCornerRadius(dp(radius));
  return background;
 }
 TextView line(LinearLayout parent,String text,int size,int color){
  TextView t=new TextView(this);
  t.setText(text);t.setTextSize(size);t.setTextColor(color);
  t.setPadding(0,dp(3),0,dp(3));
  parent.addView(t);
  return t;
 }
 Button action(String label,boolean primary){
  Button button=new Button(this);
  button.setText(label);button.setTextSize(15);button.setAllCaps(false);
  button.setTypeface(Typeface.DEFAULT_BOLD);
  button.setTextColor(primary?0xff0a1525:-1);
  GradientDrawable fill=primary?surface(MINT,0xff7cd8ff,16):surface(0xff25304a,0xff20233c,16);
  button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44ffffff),fill,null));
  button.setPadding(dp(14),dp(10),dp(14),dp(10));button.setMinHeight(dp(48));
  LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
  params.topMargin=dp(9);
  button.setLayoutParams(params);
  return button;
 }
 public void onCreate(Bundle b){
  super.onCreate(b);
  ScrollView scroll=new ScrollView(this);
  scroll.setBackground(surface(0xff101e32,0xff110f23,0));
  if(android.os.Build.VERSION.SDK_INT>=35){
   scroll.setOnApplyWindowInsetsListener((v,insets)->{
    android.graphics.Insets edges=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
    v.setPadding(edges.left,edges.top,edges.right,edges.bottom);
    return insets;
   });
  }
  LinearLayout columns=new LinearLayout(this);
  boolean wide=getResources().getConfiguration().screenWidthDp>=680;
  columns.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
  columns.setPadding(dp(20),dp(16),dp(20),dp(16));
  scroll.addView(columns);setContentView(scroll);
  LinearLayout network=new LinearLayout(this),box=new LinearLayout(this);
  for(LinearLayout panel:new LinearLayout[]{network,box}){
   panel.setOrientation(LinearLayout.VERTICAL);
   panel.setPadding(dp(16),dp(14),dp(16),dp(14));
   columns.addView(panel,wide?new LinearLayout.LayoutParams(0,-2,1f):new LinearLayout.LayoutParams(-1,-2));
  }
  network.setBackground(surface(0xff1c3b4a,0xff20233f,24));
  line(network,"CONSOLE TRANSLATOR  &  REMOTE AI",11,MINT).setLetterSpacing(.09f);
  line(network,"Tìm PlayStation",26,-1).setTypeface(Typeface.DEFAULT_BOLD);
  line(network,"Kết nối điện thoại và máy chơi game cùng mạng Wi-Fi.",14,MUTED);
  EditText ip=new EditText(this);
  ip.setSingleLine();ip.setTextSize(15);ip.setHint("IPv4 hoặc để trống để tự dò");
  ip.setHintTextColor(MUTED);ip.setMinHeight(dp(48));
  ip.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789."));
  network.addView(ip);
  Button scan=action("Dò trong mạng",false),say=action("Nghe thử tiếng Việt",false);
  network.addView(scan);
  result=line(network,"Chưa dò máy",14,MINT);
  result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
  Button lab=action("Dịch phụ đề từ ảnh hoặc văn bản",false);
  Button play=action("Ghép và chơi PS4 / PS5",true);
  line(box,"CHƠI TỪ XA",12,MINT).setLetterSpacing(.12f);
  box.addView(play);
  play.setOnClickListener(v->startActivity(new android.content.Intent(this,Play.class).putExtra("host",ip.getText().toString().trim())));
  Button xbox=action("Xbox · WebRTC qua Companion",false);box.addView(xbox);
  TextView tools=line(box,"PHỤ ĐỀ & GIỌNG ĐỌC",12,LILAC);
  tools.setLetterSpacing(.12f);tools.setPadding(0,dp(18),0,dp(3));
  box.addView(lab);
  xbox.setOnClickListener(v->startActivity(new android.content.Intent(this,Xbox.class)));
  lab.setOnClickListener(v->startActivity(new android.content.Intent().setClassName(this,"vn.hgh.Subtitles")));
  box.addView(say);
  voice=new TextToSpeech(this,k->runOnUiThread(()->{if(k==0 && voice!=null)ready=voice.setLanguage(Locale.forLanguageTag("vi-VN"))>=0;}));
  say.setOnClickListener(v->{if(!ready || voice.speak("Chào mừng bạn đến với trò chơi",0,null,"preview")<0)result.setText("Giọng Việt chưa sẵn sàng");else result.setText("Chào mừng bạn đến với trò chơi");});
  scan.setOnClickListener(v->{
   String addr=ip.getText().toString().trim();
   if(!addr.isEmpty()&&!android.util.Patterns.IP_ADDRESS.matcher(addr).matches() || addr.contains(":")){result.setText("IPv4 không hợp lệ");return;}
   scan.setEnabled(false);result.setText("Đang dò…");
   new Thread(()->{String msg=discover(addr);runOnUiThread(()->{result.setText(msg);scan.setEnabled(true);});}).start();
  });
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
  if(KeyEvent.isGamepadButton(key)){result.setText("Tay cầm · "+KeyEvent.keyCodeToString(key));return true;}
  return super.onKeyDown(key,event);
 }
 protected void onDestroy(){if(voice!=null)voice.shutdown();super.onDestroy();}
}
