package vn.hgh;

import android.app.AlertDialog;
import android.widget.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.HashMap;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

final class GamePicker {
    private static final String[] PLATFORMS={"ps4","ps5","xbox-one","xbox-series"};
    private final Play owner;
    private AlertDialog dialog;
    private EditText query;
    private Spinner platform;
    private Button search,previous,next,offline;
    private TextView status;
    private ListView rows;
    private int page,epoch;
    private String term,system;
    private static final int LOCAL_PAGE_SIZE=40;
    private JSONObject catalog;
    private final HashMap<String,JSONObject> profiles=new HashMap<>();
    private ArrayList<JSONObject> matches;

    GamePicker(Play owner){
        this.owner=owner;
        Button open=owner.button("Kho game  ·  Nhân vật, menu và hướng dẫn");
        owner.fields.addView(open);
        open.setOnClickListener(v->show());
    }

    void show(){
        LinearLayout body=new LinearLayout(owner);
        body.setOrientation(LinearLayout.VERTICAL);
        LinearLayout controls=new LinearLayout(owner);
        platform=new Spinner(owner);
        platform.setAdapter(new ArrayAdapter<>(owner,android.R.layout.simple_spinner_dropdown_item,
                new String[]{"PS4","PS5","Xbox One","Xbox Series"}));
        platform.setSelection(owner.model.getSelectedItemPosition()==0?1:0);
        controls.addView(platform);
        query=new EditText(owner);
        query.setSingleLine(true);
        query.setHint("Tìm tên game");
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v,action,event)->{
            if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)return false;
            local();
            return true;
        });
        controls.addView(query,new LinearLayout.LayoutParams(0,-2,1));
        offline=owner.button("Tìm trên máy");
        offline.setOnClickListener(v->local());
        LinearLayout actions=new LinearLayout(owner);
        actions.addView(offline,new LinearLayout.LayoutParams(0,-2,1));
        search=owner.button("Tìm online");
        search.setOnClickListener(v->{
            if(owner.token.length()<24||!owner.companion.getText().toString().trim().startsWith("https://")){
                status.setText("Điền HTTPS và mã Companion trong màn hình chơi");
                return;
            }
            term=query.getText().toString().trim();
            system=PLATFORMS[platform.getSelectedItemPosition()];
            online(1);
        });
        actions.addView(search,new LinearLayout.LayoutParams(0,-2,1));
        body.addView(controls);
        body.addView(actions);
        LinearLayout navigation=new LinearLayout(owner);
        previous=owner.button("‹ Trước");
        previous.setOnClickListener(v->go(page-1));
        next=owner.button("Sau ›");
        next.setOnClickListener(v->go(page+1));
        navigation.addView(previous);
        status=new TextView(owner);
        status.setGravity(android.view.Gravity.CENTER);
        navigation.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        navigation.addView(next);
        body.addView(navigation);
        rows=new ListView(owner);
        body.addView(rows,new LinearLayout.LayoutParams(-1,0,1));
        TextView attribution=new TextView(owner);
        attribution.setGravity(android.view.Gravity.CENTER);
        attribution.setText("Danh mục từ Wikipedia · CC BY-SA 4.0 · Xem nguồn");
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
            epoch++;
            matches=null;
        });
        dialog.show();
        dialog.getWindow().setLayout(-1,-1);
        platform.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            int selected=platform.getSelectedItemPosition();
            public void onNothingSelected(AdapterView<?> view){}
            public void onItemSelected(AdapterView<?> parent,android.view.View view,int pos,long id){
                if(pos!=selected){selected=pos;local();}
            }
        });
        local();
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
            catalog=new JSONObject(read(owner.getAssets().open("index.json"),16777216));
        }
        return catalog.getJSONArray(systemId);
    }

    private void local(){
        int ticket=++epoch;
        String filter=query.getText().toString().trim().toLowerCase(Locale.ROOT);
        String platformId=PLATFORMS[platform.getSelectedItemPosition()];
        search.setEnabled(true);
        previous.setEnabled(false);next.setEnabled(false);rows.setEnabled(false);
        status.setText("Đang tìm trên máy…");
        new Thread(()->{
            try{
                JSONArray all=index(platformId);
                ArrayList<JSONObject> curated=new ArrayList<>(),other=new ArrayList<>();
                for(int i=0;i<all.length();i++){
                    JSONArray pair=all.getJSONArray(i);
                    String id=pair.getString(0),title=pair.getString(1);
                    JSONObject profile=profiles.get(id);
                    if(!title.toLowerCase(Locale.ROOT).contains(filter)&&
                            (profile==null||!profile.optString("title").toLowerCase(Locale.ROOT).contains(filter)))continue;
                    if(profile!=null)curated.add(profile);
                    else other.add(new JSONObject().put("id",id).put("title",title));
                }
                curated.addAll(other);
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
        if(matches==null){online(number);return;}
        int start=(number-1)*LOCAL_PAGE_SIZE;
        int end=Math.min(matches.size(),start+LOCAL_PAGE_SIZE);
        JSONArray result=new JSONArray();
        for(int i=start;i<end;i++)result.put(matches.get(i));
        render(result,number,end<matches.size());
    }

    private JSONObject get(String host,String token,String path,int timeout)throws Exception{
        URL url=new URL(new URL(host),path);
        if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||token.length()<24)throw new IOException();
        HttpsURLConnection conn=(HttpsURLConnection)url.openConnection();
        try{
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(3500);
            conn.setReadTimeout(timeout);
            conn.setRequestProperty("Authorization","Bearer "+token);
            if(conn.getResponseCode()!=200)throw new IOException();
            return new JSONObject(read(conn.getInputStream(),2097152));
        }finally{conn.disconnect();}
    }

    private void online(int number){
        String host=owner.companion.getText().toString().trim();
        String token=owner.token.getText().toString();
        if(!host.startsWith("https://")||token.length()<24){
            status.setText("Điền HTTPS và mã Companion trong màn hình chơi");
            return;
        }
        int id=++epoch;
        String q=term,platformId=system;
        previous.setEnabled(false);next.setEnabled(false);search.setEnabled(false);rows.setEnabled(false);
        status.setText("Đang tải…");
        new Thread(()->{
            try{
                String path="/v1/games?platform="+platformId+"&q="+URLEncoder.encode(q,"UTF-8")+"&page="+number;
                JSONObject response=get(host,token,path,8000);
                JSONArray games=response.getJSONArray("games");
                owner.runOnUiThread(()->{
                    if(id!=epoch||owner.isDestroyed())return;
                    search.setEnabled(true);
                    matches=null;
                    render(games,number,response.optBoolean("more"));
                });
            }catch(Exception e){
                owner.runOnUiThread(()->{
                    if(id!=epoch||owner.isDestroyed())return;
                    search.setEnabled(true);
                    status.setText("Không tải được · kiểm tra Companion hoặc chọn Tìm trên máy");
                });
            }
        }).start();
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
        String label=matches==null?"Online":"Trên máy";
        String count=matches==null?"":"/"+Math.max(1,(matches.size()+LOCAL_PAGE_SIZE-1)/LOCAL_PAGE_SIZE)+" · "+matches.size()+" game";
        status.setText(label+" · "+system+" · trang "+page+count);
        rows.setEnabled(true);
        rows.setAdapter(new ArrayAdapter<>(owner,android.R.layout.simple_list_item_1,titles));
        rows.setOnItemClickListener((parent,v,index,id)->details(entries.get(index)));
    }

    private String description(JSONObject game,String missing){
        String characters=game.isNull("characters")?"":game.optString("characters","").trim();
        String guide=game.isNull("guide")?"":game.optString("guide","").trim();
        StringBuilder text=new StringBuilder("Nhân vật\n").append(characters.isEmpty()?"Chưa có dữ liệu":characters);
        text.append("\n\nMenu");
        JSONObject menu=game.optJSONObject("menu");
        if(menu==null||menu.length()==0)text.append("\nChưa có dữ liệu");
        else for(Iterator<String> keys=menu.keys();keys.hasNext();){
            String k=keys.next();
            text.append("\n").append(k).append("   →   ").append(menu.optString(k));
        }
        text.append("\n\nHướng dẫn\n").append(guide.isEmpty()?missing:guide);
        return text.toString();
    }

    private void details(JSONObject game){
        String host=owner.companion.getText().toString().trim();
        String token=owner.token.getText().toString();
        boolean load=host.startsWith("https://")&&token.length()>=24&&(game.isNull("guide")||game.optString("guide","").trim().isEmpty());
        String missing="Chưa có dữ liệu được xác minh";
        String id=game.optString("id");
        int ticket=epoch;
        AlertDialog detail=new AlertDialog.Builder(owner).setTitle(game.optString("title"))
                .setMessage(description(game,load?"Đang tải hướng dẫn…":missing))
                .setNegativeButton("Quay lại",null)
                .setPositiveButton("Chọn game",(d,which)->{
                    android.content.SharedPreferences prefs=SettingsPanel.prefs(owner);
                    JSONObject cast=game.optJSONObject("cast");
                    if(cast!=null&&!prefs.contains("cast."+id))prefs.edit().putString("cast."+id,cast.toString()).apply();
                    SettingsPanel.select(owner,id,game.optString("title",id));
                    owner.game.setText(id);
                    dialog.dismiss();
                }).show();
        if(!load)return;
        new Thread(()->{
            String message;
            try{
                JSONObject result=get(host,token,"/v1/games/"+id,24000);
                if(!id.equals(result.optString("id")))throw new IOException();
                message=description(result,missing);
            }catch(Exception e){
                message=description(game,missing+" · không tải được hướng dẫn");
            }
            String updated=message;
            owner.runOnUiThread(()->{
                if(ticket==epoch&&!owner.isDestroyed()&&dialog.isShowing()&&detail.isShowing())
                    detail.setMessage(updated);
            });
        }).start();
    }
}
