package vn.hgh;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Opens YouTube, or any https page, and translates its captions or on-screen text. */
public final class WebVideo extends Activity implements WebPanel.Listener {
    static final String HOME="https://m.youtube.com/";
    private static final String QUIET="(()=>{for(const v of document.querySelectorAll('video')){"
            +"if(v.__hgh===undefined)v.__hgh=v.volume;v.volume=Math.min(v.__hgh,.2)}})()";
    private static final String LOUD="(()=>{for(const v of document.querySelectorAll('video')){"
            +"if(v.__hgh!==undefined){v.volume=v.__hgh;delete v.__hgh}}})()";

    private SharedPreferences prefs;
    private WebView site;
    private FrameLayout stage;
    private EditText url;
    private CaptionView captions;
    private WebPanel panel;
    private WebTranslate translate;
    private WebVoice voice;
    private WebSource source;
    private RoiEditor editor;
    private RectF region;
    private boolean running,sourceStarted,hinted,pageFailed,dead,ai;
    private int mode;
    private String lang="en";

    private final SharedPreferences.OnSharedPreferenceChangeListener sizeWatcher=(p,key)->{
        if("size".equals(key))fit();
    };

    /**
     * Turns what the person typed into an https address, or null when it is not one we open.
     * A bare host such as "youtube.com/watch?v=1" gets https:// in front.
     */
    static String address(String input){
        if(input==null)return null;
        String text=input.trim();
        if(text.isEmpty()||text.length()>2048||text.indexOf('\\')>=0)return null;
        for(int i=0;i<text.length();i++)if(Character.isWhitespace(text.charAt(i)))return null;
        if(!text.contains("://")){
            if(text.matches("(?i)^(javascript|data|file|content|intent|about|blob|vbscript|mailto|tel|sms):.*"))return null;
            text="https://"+text;
        }
        Uri uri=Uri.parse(text);
        String scheme=uri.getScheme(),host=uri.getHost();
        if(scheme==null||!"https".equalsIgnoreCase(scheme))return null;
        if(host==null||!host.contains(".")||uri.getUserInfo()!=null)return null;
        return text;
    }

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        prefs=SettingsPanel.prefs(this);
        mode=Math.max(WebPanel.VOICE,Math.min(WebPanel.OCR,prefs.getInt("web.mode",WebPanel.CAPTION)));
        ai=prefs.getBoolean("web.ai",prefs.getBoolean("gemini",false));
        lang=prefs.getString("web.lang","auto");
        region=readRegion();

        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(GlassPanel.backdrop(this));
        Play.safeArea(root);
        setContentView(root);

        LinearLayout bar=new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout heading=new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(dp(12),dp(6),dp(10),0);
        heading.addView(GlassPanel.icon(this,R.drawable.gem_video,dp(38)));
        TextView title=new TextView(this);
        title.setText("Dịch video trên web");
        title.setTextColor(0xfffff8ec);title.setTextSize(20);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setPadding(dp(8),0,dp(4),0);
        heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(heading,new LinearLayout.LayoutParams(-1,-2));
        bar.setPadding(dp(6),dp(4),dp(6),dp(4));
        TextView close=WebPanel.chip(this,"×");
        close.setTextSize(20);
        close.setContentDescription("Đóng");
        close.setOnClickListener(v->finish());
        heading.addView(close,new LinearLayout.LayoutParams(dp(44),dp(44)));
        url=new EditText(this);
        url.setSingleLine(true);
        url.setHint("Nhập địa chỉ https://…");
        url.setHintTextColor(WebPanel.MUTED);
        url.setTextColor(0xffffffff);
        url.setTextSize(14);
        url.setText(HOME);
        url.setSelectAllOnFocus(true);
        url.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        url.setImeOptions(EditorInfo.IME_ACTION_GO);
        url.setMinHeight(dp(44));
        url.setPadding(dp(12),0,dp(12),0);
        url.setBackground(GlassPanel.pane(dp(20),false));
        url.setContentDescription("Thanh địa chỉ");
        url.setOnEditorActionListener((v,action,event)->{
            boolean enter=event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER&&event.getAction()==KeyEvent.ACTION_DOWN;
            if(action==EditorInfo.IME_ACTION_GO||enter){go();return true;}
            return false;
        });
        LinearLayout.LayoutParams field=new LinearLayout.LayoutParams(0,dp(44),1);
        field.leftMargin=dp(6);field.rightMargin=dp(6);
        bar.addView(url,field);
        TextView open=WebPanel.chip(this,"Mở");
        open.setText("Mở  ›");
        open.setTextColor(WebPanel.INK);open.setTextSize(16);
        open.setBackground(WebPanel.goldButton());
        open.setOnClickListener(v->go());
        bar.addView(open,new LinearLayout.LayoutParams(-2,dp(44)));
        root.addView(bar,new LinearLayout.LayoutParams(-1,-2));

        stage=new FrameLayout(this);
        LinearLayout.LayoutParams webSize=new LinearLayout.LayoutParams(-1,0,1);
        webSize.setMargins(dp(8),dp(4),dp(8),dp(2));
        stage.setBackground(GlassPanel.pane(dp(18),false));
        stage.setClipToOutline(true);
        root.addView(stage,webSize);
        site=new WebView(this);
        setup(site);
        stage.addView(site,new FrameLayout.LayoutParams(-1,-1));

        FrameLayout captionFrame=new FrameLayout(this);
        captionFrame.setBackground(GlassPanel.pane(dp(18),true));
        captions=new CaptionView(this);
        captions.setFramed(true);
        captions.setMaxLines(4);
        captions.setEllipsize(android.text.TextUtils.TruncateAt.END);
        captions.setHint("Phụ đề đã dịch sẽ hiện ở đây");
        captions.setHintTextColor(0xd8f0d998);
        captions.setGravity(android.view.Gravity.CENTER);
        captions.setPadding(dp(14),dp(10),dp(14),dp(10));
        captionFrame.addView(captions,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout.LayoutParams capLp=new LinearLayout.LayoutParams(-1,dp(104));
        capLp.setMargins(dp(8),dp(6),dp(8),dp(6));
        root.addView(captionFrame,capLp);
        fit();

        panel=new WebPanel(this,this);
        LinearLayout.LayoutParams controls=new LinearLayout.LayoutParams(-1,-2);
        controls.setMargins(dp(8),0,dp(8),dp(6));
        root.addView(panel,controls);
        panel.setMode(mode);
        panel.setEngine(ai);
        panel.setLanguage(lang);
        panel.running(false);
        panel.status(hint(),false);

        translate=new WebTranslate(this,new WebTranslate.Output(){
            @Override public void show(String original,String text,boolean translated){
                if(!running||dead)return;
                captions.setText(text);
                if(!translated)return;
                TvSender.send(WebVideo.this,text);
                if(mode==WebPanel.VOICE||prefs.getBoolean("voice",true))voice.say(text,original);
            }
            @Override public void status(String message,boolean error){
                if(!dead)panel.status(message,error);
            }
        });
        translate.setLanguage(lang);
        voice=new WebVoice(this,new WebVoice.Quiet(){
            @Override public void on(boolean quiet){quieten(quiet);}
            @Override public void failed(String message){if(!dead)panel.status(message,true);}
        });
        prefs.registerOnSharedPreferenceChangeListener(sizeWatcher);
        site.loadUrl(HOME);
    }

    private void setup(WebView view){
        WebSettings settings=view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        // Look like the normal mobile browser so YouTube serves its regular mobile site.
        settings.setUserAgentString(settings.getUserAgentString().replace("; wv","").replace(" Version/4.0",""));
        view.setBackgroundColor(0xff000000);
        view.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){
                return !"https".equals(request.getUrl().getScheme());
            }
            @Override public void onPageStarted(WebView v,String address,Bitmap icon){
                if(dead)return;
                pageFailed=false;
                translate.reset();
                voice.stop();
                captions.setText("");
            }
            @Override public void doUpdateVisitedHistory(WebView v,String address,boolean reload){
                if(!dead&&address!=null&&!url.hasFocus())url.setText(address);
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest request,WebResourceError error){
                if(dead||!request.isForMainFrame())return;
                pageFailed=true;
                panel.status("Không tải được trang. Kiểm tra mạng rồi thử lại.",true);
            }
        });
    }

    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}

    /** The caption strip grows with the chosen text size so long Vietnamese lines stay readable. */
    private void fit(){
        int size=Math.max(70,Math.min(160,prefs.getInt("size",100)));
        int height=Math.max(dp(62),Math.min(dp(126),dp(80)*size/100));
        android.view.View box=(android.view.View)captions.getParent();
        ViewGroup.LayoutParams params=(box!=null?box:captions).getLayoutParams();
        if(params!=null&&params.height!=height){
            params.height=height;
            (box!=null?box:captions).setLayoutParams(params);
        }
    }

    private RectF readRegion(){
        String[] part=prefs.getString("web.roi","").split(",");
        if(part.length!=4)return null;
        try{
            float left=Float.parseFloat(part[0]),top=Float.parseFloat(part[1]);
            float right=Float.parseFloat(part[2]),bottom=Float.parseFloat(part[3]);
            if(!(left>=0&&top>=0&&right<=1&&bottom<=1&&right-left>=.03f&&bottom-top>=.03f))return null;
            return new RectF(left,top,right,bottom);
        }catch(NumberFormatException e){return null;}
    }

    private void saveRegion(){
        prefs.edit().putString("web.roi",region.left+","+region.top+","+region.right+","+region.bottom).apply();
    }

    private String hint(){
        switch(mode){
            case WebPanel.VOICE:return "Thuyết minh: đọc to lời dịch của phụ đề. Bật CC trên video.";
            case WebPanel.OCR:return region==null?"OCR: bấm Bắt đầu rồi kéo khung quanh chữ cần dịch."
                    :"OCR: quét chữ trong vùng đã chọn trên video.";
            default:return "Phụ đề: dịch phụ đề của video. Bật CC trên video.";
        }
    }

    private void go(){
        String target=address(url.getText().toString());
        if(target==null){
            url.setError("Cần địa chỉ HTTPS");
            return;
        }
        InputMethodManager keyboard=(InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(url.getWindowToken(),0);
        url.clearFocus();
        site.requestFocus();
        site.loadUrl(target);
    }

    // ---- WebPanel.Listener ----

    @Override public void toggle(){
        if(running)stop(true);else start();
    }

    @Override public void mode(int next){
        if(next==mode)return;
        boolean was=running;
        stop(false);
        mode=next;
        prefs.edit().putInt("web.mode",next).apply();
        panel.setMode(next);
        if(next==WebPanel.OCR&&region==null){
            pickRegion(was);
            return;
        }
        panel.status(hint(),false);
        if(was)start();
    }

    @Override public void engine(boolean value){
        if(value==ai)return;
        boolean was=running;
        stop(false);
        ai=value;
        prefs.edit().putBoolean("web.ai",value).apply();
        panel.setEngine(value);
        if(was){start();return;}
        if(value&&!Gemini.has(this))panel.status("Dịch AI cần khóa Gemini. Thêm trong Cách dịch.",true);
        else panel.status(value?"Dịch AI: dùng Gemini, hợp với lời thoại.":"Dịch cơ bản: chạy ngay trên máy.",false);
    }

    @Override public void pickRegion(){pickRegion(running);}

    @Override public void pickLanguage(){
        int current=0;
        for(int i=0;i<WebTranslate.LANG_CODES.length;i++)
            if(WebTranslate.LANG_CODES[i].equals(lang))current=i;
        new android.app.AlertDialog.Builder(this)
            .setTitle("Ngôn ngữ nguồn (OCR & dịch máy)")
            .setSingleChoiceItems(WebTranslate.LANG_LABELS,current,(d,which)->{
                d.dismiss();
                String next=WebTranslate.LANG_CODES[which];
                if(next.equals(lang))return;
                boolean was=running;
                stop(false);
                lang=next;
                prefs.edit().putString("web.lang",next).apply();
                panel.setLanguage(next);
                translate.setLanguage(next);
                panel.status("Ngôn ngữ nguồn: "+WebTranslate.labelFor(next)+(ai?" (AI tự nhận diện thêm ngôn ngữ khác)":""),false);
                if(was)start();
            })
            .setNegativeButton("Đóng",null)
            .show();
    }

    @Override public void retry(){
        if(pageFailed){
            pageFailed=false;
            panel.status("Đang tải lại trang…",false);
            site.reload();
            return;
        }
        if(running&&!sourceStarted){
            translate.prepare(this::begin);
            return;
        }
        GeminiKeys.get(this).clearCooldowns();
        GeminiKeys.openAI(this).clearCooldowns();
        panel.status(live(),false);
        translate.retry();
    }

    // ---- work ----

    private String live(){
        return mode==WebPanel.OCR?"Đang quét vùng đã chọn…":"Đang đọc phụ đề trên video…";
    }

    private void start(){
        if(dead||running)return;
        if(ai&&!Gemini.has(this)&&!OpenAI.has(this)){
            panel.status("Thêm khóa Gemini/OpenAI hoặc chọn Dịch cơ bản trong Cách dịch.",true);
            return;
        }
        if(mode==WebPanel.OCR&&region==null){
            pickRegion(true);
            return;
        }
        running=true;
        sourceStarted=false;
        hinted=false;
        panel.running(true);
        captions.setText("");
        translate.use(ai);
        translate.reset();
        translate.prepare(this::begin);
    }

    private final WebSource.Sink sink=new WebSource.Sink(){
        @Override public void text(String line){
            if(!running||dead)return;
            if(line.isEmpty()){
                translate.reset();
                voice.stop();
                captions.setText("");
                return;
            }
            if(hinted){
                hinted=false;
                panel.status(live(),false);
            }
            translate.submit(line);
        }
        @Override public void status(String message){
            if(!running||dead)return;
            hinted=true;
            panel.status(message,false);
        }
        @Override public void language(String code){
            if(!running||dead||code==null||code.isEmpty())return;
            panel.setLanguage(code);
            hinted=false;
            panel.status("Đã tự nhận diện ngôn ngữ: "+WebTranslate.labelFor(code),false);
        }
    };

    private void begin(){
        if(!running||dead||sourceStarted)return;
        if(source!=null)source.close();
        source=mode==WebPanel.OCR?new WebSource.Ocr(this,site,region,lang,sink):new WebSource.Captions(site,sink);
        sourceStarted=true;
        source.start();
        panel.status(live(),false);
    }

    private void stop(boolean announce){
        boolean was=running;
        running=false;
        sourceStarted=false;
        if(source!=null){
            source.close();
            source=null;
        }
        translate.reset();
        voice.stop();
        quieten(false);
        panel.running(false);
        if(announce&&was)panel.status("Đã dừng.",false);
    }

    private void quieten(boolean quiet){
        if(dead||site==null)return;
        site.evaluateJavascript(quiet?QUIET:LOUD,null);
    }

    private void pickRegion(boolean thenStart){
        if(editor!=null||dead)return;
        if(thenStart)stop(false);
        RectF initial=region!=null?new RectF(region):new RectF(.08f,.68f,.92f,.90f);
        editor=new RoiEditor(this,initial,site,null,selection->{
            if(editor!=null){
                stage.removeView(editor);
                editor=null;
            }
            if(dead)return;
            if(selection!=null){
                region=selection;
                saveRegion();
                panel.status("Đã lưu vùng quét OCR.",false);
            }else if(region==null&&mode==WebPanel.OCR){
                mode=WebPanel.CAPTION;
                prefs.edit().putInt("web.mode",mode).apply();
                panel.setMode(mode);
                panel.status("Chưa chọn vùng quét nên đã về chế độ Phụ đề.",false);
            }
            if(thenStart&&mode==WebPanel.OCR&&region!=null)start();
        });
        stage.addView(editor,new FrameLayout.LayoutParams(-1,-1));
    }

    // ---- lifecycle ----

    @Override public void onBackPressed(){
        if(editor!=null){
            editor.cancel();
            return;
        }
        if(site!=null&&site.canGoBack()){
            site.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override protected void onResume(){
        super.onResume();
        site.onResume();
        if(running&&sourceStarted&&source!=null)source.start();
    }

    @Override protected void onPause(){
        if(source!=null)source.stop();
        voice.stop();
        site.onPause();
        super.onPause();
    }

    @Override protected void onDestroy(){
        stop(false);
        dead=true;
        prefs.unregisterOnSharedPreferenceChangeListener(sizeWatcher);
        translate.close();
        voice.close();
        if(editor!=null){
            stage.removeView(editor);
            editor=null;
        }
        stage.removeView(site);
        site.stopLoading();
        site.destroy();
        super.onDestroy();
    }
}
