package vn.hgh;

import android.app.Activity;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Locale;

/** MediaRenderer is only a discovery hint. Never fetch URLs advertised by peers. */
final class TvDiscovery {
    private static final String TYPE="urn:schemas-upnp-org:device:MediaRenderer:1";
    static void attach(Activity owner,LinearLayout group){
        TextView results=new TextView(owner);
        results.setTextColor(0xff9b9a9f);
        results.setTextSize(13);
        results.setPadding(0,Math.round(6*owner.getResources().getDisplayMetrics().density),0,Math.round(8*owner.getResources().getDisplayMetrics().density));
        group.addView(results);
        Button retry=new Button(owner);
        retry.setAllCaps(false);
        retry.setText("Tìm TV khác trên Wi-Fi");
        retry.setTextColor(0xfff4f2ed);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xff1c1c23);
        float d=owner.getResources().getDisplayMetrics().density;
        bg.setCornerRadius(10*d);
        bg.setStroke(Math.max(1,Math.round(0.75f*d)),0x26ffffff);
        retry.setBackground(bg);
        retry.setMinimumHeight(Math.round(44*d));
        group.addView(retry);
        retry.setOnClickListener(v->{
            retry.setEnabled(false);
            results.setText("Đang tìm TV trên Wi-Fi…");
            new Thread(()->{
                String message=find(owner);
                owner.runOnUiThread(()->{
                    if(!results.isAttachedToWindow())return;
                    results.setText(message);
                    retry.setEnabled(true);
                });
            },"TV SSDP").start();
        });
        retry.post(retry::performClick);
    }
    private static String find(Activity owner){
        ConnectivityManager cm=owner.getSystemService(ConnectivityManager.class);
        if(cm==null)return "Không truy cập được trạng thái mạng.";
        Network network=cm.getActiveNetwork();
        if(network==null)return "Hãy kết nối Wi-Fi riêng để dò TV.";
        NetworkCapabilities caps=cm.getNetworkCapabilities(network);
        if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
            return "Hãy kết nối Wi-Fi riêng để dò TV.";
        android.net.wifi.WifiManager.MulticastLock lock=null;
        LinkedHashSet<String> peers=new LinkedHashSet<>();
        try{
            android.net.wifi.WifiManager wifi=(android.net.wifi.WifiManager)owner.getApplicationContext().getSystemService(android.content.Context.WIFI_SERVICE);
            if(wifi!=null){
                lock=wifi.createMulticastLock("hgh.tv.ssdp");
                lock.setReferenceCounted(false);
                lock.acquire();
            }
            try(DatagramSocket socket=new DatagramSocket()){
                network.bindSocket(socket);
                socket.setSoTimeout(200);
                byte[] query=("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n"+
                    "MAN: \"ssdp:discover\"\r\nMX: 1\r\nST: "+TYPE+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
                DatagramPacket request=new DatagramPacket(query,query.length,InetAddress.getByName("239.255.255.250"),1900);
                byte[] buf=new byte[4096];
                for(int pass=0;pass<2;pass++){
                    socket.send(request);
                    long end=SystemClock.elapsedRealtime()+1250;
                    while(SystemClock.elapsedRealtime()<end&&peers.size()<24){
                        DatagramPacket packet=new DatagramPacket(buf,buf.length);
                        try{socket.receive(packet);}catch(SocketTimeoutException timeout){continue;}
                        String reply=new String(buf,0,packet.getLength(),StandardCharsets.US_ASCII).toLowerCase(Locale.ROOT);
                        if(!reply.startsWith("http/1.1 200 ")||!reply.contains(TYPE.toLowerCase(Locale.ROOT)))continue;
                        String label=reply.contains("samsung")?"Samsung":reply.contains("webos")?"webOS":
                            reply.contains("android")?"Android":"UPnP";
                        peers.add(label+" · "+packet.getAddress().getHostAddress());
                    }
                }
            }
        }catch(Exception error){return "Không dò được TV. Kiểm tra quyền mạng hoặc nhập địa chỉ điện thoại trên TV.";}
        finally{
            if(lock!=null&&lock.isHeld())try{lock.release();}catch(Exception ignored){}
        }
        return peers.isEmpty()?"Không thấy TV UPnP. Bạn vẫn có thể nhập địa chỉ điện thoại trên TV.":
            "TV tìm thấy · chưa xác minh ứng dụng HGH\n"+String.join("\n",peers);
    }
}
