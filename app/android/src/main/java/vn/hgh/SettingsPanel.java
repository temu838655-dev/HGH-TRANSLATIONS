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
    private static final int GOLD=0xffffd697, INK=0xff151416, SURFACE=0xff2d2c2e, BORDER=0x29ffdeb5, WHITE=0xfffbf9f5, SUB=0xffbdb9b6;
    private final Activity owner;
    private final Dialog sheet;
    private final LinearLayout stack;
    private final SharedPreferences p;
    private LinearLayout group;
    private TextToSpeech preview;
    private android.media.MediaPlayer sample;
    private int generation;
    private Runnable onClosed;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("hgh.play.settings",Context.MODE_PRIVATE);}
    static void show(Activity owner,String page){new SettingsPanel(owner,page);}
    static void select(Context c,String id,String title){
        SharedPreferences p=prefs(c);
        Set<String> known=new HashSet<>(p.getStringSet("known",Collections.emptySet()));
        if(!id.equals("default"))known.add(id);
        p.edit().putStringSet("known",known).putString("game",id).putString("gameTitle",title)
            .putString("title."+id,title).apply();
        CommunityPack.schedule(c,id,title,false);
    }
    private SettingsPanel(Activity owner,String page){
        this.owner=owner;
        p=prefs(owner);
        sheet=new Dialog(owner,android.R.style.Theme_Material_NoActionBar);
        ScrollView scroll=new ScrollView(owner);
        LinearLayout root=new LinearLayout(owner);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(GlassPanel.backdrop(owner));
        Play.safeArea(root);
        stack=new LinearLayout(owner);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setPadding(dp(16),0,dp(16),dp(48));
        scroll.addView(stack);
        sheet.setContentView(root);
        sheet.setOnDismissListener(d->cleanup());
        String name;
        switch(page){
            case "voice":name="Giọng đọc";break;
            case "engine":name="Cách dịch";break;
            case "profiles":name="Hồ sơ game";break;
            case "ocr":name="Nhận diện/OCR";break;
            case "captions":name="Phụ đề";break;
            case "tv":name="Phụ đề trên TV";break;
            case "cast":name="Giọng theo nhân vật";break;
            case "player":name="Người chơi";break;
            case "log":name="Nhật ký lỗi";break;
            default:name="Cài đặt";
        }
        LinearLayout header=new LinearLayout(owner);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16),dp(12),dp(16),dp(10));
        root.addView(header);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView title=label(name,24,WHITE);title.setTypeface(Typeface.DEFAULT_BOLD);
        if(page.equals("engine")||page.equals("settings")){
            header.addView(GlassPanel.icon(owner,page.equals("engine")?R.drawable.gem_engine:R.drawable.hghmark,dp(44)));
            title.setPadding(dp(10),0,0,0);
        }
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView done=label("Xong",16,GOLD);
        done.setMinimumHeight(dp(44));done.setMinimumWidth(dp(72));done.setGravity(Gravity.CENTER);
        done.setBackground(surface(0xff3a3839,22));
        done.setOnClickListener(v->sheet.dismiss());header.addView(done);
        switch(page){
            case "player":player();break;
            case "log":logPage();break;
            case "voice":voice();break;
            case "engine":engine();break;
            case "profiles":profiles();break;
            case "ocr":recognition();break;
            case "captions":captions();break;
            case "tv":tv();break;
            case "cast":cast();break;
            default:
                card("DỊCH & ÂM THANH");
                setting("Cách dịch","engine",R.drawable.gem_engine);
                setting("Giọng đọc","voice",R.drawable.gem_voice);
                setting("Phụ đề","captions",R.drawable.gem_captions);
                card("GAME & MÀN HÌNH");
                setting("Hồ sơ game","profiles",R.drawable.gem_games);
                setting("Phụ đề trên TV","tv",R.drawable.gem_tv);
                setting("Nhận diện chữ (OCR)","ocr",R.drawable.scan_text);
                card("ỨNG DỤNG");
                action("Nhật ký lỗi   ›",()->new AlertDialog.Builder(owner).setTitle("Nhật ký lỗi")
                    .setMessage(IssueLog.store(owner).getString("items","Chưa ghi nhận lỗi."))
                    .setPositiveButton("Xong",null).setNeutralButton("Xóa nhật ký",(d,w)->IssueLog.store(owner).edit().clear().apply()).show());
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
    private GradientDrawable surface(int color,int radius){
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);shape.setCornerRadius(dp(radius));
        shape.setStroke(Math.max(1,dp(1)/2),BORDER);
        return shape;
    }
    private String detail(String page){
        switch(page){
            case "engine":return p.getBoolean("groq",false)?"Groq":p.getBoolean("openAI",false)?"OpenAI":p.getBoolean("gemini",false)?"Gemini":"Dịch trên máy";
            case "voice":return p.getBoolean("voice",true)?String.format(Locale.US,"%.1f×",p.getFloat("speed",1f)):"Tắt";
            case "captions":return new String[]{"Trên","Giữa","Dưới"}[Math.max(0,Math.min(2,p.getInt("captionPosition",2)))];
            case "profiles":return p.getString("gameTitle","Mặc định");
            default:return "";
        }
    }
    private void setting(String name,String page,int resource){
        LinearLayout line=new LinearLayout(owner);
        line.setGravity(Gravity.CENTER_VERTICAL);line.setMinimumHeight(dp(62));
        line.addView(GlassPanel.icon(owner,resource,dp(36)));
        TextView title=label(name,16,WHITE);title.setPadding(dp(10),dp(6),dp(4),dp(6));
        line.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView value=label(detail(page),14,GOLD);
        value.setMaxWidth(dp(104));value.setSingleLine();value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(value);line.addView(label("›",22,SUB));
        line.setOnClickListener(v->{
            SettingsPanel child=new SettingsPanel(owner,page);
            child.onClosed=()->value.setText(detail(page));
        });
        group.addView(line);
    }
    private void cleanup(){
        if(onClosed!=null)onClosed.run();
        generation++;
        if(sample!=null){sample.release();sample=null;}
        if(preview!=null){preview.shutdown();preview=null;}
    }
    private void card(String title){
        TextView tag=label(title,13,GOLD);tag.setLetterSpacing(.05f);tag.setPadding(dp(6),dp(22),0,dp(8));stack.addView(tag);
        group=new LinearLayout(owner);group.setOrientation(LinearLayout.VERTICAL);group.setPadding(dp(14),dp(8),dp(14),dp(10));
        group.setBackground(GlassPanel.pane(dp(22),false));stack.addView(group);
    }
    private void help(String text){group.addView(label(text,14,SUB));}
    private void action(String name,Runnable run){
        TextView row=label(name,16,GOLD);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinHeight(dp(48));
        row.setOnClickListener(v->run.run());group.addView(row);
    }
    private void link(String label,String page){action(label+"   ›",()->show(owner,page));}
    private Switch toggle(String text,String key,boolean fallback){
        Switch row=new Switch(owner);row.setText(text);row.setTextSize(16);row.setTextColor(WHITE);row.setMinHeight(dp(48));row.setSwitchPadding(dp(10));
        row.setThumbTintList(ColorStateList.valueOf(WHITE));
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
    private void logPage(){
        card("LƯU TRÊN MÁY · 100 MỤC GẦN NHẤT");
        help(IssueLog.store(owner).getString("items","Chưa ghi nhận lỗi."));
        action("Xóa nhật ký",()->{IssueLog.store(owner).edit().clear().apply();sheet.dismiss();});
    }
    private void player(){
        Runnable reload=()->{sheet.dismiss();show(owner,"player");};
        card("HỒ SƠ TRÊN MÁY");
        String name=PlayerPoints.name(owner);
        group.addView(label(name+"   ·   "+PlayerPoints.points(owner)+" điểm",20,PlayerPoints.color(owner)));
        action("Chọn hoặc thêm người chơi",()->{
            EditText field=new EditText(owner);field.setSingleLine();field.setHint("Tên người chơi");
            field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(26)});
            new AlertDialog.Builder(owner).setTitle("Nhập tên hồ sơ").setView(field)
                .setNegativeButton("Hủy",null).setPositiveButton("Chọn",(d,w)->{
                    String n=field.getText().toString().trim();
                    if(!n.isEmpty()){p.edit().putString("nickname",n).apply();reload.run();}
                }).show();
        });
        action("Đổi màu tên",()->new AlertDialog.Builder(owner).setItems(new String[]{"Vàng","Xanh biển","Hồng","Xanh lá"},(d,j)->{
            PlayerPoints.store(owner).edit().putInt("color:"+name,new int[]{0xffffdb95,0xff83d9ff,0xffffa4ca,0xff8afabe}[j]).apply();
            p.edit().putInt("playerTint",j).apply();reload.run();
        }).show());
        card("NHIỆM VỤ HÔM NAY");
        if(PlayerPoints.done(owner,"check"))help("✓ Đã điểm danh   +5");
        else action("Điểm danh   +5",()->{PlayerPoints.award(owner,"check");p.edit().putInt("shownPoints",PlayerPoints.points(owner)).apply();reload.run();});
        help((PlayerPoints.done(owner,"play")?"✓ ":"○ ")+"Bắt đầu chơi   +10");
        help(PlayerPoints.count(owner)+"/10 câu phụ đề   +15");
        card("BẢNG XẾP HẠNG TRÊN MÁY");
        int rank=0;
        for(String n:PlayerPoints.ranks(owner)){
            TextView row=label((++rank)+"   "+n+"   ·   "+PlayerPoints.store(owner).getInt("score:"+n,0)+" đ",16,PlayerPoints.store(owner).getInt("color:"+n,GOLD));
            row.setMinHeight(dp(46));row.setOnClickListener(v->{p.edit().putString("nickname",n).apply();reload.run();});group.addView(row);
        }
        if(rank==0)help("Điểm danh hoặc chơi game để ghi điểm.");
    }
    private void engine(){
        int initialChoice=p.getBoolean("groq",false)?3:p.getBoolean("openAI",false)?2:p.getBoolean("gemini",false)?1:0;
        String[] names={"Dịch trên máy","Google Gemini","OpenAI","Groq"};
        String[] hints={"Ngoại tuyến · Tiếng Việt","Dịch theo ngữ cảnh","Hội thoại PlayStation","Ưu tiên tốc độ"};
        int[] icons={R.drawable.provider_device,R.drawable.provider_spark,R.drawable.provider_bubble,R.drawable.provider_bolt};
        group=new LinearLayout(owner);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setPadding(dp(16),dp(6),dp(16),dp(8));
        group.setBackground(GlassPanel.pane(dp(22),true));
        stack.addView(group);
        TextView summary=label("",14,GOLD);
        group.addView(summary);
        TextView language=label("Tiếng Việt",24,WHITE);
        language.setTypeface(Typeface.DEFAULT_BOLD);
        group.addView(language);
        Spinner target=choose(TARGETS,Arrays.asList(TARGETS).indexOf(destination(p)),n->p.edit().putInt("psTarget",n).apply());
        target.setContentDescription("Dịch sang");
        TextView tag=label("BỘ DỊCH",13,GOLD);
        tag.setLetterSpacing(.08f);tag.setPadding(dp(4),dp(20),0,dp(4));stack.addView(tag);
        LinearLayout[] cards=new LinearLayout[4];
        TextView[] checks=new TextView[4];
        TextView note=label("",14,SUB);
        int[] first=new int[4],end=new int[4];
        Choice select=choice->{
            summary.setText("Dịch sang   ·   "+names[choice]);
            language.setVisibility(choice==0?View.VISIBLE:View.GONE);
            target.setVisibility(choice==0?View.GONE:View.VISIBLE);
            note.setText(choice==0?"Tải gói ngôn ngữ trước khi dịch ngoại tuyến. Lời thoại được dịch trên thiết bị.":
                "Dịch trực tuyến gửi lời thoại, tên game và ngữ cảnh đến nhà cung cấp. Khi gặp lỗi, ứng dụng có thể dùng khóa dự phòng đã lưu.");
            for(int n=0;n<cards.length;n++){
                boolean active=n==choice;
                cards[n].setSelected(active);
                cards[n].setBackground(GlassPanel.pane(dp(20),active));
                checks[n].setText(active?"✓":"○");
                checks[n].setTextColor(active?INK:SUB);
                checks[n].setBackground(active?surface(GOLD,20):null);
                for(int j=first[n];j<end[n];j++)stack.getChildAt(j).setVisibility(active?View.VISIBLE:View.GONE);
            }
        };
        for(int n=0;n<4;n++){
            int index=n;
            LinearLayout line=cards[n]=new LinearLayout(owner);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(dp(14),dp(12),dp(14),dp(12));
            line.addView(GlassPanel.icon(owner,icons[n],dp(44)));
            LinearLayout copy=new LinearLayout(owner);
            copy.setOrientation(LinearLayout.VERTICAL);
            TextView name=label(names[n],17,WHITE);name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setPadding(dp(12),0,dp(6),0);copy.addView(name);
            TextView hint=label(hints[n],14,SUB);
            hint.setPadding(dp(12),dp(3),dp(6),0);copy.addView(hint);
            line.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
            TextView check=checks[n]=label("",18,GOLD);
            check.setPadding(0,0,0,0);check.setGravity(Gravity.CENTER);
            check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            line.addView(check,new LinearLayout.LayoutParams(dp(26),dp(26)));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(9);
            stack.addView(line,lp);
            line.setOnClickListener(v->{
                p.edit().putBoolean("gemini",index==1).putBoolean("openAI",index==2).putBoolean("groq",index==3).apply();
                select.set(index);
                if(owner instanceof Play&&((Play)owner).provider.isEnabled())((Play)owner).provider.setSelection(index);
            });
        }
        stack.addView(note);
        sheet.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        card("NGỮ CẢNH");
        slider("Câu trước gửi kèm","context",0,10,4," câu");
        help("Giúp AI giữ mạch thoại và cách xưng hô. Chọn 0 để chỉ gửi câu hiện tại.");
        for(int n=1;n<=3;n++){
            first[n]=stack.getChildCount();
            if(n==3)groqKeys();else providerKeys(n==2);
            end[n]=stack.getChildCount();
        }
        select.set(initialChoice);
        card("HỒ SƠ GAME");

        link("Phong cách dịch theo game","profiles");
    }
    private void keyInput(String provider,GeminiKeys keys,TextView status,LinearLayout rows){
        EditText field=new EditText(owner);
        field.setHint("Dán khóa "+provider);
        field.setContentDescription("Khóa API "+provider);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setSingleLine(true);
        field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        field.setTextColor(WHITE);field.setHintTextColor(SUB);field.setTextSize(16);
        field.setBackground(GlassPanel.pane(dp(16),true));field.setPadding(dp(16),0,dp(12),0);
        group.addView(field,new LinearLayout.LayoutParams(-1,dp(54)));
        Runnable save=()->{
            String key=GeminiKeys.normalize(field.getText().toString());
            if(!GeminiKeys.validFormat(key)){field.setError("Kiểm tra lại khóa API");return;}
            if((key.startsWith("gsk_")&&!provider.equals("Groq"))||
               (key.startsWith("sk-")&&!provider.equals("OpenAI"))||
               (key.startsWith("AIza")&&!provider.equals("Gemini"))){
                field.setError("Khóa không khớp với "+provider);return;
            }
            field.getText().clear();
            updateKeys(keys,status,rows,()->keys.add(key)?"Đã lưu khóa "+provider:"Khóa này đã có trong danh sách.");
        };
        field.addTextChangedListener(new android.text.TextWatcher(){
            boolean bulk;
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){bulk=start==0&&count>=16&&count==s.length();}
            public void afterTextChanged(android.text.Editable value){if(bulk)save.run();}
        });
        field.setOnEditorActionListener((v,id,event)->{if(id!=android.view.inputmethod.EditorInfo.IME_ACTION_DONE)return false;save.run();return true;});
    }
    private void groqKeys(){
        card("KHÓA GROQ CÁ NHÂN (SIÊU TỐC)");
        help("Dán khóa gsk_ để tự lưu vào Android Keystore.");
        LinearLayout rows=new LinearLayout(owner);
        rows.setOrientation(LinearLayout.VERTICAL);
        group.addView(rows);
        TextView status=label("Đang đọc danh sách khóa…",15,GOLD);
        group.addView(status);
        GeminiKeys keys=GeminiKeys.groq(owner);
        updateKeys(keys,status,rows,null);
        keyInput("Groq",keys,status,rows);
        TextView checkReport=label("",13,WHITE);
        checkReport.setPadding(dp(12),dp(10),dp(12),dp(10));
        checkReport.setVisibility(View.GONE);
        android.graphics.drawable.GradientDrawable reportBg=new android.graphics.drawable.GradientDrawable();
        reportBg.setColor(0xff1d212e);reportBg.setCornerRadius(dp(12));reportBg.setStroke(dp(1),0x55d9b675);
        checkReport.setBackground(reportBg);
        Button checkKey=new Button(owner);
        checkKey.setTextColor(GOLD);checkKey.setBackground(GlassPanel.pane(dp(16),false));
        checkKey.setAllCaps(false);
        checkKey.setText("Kiểm tra các khóa Groq");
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
        list.setTextColor(GOLD);list.setBackground(GlassPanel.pane(dp(16),false));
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
        help("Dán để tự lưu · Tối đa 8 khóa trong Android Keystore. Tự đổi khóa khi hết hạn mức.");
        LinearLayout rows=new LinearLayout(owner);
        rows.setOrientation(LinearLayout.VERTICAL);
        group.addView(rows);
        TextView status=label("Đang đọc danh sách khóa…",15,GOLD);
        group.addView(status);
        GeminiKeys keys=openAI?GeminiKeys.openAI(owner):GeminiKeys.get(owner);
        updateKeys(keys,status,rows,null);
        keyInput(provider,keys,status,rows);
        TextView checkReport=label("",13,WHITE);
        checkReport.setPadding(dp(12),dp(10),dp(12),dp(10));
        checkReport.setVisibility(View.GONE);
        android.graphics.drawable.GradientDrawable reportBg=new android.graphics.drawable.GradientDrawable();
        reportBg.setColor(0xff1d212e);
        reportBg.setCornerRadius(dp(12));
        reportBg.setStroke(dp(1),0x55d9b675);
        checkReport.setBackground(reportBg);
        Button checkKey=new Button(owner);
        checkKey.setTextColor(GOLD);checkKey.setBackground(GlassPanel.pane(dp(16),false));
        checkKey.setAllCaps(false);
        checkKey.setText("Kiểm tra các khóa "+provider+"");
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
        list.setTextColor(GOLD);list.setBackground(GlassPanel.pane(dp(16),false));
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
    private void segments(RadioGroup tabs){
        // A wrapped label must not shift below the touch area of its single-line siblings.
        tabs.setBaselineAligned(false);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabs.setPadding(dp(3),dp(3),dp(3),dp(3));
        tabs.setBackground(surface(0xff1b1a1d,24));
        for(int i=0;i<tabs.getChildCount();i++){
            RadioButton b=(RadioButton)tabs.getChildAt(i);
            b.setButtonDrawable((android.graphics.drawable.Drawable)null);
            b.setGravity(Gravity.CENTER);b.setPadding(dp(2),dp(4),dp(2),dp(4));b.setTextSize(14);
            b.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{INK,WHITE}));
            android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
            bg.addState(new int[]{android.R.attr.state_checked},surface(GOLD,22));
            b.setBackground(bg);
        }
    }
    private void position(String key){
        RadioGroup row=new RadioGroup(owner);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for(String title:new String[]{"Trên","Giữa","Dưới"}){
            RadioButton b=new RadioButton(owner);b.setId(View.generateViewId());b.setText(title);
            row.addView(b,new LinearLayout.LayoutParams(0,dp(44),1));
        }
        segments(row);
        row.check(row.getChildAt(Math.max(0,Math.min(2,p.getInt(key,2)))).getId());
        row.setOnCheckedChangeListener((g,id)->p.edit().putInt(key,g.indexOfChild(g.findViewById(id))).apply());
        group.addView(row);
    }
    private void palette(String key,int fallback,Runnable changed){
        HorizontalScrollView scroll=new HorizontalScrollView(owner);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row=new LinearLayout(owner);
        scroll.addView(row);group.addView(scroll);
        int selected=CaptionView.index(p,key,fallback);
        for(int i=0;i<CaptionView.NAMES.length;i++){
            final int index=i;
            ImageView b=new ImageView(owner);
            b.setContentDescription(CaptionView.NAMES[i]);
            b.setPadding(dp(6),dp(6),dp(6),dp(6));
            b.setImageDrawable(surface(CaptionView.swatch(i),20));
            b.setSelected(i==selected);
            android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
            GradientDrawable ring=surface(0,24);ring.setStroke(dp(2),GOLD);
            bg.addState(new int[]{android.R.attr.state_selected},ring);b.setBackground(bg);
            b.setOnClickListener(v->{
                for(int k=0;k<row.getChildCount();k++)row.getChildAt(k).setSelected(k==index);
                p.edit().putInt(key,index).apply();
                if(changed!=null)changed.run();
            });
            row.addView(b,new LinearLayout.LayoutParams(dp(48),dp(48)));
        }
        scroll.post(()->scroll.scrollTo(Math.max(0,dp(48)*selected-scroll.getWidth()/2),0));
    }
    private void captions(){
        card("HIỂN THỊ");
        slider("Âm lượng giọng đọc","voiceVolume",0,200,100,"%");
        help("Vị trí phụ đề trên điện thoại");
        position("captionPosition");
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
        palette("captionBackground",1,null);
        slider("Độ đậm nền","captionOpacity",0,100,69,"%");
        help("Màu chữ");
        palette("captionColor",0,null);
        help("Màu viền chữ");
        palette("captionEdge",1,null);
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
        segments(tabs);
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
            cleanup();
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
        card("ĐỒNG BỘ CLOUD GITHUB TỰ ĐỘNG");
        TextView ghStatus=label(GitHubDatasetSync.statusLabel(owner),13,0xff34c77b);
        group.addView(ghStatus);
        toggle("Tự đồng bộ từ điển qua Wi-Fi",GitHubDatasetSync.PREF_AUTO_SYNC,true);
        help("Tự tải gói của game đã chọn qua Wi-Fi. Dữ liệu cá nhân được ưu tiên. Chỉ người có quyền ghi kho mới đăng được bản dịch.");
        help(p.getString("packStatus."+id,"Chưa có gói tải về"));
        GeminiKeys github=GeminiKeys.github(owner);
        if(github.has()){
            action("Đăng lại gói của game này",()->CommunityPack.schedule(owner,id,activeTitle,true));
            action("Ngừng đăng và xóa khóa GitHub",()->{
                try{github.clear();sheet.dismiss();show(owner,"profiles");}catch(Exception e){toast("Chưa xóa được khóa");}
            });
        }else{
            action("Cấu hình máy đăng từ điển",()->{
                EditText field=new EditText(owner);
                field.setHint("github_pat_…");
                field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
                field.setSaveEnabled(false);
                field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
                AlertDialog prompt=new AlertDialog.Builder(owner).setTitle("Đăng từ điển công khai")
                    .setMessage("Sau khi nhập, toàn bộ cặp câu gốc và bản dịch đã nhập của game sẽ được chia sẻ công khai trên GitHub. Chỉ dùng dữ liệu được phép chia sẻ. Cần token Contents ghi riêng cho HGH-TRANSLATIONS.")
                    .setView(field).setNegativeButton("Hủy",null).setPositiveButton("Bật đăng tự động",(d,w)->{
                        String value=field.getText().toString().trim();
                        if(!value.startsWith("github_pat_")||!GeminiKeys.validFormat(value)){toast("Cần token GitHub giới hạn theo kho");return;}
                        try{github.add(value);p.edit().putBoolean(GitHubDatasetSync.PREF_AUTO_SYNC,true).apply();sheet.dismiss();show(owner,"profiles");}
                        catch(Exception e){toast("Không lưu được khóa GitHub");}
                    }).create();
                prompt.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                prompt.show();
            });
        }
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
        float d=owner.getResources().getDisplayMetrics().density;
        LinearLayout previewBox=new LinearLayout(owner);
        previewBox.setOrientation(LinearLayout.VERTICAL);
        previewBox.setGravity(Gravity.CENTER);
        previewBox.setPadding(Math.round(14*d),Math.round(18*d),Math.round(14*d),Math.round(18*d));
        android.graphics.drawable.GradientDrawable pbg=new android.graphics.drawable.GradientDrawable();
        pbg.setColor(0xff101118);pbg.setCornerRadius(14*d);pbg.setStroke(Math.max(1,Math.round(d)),0x28ffffff);
        previewBox.setBackground(pbg);
        TextView preview=new TextView(owner);
        preview.setText("Lucia: Đi thôi, sắp trễ rồi!");
        preview.setGravity(Gravity.CENTER);
        previewBox.addView(preview,new LinearLayout.LayoutParams(-2,-2));
        TvSender.applyPreviewTheme(owner,preview,p);
        LinearLayout.LayoutParams plp=new LinearLayout.LayoutParams(-1,-2);plp.bottomMargin=Math.round(10*d);
        group.addView(previewBox,plp);
        help("Kiểu nền phụ đề trên TV (xem thử ngay trên điện thoại)");
        choose(TvSender.THEME_NAMES,Math.max(0,Math.min(10,p.getInt("tvTheme",0))),n->{
            p.edit().putInt("tvTheme",n).apply();
            TvSender.applyPreviewTheme(owner,preview,p);
        });
        presets(true);
        slider("Độ dày viền trên TV","tvStroke",0,4,p.getInt("captionStroke",1)," dp");
        help("Vị trí trên TV");
        position("tvPosition");
        toggle("Chữ đậm trên TV","tvBold",true);
        toggle("Kiểu viết tay trên TV","tvHandwriting",false);
        help("Màu chữ trên TV");
        palette("tvColor",CaptionView.index(p,"captionColor",0),()->TvSender.applyPreviewTheme(owner,preview,p));
        slider("Cỡ chữ trên TV","tvSize",50,200,p.getInt("size",100),"%");
    }
    private void toast(String message){if(!owner.isFinishing()&&!owner.isDestroyed())Toast.makeText(owner,message,Toast.LENGTH_SHORT).show();}
}
