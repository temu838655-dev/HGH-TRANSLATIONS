$ErrorActionPreference='Stop'
Set-Location "$PSScriptRoot/build/lite"
$src=Get-Content Main.java -Raw -Encoding UTF8
$code=$src.Substring($src.IndexOf(' static int port'),$src.IndexOf(' TextView result')-$src.IndexOf(' static int port'))
$code+=$src.Substring($src.IndexOf(' String discover'),$src.IndexOf(' public boolean onKeyDown')-$src.IndexOf(' String discover')).Replace('android.os.SystemClock.elapsedRealtime()', 'System.currentTimeMillis()')
$test=@'
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
class LanTest {
 CODE
 public static void main(String[] args)throws Exception{
  try(DatagramSocket a=new DatagramSocket(987,InetAddress.getByName("127.0.0.1"));
      DatagramSocket b=new DatagramSocket(9302,InetAddress.getByName("127.0.0.1"))){
   Thread mock=new Thread(()->{
    try{
     for(DatagramSocket s:new DatagramSocket[]{a,b}){
      s.setSoTimeout(3500);
      DatagramPacket p=new DatagramPacket(new byte[512],512);
      s.receive(p);
      String req=new String(p.getData(),0,p.getLength());
      if(!req.contains(s==a?"00020020":"00030010"))throw new AssertionError(req);
      byte[] reply=("HTTP/1.1 "+(s==a?"200 OK":"620 Server Standby")+"\nhost-id:0123456789ab\n").getBytes();
      s.send(new DatagramPacket(reply,reply.length,p.getSocketAddress()));
     }
    }catch(Exception e){throw new RuntimeException(e);}
   });
   mock.start();
   String r=new LanTest().discover("127.0.0.1");
   mock.join();
   if(r.split("\n").length!=2 || status("HTTP/1.1 200 OK")!=0)throw new AssertionError(r);
   System.out.println("PASS PS4 active + PS5 standby + malformed response");
  }
  if(!new LanTest().discover("127.0.0.1").startsWith("Không tìm thấy"))throw new AssertionError();
  System.out.println("PASS timeout");
 }
}
'@
[IO.File]::WriteAllText("$PWD/LanTest.java",$test.Replace('CODE',$code))
& "$env:JAVA_HOME/bin/java.exe" "-Dfile.encoding=UTF-8" LanTest.java
if($LASTEXITCODE){throw 'LAN tests failed'}

