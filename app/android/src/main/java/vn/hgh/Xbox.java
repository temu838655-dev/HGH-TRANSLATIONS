package vn.hgh;

import android.app.Activity;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.webkit.*;
import android.widget.*;

public class Xbox extends Activity {
    private static final int SHARE=42;
    private static final Uri REMOTE=Uri.parse("https://play.xbox.com/remoteplay");
    private XboxLogin login;
    private WebView browser;
    private XboxHome home;
    private CheckBox portrait;
    private Button shareButton;
    private XboxLogin.Listener loginStatus;
    private boolean projection;
    private Spinner region;
    private CheckBox gemini;
    private TextView notice;
    private ScrollView setup;
    private boolean landscape;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(LinearLayout box,String value,int size,int color){
        TextView t=new TextView(this);
        t.setText(value);t.setTextSize(size);t.setTextColor(color);
        t.setPadding(0,dp(6),0,dp(6));box.addView(t);return t;
    }
    private Button button(LinearLayout box,String title,boolean accent){
        Button b=new Button(this);b.setAllCaps(false);b.setText(title);
        b.setTextColor(accent?0xff072321:0xffebf4fa);
        GradientDrawable d=new GradientDrawable();
        d.setColor(accent?0xff73f4d3:0xff263852);d.setCornerRadius(dp(14));
        b.setBackground(d);b.setMinHeight(dp(48));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);
        box.addView(b,lp);return b;
    }
    private LinearLayout card(LinearLayout parent){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(15),dp(12),dp(15),dp(16));
        GradientDrawable shape=new GradientDrawable();shape.setColor(0xff2c2b2b);
        shape.setCornerRadius(dp(22));shape.setStroke(dp(1),0xff544938);
        panel.setBackground(shape);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(14);
        parent.addView(panel,lp);return panel;
    }
    private void loginCard(LinearLayout parent){
        LinearLayout panel=card(parent);
        text(panel,"Đăng nhập bằng mã",19,0xffffd48e);
        text(panel,"Chỉ nhập mật khẩu trên trang Microsoft",16,-1).setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        text(panel,"Ứng dụng chỉ lưu phiên Microsoft được mã hóa trên máy. Đăng xuất để xóa phiên. Quyền chơi từ xa được kiểm tra riêng.",15,0xffc5c0bc);
        TextView status=text(panel,"",14,0xffffd48e);
        TextView code=text(panel,"",24,-1);
        code.setGravity(Gravity.CENTER);code.setTextIsSelectable(true);
        EditText appId=new EditText(this);
        appId.setHint("Client ID công khai của ứng dụng Microsoft");appId.setSingleLine(true);
        appId.setText(BuildConfig.XBOX_CLIENT_ID);
        if(BuildConfig.XBOX_CLIENT_ID.isEmpty()){
            panel.addView(appId);
            text(panel,"Chỉ dùng ID ứng dụng công khai của bạn có quyền Xbox. Không nhập Client Secret.",14,0xffc5c0bc);
        }
        CheckBox consent=new CheckBox(this);
        consent.setText("Cho phép dùng phiên Microsoft để xem máy Xbox và yêu cầu quyền chuyển phiên khi kết nối.");
        panel.addView(consent);
        Button action=button(panel,"Lấy mã đăng nhập",true);
        GradientDrawable fill=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xffffdc9f,0xfff4a251});
        fill.setCornerRadius(dp(28));action.setBackground(fill);action.setTextColor(0xff23180e);
        action.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        Button logout=button(panel,"Đăng xuất trên thiết bị",false);
        XboxLogin.Listener listener=(message,userCode,pending,signedIn)->{
            code.setText(userCode);
            status.setText(message);status.setVisibility(message.isEmpty()?View.GONE:View.VISIBLE);
            code.setVisibility(userCode.isEmpty()?View.GONE:View.VISIBLE);
            appId.setEnabled(!pending&&!login.saved());
            consent.setEnabled(!pending);
            logout.setVisibility(!pending&&login.saved()?View.VISIBLE:View.GONE);
            action.setText(pending?"Hủy đăng nhập":login.saved()?"Kiểm tra phiên Microsoft":"Lấy mã đăng nhập");
            action.setTag(pending);
        };
        loginStatus=listener;
        login=new XboxLogin(this,listener);
        appId.setText(login.client());
        listener.update("","",false,login.saved());
        action.setOnClickListener(v->{
            if(Boolean.TRUE.equals(action.getTag())){
                login.cancel();listener.update("Đã hủy.","",false,login.saved());return;
            }
            String id=appId.getText().toString().trim();
            if(!XboxLogin.valid(id)){
                listener.update("Chưa cấu hình Client ID Microsoft. Bạn vẫn có thể mở Xbox Remote Play ở trên.","",false,false);
                return;
            }
            if(!consent.isChecked()){
                listener.update("Cần đồng ý kiểm tra quyền Xbox trước khi đăng nhập.","",false,false);return;
            }
            stopCaptions();
            login.start(id,login.saved());
        });
        logout.setOnClickListener(v->{login.logout();consent.setChecked(false);});
    }
    protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setup=new ScrollView(this);Play.safeArea(setup);setup.setBackgroundColor(0xff0e1628);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20),dp(20),dp(20),dp(36));setup.addView(box);setContentView(setup);
        setup.setBackgroundColor(0xff161515);
        LinearLayout header=new LinearLayout(this);box.addView(header);
        TextView title=text(header,"Xbox",30,-1);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        Button close=button(header,"×",false);close.setContentDescription("Đóng");close.setTextSize(24);
        close.setLayoutParams(new LinearLayout.LayoutParams(dp(46),dp(46)));
        close.setOnClickListener(v->finish());
        portrait=new CheckBox(this);portrait.setText("Chơi Xbox màn hình dọc");box.addView(portrait);
        button(box,"Mở Xbox Remote Play",true).setOnClickListener(v->{
            login.cancel();
            loginStatus.update("","",false,login.saved());
            play(null,null);
        });
        text(box,"Trang Xbox chính thức mở trong ứng dụng, không cần Client ID. Microsoft có thể giới hạn đăng nhập hoặc phát game trong WebView.",14,0xffaabed4);
        loginCard(box);
        LinearLayout steps=card(box);
        text(steps,"☷  Chuẩn bị trên Xbox",19,0xffffd48e);
        text(steps,"1. Cài đặt → Thiết bị và kết nối → Tính năng từ xa. Bật Enable remote features.",15,-1);
        text(steps,"2. Cài đặt → Chung → Tùy chọn nguồn. Chọn Ngủ (Sleep) để có thể đánh thức máy từ xa.",15,-1);
        text(steps,"3. Thử lần đầu trên cùng Wi-Fi. Kết nối tay cầm với điện thoại.",15,-1);
        text(steps,"Chạy Test remote play trên Xbox. Đăng nhập tài khoản có quyền trên máy rồi chọn console. Không cần nhập IP.",14,0xffc5c0bc);
        text(box,"Dịch nổi Anh → Việt",21,-1);
        text(box,"Khi đã vào game, chạm Dịch để chia sẻ cửa sổ Xbox. Dừng trước khi đăng nhập hay mở nội dung riêng. Nếu chia sẻ toàn màn hình, ứng dụng có thể đọc chữ ở cửa sổ khác.",14,0xffcfdaec);
        region=new Spinner(this);
        region.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Quét phía dưới","Quét ở giữa","Quét phía trên"}));
        box.addView(region);
        text(box,"Trong game, chạm Vùng quét để kéo khung trên ảnh tạm. Chọn Xong để áp dụng hoặc Hủy để giữ vùng cũ.",14,0xffffd48e);
        gemini=new CheckBox(this);
        gemini.setText("Gửi chữ vùng quét tới Google Gemini cho lần chia sẻ này · dùng khóa cá nhân, có thể mất phí");
        if(Gemini.has(this))box.addView(gemini);
        button(box,"Bật dịch nổi",false).setOnClickListener(v->{
            if(!Settings.canDrawOverlays(this)){
                try{startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));}
                catch(ActivityNotFoundException error){notice.setText("Thiết bị không hỗ trợ quyền hiển thị nổi.");}
            }else Toast.makeText(this,"Đã có quyền hiển thị. Vào game rồi bấm Dịch.",Toast.LENGTH_LONG).show();
        });
        button(box,"Dừng dịch nổi",false).setOnClickListener(v->stopCaptions());
        notice=text(box,"Lần đầu cần mạng để tải mô hình dịch.",14,0xff73f4d3);
    }
    private void stopCaptions(){
        stopService(new Intent(this,XboxCaptions.class));
        projection=false;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(shareButton!=null)shareButton.setText("Dịch");
    }
    void authorized(String client,String access){
        if(!isFinishing()&&browser==null)play(client,access);
    }
    private void share(){
        if(!Settings.canDrawOverlays(this)){
            Toast.makeText(this,"Cho phép hiển thị trên ứng dụng khác rồi quay lại bấm Dịch.",Toast.LENGTH_LONG).show();
            try{startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));}
            catch(ActivityNotFoundException e){notice.setText("Thiết bị không hỗ trợ quyền hiển thị nổi.");}
            return;
        }
        MediaProjectionManager manager=getSystemService(MediaProjectionManager.class);
        if(manager!=null)startActivityForResult(manager.createScreenCaptureIntent(),SHARE);
    }
    protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=SHARE||browser==null)return;
        if(home==null&&!trustedPlayer(browser.getUrl()))return;
        boolean direct=gemini.isChecked();
        gemini.setChecked(false);
        if(result!=RESULT_OK||data==null){notice.setText("Đã hủy chia sẻ.");return;}
        Intent service=new Intent(this,XboxCaptions.class)
                .putExtra("gemini",direct).putExtra("resultCode",result).putExtra("data",data)
                .putExtra("band",new int[]{70,38,5}[region.getSelectedItemPosition()]);
        try{
            startForegroundService(service);
            projection=true;
            shareButton.setText("Dừng dịch");
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }catch(IllegalStateException|SecurityException e){notice.setText("Không thể bắt đầu chia sẻ trên thiết bị này.");}
    }
    private void orient(){
        setRequestedOrientation(landscape?ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE:ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }
    static boolean trusted(Uri uri){
        String host=uri.getHost();
        if(!"https".equals(uri.getScheme())||host==null||uri.getUserInfo()!=null||
                uri.getPort()!=-1&&uri.getPort()!=443)return false;
        host=host.toLowerCase(java.util.Locale.ROOT);
        for(String root:new String[]{"xbox.com","xboxlive.com","microsoft.com","microsoftonline.com",
                "login.live.com","account.live.com","sisu.xboxlive.com","xboxservices.com","msauth.net",
                "msftauth.net","msftauthimages.net","xboxcdn.com","microsoftonline-p.com","xboxgamepass.com"})
            if(host.equals(root)||host.endsWith("."+root))return true;
        return false;
    }
    private void play(String client,String access){
        stopCaptions();
        landscape=!portrait.isChecked();
        boolean bundled=client!=null;
        browser=new WebView(this);
        WebSettings s=browser.getSettings();
        s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(!bundled);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        browser.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView web,WebResourceRequest request){
                return bundled||!trusted(request.getUrl());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView web,WebResourceRequest request){
                if(!bundled&&trusted(request.getUrl()))return null;
                return new WebResourceResponse("text/plain","UTF-8",new java.io.ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageStarted(WebView web,String url,android.graphics.Bitmap icon){
                if(browser!=web)return;
                if(!bundled){
                    stopCaptions();
                    if(!trusted(Uri.parse(url)))web.stopLoading();
                }
            }
            @Override public void doUpdateVisitedHistory(WebView web,String url,boolean reload){
                if(browser==web&&!bundled&&projection&&!trustedPlayer(url))stopCaptions();
            }
            @Override public void onReceivedError(WebView web,WebResourceRequest req,WebResourceError err){
                if(req.isForMainFrame())Toast.makeText(Xbox.this,"Không mở được trình phát Xbox.",Toast.LENGTH_LONG).show();
            }
        });
        LinearLayout frame=new LinearLayout(this);frame.setOrientation(LinearLayout.VERTICAL);Play.safeArea(frame);
        LinearLayout tools=new LinearLayout(this);frame.addView(tools);
        Button back=new Button(this);back.setText("Kết thúc");tools.addView(back);back.setOnClickListener(v->leave());
        Button rotate=new Button(this);rotate.setText("↻ Xoay");tools.addView(rotate);
        rotate.setOnClickListener(v->{landscape=!landscape;orient();});
        shareButton=new Button(this);shareButton.setText("Dịch");tools.addView(shareButton);
        shareButton.setOnClickListener(v->{
            if(projection){stopCaptions();return;}
            if(!bundled&&!trustedPlayer(browser.getUrl())){
                Toast.makeText(this,"Hãy đăng nhập và mở game trên Xbox trước.",Toast.LENGTH_SHORT).show();return;
            }
            share();
        });
        frame.addView(browser,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(frame);orient();
        if(!bundled){browser.loadUrl(REMOTE.toString());return;}
        try(java.io.InputStream in=getAssets().open("xbox.html")){
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1)out.write(buf,0,n);
            home=new XboxHome(browser,login,client,access);
            browser.addJavascriptInterface(home,"HGH");
            browser.loadDataWithBaseURL("https://appassets.androidplatform.net/",out.toString("UTF-8"),"text/html","UTF-8",null);
        }catch(java.io.IOException e){leave();notice.setText("Thiếu trình phát Xbox trong bản cài đặt.");}
    }
    private static boolean trustedPlayer(String address){
        if(address==null)return false;
        Uri url=Uri.parse(address);
        String path=url.getPath();
        return trusted(url)&&path!=null&&("play.xbox.com".equals(url.getHost())||"www.xbox.com".equals(url.getHost()))
                &&(path.contains("/play")||path.contains("/remoteplay"));
    }
    private void release(){
        if(browser==null)return;
        stopCaptions();shareButton=null;
        if(home!=null){home.close();home=null;browser.removeJavascriptInterface("HGH");}
        browser.stopLoading();
        if(browser.getParent() instanceof ViewGroup)((ViewGroup)browser.getParent()).removeView(browser);
        browser.destroy();browser=null;
    }
    private void leave(){release();landscape=false;orient();setContentView(setup);}
    public void onBackPressed(){if(browser==null)super.onBackPressed();else leave();}
    protected void onDestroy(){if(login!=null)login.close();release();super.onDestroy();}
}
