package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** Control strip under the web page: start/stop, what to translate, engine, caption size. */
final class WebPanel extends LinearLayout {
    interface Listener {
        void toggle();
        void mode(int mode);
        void engine(boolean ai);
        void pickRegion();
        void pickLanguage();
        void retry();
    }

    static final int VOICE=0,CAPTION=1,OCR=2;
    static final int PANEL=0xff211e26,CHIP=0xb914131b,ACCENT=0xffffd795,INK=0xff1c1200,MUTED=0xffd6dae8,ERROR=0xffff8a80;

    private final SharedPreferences prefs;
    private final TextView status,start,retry,region,lang,percent;
    private final Segment modes,engines;
    private final SeekBar size;
    private final float density;

    WebPanel(Context context,Listener listener){
        super(context);
        density=context.getResources().getDisplayMetrics().density;
        prefs=SettingsPanel.prefs(context);
        setOrientation(VERTICAL);
        setBackground(GlassPanel.pane(dp(20),false));
        setPadding(dp(6),dp(4),dp(6),dp(4));

        LinearLayout top=new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        status=new TextView(context);
        status.setTextSize(14);status.setTextColor(MUTED);status.setMaxLines(2);
        status.setMinHeight(dp(20));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        top.addView(status,new LayoutParams(0,-2,1));
        lang=chip(context,"Tự động");
        lang.setTextSize(14);
        lang.setContentDescription("Chọn ngôn ngữ nguồn");
        lang.setOnClickListener(v->listener.pickLanguage());
        LayoutParams langLp=new LayoutParams(-2,dp(44));
        langLp.leftMargin=dp(6);
        top.addView(lang,langLp);
        region=chip(context,"Vùng quét");
        region.setTextSize(12);region.setVisibility(GONE);
        region.setOnClickListener(v->listener.pickRegion());
        LayoutParams regionLp=new LayoutParams(-2,dp(44));
        regionLp.leftMargin=dp(6);
        top.addView(region,regionLp);
        retry=chip(context,"Thử lại");
        retry.setTextSize(12);retry.setVisibility(GONE);
        retry.setOnClickListener(v->listener.retry());
        LayoutParams again=new LayoutParams(-2,dp(44));
        again.leftMargin=dp(6);
        top.addView(retry,again);
        addView(top,new LayoutParams(-1,-2));

        LinearLayout first=new LinearLayout(context);
        first.setGravity(Gravity.CENTER_VERTICAL);
        start=chip(context,"");
        start.setTextSize(18);
        start.setPadding(dp(3),0,dp(3),0);
        start.setOnClickListener(v->listener.toggle());
        first.addView(start,new LayoutParams(dp(48),dp(48)));
        modes=new Segment(context,new String[]{"Thuyết minh","Phụ đề","OCR"},listener::mode);
        LayoutParams modeParams=new LayoutParams(0,-2,5);
        modeParams.leftMargin=dp(8);
        first.addView(modes,modeParams);
        LayoutParams firstParams=new LayoutParams(-1,-2);
        TextView adjust=chip(context,"⌃");
        adjust.setPadding(0,0,0,0);
        adjust.setTextSize(19);
        first.addView(adjust,new LayoutParams(dp(44),dp(44)));
        addView(first,firstParams);

        LinearLayout second=new LinearLayout(context);
        second.setGravity(Gravity.CENTER_VERTICAL);
        engines=new Segment(context,new String[]{"Cơ bản","AI"},index->listener.engine(index==1));
        second.addView(engines,new LayoutParams(0,-2,2));
        LinearLayout sizing=new LinearLayout(context);
        sizing.setGravity(Gravity.CENTER_VERTICAL);
        TextView label=new TextView(context);
        label.setText("Aa");label.setTextColor(MUTED);label.setTextSize(15);label.setTypeface(null,Typeface.BOLD);
        sizing.addView(label,new LayoutParams(-2,-2));
        size=new SeekBar(context);
        size.setMax(90);
        size.setMinimumHeight(dp(44));
        size.setContentDescription("Cỡ chữ phụ đề");
        ColorStateList accent=ColorStateList.valueOf(ACCENT);
        size.setProgressTintList(accent);size.setThumbTintList(accent);
        size.setSecondaryProgressTintList(accent);
        percent=new TextView(context);
        percent.setTextColor(0xffffffff);percent.setTextSize(12);percent.setGravity(Gravity.END);
        percent.setMinWidth(dp(38));
        int current=Math.max(70,Math.min(160,prefs.getInt("size",100)));
        size.setProgress(current-70);
        percent.setText(current+"%");
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            @Override public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){
                int value=70+progress;
                percent.setText(value+"%");
                if(fromUser)prefs.edit().putInt("size",value).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar bar){}
            @Override public void onStopTrackingTouch(SeekBar bar){}
        });
        sizing.addView(size,new LayoutParams(0,dp(44),1));
        sizing.addView(percent,new LayoutParams(-2,-2));
        LayoutParams sizingParams=new LayoutParams(0,-2,3);
        sizingParams.leftMargin=dp(10);
        second.addView(sizing,sizingParams);
        LayoutParams secondParams=new LayoutParams(-1,-2);
        secondParams.topMargin=dp(6);
        addView(second,secondParams);

        top.setVisibility(GONE);
        second.setVisibility(GONE);
        adjust.setText("⌃");
        adjust.setContentDescription("Tùy chỉnh dịch web");
        adjust.setOnClickListener(v->{
            boolean expand=second.getVisibility()!=VISIBLE;
            second.setVisibility(expand?VISIBLE:GONE);
            top.setVisibility(expand?VISIBLE:GONE);
            adjust.setText(expand?"⌄":"⌃");
            adjust.setContentDescription(expand?"Thu gọn":"Tùy chỉnh dịch web");
        });
        running(false);
        setMode(CAPTION);
        setEngine(false);
        status("Sẵn sàng.",false);
    }

    private int dp(float value){return Math.round(value*density);}

    void setMode(int mode){
        modes.set(mode);
        region.setVisibility(mode==OCR?VISIBLE:GONE);
    }

    void setEngine(boolean ai){engines.set(ai?1:0);}

    void setLanguage(String code){
        String shortLabel="auto".equals(code)?"Tự động":"ja".equals(code)?"Nhật":"zh".equals(code)?"Trung":"ko".equals(code)?"Hàn":"Anh";
        lang.setText(shortLabel);
    }

    void running(boolean on){
        start.setText(on?"■":"▶");
        start.setContentDescription(on?"Dừng dịch":"Bắt đầu dịch");
        start.setTextColor(INK);
        start.setBackground(on?round(ERROR,18):goldButton());
    }

    /** One line of state. An error also offers the retry button. */
    void status(String message,boolean error){
        boolean changed=!android.text.TextUtils.equals(message,status.getText());
        status.setText(message);
        status.setTextColor(error?ERROR:MUTED);
        retry.setVisibility(error?VISIBLE:GONE);
        if(error&&changed&&!status.isShown()) android.widget.Toast.makeText(getContext(),message,android.widget.Toast.LENGTH_SHORT).show();
    }

    static GradientDrawable goldButton(){
        GradientDrawable gold=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xffffeca6,0xffffcc83,0xfff6a150});
        gold.setCornerRadius(200);
        return gold;
    }

    private static GradientDrawable round(int color,float radiusDp){
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(radiusDp*android.content.res.Resources.getSystem().getDisplayMetrics().density);
        return shape;
    }

    /** A pressable pill. At least 44dp tall so it is easy to hit with a thumb. */
    static TextView chip(Context context,String label){
        float density=context.getResources().getDisplayMetrics().density;
        TextView view=new TextView(context);
        view.setText(label);
        view.setTextColor(0xffffffff);
        view.setTextSize(13);
        view.setTypeface(null,Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setSingleLine(true);
        view.setMinHeight(Math.round(44*density));
        view.setMinWidth(Math.round(44*density));
        view.setPadding(Math.round(12*density),0,Math.round(12*density),0);
        view.setBackground(GlassPanel.pane(Math.round(18*density),false));
        view.setClickable(true);
        view.setFocusable(true);
        press(view);
        return view;
    }

    private static void press(View view){
        view.setOnTouchListener((v,event)->{
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(.96f).scaleY(.96f).setDuration(70).start();break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(110).start();break;
                default:break;
            }
            return false;
        });
    }

    /** Pick one of a few labels. Selecting by code does not call back. */
    private static final class Segment extends LinearLayout {
        interface Pick { void on(int index); }
        private final TextView[] cells;
        private int selected=-1;

        Segment(Context context,String[] labels,Pick pick){
            super(context);
            float density=context.getResources().getDisplayMetrics().density;
            setOrientation(HORIZONTAL);
            setBackground(round(CHIP,22));
            int pad=Math.round(2*density);
            setPadding(pad,pad,pad,pad);
            cells=new TextView[labels.length];
            for(int i=0;i<labels.length;i++){
                int index=i;
                TextView cell=chip(context,labels[i]);
                cell.setBackground(null);
                cell.setPadding(Math.round(4*density),0,Math.round(4*density),0);
                cell.setMaxLines(1);
                cell.setHorizontallyScrolling(false);
                cell.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,TypedValue.COMPLEX_UNIT_SP);
                cell.setOnClickListener(v->{
                    if(index==selected)return;
                    set(index);
                    pick.on(index);
                });
                cells[i]=cell;
                float weight=labels.length==3?(i==0?1.6f:i==1?1.1f:0.85f):1f;
                addView(cell,new LayoutParams(0,Math.round(44*density),weight));
            }
        }

        void set(int index){
            selected=index;
            for(int i=0;i<cells.length;i++){
                boolean on=i==index;
                cells[i].setBackground(on?goldButton():null);
                cells[i].setTextColor(on?INK:0xffffffff);
                cells[i].setSelected(on);
            }
        }
    }
}
