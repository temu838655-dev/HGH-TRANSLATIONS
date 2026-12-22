package vn.hgh;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import org.json.JSONObject;

/** A foreground app's ephemeral IPv4 Wi-Fi listener. No saved client or account. */
final class TvSender {
    private static volatile TvSender running;
    static boolean paired(){
        TvSender tv=running;
        if(tv==null)return false;
        synchronized(tv.session){
            tv.session.expire(SystemClock.elapsedRealtime());
            return tv.session.approved;
        }
    }
    private static volatile boolean starting;
    private static volatile String notice="";
    private final ServerSocket server;
    private final String url;
    private final byte[] page;
    private final Session session;
    private final LinkAddress address;

    private TvSender(Context app,LinkAddress address)throws IOException{
        this.address=address;
        SharedPreferences prefs=SettingsPanel.prefs(app);
        session=new Session(line->payload(prefs,line));
        try(InputStream in=app.getAssets().open("tv-pair.html")){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] bytes=new byte[8192];
            int len;
            while((len=in.read(bytes))!=-1)out.write(bytes,0,len);
            page=out.toByteArray();
        }
        server=new ServerSocket(0,6,address.getAddress());
        url="http://"+address.getAddress().getHostAddress()+":"+server.getLocalPort();
    }

    private static android.widget.Spinner choice(Activity owner,LinearLayout group,String title,String[] items){
        TextView heading=new TextView(owner);
        heading.setText(title);
        heading.setTextColor(0xffffd48e);
        heading.setTextSize(17);
        group.addView(heading);
        android.widget.Spinner picker=new android.widget.Spinner(owner);
        picker.setAdapter(new android.widget.ArrayAdapter<>(owner,android.R.layout.simple_spinner_dropdown_item,items));
        picker.setMinimumHeight((int)(48*owner.getResources().getDisplayMetrics().density));
        group.addView(picker);
        return picker;
    }
    static void settings(Activity owner,LinearLayout container){
        TextView state=new TextView(owner);state.setTextSize(17);state.setTextColor(0xff96eaff);
        container.addView(state);
        LinearLayout tabs=new LinearLayout(owner);container.addView(tabs);
        LinearLayout[] pages=new LinearLayout[3];Button[] labels=new Button[3];
        String[] titles={"Hãng TV","Cài app","Kết nối"};
        for(int i=0;i<3;i++){
            pages[i]=new LinearLayout(owner);pages[i].setOrientation(LinearLayout.VERTICAL);container.addView(pages[i]);
            labels[i]=new Button(owner);labels[i].setAllCaps(false);labels[i].setText(titles[i]);labels[i].setTextSize(13);
            tabs.addView(labels[i],new LinearLayout.LayoutParams(0,-2,1));
        }
        class Steps {
            void show(int step){
                for(int i=0;i<3;i++){
                    pages[i].setVisibility(step==i?View.VISIBLE:View.GONE);
                    labels[i].setTextColor(step==i?0xffffd581:0xffc4d3eb);
                }
            }
        }
        Steps stepsUI=new Steps();
        for(int i=0;i<3;i++){int n=i;labels[i].setOnClickListener(v->stepsUI.show(n));}
        stepsUI.show(running==null?0:2);
        LinearLayout group=pages[0];
        SharedPreferences prefs=SettingsPanel.prefs(owner);
        android.widget.Spinner brand=choice(owner,group,"1 · Chọn TV",new String[]{"Samsung Tizen","LG webOS","Android TV / Google TV","Trình duyệt TV","Thiết bị khác"});
        android.widget.Spinner mode=choice(owner,group,"2 · Cách hiển thị",new String[]{"Trình duyệt TV","Ứng dụng nhận phụ đề","HDMI và phụ đề"});
        String[] steps={"Mở Apps, bật Developer Mode theo model. Nhập Host PC IP của máy chạy Tizen Studio, khởi động lại nếu cần. Lấy IP TV, kết nối Device Manager, cài WGT HGH đã ký cho TV rồi mở ứng dụng.","Bật Developer Mode và Key Server nếu cần. Dùng IP TV và passphrase với webOS CLI trên máy tính, kiểm tra phiên bản webOS, cài IPK HGH tương thích rồi mở ứng dụng.","Trên Android TV 9 trở lên, cài APK HGH TV từ máy tính đã được TV cho phép qua ADB. Mở ứng dụng và cấp quyền hiển thị trên ứng dụng khác nếu có.","Mở trình duyệt hỗ trợ Fetch trên TV.","Dùng đầu nhận tương thích giao thức HGH hoặc chọn trình duyệt."};
        TextView guide=new TextView(owner);
        guide.setTextColor(0xfffaf7f2);
        guide.setTextSize(16);
        guide.setPadding(0,16,0,18);
        brand.setSelection(prefs.getInt("tvBrand",0));mode.setSelection(prefs.getInt("tvMethod",0));
        button(owner,group,"Tiếp tục").setOnClickListener(v->stepsUI.show(1));
        pages[1].addView(guide);
        button(owner,pages[1],"Quay lại").setOnClickListener(v->stepsUI.show(0));
        button(owner,pages[1],"Tiếp tục ghép TV").setOnClickListener(v->stepsUI.show(2));
        group=pages[2];
        android.widget.AdapterView.OnItemSelectedListener update=new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(android.widget.AdapterView<?> view){}
            public void onItemSelected(android.widget.AdapterView<?> view,View child,int index,long id){
                int method=mode.getSelectedItemPosition();
                if(method<0||brand.getSelectedItemPosition()<0)return;
                prefs.edit().putInt("tvBrand",brand.getSelectedItemPosition()).putInt("tvMethod",method).apply();
                guide.setText(method==2&&brand.getSelectedItemPosition()==0?"Tizen · Cài WGT đã ký theo hướng dẫn ứng dụng. Nếu TV liệt kê cổng HDMI, chọn cổng có tín hiệu trước khi ghép. TVWindow cần hỗ trợ BEHIND. Chưa xác minh trên TV thật.":method==2?"Chưa xác minh phủ HDMI trên TV này. Có thể xem trên điện thoại hoặc dùng bộ trộn HDMI có đầu vào phụ đề tương thích. Để ghép, chọn trình duyệt hoặc ứng dụng.":"3 · "+(method==0?"Mở trình duyệt hỗ trợ Fetch. Trang phụ đề dùng màn hình riêng, không phủ HDMI.":steps[Math.max(0,brand.getSelectedItemPosition())])+"\n\n4 · Dùng cùng Wi-Fi riêng. Nhập địa chỉ và cổng của điện thoại trên TV, yêu cầu ghép và đối chiếu 8 số trước khi xác nhận. Gửi thử rồi kiểm tra câu trên TV.");
            }
        };
        mode.setOnItemSelectedListener(update);
        brand.setOnItemSelectedListener(update);
        TvDiscovery.attach(owner,group);
        TextView info=new TextView(owner);
        info.setText("Chỉ dùng Wi-Fi riêng đáng tin cậy. Địa chỉ, mã phiên và phụ đề được truyền qua HTTP không mã hóa. Dừng chia sẻ sau khi chơi.");
        info.setTextColor(0xffdfd5c6);
        info.setTextSize(15);
        group.addView(info);
        TextView status=new TextView(owner);
        status.setTextSize(17);
        status.setTextColor(0xffffd48e);
        status.setTextIsSelectable(true);
        status.setPadding(0,24,0,24);
        group.addView(status);
        Button start=button(owner,group,"Mở địa chỉ ghép qua HTTP");
        Button approve=button(owner,group,"Mã trùng khớp · Kết nối");
        Button test=button(owner,group,"Gửi phụ đề thử");
        Button stop=button(owner,group,"Ngắt kết nối và dừng chia sẻ");
        class Panel implements Runnable,View.OnAttachStateChangeListener {
            String shown;
            public void run(){
                status.removeCallbacks(this);
                TvSender tv=running;
                String message=starting?"Đang mở chia sẻ…":notice;
                shown=null;
                boolean paired=false;
                if(tv!=null){
                    message="Nhập trên TV cùng Wi-Fi\n"+tv.url+"\n\n";
                    synchronized(tv.session){
                        tv.session.expire(SystemClock.elapsedRealtime());
                        paired=tv.session.approved;
                        shown=paired?null:tv.session.code;
                        if(paired)message+=tv.session.delivery();
                        else if(tv.session.timedOut)message+="TV không phản hồi. Hãy ghép lại trên TV.";
                        else if(shown!=null)message+="Mã trên TV phải là "+shown+". Chỉ xác nhận nếu hai mã giống nhau.";
                        else message+="Đang chờ yêu cầu từ TV…";
                    }
                }
                state.setText(paired?"Đã ghép TV":tv==null?"Chưa kết nối TV":"Chờ ghép TV");
                if(!status.getText().toString().equals(message))status.setText(message);
                start.setVisibility(tv==null&&!starting?View.VISIBLE:View.GONE);
                approve.setVisibility(shown!=null?View.VISIBLE:View.GONE);
                test.setVisibility(paired?View.VISIBLE:View.GONE);
                stop.setVisibility(tv!=null?View.VISIBLE:View.GONE);
                if(status.isAttachedToWindow())status.postDelayed(this,500);
            }
            public void onViewAttachedToWindow(View v){run();}
            public void onViewDetachedFromWindow(View v){status.removeCallbacks(this);}
        }
        Panel panel=new Panel();
        status.addOnAttachStateChangeListener(panel);
        start.setOnClickListener(v->{start(owner.getApplicationContext());panel.run();});
        approve.setOnClickListener(v->{
            TvSender tv=running;
            if(tv!=null)tv.session.approve(panel.shown,SystemClock.elapsedRealtime());
            panel.run();
        });
        test.setOnClickListener(v->send(owner,"Xin chào! Phụ đề tiếng Việt đã sẵn sàng."));
        stop.setOnClickListener(v->{
            TvSender tv=running;
            if(tv!=null){
                tv.session.clear();
                notice="Đã dừng chia sẻ.";
                running=null;
                try{tv.server.close();}catch(IOException ignored){}
            }
            panel.run();
        });
        panel.run();
    }

    private static Button button(Activity owner,LinearLayout group,String label){
        Button button=new Button(owner);
        button.setAllCaps(false);
        button.setText(label);
        group.addView(button);
        return button;
    }

    private static LinkAddress wifi(Context app){
        ConnectivityManager cm=app.getSystemService(ConnectivityManager.class);
        Network network=cm.getActiveNetwork();
        if(network==null)return null;
        NetworkCapabilities caps=cm.getNetworkCapabilities(network);
        if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                ||caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))return null;
        LinkProperties links=cm.getLinkProperties(network);
        if(links!=null)for(LinkAddress a:links.getLinkAddresses()){
            if(a.getAddress() instanceof Inet4Address&&a.getAddress().isSiteLocalAddress()&&a.getPrefixLength()>0)return a;
        }
        return null;
    }

    private static void start(Context app){
        if(starting||running!=null)return;
        starting=true;
        new Thread(()->{
            TvSender tv=null;
            try{
                LinkAddress a=wifi(app);
                if(a==null){notice="Hãy kết nối Wi-Fi riêng có IPv4 và tắt VPN trước khi chia sẻ.";return;}
                tv=new TvSender(app,a);
                running=tv;
                starting=false;
                tv.serve(app);
            }catch(IOException|RuntimeException error){
                if(tv==null||running==tv)notice="Không mở được chia sẻ TV. Kiểm tra mạng Wi-Fi.";
            }finally{
                if(tv==null)starting=false;
                else{
                    if(running==tv)running=null;
                    tv.session.clear();
                    try{tv.server.close();}catch(IOException ignored){}
                }
            }
        },"HGH-TV").start();
    }

    private boolean local(InetAddress remote){
        if(!(remote instanceof Inet4Address)||!remote.isSiteLocalAddress())return false;
        byte[] peer=remote.getAddress(),host=address.getAddress().getAddress();
        for(int i=0;i<address.getPrefixLength();i++)
            if(((peer[i/8]^host[i/8])&(128>>(i%8)))!=0)return false;
        return true;
    }

    private void serve(Context app)throws IOException{
        server.setSoTimeout(1000);
        long check=0;
        while(running==this){
            long now=SystemClock.elapsedRealtime();
            if(now>=check){
                if(!address.equals(wifi(app))){notice="Đã dừng do mạng Wi-Fi thay đổi.";break;}
                session.expire(now);
                check=now+1000;
            }
            Socket client;
            try{client=server.accept();}catch(SocketTimeoutException timeout){continue;}
            try(Socket socket=client){
                socket.setSoTimeout(1800);
                if(local(socket.getInetAddress()))handle(socket);
            }catch(IOException ignored){/* A stalled or closed TV must not stop the listener. */}
        }
    }

    private void handle(Socket socket)throws IOException{
        InputStream in=new BufferedInputStream(socket.getInputStream());
        OutputStream out=socket.getOutputStream();
        long deadline=SystemClock.elapsedRealtime()+2000;
        StringBuilder header=new StringBuilder();
        while(header.length()<8192){
            int next=in.read();
            if(next<0||SystemClock.elapsedRealtime()>deadline)return;
            header.append((char)next);
            int n=header.length();
            if(next=='\n'&&n>=4&&header.substring(n-4).equals("\r\n\r\n"))break;
        }
        String[] lines=header.toString().split("\r\n");
        String[] request=lines.length==0?new String[0]:lines[0].split(" ");
        if(header.length()>=8192||request.length!=3||running!=this){json(out,403,"{}");return;}
        String method=request[0],path=request[1];
        if(method.equals("OPTIONS")){json(out,204,"");return;}
        if(method.equals("GET")&&(path.equals("/")||path.equals("/tv/pair"))){
            respond(out,200,"text/html",page);return;
        }
        if(method.equals("POST")){
            int length=-1;
            for(String line:lines){
                if(line.regionMatches(true,0,"Content-Length:",0,15)){
                    try{length=Integer.parseInt(line.substring(15).trim());}catch(NumberFormatException e){length=-1;}
                }
            }
            if(length<2||length>64){json(out,403,"{}");return;}
            StringBuilder body=new StringBuilder();
            for(int i=0;i<length;i++){
                int b=in.read();
                if(b<0||SystemClock.elapsedRealtime()>deadline)return;
                body.append((char)b);
            }
            if(!body.toString().trim().matches("\\{\\s*\\}")){json(out,403,"{}");return;}
        }
        if(running!=this)return;
        try{
            String result=session.route(method,path,SystemClock.elapsedRealtime());
            json(out,result==null?403:200,result==null?"{}":result);
        }catch(Exception badRequest){json(out,403,"{}");}
    }

    private static void json(OutputStream out,int status,String value)throws IOException{
        respond(out,status,"application/json",value.getBytes(StandardCharsets.UTF_8));
    }
    private static void respond(OutputStream out,int status,String type,byte[] data)throws IOException{
        String headers="HTTP/1.1 "+status+(status==200?" OK":status==204?" No Content":" Forbidden")+
                "\r\nConnection: close\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer"+
                "\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Methods: GET, POST, OPTIONS"+
                "\r\nAccess-Control-Allow-Headers: Content-Type\r\nAccess-Control-Allow-Private-Network: true"+
                "\r\nContent-Type: "+type+"; charset=utf-8\r\nContent-Length: "+data.length+"\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.US_ASCII));
        out.write(data);
        out.flush();
    }

    static void clearCaption(){
        TvSender tv=running;
        if(tv!=null)tv.session.publish("",SystemClock.elapsedRealtime());
    }

    static void sendDialogue(Context context,String old,String line){
        TvSender tv=running;
        if(tv!=null)tv.session.dialogue(old,line,SystemClock.elapsedRealtime());
    }
    static void send(Context context,String text){
        TvSender tv=running;
        if(tv!=null&&text!=null&&!text.trim().isEmpty())tv.session.publish(text,SystemClock.elapsedRealtime());
    }

    static final class Session {
        interface Encoder { JSONObject encode(String text)throws Exception; }
        private final Encoder encoder;
        private String code,token,text="",current="";
        private long lifetime=6000;
        private long issued,updated,seq,lastPoll,offered=-1,acknowledged=-1;
        private boolean timedOut;
        synchronized String delivery(){
            if(!approved)return "";
            if(seq==0)return "Đã ghép. Hãy gửi một câu thử.";
            if(acknowledged==seq)return "Đầu nhận đã xác nhận phụ đề số "+seq+".";
            if(!text.isEmpty())return "Đang chờ đầu nhận xác nhận phụ đề số "+seq+"…";
            return acknowledged>=0?"Đầu nhận đã xác nhận phụ đề số "+acknowledged+".":"Đầu nhận chưa xác nhận phụ đề.";
        }
        private boolean approved;
        Session(Encoder encoder){this.encoder=encoder;}
        synchronized void clear(){code=token=null;approved=false;text="";seq=0;offered=acknowledged=-1;timedOut=false;}
        synchronized void expire(long now){
            if(approved&&now-lastPoll>=15000){clear();timedOut=true;}
            if(token!=null&&!approved&&now-issued>=180000)clear();
            if(!text.isEmpty()&&now-updated>=lifetime){text="";current="";seq++;}
            else if(!text.isEmpty()&&!current.isEmpty()&&now-updated>=3000){text=current;current="";seq++;}
        }
        synchronized void approve(String shown,long now){
            expire(now);
            if(code!=null&&code.equals(shown)){approved=true;lastPoll=now;code=null;}
        }
        synchronized void publish(String line,long now){
            expire(now);
            if(!approved)return;
            current="";lifetime=6000;
            text=line;updated=now;seq++;
        }
        synchronized void dialogue(String old,String line,long now){
            publish(old.isEmpty()?line:old+"\n"+line,now);
            if(!approved)return;
            lifetime=8000;
            if(!old.isEmpty())current=line;
        }
        synchronized String route(String method,String path,long now)throws Exception{
            expire(now);
            if(method.equals("POST")&&path.equals("/tv/pair")&&token==null){
                SecureRandom random=new SecureRandom();
                byte[] bytes=new byte[24];
                random.nextBytes(bytes);
                token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
                code=String.format(Locale.ROOT,"%08d",random.nextInt(100000000));
                issued=now;timedOut=false;
                return new JSONObject().put("code",code).put("session",token).put("ackSupported",true).toString();
            }
            if(token==null)return null;
            String poll="/tv/caption?session="+token;
            if(method.equals("GET")&&(path.equals(poll)||path.startsWith(poll+"&ack="))){
                long ack=-1;
                if(!path.equals(poll)){
                    String raw=path.substring(poll.length()+5);
                    if(!raw.matches("[0-9]{1,18}"))return null;
                    ack=Long.parseLong(raw);
                }
                if(!approved)return new JSONObject().put("ready",false).toString();
                lastPoll=now;
                if(ack>0&&ack==offered)acknowledged=ack;
                String reply=encoder.encode(text).put("ready",true).put("seq",seq).toString();
                offered=text.isEmpty()?-1:seq;
                return reply;
            }
            if(method.equals("POST")&&path.equals("/tv/disconnect?session="+token)){
                clear();return "{}";
            }
            return null;
        }
    }
    static JSONObject payload(SharedPreferences p,String text)throws Exception{
        JSONObject style=new JSONObject()
                .put("position",p.getInt("tvPosition",2))
                .put("bold",p.getBoolean("tvBold",true))
                .put("handwriting",p.getBoolean("tvHandwriting",false))
                .put("size",Math.max(50,Math.min(200,p.getInt("tvSize",p.getInt("size",100)))))
                .put("color",String.format(Locale.ROOT,"#%06X",CaptionView.color(p,"tvColor",CaptionView.index(p,"captionColor",0))&0xffffff))
                .put("outline",String.format(Locale.ROOT,"#%06X",CaptionView.color(p,"tvEdge",CaptionView.index(p,"captionEdge",1))&0xffffff))
                .put("width",Math.max(0,Math.min(8,p.getInt("tvStroke",p.getInt("captionStroke",1)))));
        if(text.codePointCount(0,text.length())>4096)text=text.substring(0,text.offsetByCodePoints(0,4096));
        return new JSONObject().put("text",text).put("style",style);
    }
}
