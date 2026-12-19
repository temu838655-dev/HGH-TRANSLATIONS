package vn.hgh;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.widget.*;
import java.util.Locale;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.common.model.DownloadConditions;

public class Subtitles extends Activity {
    final String[] codes={"en","ja","zh","ko","vi"};
    Spinner language;
    EditText source;
    TextView output,notice;
    LinearLayout panel;
    TextToSpeech voice;
    boolean ready;
    int generation;
    Button button(String label,Runnable action){
        Button b=new Button(this);
        b.setText(label); b.setAllCaps(false);
        b.setOnClickListener(v->action.run());
        panel.addView(b);
        return b;
    }
    public void onCreate(Bundle state){
        super.onCreate(state);
        ScrollView scroll=new ScrollView(this);
        panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(44,90,44,80);
        scroll.addView(panel);setContentView(scroll);
        TextView title=new TextView(this);
        title.setText("Dịch phụ đề   /   Tiếng Việt");
        title.setTextSize(25);title.setTextColor(0xff60ead1);panel.addView(title);
        language=new Spinner(this);
        language.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,
            new String[]{"Tiếng Anh","Tiếng Nhật","Tiếng Trung","Tiếng Hàn","Tiếng Việt"}));
        panel.addView(language);
        button("Chọn ảnh phụ đề",()->startActivityForResult(
            new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),42));
        source=new EditText(this);source.setHint("Nhập hoặc sửa câu gốc");panel.addView(source);
        notice=new TextView(this);
        notice.setText("Lần đầu cần mạng để tải mô hình dịch.");
        panel.addView(notice);
        button("Dịch trên thiết bị",this::translate);
        output=new TextView(this);output.setTextSize(22);output.setTextIsSelectable(true);panel.addView(output);
        SeekBar rate=new SeekBar(this);rate.setMax(100);rate.setProgress(50);panel.addView(rate);
        voice=new TextToSpeech(this,k->runOnUiThread(()->{
            if(k==0 && voice!=null)ready=voice.setLanguage(Locale.forLanguageTag("vi-VN"))>=0;
        }));
        button("Đọc bản dịch",()->{
            if(!ready){notice.setText("Cần cài giọng tiếng Việt");return;}
            if(output.length()==0){notice.setText("Hãy dịch câu trước");return;}
            voice.setSpeechRate(.5f+rate.getProgress()/100f);
            if(voice.speak(output.getText(),TextToSpeech.QUEUE_FLUSH,null,"vi")<0)notice.setText("Không phát được âm thanh");
        });
        button("Dừng đọc",()->voice.stop());
    }
    TextRecognizer reader(int id){
        switch(id){
            case 1:return TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
            case 2:return TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
            case 3:return TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
            default:return TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        }
    }
    protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=42||result!=RESULT_OK||data==null||data.getData()==null)return;
        int ticket=++generation;
        output.setText("");source.setText("");notice.setText("Đang nhận dạng…");
        int script=language.getSelectedItemPosition();
        new Thread(()->{
            try{
                InputImage image=InputImage.fromFilePath(this,data.getData());
                TextRecognizer ocr=reader(script);
                ocr.process(image).addOnCompleteListener(task->{
                    ocr.close();
                    if(ticket!=generation)return;
                    String lines=task.isSuccessful()?task.getResult().getText():"";
                    source.setText(lines);
                    notice.setText(lines.isEmpty()?"Không nhận dạng được chữ":"Kiểm tra câu gốc rồi bấm Dịch");
                });
            }catch(Exception e){runOnUiThread(()->{if(ticket==generation)notice.setText("Không đọc được ảnh");});}
        }).start();
    }
    void translate(){
        int ticket=++generation;
        String line=source.getText().toString().trim();
        String from=codes[language.getSelectedItemPosition()];
        output.setText("");voice.stop();
        if(line.isEmpty()){notice.setText("Chưa có câu gốc");return;}
        if(from.equals("vi")){output.setText(line);notice.setText("Phụ đề tiếng Việt");return;}
        notice.setText("Đang chuẩn bị mô hình và dịch…");
        Translator client=Translation.getClient(new TranslatorOptions.Builder()
            .setSourceLanguage(from).setTargetLanguage("vi").build());
        client.downloadModelIfNeeded(new DownloadConditions.Builder().build())
            .onSuccessTask(unused->client.translate(line)).addOnCompleteListener(task->{
                client.close();
                if(ticket!=generation)return;
                if(task.isSuccessful()){output.setText(task.getResult());notice.setText("Bản dịch");}
                else notice.setText("Không dịch được. Kiểm tra mạng và dung lượng máy.");
            });
    }
    protected void onDestroy(){generation++;if(voice!=null)voice.shutdown();super.onDestroy();}
}
