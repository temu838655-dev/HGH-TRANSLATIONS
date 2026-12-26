package vn.hgh;

import android.app.Activity;
import android.app.Dialog;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

final class PairWelcome {
    static final String LINE="Đã kết nối thành công";
    private TextToSpeech voice;
    private final Dialog dialog;

    PairWelcome(Activity owner, Runnable done){
        float d=owner.getResources().getDisplayMetrics().density;
        dialog=new Dialog(owner,android.R.style.Theme_Material_Dialog_NoActionBar);
        LinearLayout card=new LinearLayout(owner);
        card.setGravity(Gravity.CENTER);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(d*16);
        card.setPadding(pad,pad,pad,pad);
        android.graphics.drawable.GradientDrawable glass=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xf5365879,0xf3192740,0xf4111625});
        glass.setCornerRadius(28*d);
        glass.setStroke(Math.round(d),0x99afedff);
        card.setBackground(glass);
        ImageView friend=GlassPanel.icon(owner,R.drawable.wave0,Math.round(Math.min(160*d,owner.getResources().getDisplayMetrics().heightPixels*.40f)));
        card.addView(friend);
        TextView text=new TextView(owner);
        text.setText(LINE);text.setTextColor(0xffffe3a5);text.setTextSize(18);text.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        text.setGravity(Gravity.CENTER);text.setMaxWidth(Math.round(265*d));text.setPadding(0,pad/2,0,0);
        card.addView(text,LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT);
        dialog.setContentView(card);
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        card.setOnClickListener(v->dialog.dismiss());
        Runnable hide=()->{
            if(!owner.isDestroyed()&&dialog.isShowing()&&card.isAttachedToWindow())dialog.dismiss();
        };
        android.graphics.drawable.AnimationDrawable wave=new android.graphics.drawable.AnimationDrawable();
        dialog.setOnDismissListener(v->{
            card.removeCallbacks(hide);
            friend.animate().cancel();wave.stop();
            if(voice!=null){voice.stop();voice.shutdown();voice=null;}
            if(!owner.isFinishing()&&!owner.isDestroyed())done.run();
        });
        dialog.show();
        int width=Math.min(Math.round(309*d),owner.getResources().getDisplayMetrics().widthPixels-pad);
        dialog.getWindow().setLayout(width,LinearLayout.LayoutParams.WRAP_CONTENT);
        if(android.animation.ValueAnimator.areAnimatorsEnabled()){
            int[] frames={R.drawable.wave0,R.drawable.wave1,R.drawable.wave2,R.drawable.wave3,
                R.drawable.wave4,R.drawable.wave5,R.drawable.wave6};
            for(int index:new int[]{0,1,2,3,4,5,6,5,4,3,2,1})
                wave.addFrame(owner.getDrawable(frames[index]),index==0||index==6?85:44);
            wave.setOneShot(false);
            friend.animate().rotation(360).setDuration(780).setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(()->{
                    if(dialog.isShowing()&&card.isAttachedToWindow()){
                        friend.setImageDrawable(wave);
                        wave.start();
                    }
                }).start();
        }
        card.postDelayed(hide,4300);
        try {
            voice=new TextToSpeech(owner.getApplicationContext(),result->card.post(()->{
                if(owner.isFinishing()||owner.isDestroyed()||!dialog.isShowing()||voice==null||result!=TextToSpeech.SUCCESS)return;
                try {
                    if(voice.setLanguage(Locale.forLanguageTag("vi-VN"))<0)return;
                    voice.setPitch(1.17f);
                    voice.speak(LINE,TextToSpeech.QUEUE_FLUSH,null,"pair-welcome");
                } catch(RuntimeException ignored) {}
            }));
        } catch(RuntimeException ignored) {}
    }
    void close(){if(dialog.isShowing())dialog.dismiss();}
}
