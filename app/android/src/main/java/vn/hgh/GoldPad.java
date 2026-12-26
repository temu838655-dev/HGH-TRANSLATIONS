package vn.hgh;

import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** The physical controller path remains independent of this multi-touch surface. */
final class GoldPad extends FrameLayout {
    private static final int GOLD=0xffffcd79;
    private final Play owner;
    private final float dp;
    private final int layoutMode;
    private Shader base;
    private final float buttonScale;
    private final View[] keys=new View[18];
    private final Stick left,right;
    private static final int[] TRAY={13,14,12};
    private static final float[] DX={0,1,-1,0,-1,1,0,0},DY={1,0,0,-1,0,0,-1,1};
    private final RadialGradient halo=new RadialGradient(0,0,1,
        new int[]{0xee15141b,0xcc030309,0xe8302e38,0xa1d8ad74},
        new float[]{0,.91f,.978f,1},Shader.TileMode.CLAMP);
    private float radius,cx,cy;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String[] names={"×","○","□","△","‹","›","⌃","⌄","L1","R1","L3","R3","☰","❐","•••","PS","L2","R2"};
    private final String[] descriptions={"Cross","Circle","Square","Triangle","Trái","Phải","Lên","Xuống","L1","R1","L3","R3","Menu","Share","Touchpad","PS","L2","R2"};

    GoldPad(Play owner){
        super(owner);
        this.owner=owner;
        layoutMode=SettingsPanel.prefs(owner).getInt("connect.padLayout",0);
        int size=SettingsPanel.prefs(owner).getInt("connect.padSize",0);
        buttonScale=size==1?.80f:size==2?1f:.92f;
        dp=getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setMotionEventSplittingEnabled(true);
        for(int index=0;index<keys.length;index++){
            final int bit=index;
            Button key=key(owner,names[index],index<8?25:13,index==15);
            if(index<4)key.setTextColor(new int[]{0xff59bfff,0xffff7486,0xffff83ee,0xff5dece8}[index]);
            key.setAutoSizeTextTypeUniformWithConfiguration(9,index<8?25:13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            key.setContentDescription(descriptions[index]);
            key.setOnTouchListener((v,event)->{
                int eventType=event.getActionMasked();
                if(eventType==MotionEvent.ACTION_DOWN||eventType==MotionEvent.ACTION_UP||eventType==MotionEvent.ACTION_CANCEL){
                    boolean on=eventType==MotionEvent.ACTION_DOWN;
                    v.setPressed(on);
                    if(on)v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    if(bit==16)owner.tl=on?255:0;
                    else if(bit==17)owner.tr=on?255:0;
                    else if(on)owner.touch|=1<<bit;
                    else owner.touch&=~(1<<bit);
                }
                return true;
            });
            keys[index]=key;
            addView(key);
        }
        left=new Stick(true);
        right=new Stick(false);
        addView(left);addView(right);
    }

    static GradientDrawable shell(float dp,boolean primary){
        GradientDrawable shape=new GradientDrawable(GradientDrawable.Orientation.TL_BR,primary?
            new int[]{0xffffedb1,0xffffc86d,0xffe58c31}:new int[]{0xf3323039,0xf0111118,0xe3222026});
        shape.setCornerRadius((primary?24:16)*dp);
        shape.setStroke(Math.max(1,(int)dp),primary?0xffffe3ac:0xff59545c);
        return shape;
    }

    static Button key(Play activity,String label,int size,boolean primary){
        Button key=activity.button(label);
        key.setMinWidth(0);key.setMinimumWidth(0);key.setMinimumHeight(0);key.setMinHeight(0);
        key.setTextSize(size);key.setTypeface(Typeface.DEFAULT_BOLD);
        key.setTextColor(primary?0xff1b1420:0xfff6f4f7);
        key.setGravity(Gravity.CENTER);key.setIncludeFontPadding(false);
        key.setPadding(0,0,0,0);
        float dp=activity.getResources().getDisplayMetrics().density;
        StateListDrawable bg=new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed},shell(dp,true));
        bg.addState(new int[0],shell(dp,primary));
        key.setBackground(bg);
        return key;
    }

    private void position(View v,float x,float y,float width,float height){
        // A separate size factor keeps button centers and spacing stable.
        width*=buttonScale;height*=buttonScale;
        LayoutParams p=(LayoutParams)v.getLayoutParams();
        p.width=Math.max(1,Math.round(width));p.height=Math.max(1,Math.round(height));
        p.leftMargin=Math.round(x-width/2);p.topMargin=Math.round(y-height/2);
        p.gravity=Gravity.TOP|Gravity.LEFT;
    }
    @Override protected void onMeasure(int ws,int hs){
        float w=MeasureSpec.getSize(ws),h=MeasureSpec.getSize(hs);
        boolean tall=portrait;
        float s=Math.max(1,Math.min(47*dp,Math.min(w/(tall?8.75f:13.35f),h/(tall?7.95f:6.1f))));
        if(layoutMode==1)s*=.88f;
        radius=1.63f*s;
        cx=tall?w*(layoutMode==1?.216f:.242f):1.87f*s;
        cy=tall?h*.425f:h-1.91f*s;
        if(layoutMode==2)cy-=Math.min(.33f*s,Math.max(0,cy-(tall?2.85f:3.85f)*s));
        float d=1.01f*s;
        for(int i=0;i<8;i++)position(keys[i],(i<4?w-cx:cx)+d*DX[i],cy+d*DY[i],s,s);
        float shoulder=tall?.65f*s:1.72f*s;
        float outer=tall?w*.077f:.78f*s;
        float inner=tall?w*.218f:2.29f*s;
        position(keys[16],outer,shoulder,s*1.15f,s*.92f);
        position(keys[17],w-outer,shoulder,s*1.15f,s*.92f);
        position(keys[8],inner,shoulder,s*1.15f,s*.92f);
        position(keys[9],w-inner,shoulder,s*1.15f,s*.92f);
        float tray=tall?shoulder:1.72f*s;
        for(int i=0;i<3;i++)position(keys[TRAY[i]],w*.5f+(i-1)*1.04f*s,tray,s*.98f,s*.9f);
        float sx=tall?cx:4.97f*s;
        float sy=tall?h-1.51f*s:h-1.54f*s;
        if(layoutMode==2)sy-=Math.min(.42f*s,Math.max(0,tall?sy-cy-3*s:sy-4.1f*s));
        position(left,sx,sy,2.68f*s,2.68f*s);position(right,w-sx,sy,2.68f*s,2.68f*s);
        float l3=tall?w*.448f:4.97f*s;
        float l3y=tall?sy:sy-1.93f*s;
        position(keys[10],l3,l3y,s*.9f,s*.85f);position(keys[11],w-l3,l3y,s*.9f,s*.85f);
        position(keys[15],w*.5f,tall?cy+.72f*s:4.02f*s,s*1.04f,s*1.04f);
        super.onMeasure(ws,hs);
    }
    boolean portrait;

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        base=new RadialGradient(w*.5f,h*.55f,Math.max(1,w*.68f),
            new int[]{0xff4d2d15,0xff19161a,0xff09090f,0xff271d18},new float[]{0,.23f,.78f,1},Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas c){
        if(portrait){
            paint.setShader(base);c.drawRect(0,0,getWidth(),getHeight(),paint);
        }
        paint.setShader(halo);
        for(int i=0;i<2;i++){
            int save=c.save();
            c.translate(i==0?cx:getWidth()-cx,cy);
            c.scale(radius,radius);
            c.drawCircle(0,0,1,paint);
            c.restoreToCount(save);
        }
        paint.setShader(null);
    }

    void reset(){
        owner.touch=owner.slx=owner.sly=owner.srx=owner.sry=owner.tl=owner.tr=0;
        for(View key:keys)key.setPressed(false);
        left.center();right.center();
    }

    private final class Stick extends View {
        private final boolean first;
        float dx,dy;
        private Shader ring,knob;
        Stick(boolean first){
            super(GoldPad.this.owner);this.first=first;
            setContentDescription(first?"Cần trái":"Cần phải");
        }
        void center(){dx=dy=0;invalidate();}
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
            float r=Math.max(1,w/2f);
            ring=new RadialGradient(r,r,r,new int[]{0xfc050508,0xee110e0b,0xffde7218,GOLD,0xbc854715,0xec10101a,0xff49464b},
                new float[]{0,.64f,.70f,.735f,.78f,.97f,1},Shader.TileMode.CLAMP);
            knob=new RadialGradient(-.14f*r,-.21f*r,.76f*r,new int[]{0xff48454d,0xff17171d,0xff09090c,0xff81776c},
                new float[]{0,.63f,.9f,1},Shader.TileMode.CLAMP);
        }
        @Override protected void onDraw(Canvas c){
            float r=getWidth()/2f;
            paint.setShader(ring);c.drawCircle(r,r,r,paint);
            c.save();c.translate(r+dx*r*.42f,r+dy*r*.42f);
            paint.setShader(knob);c.drawCircle(0,0,r*.595f,paint);
            paint.setShader(null);c.restore();
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_CANCEL||a==MotionEvent.ACTION_UP)dx=dy=0;
            else{
                dx=e.getX()*2/getWidth()-1;dy=e.getY()*2/getHeight()-1;
                float scale=(float)Math.max(1,Math.hypot(dx,dy));dx/=scale;dy/=scale;
            }
            if(first){owner.slx=(int)(dx*32767);owner.sly=(int)(dy*32767);}
            else{owner.srx=(int)(dx*32767);owner.sry=(int)(dy*32767);}
            invalidate();return true;
        }
    }
}
