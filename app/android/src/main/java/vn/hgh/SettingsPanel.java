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
    // Selections are saved by position: only append, and keep PITCH the same length.
    static final String[] VOICES={"Giọng hệ thống","Bắc · Minh Quân","Bắc · Mai Anh","Trung · Quang Sơn","Trung · Ngọc Trân","Nam · Adam","Nam · Kim Thanh",
        "Bắc · Anh Khôi","Bắc · Minh Đức","Bắc · Mạnh Dũng","Bắc · Ngọc Huyền","Bắc · Ngọc Linh","Bắc · Phạm Tuyên","Bắc · Quỳnh Anh","Bắc · Thanh Bình","Bắc · Trúc Ly","Bắc · Xuân Vĩnh","Bắc · Đoan Trang",
        "Nam · Minh Triết","Nam · Mỹ Duyên","Nam · Thái Sơn","Nam · Thùy Dung","Nam · Thục Đoan","Nam · Đức Trí",
        "Edge Neural · vi-VN-HoaiMyNeural","Edge Neural · vi-VN-NamMinhNeural"};
    static final float[] PITCH={1f,.90f,1.08f,.96f,1.15f,.84f,1.03f,
        .93f,.88f,.86f,1.10f,1.06f,.91f,1.12f,.95f,1.14f,.98f,1.05f,
        .89f,1.09f,.92f,1.07f,1.13f,.87f,
        1.08f,.88f};
    private static final String[] STYLE={"natural","literal","concise","cinematic","casual","formal","fantasy","military","siblings","gritty","western","podcast","narration","news","study","humorous","custom"};
    private static final int GOLD=0xffd9b675, INK=0xff09090c, SURFACE=0xff141419, BORDER=0x26ffffff, WHITE=0xfff4f2ed, SUB=0xff9b9a9f;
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
        sheet.setOnDismissListener(d->{generation++;if(sample!=null){sample.release();sample=null;}if(preview!=null){preview.shutdown();preview=null;}});
        String name;
        switch(page){
            case "voice":name="Giọng đọc";break;
            case "engine":name="Cách dịch";break;
            case "profiles":name="Hồ sơ game";break;
            case "ocr":name="Nhận diện/OCR";break;
            case "captions":name="Phụ đề";break;
            case "tv":name="Phụ đề trên TV";break;
            case "cast":name="Giọng theo nhân vật";break;
            default:name="Cài đặt";
        }
        LinearLayout header=new LinearLayout(owner);
        header.setGravity(Gravity.CENTER_VERTICAL);stack.addView(header);
        ImageView icon=new ImageView(owner);icon.setImageResource(R.drawable.hghmark);
        GradientDrawable iconBg=new GradientDrawable();iconBg.setCornerRadius(dp(10));iconBg.setColor(0xff000000);
        iconBg.setStroke(Math.max(1,dp(1)/2),0x59d9b675);icon.setBackground(iconBg);icon.setClipToOutline(true);
        LinearLayout.LayoutParams iconLp=new LinearLayout.LayoutParams(dp(36),dp(36));iconLp.rightMargin=dp(12);
        header.addView(icon,iconLp);
        TextView title=label(name,20,WHITE);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView done=label("Xong",16,GOLD);
        done.setMinimumHeight(dp(44));done.setGravity(Gravity.CENTER);
        done.setOnClickListener(v->sheet.dismiss());header.addView(done);
        switch(page){
            case "voice":voice();break;
            case "engine":engine();break;
            case "profiles":profiles();break;
            case "ocr":recognition();break;
            case "captions":captions();break;
            case "tv":tv();break;
            case "cast":cast();break;
            default:
                card("TRẢI NGHIỆM");
                link("Cách dịch","engine");link("Giọng đọc","voice");link("Phụ đề","captions");link("Hồ sơ game","profiles");link("Phụ đề trên TV","tv");
                card("HGH Translator");
                help("Nhận dạng chữ trên điện thoại bằng ML Kit. Dịch Gemini gửi lời thoại đến Google bằng khóa cá nhân khi bạn chọn Gemini.");
        }
        sheet.show();
    }
    private int dp(int n){return Math.round(n*owner.getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size,int color){
        TextView v=new TextView(owner);v.setText(text);v.setTextSize(size);v.setTextColor(color);
        v.setPadding(dp(4),dp(9),dp(4),dp(9));return v;
    }
    private void card(String title){
        TextView tag=label(title,12,SUB);tag.setLetterSpacing(.08f);tag.setPadding(dp(6),dp(22),0,dp(8));stack.addView(tag);
        group=new LinearLayout(owner);group.setOrientation(LinearLayout.VERTICAL);group.setPadding(dp(14),dp(8),dp(14),dp(10));
        GradientDrawable shape=new GradientDrawable();shape.setColor(SURFACE);shape.setCornerRadius(dp(14));shape.setStroke(Math.max(1,dp(1)/2),BORDER);
        group.setBackground(shape);stack.addView(group);
    }
    private void help(String text){group.addView(label(text,13,SUB));}
    private void action(String name,Runnable run){
        TextView row=label(name,15,GOLD);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinHeight(dp(48));
        row.setOnClickListener(v->run.run());group.addView(row);
    }
    private void link(String label,String page){action(label+"   ›",()->show(owner,page));}
    private Switch toggle(String text,String key,boolean fallback){
        Switch row=new Switch(owner);row.setText(text);row.setTextSize(15);row.setTextColor(WHITE);row.setMinHeight(dp(48));row.setSwitchPadding(dp(10));
        row.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{GOLD,0xff3a3a40}));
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
        current=Math.max(min,Math.min(max,current));
        bar.setProgress(current-min);
        text.setText(name+"   ·   "+(speed?String.format(Locale.US,"%.1f",current/10f):String.valueOf(current))+suffix);
        group.addView(bar);
    }
    static final String[] TARGETS={"Tiếng Việt","Tiếng Ả Rập","Tiếng Thái","Tiếng Indonesia","Tiếng Hindi","Tiếng Trung (Giản thể)","Tiếng Trung (Phồn thể)","Tiếng Nhật","Tiếng Hàn"};
    static String destination(SharedPreferences prefs){
        int i=prefs.getInt("psTarget",0);
        return TARGETS[i>=0&&i<TARGETS.length?i:0];
    }
    private void engine(){
        card("DỊCH SANG");
        Spinner target=choose(TARGETS,Arrays.asList(TARGETS).indexOf(destination(p)),n->p.edit().putInt("psTarget",n).apply());
        help("Áp dụng cho Gemini và OpenAI trên PlayStation. Giọng đọc và dịch trên máy chỉ hỗ trợ tiếng Việt.");
        help("Chọn cách dịch chữ trong game. Dịch trên máy cần tải gói ngôn ngữ trước.");
        card("BỘ DỊCH");
        slider("Câu dịch trước gửi kèm khi dịch trực tuyến","context",0,10,4," câu");
        RadioGroup options=new RadioGroup(owner);
        for(String name:new String[]{"Dịch trên máy","Google Gemini · Cần khóa","OpenAI · PlayStation"}){
            RadioButton row=new RadioButton(owner);row.setText(name);row.setTextSize(17);row.setMinHeight(dp(50));row.setId(View.generateViewId());
            row.setButtonTintList(ColorStateList.valueOf(GOLD));options.addView(row);
        }
        options.check(options.getChildAt(p.getBoolean("openAI",false)?2:p.getBoolean("gemini",false)?1:0).getId());
        TextView localTarget=label("Tiếng Việt",18,WHITE);group.addView(localTarget,1);
        boolean online=p.getBoolean("openAI",false)||p.getBoolean("gemini",false);
        target.setVisibility(online?View.VISIBLE:View.GONE);
        localTarget.setVisibility(online?View.GONE:View.VISIBLE);
        options.setOnCheckedChangeListener((g,id)->{
            int choice=g.indexOfChild(g.findViewById(id));
            target.setVisibility(choice!=0?View.VISIBLE:View.GONE);
            localTarget.setVisibility(choice==0?View.VISIBLE:View.GONE);
            p.edit().putBoolean("gemini",choice==1).putBoolean("openAI",choice==2).apply();
            if(owner instanceof Play&&((Play)owner).provider.isEnabled())((Play)owner).provider.setSelection(choice);
        });
        group.addView(options);
        help("Chọn dịch trực tuyến để gửi chữ OCR, tên game, chỉ dẫn và ngữ cảnh đến nhà cung cấp đã chọn. Có thể phát sinh phí. OpenAI áp dụng cho phiên PlayStation. Khi dịch sang tiếng Việt gặp lỗi, ứng dụng thử dùng gói trên máy.");
        sheet.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        providerKeys(false);
        providerKeys(true);
        link("Phong cách dịch theo game","profiles");
    }
    private void providerKeys(boolean openAI){
        String provider=openAI?"OpenAI":"Gemini";
        String modelKey=openAI?"openAIModel":"geminiModel";
        card("KHÓA "+provider.toUpperCase(Locale.ROOT)+" CÁ NHÂN");
        help("Khóa lưu riêng trong Android Keystore."+(openAI?" Danh sách do OpenAI trả về có thể gồm model không hỗ trợ Responses API. Hãy chọn model tạo văn bản.":""));
        help("Thêm tối đa 8 khóa của bạn. Khi một khóa hết hạn mức, ứng dụng tạm ngưng khóa đó và thử khóa kế tiếp. Các khóa cùng dự án có thể dùng chung hạn mức.");
        LinearLayout rows=new LinearLayout(owner);
        rows.setOrientation(LinearLayout.VERTICAL);
        group.addView(rows);
        TextView status=label("Đang đọc danh sách khóa…",15,GOLD);
        group.addView(status);
        GeminiKeys keys=openAI?GeminiKeys.openAI(owner):GeminiKeys.get(owner);
        updateKeys(keys,status,rows,null);
        EditText apiKey=new EditText(owner);
        apiKey.setHint("Khóa API "+provider);
        apiKey.setSingleLine(true);
        apiKey.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        apiKey.setSaveEnabled(false);
        apiKey.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        apiKey.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        group.addView(apiKey);
        action("Thêm khóa "+provider,()->{
            String key=GeminiKeys.normalize(apiKey.getText().toString());
            if(!GeminiKeys.validFormat(key)){apiKey.setError("Khóa API cần 16–512 ký tự ASCII không chứa khoảng trắng hoặc URL");return;}
            final String savedKey=key;
            apiKey.getText().clear();
            updateKeys(keys,status,rows,()->keys.add(savedKey)?"Đã thêm khóa":"Khóa này đã có trong danh sách.");
        });
        TextView checkReport=label("",13,WHITE);
        checkReport.setPadding(dp(12),dp(10),dp(12),dp(10));
        checkReport.setVisibility(View.GONE);
        android.graphics.drawable.GradientDrawable reportBg=new android.graphics.drawable.GradientDrawable();
        reportBg.setColor(0xff1d212e);
        reportBg.setCornerRadius(dp(12));
        reportBg.setStroke(dp(1),0x55d9b675);
        checkReport.setBackground(reportBg);
        Button checkKey=new Button(owner);
        checkKey.setAllCaps(false);
        checkKey.setText("Kiểm tra khóa "+provider+" (còn dùng được không?)");
        group.addView(checkKey);
        group.addView(checkReport);
        checkKey.setOnClickListener(v->{
            checkKey.setEnabled(false);
            checkReport.setVisibility(View.VISIBLE);
            checkReport.setTextColor(GOLD);
            checkReport.setText("Đang kiểm tra kết nối "+provider+"…");
            new Thread(()->{
                String report=keys.diagnoseAll(openAI);
                boolean allOk=report.contains("✓")&&!report.contains("✕")&&!report.contains("⚠");
                owner.runOnUiThread(()->{
                    if(owner.isFinishing()||owner.isDestroyed()||!sheet.isShowing())return;
                    checkKey.setEnabled(true);
                    checkReport.setTextColor(allOk?0xff5ee6a0:0xffffa39e);
                    checkReport.setText(report);
                    updateKeys(keys,status,rows,null);
                });
            },provider+" key-check").start();
        });
        String currentModel=openAI?OpenAI.selectedModel(owner):Gemini.selectedModel(owner);
        TextView model=label("Model · "+currentModel,16,WHITE);
        group.addView(model);
        Button list=new Button(owner);
        list.setAllCaps(false);
        list.setText("Kiểm tra khóa và chọn model "+provider);
        group.addView(list);
        list.setOnClickListener(v->{
            list.setEnabled(false);
            new Thread(()->{
                try{
                    keys.clearCooldowns();
                    String[] names=openAI?OpenAI.models(owner.getApplicationContext()):Gemini.models(owner.getApplicationContext());
                    owner.runOnUiThread(()->{
                        if(!sheet.isShowing()||owner.isFinishing()||owner.isDestroyed())return;
                        list.setEnabled(true);
                        if(names.length==0){toast("Không có model phù hợp");return;}
                        new AlertDialog.Builder(owner).setTitle("Chọn model · "+provider)
                            .setItems(names,(d,i)->{
                                p.edit().putString(modelKey,names[i]).apply();
                                model.setText("Model · "+names[i]);
                            }).show();
                    });
                }catch(Exception e){
                    String reason=GeminiKeys.shortError(e);
                    owner.runOnUiThread(()->{
                        if(owner.isFinishing()||owner.isDestroyed())return;
                        list.setEnabled(true);
                        status.setText("Lỗi "+provider+": "+reason);
                        if(sheet.isShowing())toast("Lỗi "+provider+": "+reason);
                    });
                }
            },provider+" models").start();
        });
        action("Cập nhật trạng thái",()->updateKeys(keys,status,rows,null));
        if(!openAI)action("Lấy khóa tại Google AI Studio  ↗",()->{
            try{owner.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://aistudio.google.com/apikey")));}
            catch(ActivityNotFoundException e){toast("Cần trình duyệt");}
        });
    }
    private static final java.util.concurrent.Executor keyWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private void updateKeys(GeminiKeys keys,TextView status,LinearLayout rows,java.util.concurrent.Callable<String> change){
        status.setText("Đang cập nhật…");
        keyWorker.execute(()->{
            try{
                String result=change==null?"":change.call();
                List<GeminiKeys.Summary> list=keys.summaries();
                owner.runOnUiThread(()->{
                    if(owner.isFinishing()||owner.isDestroyed()||!sheet.isShowing())return;
                    rows.removeAllViews();
                    int index=0;
                    for(GeminiKeys.Summary item:list){
                        LinearLayout row=new LinearLayout(owner);row.setGravity(Gravity.CENTER_VERTICAL);
                        String title="Khóa "+(++index)+"   "+item.mask;
                        TextView detail=label(title+"\n"+item.state(System.currentTimeMillis()),16,item.active?GOLD:WHITE);
                        row.addView(detail,new LinearLayout.LayoutParams(0,-2,1));
                        TextView remove=label("Xóa",16,0xffff9086);
                        remove.setMinWidth(dp(48));remove.setMinHeight(dp(48));remove.setGravity(Gravity.CENTER);
                        remove.setContentDescription("Xóa "+title);
                        remove.setOnClickListener(v->new AlertDialog.Builder(owner).setTitle("Xóa khóa này?")
                            .setMessage(title).setNegativeButton("Hủy",null)
                            .setPositiveButton("Xóa",(d,w)->updateKeys(keys,status,rows,()->{
                                keys.remove(item.id);return "Đã xóa khóa";
                            })).show());
                        row.addView(remove);rows.addView(row);
                    }
                    status.setText(result.isEmpty()?(list.isEmpty()?"Chưa lưu khóa":list.size()+" / "+GeminiKeys.MAX+" khóa"):result);
                });
            }catch(Exception error){
                String message=error instanceof IllegalStateException?"Đã lưu đủ 8 khóa. Hãy xóa một khóa trước khi thêm.":
                        "Không thể cập nhật khóa. Kiểm tra Android Keystore.";
                owner.runOnUiThread(()->{if(!owner.isFinishing()&&!owner.isDestroyed()&&sheet.isShowing())status.setText(message);});
            }
        });
    }
    private void presets(boolean tv){
        String[] names={"Mèo máy","Chuông vàng","Trắng sáng","Điện ảnh","Truyện tranh","Bạc hà","Hoàng hôn","Hoa anh đào","Tím đêm","Bút mực","Phấn trắng","Thư tay","Đại dương","Màu ngọc","Kẹo bông","Sao băng","Tương phản cao"};
        // Fill, outline, stroke width, bold, handwriting.
        int[][] styles={
            {5,1,2,1,0},
            {2,1,2,1,0},
            {0,1,1,0,0},
            {0,1,3,1,0},
            {1,0,3,1,0},
            {4,1,1,0,0},
            {3,1,2,1,0},
            {6,1,1,0,0},
            {7,1,2,1,0},
            {1,0,2,0,1},
            {0,1,1,0,1},
            {2,1,1,0,1},
            {5,1,2,1,1},
            {4,1,2,1,1},
            {6,1,2,1,1},
            {0,7,3,1,0},
            {2,1,4,1,0}
        };
        action("Đổi kiểu khác (17)   ›",()->new AlertDialog.Builder(owner).setTitle("Kiểu phụ đề")
            .setItems(names,(d,i)->{
                int[] style=styles[i];
                p.edit().putInt(tv?"tvColor":"captionColor",style[0])
                    .putInt(tv?"tvEdge":"captionEdge",style[1])
                    .putInt(tv?"tvStroke":"captionStroke",style[2])
                    .putBoolean(tv?"tvBold":"captionBold",style[3]!=0)
                    .putBoolean(tv?"tvHandwriting":"handwriting",style[4]!=0).apply();
                sheet.dismiss();show(owner,tv?"tv":"captions");
            }).show());
    }
    private void captions(){
        card("HIỂN THỊ");
        slider("Âm lượng giọng đọc","voiceVolume",0,200,100,"%");
        help("Vị trí phụ đề trên điện thoại");
        choose(new String[]{"Trên","Giữa","Dưới"},p.getInt("captionPosition",2),n->p.edit().putInt("captionPosition",n).apply());
        toggle("Thời gian cố định","fixedCaption",false);
        help("Khi bật, phụ đề tự ẩn sau thời gian đã chọn. Khi tắt, phụ đề đi theo lời thoại trong game.");
        toggle("Hiện câu gốc","bilingual",false);
        toggle("Giữ câu đủ lâu để đọc","hold",true);
        toggle("Tự điều chỉnh theo độ dài","adaptiveHold",true);
        help("Khi bật giữ câu, phụ đề dài có thể ở lại đến 8 giây. Câu mới thay ngay khi dịch xong.");
        toggle("Thoại cũ","historyLine",false);
        help("Trong Remote Play, câu trước hiện phía trên trong 3 giây trên điện thoại và TV.");
        slider("Thời gian giữ tối thiểu","seconds",2,8,4," giây");
        card("KIỂU PHỤ ĐỀ");
        CaptionView example=new CaptionView(owner);
        example.setTag("captionPreview");
        example.setText("Này, đợi đã!\nCùng mở cánh cửa này nhé.");
        group.addView(example,new LinearLayout.LayoutParams(-1,-2));
        presets(false);
        slider("Cỡ chữ","size",50,200,100,"%");
        toggle("Chữ đậm","captionBold",false);
        toggle("Kiểu viết tay","handwriting",false);
        help("Màu nền");
        choose(CaptionView.NAMES,CaptionView.index(p,"captionBackground",1),n->p.edit().putInt("captionBackground",n).apply());
        slider("Độ đậm nền","captionOpacity",0,100,69,"%");
        help("Màu chữ");
        choose(CaptionView.NAMES,CaptionView.index(p,"captionColor",0),n->p.edit().putInt("captionColor",n).apply());
        help("Màu viền chữ");
        choose(CaptionView.NAMES,CaptionView.index(p,"captionEdge",1),n->p.edit().putInt("captionEdge",n).apply());
        slider("Độ dày viền","captionStroke",0,4,1," dp");
        help("Chọn 0 để tắt viền. Thay đổi áp dụng ngay cho phụ đề trong game, video web và lớp dịch nổi.");
        recognition();
    }
    private void recognition(){
        card("NHẬN DIỆN CHỮ");
        slider("Số lần quét mỗi giây","frequency",1,10,3,"");
        toggle("Chữ hiện dần · đợi hai lần đọc giống nhau","progressive",false);
        toggle("Giữ câu hiện nhanh (Beta)","quickLine",false);
        help("Trong Remote Play, khi đọc trùng hai lần, ứng dụng chờ thêm tối đa 2 giây để nhận bản dịch nếu chữ biến mất. Câu mới vẫn được ưu tiên.");
        help("Mặc định 3 lần/giây. Thử 4, 6 hoặc 10 cho thoại nhanh. Giảm khi máy nóng. Câu mới luôn thay thế câu trước ngay khi dịch xong.");
    }
    private void voice(){
        card("GIỌNG ĐỌC");
        toggle("Đọc phụ đề","voice",true);
        int selected=p.getInt("speaker",0);
        RadioGroup modes=new RadioGroup(owner);modes.setOrientation(LinearLayout.HORIZONTAL);
        for(String title:new String[]{"Giọng cơ bản","Giọng AI"}){
            RadioButton tab=new RadioButton(owner);tab.setId(View.generateViewId());tab.setText(title);
            tab.setButtonTintList(ColorStateList.valueOf(GOLD));tab.setMinHeight(dp(48));
            modes.addView(tab,new LinearLayout.LayoutParams(0,-2,1));
        }
        group.addView(modes);modes.check(modes.getChildAt(selected>0?1:0).getId());
        Spinner ai=choose(Arrays.copyOfRange(VOICES,1,VOICES.length),Math.max(0,selected-1),n->{
            if(modes.getCheckedRadioButtonId()==modes.getChildAt(1).getId())p.edit().putInt("speaker",n+1).apply();
        });
        ai.setVisibility(selected>0?View.VISIBLE:View.GONE);
        TextView system=label("Chọn hoặc làm mới giọng Việt   ›",16,GOLD);
        system.setMinHeight(dp(48));group.addView(system);system.setVisibility(selected>0?View.GONE:View.VISIBLE);
        system.setOnClickListener(v->{
            int ticket=++generation;
            if(preview!=null)preview.shutdown();
            preview=new TextToSpeech(owner,result->owner.runOnUiThread(()->{
                if(ticket!=generation||preview==null||!sheet.isShowing())return;
                if(result!=0){toast("Không mở được dịch vụ giọng đọc");return;}
                ArrayList<String> names=new ArrayList<>();names.add("Mặc định");
                for(android.speech.tts.Voice voice:CharacterSpeech.installed(preview))names.add(voice.getName());
                new AlertDialog.Builder(owner).setTitle("Giọng Việt trên máy")
                    .setItems(names.toArray(new String[0]),(d,i)->{
                        p.edit().putString("localVoice",i==0?"":names.get(i)).apply();
                        system.setText(names.get(i)+"   ›");
                    }).show();
            }));
        });
        modes.setOnCheckedChangeListener((g,id)->{
            boolean remote=id==g.getChildAt(1).getId();
            ai.setVisibility(remote?View.VISIBLE:View.GONE);system.setVisibility(remote?View.GONE:View.VISIBLE);
            p.edit().putInt("speaker",remote?Math.max(1,ai.getSelectedItemPosition()+1):0).apply();
        });
        help("Chọn giọng hệ thống để dùng TTS trên điện thoại. Giọng vùng miền cần API ViNeu tương thích. Nếu dịch vụ chậm, ứng dụng chuyển sang giọng máy.");
        link("Giọng theo nhân vật","cast");
        card("NHỊP ĐỌC");
        slider("Tốc độ đọc","speed",8,20,10,"×");
        slider("Âm lượng giọng đọc","voiceVolume",0,200,100,"%");
        toggle("Tự đọc nhanh khi câu dồn lại","accelerate",false);
        toggle("Bỏ câu cũ, đọc câu mới ngay","interruptSpeech",true);
        toggle("Đọc theo cảm xúc nhân vật (tự nhận diện)","emotion",true);
        help("Âm lượng trên 100% sẽ khuếch đại tối đa +6 dB khi phát WAV/VieNeu. Khi bật cảm xúc, ứng dụng tự nhận diện vui, buồn, tức giận, sợ hãi, ngạc nhiên, thì thầm, hét lớn và đổi cao độ, tốc độ, âm lượng.");
        card("BỘ MÁY GIỌNG ĐỌC ƯU TIÊN");
        String[] offlineLabels={"Sherpa-ONNX / Piper tiếng Việt","VieNeu v3 Nano/Turbo","Giọng hệ thống (vi-VN)"};
        int curEngine=OfflineSpeech.selectedEngine(owner);
        TextView benchStatus=label("● "+OfflineSpeech.statusSummary(owner),13,0xff34c77b);
        choose(offlineLabels,curEngine,idx->{
            p.edit().putInt("offlineTtsEngine",idx).apply();
            benchStatus.setText("● "+OfflineSpeech.statusSummary(owner));
        });
        group.addView(benchStatus);

        card("GIỌNG SHERPA-ONNX (PIPER TIẾNG VIỆT · 3 MIỀN)");
        help("Chọn vùng miền và tên nhân vật cho giọng đọc offline Sherpa-ONNX.");
        int sherpaReg=Math.max(0,Math.min(3,p.getInt("sherpaRegion",0)));
        String[] sherpaCurList=OfflineSpeech.filterByRegion(OfflineSpeech.SHERPA_VOICES,sherpaReg);
        Spinner sherpaVoiceSpinner=choose(sherpaCurList,OfflineSpeech.indexOf(sherpaCurList,OfflineSpeech.selectedSherpaVoice(owner)),idx->{
            String[] activeList=OfflineSpeech.filterByRegion(OfflineSpeech.SHERPA_VOICES,p.getInt("sherpaRegion",0));
            if(idx>=0&&idx<activeList.length){
                int global=OfflineSpeech.indexOf(OfflineSpeech.SHERPA_VOICES,activeList[idx]);
                p.edit().putInt("sherpaVoice",global).apply();
                benchStatus.setText("● "+OfflineSpeech.statusSummary(owner));
            }
        });
        choose(OfflineSpeech.REGIONS,sherpaReg,reg->{
            p.edit().putInt("sherpaRegion",reg).apply();
            String[] list=OfflineSpeech.filterByRegion(OfflineSpeech.SHERPA_VOICES,reg);
            sherpaVoiceSpinner.setAdapter(new ArrayAdapter<>(owner,android.R.layout.simple_spinner_dropdown_item,list));
            sherpaVoiceSpinner.setSelection(OfflineSpeech.indexOf(list,OfflineSpeech.selectedSherpaVoice(owner)));
        });
        TextView modelDlStatus=label(
            OfflineSpeech.hasSherpaModel(owner)
                ?"✓ Đã có đầy đủ file model ("+(OfflineSpeech.modelBytes(owner)/(1024*1024))+" MB) tại filesDir/sherpa-onnx"
                :"Chưa nạp file model đầy đủ (vits-piper-vi_VN-vais1000-medium, ~63 MB)",
            12, OfflineSpeech.hasSherpaModel(owner)?0xff34c77b:0xffc8c0b4);
        group.addView(modelDlStatus);
        TextView dlBtn=label(OfflineSpeech.hasSherpaModel(owner)?"Tải lại model Sherpa-ONNX (~63 MB)":"Tải model Sherpa-ONNX đầy đủ (~63 MB)",15,GOLD);
        dlBtn.setGravity(Gravity.CENTER_VERTICAL);dlBtn.setMinHeight(dp(48));group.addView(dlBtn);
        dlBtn.setOnClickListener(v->{
            dlBtn.setEnabled(false);
            dlBtn.setAlpha(0.5f);
            modelDlStatus.setText("Đang kết nối tải vits-piper-vi_VN-vais1000-medium...");
            OfflineSpeech.downloadModel(owner,new OfflineSpeech.DownloadCallback(){
                @Override public void onProgress(String msg){
                    owner.runOnUiThread(()->{ if(sheet.isShowing()) modelDlStatus.setText(msg); });
                }
                @Override public void onDone(boolean ok,String msg){
                    owner.runOnUiThread(()->{
                        if(!sheet.isShowing())return;
                        dlBtn.setEnabled(true);
                        dlBtn.setAlpha(1f);
                        dlBtn.setText(OfflineSpeech.hasSherpaModel(owner)?"Tải lại model Sherpa-ONNX (~63 MB)":"Tải model Sherpa-ONNX đầy đủ (~63 MB)");
                        modelDlStatus.setText((ok?"✓ ":"✕ ")+msg);
                        modelDlStatus.setTextColor(ok?0xff34c77b:0xffff6b6b);
                        benchStatus.setText("● "+OfflineSpeech.statusSummary(owner));
                        toast(msg);
                    });
                }
            });
        });
        help("Gồm model.onnx (63 MB), tokens.txt & model.onnx.json chính thức từ k2-fsa. Trong lúc bản build chưa gắn runtime native sherpa-onnx.aar, app tự đọc bằng giọng hệ thống vi-VN để luôn ổn định.");

        card("GIỌNG VINEU V3 (TÊN NHÂN VẬT · 3 MIỀN)");
        help("Lọc tên nhân vật theo 3 miền Bắc / Trung / Nam cho giọng VieNeu v3 Nano/Turbo.");
        String[] allViNeu=Arrays.copyOfRange(VOICES,1,VOICES.length);
        int vnReg=Math.max(0,Math.min(3,p.getInt("vieneuRegion",0)));
        String[] vnList=OfflineSpeech.filterByRegion(allViNeu,vnReg);
        String curVnName=allViNeu[Math.max(0,Math.min(allViNeu.length-1,p.getInt("speaker",1)-1))];
        Spinner vnVoiceSpinner=choose(vnList,OfflineSpeech.indexOf(vnList,curVnName),idx->{
            String[] activeList=OfflineSpeech.filterByRegion(allViNeu,p.getInt("vieneuRegion",0));
            if(idx>=0&&idx<activeList.length){
                int global=OfflineSpeech.indexOf(allViNeu,activeList[idx])+1;
                p.edit().putInt("speaker",global).apply();
            }
        });
        choose(OfflineSpeech.REGIONS,vnReg,reg->{
            p.edit().putInt("vieneuRegion",reg).apply();
            String[] list=OfflineSpeech.filterByRegion(allViNeu,reg);
            vnVoiceSpinner.setAdapter(new ArrayAdapter<>(owner,android.R.layout.simple_spinner_dropdown_item,list));
            String current=allViNeu[Math.max(0,Math.min(allViNeu.length-1,p.getInt("speaker",1)-1))];
            vnVoiceSpinner.setSelection(OfflineSpeech.indexOf(list,current));
        });
        action("Đo thử độ trễ câu đầu & RAM",()->{
            Runtime rt=Runtime.getRuntime();
            long memBefore=(rt.totalMemory()-rt.freeMemory())/(1024*1024);
            long t0=android.os.SystemClock.elapsedRealtime();
            int ticket=++generation;
            if(preview!=null)preview.shutdown();
            preview=new TextToSpeech(owner,res->owner.runOnUiThread(()->{
                if(ticket!=generation||preview==null||!sheet.isShowing())return;
                long firstMs=android.os.SystemClock.elapsedRealtime()-t0;
                long memAfter=(rt.totalMemory()-rt.freeMemory())/(1024*1024);
                long deltaMb=Math.max(0,memAfter-memBefore);
                String report="Khởi tạo TTS: "+firstMs+" ms · RAM: +"+deltaMb+" MB";
                if(res==TextToSpeech.SUCCESS){
                    preview.setLanguage(java.util.Locale.forLanguageTag("vi-VN"));
                    preview.speak("Xin chào, đang kiểm tra giọng đọc tiếng Việt.",TextToSpeech.QUEUE_FLUSH,null,"bench");
                }
                p.edit().putString("vieneuBenchReport",report).apply();
                benchStatus.setText("○ "+report+" (VieNeu cần đo riêng bằng model thực)");
            }));
        });
        card("VINEU · TÙY CHỌN");
        sheet.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        help("Khi chọn giọng ViNeu / Edge Neural, ứng dụng gửi câu tiếng Việt và tên giọng tới địa chỉ đã lưu. Hỗ trợ API tương thích OpenAI /v1/audio/speech trả WAV (VieNeu-TTS v3 Turbo hoặc self-host travisvn/openai-edge-tts với giọng vi-VN-HoaiMyNeural, vi-VN-NamMinhNeural). Chỉ dùng dịch vụ bạn tin cậy.");
        EditText url=new EditText(owner);url.setHint("https://…/v1/audio/speech");url.setSingleLine(true);
        url.setText(ViNeu.url(owner));group.addView(url);
        EditText code=new EditText(owner);code.setInputType(129);code.setSingleLine(true);code.setSaveEnabled(false);
        code.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        code.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        code.setHint("Khóa ViNeu · để trống nếu không cần");group.addView(code);
        help("Lưu với ô khóa trống sẽ xóa khóa cũ. Khóa được mã hóa bằng Android Keystore.");
        action("Lưu cấu hình ViNeu",()->{
            String address=url.getText().toString().trim(),secret=code.getText().toString().trim();
            code.getText().clear();
            keyWorker.execute(()->{
                try{
                    ViNeu.save(owner,address,secret);
                    owner.runOnUiThread(()->toast("Đã lưu cấu hình ViNeu"));
                }catch(Exception e){owner.runOnUiThread(()->toast("Kiểm tra URL HTTPS đầy đủ và khóa ViNeu"));}
            });
        });
        action("Xóa cấu hình ViNeu",()->{
            url.setText("");code.getText().clear();
            keyWorker.execute(()->{
                try{ViNeu.clear(owner);owner.runOnUiThread(()->toast("Đã xóa cấu hình ViNeu"));}
                catch(Exception e){owner.runOnUiThread(()->toast("Chưa xóa được cấu hình"));}
            });
        });
        action("▶   Nghe thử",()->{
            int ticket=++generation;
            if(sample!=null){sample.release();sample=null;}
            String sampleText="Sẵn sàng lên đường. Hãy cùng nhau khám phá thế giới mới!";
            int engine=OfflineSpeech.selectedEngine(owner);
            if(engine==OfflineSpeech.ENGINE_SHERPA&&SherpaRuntime.ready(owner)){
                toast("Đang tổng hợp Sherpa-ONNX…");
                new Thread(()->{
                    byte[] data=SherpaRuntime.synthesize(owner,sampleText,p.getFloat("speed",1f));
                    owner.runOnUiThread(()->{
                        if(ticket!=generation||!sheet.isShowing())return;
                        if(data==null||data.length<44){
                            toast("Sherpa chưa phát được · dùng giọng hệ thống");
                            if(preview!=null)preview.shutdown();
                            preview=new TextToSpeech(owner,result->owner.runOnUiThread(()->{
                                if(ticket!=generation||preview==null||!sheet.isShowing())return;
                                if(result!=0||preview.setLanguage(Locale.forLanguageTag("vi-VN"))<0){toast("Thiết bị chưa có giọng Việt");return;}
                                CharacterSpeech.speak(owner,preview,sampleText,"","preview",p.getFloat("speed",1f));
                            }));
                            return;
                        }
                        try{
                            sample=new android.media.MediaPlayer();sample.setDataSource(Spoken.source(data));
                            sample.setOnPreparedListener(player->{if(ticket==generation){CharacterSpeech.volume(owner,player);player.start();}});
                            sample.prepareAsync();
                        }catch(Exception ex){toast("Không phát được giọng mẫu Sherpa");}
                    });
                }).start();
                return;
            }
            int index=p.getInt("speaker",0);
            if(engine==OfflineSpeech.ENGINE_VIENEU&&index>0&&!ViNeu.url(owner).isEmpty()){
                toast("Đang tải giọng mẫu…");
                new Thread(()->{
                    try{
                        byte[] data=ViNeu.render(owner,sampleText,
                                VOICES[index].split(" · ")[1],p.getFloat("speed",1f));
                        owner.runOnUiThread(()->{
                            if(ticket!=generation||!sheet.isShowing())return;
                            try{
                                sample=new android.media.MediaPlayer();sample.setDataSource(Spoken.source(data));
                                sample.setOnPreparedListener(player->{if(ticket==generation){CharacterSpeech.volume(owner,player);player.start();}});
                                sample.prepareAsync();
                            }catch(Exception ex){toast("Không phát được giọng mẫu");}
                        });
                    }catch(Exception e){owner.runOnUiThread(()->{if(ticket==generation)toast("Chưa nhận được giọng mẫu ViNeu");});}
                }).start();
                return;
            }
            if(index>0&&engine==OfflineSpeech.ENGINE_VIENEU)toast("Chưa cấu hình ViNeu · dùng giọng hệ thống");
            if(preview!=null)preview.shutdown();
            preview=new TextToSpeech(owner,result->owner.runOnUiThread(()->{
                if(ticket!=generation||preview==null||!sheet.isShowing())return;
                if(result!=0||preview.setLanguage(Locale.forLanguageTag("vi-VN"))<0){toast("Thiết bị chưa có giọng Việt");return;}
                CharacterSpeech.speak(owner,preview,sampleText,"","preview",p.getFloat("speed",1f));
            }));
        });
    }
    private void profiles(){
        String id=p.getString("game","default");
        card("HỒ SƠ ĐANG DÙNG");
        group.addView(label(p.getString("gameTitle","Mặc định"),18,WHITE));action("Thêm hồ sơ",()->{
            EditText name=new EditText(owner);name.setHint("Tên game");
            new AlertDialog.Builder(owner).setTitle("Thêm hồ sơ").setView(name).setNegativeButton("Hủy",null)
                .setPositiveButton("Thêm",(d,w)->{
                    String title=name.getText().toString().trim();
                    if(title.isEmpty()){toast("Cần nhập tên game");return;}
                    select(owner,"custom-"+UUID.randomUUID(),title);sheet.dismiss();show(owner,"profiles");
                }).show();
        });
        card("PHONG CÁCH DỊCH");
        Spinner tone=choose(new String[]{"Tự nhiên","Sát nghĩa","Ngắn gọn","Điện ảnh","Đời thường","Trang trọng","Kỳ ảo","Quân sự","Anh–em","Bụi bặm","Cao bồi","Podcast","Thuyết minh","Tin tức","Học tập","Hài hước","Prompt riêng"},Arrays.asList(STYLE).indexOf(p.getString("style."+id,"natural")),n->p.edit().putString("style."+id,STYLE[n]).apply());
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
        help("Phong cách và prompt áp dụng khi dịch trực tuyến. Không nhập thông tin bí mật.");
        action("Chọn trong Kho game   ›",()->{sheet.dismiss();if(owner instanceof Play&&((Play)owner).currentPicker!=null)((Play)owner).chooseLiveGame();else owner.startActivity(new Intent(owner,Play.class).putExtra("catalog",true));});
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
        help("Giọng Sherpa-ONNX (3 miền Việt Nam)");
        Spinner sherpaCast=choose(OfflineSpeech.SHERPA_VOICES,OfflineSpeech.indexOf(OfflineSpeech.SHERPA_VOICES,OfflineSpeech.selectedSherpaVoice(owner)),n->{});
        help("Giọng ViNeu v3 trực tiếp (tên nhân vật & 3 miền)");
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
            CharacterSpeech.chooseLocal(owner,preview);
                preview.setSpeechRate(p.getFloat("speed",1f));
            preview.speak("Tôi là "+actor.getText()+". Đi cùng tôi nhé!",TextToSpeech.QUEUE_FLUSH,CharacterSpeech.params(owner),"cast");
        });
        action("Lưu giọng",()->{
            String name=actor.getText().toString().trim();
            if(name.isEmpty()||name.length()>48||saved.length()>=128&&!saved.has(name)){actor.setError("Tên 1–48 ký tự, tối đa 128 nhân vật");return;}
            try{
                saved.put(name,voices.getSelectedItem().toString().split(" · ")[1]);
                local.put(name,new JSONObject().put("pitch",pitch.getProgress()+70)
                    .put("sherpa",sherpaCast.getSelectedItem().toString())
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
        card("KẾT NỐI TV");
        TvSender.settings(owner,group);
        card("HIỂN THỊ TRÊN TV");
        presets(true);
        slider("Độ dày viền trên TV","tvStroke",0,4,p.getInt("captionStroke",1)," dp");
        help("Vị trí trên TV");
        choose(new String[]{"Trên","Giữa","Dưới"},p.getInt("tvPosition",2),n->p.edit().putInt("tvPosition",n).apply());
        toggle("Chữ đậm trên TV","tvBold",true);
        toggle("Kiểu viết tay trên TV","tvHandwriting",false);
        help("Màu chữ trên TV");
        choose(CaptionView.NAMES,CaptionView.index(p,"tvColor",CaptionView.index(p,"captionColor",0)),n->p.edit().putInt("tvColor",n).apply());
        slider("Cỡ chữ trên TV","tvSize",50,200,p.getInt("size",100),"%");
    }
    private void toast(String message){if(!owner.isFinishing()&&!owner.isDestroyed())Toast.makeText(owner,message,Toast.LENGTH_SHORT).show();}
}
