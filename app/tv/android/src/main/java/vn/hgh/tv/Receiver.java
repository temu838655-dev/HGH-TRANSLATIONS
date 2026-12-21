package vn.hgh.tv;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.*;

public class Receiver extends Activity {
    private WebView view;
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        view = new WebView(this);
        setContentView(view);
        view.setKeepScreenOn(true);
        view.getSettings().setJavaScriptEnabled(true);
        view.getSettings().setAllowFileAccess(false);
        view.getSettings().setAllowContentAccess(false);
        view.setWebViewClient(new WebViewClient() {
            public boolean shouldOverrideUrlLoading(WebView web, WebResourceRequest req) {
                return true;
            }
        });
        view.loadUrl("file:///android_asset/index.html");
    }
    protected void onDestroy() {
        view.destroy();
        super.onDestroy();
    }
}
