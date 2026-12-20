package vn.hgh;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.JSONObject;

final class SettingsPanel {
    static final String[] VOICES={"Giọng hệ thống","Bắc · Minh Quân","Bắc · Mai Anh","Trung · Quang Sơn","Trung · Ngọc Trân","Nam · Adam","Nam · Kim Thanh"};
    private static final String[] STYLE={"natural","literal","concise","cinematic","casual","formal","fantasy","military","humorous","custom"};
    private static final int GOLD=0xffffd48c, INK=0xff131316, WHITE=0xfff8f6f2;
    private final Activity owner;
    private final Dialog sheet;
    private final LinearLayout stack;
    private final SharedPreferences p;
    private LinearLayout group;
    private TextToSpeech preview;
    private android.media.MediaPlayer sample;
    private int generation;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("hgh.play.settings",Context.MODE_PRIVATE);}
    static void show(Activity owner,String page){new SettingsPanel(owner,page);}
    static void select(Context c,String id,String title){
        SharedPreferences p=prefs(c);
        Set<String> known=new HashSet<>(p.getStringSet("known",Collections.emptySet()));
        if(!id.equals("default"))known.add(id);
        p.edit().putStringSet("known",known).putString("game",id).putString("gameTitle",title)
            .putString("title."+id,title).apply();
    }
    private SettingsPanel(Activity owner,String page){
        this.owner=owner;
        p=prefs(owner);
        sheet=new Dialog(owner,android.R.style.Theme_Material_NoActionBar);
        ScrollView scroll=new ScrollView(owner);
        scroll.setBackgroundColor(INK);
        Play.safeArea(scroll);
        stack=new LinearLayout(owner);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setPadding(dp(18),dp(18),dp(18),dp(48));
        scroll.addView(stack);
        sheet.setContentView(scroll);
        sheet.setOnDismissListener(d->{generation++;if(sample!=null)sample.release();if(preview!=null){preview.shutdown();preview=null;}});
        String name;
        switch(page){
            case "voice":name="Giọng đọc";break;
            case "engine":name="Cách dịch";break;
            case "profiles":name="Hồ sơ game";break;
            case "captions":name="Phụ đề";break;
            case "tv":name="Phụ đề trên TV";break;
            case "cast":name="Giọng theo nhân vật";break;
            default:name="Cài đặt";
        }
        LinearLayout header=new LinearLayout(owner);
        header.setGravity(Gravity.CENTER_VERTICAL);stack.addView(header);
        TextView title=label(name,25,WHITE);title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView done=label("Xong",17,GOLD);
        done.setMinimumHeight(dp(48));done.setGravity(Gravity.CENTER);
        done.setOnClickListener(v->sheet.dismiss());header.addView(done);
        switch(page){
            case "voice":voice();break;
            case "engine":engine();break;
            case "profiles":profiles();break;
            case "captions":captions();break;
            case "tv":tv();break;
            case "cast":cast();break;
            default:
                card("TRẢI NGHIỆM");
                link("Cách dịch","engine");link("Giọng đọc","voice");link("Phụ đề","captions");link("Hồ sơ game","profiles");link("Phụ đề trên TV","tv");
                card("HGH-TRAÁNLATOR");
                help("Nhận dạng chữ trên điện thoại bằng ML Kit. Dịch Gemini gửi lời thoại đến Google bằng khóa cá nhân hoặc qua Companion khi bạn chọn Gemini.");
        }
        sheet.show();
    }
    private int dp(int n){return Math.round(n*owner.getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size,int color){
        TextView v=new TextView(owner);v.setText(text);v.setTextSize(size);v.setTextColor(color);
        v.setPadding(dp(4),dp(9),dp(4),dp(9));return v;
    }
    private void card(String title){
        TextView tag=label(title,12,GOLD);tag.setLetterSpacing(.09f);tag.setPadding(dp(6),dp(23),0,dp(8));stack.addView(tag);
        group=new LinearLayout(owner);group.setOrientation(LinearLayout.VERTICAL);group.setPadding(dp(14),dp(8),dp(14),dp(8));
        GradientDrawable shape=new GradientDrawable();shape.setColor(0xff252528);shape.setCornerRadius(dp(21));shape.setStroke(dp(1),0xff403c36);
        group.setBackground(shape);stack.addView(group);
    }
    private void help(String text){group.addView(label(text,14,0xffc6c3be));}
    private void action(String name,Runnable run){
        TextView row=label(name,17,GOLD);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinHeight(dp(49));
        row.setOnClickListener(v->run.run());group.addView(row);
    }
    private void link(String label,String page){action(label+"   ›",()->show(owner,page));}
    private Switch toggle(String text,String key,boolean fallback){
        Switch row=new Switch(owner);row.setText(text);row.setTextSize(16);row.setTextColor(WHITE);row.setMinHeight(dp(52));row.setSwitchPadding(dp(10));
        row.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{GOLD,0xff65656a}));
        row.setChecked(p.getBoolean(key,fallback));row.setOnCheckedChangeListener((v,on)->p.edit().putBoolean(key,on).apply());
        group.addView(row);return row;
    }
    private interface Choice {void set(int n);}
    private Spinner choose(String[] names,int index,Choice apply){
        Spinner row=new Spinner(owner);row.setAdapter(new ArrayAdapter<>(owner,android.R.layout.simple_spinner_dropdown_item,names));
        row.setSelection(Math.max(0,index));row.setMinimumHeight(dp(48));group.addView(row);
        row.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> a,View v,int n,long id){apply.set(n);}
            public void onNothingSelected(AdapterView<?> a){}
        });
        return row;
    }
    private void slider(String name,String key,int min,int max,int initial,String suffix){
        TextView text=label("",16,WHITE);group.addView(text);
        SeekBar bar=new SeekBar(owner);bar.setMax(max-min);bar.setMinimumHeight(dp(44));
        bar.setProgressTintList(ColorStateList.valueOf(GOLD));bar.setThumbTintList(ColorStateList.valueOf(WHITE));
        boolean speed=key.equals("speed");
        int current=speed?Math.round(p.getFloat(key,1f)*10):p.getInt(key,initial);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar v){}
            public void onStopTrackingTouch(SeekBar v){}
            public void onProgressChanged(SeekBar v,int value,boolean user){
                int n=min+value;
                text.setText(name+"   ·   "+(speed?String.format(Locale.US,"%.1f",n/10f):String.valueOf(n))+suffix);
                if(user){
                    if(speed)p.edit().putFloat(key,n/10f).apply();else p.edit().putInt(key,n).apply();
                }
            }
        });
        bar.setProgress(current-min);
        text.setText(name+"   ·   "+(speed?String.format(Locale.US,"%.1f",current/10f):String.valueOf(current))+suffix);
        group.addView(bar);
    }
    private void engine(){
        card("BỘ DỊCH");
        RadioGroup options=new RadioGroup(owner);
        for(String name:new String[]{"Dịch máy","Google Gemini"}){
            RadioButton row=new RadioButton(owner);row.setText(name);row.setTextSize(17);row.setMinHeight(dp(50));row.setId(View.generateViewId());
            row.setButtonTintList(ColorStateList.valueOf(GOLD));options.addView(row);
        }
        options.check(options.getChildAt(p.getBoolean("gemini",false)?1:0).getId());
        options.setOnCheckedChangeListener((g,id)->p.edit().putBoolean("gemini",id==options.getChildAt(1).getId()).apply());group.addView(options);
        help("Dịch máy chạy trên thiết bị. Chọn Gemini để dịch bằng AI. Google có thể tính phí theo mức sử dụng.");
        card("KHÓA GEMINI CÁ NHÂN");
        sheet.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        help("Khóa được mã hóa bằng Android Keystore. Khi dịch trực tiếp, ứng dụng gửi chữ và tên game tới Google Gemini 3.5 Flash-Lite. Không gửi khóa cho Companion.");
        TextView status=label(Gemini.has(owner)?"Đã lưu khóa trên máy":"Chưa lưu khóa",15,GOLD);
        group.addView(status);
        EditText apiKey=new EditText(owner);
        apiKey.setHint("Khóa API Gemini");
        apiKey.setSingleLine(true);
        apiKey.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        apiKey.setSaveEnabled(false);
        apiKey.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        apiKey.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        group.addView(apiKey);
        action("Lưu khóa Gemini",()->{
            String key=apiKey.getText().toString().trim();
            if(!key.matches("[A-Za-z0-9_-]{20,256}")){apiKey.setError("Kiểm tra định dạng khóa API");return;}
            apiKey.getText().clear();
            updateKey(status,key);
        });
        action("Xóa khóa Gemini",()->{
            apiKey.getText().clear();
            updateKey(status,null);
        });
        action("Lấy khóa tại Google AI Studio  ↗",()->{
            try{owner.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://aistudio.google.com/apikey")));}
            catch(ActivityNotFoundException e){toast("Cần trình duyệt");}
        });
        card("COMPANION");
        help("Ngữ cảnh hội thoại, ViNeu và đồng bộ TV cần máy chủ Companion.");
        slider("Số câu trước gửi kèm","context",0,6,0," câu");
        EditText url=new EditText(owner);url.setHint("https://máy-chủ-companion");url.setSingleLine(true);url.setText(p.getString("server",""));group.addView(url);
        action("Lưu địa chỉ",()->{
            String value=url.getText().toString().trim();
            Uri u=Uri.parse(value);
            if(!value.isEmpty()&&(!"https".equals(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null)){
                url.setError("Nhập URL HTTPS, không kèm mã truy cập");return;
            }
            p.edit().putString("server",value).apply();toast("Đã lưu địa chỉ");
        });
        help("Nhập mã Companion riêng trong màn hình ghép máy trước khi chơi.");
        link("Phong cách dịch theo game","profiles");
    }
    private static final java.util.concurrent.Executor keyWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private void updateKey(TextView status,String key){
        status.setText("Đang cập nhật…");
        keyWorker.execute(()->{
            String message;
            try{
                if(key==null)Gemini.clear(owner);else Gemini.save(owner,key);
                message=key==null?"Đã xóa khóa":"Đã lưu khóa trên máy";
            }catch(Exception e){message="Không thể cập nhật khóa. Kiểm tra Android Keystore.";}
            String result=message;
            owner.runOnUiThread(()->{if(sheet.isShowing())status.setText(result);});
        });
    }
    private void captions(){
        card("HIỂN THỊ");
        toggle("Hiện câu gốc","bilingual",false);
        toggle("Giữ câu đủ lâu để đọc","hold",true);
        slider("Thời gian giữ tối thiểu","seconds",2,8,4," giây");
        card("KIỂU PHỤ ĐỀ");
        CaptionView example=new CaptionView(owner);
        example.setTag("captionPreview");
        example.setText("Này, đợi đã!\nCùng mở cánh cửa này nhé.");
        group.addView(example,new LinearLayout.LayoutParams(-1,-2));
        slider("Cỡ chữ","size",70,160,100,"%");
        help("Màu chữ");
        choose(CaptionView.NAMES,CaptionView.index(p,"captionColor",0),n->p.edit().putInt("captionColor",n).apply());
        help("Màu viền chữ");
        choose(CaptionView.NAMES,CaptionView.index(p,"captionEdge",1),n->p.edit().putInt("captionEdge",n).apply());
        slider("Độ dày viền","captionStroke",0,4,1," dp");
        help("Chọn 0 để tắt viền. Thay đổi áp dụng ngay cho phụ đề trong game, video web và lớp dịch nổi.");
        card("NHẬN DIỆN CHỮ");
        slider("Số lần quét mỗi giây","frequency",1,6,3,"");
        help("Giảm tần suất khi máy nóng. Câu mới luôn thay thế câu trước ngay khi dịch xong.");
    }
    private void voice(){
        card("GIỌNG ĐỌC");
        toggle("Đọc phụ đề","voice",false);
        choose(VOICES,p.getInt("speaker",0),n->p.edit().putInt("speaker",n).apply());
        help("Giọng vùng miền cần Gemini qua Companion có ViNeu. Dịch máy dùng giọng hệ thống.");
        link("Giọng theo nhân vật","cast");
        card("NHỊP ĐỌC");
        slider("Tốc độ đọc","speed",8,20,10,"×");
        toggle("Nhịp theo cảm xúc khi dùng Gemini","emotion",false);
        help("Khi lời thoại dồn dập, ứng dụng ưu tiên câu mới nhất.");
        EditText code=new EditText(owner);code.setInputType(129);code.setSingleLine(true);code.setSaveEnabled(false);
        code.setHint("Mã Companion để nghe thử ViNeu");group.addView(code);
        action("▶   Nghe thử",()->{
            int ticket=++generation;
            if(sample!=null){sample.release();sample=null;}
            int index=p.getInt("speaker",0);
            if(index>0){
                String server=p.getString("server","");
                if(!server.startsWith("https://")||code.length()<24){toast("Cần địa chỉ HTTPS trong Cách dịch và mã Companion");return;}
                String key=code.getText().toString();
                toast("Đang tải giọng mẫu…");
                new Thread(()->{
                    javax.net.ssl.HttpsURLConnection conn=null;
                    try{
                        java.net.URL url=new java.net.URL(new java.net.URL(server),"/v1/cue");
                        if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null)throw new IllegalArgumentException();
                        conn=(javax.net.ssl.HttpsURLConnection)url.openConnection();
                        byte[] payload=new JSONObject().put("seq",0).put("source","vi").put("engine","gemini")
                            .put("voice",VOICES[index].split(" · ")[1]).put("speed",p.getFloat("speed",1f))
                            .put("data","Sẵn sàng lên đường. Hãy cùng nhau khám phá thế giới mới!").toString().getBytes("UTF-8");
                        byte[] data=android.util.Base64.decode(Spoken.request(conn,key,payload,true).getString("wav"),android.util.Base64.DEFAULT);
                        owner.runOnUiThread(()->{
                            if(ticket!=generation||!sheet.isShowing())return;
                            try{
                                sample=new android.media.MediaPlayer();sample.setDataSource(Spoken.source(data));
                                sample.setOnPreparedListener(player->{if(ticket==generation)player.start();});
                                sample.prepareAsync();
                            }catch(Exception ex){toast("Không phát được giọng mẫu");}
                        });
                    }catch(Exception e){owner.runOnUiThread(()->{if(ticket==generation)toast("Chưa nhận được giọng mẫu từ Companion");});}
                    finally{if(conn!=null)conn.disconnect();}
                }).start();
                return;
            }
            if(preview!=null)preview.shutdown();
            preview=new TextToSpeech(owner,result->owner.runOnUiThread(()->{
                if(ticket!=generation||preview==null||!sheet.isShowing())return;
                if(result!=0||preview.setLanguage(Locale.forLanguageTag("vi-VN"))<0){toast("Thiết bị chưa có giọng Việt");return;}
                preview.setSpeechRate(p.getFloat("speed",1f));
                preview.speak("Sẵn sàng lên đường. Hãy cùng nhau khám phá thế giới mới!",TextToSpeech.QUEUE_FLUSH,null,"preview");
            }));
        });
    }
    private void profiles(){
        String id=p.getString("game","default");
        card("HỒ SƠ ĐANG DÙNG");
        group.addView(label(p.getString("gameTitle","Mặc định"),18,WHITE));help(id);
        Spinner tone=choose(new String[]{"Tự nhiên","Sát nghĩa","Ngắn gọn","Điện ảnh","Đời thường","Trang trọng","Kỳ ảo","Quân sự","Hài hước","Prompt riêng"},Arrays.asList(STYLE).indexOf(p.getString("style."+id,"natural")),n->p.edit().putString("style."+id,STYLE[n]).apply());
        EditText prompt=new EditText(owner);
        prompt.setHint("Ví dụ: Dùng ta và ngươi, giữ nguyên tên kỹ năng.");
        prompt.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1000)});
        prompt.setText(p.getString("prompt."+id,""));group.addView(prompt);
        action("Lưu và dùng prompt riêng",()->{
            String value=prompt.getText().toString().trim();
            if(value.isEmpty()){prompt.setError("Nhập cách dịch bạn muốn");return;}
            p.edit().putString("prompt."+id,value).putString("style."+id,"custom").apply();
            tone.setSelection(STYLE.length-1);toast("Đã lưu cho game này");
        });
        help("Phong cách và prompt áp dụng khi dịch bằng Gemini. Không nhập thông tin bí mật.");
        action("Chọn trong Kho game   ›",()->{sheet.dismiss();owner.startActivity(new Intent(owner,Play.class).putExtra("catalog",true));});
        link("Giọng theo nhân vật","cast");
        if(!id.equals("default"))action("Xóa hồ sơ này",()->new AlertDialog.Builder(owner).setMessage("Xóa tùy chỉnh dịch và giọng đọc của hồ sơ này?").setNegativeButton("Hủy",null)
            .setPositiveButton("Xóa",(d,w)->{
                Set<String> known=new HashSet<>(p.getStringSet("known",Collections.emptySet()));known.remove(id);
                p.edit().remove("localVoices."+id).remove("cast."+id).remove("prompt."+id).remove("style."+id).remove("title."+id).putStringSet("known",known).apply();
                select(owner,"default","Mặc định");sheet.dismiss();
            }).show());
        card("ĐỔI HỒ SƠ");
        action("Mặc định",()->{select(owner,"default","Mặc định");sheet.dismiss();});
        for(String key:new TreeSet<>(p.getStringSet("known",Collections.emptySet()))){
            String title=p.getString("title."+key,key);action(title,()->{select(owner,key,title);sheet.dismiss();});
        }
    }
    private void cast(){
        String id=p.getString("game","default"),key="cast."+id,localKey="localVoices."+id;
        card(p.getString("gameTitle","Mặc định"));
        final JSONObject saved,local;
        try{saved=new JSONObject(p.getString(key,"{}"));local=new JSONObject(p.getString(localKey,"{}"));}
        catch(Exception e){help("Không đọc được cấu hình giọng.");return;}
        EditText actor=new EditText(owner);actor.setHint("Tên nhân vật");actor.setSingleLine(true);group.addView(actor);
        help("Giọng ViNeu qua Companion");
        Spinner voices=choose(Arrays.copyOfRange(VOICES,1,VOICES.length),0,n->{});
        help("Giọng tiếng Việt trên thiết bị");
        Spinner installed=choose(new String[]{"Tự động"},0,n->{});
        TextView pitchLabel=label("Cao độ · 100%",15,WHITE);group.addView(pitchLabel);
        SeekBar pitch=new SeekBar(owner);pitch.setMax(70);pitch.setProgress(30);group.addView(pitch);
        pitch.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar v){}
            public void onStopTrackingTouch(SeekBar v){}
            public void onProgressChanged(SeekBar v,int value,boolean user){pitchLabel.setText("Cao độ · "+(70+value)+"%");}
        });
        ArrayList<android.speech.tts.Voice> available=new ArrayList<>();
        String[] requested={""};
        Runnable selectLocal=()->{
            installed.setSelection(0);
            for(int n=0;n<available.size();n++)
                if(available.get(n).getName().equals(requested[0]))installed.setSelection(n+1);
        };
        preview=new TextToSpeech(owner,result->owner.runOnUiThread(()->{
            if(result!=0||preview==null||!sheet.isShowing())return;
            available.addAll(CharacterSpeech.installed(preview));
            ArrayList<String> names=new ArrayList<>();names.add("Tự động");
            for(android.speech.tts.Voice v:available)names.add(v.getName());
            installed.setAdapter(new ArrayAdapter<>(owner,android.R.layout.simple_spinner_dropdown_item,names));
            selectLocal.run();
        }));
        action("Nghe thử trên máy",()->{
            if(preview==null||preview.setLanguage(Locale.forLanguageTag("vi-VN"))<0){toast("Cần cài giọng tiếng Việt");return;}
            int pos=installed.getSelectedItemPosition();
            if(!available.isEmpty())preview.setVoice(available.get(pos>0?pos-1:voices.getSelectedItemPosition()%available.size()));
            preview.setPitch((pitch.getProgress()+70)/100f);
            preview.setSpeechRate(p.getFloat("speed",1f));
            preview.speak("Tôi là "+actor.getText()+". Đi cùng tôi nhé!",TextToSpeech.QUEUE_FLUSH,null,"cast");
        });
        action("Lưu giọng",()->{
            String name=actor.getText().toString().trim();
            if(name.isEmpty()||name.length()>48||saved.length()>=128&&!saved.has(name)){actor.setError("Tên 1–48 ký tự, tối đa 128 nhân vật");return;}
            try{
                saved.put(name,voices.getSelectedItem().toString().split(" · ")[1]);
                local.put(name,new JSONObject().put("pitch",pitch.getProgress()+70)
                    .put("voice",installed.getSelectedItemPosition()>0?installed.getSelectedItem().toString():""));
            }catch(Exception e){return;}
            p.edit().putString(key,saved.toString()).putString(localKey,local.toString()).apply();sheet.dismiss();show(owner,"cast");
        });
        help("Dùng đúng tên trước dấu hai chấm hoặc gạch ngang. Bật Đọc phụ đề để nghe. Chạm tên để chỉnh, giữ để xóa.");
        Iterator<String> names=saved.keys();
        while(names.hasNext()){
            String name=names.next();
            TextView row=label(name+"  ·  "+saved.optString(name)+"  ›",17,GOLD);
            row.setMinimumHeight(dp(48));group.addView(row);
            row.setOnClickListener(v->{
                actor.setText(name);actor.requestFocus();
                for(int i=1;i<VOICES.length;i++)if(VOICES[i].endsWith(" · "+saved.optString(name)))voices.setSelection(i-1);
                JSONObject option=local.optJSONObject(name);
                pitch.setProgress(option==null?30:option.optInt("pitch",100)-70);
                requested[0]=option==null?"":option.optString("voice","");
                selectLocal.run();
                ((ScrollView)stack.getParent()).smoothScrollTo(0,0);
            });
            row.setOnLongClickListener(v->{
                new AlertDialog.Builder(owner).setMessage("Xóa giọng của "+name+"?").setNegativeButton("Hủy",null)
                    .setPositiveButton("Xóa",(d,w)->{
                        saved.remove(name);local.remove(name);
                        p.edit().putString(key,saved.toString()).putString(localKey,local.toString()).apply();sheet.dismiss();show(owner,"cast");
                    }).show();
                return true;
            });
        }
    }
    private void tv(){
        sheet.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        card("GHÉP ĐÔI VỚI TV");
        help("Trên trình duyệt TV, mở địa chỉ HTTPS của Companion kèm /tv/pair. Nhập mã 8 chữ số hiện trên TV vào điện thoại.");
        String connected=TvSender.address();
        EditText host=new EditText(owner);
        host.setSingleLine(true);host.setSaveEnabled(false);host.setHint("https://máy-chủ-companion");
        host.setText(connected.isEmpty()?p.getString("server",""):connected);
        group.addView(host);
        EditText key=new EditText(owner);
        key.setSingleLine(true);key.setSaveEnabled(false);key.setInputType(129);
        key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        key.setHint("Mã Companion (HGH_TOKEN)");group.addView(key);
        EditText code=new EditText(owner);
        code.setSingleLine(true);code.setSaveEnabled(false);code.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        code.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(8)});
        code.setHint("Mã TV 8 chữ số");group.addView(code);
        help("Khi ghép, phụ đề game, video web và dịch nổi sẽ gửi tới TV qua máy chủ này cho đến khi ngắt hoặc phiên hết hạn. Không lưu mã trên máy.");
        TextView status=label(connected.isEmpty()?"Chưa ghép TV":"Đã kết nối TV · "+connected,15,GOLD);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        group.addView(status);
        TvSender.Report report=message->{if(sheet.isShowing())status.setText(message);};
        action("Ghép TV",()->{
            String token=key.getText().toString().trim();
            String digits=code.getText().toString();
            key.getText().clear();code.getText().clear();
            TvSender.pair(host.getText().toString(),token,digits,report);
        });
        action("Gửi phụ đề thử",()->TvSender.test(owner,report));
        action("Ngắt kết nối TV",()->TvSender.disconnect(report));
        link("Kiểu phụ đề","captions");
        help("Trang TV chỉ hiển thị phụ đề trong trình duyệt. Muốn phủ chữ lên hình HDMI cần thiết bị hỗ trợ lớp phủ.");
        card("KÊNH COMPANION CŨ");
        help("Nếu máy chủ đã đặt HGH_TV_GAME và HGH_TV_TOKEN riêng, mở /tv trên TV rồi nhập mã kênh. Chế độ này chỉ nhận câu dịch qua Companion.");
    }
    private void toast(String message){Toast.makeText(owner,message,Toast.LENGTH_SHORT).show();}
}
