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
    static String words(String text){
        Matcher m=NAME.matcher(text);
        return m.matches()?m.group(2):text;
    }
    static String remoteVoice(Context context,String line,String original,int index){
        String name=speaker(original);
        if(name.isEmpty())name=speaker(line);
        android.content.SharedPreferences prefs=SettingsPanel.prefs(context);
        try{
            JSONObject cast=new JSONObject(prefs.getString("cast."+prefs.getString("game","default"),"{}"));
            for(Iterator<String> it=cast.keys();it.hasNext();){
                String key=it.next();
                if(key.equalsIgnoreCase(name))return cast.getString(key);
            }
        }catch(Exception ignored){}
        return SettingsPanel.VOICES[index].split(" · ")[1];
    }
    static ArrayList<Voice> installed(TextToSpeech tts){
        ArrayList<Voice> voices=new ArrayList<>();
        Set<Voice> all=tts.getVoices();
        if(all!=null)for(Voice v:all)
            if(!v.isNetworkConnectionRequired()&&"vi".equals(v.getLocale().getLanguage()))voices.add(v);
        voices.sort(Comparator.comparing(Voice::getName));
        return voices;
    }
    static int speak(Context owner,TextToSpeech tts,String line,String source,String utterance){
        android.content.SharedPreferences prefs=SettingsPanel.prefs(owner);
        String id=prefs.getString("game","default");
        String name=speaker(source);
        if(name.isEmpty())name=speaker(line);
        String selected="",voiceName="";
        float pitch=0;
        try{
            JSONObject cast=new JSONObject(prefs.getString("cast."+id,"{}"));
            for(Iterator<String> it=cast.keys();it.hasNext();){
                String key=it.next();
                if(key.equalsIgnoreCase(name)){
                    selected=cast.optString(key);
                    JSONObject local=new JSONObject(prefs.getString("localVoices."+id,"{}")).optJSONObject(key);
                    if(local!=null){
                        voiceName=local.optString("voice","");
                        pitch=local.optInt("pitch",100)/100f;
                    }
                    break;
                }
            }
        }catch(Exception ignored){}
        int index=0;
        for(int i=1;i<SettingsPanel.VOICES.length;i++)
            if(SettingsPanel.VOICES[i].endsWith(" · "+selected))index=i;
        tts.setLanguage(Locale.forLanguageTag("vi-VN"));
        if(index>0){
            ArrayList<Voice> voices=installed(tts);
            if(!voices.isEmpty()){
                Voice picked=voices.get((index-1)%voices.size());
                for(Voice voice:voices)if(voice.getName().equals(voiceName))picked=voice;
                tts.setVoice(picked);
            }
            Matcher m=NAME.matcher(line);
            if(m.matches())line=m.group(2);
        }
        tts.setPitch(pitch>0?pitch:new float[]{1f,.90f,1.08f,.96f,1.15f,.84f,1.03f}[index]);
        return tts.speak(line,TextToSpeech.QUEUE_FLUSH,null,utterance);
    }
}
