package vn.hgh;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** Edits a temporary normalized rectangle. Confirmation alone changes the OCR source. */
final class RoiEditor extends FrameLayout {
    interface Result { void finish(RectF selection); }
    private final RectF draft;
    private final float density;
    private final Result result;
    private final View anchor;
    private final Bitmap preview;
    private final LinearLayout commands;
    private final CanvasView canvas;
    private boolean done;
    private final boolean liveMode;

    static RectF preset(int band){
        return OcrRegion.Box.preset(band).toRectF();
    }
    static Rect pixels(RectF area,int width,int height){
        return OcrRegion.Box.fromRectF(area).toAndroidRect(width,height,OcrRegion.Box.fullFrame());
    }
    RoiEditor(Context context,RectF source,View anchor,Bitmap preview,Result callback){
        super(context);
        this.anchor=anchor;this.preview=preview;this.result=callback;
        this.liveMode=(preview==null&&anchor!=null);
        draft=new RectF(source);density=getResources().getDisplayMetrics().density;
        if(!liveMode)setClickable(true);
        if(preview!=null)setBackgroundColor(0xff111014);
        canvas=new CanvasView(context);
        canvas.setContentDescription("Vùng quét tùy chỉnh");
        addView(canvas,new LayoutParams(-1,-1));
        commands=new LinearLayout(context);
        commands.setGravity(Gravity.CENTER_VERTICAL);
        commands.setBackgroundColor(0xef211f20);
        commands.setPadding(dp(6),0,dp(6),0);
        commands.setClickable(true);
        Button cancel=command("Hủy",false), reset=command("Đặt lại",false), apply=command("Xong",true);
        cancel.setOnClickListener(v->finish(false));
        reset.setOnClickListener(v->{draft.set(OcrRegion.Box.defaultBottom().toRectF());moveToolbar();canvas.invalidate();});
        apply.setOnClickListener(v->finish(true));
        TextView help=new TextView(context);
        help.setText("Kéo khung để di chuyển\nKéo góc để đổi cỡ");
        help.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        help.setTextSize(12);help.setGravity(Gravity.CENTER);help.setTextColor(0xffe8cb93);
        help.setMaxLines(2);
        commands.addView(cancel,new LinearLayout.LayoutParams(dp(56),dp(46)));
        LinearLayout.LayoutParams rlp=new LinearLayout.LayoutParams(dp(64),dp(46));rlp.leftMargin=dp(4);
        commands.addView(reset,rlp);
        commands.addView(help,new LinearLayout.LayoutParams(0,-2,1));
        commands.addView(apply,new LinearLayout.LayoutParams(dp(64),dp(46)));
        addView(commands,new LayoutParams(-1,dp(58),Gravity.TOP));
        moveToolbar();
    }
    private Button command(String title,boolean active){
        Button b=new Button(getContext());
        b.setText(title);b.setTextSize(14);b.setAllCaps(false);b.setPadding(0,0,0,0);
        b.setTextColor(active?0xff16120b:0xfff4f2ed);
        GradientDrawable surface=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            active?new int[]{0xffffdfa0,0xfff6a152}:new int[]{0xff403d3e,0xff313032});
        surface.setCornerRadius(dp(22));b.setBackground(surface);
        return b;
    }
    private int dp(int value){return Math.round(value*density);}
    private void moveToolbar(){
        LayoutParams lp=(LayoutParams)commands.getLayoutParams();
        lp.gravity=draft.centerY()>=.5f?Gravity.TOP:Gravity.BOTTOM;
        commands.setLayoutParams(lp);
    }
    private void finish(boolean save){
        if(done)return;
        done=true;
        result.finish(save?new RectF(draft):null);
    }
    void cancel(){finish(false);}

    private final class CanvasView extends View {
        final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final RectF area=new RectF(),box=new RectF(),before=new RectF();
        final int[] origin=new int[2],here=new int[2];
        float downX,downY;
        int horizontal,vertical;
        boolean dragging;
        CanvasView(Context c){super(c);}
        protected void onDraw(Canvas c){
            if(anchor!=null){
                anchor.getLocationInWindow(origin);
                getLocationInWindow(here);
                float x=origin[0]-here[0],y=origin[1]-here[1];
                area.set(x,y,x+anchor.getWidth(),y+anchor.getHeight());
            }else if(preview!=null){
                float scale=Math.min((float)getWidth()/preview.getWidth(),(float)getHeight()/preview.getHeight());
                float w=preview.getWidth()*scale,h=preview.getHeight()*scale;
                area.set(0,0,w,h);area.offset((getWidth()-w)/2,(getHeight()-h)/2);
                ink.setColor(Color.WHITE);c.drawBitmap(preview,null,area,ink);
            }else{
                area.set(0,0,getWidth(),getHeight());
            }
            box.set(area.left+draft.left*area.width(),area.top+draft.top*area.height(),
                    area.left+draft.right*area.width(),area.top+draft.bottom*area.height());
            c.save();c.clipOutRect(box);c.drawColor(liveMode?0x44050409:0x9d050409);c.restore();
            ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(2*density);ink.setColor(0xffe8cb93);
            c.drawRoundRect(box,dp(5),dp(5),ink);
            ink.setStyle(Paint.Style.FILL);
            for(int corner=0;corner<4;corner++){
                float x=(corner&1)==0?box.left:box.right;
                float y=(corner&2)==0?box.top:box.bottom;
                ink.setColor(0xffffd48f);c.drawCircle(x,y,dp(corner==3?11:6),ink);
                ink.setColor(0xfffffcf8);c.drawCircle(x,y,dp(corner==3?8:4),ink);
            }
        }
        private float clamp(float x,float lo,float hi){return Math.max(lo,Math.min(hi,x));}
        public boolean onTouchEvent(MotionEvent e){
            if(area.isEmpty())return !liveMode;
            float x=e.getX(),y=e.getY();
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    float hit=dp(20);
                    dragging=x>=box.left-hit&&x<=box.right+hit&&y>=box.top-hit&&y<=box.bottom+hit;
                    if(!dragging)return !liveMode;
                    float hx=Math.min(hit,box.width()/3),hy=Math.min(hit,box.height()/3);
                    horizontal=x<box.left+hx?-1:x>box.right-hx?1:0;
                    vertical=y<box.top+hy?-1:y>box.bottom-hy?1:0;
                    before.set(draft);downX=x;downY=y;return true;
                case MotionEvent.ACTION_MOVE:
                    if(!dragging)return !liveMode;
                    float dx=(x-downX)/area.width(),dy=(y-downY)/area.height();
                    float mw=Math.min(before.width(),Math.max(.035f,dp(36)/area.width()));
                    float mh=Math.min(before.height(),Math.max(.035f,dp(30)/area.height()));
                    if(horizontal==0&&vertical==0){
                        draft.set(before);
                        draft.offset(clamp(dx,-before.left,1-before.right),clamp(dy,-before.top,1-before.bottom));
                    }else{
                        if(horizontal<0)draft.left=clamp(before.left+dx,0,before.right-mw);
                        if(horizontal>0)draft.right=clamp(before.right+dx,before.left+mw,1);
                        if(vertical<0)draft.top=clamp(before.top+dy,0,before.bottom-mh);
                        if(vertical>0)draft.bottom=clamp(before.bottom+dy,before.top+mh,1);
                    }
                    invalidate();return true;
                case MotionEvent.ACTION_CANCEL:
                    if(dragging)draft.set(before);
                    invalidate();
                    break;
                case MotionEvent.ACTION_UP:moveToolbar();break;
            }
            boolean handled=dragging||!liveMode;
            dragging=false;return handled;
        }
    }
}
