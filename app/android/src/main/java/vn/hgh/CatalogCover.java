package vn.hgh;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Smooth, high-clarity poster cover with bounded memory cache and soft fade-in. */
final class CatalogCover extends FrameLayout {
    private static final ThreadPoolExecutor workers=new ThreadPoolExecutor(
        3,3,20,TimeUnit.SECONDS,new ArrayBlockingQueue<>(24),new ThreadPoolExecutor.DiscardOldestPolicy());
    // Offline covers must not wait behind network retries on a weak connection.
    private static final ThreadPoolExecutor offline=new ThreadPoolExecutor(
        2,2,20,TimeUnit.SECONDS,new ArrayBlockingQueue<>(24),new ThreadPoolExecutor.DiscardOldestPolicy());
    private static final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(18*1024*1024){
        protected int sizeOf(String key,Bitmap value){return value.getAllocationByteCount();}
    };
    private static final DecelerateInterpolator SMOOTH=new DecelerateInterpolator(1.6f);
    private final ImageView image;
    private final View sheen;
    private final TextView initials;
    private volatile String key;
    private String description;

    CatalogCover(Context context){
        super(context);
        float d=context.getResources().getDisplayMetrics().density;
        initials=new TextView(context);
        initials.setTextColor(0xfff5dfb2);
        initials.setTextSize(26);
        initials.setLetterSpacing(0.06f);
        initials.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        initials.setGravity(Gravity.CENTER);
        addView(initials,new LayoutParams(-1,-1));

        image=new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(image,new LayoutParams(-1,-1));

        // Soft ambient top sheen + subtle bottom vignette + hairline gold glass border
        sheen=new View(context);
        GradientDrawable glass=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x30ffffff,0x00ffffff,0x00000000,0x4409080c});
        glass.setCornerRadius(10*d);
        glass.setStroke(Math.max(1,Math.round(0.9f*d)),0x38f2d8a2);
        sheen.setBackground(glass);
        addView(sheen,new LayoutParams(-1,-1));

        // A narrow reflective spine keeps the original cover legible.
        View spine=new View(context);
        spine.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{0x95050815,0xc2a0c5f8,0x95090914,0x33ffffff,0x00ffffff}));
        addView(spine,new LayoutParams(Math.round(9*d),-1,Gravity.START));
        setOutlineProvider(new android.view.ViewOutlineProvider(){
            @Override public void getOutline(View v,android.graphics.Outline o){
                o.setRoundRect(0,0,v.getWidth(),v.getHeight(),10*d);
            }
        });
        setClipToOutline(true);
        setElevation(6*d);
    }
    void bind(String title,JSONObject entry){
        int[][] palettes={
            {0xff284654,0xff131922},
            {0xff5e2f2d,0xff1a1216},
            {0xff3f2e59,0xff151220},
            {0xff604726,0xff191410},
            {0xff253b5e,0xff101622},
            {0xff244c44,0xff101c1a}
        };
        int[] pair=palettes[Math.floorMod(title.hashCode(),palettes.length)];
        GradientDrawable background=new GradientDrawable(GradientDrawable.Orientation.TL_BR,pair);
        float density=getResources().getDisplayMetrics().density;
        background.setCornerRadius(10*density);
        setBackground(background);
        StringBuilder letters=new StringBuilder();
        for(String word:title.split("\\s+")){
            if(!word.isEmpty())letters.appendCodePoint(Character.toUpperCase(word.codePointAt(0)));
            if(letters.length()>=2)break;
        }
        initials.setText(letters);
        initials.setVisibility(VISIBLE);
        image.animate().cancel();
        image.setAlpha(1f);
        image.setImageDrawable(null);
        image.setContentDescription(null);
        description="Ảnh bìa "+title;
        key=null;
        if(entry==null)return;
        String file=entry.optString("file",""),url=entry.optString("image",""),wiki=entry.optString("wiki","");
        String target=!file.isEmpty()?file:!url.isEmpty()?url:wiki;
        if(target.isEmpty())return;
        key=target;
        Bitmap hit=cache.get(target);
        if(hit!=null){show(hit,false);return;}
        WeakReference<CatalogCover> ref=new WeakReference<>(this);
        Context app=getContext().getApplicationContext();
        (file.isEmpty()?workers:offline).execute(()->{
            CatalogCover before=ref.get();
            if(before==null||!target.equals(before.key))return;
            Bitmap loaded=cache.get(target);
            if(loaded==null){
                loaded=load(app,file,url,wiki);
                if(loaded==null)return;
                cache.put(target,loaded);
            }
            Bitmap result=loaded;
            CatalogCover after=ref.get();
            if(after!=null)after.post(()->{if(target.equals(after.key))after.show(result,true);});
        });
    }
    private void show(Bitmap bitmap,boolean animate){
        initials.setVisibility(GONE);
        image.setImageBitmap(bitmap);
        image.setContentDescription(description);
        if(animate){
            image.animate().cancel();
            image.setAlpha(0f);
            image.animate().alpha(1f).setDuration(220).setInterpolator(SMOOTH).start();
        }else{
            image.setAlpha(1f);
        }
    }
    private static Bitmap load(Context context,String file,String url,String wiki){
        if(file.matches("[A-Za-z0-9_.-]{1,128}")){
            try(InputStream in=context.getAssets().open("covers/"+file)){
                Bitmap local=decode(bytes(in,2*1024*1024));
                if(local!=null)return local;
            }catch(Exception ignored){}
        }
        if(!url.isEmpty()){
            try{
                Bitmap image=decode(fetch(url,2*1024*1024));
                if(image!=null)return image;
            }catch(IOException ignored){}
        }
        try{
            if(!wiki.isEmpty()){
                byte[] response=fetch("https://en.wikipedia.org/api/rest_v1/page/summary/"+Uri.encode(wiki),131072);
                url=new JSONObject(new String(response,java.nio.charset.StandardCharsets.UTF_8))
                        .getJSONObject("thumbnail").getString("source");
                String host=new URL(url).getHost();
                if(!"upload.wikimedia.org".equals(host)&&!"thumb.wikimedia.org".equals(host))return null;
                return decode(fetch(url,2*1024*1024));
            }
            return null;
        }catch(Exception ignored){return null;}
    }
    private static Bitmap decode(byte[] data){
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(data,0,data.length,options);
        if(options.outHeight<=0||options.outWidth<=0||options.outHeight>8192||options.outWidth>8192)return null;
        options.inJustDecodeBounds=false;
        options.inSampleSize=1;
        while(Math.max(options.outHeight,options.outWidth)/options.inSampleSize>768)options.inSampleSize*=2;
        return BitmapFactory.decodeByteArray(data,0,data.length,options);
    }
    private static byte[] fetch(String address,int max)throws IOException{
        URL url=new URL(address);
        if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null)throw new IOException();
        HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();
        try{
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent","HGHTranslator/0.2 (https://github.com/temu838655-dev/HGH-TRANSLATIONS; catalog metadata)");
            connection.setConnectTimeout(2500);
            connection.setReadTimeout(3500);
            if(connection.getResponseCode()!=200||connection.getContentLengthLong()>max)throw new IOException();
            try(InputStream in=connection.getInputStream()){return bytes(in,max);}
        }finally{connection.disconnect();}
    }
    private static byte[] bytes(InputStream in,int max)throws IOException{
        ByteArrayOutputStream result=new ByteArrayOutputStream();
        byte[] block=new byte[8192];
        int n;
        while((n=in.read(block))!=-1){
            if(result.size()+n>max)throw new IOException();
            result.write(block,0,n);
        }
        return result.toByteArray();
    }
}
