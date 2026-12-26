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
    static final String LINE="Chào mừng bạn đã kết nối thành công";
    private TextToSpeech voice;
    private final Dialog dialog;

    PairWelcome(Activity owner, Runnable done){
        float d=owner.getResources().getDisplayMetrics().density;
        dialog=new Dialog(owner,android.R.style.Theme_Material_Dialog_NoActionBar);
        LinearLayout card=new LinearLayout(owner);
        card.setGravity(Gravity.CENTER);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(d*22);
        card.setPadding(pad,pad,pad,pad);
        card.setBackground(GlassPanel.pane(pad,true));
        ImageView friend=GlassPanel.icon(owner,R.drawable.pal7,Math.round(108*d));
        card.addView(friend);
        TextView text=new TextView(owner);
        text.setText(LINE);text.setTextColor(0xffffdf9f);text.setTextSize(20);
        text.setGravity(Gravity.CENTER);text.setMaxWidth(Math.round(265*d));text.setPadding(0,pad/2,0,0);
        card.addView(text,LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT);
        dialog.setContentView(card);
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        card.setOnClickListener(v->dialog.dismiss());
        Runnable hide=()->{
            if(!owner.isDestroyed()&&dialog.isShowing()&&card.isAttachedToWindow())dialog.dismiss();
        };
        dialog.setOnDismissListener(v->{
            card.removeCallbacks(hide);
            friend.animate().cancel();
            if(voice!=null){voice.stop();voice.shutdown();voice=null;}
            if(!owner.isFinishing()&&!owner.isDestroyed())done.run();
        });
        dialog.show();
        int width=Math.min(Math.round(309*d),owner.getResources().getDisplayMetrics().widthPixels-pad);
        dialog.getWindow().setLayout(width,LinearLayout.LayoutParams.WRAP_CONTENT);
        if(android.animation.ValueAnimator.areAnimatorsEnabled())
            friend.animate().rotation(360).setDuration(1000).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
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
