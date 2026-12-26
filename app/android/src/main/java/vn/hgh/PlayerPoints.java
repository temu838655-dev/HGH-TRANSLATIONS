package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.LocalDate;
import java.util.*;

final class PlayerPoints {
    static SharedPreferences store(Context c){return c.getSharedPreferences("players.local",0);}
    static String name(Context c){
        String n=SettingsPanel.prefs(c).getString("nickname","").trim();
        return n.isEmpty()?"Người chơi 1":n;
    }
    static String day(Context c){return LocalDate.now()+":"+name(c);}
    static int points(Context c){return store(c).getInt("score:"+name(c),0);}
    static int color(Context c){return store(c).getInt("color:"+name(c),0xffffdb95);}
    static synchronized void award(Context c,String action){
        SharedPreferences p=store(c);
        String name=name(c),day=day(c);
        String key=action+":"+name;
        if(day.equals(p.getString(key,"")))return;
        int score=action.equals("check")?5:action.equals("play")?10:15;
        SharedPreferences.Editor edit=p.edit();
        if(action.equals("lines")){
            int n=(day.equals(p.getString("date:"+name,""))?p.getInt("n:"+name,0):0)+1;
            edit.putString("date:"+name,day).putInt("n:"+name,n);
            if(n<10){edit.apply();return;}
        }
        edit.putString(key,day).putInt("score:"+name,points(c)+score).apply();
    }
    static int count(Context c){
        return day(c).equals(store(c).getString("date:"+name(c),""))?store(c).getInt("n:"+name(c),0):0;
    }
    static boolean done(Context c,String action){return day(c).equals(store(c).getString(action+":"+name(c),""));}
    static List<String> ranks(Context c){
        ArrayList<String> players=new ArrayList<>();
        for(String k:store(c).getAll().keySet())if(k.startsWith("score:"))players.add(k.substring(6));
        players.sort(Comparator.<String>comparingInt(name->store(c).getInt("score:"+name,0)).reversed().thenComparing(String::compareTo));
        return players;
    }
}
