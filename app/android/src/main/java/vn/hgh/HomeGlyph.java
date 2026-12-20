package vn.hgh;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** A 24-unit icon family used at every density, independent of the installed fonts. */
final class HomeGlyph extends View {
    private final String name;
    private final Paint stroke=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    HomeGlyph(Context c,String name,int tint){
        super(c);
        this.name=name;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.65f);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(tint);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private void line(Canvas c,float... points){
        path.reset();
        path.moveTo(points[0],points[1]);
        for(int i=2;i<points.length;i+=2)path.lineTo(points[i],points[i+1]);
        c.drawPath(path,stroke);
    }
    @Override protected void onDraw(Canvas c){
        c.save();
        c.scale(getWidth()/24f,getHeight()/24f);
        switch(name){
        case "settings":
            c.drawCircle(12,12,3,stroke);
            c.drawCircle(12,12,7,stroke);
            for(int i=0;i<8;i++){line(c,12,2,12,4);c.rotate(45,12,12);}
            break;
        case "arrow":line(c,9,6,15,12,9,18);break;
        case "voice":
            c.drawRoundRect(9,2,15,14,3,3,stroke);
            c.drawArc(5,4,19,18,0,180,false,stroke);
            line(c,12,18,12,22);line(c,9,22,15,22);
            line(c,2,10,2,13);line(c,22,10,22,13);break;
        case "games":
            line(c,2,18,2,5,9,5,11,7,21,7,21,10);
            line(c,2,19,5,10,22,10,19,19,2,19);break;
        case "scan":
            c.drawArc(0,5,24,29,225,90,false,stroke);
            c.drawArc(5,10,19,24,225,90,false,stroke);
            c.drawCircle(12,17,1.5f,stroke);break;
        case "engine":
            line(c,2,6,13,6);line(c,7.5f,3,7.5f,6);
            path.reset();path.moveTo(11,6);path.quadTo(11,13,3,16);c.drawPath(path,stroke);
            line(c,5,9,10,14);line(c,12,21,17,9,22,21);line(c,14,17,20,17);break;
        case "captions":
            c.drawRoundRect(2,4,22,20,4,4,stroke);
            line(c,6,11,9,11);line(c,13,11,18,11);line(c,6,15,18,15);break;
        case "video":
        case "tv":
            c.drawRoundRect(2,4,22,17,3,3,stroke);
            if(name.equals("video")){
                line(c,10,8,15,10.5f,10,13,10,8);
            }else{
                line(c,12,17,12,21);line(c,8,21,16,21);
            }
            break;
        case "profile":
            c.drawCircle(12,7,4,stroke);
            c.drawArc(4,14,20,28,180,180,false,stroke);break;
        case "gamepad":
            path.reset();path.moveTo(8,6);path.lineTo(16,6);
            path.cubicTo(21,5,21,12,22,16);
            path.cubicTo(22,21,18,19,16,16);path.lineTo(8,16);
            path.cubicTo(6,19,2,21,2,16);
            path.cubicTo(3,12,3,5,8,6);c.drawPath(path,stroke);
            line(c,6,11,10,11);line(c,8,9,8,13);
            c.drawCircle(15,12,.45f,stroke);c.drawCircle(18,10,.45f,stroke);break;
        case "xbox":
            c.drawCircle(12,12,9.5f,stroke);
            path.reset();path.moveTo(5,18);path.quadTo(10,9,18,5);
            path.moveTo(19,18);path.quadTo(14,9,6,5);c.drawPath(path,stroke);break;
        case "image":
            c.drawRoundRect(3,3,21,21,3,3,stroke);
            c.drawCircle(8,8,1.3f,stroke);
            line(c,3,17,8,13,11,16,16,10,21,15);break;
        }
        c.restore();
    }
}
