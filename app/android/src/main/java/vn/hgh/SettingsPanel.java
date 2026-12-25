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
                action("Kiểm tra cập nhật · "+AppUpdater.currentTag(),()->AppUpdater.check(owner,true));
                help("Tự kiểm tra bản phát hành mới trên GitHub Releases khi mở app (tối đa mỗi 6 giờ).");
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
        help("Áp dụng cho Gemini, OpenAI và Groq trên PlayStation. Giọng đọc và dịch trên máy chỉ hỗ trợ tiếng Việt.");
        help("Chọn cách dịch chữ trong game. Dịch trên máy cần tải gói ngôn ngữ trước.");
        card("BỘ DỊCH");
        slider("Câu dịch trước gửi kèm khi dịch trực tuyến","context",0,10,4," câu");
        RadioGroup options=new RadioGroup(owner);
        for(String name:new String[]{"Dịch trên máy","Google Gemini · Cần khóa","OpenAI · PlayStation","Groq · Siêu tốc (Cần khóa)"}){
            RadioButton row=new RadioButton(owner);row.setText(name);row.setTextSize(17);row.setMinHeight(dp(50));row.setId(View.generateViewId());
            row.setButtonTintList(ColorStateList.valueOf(GOLD));options.addView(row);
        }
        int initialChoice=p.getBoolean("groq",false)?3:p.getBoolean("openAI",false)?2:p.getBoolean("gemini",false)?1:0;
        options.check(options.getChildAt(initialChoice).getId());
        TextView localTarget=label("Tiếng Việt",18,WHITE);group.addView(localTarget,1);
        boolean online=initialChoice!=0;
        target.setVisibility(online?View.VISIBLE:View.GONE);
        localTarget.setVisibility(online?View.GONE:View.VISIBLE);
        options.setOnCheckedChangeListener((g,id)->{
            int choice=g.indexOfChild(g.findViewById(id));
            target.setVisibility(choice!=0?View.VISIBLE:View.GONE);
            localTarget.setVisibility(choice==0?View.VISIBLE:View.GONE);
            p.edit().putBoolean("gemini",choice==1).putBoolean("openAI",choice==2).putBoolean("groq",choice==3).apply();
            if(owner instanceof Play&&((Play)owner).provider.isEnabled())((Play)owner).provider.setSelection(choice);
        });
        group.addView(options);
        help("Chọn dịch trực tuyến để gửi chữ OCR, tên game, chỉ dẫn và ngữ cảnh đến nhà cung cấp đã chọn. Khi một nhà cung cấp bị lỗi hoặc 429, ứng dụng tự động dự phòng sang các khóa khác đã lưu (Gemini, Groq, OpenAI).");
        sheet.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        providerKeys(false);
        providerKeys(true);
        groqKeys();
        link("Phong cách dịch theo game","profiles");
    }
    private void groqKeys(){
        card("KHÓA GROQ CÁ NHÂN (SIÊU TỐC)");
        help("Khóa Groq (bắt đầu bằng gsk_) lưu an toàn trong Android Keystore. Hỗ trợ cả dịch chính lẫn tự động dự phòng khi Gemini/OpenAI gặp 429. Mặc định dùng model " + CompatChat.DEFAULT_GROQ_MODEL + ".");
        LinearLayout rows=new LinearLayout(owner);
        rows.setOrientation(LinearLayout.VERTICAL);
        group.addView(rows);
        TextView status=label("Đang đọc danh sách khóa…",15,GOLD);
        group.addView(status);
        GeminiKeys keys=GeminiKeys.groq(owner);
        updateKeys(keys,status,rows,null);
        EditText apiKey=new EditText(owner);
        apiKey.setHint("Khóa API Groq (gsk_…)");
        apiKey.setSingleLine(true);
        apiKey.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        apiKey.setSaveEnabled(false);
        apiKey.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        apiKey.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        group.addView(apiKey);
        action("Thêm khóa Groq",()->{
            String key=GeminiKeys.normalize(apiKey.getText().toString());
            if(!GeminiKeys.validFormat(key)){apiKey.setError("Khóa API cần 16–512 ký tự ASCII không chứa khoảng trắng hoặc URL");return;}
            final String savedKey=key;
            apiKey.getText().clear();
            updateKeys(keys,status,rows,()->keys.add(savedKey)?"Đã thêm khóa Groq":"Khóa này đã có trong danh sách.");
        });
        TextView checkReport=label("",13,WHITE);
        checkReport.setPadding(dp(12),dp(10),dp(12),dp(10));
        checkReport.setVisibility(View.GONE);
        android.graphics.drawable.GradientDrawable reportBg=new android.graphics.drawable.GradientDrawable();
        reportBg.setColor(0xff1d212e);reportBg.setCornerRadius(dp(12));reportBg.setStroke(dp(1),0x55d9b675);
        checkReport.setBackground(reportBg);
        Button checkKey=new Button(owner);
        checkKey.setAllCaps(false);
        checkKey.setText("Kiểm tra khóa Groq (còn dùng được không?)");
        group.addView(checkKey);
        group.addView(checkReport);
        checkKey.setOnClickListener(v->{
            checkKey.setEnabled(false);
            checkReport.setVisibility(View.VISIBLE);
            checkReport.setTextColor(GOLD);
            checkReport.setText("Đang kiểm tra kết nối Groq…");
            new Thread(()->{
                String report=keys.diagnoseGroq();
                boolean allOk=report.contains("✓")&&!report.contains("✕")&&!report.contains("⚠");
                owner.runOnUiThread(()->{
                    if(owner.isFinishing()||owner.isDestroyed()||!sheet.isShowing())return;
                    checkKey.setEnabled(true);
                    checkReport.setTextColor(allOk?0xff5ee6a0:0xffffa39e);
                    checkReport.setText(report);
                    updateKeys(keys,status,rows,null);
                });
            },"Groq key-check").start();
        });
        TextView model=label("Model · "+CompatChat.selectedGroqModel(owner),16,WHITE);
        group.addView(model);
        Button list=new Button(owner);
        list.setAllCaps(false);
        list.setText("Kiểm tra khóa và chọn model Groq");
        group.addView(list);
        list.setOnClickListener(v->{
            list.setEnabled(false);
            new Thread(()->{
                try{
                    keys.clearCooldowns();
                    String[] names=CompatChat.groqModels(owner.getApplicationContext());
                    owner.runOnUiThread(()->{
                        if(!sheet.isShowing()||owner.isFinishing()||owner.isDestroyed())return;
                        list.setEnabled(true);
                        if(names.length==0){toast("Không có model phù hợp");return;}
                        new AlertDialog.Builder(owner).setTitle("Chọn model · Groq")
                            .setItems(names,(d,i)->{
                                p.edit().putString("groqModel",names[i]).apply();
                                model.setText("Model · "+names[i]);
                            }).show();
                    });
                }catch(Exception e){
                    String reason=GeminiKeys.shortError(e);
                    owner.runOnUiThread(()->{
                        if(owner.isFinishing()||owner.isDestroyed())return;
                        list.setEnabled(true);
                        status.setText("Lỗi Groq: "+reason);
                        if(sheet.isShowing())toast("Lỗi Groq: "+reason);
                    });
                }
            },"Groq models").start();
        });
        action("Cập nhật trạng thái",()->updateKeys(keys,status,rows,null));
        action("Lấy khóa tại GroqCloud  ↗",()->{
            try{owner.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://console.groq.com/keys")));}
            catch(ActivityNotFoundException e){toast("Cần trình duyệt");}
        });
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
        toggle("Chế độ chỉ nghe (ẩn phụ đề)","audioOnly",false);
        help("Khi bật chỉ nghe, phụ đề trên màn hình được ẩn nhưng ứng dụng vẫn tự dịch và đọc thoại (hoặc gửi sang TV).");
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
        toggle("Tự động tìm vị trí phụ đề (ưu tiên vùng đáy 90% × 30%)",OcrRegion.PREF_AUTO_DETECT,true);
        slider("Số lần quét mỗi giây","frequency",1,10,3,"");
        toggle("Chữ hiện dần · đợi hai lần đọc giống nhau","progressive",false);
        toggle("Giữ câu hiện nhanh (Beta)","quickLine",false);
        help("Mặc định quét vùng đáy rộng 90%, cao 30% (cách đáy 5%). Tự mở rộng tìm phụ đề giữa/trên nếu không thấy chữ, và không bao giờ ghi đè khung bạn tự chỉnh riêng cho từng game.");
        help("Mặc định 3 lần/giây. Thử 4, 6 hoặc 10 cho thoại nhanh. Giảm khi máy nóng. Câu mới luôn thay thế câu trước ngay khi dịch xong.");
    }
    private void voice(){
        card("GIỌNG ĐỌC");
        toggle("Đọc phụ đề","voice",true);
        int savedEngine=OfflineSpeech.selectedEngine(owner);
        if(savedEngine==OfflineSpeech.ENGINE_VIENEU){
            p.edit().putInt("offlineTtsEngine",OfflineSpeech.ENGINE_SHERPA).putInt("speaker",0).apply();
            savedEngine=OfflineSpeech.ENGINE_SHERPA;
        }
        RadioGroup tabs=new RadioGroup(owner);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton tabAi=new RadioButton(owner);
        tabAi.setId(View.generateViewId());
        tabAi.setText("Giọng AI");
        tabAi.setTextColor(WHITE);
        tabAi.setButtonTintList(ColorStateList.valueOf(GOLD));
        tabAi.setMinHeight(dp(48));
        RadioButton tabSherpa=new RadioButton(owner);
        tabSherpa.setId(View.generateViewId());
        tabSherpa.setText("Giọng máy");
        tabSherpa.setTextColor(WHITE);
        tabSherpa.setButtonTintList(ColorStateList.valueOf(GOLD));
        tabSherpa.setMinHeight(dp(48));
        RadioButton tabBasic=new RadioButton(owner);
        tabBasic.setId(View.generateViewId());
        tabBasic.setText("Giọng cơ bản");
        tabBasic.setTextColor(WHITE);
        tabBasic.setButtonTintList(ColorStateList.valueOf(GOLD));
        tabBasic.setMinHeight(dp(48));
        tabs.addView(tabAi,new LinearLayout.LayoutParams(0,-2,1));
        tabs.addView(tabSherpa,new LinearLayout.LayoutParams(0,-2,1));
        tabs.addView(tabBasic,new LinearLayout.LayoutParams(0,-2,1));
        group.addView(tabs);
        tabs.check(savedEngine==OfflineSpeech.ENGINE_CLOUD?tabAi.getId()
                :savedEngine==OfflineSpeech.ENGINE_SYSTEM?tabBasic.getId()
                :tabSherpa.getId());
        TextView benchStatus=label("● "+OfflineSpeech.statusSummary(owner),13,0xff34c77b);
        Runnable[] syncVisibility=new Runnable[1];
        tabs.setOnCheckedChangeListener((g,id)->{
            int engine=id==tabAi.getId()?OfflineSpeech.ENGINE_CLOUD
                    :id==tabBasic.getId()?OfflineSpeech.ENGINE_SYSTEM
                    :OfflineSpeech.ENGINE_SHERPA;
            p.edit().putInt("offlineTtsEngine",engine).putInt("speaker",0).apply();
            benchStatus.setText("● "+OfflineSpeech.statusSummary(owner));
            if(syncVisibility[0]!=null)syncVisibility[0].run();
        });
        group.addView(benchStatus);
        action("▶   Nghe thử",()->{
            int ticket=++generation;
            if(sample!=null){sample.release();sample=null;}
            String sampleText="Sẵn sàng lên đường. Hãy cùng nhau khám phá thế giới mới!";
            int engine=OfflineSpeech.selectedEngine(owner);
            if(engine==OfflineSpeech.ENGINE_CLOUD&&(Gemini.has(owner)||OpenAI.has(owner)||GeminiKeys.elevenLabs(owner).has())){
                toast("Đang tạo giọng AI…");
                float speed=p.getFloat("speed",1f);
                new Thread(()->{
                    byte[] data=CloudVoice.synthesize(owner,sampleText,"",speed);
                    owner.runOnUiThread(()->{
                        if(ticket!=generation||!sheet.isShowing())return;
                        if(data==null||data.length<44){
                            toast("Giọng AI tạm nghỉ (429/lỗi) · dùng dự phòng");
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
                        }catch(Exception ex){toast("Không phát được giọng mẫu AI");}
                    });
                }).start();
                return;
            }
            if(engine==OfflineSpeech.ENGINE_CLOUD){
                toast("Chưa lưu khóa Gemini / OpenAI · dùng giọng hệ thống");
            }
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
            if(preview!=null)preview.shutdown();
            preview=new TextToSpeech(owner,result->owner.runOnUiThread(()->{
                if(ticket!=generation||preview==null||!sheet.isShowing())return;
                if(result!=0||preview.setLanguage(Locale.forLanguageTag("vi-VN"))<0){toast("Thiết bị chưa có giọng Việt");return;}
                CharacterSpeech.speak(owner,preview,sampleText,"","preview",p.getFloat("speed",1f));
            }));
        });

        // 3. Unified Cloud AI TTS card (Gemini + OpenAI + ElevenLabs)
        card("GIỌNG AI · GEMINI, OPENAI & ELEVENLABS");
        View aiTitle=stack.getChildAt(stack.getChildCount()-2),aiCard=group;
        choose(CloudVoice.NAMES,CloudVoice.selectedIndex(owner),idx->{
            p.edit().putInt("cloudVoiceIdx",idx).apply();
            benchStatus.setText("● "+OfflineSpeech.statusSummary(owner));
        });
        help("Dùng chung 1 giọng AI cho Google (Gemini TTS), OpenAI và ElevenLabs:\n"
            +"• Google/Gemini: gemini-3.8-flash-tts → 3.8-flash-lite-tts → 3.1-flash-tts-preview → 2.5-flash-preview-tts\n"
            +"• OpenAI: gpt-4o-mini-tts → tts-1 → tts-1-hd\n"
            +"• ElevenLabs: eleven_flash_v2_5 → eleven_multilingual_v2\n"
            +"Đồng bộ tốc độ đọc và tự truyền cảm xúc. Khi 429 tự lùi model → hãng khác → Giọng máy/Giọng cơ bản.");
        GeminiKeys elKeys=GeminiKeys.elevenLabs(owner);
        TextView elState=label(elKeys.has()?"● Đã lưu khóa ElevenLabs (Android Keystore)":"○ ElevenLabs tùy chọn (chưa lưu khóa)",13,elKeys.has()?0xff34c77b:SUB);
        group.addView(elState);
        EditText elInput=new EditText(owner);
        elInput.setHint("Khóa API ElevenLabs (tùy chọn)");
        elInput.setSingleLine(true);
        elInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        elInput.setSaveEnabled(false);
        elInput.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        group.addView(elInput);
        action("Lưu khóa ElevenLabs",()->{
            String key=GeminiKeys.normalize(elInput.getText().toString());
            if(!GeminiKeys.validFormat(key)){elInput.setError("Khóa API cần 16–512 ký tự ASCII");return;}
            elInput.getText().clear();
            keyWorker.execute(()->{
                try{
                    elKeys.add(key);
                    owner.runOnUiThread(()->{
                        elState.setText("● Đã lưu khóa ElevenLabs (Android Keystore)");
                        elState.setTextColor(0xff34c77b);
                        toast("Đã lưu khóa ElevenLabs");
                    });
                }catch(Exception e){owner.runOnUiThread(()->toast("Không lưu được khóa ElevenLabs"));}
            });
        });
        action("Xóa khóa ElevenLabs",()->{
            elInput.getText().clear();
            keyWorker.execute(()->{
                try{
                    elKeys.clear();
                    owner.runOnUiThread(()->{
                        elState.setText("○ ElevenLabs tùy chọn (chưa lưu khóa)");
                        elState.setTextColor(SUB);
                        toast("Đã xóa khóa ElevenLabs");
                    });
                }catch(Exception e){owner.runOnUiThread(()->toast("Không xóa được khóa ElevenLabs"));}
            });
        });

        // 0. Sherpa-ONNX offline card
        card("SHERPA-ONNX OFFLINE");
        View sherpaTitle=stack.getChildAt(stack.getChildCount()-2),sherpaCard=group;
        int curSherpaIdx=OfflineSpeech.indexOf(OfflineSpeech.SHERPA_VOICES,OfflineSpeech.selectedSherpaVoice(owner));
        choose(OfflineSpeech.SHERPA_VOICES,curSherpaIdx,idx->{
            p.edit().putInt("sherpaVoice",idx).apply();
            benchStatus.setText("● "+OfflineSpeech.statusSummary(owner));
        });
        help("Chọn nhân vật đọc (Nam/Nữ · Bắc/Trung/Nam). Lưu ý trung thực: model offline vais1000-medium là 1 giọng nền nên app đổi cao độ (0.82–1.18×) để phân biệt nhân vật; muốn giọng neural khác nhau hẳn hãy chọn tab Giọng AI.\nTải 1 lần dùng offline hoàn toàn, miễn phí (~63 MB). Nếu chưa tải, app tự chuyển về giọng hệ thống vi-VN.");
        TextView modelDlStatus=label(
            OfflineSpeech.hasSherpaModel(owner)
                ?"✓ Đã có đầy đủ file model ("+(OfflineSpeech.modelBytes(owner)/(1024*1024))+" MB) tại filesDir/sherpa-onnx"
                :"Chưa tải model (vits-piper-vi_VN-vais1000-medium, ~63 MB)",
            12, OfflineSpeech.hasSherpaModel(owner)?0xff34c77b:0xffc8c0b4);
        group.addView(modelDlStatus);
        TextView dlBtn=label(OfflineSpeech.hasSherpaModel(owner)?"Tải lại model Sherpa-ONNX (~63 MB)":"Tải model Sherpa-ONNX (~63 MB)",15,GOLD);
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
                        dlBtn.setText(OfflineSpeech.hasSherpaModel(owner)?"Tải lại model Sherpa-ONNX (~63 MB)":"Tải model Sherpa-ONNX (~63 MB)");
                        modelDlStatus.setText((ok?"✓ ":"✕ ")+msg);
                        modelDlStatus.setTextColor(ok?0xff34c77b:0xffff6b6b);
                        benchStatus.setText("● "+OfflineSpeech.statusSummary(owner));
                        toast(msg);
                    });
                }
            });
        });

        // 1. System TTS card
        card("GIỌNG HỆ THỐNG (VI-VN)");
        View sysTitle=stack.getChildAt(stack.getChildCount()-2),sysCard=group;
        String savedLocal=p.getString("localVoice","");
        TextView system=label((savedLocal.isEmpty()?"Mặc định":savedLocal)+"   ›",16,GOLD);
        system.setMinHeight(dp(48));group.addView(system);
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
        help("Dùng giọng đọc tiếng Việt có sẵn trên điện thoại (Google/Samsung TTS).");

        syncVisibility[0]=()->{
            int e=OfflineSpeech.selectedEngine(owner);
            int aVis=e==OfflineSpeech.ENGINE_CLOUD?View.VISIBLE:View.GONE;
            int sVis=e==OfflineSpeech.ENGINE_SHERPA?View.VISIBLE:View.GONE;
            int lVis=e==OfflineSpeech.ENGINE_SYSTEM?View.VISIBLE:View.GONE;
            aiTitle.setVisibility(aVis);aiCard.setVisibility(aVis);
            sherpaTitle.setVisibility(sVis);sherpaCard.setVisibility(sVis);
            sysTitle.setVisibility(lVis);sysCard.setVisibility(lVis);
        };
        syncVisibility[0].run();

        card("NHỊP ĐỌC & CẢM XÚC");
        slider("Tốc độ đọc","speed",8,20,10,"×");
        slider("Âm lượng giọng đọc","voiceVolume",0,200,100,"%");
        toggle("Tự đọc nhanh khi câu dồn lại","accelerate",false);
        toggle("Bỏ câu cũ, đọc câu mới ngay","interruptSpeech",true);
        toggle("Đọc theo cảm xúc nhân vật (tự nhận diện)","emotion",true);
        help("Âm lượng trên 100% khuếch đại tối đa +6 dB khi phát WAV/Sherpa. Tự nhận diện vui, buồn, tức giận, sợ hãi, ngạc nhiên, thì thầm, hét lớn.");
        link("Giọng theo nhân vật","cast");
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
                benchStatus.setText("○ "+report);
            }));
        });
    }
    private void profiles(){
        String id=p.getString("game","default");
        String activeTitle=p.getString("gameTitle","Mặc định");
        card("HỒ SƠ ĐANG DÙNG");
        group.addView(label(activeTitle,18,WHITE));action("Thêm hồ sơ",()->{
            EditText name=new EditText(owner);name.setHint("Tên game");
            new AlertDialog.Builder(owner).setTitle("Thêm hồ sơ").setView(name).setNegativeButton("Hủy",null)
                .setPositiveButton("Thêm",(d,w)->{
                    String title=name.getText().toString().trim();
                    if(title.isEmpty()){toast("Cần nhập tên game");return;}
                    select(owner,"custom-"+UUID.randomUUID(),title);sheet.dismiss();show(owner,"profiles");
                }).show();
        });
        card("DỮ LIỆU DỊCH THEO GAME · TIẾT KIỆM TOKEN AI");
        TextView dbStatus=label("Đang kiểm tra dữ liệu game…",13,0xff34c77b);
        group.addView(dbStatus);
        Runnable refreshDb=()->{
            GameDatabase.Stats st=GameDatabase.stats(owner,id);
            StringBuilder sb=new StringBuilder();
            if(!st.datasetTitle.isEmpty())sb.append("● Bộ dữ liệu sẵn có: ").append(st.datasetTitle).append("\n");
            sb.append("• Riêng game: ").append(st.bundledCount).append(" có sẵn · ")
              .append(st.importedCount).append(" file đã nạp · ")
              .append(st.learnedCount).append(" AI tự học\n")
              .append("• Thuật ngữ game chung: ").append(st.commonCount).append(" mục\n")
              .append("• Phiên này: ").append(st.sessionDbHits).append(" câu khớp dữ liệu (0 token) · ")
              .append(st.sessionAiCalls).append(" lượt gọi AI");
            if(st.sessionDbHits+st.sessionAiCalls>0)sb.append(" (tiết kiệm ").append(st.savedPercent()).append("%)");
            dbStatus.setText(sb.toString());
        };
        refreshDb.run();
        SharedPreferences.OnSharedPreferenceChangeListener dbWatch=(sp,k)->{
            if(GameDatabase.PREF_UPDATED_AT.equals(k))owner.runOnUiThread(()->{if(sheet.isShowing())refreshDb.run();});
        };
        p.registerOnSharedPreferenceChangeListener(dbWatch);
        sheet.setOnDismissListener(d->{
            p.unregisterOnSharedPreferenceChangeListener(dbWatch);
            generation++;if(sample!=null){sample.release();sample=null;}if(preview!=null){preview.shutdown();preview=null;}
        });
        toggle("Ưu tiên dữ liệu game trước khi gọi AI",GameDatabase.PREF_ENABLED,true);
        toggle("Tự lưu bản dịch AI vào dữ liệu game",GameDatabase.PREF_AUTO_LEARN,true);
        help("App ưu tiên khớp chính xác/khớp mờ chịu lỗi OCR trước (0 token AI). Phải chọn đúng game trước khi nhập dataset — không nạp nhầm sang game khác.");
        if(id.equals("default")){
            action("Chọn game trong Kho game để nhập dataset   ›",()->{
                sheet.dismiss();
                if(owner instanceof Play&&((Play)owner).currentPicker!=null)((Play)owner).chooseLiveGame();
                else owner.startActivity(new Intent(owner,Play.class).putExtra("catalog",true));
            });
        }else{
            action("Nhập dataset cho «"+activeTitle+"» (.json / .csv / .po / .txt)",()->DatasetImportActivity.launch(owner,id,activeTitle));
            action("Chọn game khác để nhập dataset   ›",()->{
                sheet.dismiss();
                if(owner instanceof Play&&((Play)owner).currentPicker!=null)((Play)owner).chooseLiveGame();
                else owner.startActivity(new Intent(owner,Play.class).putExtra("catalog",true));
            });
            action("Tải cập nhật dataset «"+activeTitle+"» từ GitHub",()->{
                toast("Đang kiểm tra dataset trên GitHub…");
                new Thread(()->{
                    try{
                        GitHubDatasetSync.PullResult pr=GitHubDatasetSync.pullLatestFromGitHub(owner,id,activeTitle);
                        owner.runOnUiThread(()->{if(sheet.isShowing())refreshDb.run();toast("Đã tải "+pr.addedCount+" mục (v"+pr.remoteVersion+") cho "+pr.datasetTitle);});
                    }catch(Exception e){
                        String err=e.getMessage()==null?"Không tải được":e.getMessage();
                        owner.runOnUiThread(()->toast(err));
                    }
                },"PullDataset").start();
            });
            action("Đồng bộ dataset «"+activeTitle+"» lên GitHub (Tạo PR)",()->{
                LinkedHashMap<String,String> data=GameDatabase.readImported(owner,id);
                if(data.isEmpty()){toast("Chưa có dataset đã nạp cho «"+activeTitle+"»");return;}
                if(!GitHubDatasetSync.isConfigured(owner)){toast("Cấu hình Đồng bộ GitHub bên dưới trước khi tạo PR");return;}
                toast("Đang tạo nhánh & Pull Request lên GitHub…");
                new Thread(()->{
                    try{
                        GitHubDatasetSync.SyncResult sync=GitHubDatasetSync.syncToGitHub(owner,id,activeTitle,data,false);
                        owner.runOnUiThread(()->new AlertDialog.Builder(owner)
                            .setTitle("Đã tạo Pull Request trên GitHub")
                            .setMessage("Nhánh: "+sync.branch+"\nTổng mục: "+sync.totalEntries+"\n\nKiểm tra & gộp PR vào nhánh main trên GitHub.")
                            .setPositiveButton("Mở PR",(d,w)->{try{owner.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(sync.prUrl)));}catch(Exception ignored){}})
                            .setNegativeButton("Đóng",null).show());
                    }catch(Exception e){
                        String err=e.getMessage()==null?"Không đồng bộ được":e.getMessage();
                        owner.runOnUiThread(()->toast("Lỗi đồng bộ: "+err));
                    }
                },"SyncDataset").start();
            });
            action("Xóa dữ liệu AI tự học của «"+activeTitle+"»",()->{
                GameDatabase.clearLearned(owner,id);refreshDb.run();toast("Đã xóa dữ liệu tự học của "+activeTitle);
            });
            action("Xóa file Việt hóa đã nạp của «"+activeTitle+"»",()->{
                GameDatabase.clearImported(owner,id);refreshDb.run();toast("Đã xóa file Việt hóa đã nạp của "+activeTitle);
            });
        }
        card("ĐỒNG BỘ GITHUB AN TOÀN (TẠO NHÁNH & PR)");
        if(sheet.getWindow()!=null)sheet.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        TextView ghStatus=label(GitHubDatasetSync.statusLabel(owner),13,GitHubDatasetSync.isConfigured(owner)?0xff34c77b:SUB);
        group.addView(ghStatus);
        toggle("Tự tạo nhánh & Pull Request sau khi nhập dataset",GitHubDatasetSync.PREF_AUTO_SYNC,true);
        help("Không nhúng token GitHub trong APK. Luôn nhập vào máy dùng trước; khi có mạng sẽ tạo nhánh dataset/<tên-game> riêng và mở Pull Request kiểm tra trước khi nhập vào main (không ghi đè bừa bãi).");
        EditText backendField=new EditText(owner);
        backendField.setHint("URL Backend / GitHub App (https://… · tùy chọn)");
        backendField.setSingleLine(true);
        backendField.setText(GitHubDatasetSync.backendUrl(owner));
        group.addView(backendField);
        action("Lưu URL Backend đồng bộ",()->{
            String url=backendField.getText().toString().trim();
            if(!url.isEmpty()&&!url.startsWith("https://")){backendField.setError("Chỉ chấp nhận HTTPS");return;}
            p.edit().putString(GitHubDatasetSync.PREF_BACKEND_URL,url).apply();
            ghStatus.setText(GitHubDatasetSync.statusLabel(owner));
            ghStatus.setTextColor(GitHubDatasetSync.isConfigured(owner)?0xff34c77b:SUB);
            toast(url.isEmpty()?"Đã xóa URL Backend":"Đã lưu URL Backend đồng bộ");
        });
        EditText ghToken=new EditText(owner);
        ghToken.setHint("Hoặc Fine-Grained Token GitHub (chỉ lưu trong Android Keystore)");
        ghToken.setSingleLine(true);
        ghToken.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        ghToken.setSaveEnabled(false);
        ghToken.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        group.addView(ghToken);
        action("Lưu khóa GitHub (Android Keystore)",()->{
            String raw=GeminiKeys.normalize(ghToken.getText().toString());
            if(!GeminiKeys.validFormat(raw)){ghToken.setError("Token cần 16–512 ký tự ASCII");return;}
            ghToken.getText().clear();
            keyWorker.execute(()->{
                try{
                    GeminiKeys store=GeminiKeys.github(owner);
                    store.clear();
                    store.add(raw);
                    owner.runOnUiThread(()->{
                        ghStatus.setText(GitHubDatasetSync.statusLabel(owner));
                        ghStatus.setTextColor(0xff34c77b);
                        toast("Đã lưu khóa GitHub an toàn trong Android Keystore");
                    });
                }catch(Exception e){owner.runOnUiThread(()->toast("Không lưu được khóa GitHub"));}
            });
        });
        action("Kiểm tra kết nối GitHub",()->{
            toast("Đang kiểm tra kết nối GitHub…");
            keyWorker.execute(()->{
                try{
                    String report=GitHubDatasetSync.testConnection(owner);
                    owner.runOnUiThread(()->{
                        if(sheet.isShowing())ghStatus.setText(report);
                        toast(report);
                    });
                }catch(Exception e){
                    String err=e.getMessage()==null?"Lỗi kết nối GitHub":e.getMessage();
                    owner.runOnUiThread(()->{
                        if(sheet.isShowing()){ghStatus.setText("✕ "+err);ghStatus.setTextColor(0xffff6b6b);}
                        toast(err);
                    });
                }
            });
        });
        action("Xóa khóa GitHub đã lưu",()->{
            ghToken.getText().clear();
            keyWorker.execute(()->{
                try{
                    GeminiKeys.github(owner).clear();
                    owner.runOnUiThread(()->{
                        ghStatus.setText(GitHubDatasetSync.statusLabel(owner));
                        ghStatus.setTextColor(GitHubDatasetSync.isConfigured(owner)?0xff34c77b:SUB);
                        toast("Đã xóa khóa GitHub");
                    });
                }catch(Exception e){owner.runOnUiThread(()->toast("Không xóa được khóa GitHub"));}
            });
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
