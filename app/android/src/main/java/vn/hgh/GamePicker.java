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
    private final Runnable search=this::local;
    private Button previous,next,offline;
    private TextView status;
    private ListView rows;
    private int page,epoch;
    private String system;
    private static final int LOCAL_PAGE_SIZE=40;
    private JSONObject catalog,library;
    private static final int GOLD=0xffffd28b,WHITE=0xfffaf7f2,SOFT=0xffc7c0bb;
    private int dp(int n){return Math.round(n*owner.getResources().getDisplayMetrics().density);}
    private TextView text(String value,int sp,int color,boolean bold){
        TextView t=new TextView(owner);
        t.setText(value);t.setTextSize(sp);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    private GradientDrawable surface(int color,int line){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(15));
        d.setStroke(dp(1),line);return d;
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
        control.setBackground(surface(0xff302822,0xff584435));
        control.setPadding(dp(12),dp(6),dp(12),dp(6));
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
        body.setBackgroundColor(0xff121115);
        body.setPadding(dp(14),dp(12),dp(14),dp(8));
        LinearLayout header=new LinearLayout(owner);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(text("Kho game",25,WHITE,true),new LinearLayout.LayoutParams(0,-2,1));
        Button close=action("Đóng");
        close.setOnClickListener(v->dialog.dismiss());
        header.addView(close);
        body.addView(header);
        LinearLayout tabs=new LinearLayout(owner);
        tabs.setPadding(0,dp(12),0,dp(8));
        selectedPlatform=owner.model.getSelectedItemPosition()==0?1:0;
        for(int i=0;i<PLATFORMS.length;i++){
            Button tab=action(PLATFORMS[i].toUpperCase(Locale.ROOT));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
            if(i>0)lp.leftMargin=dp(8);
            tabs.addView(tab,lp);
            int index=i;
            tab.setOnClickListener(v->{
                if(selectedPlatform==index)return;
                selectedPlatform=index;
                markTab(tabs);local();
            });
        }
        markTab(tabs);
        body.addView(tabs);
        LinearLayout controls=new LinearLayout(owner);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        query=new EditText(owner);
        query.setSingleLine(true);
        query.setHint("Tìm tên game");
        query.setTextSize(16);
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
        navigation.setPadding(0,dp(8),0,dp(8));
        status=text("",13,SOFT,false);
        status.setGravity(android.view.Gravity.CENTER);
        navigation.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        navigation.addView(next);
        body.addView(navigation);
        rows=new ListView(owner);
        rows.setDivider(new android.graphics.drawable.ColorDrawable(0));
        rows.setDividerHeight(dp(8));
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
        dialog=new AlertDialog.Builder(owner).setView(body).create();
        dialog.setOnDismissListener(d->{
            query.removeCallbacks(search);
            epoch++;
            matches=null;
        });
        body.setFocusableInTouchMode(true);
        body.requestFocus();
        dialog.show();
        dialog.getWindow().setLayout(-1,-1);
        local();
    }

    private void markTab(LinearLayout tabs){
        for(int i=0;i<tabs.getChildCount();i++){
            Button tab=(Button)tabs.getChildAt(i);
            boolean active=i==selectedPlatform;
            tab.setSelected(active);
            tab.setTextColor(active?0xff231c16:GOLD);
            tab.setBackground(active?surface(GOLD,0xffffe6b5):surface(0xff231f22,0xff403738));
            tab.setTypeface(Typeface.DEFAULT_BOLD);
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
        final TextView title=text("",16,WHITE,true),info=text("",13,GOLD,false);
        final CatalogCover cover;
        GameRow(){
            super(owner);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(10),dp(10),dp(12),dp(10));
            setBackground(surface(0xff231f22,0xff403738));
            cover=new CatalogCover(owner);
            addView(cover,new LinearLayout.LayoutParams(dp(57),dp(76)));
            LinearLayout labels=column();
            labels.setPadding(dp(13),0,dp(8),0);
            labels.addView(title);
            info.setPadding(0,dp(5),0,0);
            labels.addView(info);
            addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            addView(text("›",24,GOLD,false));
        }
        void bind(JSONObject game){
            String name=game.optString("title"),id=game.optString("id");
            JSONObject metadata=library.optJSONObject(id);
            title.setText(name);
            cover.bind(name,metadata);
            String platform=system.toUpperCase(Locale.ROOT);
            int count=roster(game).size();
            info.setText(platform+(count>0?"  ·  "+count+" nhân vật":"  ·  Xem hồ sơ"));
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
    private void choose(JSONObject game,LinkedHashSet<String> names){
        String id=game.optString("id");
        SharedPreferences prefs=SettingsPanel.prefs(owner);
        JSONObject original=game.optJSONObject("cast"),cast=saved(id);
        for(String name:names){
            if(cast.has(name))continue;
            String voice=SettingsPanel.VOICES[1+cast.length()%(SettingsPanel.VOICES.length-1)].split(" · ")[1];
            try{cast.put(name,original==null?voice:original.optString(name,voice));}
            catch(org.json.JSONException e){throw new IllegalArgumentException(e);}
        }
        prefs.edit().putString("cast."+id,cast.toString()).apply();
        SettingsPanel.select(owner,id,game.optString("title",id));
        owner.game.setText(id);
        dialog.dismiss();
    }
    private void details(JSONObject game){
        String id=game.optString("id"),title=game.optString("title");
        LinkedHashSet<String> names=roster(game);
        LinearLayout body=column();
        body.setBackgroundColor(0xff19171a);
        body.setPadding(dp(18),dp(18),dp(18),dp(18));
        LinearLayout hero=new LinearLayout(owner);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        CatalogCover cover=new CatalogCover(owner);
        cover.bind(title,library.optJSONObject(id));
        hero.addView(cover,new LinearLayout.LayoutParams(dp(81),dp(108)));
        TextView heading=text(title,21,WHITE,true);
        heading.setPadding(dp(16),0,0,0);hero.addView(heading);
        body.addView(hero);
        TextView label=text("Nhân vật",16,GOLD,true);
        label.setPadding(0,dp(18),0,dp(8));
        body.addView(label);
        TextView actors=text("",16,WHITE,false);
        actors.setTag("gameCharacters");
        actors.setLineSpacing(dp(3),1);
        actors.setBackground(surface(0xff2a2424,0xff514238));
        actors.setPadding(dp(12),dp(12),dp(12),dp(12));
        body.addView(actors);
        Runnable update=()->{
            String story=game.optString("characters","").trim();
            String line=names.isEmpty()?"Chưa có danh sách nhân vật cho game này.":String.join("   ·   ",names);
            actors.setText(line+(story.isEmpty()?"":"\n\n"+story));
        };
        update.run();
        TextView tip=text("Tên phụ đề sẽ được lưu khi bạn chọn game. Có thể đổi giọng cho từng nhân vật.",13,SOFT,false);
        tip.setPadding(0,dp(10),0,dp(10));
        body.addView(tip);
        Button voice=action("Chọn game và gán giọng");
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
        ScrollView scroll=new ScrollView(owner);
        scroll.addView(body);
        AlertDialog detail=new AlertDialog.Builder(owner).setView(scroll)
                .setNegativeButton("Quay lại",null)
                .setPositiveButton("Chọn game",(d,which)->choose(game,names)).create();
        voice.setOnClickListener(v->{
            detail.dismiss();choose(game,names);SettingsPanel.show(owner,"cast");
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
