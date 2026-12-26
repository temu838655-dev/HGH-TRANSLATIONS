package vn.hgh;

import android.app.AlertDialog;
import android.widget.*;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import java.util.LinkedHashSet;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.HashMap;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

final class GamePicker {
    private static final String[] PLATFORMS={"ps4","ps5"};
    private final Play owner;
    private AlertDialog dialog;
    private EditText query;
    private int selectedPlatform;
    private boolean castOnly;
    private final Runnable search=this::local;
    private Button previous,next,offline;
    private TextView status;
    private ListView rows;
    private int page,epoch;
    private String system;
    private static final int LOCAL_PAGE_SIZE=40;
    private JSONObject catalog,library;
    private static final int GOLD=0xffe8c680,GOLD_DEEP=0xffb99047,WHITE=0xfffaf7f2,SOFT=0xffbcb7b1,EMERALD=0xff34c77b;
    private int dp(int n){return Math.round(n*owner.getResources().getDisplayMetrics().density);}
    private TextView text(String value,int sp,int color,boolean bold){
        TextView t=new TextView(owner);
        t.setText(value);t.setTextSize(sp);t.setTextColor(color);
        t.setTypeface(bold?Typeface.create("sans-serif-medium",Typeface.NORMAL):Typeface.DEFAULT);
        return t;
    }
    private GradientDrawable surface(int color,int line){
        return surface(color,line,16);
    }
    private GradientDrawable surface(int color,int line,int radiusDp){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radiusDp));
        d.setStroke(Math.max(1,dp(1)),line);return d;
    }
    private android.graphics.drawable.Drawable cardBg(){
        GradientDrawable fill=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xec514851,0xe324232c,0xef151420});
        fill.setCornerRadius(dp(20));
        fill.setStroke(Math.max(1,dp(1)),0x75e8c680);
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x28e8c680),fill,null);
    }
    private TextView chip(String label,int textColor,int fillColor,int strokeColor){
        TextView v=text(label,11,textColor,true);
        v.setSingleLine(true);
        v.setBackground(surface(fillColor,strokeColor,12));
        v.setPadding(dp(6),dp(3),dp(6),dp(3));
        return v;
    }
    private LinearLayout column(){
        LinearLayout panel=new LinearLayout(owner);
        panel.setOrientation(LinearLayout.VERTICAL);
        return panel;
    }
    private Button action(String label){
        Button control=owner.button(label);
        control.setTextColor(GOLD);
        control.setMinWidth(0);
        control.setTextSize(14);
        control.setBackground(surface(0xff232028,0x44e8c680,16));
        control.setPadding(dp(14),dp(8),dp(14),dp(8));
        return control;
    }
    private final HashMap<String,JSONObject> profiles=new HashMap<>();
    private ArrayList<JSONObject> matches;

    GamePicker(Play owner){
        this.owner=owner;
        Button open=owner.button("Kho game  ·  Nhân vật, menu và hướng dẫn");
        owner.fields.addView(open);
        open.setOnClickListener(v->show());
    }

    void show(){
        LinearLayout body=column();
        body.setBackground(GlassPanel.backdrop(owner));
        body.setPadding(dp(14),dp(14),dp(14),dp(8));
        LinearLayout header=new LinearLayout(owner);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView headTitle=text("Kho game",26,WHITE,true);
        headTitle.setLetterSpacing(-0.01f);
        header.addView(GlassPanel.icon(owner,R.drawable.gem_games,dp(46)));
        headTitle.setPadding(dp(10),0,0,0);
        header.addView(headTitle,new LinearLayout.LayoutParams(0,-2,1));
        Button close=action("Đóng");
        close.setOnClickListener(v->dialog.dismiss());
        header.addView(close);
        body.addView(header);
        LinearLayout tabs=new LinearLayout(owner);
        tabs.setBackground(GlassPanel.pane(dp(22),false));
        tabs.setPadding(dp(4),dp(4),dp(4),dp(4));
        LinearLayout.LayoutParams tabsLp=new LinearLayout.LayoutParams(-1,-2);
        tabsLp.topMargin=dp(12);tabsLp.bottomMargin=dp(10);
        selectedPlatform=owner.model.getSelectedItemPosition()==0?1:0;
        for(int i=0;i<PLATFORMS.length;i++){
            Button tab=action(PLATFORMS[i].toUpperCase(Locale.ROOT));
            tab.setMinimumHeight(dp(40));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
            if(i>0)lp.leftMargin=dp(6);
            tabs.addView(tab,lp);
            int index=i;
            tab.setOnClickListener(v->{
                if(selectedPlatform==index)return;
                selectedPlatform=index;
                markTab(tabs);local();
            });
        }
        Button castFilter=action("Có nhân vật");
        castFilter.setTextSize(14);
        castFilter.setOnClickListener(v->{castOnly=!castOnly;markTab(tabs);local();});
        tabs.addView(castFilter,new LinearLayout.LayoutParams(0,-2,1.7f));
        markTab(tabs);
        body.addView(tabs,tabsLp);
        LinearLayout controls=new LinearLayout(owner);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        query=new EditText(owner);
        query.setSingleLine(true);
        query.setHint("Tìm tên game");
        query.setTextColor(WHITE);
        query.setHintTextColor(0xff8e8a88);
        query.setTextSize(15);
        query.setBackground(surface(0xff191820,0x38e8c680,22));
        query.setPadding(dp(16),dp(11),dp(16),dp(11));
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v,action,event)->{
            if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)return false;
            local();
            return true;
        });
        query.addTextChangedListener(new android.text.TextWatcher(){
            public void afterTextChanged(android.text.Editable text){
                query.removeCallbacks(search);
                query.postDelayed(search,300);
            }
            public void beforeTextChanged(CharSequence text,int start,int count,int after){}
            public void onTextChanged(CharSequence text,int start,int before,int count){}
        });
        controls.addView(query,new LinearLayout.LayoutParams(0,-2,1));
        offline=action("Tìm trên máy");
        offline.setOnClickListener(v->local());
        LinearLayout.LayoutParams offLp=new LinearLayout.LayoutParams(-2,-2);
        offLp.leftMargin=dp(8);
        controls.addView(offline,offLp);
        body.addView(controls);
        LinearLayout navigation=new LinearLayout(owner);
        previous=action("‹ Trước");
        previous.setOnClickListener(v->go(page-1));
        next=action("Sau ›");
        next.setOnClickListener(v->go(page+1));
        navigation.addView(previous);
        navigation.setPadding(0,dp(10),0,dp(10));
        status=text("",13,SOFT,false);
        status.setGravity(android.view.Gravity.CENTER);
        navigation.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        navigation.addView(next);
        body.addView(navigation);
        rows=new ListView(owner);
        rows.setDivider(new android.graphics.drawable.ColorDrawable(0));
        rows.setDividerHeight(dp(12));
        rows.setClipToPadding(false);
        rows.setPadding(0,dp(2),0,dp(10));
        rows.setSelector(android.R.color.transparent);
        rows.setVerticalScrollBarEnabled(false);
        body.addView(rows,new LinearLayout.LayoutParams(-1,0,1));
        TextView attribution=new TextView(owner);
        attribution.setGravity(android.view.Gravity.CENTER);
        attribution.setText("Nguồn dữ liệu và ảnh bìa  ›");
        attribution.setPadding(0,dp(10),0,dp(10));
        attribution.setTextColor(SOFT);
        attribution.setOnClickListener(v->{
            try{
                new AlertDialog.Builder(owner).setTitle("Nguồn dữ liệu")
                    .setMessage(read(owner.getAssets().open("SOURCES.md"),65536))
                    .setPositiveButton("Đóng",null).show();
            }catch(IOException e){status.setText("Không đọc được thông tin nguồn");}
        });
        body.addView(attribution);
        handoffDone=false;
        dialog=new AlertDialog.Builder(owner).setView(body).create();
        dialog.setOnDismissListener(d->{
            query.removeCallbacks(search);
            epoch++;
            matches=null;
            if(owner.isCatalogLaunch()&&!handoffDone&&!owner.isPlayingNow()&&!owner.isFinishing()){
                owner.finish();
            }
        });
        body.setFocusableInTouchMode(true);
        body.requestFocus();
        dialog.show();
        dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        dialog.getWindow().setLayout(-1,-1);
        local();
    }

    private void markTab(LinearLayout tabs){
        for(int i=0;i<tabs.getChildCount();i++){
            Button tab=(Button)tabs.getChildAt(i);
            boolean active=i==PLATFORMS.length?castOnly:i==selectedPlatform;
            tab.setSelected(active);
            tab.setTextColor(active?0xff16120b:SOFT);
            if(active){
                GradientDrawable pill=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        new int[]{0xfff5dfb2,GOLD,GOLD_DEEP});
                pill.setCornerRadius(dp(14));
                tab.setBackground(pill);
            }else{
                tab.setBackgroundColor(0);
            }
            tab.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        }
    }

    private String read(InputStream stream,int limit)throws IOException{
        try(InputStream in=stream){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buffer=new byte[8192];
            int n;
            while((n=in.read(buffer))!=-1){
                if(out.size()+n>limit)throw new IOException();
                out.write(buffer,0,n);
            }
            return out.toString("UTF-8");
        }
    }

    private synchronized JSONArray index(String systemId)throws Exception{
        if(catalog==null){
            JSONArray guides=new JSONArray(read(owner.getAssets().open("games.json"),2097152));
            for(int i=0;i<guides.length();i++){
                JSONObject profile=guides.getJSONObject(i);
                profiles.put(profile.getString("id"),profile);
            }
            try{library=new JSONObject(read(owner.getAssets().open("library.json"),16777216));}
            catch(Exception error){library=new JSONObject();}
            catalog=new JSONObject(read(owner.getAssets().open("index.json"),16777216));
        }
        return catalog.getJSONArray(systemId);
    }

    static String searchTerm(String input){
        String term=input.trim().toLowerCase(Locale.ROOT);
        switch(term.replaceAll("[ .-]","")){
            case "gta5":case "gtav":return "grand theft auto v";
            case "gta6":case "gtavi":return "grand theft auto vi";
            case "gta":return "grand theft auto";
            case "rdr2":return "red dead redemption 2";
            default:return term;
        }
    }
    private static boolean named(JSONObject entry){
        return entry!=null&&entry.optJSONArray("names")!=null&&entry.optJSONArray("names").length()>0;
    }
    private void local(){
        query.removeCallbacks(search);
        boolean requireCast=castOnly;
        int ticket=++epoch;
        String filter=searchTerm(query.getText().toString());
        String platformId=PLATFORMS[selectedPlatform];
        previous.setEnabled(false);next.setEnabled(false);rows.setEnabled(false);
        status.setText("Đang tìm trên máy…");
        new Thread(()->{
            try{
                JSONArray all=index(platformId);
                ArrayList<JSONObject> curated=new ArrayList<>(),featured=new ArrayList<>(),
                        withNames=new ArrayList<>(),other=new ArrayList<>();
                for(int i=0;i<all.length();i++){
                    JSONArray pair=all.getJSONArray(i);
                    String id=pair.getString(0),title=pair.getString(1);
                    JSONObject profile=profiles.get(id);
                    if(requireCast&&!named(library.optJSONObject(id))&&(profile==null||roster(profile).isEmpty()))continue;
                    if(filter.equals("grand theft auto v")&&title.equalsIgnoreCase("Grand Theft Auto VI"))continue;
                    if(!title.toLowerCase(Locale.ROOT).contains(filter)&&
                            (profile==null||!profile.optString("title").toLowerCase(Locale.ROOT).contains(filter)))continue;
                    if(profile!=null)curated.add(profile);
                    else{
                        JSONObject info=library.optJSONObject(id);
                        JSONObject game=new JSONObject().put("id",id).put("title",title);
                        if(named(info)&&!info.optString("file","").isEmpty())featured.add(game);
                        else if(named(info))withNames.add(game);
                        else other.add(game);
                    }
                }
                curated.addAll(featured);curated.addAll(withNames);curated.addAll(other);
                owner.runOnUiThread(()->{
                    if(ticket!=epoch||owner.isDestroyed())return;
                    matches=curated;
                    system=platformId;
                    go(1);
                });
            }catch(Exception e){
                owner.runOnUiThread(()->{
                    if(ticket!=epoch||owner.isDestroyed())return;
                    matches=new ArrayList<>();
                    go(1);
                    status.setText("Thiếu kho ngoại tuyến · có thể nhập mã game");
                });
            }
        }).start();
    }

    private void go(int number){
        if(matches==null)return;
        int start=(number-1)*LOCAL_PAGE_SIZE;
        int end=Math.min(matches.size(),start+LOCAL_PAGE_SIZE);
        JSONArray result=new JSONArray();
        for(int i=start;i<end;i++)result.put(matches.get(i));
        render(result,number,end<matches.size());
    }

    private void render(JSONArray games,int current,boolean more){
        ArrayList<JSONObject> entries=new ArrayList<>();
        ArrayList<String> titles=new ArrayList<>();
        for(int i=0;i<games.length();i++){
            JSONObject item=games.optJSONObject(i);
            if(item==null||!item.optString("id").matches("[a-zA-Z0-9_-]{1,64}"))continue;
            titles.add(item.optString("title",item.optString("id")));
            entries.add(item);
        }
        page=current;
        previous.setEnabled(page>1);next.setEnabled(more);
        int pages=Math.max(1,(matches.size()+LOCAL_PAGE_SIZE-1)/LOCAL_PAGE_SIZE);
        status.setText(matches.isEmpty()?"Không tìm thấy game":matches.size()+" game  ·  "+page+"/"+pages);
        rows.setEnabled(true);
        rows.setAdapter(new ArrayAdapter<String>(owner,android.R.layout.simple_list_item_1,titles){
            public View getView(int position,View recycled,ViewGroup parent){
                GameRow row=recycled instanceof GameRow?(GameRow)recycled:new GameRow();
                row.bind(entries.get(position));return row;
            }
        });
        rows.setOnItemClickListener((parent,v,index,id)->details(entries.get(index)));
    }

    private final class GameRow extends LinearLayout {
        final TextView title=text("",19,WHITE,true),preview=text("",13,SOFT,false);
        final LinearLayout badges=new LinearLayout(owner);
        final TextView indicator=text("›",24,GOLD,true);
        final TextView badgePlatform,badgeCast,badgeDataset;
        final CatalogCover cover;
        GameRow(){
            super(owner);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(14),dp(14),dp(14),dp(14));
            setBackground(cardBg());
            setElevation(dp(4));
            cover=new CatalogCover(owner);
            FrameLayout box=new FrameLayout(owner);
            box.setClipChildren(false);
            GradientDrawable edge=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xffcddaf2,0xff334968,0xff192336,0xff536280});
            edge.setCornerRadius(dp(10));box.setBackground(edge);
            box.setElevation(dp(9));box.setCameraDistance(dp(820));box.setRotationY(-14f);
            box.addView(cover,new FrameLayout.LayoutParams(dp(82),dp(114)));
            addView(box,new LinearLayout.LayoutParams(dp(87),dp(117)));
            LinearLayout labels=column();
            labels.setPadding(dp(12),dp(2),dp(6),dp(2));
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setLineSpacing(dp(3),1.04f);
            title.setLetterSpacing(-0.01f);
            labels.addView(title);
            preview.setMaxLines(2);
            preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
            preview.setLineSpacing(dp(2),1f);
            preview.setPadding(0,dp(6),0,dp(8));
            labels.addView(preview);
            badges.setOrientation(LinearLayout.HORIZONTAL);
            badges.setGravity(Gravity.CENTER_VERTICAL);
            badgePlatform=chip("● PS5",GOLD,0x22e8c680,0x48e8c680);
            badgeCast=chip("",WHITE,0x1cffffff,0x28ffffff);
            badgeDataset=chip("✦ Có dữ liệu dịch",EMERALD,0x1e34c77b,0x5534c77b);
            LinearLayout.LayoutParams p1=new LinearLayout.LayoutParams(-2,-2);p1.rightMargin=dp(6);
            badges.addView(badgePlatform,p1);
            badgeCast.setSingleLine(false);badges.addView(badgeCast);
            labels.addView(badges);
            LinearLayout.LayoutParams dsLp=new LinearLayout.LayoutParams(-2,-2);
            dsLp.topMargin=dp(6);
            labels.addView(badgeDataset,dsLp);
            addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            addView(indicator);
        }
        void bind(JSONObject game){
            String name=game.optString("title"),id=game.optString("id");
            JSONObject metadata=library.optJSONObject(id);
            indicator.setText(id.equals(SettingsPanel.prefs(owner).getString("game",""))?"✓":"›");
            title.setText(name);
            cover.bind(name,metadata);
            String platform=system.toUpperCase(Locale.ROOT);
            badgePlatform.setText("● "+platform);
            LinkedHashSet<String> names=roster(game);
            int count=names.size();
            if(count>0){
                ArrayList<String> top=new ArrayList<>();
                for(String n:names){top.add(n);if(top.size()>=3)break;}
                preview.setText(String.join(" · ",top));
                preview.setVisibility(View.VISIBLE);
                badgeCast.setText(count+" nhân vật");
                badgeCast.setVisibility(View.VISIBLE);
            }else{
                String story=game.optString("characters","").trim();
                preview.setText(story.isEmpty()?"Chạm để xem nhân vật và tự áp giọng đọc":story);
                preview.setVisibility(View.VISIBLE);
                badgeCast.setVisibility(View.GONE);
            }
            boolean hasData=GameDatabase.hasDedicatedDataset(owner,id,name);
            badgeDataset.setVisibility(hasData?View.VISIBLE:View.GONE);
        }
    }

    private static void addName(LinkedHashSet<String> names,String name){
        name=name.trim();
        if(name.isEmpty()||name.length()>48||names.size()>=128)return;
        for(String current:names)if(current.equalsIgnoreCase(name))return;
        names.add(name);
    }
    private JSONObject saved(String id){
        try{return new JSONObject(SettingsPanel.prefs(owner).getString("cast."+id,"{}"));}
        catch(Exception ignored){return new JSONObject();}
    }
    private LinkedHashSet<String> roster(JSONObject game){
        String id=game.optString("id");
        LinkedHashSet<String> names=new LinkedHashSet<>();
        JSONObject metadata=library.optJSONObject(id);
        for(JSONObject cast:new JSONObject[]{saved(id),game.optJSONObject("cast")}){
            if(cast!=null)for(Iterator<String> it=cast.keys();it.hasNext();)addName(names,it.next());
        }
        if(named(metadata)){
            JSONArray list=metadata.optJSONArray("names");
            for(int i=0;i<list.length();i++)addName(names,list.optString(i,""));
        }
        return names;
    }
    private boolean handoffDone;
    private JSONObject buildAutoCast(JSONObject game,LinkedHashSet<String> names){
        String id=game.optString("id");
        JSONObject original=game.optJSONObject("cast"),cast=saved(id);
        int maleSlot=0,femaleSlot=0;
        for(String name:names){
            if(cast.has(name))continue;
            String preset=original==null?"":original.optString(name,"");
            String voice;
            if(!preset.isEmpty()){
                voice=preset;
            }else if(CharacterSpeech.isLikelyFemaleName(name)){
                voice=CharacterSpeech.autoVoiceForCharacter(name,femaleSlot++);
            }else{
                voice=CharacterSpeech.autoVoiceForCharacter(name,maleSlot++);
            }
            try{cast.put(name,voice);}
            catch(org.json.JSONException e){throw new IllegalArgumentException(e);}
        }
        return cast;
    }
    private void choose(JSONObject game,LinkedHashSet<String> names,boolean playNow,boolean openCastEditor){
        String id=game.optString("id");
        String title=game.optString("title",id);
        SharedPreferences prefs=SettingsPanel.prefs(owner);
        JSONObject cast=buildAutoCast(game,names);
        SharedPreferences.Editor ed=prefs.edit().putString("cast."+id,cast.toString());
        String story=game.optString("characters","").trim();
        if(!story.isEmpty()&&prefs.getString("prompt."+id,"").trim().isEmpty()){
            ed.putString("prompt."+id,story);
        }
        ed.apply();
        SettingsPanel.select(owner,id,title);
        GameDatabase.preload(owner,id);
        owner.game.setText(id);
        int n=cast.length();
        boolean hasData=GameDatabase.hasDedicatedDataset(owner,id,title);
        StringBuilder toastMsg=new StringBuilder("Đã chọn ").append(title);
        if(n>0)toastMsg.append(" · tự áp giọng ").append(n).append(" nhân vật");
        if(hasData)toastMsg.append(" · sẵn dữ liệu dịch");
        Toast.makeText(owner,toastMsg.toString(),Toast.LENGTH_SHORT).show();
        handoffDone=true;
        dialog.dismiss();
        if(openCastEditor){
            SettingsPanel.show(owner,"cast");
            return;
        }
        if(owner.isPlayingNow()){
            owner.onGameChanged(id);
            return;
        }
        if(playNow||(owner.isCatalogLaunch()&&owner.hasPairedConsole())){
            owner.launchInstantPlay();
        }else if(owner.isCatalogLaunch()){
            owner.finish();
        }
    }
    private void details(JSONObject game){
        String id=game.optString("id"),title=game.optString("title");
        LinkedHashSet<String> names=roster(game);
        LinearLayout body=column();
        body.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff221c18,0xff131218,0xff0b0b10}));
        body.setPadding(dp(18),dp(16),dp(18),dp(18));
        LinearLayout hero=new LinearLayout(owner);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        CatalogCover cover=new CatalogCover(owner);
        cover.bind(title,library.optJSONObject(id));
        hero.addView(cover,new LinearLayout.LayoutParams(dp(116),dp(158)));
        LinearLayout heroMeta=column();
        heroMeta.setPadding(dp(16),0,0,0);
        LinearLayout heroChips=new LinearLayout(owner);
        heroChips.setOrientation(LinearLayout.HORIZONTAL);
        TextView sysChip=chip("● "+system.toUpperCase(Locale.ROOT),GOLD,0x26e8c680,0x55e8c680);
        heroChips.addView(sysChip);
        if(GameDatabase.hasDedicatedDataset(owner,id,title)){
            TextView dsChip=chip("✦ Dữ liệu dịch",EMERALD,0x1e34c77b,0x5534c77b);
            LinearLayout.LayoutParams dLp=new LinearLayout.LayoutParams(-2,-2);dLp.leftMargin=dp(6);
            heroChips.addView(dsChip,dLp);
        }
        heroMeta.addView(heroChips);
        TextView heading=text(title,23,WHITE,true);
        heading.setLineSpacing(dp(3),1.05f);
        heading.setPadding(0,dp(8),0,dp(4));
        heroMeta.addView(heading);
        if(!names.isEmpty()){
            heroMeta.addView(text(names.size()+" nhân vật đã nhận diện",13,SOFT,false));
        }
        hero.addView(heroMeta,new LinearLayout.LayoutParams(0,-2,1));
        body.addView(hero);
        TextView label=text("Nhân vật & giọng tự áp",16,GOLD,true);
        label.setPadding(0,dp(14),0,dp(8));
        body.addView(label);
        TextView actors=text("",15,WHITE,false);
        actors.setTag("gameCharacters");
        actors.setLineSpacing(dp(3),1);
        actors.setBackground(surface(0xff1d1c24,0x33e8c680,16));
        actors.setPadding(dp(14),dp(12),dp(14),dp(12));
        body.addView(actors);
        Runnable update=()->{
            String story=game.optString("characters","").trim();
            JSONObject previewCast=buildAutoCast(game,names);
            ArrayList<String> items=new ArrayList<>();
            for(String n:names){
                String v=previewCast.optString(n,"");
                items.add(v.isEmpty()?n:n+" ("+v+")");
            }
            String line=items.isEmpty()?"Chưa có danh sách nhân vật cho game này.":String.join("   ·   ",items);
            actors.setText(line+(story.isEmpty()?"":"\n\n"+story));
        };
        update.run();
        TextView tip=text("Tự động gán giọng riêng cho từng nhân vật của game khi bạn chọn. Có thể vào chơi ngay hoặc tùy chỉnh lại giọng.",13,SOFT,false);
        tip.setPadding(0,dp(10),0,dp(10));
        body.addView(tip);
        Button playNowBtn=owner.button("▶  Chọn & Chơi ngay");
        playNowBtn.setTextColor(0xff16120b);
        playNowBtn.setTextSize(15);
        playNowBtn.setTypeface(Typeface.DEFAULT_BOLD);
        playNowBtn.setBackground(surface(GOLD,0xffffe6b5));
        playNowBtn.setPadding(dp(14),dp(10),dp(14),dp(10));
        LinearLayout.LayoutParams pLp=new LinearLayout.LayoutParams(-1,-2);
        pLp.bottomMargin=dp(8);
        body.addView(playNowBtn,pLp);
        Button voice=action("Tùy chỉnh giọng từng nhân vật");
        body.addView(voice);
        LinearLayout add=new LinearLayout(owner);
        EditText name=new EditText(owner);
        name.setHint("Tên nhân vật");name.setSingleLine(true);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(48)});
        add.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        Button insert=action("Thêm");
        insert.setOnClickListener(v->{
            int count=names.size();
            addName(names,name.getText().toString());
            if(count==names.size()){name.setError("Kiểm tra tên, tên trùng hoặc giới hạn 128 nhân vật.");return;}
            name.setText("");update.run();
        });
        add.addView(insert);
        add.setPadding(0,dp(10),0,dp(10));
        body.addView(add);
        // Per-game localization dataset section (token-saving hybrid lookup)
        TextView dbHeader=text("Dữ liệu dịch của «"+title+"» (Tiết kiệm token AI)",16,GOLD,true);
        dbHeader.setPadding(0,dp(12),0,dp(6));
        body.addView(dbHeader);
        TextView dbInfo=text("",13,SOFT,false);
        dbInfo.setBackground(surface(0xff231f22,0xff403738));
        dbInfo.setPadding(dp(12),dp(10),dp(12),dp(10));
        Runnable refreshDbInfo=()->{
            GameDatabase.Stats dbStats=GameDatabase.stats(owner,id);
            String dbSummary=(dbStats.bundledCount>0||dbStats.importedCount>0||dbStats.learnedCount>0)
                ?"Dữ liệu riêng: "+dbStats.bundledCount+" có sẵn · "+dbStats.importedCount+" file đã nạp · "+dbStats.learnedCount+" AI tự học\nThuật ngữ game chung: "+dbStats.commonCount+" mục.\nKhi chơi app ưu tiên khớp dữ liệu trước (0 token), câu chưa có mới gọi AI rồi tự lưu lại."
                :"Chưa có gói riêng cho game này (vẫn dùng "+dbStats.commonCount+" thuật ngữ game chung + AI tự học từng câu để lần sau không tốn token).";
            dbInfo.setText(dbSummary);
        };
        refreshDbInfo.run();
        body.addView(dbInfo);
        Button importPack=action("Nhập dataset cho «"+title+"» (.json / .csv / .po / .txt)");
        LinearLayout.LayoutParams impLp=new LinearLayout.LayoutParams(-1,-2);
        impLp.topMargin=dp(8);
        body.addView(importPack,impLp);
        importPack.setOnClickListener(v->DatasetImportActivity.launch(owner,id,title));
        Button pullPack=action("Tải cập nhật dataset «"+title+"» từ GitHub");
        LinearLayout.LayoutParams pullLp=new LinearLayout.LayoutParams(-1,-2);
        pullLp.topMargin=dp(6);
        body.addView(pullPack,pullLp);
        pullPack.setOnClickListener(v->{
            pullPack.setEnabled(false);
            pullPack.setText("Đang kiểm tra dataset trên GitHub…");
            new Thread(()->{
                try{
                    GitHubDatasetSync.PullResult pr=GitHubDatasetSync.pullLatestFromGitHub(owner,id,title);
                    owner.runOnUiThread(()->{
                        pullPack.setEnabled(true);
                        pullPack.setText("Tải cập nhật dataset «"+title+"» từ GitHub");
                        refreshDbInfo.run();
                        Toast.makeText(owner,"Đã tải "+pr.addedCount+" mục cho "+pr.datasetTitle,Toast.LENGTH_LONG).show();
                    });
                }catch(Exception err){
                    String msg=err.getMessage()==null?"Không tải được từ GitHub":err.getMessage();
                    owner.runOnUiThread(()->{
                        pullPack.setEnabled(true);
                        pullPack.setText("Tải cập nhật dataset «"+title+"» từ GitHub");
                        Toast.makeText(owner,msg,Toast.LENGTH_LONG).show();
                    });
                }
            },"PullDataset").start();
        });
        ScrollView scroll=new ScrollView(owner);
        scroll.addView(body);
        AlertDialog detail=new AlertDialog.Builder(owner).setView(scroll)
                .setNegativeButton("Quay lại",null)
                .setPositiveButton("Chọn game",(d,which)->choose(game,names,false,false)).create();
        SharedPreferences detailPrefs=SettingsPanel.prefs(owner);
        SharedPreferences.OnSharedPreferenceChangeListener dbListener=(sp,k)->{
            if(GameDatabase.PREF_UPDATED_AT.equals(k))owner.runOnUiThread(()->{if(detail.isShowing())refreshDbInfo.run();});
        };
        detailPrefs.registerOnSharedPreferenceChangeListener(dbListener);
        detail.setOnDismissListener(d->detailPrefs.unregisterOnSharedPreferenceChangeListener(dbListener));
        playNowBtn.setOnClickListener(v->{
            detail.dismiss();choose(game,names,true,false);
        });
        voice.setOnClickListener(v->{
            detail.dismiss();choose(game,names,false,true);
        });
        if(names.isEmpty()){
            Button lookup=action("Tìm nhân vật bằng Gemini");
            body.addView(lookup);
            TextView note=text("Gửi tên game và hệ máy tới Google. Có thể phát sinh phí. Hãy kiểm tra gợi ý trước khi lưu.",13,SOFT,false);
            note.setPadding(0,dp(8),0,0);body.addView(note);
            String platformId=system;
            lookup.setOnClickListener(v->{
                if(!Gemini.has(owner)){
                    note.setText("Hãy thêm khóa Gemini trong Cách dịch, sau đó thử lại.");
                    SettingsPanel.show(owner,"engine");return;
                }
                lookup.setEnabled(false);note.setText("Đang tìm nhân vật…");
                new Thread(()->{
                    try{
                        JSONArray list=Gemini.characters(owner,title,platformId);
                        owner.runOnUiThread(()->{
                            if(owner.isDestroyed()||!detail.isShowing())return;
                            for(int i=0;i<list.length();i++)addName(names,list.optString(i));
                            update.run();
                            lookup.setEnabled(true);
                            note.setText(list.length()==0?"Chưa tìm được tên đáng tin cậy. Hãy thêm tên từ phụ đề.":"Gợi ý của Gemini có thể sai. Kiểm tra trước khi chọn game.");
                        });
                    }catch(Exception error){
                        owner.runOnUiThread(()->{
                            if(!detail.isShowing())return;
                            lookup.setEnabled(true);
                            note.setText("Không lấy được danh sách. Kiểm tra mạng, khóa Gemini và hạn mức.");
                        });
                    }
                },"GameCast").start();
            });
        }
        JSONObject menu=game.optJSONObject("menu");
        if(menu!=null&&menu.length()>0){
            StringBuilder rows=new StringBuilder();
            for(Iterator<String> keys=menu.keys();keys.hasNext();){
                String k=keys.next();rows.append(k).append("   →   ").append(menu.optString(k)).append("\n");
            }
            section(body,"Menu",rows.toString().trim());
        }
        String guide=game.optString("guide","").trim();
        if(!guide.isEmpty())section(body,"Hướng dẫn",guide);
        body.setFocusableInTouchMode(true);
        body.requestFocus();
        detail.show();
    }
    private void section(LinearLayout body,String title,String value){
        TextView label=text(title,16,GOLD,true);
        label.setPadding(0,dp(15),0,dp(6));
        body.addView(label);body.addView(text(value,15,WHITE,false));
    }
}
