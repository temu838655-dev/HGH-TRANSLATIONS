package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.text.TextPaint;
import android.view.Gravity;
import android.widget.TextView;

/** Same caption rendering for the preview, video surface, WebView and floating overlay. */
// Floating captions also run in a service with a platform theme and no AppCompat activity.
@android.annotation.SuppressLint("AppCompatCustomView")
final class CaptionView extends TextView implements SharedPreferences.OnSharedPreferenceChangeListener {
    static final String[] NAMES={"Trắng","Đen","Vàng","Cam","Xanh ngọc","Xanh da trời","Hồng","Tím"};
    private static final int[] COLORS={0xffffffff,0xff000000,0xffffe04a,0xffff9948,0xff74ffcb,0xff80d4ff,0xffff9ece,0xffccaaff};
    private final SharedPreferences prefs;
    private float thickness;
    private int edge;

    CaptionView(Context context){
        super(context);
        prefs=SettingsPanel.prefs(context);
        setGravity(Gravity.CENTER);
        setBackgroundColor(0xb0000000);
        applyStyle();
    }
    static int swatch(int i){return COLORS[i];}
    static int index(SharedPreferences prefs,String key,int fallback){
        int value=prefs.getInt(key,fallback);
        return value>=0&&value<COLORS.length?value:fallback;
    }
    static int color(SharedPreferences prefs,String key,int fallback){
        return COLORS[index(prefs,key,fallback)];
    }
    private boolean framed;
    void setFramed(boolean value){framed=value;applyStyle();}
    private void applyStyle(){
        boolean hasText=getText()!=null&&getText().length()>0;
        if(framed||!hasText){
            setBackgroundColor(0x00000000);
        }else{
            float density=getResources().getDisplayMetrics().density;
            int opacity=prefs.getInt("captionOpacity",55)*255/100;
            android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
            bg.setColor((opacity<<24)|(color(prefs,"captionBackground",1)&0xffffff));
            bg.setCornerRadius(12*density);
            setBackground(bg);
        }
        setTypeface(android.graphics.Typeface.create(prefs.getBoolean("handwriting",false)?"cursive":"sans-serif",
            prefs.getBoolean("captionBold",false)?android.graphics.Typeface.BOLD:android.graphics.Typeface.NORMAL));
        setTextSize(17*Math.max(50,Math.min(200,prefs.getInt("size",100)))/100f);
        setTextColor(COLORS[index(prefs,"captionColor",0)]);
        edge=COLORS[index(prefs,"captionEdge",1)];
        float density=getResources().getDisplayMetrics().density;
        thickness=Math.max(0,Math.min(4,prefs.getInt("captionStroke",1)))*density;
        int side=Math.round(12*density),vertical=Math.round(6*density);
        setPadding(side,vertical,side,vertical);
        invalidate();
    }
    @Override protected void onTextChanged(CharSequence text,int start,int lengthBefore,int lengthAfter){
        super.onTextChanged(text,start,lengthBefore,lengthAfter);
        if(prefs!=null&&((lengthBefore==0)!=(lengthAfter==0)))applyStyle();
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        prefs.registerOnSharedPreferenceChangeListener(this);
        applyStyle();
    }
    @Override protected void onDetachedFromWindow(){
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        super.onDetachedFromWindow();
    }
    @Override public void onSharedPreferenceChanged(SharedPreferences p,String key){
        if(key==null||key.startsWith("caption")||"handwriting".equals(key)||"size".equals(key)||"captionColor".equals(key)||"captionEdge".equals(key)||"captionStroke".equals(key))
            applyStyle();
    }
    @Override protected void onDraw(Canvas canvas){
        Layout layout=getLayout();
        if(thickness>0&&layout!=null&&length()>0){
            TextPaint paint=getPaint();
            int color=paint.getColor();
            Paint.Style style=paint.getStyle();
            Paint.Join join=paint.getStrokeJoin();
            float width=paint.getStrokeWidth();
            int checkpoint=canvas.save();
            try{
                // Reuse the exact shaped text and line breaks, including Vietnamese diacritics.
                canvas.translate(getCompoundPaddingLeft(),getTotalPaddingTop());
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(2*thickness);
                paint.setColor(edge);
                layout.draw(canvas);
            }finally{
                canvas.restoreToCount(checkpoint);
                paint.setColor(color);
                paint.setStrokeWidth(width);
                paint.setStrokeJoin(join);
                paint.setStyle(style);
            }
        }
        super.onDraw(canvas);
    }
}
