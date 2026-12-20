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
    private WebView browser;
    private Spinner region;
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
    protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setup=new ScrollView(this);Play.safeArea(setup);setup.setBackgroundColor(0xff0e1628);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20),dp(20),dp(20),dp(36));setup.addView(box);setContentView(setup);
        text(box,"REMOTE PLAY    /    XBOX",12,0xff73f4d3).setLetterSpacing(.12f);
        text(box,"Xbox One / Series X|S",26,-1);
        text(box,"1   Trên Xbox, vào Settings → Devices & connections → Remote features. Bật Enable remote features và chạy Test remote play.\n\n2   Ghép tay cầm với điện thoại. Mở trang Xbox, đăng nhập Microsoft bằng tài khoản trên máy và chọn console. Không cần nhập IP.",16,0xffcfdaec);
        button(box,"Mở Xbox Remote Play",true).setOnClickListener(v->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,REMOTE).addCategory(Intent.CATEGORY_BROWSABLE));}
            catch(ActivityNotFoundException e){notice.setText("Cần trình duyệt hỗ trợ Xbox Remote Play.");}
        });
        text(box,"Đăng nhập trong trình duyệt. Ứng dụng không yêu cầu mật khẩu Microsoft.",14,0xffaabed4);
        text(box,"Dịch nổi Anh → Việt",21,-1);
        text(box,"Sau khi vào game, trở lại đây và bật dịch. Chỉ chia sẻ cửa sổ game khi có thể. Nếu chia sẻ toàn màn hình, mọi ứng dụng đều có thể được đọc. OCR chạy trên máy, không ghi video. Dừng dịch trước khi đăng nhập hoặc mở dữ liệu riêng.",14,0xffcfdaec);
        region=new Spinner(this);
        region.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Quét phía dưới","Quét ở giữa","Quét phía trên"}));
        box.addView(region);
        button(box,"Bật dịch nổi",false).setOnClickListener(v->share());
        button(box,"Dừng dịch nổi",false).setOnClickListener(v->{
            stopService(new Intent(this,XboxCaptions.class));notice.setText("Đã dừng dịch nổi.");
        });
        notice=text(box,"Lần đầu cần mạng để tải mô hình dịch.",14,0xff73f4d3);
        text(box,"WebRTC trong ứng dụng",21,-1);
        text(box,"Chế độ nâng cao cần Companion và gateway Xbox đã cấp quyền. Nhập URL máy chủ HTTPS, không nhập IP của Xbox.",14,0xffcfdaec);
        EditText host=new EditText(this);host.setHint("https://địa-chỉ-companion");host.setSingleLine(true);box.addView(host);
        CheckBox portrait=new CheckBox(this);portrait.setText("Chơi Xbox màn hình dọc");box.addView(portrait);
        button(box,"Mở trình phát Xbox",false).setOnClickListener(v->{
            Uri base=Uri.parse(host.getText().toString().trim());
            if(!"https".equals(base.getScheme())||base.getHost()==null||base.getHost().isEmpty()||base.getUserInfo()!=null){
                host.setError("Cần HTTPS");return;
            }
            landscape=!portrait.isChecked();
            play(base.buildUpon().path("/xbox/index.html").clearQuery().fragment(null).build());
        });
    }
    private void share(){
        if(!Settings.canDrawOverlays(this)){
            notice.setText("Cho phép hiển thị trên ứng dụng khác rồi quay lại bấm Bật dịch nổi.");
            try{startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));}
            catch(ActivityNotFoundException e){notice.setText("Thiết bị không hỗ trợ quyền hiển thị nổi.");}
            return;
        }
        MediaProjectionManager manager=getSystemService(MediaProjectionManager.class);
        if(manager!=null)startActivityForResult(manager.createScreenCaptureIntent(),SHARE);
    }
    protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=SHARE)return;
        if(result!=RESULT_OK||data==null){notice.setText("Đã hủy chia sẻ.");return;}
        Intent service=new Intent(this,XboxCaptions.class)
                .putExtra("resultCode",result).putExtra("data",data)
                .putExtra("band",new int[]{70,38,5}[region.getSelectedItemPosition()]);
        try{
            startForegroundService(service);
            notice.setText("Quay lại game. Bấm Dừng trên lớp dịch để kết thúc.");
        }catch(IllegalStateException|SecurityException e){notice.setText("Không thể bắt đầu chia sẻ trên thiết bị này.");}
    }
    private void orient(){
        setRequestedOrientation(landscape?ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE:ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }
    private void play(Uri uri){
        browser=new WebView(this);
        WebSettings s=browser.getSettings();
        s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setJavaScriptEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        browser.setWebViewClient(new WebViewClient(){
            public boolean shouldOverrideUrlLoading(WebView web,WebResourceRequest request){
                return !uri.equals(request.getUrl());
            }
            public void onReceivedError(WebView web,WebResourceRequest req,WebResourceError err){
                if(req.isForMainFrame())Toast.makeText(Xbox.this,"Không mở được Companion",Toast.LENGTH_LONG).show();
            }
        });
        LinearLayout frame=new LinearLayout(this);frame.setOrientation(LinearLayout.VERTICAL);Play.safeArea(frame);
        LinearLayout tools=new LinearLayout(this);frame.addView(tools);
        Button back=new Button(this);back.setText("Kết thúc");tools.addView(back);back.setOnClickListener(v->leave());
        Button rotate=new Button(this);rotate.setText("↻ Xoay");tools.addView(rotate);
        rotate.setOnClickListener(v->{landscape=!landscape;orient();});
        frame.addView(browser,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(frame);orient();browser.loadUrl(uri.toString());
    }
    private void release(){
        if(browser==null)return;
        browser.stopLoading();
        if(browser.getParent() instanceof ViewGroup)((ViewGroup)browser.getParent()).removeView(browser);
        browser.destroy();browser=null;
    }
    private void leave(){release();landscape=false;orient();setContentView(setup);}
    public void onBackPressed(){if(browser==null)super.onBackPressed();else leave();}
    protected void onDestroy(){release();super.onDestroy();}
}
