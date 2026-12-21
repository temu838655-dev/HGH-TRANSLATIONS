package vn.hgh;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.util.LruCache;
import android.view.Gravity;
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

/** Bound work and pixel memory even during a fast scroll through a large list. */
final class CatalogCover extends FrameLayout {
    private static final ThreadPoolExecutor workers=new ThreadPoolExecutor(
        3,3,20,TimeUnit.SECONDS,new ArrayBlockingQueue<>(20),new ThreadPoolExecutor.DiscardOldestPolicy());
    // Offline covers must not wait behind network retries on a weak connection.
    private static final ThreadPoolExecutor offline=new ThreadPoolExecutor(
        1,1,20,TimeUnit.SECONDS,new ArrayBlockingQueue<>(20),new ThreadPoolExecutor.DiscardOldestPolicy());
    private static final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(8*1024*1024){
        protected int sizeOf(String key,Bitmap value){return value.getAllocationByteCount();}
    };
    private final ImageView image;
    private final TextView initials;
    private volatile String key;
    private String description;

    CatalogCover(Context context){
        super(context);
        initials=new TextView(context);
        initials.setTextColor(0xffffe5b5);
        initials.setTextSize(21);
        initials.setTypeface(Typeface.DEFAULT_BOLD);
        initials.setGravity(Gravity.CENTER);
        addView(initials,new LayoutParams(-1,-1));
        image=new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(image,new LayoutParams(-1,-1));
        setClipToOutline(true);
    }
    void bind(String title,JSONObject entry){
        int[] palette={0xff2f5863,0xff803e35,0xff513e68,0xff806031,0xff304b71};
        GradientDrawable background=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{palette[Math.floorMod(title.hashCode(),palette.length)],0xff171520});
        float density=getResources().getDisplayMetrics().density;
        background.setCornerRadius(9*density);
        setBackground(background);
        StringBuilder letters=new StringBuilder();
        for(String word:title.split("\\s+")){
            if(!word.isEmpty())letters.appendCodePoint(Character.toUpperCase(word.codePointAt(0)));
            if(letters.length()>=2)break;
        }
        initials.setText(letters);
        initials.setVisibility(VISIBLE);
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
        if(hit!=null){show(hit);return;}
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
            if(after!=null)after.post(()->{if(target.equals(after.key))after.show(result);});
        });
    }
    private void show(Bitmap bitmap){
        initials.setVisibility(GONE);
        image.setImageBitmap(bitmap);
        image.setContentDescription(description);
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
        while(Math.max(options.outHeight,options.outWidth)/options.inSampleSize>512)options.inSampleSize*=2;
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
