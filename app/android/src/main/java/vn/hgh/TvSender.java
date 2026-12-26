package vn.hgh;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import org.json.JSONObject;

/** A foreground app's ephemeral IPv4 Wi-Fi listener. No saved client or account. */
final class TvSender {
    private static volatile TvSender running;
    static boolean paired(){
        TvSender tv=running;
        if(tv==null)return false;
        synchronized(tv.session){
            tv.session.expire(SystemClock.elapsedRealtime());
            return tv.session.approved;
        }
    }
    private static volatile boolean starting;
    private static volatile String notice="";
    private final ServerSocket server;
    private final String url;
    private final byte[] page;
    private final Session session;
    private final LinkAddress address;

    private TvSender(Context app,LinkAddress address)throws IOException{
        this.address=address;
        SharedPreferences prefs=SettingsPanel.prefs(app);
        session=new Session(line->payload(prefs,line));
        try(InputStream in=app.getAssets().open("tv-pair.html")){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] bytes=new byte[8192];
            int len;
            while((len=in.read(bytes))!=-1)out.write(bytes,0,len);
            page=out.toByteArray();
        }
        server=new ServerSocket(0,24,address.getAddress());
        url="http://"+address.getAddress().getHostAddress()+":"+server.getLocalPort();
    }

    private static final int TV_BG=0xff252426, TV_CARD=0xff322f2e, TV_BORDER=0x49ffda98,
            TV_GOLD=0xffffc680, TV_GOLD_LIGHT=0xffffdfa0, TV_GOLD_DEEP=0xffefa054,
            TV_INK=0xff16120b, TV_TEXT=0xfff4f2ed, TV_SUB=0xffc4bfba, TV_OK=0xff34c77b;

    private static android.graphics.drawable.GradientDrawable cardBg(Activity owner,int color,int stroke,float radiusDp){
        float d=owner.getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(radiusDp*d);
        bg.setStroke(Math.max(1,Math.round(0.75f*d)),stroke);
        return bg;
    }
    private static android.graphics.drawable.GradientDrawable goldBg(Activity owner,float radiusDp){
        float d=owner.getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{TV_GOLD_LIGHT,TV_GOLD,TV_GOLD_DEEP});
        bg.setCornerRadius(radiusDp*d);
        return bg;
    }
    private static int px(Activity owner,float dp){return Math.round(dp*owner.getResources().getDisplayMetrics().density);}
    private static android.widget.LinearLayout numberedStep(Activity owner,String num,String text){
        LinearLayout row=new LinearLayout(owner);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.TOP);
        row.setPadding(0,px(owner,6),0,px(owner,6));
        TextView badge=new TextView(owner);
        badge.setText(num);
        badge.setTextSize(16);
        badge.setTextColor(TV_INK);
        badge.setTypeface(null,android.graphics.Typeface.BOLD);
        badge.setGravity(android.view.Gravity.CENTER);
        badge.setBackground(goldBg(owner,12));
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(px(owner,32),px(owner,32));
        bp.rightMargin=px(owner,10);bp.topMargin=px(owner,1);
        row.addView(badge,bp);
        TextView body=new TextView(owner);
        body.setText(text);
        body.setTextSize(17);
        body.setTextColor(TV_TEXT);
        body.setLineSpacing(px(owner,2),1f);
        row.addView(body,new LinearLayout.LayoutParams(0,-2,1));
        return row;
    }
    private static Button primaryBtn(Activity owner,LinearLayout group,String label){
        Button b=new Button(owner);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(18);
        b.setTextColor(TV_INK);
        b.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        b.setBackground(goldBg(owner,12));
        b.setMinimumHeight(px(owner,48));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=px(owner,10);
        group.addView(b,lp);
        return b;
    }
    private static Button secondaryBtn(Activity owner,LinearLayout group,String label){
        Button b=new Button(owner);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(17);
        b.setTextColor(TV_TEXT);
        b.setBackground(cardBg(owner,TV_CARD,TV_BORDER,12));
        b.setMinimumHeight(px(owner,44));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=px(owner,8);
        group.addView(b,lp);
        return b;
    }

    static void settings(Activity owner,LinearLayout container){
        SharedPreferences prefs=SettingsPanel.prefs(owner);
        // 0 = Google TV / Android TV, 1 = LG webOS, 2 = Samsung Tizen
        final int[] selectedBrand={Math.max(0,Math.min(2,prefs.getInt("tvBrand",0)))};
        final int[] currentStep={running==null?0:2};

        LinearLayout stateCard=new LinearLayout(owner);
        stateCard.setOrientation(LinearLayout.VERTICAL);
        stateCard.setPadding(px(owner,14),px(owner,12),px(owner,14),px(owner,12));
        stateCard.setBackground(cardBg(owner,TV_BG,TV_BORDER,14));
        TextView stateTitle=new TextView(owner);
        stateTitle.setText("Trạng thái");stateTitle.setTextColor(TV_GOLD);stateTitle.setTextSize(16);
        stateCard.addView(stateTitle);
        TextView state=new TextView(owner);state.setTextSize(18);state.setTextColor(TV_SUB);
        state.setPadding(0,px(owner,4),0,0);
        stateCard.addView(state);
        container.addView(stateCard,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout tabs=new LinearLayout(owner);
        LinearLayout.LayoutParams tabLp=new LinearLayout.LayoutParams(-1,-2);
        tabLp.topMargin=px(owner,12);tabLp.bottomMargin=px(owner,12);
        container.addView(tabs,tabLp);

        LinearLayout[] pages=new LinearLayout[3];
        LinearLayout[] stepTabs=new LinearLayout[3];
        TextView[] stepBadges=new TextView[3];
        TextView[] stepLabels=new TextView[3];
        String[] titles={"Hãng TV","Cài app","Kết nối"};
        for(int i=0;i<3;i++){
            pages[i]=new LinearLayout(owner);
            pages[i].setOrientation(LinearLayout.VERTICAL);
            container.addView(pages[i]);

            LinearLayout cell=new LinearLayout(owner);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(android.view.Gravity.CENTER);
            cell.setPadding(px(owner,6),px(owner,8),px(owner,6),px(owner,8));
            TextView badge=new TextView(owner);
            badge.setText(String.valueOf(i+1));
            badge.setTextSize(16);badge.setGravity(android.view.Gravity.CENTER);
            badge.setTypeface(null,android.graphics.Typeface.BOLD);
            cell.addView(badge,new LinearLayout.LayoutParams(px(owner,32),px(owner,32)));
            TextView name=new TextView(owner);
            name.setText(titles[i]);name.setTextSize(16);name.setGravity(android.view.Gravity.CENTER);
            LinearLayout.LayoutParams nl=new LinearLayout.LayoutParams(-2,-2);nl.topMargin=px(owner,4);
            cell.addView(name,nl);
            LinearLayout.LayoutParams cl=new LinearLayout.LayoutParams(0,-2,1);
            if(i>0)cl.leftMargin=px(owner,6);
            tabs.addView(cell,cl);
            stepTabs[i]=cell;stepBadges[i]=badge;stepLabels[i]=name;
        }

        // Step 1: Visual brand cards (Google TV, TV LG, TV Samsung)
        LinearLayout brandBox=new LinearLayout(owner);
        brandBox.setOrientation(LinearLayout.VERTICAL);
        brandBox.setPadding(px(owner,14),px(owner,14),px(owner,14),px(owner,14));
        brandBox.setBackground(cardBg(owner,TV_BG,TV_BORDER,14));
        TextView brandPrompt=new TextView(owner);
        brandPrompt.setText("TV nhà bạn hãng gì?");brandPrompt.setTextColor(TV_TEXT);
        brandPrompt.setTextSize(19);brandPrompt.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        brandBox.addView(brandPrompt);
        LinearLayout brandRow=new LinearLayout(owner);brandRow.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams brLp=new LinearLayout.LayoutParams(-1,-2);brLp.topMargin=px(owner,12);
        brandBox.addView(brandRow,brLp);

        String[][] brands={{"Google TV","Sony, TCL, Xiaomi"},{"TV LG","webOS"},{"TV Samsung","Tizen"}};
        LinearLayout[] brandCards=new LinearLayout[3];
        TextView[] brandTitles=new TextView[3];
        TextView[] brandSubs=new TextView[3];
        for(int i=0;i<3;i++){
            LinearLayout card=new LinearLayout(owner);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(android.view.Gravity.CENTER_VERTICAL);
            card.setPadding(px(owner,8),px(owner,14),px(owner,8),px(owner,14));
            card.setMinimumHeight(px(owner,62));
            TextView bt=new TextView(owner);
            bt.setText(brands[i][0]);bt.setTextSize(17);bt.setGravity(android.view.Gravity.CENTER);
            bt.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
            card.addView(bt,new LinearLayout.LayoutParams(0,-2,1));
            TextView bs=new TextView(owner);
            bs.setText(brands[i][1]);bs.setTextSize(16);bs.setGravity(android.view.Gravity.CENTER);
            LinearLayout.LayoutParams bsl=new LinearLayout.LayoutParams(0,-2,1);
            card.addView(bs,bsl);
            LinearLayout.LayoutParams cl=new LinearLayout.LayoutParams(-1,-2);
            if(i>0)cl.topMargin=px(owner,8);
            brandRow.addView(card,cl);
            brandCards[i]=card;brandTitles[i]=bt;brandSubs[i]=bs;
        }
        TextView wifiNote=new TextView(owner);
        wifiNote.setText("TV và điện thoại dùng chung một mạng Wi-Fi.");
        wifiNote.setTextColor(TV_SUB);wifiNote.setTextSize(16);
        wifiNote.setPadding(0,px(owner,12),0,0);
        brandBox.addView(wifiNote);
        pages[0].addView(brandBox);

        // Step 2: Brand-specific app install guide (matching user screenshots)
        LinearLayout installCard=new LinearLayout(owner);
        installCard.setOrientation(LinearLayout.VERTICAL);
        pages[1].addView(installCard);

        final Runnable[] showStepRef={null};
        Runnable renderBrand=()->{
            int b=selectedBrand[0];
            for(int i=0;i<3;i++){
                boolean active=i==b;
                brandCards[i].setBackground(active?goldBg(owner,12):cardBg(owner,TV_CARD,TV_BORDER,12));
                brandTitles[i].setTextColor(active?TV_INK:TV_TEXT);
                brandSubs[i].setTextColor(active?0xff3a2a12:TV_SUB);
            }
            installCard.removeAllViews();

            LinearLayout prepCard=new LinearLayout(owner);
            prepCard.setOrientation(LinearLayout.VERTICAL);
            prepCard.setPadding(px(owner,14),px(owner,14),px(owner,14),px(owner,14));
            prepCard.setBackground(cardBg(owner,TV_BG,TV_BORDER,14));
            TextView heading=new TextView(owner);
            heading.setText(b==2?"Chuẩn bị trên TV (làm một lần)":"Cài app HGH TV ("+brands[b][0]+")");
            heading.setTextColor(TV_TEXT);heading.setTextSize(19);
            heading.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
            heading.setPadding(0,0,0,px(owner,8));
            prepCard.addView(heading);
            installCard.addView(prepCard,new LinearLayout.LayoutParams(-1,-2));

            if(b==0){
                prepCard.addView(numberedStep(owner,"1","Trên TV Android / Google TV 9 trở lên, bật quyền cài đặt từ nguồn không xác định hoặc ADB qua Wi-Fi."));
                prepCard.addView(numberedStep(owner,"2","Cài APK HGH TV (HGHTV-debug.apk) lên TV."));
                prepCard.addView(numberedStep(owner,"3","Mở app HGH TV và cấp quyền Hiển thị trên ứng dụng khác."));
                TextView once=new TextView(owner);
                once.setText("Chỉ cần cài một lần. Đã cài rồi thì bấm Tiếp tục.");
                once.setTextColor(TV_SUB);once.setTextSize(16);once.setPadding(0,px(owner,10),0,0);
                prepCard.addView(once);
            }else if(b==1){
                prepCard.addView(numberedStep(owner,"1","Trên TV LG, mở LG Content Store, tìm và cài app Developer Mode."));
                prepCard.addView(numberedStep(owner,"2","Đăng nhập LG Developer (webostv.developer.lge.com), bật Dev Mode Status. TV sẽ khởi động lại."));
                prepCard.addView(numberedStep(owner,"3","Mở lại Developer Mode, bật Key Server và ghi lại Passphrase 6 ký tự cùng IP TV."));
                prepCard.addView(numberedStep(owner,"4","Điện thoại và TV dùng chung một mạng Wi-Fi."));
                TextView devNote=new TextView(owner);
                devNote.setText("Developer Mode có thời hạn, hết hạn thì TV gỡ app. Hãy mở lại Developer Mode định kỳ để gia hạn.");
                devNote.setTextColor(TV_SUB);devNote.setTextSize(16);devNote.setPadding(0,px(owner,8),0,0);
                prepCard.addView(devNote);

                // Card: Chọn bản app cho TV (photo-1)
                LinearLayout variantCard=new LinearLayout(owner);
                variantCard.setOrientation(LinearLayout.VERTICAL);
                variantCard.setPadding(px(owner,14),px(owner,14),px(owner,14),px(owner,14));
                variantCard.setBackground(cardBg(owner,TV_BG,TV_BORDER,14));
                LinearLayout.LayoutParams vlp=new LinearLayout.LayoutParams(-1,-2);vlp.topMargin=px(owner,10);
                installCard.addView(variantCard,vlp);
                TextView vt=new TextView(owner);vt.setText("Chọn bản app cho TV");
                vt.setTextColor(TV_TEXT);vt.setTextSize(19);
                vt.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
                variantCard.addView(vt);
                String[] names={"TV đời mới","TV đời cũ"};
                String[] tips={"Ưu tiên bản phủ phụ đề nếu TV hỗ trợ giữ hình HDMI.",
                    "Nếu ứng dụng hay thoát, thử bản hiển thị hình game trong ứng dụng. Dùng phím 1–4 để chọn HDMI nếu có."};
                LinearLayout[] choices=new LinearLayout[2];
                TextView[] labels=new TextView[2];
                Runnable refreshVariant=()->{
                    for(int i=0;i<2;i++){
                        boolean selected=prefs.getInt("lgVariant",0)==i;
                        choices[i].setSelected(selected);
                        choices[i].setBackground(GlassPanel.pane(px(owner,16),selected));
                        labels[i].setText((selected?"◉  ":"○  ")+names[i]);
                        labels[i].setTextColor(selected?TV_GOLD_LIGHT:TV_TEXT);
                    }
                };
                for(int i=0;i<2;i++){
                    int index=i;
                    LinearLayout choice=choices[i]=new LinearLayout(owner);
                    choice.setOrientation(LinearLayout.VERTICAL);
                    int pad=px(owner,14);
                    choice.setPadding(pad,pad,pad,pad);
                    TextView variantTitle=labels[i]=new TextView(owner);
                    variantTitle.setTextSize(20);variantTitle.setTypeface(null,android.graphics.Typeface.BOLD);
                    choice.addView(variantTitle);
                    TextView tip=new TextView(owner);
                    tip.setText(tips[i]);tip.setTextSize(17);tip.setTextColor(TV_TEXT);
                    tip.setLineSpacing(0,1.16f);tip.setPadding(0,px(owner,8),0,0);
                    choice.addView(tip);
                    choice.setOnClickListener(v->{prefs.edit().putInt("lgVariant",index).apply();refreshVariant.run();});
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
                    lp.topMargin=px(owner,12);
                    variantCard.addView(choice,lp);
                }
                refreshVariant.run();
                TextView vHint=new TextView(owner);
                vHint.setText("Lựa chọn này lưu trên điện thoại. Cài gói webOS tương ứng từ máy tính.");
                vHint.setTextColor(TV_SUB);vHint.setTextSize(16);vHint.setPadding(0,px(owner,10),0,0);
                variantCard.addView(vHint);

                // Card: Kết nối không cần cài app trên LG webOS
                LinearLayout deployCard=new LinearLayout(owner);
                deployCard.setOrientation(LinearLayout.VERTICAL);
                deployCard.setPadding(px(owner,14),px(owner,14),px(owner,14),px(owner,14));
                deployCard.setBackground(cardBg(owner,TV_BG,TV_BORDER,14));
                LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-1,-2);dlp.topMargin=px(owner,10);
                installCard.addView(deployCard,dlp);
                TextView dt=new TextView(owner);dt.setText("Hiển thị trên TV LG (không cần PC)");
                dt.setTextColor(TV_TEXT);dt.setTextSize(19);
                dt.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
                deployCard.addView(dt);
                // Remove any legacy plaintext passphrase if previously saved.
                if(prefs.contains("lgPassphrase"))prefs.edit().remove("lgPassphrase").apply();
                TextView ipHelp=new TextView(owner);
                ipHelp.setText("Cách nhanh nhất: chuyển sang bước 3 (Kết nối) để lấy địa chỉ HTTP nội bộ, rồi mở trực tiếp bằng trình duyệt Web Browser trên TV LG — không cần PC hay Developer Mode.\nNếu muốn cài gói ứng dụng webOS riêng (.ipk), cần cài qua webOS CLI trên máy tính.");
                ipHelp.setTextColor(TV_SUB);ipHelp.setTextSize(16);ipHelp.setPadding(0,px(owner,8),0,px(owner,10));
                deployCard.addView(ipHelp);
                Button installBtn=primaryBtn(owner,deployCard,"Sang bước Kết nối TV  ›");
                installBtn.setOnClickListener(v->{
                    currentStep[0]=2;if(showStepRef[0]!=null)showStepRef[0].run();
                });
            }else{
                // Samsung Tizen — honest browser & PC sideload guidance
                LinkAddress phoneWifi=wifi(owner.getApplicationContext());
                String phoneIp=phoneWifi!=null?phoneWifi.getAddress().getHostAddress():"192.168.1.x";
                prepCard.addView(numberedStep(owner,"1","Cách nhanh không cần PC: sang bước 3 (Kết nối) để lấy địa chỉ nội bộ, rồi mở trình duyệt Internet trên TV Samsung và nhập địa chỉ đó."));
                prepCard.addView(numberedStep(owner,"2","Nếu muốn cài gói ứng dụng Tizen (.wgt) lên TV Samsung: cần máy tính cài Tizen Studio / sdb trong cùng mạng Wi-Fi (IP điện thoại hiện tại: "+phoneIp+")."));
                TextView signNote=new TextView(owner);
                signNote.setText("HGH Translator không thu thập mật khẩu Samsung trong ứng dụng. TV Samsung đời 2017 trở lên hỗ trợ trình duyệt web nội bộ.");
                signNote.setTextColor(TV_SUB);signNote.setTextSize(16);
                signNote.setPadding(px(owner,34),px(owner,4),0,px(owner,8));
                prepCard.addView(signNote);

                LinearLayout deployCard=new LinearLayout(owner);
                deployCard.setOrientation(LinearLayout.VERTICAL);
                deployCard.setPadding(px(owner,14),px(owner,14),px(owner,14),px(owner,14));
                deployCard.setBackground(cardBg(owner,TV_BG,TV_BORDER,14));
                LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-1,-2);dlp.topMargin=px(owner,10);
                installCard.addView(deployCard,dlp);
                TextView dt=new TextView(owner);dt.setText("Kết nối TV Samsung");
                dt.setTextColor(TV_TEXT);dt.setTextSize(19);
                dt.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
                deployCard.addView(dt);
                TextView ipHelp=new TextView(owner);
                ipHelp.setText("Đảm bảo điện thoại và TV Samsung chung mạng Wi-Fi, sau đó bấm nút bên dưới để lấy đường dẫn & mã ghép 8 số.");
                ipHelp.setTextColor(TV_SUB);ipHelp.setTextSize(16);ipHelp.setPadding(0,px(owner,6),0,px(owner,10));
                deployCard.addView(ipHelp);
                Button installBtn=primaryBtn(owner,deployCard,"Sang bước Kết nối TV  ›");
                installBtn.setOnClickListener(v->{
                    currentStep[0]=2;if(showStepRef[0]!=null)showStepRef[0].run();
                });
            }
        };

        showStepRef[0]=()->{
            int step=currentStep[0];
            for(int i=0;i<3;i++){
                pages[i].setVisibility(i==step?View.VISIBLE:View.GONE);
                stepTabs[i].setBackground(i==step?cardBg(owner,TV_CARD,TV_BORDER,12):null);
                if(i<step){
                    stepBadges[i].setText("✓");
                    stepBadges[i].setBackground(cardBg(owner,TV_OK,TV_OK,12));
                    stepBadges[i].setTextColor(0xff061a0e);
                    stepLabels[i].setTextColor(TV_SUB);
                }else if(i==step){
                    stepBadges[i].setText(String.valueOf(i+1));
                    stepBadges[i].setBackground(goldBg(owner,12));
                    stepBadges[i].setTextColor(TV_INK);
                    stepLabels[i].setTextColor(TV_TEXT);
                }else{
                    stepBadges[i].setText(String.valueOf(i+1));
                    stepBadges[i].setBackground(cardBg(owner,TV_BG,TV_BORDER,12));
                    stepBadges[i].setTextColor(TV_SUB);
                    stepLabels[i].setTextColor(TV_SUB);
                }
            }
        };

        for(int i=0;i<3;i++){
            final int n=i;
            stepTabs[i].setOnClickListener(v->{currentStep[0]=n;showStepRef[0].run();});
            brandCards[i].setOnClickListener(v->{
                selectedBrand[0]=n;
                prefs.edit().putInt("tvBrand",n).putInt("tvMethod",1).apply();
                renderBrand.run();
            });
        }
        primaryBtn(owner,pages[0],"Tiếp tục").setOnClickListener(v->{currentStep[0]=1;showStepRef[0].run();});
        primaryBtn(owner,pages[1],"Đã cài xong, tiếp tục").setOnClickListener(v->{currentStep[0]=2;showStepRef[0].run();});
        secondaryBtn(owner,pages[1],"‹ Quay lại").setOnClickListener(v->{currentStep[0]=0;showStepRef[0].run();});

        renderBrand.run();
        showStepRef[0].run();

        // Step 3: Connect & pair (App trên TV, HDMI warning, SSDP discovery, 8-digit pairing)
        LinearLayout connectCard=new LinearLayout(owner);
        connectCard.setOrientation(LinearLayout.VERTICAL);
        connectCard.setPadding(px(owner,14),px(owner,14),px(owner,14),px(owner,14));
        connectCard.setBackground(cardBg(owner,TV_BG,TV_BORDER,14));
        pages[2].addView(connectCard);

        TextView connectTitle=new TextView(owner);
        connectTitle.setText("Kết nối TV");connectTitle.setTextColor(TV_TEXT);connectTitle.setTextSize(19);
        connectTitle.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        connectTitle.setPadding(0,0,0,px(owner,6));
        connectCard.addView(connectTitle);
        connectCard.addView(numberedStep(owner,"1","Bật TV và máy chơi game cùng Wi-Fi riêng với điện thoại."));
        connectCard.addView(numberedStep(owner,"2","Bấm Mở địa chỉ ghép nối bên dưới, sau đó nhập địa chỉ hiển thị vào app HGH TV trên TV."));
        connectCard.addView(numberedStep(owner,"3","Đối chiếu mã 8 số hiện trên TV rồi bấm Mã trùng khớp · Kết nối."));

        TextView warn=new TextView(owner);
        warn.setText("⚠  Đừng đổi cổng HDMI bằng điều khiển TV khi dùng chế độ phủ HDMI: app sẽ bị ẩn và mất phụ đề.");
        warn.setTextColor(TV_GOLD);warn.setTextSize(16);
        warn.setPadding(0,px(owner,8),0,px(owner,8));
        connectCard.addView(warn);

        TextView status=new TextView(owner);
        status.setTextSize(17);
        status.setTextColor(TV_GOLD);
        status.setTextIsSelectable(true);
        status.setPadding(0,px(owner,8),0,px(owner,8));
        connectCard.addView(status);

        Button start=primaryBtn(owner,connectCard,"Mở địa chỉ ghép nối");
        Button qr=primaryBtn(owner,connectCard,"Quét QR trên TV");
        Button approve=secondaryBtn(owner,connectCard,"Mã trùng khớp · Kết nối");
        Button test=secondaryBtn(owner,connectCard,"Gửi phụ đề thử");
        Button stop=secondaryBtn(owner,connectCard,"Ngắt kết nối và dừng chia sẻ");
        android.widget.Switch tvSpeakSwitch=new android.widget.Switch(owner);
        tvSpeakSwitch.setText("Đọc thuyết minh trên loa TV");
        tvSpeakSwitch.setTextColor(TV_TEXT);
        tvSpeakSwitch.setTextSize(17);
        tvSpeakSwitch.setMinHeight(px(owner,44));
        tvSpeakSwitch.setChecked(prefs.getBoolean("tvSpeak",true));
        tvSpeakSwitch.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("tvSpeak",on).apply());
        connectCard.addView(tvSpeakSwitch);

        LinearLayout scanCard=new LinearLayout(owner);
        scanCard.setOrientation(LinearLayout.VERTICAL);
        scanCard.setPadding(px(owner,14),px(owner,12),px(owner,14),px(owner,12));
        scanCard.setBackground(cardBg(owner,TV_BG,TV_BORDER,14));
        LinearLayout.LayoutParams scLp=new LinearLayout.LayoutParams(-1,-2);scLp.topMargin=px(owner,10);
        pages[2].addView(scanCard,scLp);
        TvDiscovery.attach(owner,scanCard);

        LinearLayout ocrCard=new LinearLayout(owner);
        ocrCard.setOrientation(LinearLayout.VERTICAL);
        ocrCard.setPadding(px(owner,14),px(owner,12),px(owner,14),px(owner,12));
        ocrCard.setBackground(cardBg(owner,TV_BG,TV_BORDER,14));
        LinearLayout.LayoutParams ocrLp=new LinearLayout.LayoutParams(-1,-2);ocrLp.topMargin=px(owner,10);
        pages[2].addView(ocrCard,ocrLp);
        TextView ocrTitle=new TextView(owner);
        ocrTitle.setText("Vùng quét OCR cho phụ đề TV");ocrTitle.setTextColor(TV_GOLD);ocrTitle.setTextSize(17);
        ocrTitle.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        ocrCard.addView(ocrTitle);
        TextView ocrNote=new TextView(owner);
        ocrNote.setText("Chọn vùng chữ trên màn hình game sẽ quét và gửi lên TV. Khi đang chơi vẫn kéo chỉnh trực tiếp được.");
        ocrNote.setTextColor(TV_SUB);ocrNote.setTextSize(16);ocrNote.setPadding(0,px(owner,4),0,px(owner,8));
        ocrCard.addView(ocrNote);
        String activeGame=prefs.getString("game","default");
        String[] presetLabels={"Phụ đề dưới (mặc định 90% × 30%)","Phụ đề giữa","Phụ đề trên","Dịch menu","Toàn màn hình"};
        int[] presetBands={70,38,5,-2,-1};
        Button presetBtn=secondaryBtn(owner,ocrCard,"");
        Runnable refreshPreset=()->{
            android.graphics.RectF savedRect=OcrRegion.loadSavedForGame(prefs,activeGame);
            String label="Tùy chỉnh";
            if(savedRect==null)label="Phụ đề dưới (mặc định 90% × 30%)";
            else{
                String saved=OcrRegion.Box.fromRectF(savedRect).serialize();
                for(int i=0;i<presetBands.length;i++){
                    String key=OcrRegion.Box.preset(presetBands[i]).serialize();
                    if(key.equals(saved)){label=presetLabels[i];break;}
                }
            }
            presetBtn.setText("Vùng quét OCR: "+label+"  ▾");
        };
        refreshPreset.run();
        presetBtn.setOnClickListener(v->new android.app.AlertDialog.Builder(owner)
                .setTitle("Chọn vùng quét OCR cho TV")
                .setItems(presetLabels,(d,i)->{
                    if(i==0)OcrRegion.clearForGame(prefs,activeGame);
                    else OcrRegion.saveForGame(prefs,activeGame,RoiEditor.preset(presetBands[i]));
                    refreshPreset.run();
                }).show());
        secondaryBtn(owner,ocrCard,"Cài đặt nhận diện / Tần suất quét OCR…").setOnClickListener(v->SettingsPanel.show(owner,"ocr"));

        TextView info=new TextView(owner);
        info.setText("Chỉ dùng Wi-Fi riêng đáng tin cậy. Phụ đề truyền qua HTTP nội bộ không mã hóa. Dừng chia sẻ sau khi chơi.");
        info.setTextColor(TV_SUB);info.setTextSize(16);info.setPadding(px(owner,4),px(owner,10),px(owner,4),0);
        pages[2].addView(info);

        secondaryBtn(owner,pages[2],"‹ Quay lại").setOnClickListener(v->{currentStep[0]=1;showStepRef[0].run();});

        class Panel implements Runnable,View.OnAttachStateChangeListener {
            String shown;
            public void run(){
                status.removeCallbacks(this);
                TvSender tv=running;
                String message=starting?"Đang mở chia sẻ…":notice;
                shown=null;
                boolean paired=false;
                if(tv!=null){
                    message="Nhập trên app HGH TV (cùng Wi-Fi):\n"+tv.url+"\n\n";
                    synchronized(tv.session){
                        tv.session.expire(SystemClock.elapsedRealtime());
                        paired=tv.session.approved;
                        shown=paired?null:tv.session.code;
                        if(paired)message+=tv.session.delivery();
                        else if(tv.session.timedOut)message+="TV không phản hồi. Hãy ghép lại trên TV.";
                        else if(shown!=null)message+="Mã trên TV phải là "+shown+". Chỉ xác nhận nếu hai mã giống nhau.";
                        else message+="Đang chờ yêu cầu từ TV…";
                    }
                }
                state.setText(paired?"Đã kết nối TV":tv==null?"Chưa kết nối":"Chờ ghép TV");
                state.setTextColor(paired?TV_OK:tv==null?TV_SUB:TV_GOLD);
                if(!status.getText().toString().equals(message))status.setText(message);
                start.setVisibility(tv==null&&!starting?View.VISIBLE:View.GONE);
                qr.setVisibility(shown!=null?View.VISIBLE:View.GONE);
                approve.setVisibility(shown!=null?View.VISIBLE:View.GONE);
                test.setVisibility(paired?View.VISIBLE:View.GONE);
                stop.setVisibility(tv!=null?View.VISIBLE:View.GONE);
                if(status.isAttachedToWindow())status.postDelayed(this,500);
            }
            public void onViewAttachedToWindow(View v){run();}
            public void onViewDetachedFromWindow(View v){status.removeCallbacks(this);}
        }
        Panel panel=new Panel();
        status.addOnAttachStateChangeListener(panel);
        start.setOnClickListener(v->{start(owner.getApplicationContext());panel.run();});
        qr.setOnClickListener(v->{
            TvSender tv=running;
            String expected=panel.shown;
            if(tv==null||expected==null)return;
            com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(owner).startScan()
                .addOnSuccessListener(barcode->{
                    if(tv==running&&expected.equals(barcode.getRawValue())){
                        tv.session.approve(expected,SystemClock.elapsedRealtime());
                        panel.run();
                    }else if(status.isAttachedToWindow())android.widget.Toast.makeText(owner,"Mã không khớp với TV đang chờ",android.widget.Toast.LENGTH_SHORT).show();
                }).addOnFailureListener(e->android.widget.Toast.makeText(owner,"Chưa mở được máy quét. Hãy đối chiếu 8 số.",android.widget.Toast.LENGTH_SHORT).show());
        });
        approve.setOnClickListener(v->{
            TvSender tv=running;
            if(tv!=null)tv.session.approve(panel.shown,SystemClock.elapsedRealtime());
            panel.run();
        });
        test.setOnClickListener(v->send(owner,"Xin chào! Phụ đề tiếng Việt đã sẵn sàng."));
        stop.setOnClickListener(v->{
            TvSender tv=running;
            if(tv!=null){
                tv.session.clear();
                notice="Đã dừng chia sẻ.";
                running=null;
                try{tv.server.close();}catch(IOException ignored){}
            }
            panel.run();
        });
        panel.run();
    }

    private static LinkAddress wifi(Context app){
        ConnectivityManager cm=app.getSystemService(ConnectivityManager.class);
        if(cm==null)return null;
        Network network=cm.getActiveNetwork();
        if(network==null)return null;
        NetworkCapabilities caps=cm.getNetworkCapabilities(network);
        if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                ||caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))return null;
        LinkProperties links=cm.getLinkProperties(network);
        if(links!=null)for(LinkAddress a:links.getLinkAddresses()){
            if(a.getAddress() instanceof Inet4Address&&a.getAddress().isSiteLocalAddress()&&a.getPrefixLength()>0)return a;
        }
        return null;
    }

    private static synchronized void start(Context app){
        if(starting||running!=null)return;
        starting=true;
        new Thread(()->{
            TvSender tv=null;
            try{
                LinkAddress a=wifi(app);
                if(a==null){notice="Hãy kết nối Wi-Fi riêng có IPv4 và tắt VPN trước khi chia sẻ.";return;}
                tv=new TvSender(app,a);
                running=tv;
                starting=false;
                tv.serve(app);
            }catch(IOException|RuntimeException error){
                if(tv==null||running==tv)notice="Không mở được chia sẻ TV. Kiểm tra mạng Wi-Fi.";
            }finally{
                if(tv==null)starting=false;
                else{
                    if(running==tv)running=null;
                    tv.session.clear();
                    try{tv.server.close();}catch(IOException ignored){}
                }
            }
        },"HGH-TV").start();
    }

    private boolean local(InetAddress remote){
        if(!(remote instanceof Inet4Address)||!remote.isSiteLocalAddress())return false;
        byte[] peer=remote.getAddress(),host=address.getAddress().getAddress();
        for(int i=0;i<address.getPrefixLength();i++)
            if(((peer[i/8]^host[i/8])&(128>>(i%8)))!=0)return false;
        return true;
    }

    private void serve(Context app)throws IOException{
        server.setSoTimeout(1000);
        java.util.concurrent.ExecutorService clients=java.util.concurrent.Executors.newFixedThreadPool(6);
        long check=0;
        try{
            while(running==this){
                long now=SystemClock.elapsedRealtime();
                if(now>=check){
                    if(!address.equals(wifi(app))){notice="Đã dừng do mạng Wi-Fi thay đổi.";break;}
                    session.expire(now);
                    check=now+1000;
                }
                Socket client;
                try{client=server.accept();}catch(SocketTimeoutException timeout){continue;}
                clients.execute(()->{
                    try(Socket socket=client){
                        socket.setSoTimeout(2500);
                        if(local(socket.getInetAddress()))handle(socket);
                    }catch(IOException ignored){/* A stalled or closed TV must not stop the listener. */}
                });
            }
        }finally{
            clients.shutdownNow();
        }
    }

    private void handle(Socket socket)throws IOException{
        InputStream in=new BufferedInputStream(socket.getInputStream());
        OutputStream out=socket.getOutputStream();
        long deadline=SystemClock.elapsedRealtime()+2000;
        StringBuilder header=new StringBuilder();
        while(header.length()<8192){
            int next=in.read();
            if(next<0||SystemClock.elapsedRealtime()>deadline)return;
            header.append((char)next);
            int n=header.length();
            if(next=='\n'&&n>=4&&header.substring(n-4).equals("\r\n\r\n"))break;
        }
        String[] lines=header.toString().split("\r\n");
        String[] request=lines.length==0?new String[0]:lines[0].split(" ");
        if(header.length()>=8192||request.length!=3||running!=this){json(out,403,"{}");return;}
        String method=request[0],path=request[1];
        if(method.equals("OPTIONS")){json(out,204,"");return;}
        if(method.equals("GET")&&(path.equals("/")||path.equals("/tv/pair"))){
            respond(out,200,"text/html",page);return;
        }
        if(method.equals("POST")){
            int length=-1;
            for(String line:lines){
                if(line.regionMatches(true,0,"Content-Length:",0,15)){
                    try{length=Integer.parseInt(line.substring(15).trim());}catch(NumberFormatException e){length=-1;}
                }
            }
            if(length<2||length>64){json(out,403,"{}");return;}
            StringBuilder body=new StringBuilder();
            for(int i=0;i<length;i++){
                int b=in.read();
                if(b<0||SystemClock.elapsedRealtime()>deadline)return;
                body.append((char)b);
            }
            if(!body.toString().trim().matches("\\{\\s*\\}")){json(out,403,"{}");return;}
        }
        if(running!=this)return;
        try{
            String result=session.route(method,path,SystemClock.elapsedRealtime());
            json(out,result==null?403:200,result==null?"{}":result);
        }catch(Exception badRequest){json(out,403,"{}");}
    }

    private static void json(OutputStream out,int status,String value)throws IOException{
        respond(out,status,"application/json",value.getBytes(StandardCharsets.UTF_8));
    }
    private static void respond(OutputStream out,int status,String type,byte[] data)throws IOException{
        String headers="HTTP/1.1 "+status+(status==200?" OK":status==204?" No Content":" Forbidden")+
                "\r\nConnection: close\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer"+
                "\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Methods: GET, POST, OPTIONS"+
                "\r\nAccess-Control-Allow-Headers: Content-Type\r\nAccess-Control-Allow-Private-Network: true"+
                "\r\nContent-Type: "+type+"; charset=utf-8\r\nContent-Length: "+data.length+"\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.US_ASCII));
        out.write(data);
        out.flush();
    }

    static void clearCaption(){
        TvSender tv=running;
        if(tv!=null)tv.session.publish("",SystemClock.elapsedRealtime());
    }

    static void sendDialogue(Context context,String old,String line){
        TvSender tv=running;
        if(tv!=null)tv.session.dialogue(old,line,SystemClock.elapsedRealtime());
    }
    static void send(Context context,String text){
        TvSender tv=running;
        if(tv!=null&&text!=null&&!text.trim().isEmpty())tv.session.publish(text,SystemClock.elapsedRealtime());
    }

    static final class Session {
        interface Encoder { JSONObject encode(String text)throws Exception; }
        private final Encoder encoder;
        private String code,token,text="",current="";
        private long lifetime=6000;
        private long issued,updated,seq,lastPoll,offered=-1,acknowledged=-1;
        private boolean timedOut;
        synchronized String delivery(){
            if(!approved)return "";
            if(seq==0)return "Đã ghép. Hãy gửi một câu thử.";
            if(acknowledged==seq)return "Đầu nhận đã xác nhận phụ đề số "+seq+".";
            if(!text.isEmpty())return "Đang chờ đầu nhận xác nhận phụ đề số "+seq+"…";
            return acknowledged>=0?"Đầu nhận đã xác nhận phụ đề số "+acknowledged+".":"Đầu nhận chưa xác nhận phụ đề.";
        }
        private boolean approved;
        Session(Encoder encoder){this.encoder=encoder;}
        synchronized void clear(){code=token=null;approved=false;text="";seq=0;offered=acknowledged=-1;timedOut=false;}
        synchronized void expire(long now){
            if(approved&&now-lastPoll>=45000){clear();timedOut=true;}
            if(token!=null&&!approved&&now-issued>=180000)clear();
            if(!text.isEmpty()&&now-updated>=lifetime){text="";current="";seq++;}
            else if(!text.isEmpty()&&!current.isEmpty()&&now-updated>=3000){text=current;current="";seq++;}
        }
        synchronized void approve(String shown,long now){
            expire(now);
            if(code!=null&&code.equals(shown)){approved=true;lastPoll=now;code=null;}
        }
        synchronized void publish(String line,long now){
            expire(now);
            if(!approved)return;
            current="";lifetime=6000;
            text=line;updated=now;seq++;
        }
        synchronized void dialogue(String old,String line,long now){
            publish(old.isEmpty()?line:old+"\n"+line,now);
            if(!approved)return;
            lifetime=8000;
            if(!old.isEmpty())current=line;
        }
        synchronized String route(String method,String path,long now)throws Exception{
            expire(now);
            if(method.equals("POST")&&path.equals("/tv/pair")&&token==null){
                SecureRandom random=new SecureRandom();
                byte[] bytes=new byte[24];
                random.nextBytes(bytes);
                token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
                code=String.format(Locale.ROOT,"%08d",random.nextInt(100000000));
                issued=now;timedOut=false;
                return new JSONObject().put("code",code).put("session",token).put("ackSupported",true).toString();
            }
            if(token==null)return null;
            String poll="/tv/caption?session="+token;
            if(method.equals("GET")&&(path.equals(poll)||path.startsWith(poll+"&ack="))){
                long ack=-1;
                if(!path.equals(poll)){
                    String raw=path.substring(poll.length()+5);
                    if(!raw.matches("[0-9]{1,18}"))return null;
                    ack=Long.parseLong(raw);
                }
                if(!approved)return new JSONObject().put("ready",false).toString();
                lastPoll=now;
                if(ack>0&&ack<=offered&&ack>acknowledged)acknowledged=ack;
                String reply=encoder.encode(text).put("ready",true).put("seq",seq).toString();
                offered=text.isEmpty()?-1:seq;
                return reply;
            }
            if(method.equals("POST")&&path.equals("/tv/disconnect?session="+token)){
                clear();return "{}";
            }
            return null;
        }
    }
    static final String[] THEME_NAMES={
            "Mặc định","Neon biển","Viền neon","Dải màu","Nền kem",
            "Tối giản","Khung game","Điện ảnh","Viền vàng","HUD","Viền mảnh"
    };
    private static final int[] THEME_BG={
            0xc80a0a0e,0xe004182a,0xdc0e0a1c,0xeb142848,0xf2f8f3e6,
            0xb80a0a0e,0xeb0d121a,0xdc000000,0xeb100e0b,0xe6071613,0x990c0c10
    };
    private static final int[] THEME_BORDER={
            0x26ffffff,0xff22d3ee,0xffe879f9,0x3dffffff,0xffd6c7a1,
            0x00000000,0xff60a5fa,0x2effffff,0xffe8cb93,0xff34d399,0x57ffffff
    };
    private static final float[] THEME_RADIUS={14f,14f,14f,14f,14f,10f,4f,2f,14f,6f,12f};

    static void applyPreviewTheme(Activity owner,TextView target,SharedPreferences p){
        if(owner==null||target==null||p==null)return;
        int theme=Math.max(0,Math.min(10,p.getInt("tvTheme",0)));
        float d=owner.getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable bg;
        if(theme==3){
            bg=new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xeb1c103a,0xeb102c4a,0xeb381630});
        }else{
            bg=new android.graphics.drawable.GradientDrawable();
            bg.setColor(theme==0&&!p.getBoolean("tvCoverOriginal",true)?0x00000000:THEME_BG[theme]);
        }
        bg.setCornerRadius(THEME_RADIUS[theme]*d);
        if(THEME_BORDER[theme]!=0){
            int sw=(theme==10||theme==7||theme==3||theme==0)?Math.max(1,Math.round(d)):Math.max(2,Math.round(2f*d));
            bg.setStroke(sw,THEME_BORDER[theme]);
        }
        target.setBackground(bg);
        target.setPadding(Math.round(16*d),Math.round(10*d),Math.round(16*d),Math.round(10*d));
        int textColor=theme==4?0xff1b1814:(CaptionView.color(p,"tvColor",CaptionView.index(p,"captionColor",0))|0xff000000);
        target.setTextColor(textColor);
        boolean bold=p.getBoolean("tvBold",true);
        boolean hand=p.getBoolean("tvHandwriting",false);
        target.setTypeface(android.graphics.Typeface.create(hand?"cursive":"sans-serif",
                bold?android.graphics.Typeface.BOLD:android.graphics.Typeface.NORMAL));
        int pct=Math.max(50,Math.min(200,p.getInt("tvSize",p.getInt("size",100))));
        target.setTextSize(Math.max(12f,Math.min(24f,15f*(pct/100f))));
    }

    static JSONObject payload(SharedPreferences p,String text)throws Exception{
        int baseSize=Math.max(50,Math.min(200,p.getInt("tvSize",p.getInt("size",100))));
        int autoSize=baseSize;
        int theme=Math.max(0,Math.min(10,p.getInt("tvTheme",0)));
        org.json.JSONArray lines=new org.json.JSONArray();
        if(text!=null&&!text.isEmpty()){
            for(String row:text.split("\\r?\\n"))if(!row.trim().isEmpty())lines.put(row.trim());
        }
        JSONObject style=new JSONObject()
                .put("position",p.getInt("tvPosition",2))
                .put("bold",p.getBoolean("tvBold",true))
                .put("handwriting",p.getBoolean("tvHandwriting",false))
                .put("size",autoSize)
                .put("theme",theme)
                .put("overlay",theme>0||p.getBoolean("tvCoverOriginal",true))
                .put("audioOnly",p.getBoolean("audioOnly",false))
                .put("numbered",TextDedupe.hasNumberedChoices(text))
                .put("lines",lines)
                .put("color",String.format(Locale.ROOT,"#%06X",CaptionView.color(p,"tvColor",CaptionView.index(p,"captionColor",0))&0xffffff))
                .put("outline",String.format(Locale.ROOT,"#%06X",CaptionView.color(p,"tvEdge",CaptionView.index(p,"captionEdge",1))&0xffffff))
                .put("width",Math.max(0,Math.min(8,p.getInt("tvStroke",p.getInt("captionStroke",1)))))
                .put("speak",p.getBoolean("tvSpeak",true))
                .put("speed",Math.max(0.8,Math.min(2.0,p.getFloat("speed",1f))));
        if(text.codePointCount(0,text.length())>4096)text=text.substring(0,text.offsetByCodePoints(0,4096));
        return new JSONObject().put("text",text).put("style",style);
    }
}
