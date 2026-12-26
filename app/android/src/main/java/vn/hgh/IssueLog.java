package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Only local, fixed descriptions. No raw exceptions, credentials or subtitles. */
final class IssueLog {
    enum Kind {
        AI("Dịch AI không thành công"), LIMIT("Hết hạn mức AI"), MODEL("Chưa tải được mô hình dịch"),
        LOCAL("Dịch ngoại tuyến không thành công"), OCR("Không đọc được khung hình"),
        VOICE("Không phát được giọng Việt"), WEB("Không xử lý được video web"),
        LINK("Mất kết nối máy chơi game"), SYNC("Chưa đồng bộ được từ điển");
        final String title;
        Kind(String title){this.title=title;}
    }
    static SharedPreferences store(Context ctx){return ctx.getSharedPreferences("local_issues",0);}
    static synchronized void add(Context ctx,Kind kind){
        SharedPreferences p=store(ctx);
        long now=System.currentTimeMillis(),last=p.getLong(kind.name(),0L);
        if(now>=last&&now-last<30000)return;
        String time=new SimpleDateFormat("dd/MM HH:mm:ss",Locale.ROOT).format(new Date(now));
        String log=time+"   "+kind.title+"\n"+p.getString("items","");
        int cut=-1;
        for(int n=0;n<100;n++){cut=log.indexOf('\n',cut+1);if(cut<0)break;}
        p.edit().putLong(kind.name(),now).putString("items",cut<0?log:log.substring(0,cut+1)).apply();
    }
}
