package vn.hgh;

import android.content.Context;
import android.graphics.drawable.*;
import android.widget.ImageView;

final class GlassPanel {
    static Drawable backdrop(Context context) {
        GradientDrawable tint = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x6609070b,0xc30b0a10,0xe60b0a10});
        return new LayerDrawable(new Drawable[]{context.getDrawable(R.drawable.hghbackdrop),tint});
    }

    static GradientDrawable pane(int radius, boolean active) {
        GradientDrawable shape = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            active ? new int[]{0xe2694c32,0xe43d3026,0xef292221}
                   : new int[]{0xe33d3940,0xdc24232c,0xe8191821});
        shape.setCornerRadius(radius);
        shape.setStroke(1,active?0xeaffd693:0x62ffdbac);
        return shape;
    }

    static ImageView icon(Context context,int resource,int size){
        ImageView image=new ImageView(context);
        image.setImageResource(resource);
        image.setLayoutParams(new android.widget.LinearLayout.LayoutParams(size,size));
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return image;
    }
}
