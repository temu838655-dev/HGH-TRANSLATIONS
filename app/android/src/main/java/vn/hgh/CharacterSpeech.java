package vn.hgh;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import java.util.*;
import java.util.regex.*;
import org.json.JSONObject;

final class CharacterSpeech {
    private static final Pattern NAME=Pattern.compile("^\\s*([^:\\n：]{1,48}?)(?:[:：]|\\s+[-–—]\\s+)\\s*(.+)$",Pattern.DOTALL);
    static String speaker(String text){
        Matcher m=NAME.matcher(text);
        return m.matches()?m.group(1).trim():"";
    }
    static void speak(Context owner,TextToSpeech tts,String line,String source,String utterance){
        android.content.SharedPreferences prefs=SettingsPanel.prefs(owner);
        String id=prefs.getString("game","default");
        String name=speaker(source);
        if(name.isEmpty())name=speaker(line);
        String selected="";
        try{
            JSONObject cast=new JSONObject(prefs.getString("cast."+id,"{}"));
            for(Iterator<String> it=cast.keys();it.hasNext();){
                String key=it.next();
                if(key.equalsIgnoreCase(name)){selected=cast.optString(key);break;}
            }
        }catch(Exception ignored){}
        int index=0;
        for(int i=1;i<SettingsPanel.VOICES.length;i++)
            if(SettingsPanel.VOICES[i].endsWith(" · "+selected))index=i;
        tts.setLanguage(Locale.forLanguageTag("vi-VN"));
        if(index>0){
            ArrayList<Voice> voices=new ArrayList<>();
            Set<Voice> all=tts.getVoices();
            if(all!=null)for(Voice v:all)
                if(!v.isNetworkConnectionRequired()&&"vi".equals(v.getLocale().getLanguage()))voices.add(v);
            voices.sort(Comparator.comparing(Voice::getName));
            if(!voices.isEmpty())tts.setVoice(voices.get((index-1)%voices.size()));
            Matcher m=NAME.matcher(line);
            if(m.matches())line=m.group(2);
        }
        tts.setPitch(new float[]{1f,.90f,1.08f,.96f,1.15f,.84f,1.03f}[index]);
        tts.speak(line,TextToSpeech.QUEUE_FLUSH,null,utterance);
    }
}
