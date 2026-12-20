package vn.hgh;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.widget.*;
import java.util.Locale;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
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
    Spinner region,gender;
    android.media.MediaPlayer player;
    final String[][] voices={{"Minh Quân","Mai Anh"},{"Quang Sơn","Ngọc Trân"},{"Adam","Kim Thanh"}};
    void stopAudio(){
        if(player!=null){player.release();player=null;}
        if(voice!=null)voice.stop();
    }
    Spinner choices(String... labels){
        Spinner picker=new Spinner(this);
        picker.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels));
        panel.addView(picker);
        return picker;
    }
    void playClip(String wav,String text){
        stopAudio();
        try{
            byte[] data=android.util.Base64.decode(wav,android.util.Base64.DEFAULT);
            player=new android.media.MediaPlayer();
            player.setDataSource(new android.media.MediaDataSource(){
                public long getSize(){return data.length;}
                public void close(){}
                public int readAt(long pos,byte[] out,int offset,int count){
                    if(pos<0||pos>=data.length)return -1;
                    int n=Math.min(count,data.length-(int)pos);
                    System.arraycopy(data,(int)pos,out,offset,n);
                    return n;
                }
            });
            player.setOnPreparedListener(p->p.start());
            player.setOnErrorListener((p,w,e)->{systemRead(text);return true;});
            player.prepareAsync();
        }catch(Exception e){systemRead(text);}
    }
    void systemRead(String text){
        stopAudio();
        notice.setText("Dùng giọng hệ thống");
        if(!ready||CharacterSpeech.speak(this,voice,text,source.getText().toString(),"fallback")<0)notice.setText("Giọng hệ thống chưa sẵn sàng");
    }
    SeekBar rate;
    EditText source;
    EditText endpoint,token;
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
        language.setTag("sourceLanguage");
        language.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,
            new String[]{"Tiếng Anh","Tiếng Nhật","Tiếng Trung","Tiếng Hàn","Tiếng Việt"}));
        panel.addView(language);
        button("Chọn ảnh phụ đề",()->startActivityForResult(
            new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),42));
        source=new EditText(this);source.setTag("sourceText");source.setHint("Nhập hoặc sửa câu gốc");panel.addView(source);
        notice=new TextView(this);
        notice.setText("Lần đầu cần mạng để tải mô hình dịch.");
        panel.addView(notice);
        button("Dịch trên thiết bị",this::translate);
        endpoint=new EditText(this);
        endpoint.setHint("Companion tùy chọn · https://máy-chủ");
        endpoint.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        panel.addView(endpoint);
        token=new EditText(this);
        token.setHint("Mã truy cập · chỉ dùng trong phiên");
        token.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setSaveEnabled(false);
        token.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        panel.addView(token);
        region=choices("Chỉ dịch","Bắc","Trung","Nam");
        gender=choices("Giọng nam","Giọng nữ");
        if(Gemini.has(this)){
            endpoint.setVisibility(android.view.View.GONE);
            token.setVisibility(android.view.View.GONE);
            region.setVisibility(android.view.View.GONE);
            gender.setVisibility(android.view.View.GONE);
            notice.setText("Gemini gửi câu gốc trực tiếp tới Google. Có thể đọc bản dịch bằng giọng máy.");
        }
        button("Dịch bằng Gemini",this::remote);
        output=new TextView(this);output.setTextSize(22);output.setTextIsSelectable(true);panel.addView(output);
        rate=new SeekBar(this);rate.setMax(100);rate.setProgress(50);panel.addView(rate);
        voice=new TextToSpeech(this,k->runOnUiThread(()->{
            if(k==0 && voice!=null)ready=voice.setLanguage(Locale.forLanguageTag("vi-VN"))>=0;
        }));
        button("Đọc bản dịch",()->{
            if(!ready){notice.setText("Cần cài giọng tiếng Việt");return;}
            if(output.length()==0){notice.setText("Hãy dịch câu trước");return;}
            voice.setSpeechRate(.5f+rate.getProgress()/100f);
            if(CharacterSpeech.speak(this,voice,output.getText().toString(),source.getText().toString(),"vi")<0)notice.setText("Không phát được âm thanh");
        });
        button("Dừng đọc",()->{generation++;stopAudio();});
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
    void remote(){
        String host=endpoint.getText().toString().trim();
        String key=token.getText().toString();
        String line=source.getText().toString().trim();
        int selected=language.getSelectedItemPosition();
        int area=region.getSelectedItemPosition();
        String preset=area==0?null:voices[area-1][gender.getSelectedItemPosition()];
        double speed=.5+rate.getProgress()/100.0;
        if(line.isEmpty()){notice.setText("Chưa có câu gốc");return;}
        if("vi".equals(codes[selected])){translate();return;}
        if(Gemini.has(this)){
            int request=++generation;
            output.setText("");stopAudio();notice.setText("Đang dịch với Gemini…");
            android.content.SharedPreferences settings=SettingsPanel.prefs(this);
            String game=settings.getString("game","default");
            new Thread(()->{
                try{
                    String result=Gemini.translate(this,line,game,settings.getString("style."+game,"natural"));
                    runOnUiThread(()->{
                        if(request!=generation)return;
                        if(!line.equals(source.getText().toString().trim())||selected!=language.getSelectedItemPosition()){
                            notice.setText("Câu đã thay đổi. Hãy dịch lại.");return;
                        }
                        output.setText(result);notice.setText("Bản dịch Gemini");
                    });
                }catch(Exception failure){
                    runOnUiThread(()->{
                        if(request==generation)notice.setText("Gemini chưa dịch được. Kiểm tra mạng, khóa và hạn mức API.");
                    });
                }
            }).start();
            return;
        }
        if(!host.startsWith("https://")||key.length()<24||line.isEmpty()){
            notice.setText("Thêm khóa Gemini trong Cách dịch hoặc nhập địa chỉ HTTPS và mã Companion");return;
        }
        int ticket=++generation;
        output.setText("");stopAudio();notice.setText("Đang gửi văn bản…");
        new Thread(()->{
            HttpsURLConnection conn=null;
            try{
                URL url=new URL(new URL(host),"/v1/cue");
                if(url.getUserInfo()!=null)throw new IllegalArgumentException();
                conn=(HttpsURLConnection)url.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(4000);conn.setReadTimeout(19000);
                conn.setDoOutput(true);conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type","application/json");
                conn.setRequestProperty("Authorization","Bearer "+key);
                android.content.SharedPreferences options=SettingsPanel.prefs(this);
                String id=options.getString("game","default"),style=options.getString("style."+id,"natural");
                byte[] bytes=new JSONObject().put("game",id).put("style",style)
                    .put("custom_prompt","custom".equals(style)?options.getString("prompt."+id,""):"")
                    .put("cast",new JSONObject(options.getString("cast."+id,"{}"))).put("engine","gemini").put("seq",ticket).put("data",line).put("voice",preset).put("speed",speed)
                    .put("source",codes[selected]).toString().getBytes(StandardCharsets.UTF_8);
                try(java.io.OutputStream stream=conn.getOutputStream()){stream.write(bytes);}
                if(conn.getResponseCode()!=200)throw new java.io.IOException();
                java.io.ByteArrayOutputStream body=new java.io.ByteArrayOutputStream();
                try(java.io.InputStream in=conn.getInputStream()){
                    byte[] chunk=new byte[4096];int n;
                    while((n=in.read(chunk))!=-1){
                        if(body.size()+n>5500000)throw new java.io.IOException();
                        body.write(chunk,0,n);
                    }
                }
                JSONObject res=new JSONObject(body.toString("UTF-8"));
                String text=res.getString("text");
                if(res.getInt("seq")!=ticket||text.trim().isEmpty())throw new java.io.IOException();
                runOnUiThread(()->{
                    if(ticket!=generation)return;
                    if(!line.equals(source.getText().toString().trim())||selected!=language.getSelectedItemPosition()){
                        notice.setText("Câu đã thay đổi. Hãy dịch lại.");return;
                    }
                    output.setText(text);notice.setText("Bản dịch Gemini");
                    if(preset!=null){
                        if(res.has("wav"))playClip(res.optString("wav"),text);else systemRead(text);
                    }
                });
            }catch(Exception e){runOnUiThread(()->{
                if(ticket==generation){translate();notice.setText("Companion không khả dụng · chuyển sang máy");}
            });}finally{if(conn!=null)conn.disconnect();}
        }).start();
    }
    void translate(){
        int ticket=++generation;
        String line=source.getText().toString().trim();
        String from=codes[language.getSelectedItemPosition()];
        output.setText("");stopAudio();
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
    protected void onDestroy(){generation++;stopAudio();if(voice!=null)voice.shutdown();super.onDestroy();}
}
