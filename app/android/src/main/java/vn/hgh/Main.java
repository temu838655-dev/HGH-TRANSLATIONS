package vn.hgh;
import android.app.Activity;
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
 LinearLayout box;
 TextView line(String s,int size,int color){
  TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,6,0,6);box.addView(t);return t;
 }
 Button action(String s){
  Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(0xff071627);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff60ead1));return b;
 }
 public void onCreate(Bundle b){
  super.onCreate(b);
  ScrollView scroll=new ScrollView(this);
  box=new LinearLayout(this);box.setOrientation(1);box.setPadding(56,32,56,36);scroll.setBackgroundColor(0xff091627);scroll.addView(box);setContentView(scroll);
  line("HGH   /   TRANSLATIONS                                      LAN   •   01",14,0xff60ead1);
  line("Tìm PlayStation",30,-1);
  line("PS4  +  PS5     ·     Cùng mạng Wi-Fi     ·     Bản thử dò máy",16,0xffa9bcd1);
  EditText ip=new EditText(this);ip.setSingleLine();ip.setHint("IPv4 của máy chơi game hoặc để trống để tự dò");box.addView(ip);
  LinearLayout row=new LinearLayout(this);box.addView(row);
  Button scan=action("Dò trong mạng"),say=action("Nghe thử tiếng Việt");row.addView(scan);row.addView(say);
  result=line("Chưa dò máy",17,-1);
  Button lab=action("Dịch phụ đề từ ảnh hoặc văn bản");
  Button play=action("Ghép và chơi PS4 / PS5");
  box.addView(play);
  play.setOnClickListener(v->startActivity(new android.content.Intent(this,Play.class).putExtra("host",ip.getText().toString().trim())));
  android.content.Intent tv=new android.content.Intent().setClassName(this,"vn.hgh.TvLab");
  if(!getPackageManager().queryIntentActivities(tv,0).isEmpty()){
   Button subtitles=action("Phụ đề trên TV · LAN thử nghiệm");
   subtitles.setOnClickListener(v->startActivity(tv));
   box.addView(subtitles);
  }
  box.addView(lab);
  Button xbox=action("Xbox · WebRTC qua Companion");box.addView(xbox);
  xbox.setOnClickListener(v->startActivity(new android.content.Intent(this,Xbox.class)));
  lab.setOnClickListener(v->startActivity(new android.content.Intent().setClassName(this,"vn.hgh.Subtitles")));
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
