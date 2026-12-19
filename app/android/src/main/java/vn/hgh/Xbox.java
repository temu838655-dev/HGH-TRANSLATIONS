package vn.hgh;
import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.webkit.*;
import android.widget.*;
import android.net.Uri;

public class Xbox extends Activity {
    WebView browser;
    protected void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout container=new LinearLayout(this);container.setOrientation(1);
        container.setPadding(40,60,40,50);
        TextView label=new TextView(this);label.setText("Xbox WebRTC · cần máy chủ Companion đã cấu hình dịch vụ Xbox của bạn");label.setTextSize(18);
        container.addView(label);
        EditText host=new EditText(this);host.setHint("https://địa-chỉ-companion");host.setSingleLine(true);container.addView(host);
        CheckBox portrait=new CheckBox(this);portrait.setText("Chơi Xbox màn hình dọc");container.addView(portrait);
        Button start=new Button(this);start.setText("Mở trình phát Xbox");container.addView(start);setContentView(container);
        start.setOnClickListener(v->{
            Uri base=Uri.parse(host.getText().toString().trim());
            if(!"https".equals(base.getScheme())||base.getHost()==null||base.getUserInfo()!=null){host.setError("Cần HTTPS");return;}
            Uri uri=base.buildUpon().path("/xbox/index.html").clearQuery().fragment(null).build();
            browser=new WebView(this);
            WebSettings s=browser.getSettings();
            s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setJavaScriptEnabled(true);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setMediaPlaybackRequiresUserGesture(false);
            browser.setWebViewClient(new WebViewClient(){
                public boolean shouldOverrideUrlLoading(WebView web,WebResourceRequest request){
                    return !uri.equals(request.getUrl());
                }
                public void onReceivedError(WebView web,WebResourceRequest req,WebResourceError err){
                    if(req.isForMainFrame())Toast.makeText(Xbox.this,"Không mở được Companion",Toast.LENGTH_LONG).show();
                }
            });
            setRequestedOrientation(portrait.isChecked()?ActivityInfo.SCREEN_ORIENTATION_PORTRAIT:ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            Play.safeArea(browser);
            setContentView(browser);browser.loadUrl(uri.toString());
        });
    }
    protected void onDestroy(){if(browser!=null){browser.stopLoading();browser.destroy();}super.onDestroy();}
}
