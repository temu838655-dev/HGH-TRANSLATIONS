package vn.hgh;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.widget.TextView;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateRemoteModel;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import java.util.HashSet;
import java.util.Set;

final class OfflinePacks {
    static final String[] codes={"en","ja","zh","ko"};
    static final String[] names={"Anh","Nhật","Trung","Hàn"};
    private final TextView[] rows=new TextView[codes.length];
    private final TextView all;
    private boolean loading;
    private int version;

    static boolean online(Context c){
        ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
        if(cm==null)return true;
        NetworkCapabilities caps=cm.getNetworkCapabilities(cm.getActiveNetwork());
        return caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    OfflinePacks(TextView all,TextView[] items){
        this.all=all;
        all.setOnClickListener(v->{if(!loading)download(0,true);});
        for(int i=0;i<codes.length;i++){
            final int index=i;
            rows[i]=items[i];
            rows[i].setOnClickListener(v->{if(!loading)download(index,false);});
        }
        refresh();
    }

    static boolean ready(Set<String> installed,String source){
        // ML Kit bundles English and requires both models for non-English pairs.
        return installed.contains("vi")&&("en".equals(source)||installed.contains(source));
    }
    private void refresh(){
        int ticket=++version;
        RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class)
            .addOnCompleteListener(task->{
                if(version!=ticket)return;
                Set<String> installed=new HashSet<>();
                if(task.isSuccessful())for(TranslateRemoteModel model:task.getResult())installed.add(model.getLanguage());
                int count=0;
                for(int i=0;i<codes.length;i++){
                    boolean ok=ready(installed,codes[i]);
                    if(ok)count++;
                    rows[i].setText(names[i]+" → Việt     "+(ok?"✓ Sẵn sàng":task.isSuccessful()?"↓ Tải gói":"Kiểm tra lại"));
                    rows[i].setEnabled(!ok);
                }
                all.setText(count==codes.length?"✓ Đã đủ 4 gói":"Tải các gói còn thiếu   ·   "+count+"/4");
                all.setEnabled(count!=codes.length);
            });
    }
    private void download(int i,boolean batch){
        if(batch)while(i<codes.length&&!rows[i].isEnabled())i++;
        if(i>=codes.length){loading=false;refresh();return;}
        loading=true;
        version++;
        final int next=i+1;
        TextView row=rows[i];
        row.setText(names[i]+" → Việt     Đang tải…");
        all.setText("Đang tải gói tiếng "+names[i]);
        Translator model=Translation.getClient(new TranslatorOptions.Builder()
            .setSourceLanguage(codes[i]).setTargetLanguage("vi").build());
        model.downloadModelIfNeeded(new DownloadConditions.Builder().build()).addOnCompleteListener(task->{
            model.close();
            if(!task.isSuccessful())IssueLog.add(row.getContext(),IssueLog.Kind.MODEL);
            row.setText(names[next-1]+" → Việt     "+(task.isSuccessful()?"✓ Sẵn sàng":"Thử lại"));
            if(batch)download(next,true);
            else {loading=false;refresh();}
        });
    }
}
