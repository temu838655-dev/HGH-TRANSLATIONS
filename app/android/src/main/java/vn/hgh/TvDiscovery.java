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
        results.setTextColor(0xffdfd5c6);
        results.setTextSize(15);
        group.addView(results);
        Button retry=new Button(owner);
        retry.setAllCaps(false);
        retry.setText("Tìm TV khác trên Wi-Fi");
        group.addView(retry);
        retry.setOnClickListener(v->{
            retry.setEnabled(false);
            results.setText("Đang tìm thiết bị phát trên Wi-Fi…");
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
        Network network=cm.getActiveNetwork();
        NetworkCapabilities caps=cm.getNetworkCapabilities(network);
        if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
            return "Hãy kết nối Wi-Fi riêng để dò TV.";
        LinkedHashSet<String> peers=new LinkedHashSet<>();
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
        }catch(Exception error){return "Không dò được TV. Kiểm tra quyền mạng hoặc nhập địa chỉ điện thoại trên TV.";}
        return peers.isEmpty()?"Không thấy đầu phát UPnP. Bạn vẫn có thể nhập địa chỉ điện thoại trên TV.":
            "Đầu phát tìm thấy · chưa xác minh ứng dụng HGH\n"+String.join("\n",peers);
    }
}
