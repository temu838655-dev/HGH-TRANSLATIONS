package vn.hgh;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import java.util.*;
import java.util.regex.*;
import org.json.JSONObject;

final class CharacterSpeech {
    private static final Pattern NAME=Pattern.compile("^\\s*(?:[•·*\\-–—]+\\s*)?\\[?([^:\\n：\\]]{1,48}?)\\]?\\s*(?:[:：]|\\s+[-–—]\\s+)\\s*(.+)$",Pattern.DOTALL);
    static String speaker(String text){
        Matcher m=NAME.matcher(text);
        return m.matches()?m.group(1).trim():"";
    }
    static String words(String text){
        Matcher m=NAME.matcher(text);
        return m.matches()?m.group(2):text;
    }
    private static final String[] MALE_VOICES={"Minh Quân","Quang Sơn","Adam","Anh Khôi","Minh Đức","Mạnh Dũng","Phạm Tuyên","Thanh Bình","Xuân Vĩnh","Minh Triết","Thái Sơn","Đức Trí"};
    private static final String[] FEMALE_VOICES={"Mai Anh","Ngọc Trân","Kim Thanh","Ngọc Huyền","Ngọc Linh","Quỳnh Anh","Trúc Ly","Đoan Trang","Mỹ Duyên","Thùy Dung","Thục Đoan"};
    private static final java.util.Set<String> FEMALE_HINTS=new java.util.HashSet<>(Arrays.asList(
        "lucia","ellie","tess","melina","ranni","malenia","freya","yuna","aloy","lara","tifa","aerith","yuffie",
        "ada","claire","jill","rebecca","ashley","grace","rose","mia","elena","chloe","nadine","sadie","abigail",
        "mary","molly","karen","tilly","susan","ciri","yennefer","triss","keira","shani","ves","panam","judy",
        "evelyn","alt","songbird","rogue","meredith","kassandra","eivor","naoe","bayonetta","jeanne","samus",
        "zelda","midna","peach","daisy","rosalina","pauline","2b","a2","kaine","devola","popola","makoto","ann",
        "futaba","haru","kasumi","yukari","mitsuru","aigis","chie","yukiko","rise","naoto","chun-li","cammy",
        "juri","sakura","mai","kitana","mileena","sonya","jade","sindel","cassie","jacqui","li mei","ashrah",
        "gwen","mj","felicia","selina","harley","barbara","talia","ivy","kara","north","alice","chloe","max",
        "rachel","amanda","ripley","senua","hornet","maelle","lune","sciel","hinako","atsu","eve","lily",
        "clementine","cortana","kait","anya","jaina","sylvanas","mercy","tracer","d.va","widowmaker","kiriko",
        "ashe","brigitte","pharah","sombra","ana","moira","mei","nami","robin","hinata","tsunade","mikasa",
        "asuna","rem","ram","emilia","nezuko","shinobu","mitsuri","yor","anya","frieren","fern","maomao"));
    static boolean isLikelyFemaleName(String rawName){
        if(rawName==null)return false;
        String clean=rawName.trim().toLowerCase(Locale.ROOT);
        if(clean.isEmpty())return false;
        if(FEMALE_HINTS.contains(clean))return true;
        String first=clean.split("[\\s._-]+")[0];
        return FEMALE_HINTS.contains(first);
    }
    static boolean isFemaleVoiceName(String voiceName){
        if(voiceName==null||voiceName.isEmpty())return false;
        for(String f:FEMALE_VOICES)if(f.equalsIgnoreCase(voiceName.trim()))return true;
        return voiceName.toLowerCase(Locale.ROOT).contains("hoaimy");
    }
    static String autoVoiceForCharacter(String name,int slot){
        if(isLikelyFemaleName(name))return FEMALE_VOICES[Math.floorMod(slot,FEMALE_VOICES.length)];
        return MALE_VOICES[Math.floorMod(slot,MALE_VOICES.length)];
    }
    static final long STICKY_SPEAKER_TTL_MS=12000L;
    private static String stickySpeaker="";
    private static String stickyGame="";
    private static long stickyAt=0L;

    static synchronized void resetStickySpeaker(){
        stickySpeaker="";stickyGame="";stickyAt=0L;
    }

    static synchronized String resolveSpeaker(String gameId,String line,String original,long nowMs){
        String g=gameId==null?"default":gameId;
        if(!g.equals(stickyGame)){
            stickySpeaker="";stickyGame=g;stickyAt=0L;
        }
        String name=speaker(original==null?"":original);
        if(name.isEmpty())name=speaker(line==null?"":line);
        if(!name.isEmpty()){
            stickySpeaker=name;
            stickyAt=nowMs;
            return name;
        }
        if(!stickySpeaker.isEmpty()&&nowMs-stickyAt<=STICKY_SPEAKER_TTL_MS){
            return stickySpeaker;
        }
        return "";
    }

    static String lookupCastVoice(Context context,String line,String original){
        android.content.SharedPreferences prefs=SettingsPanel.prefs(context);
        String gameId=prefs.getString("game","default");
        String name=resolveSpeaker(gameId,line,original,android.os.SystemClock.elapsedRealtime());
        if(name.isEmpty())return "";
        try{
            JSONObject cast=new JSONObject(prefs.getString("cast."+gameId,"{}"));
            for(Iterator<String> it=cast.keys();it.hasNext();){
                String key=it.next();
                if(key.equalsIgnoreCase(name))return cast.optString(key,"");
            }
        }catch(Exception ignored){}
        return "";
    }
    static float sherpaPitchForLine(Context context,String line,String original){
        String assigned=lookupCastVoice(context,line,original);
        if(!assigned.isEmpty()){
            for(int i=1;i<SettingsPanel.VOICES.length;i++){
                if(SettingsPanel.VOICES[i].endsWith(" · "+assigned))return SettingsPanel.PITCH[i];
            }
        }
        android.content.SharedPreferences prefs=SettingsPanel.prefs(context);
        String name=resolveSpeaker(prefs.getString("game","default"),line,original,android.os.SystemClock.elapsedRealtime());
        if(!name.isEmpty()){
            int h=name.toLowerCase(Locale.ROOT).hashCode();
            if(isLikelyFemaleName(name)){
                float[] fSpread={1.06f,1.10f,1.14f,1.08f,1.12f};
                return fSpread[Math.floorMod(h,fSpread.length)];
            }
            float[] mSpread={0.86f,0.91f,0.95f,0.89f,0.98f};
            return mSpread[Math.floorMod(h,mSpread.length)];
        }
        return OfflineSpeech.selectedSherpaPitch(context);
    }
    static String remoteVoice(Context context,String line,String original,int index){
        String assigned=lookupCastVoice(context,line,original);
        if(!assigned.isEmpty())return assigned;
        return SettingsPanel.VOICES[index].split(" · ")[1];
    }
    static ArrayList<Voice> installed(TextToSpeech tts){
        ArrayList<Voice> offline=new ArrayList<>(),online=new ArrayList<>();
        Set<Voice> all=tts.getVoices();
        if(all!=null)for(Voice v:all){
            if("vi".equals(v.getLocale().getLanguage())){
                if(v.isNetworkConnectionRequired())online.add(v);
                else offline.add(v);
            }
        }
        ArrayList<Voice> voices=offline.isEmpty()?online:offline;
        voices.sort(Comparator.comparing(Voice::getName));
        return voices;
    }
    static void chooseLocal(Context owner,TextToSpeech tts){
        String selected=SettingsPanel.prefs(owner).getString("localVoice","");
        if(!selected.isEmpty())for(Voice voice:installed(tts))
            if(voice.getName().equals(selected)){tts.setVoice(voice);break;}
    }
    private static final WeakHashMap<android.media.MediaPlayer,android.media.audiofx.LoudnessEnhancer> BOOSTERS=new WeakHashMap<>();
    static float level(Context owner){return Math.max(0f,Math.min(2f,SettingsPanel.prefs(owner).getInt("voiceVolume",100)/100f));}
    static android.os.Bundle params(Context owner){
        android.os.Bundle params=new android.os.Bundle();
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,Math.min(1f,level(owner)));return params;
    }
    static void volume(Context owner,android.media.MediaPlayer player){
        volume(owner,player,1f);
    }
    static void volume(Context owner,android.media.MediaPlayer player,float mul){
        float gain=Math.max(0f,Math.min(2f,level(owner)*mul));
        float base=Math.min(1f,gain);
        player.setVolume(base,base);
        releaseVolume(player);
        if(gain>1.01f){
            try{
                int mb=(int)Math.round(2000.0*Math.log10(gain));
                android.media.audiofx.LoudnessEnhancer booster=new android.media.audiofx.LoudnessEnhancer(player.getAudioSessionId());
                booster.setTargetGain(mb);
                booster.setEnabled(true);
                BOOSTERS.put(player,booster);
            }catch(Exception ignored){}
        }
    }
    static void releaseVolume(android.media.MediaPlayer player){
        if(player==null)return;
        android.media.audiofx.LoudnessEnhancer old=BOOSTERS.remove(player);
        if(old!=null){try{old.release();}catch(Exception ignored){}}
    }
    static int speak(Context owner,TextToSpeech tts,String line,String source,String utterance){
        float baseRate=Math.max(.8f,Math.min(2f,SettingsPanel.prefs(owner).getFloat("speed",1f)));
        return speak(owner,tts,line,source,utterance,baseRate);
    }
    static int speak(Context owner,TextToSpeech tts,String line,String source,String utterance,float baseRate){
        android.content.SharedPreferences prefs=SettingsPanel.prefs(owner);
        String id=prefs.getString("game","default");
        String name=resolveSpeaker(id,line,source,android.os.SystemClock.elapsedRealtime());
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
        int engine=OfflineSpeech.selectedEngine(owner);
        int globalSpeaker=prefs.getInt("speaker",0);
        int sherpaIdx=prefs.getInt("sherpaVoice",0);
        boolean usedSherpaFallback=false;
        if(index==0){
            if(engine==OfflineSpeech.ENGINE_VIENEU&&globalSpeaker>0&&globalSpeaker<SettingsPanel.VOICES.length){
                index=globalSpeaker;
            }else if(engine==OfflineSpeech.ENGINE_SHERPA){
                usedSherpaFallback=true;
            }
        }
        Voice current=tts.getVoice();
        if(current==null||!"vi".equals(current.getLocale().getLanguage()))tts.setLanguage(Locale.forLanguageTag("vi-VN"));
        float autoPitch=0;
        try{
            ArrayList<Voice> voices=installed(tts);
            boolean autoCast=index==0&&pitch<=0&&!name.isEmpty();
            if(autoCast){
                int h=name.toLowerCase(Locale.ROOT).hashCode();
                if(!voices.isEmpty()){
                    tts.setVoice(voices.get(Math.floorMod(h,voices.size())));
                }
                float[] spread={0.86f,0.93f,1.00f,1.07f,1.14f,0.90f,1.10f};
                autoPitch=spread[Math.floorMod(h,spread.length)];
            }else if(usedSherpaFallback){
                if(!voices.isEmpty()){
                    String sName=OfflineSpeech.selectedSherpaVoice(owner);
                    boolean wantFemale=sName.contains("(Nữ)");
                    Voice picked=voices.get(Math.floorMod(sherpaIdx,voices.size()));
                    for(Voice v:voices){
                        String n=v.getName().toLowerCase(Locale.ROOT);
                        if(wantFemale&&(n.contains("female")||n.contains("gft")||n.contains("vic")||n.contains("sfg"))){picked=v;break;}
                        if(!wantFemale&&(n.contains("male")||n.contains("vie")||n.contains("gfu"))){picked=v;break;}
                    }
                    tts.setVoice(picked);
                }
            }else if(index==0){
                chooseLocal(owner,tts);
            }else{
                if(!voices.isEmpty()){
                    Voice picked=voices.get(Math.floorMod(index-1,voices.size()));
                    for(Voice voice:voices)if(voice.getName().equals(voiceName))picked=voice;
                    tts.setVoice(picked);
                }
            }
            Matcher m=NAME.matcher(line);
            if(m.matches())line=m.group(2);
        }catch(Exception ignored){
            try{tts.setLanguage(Locale.forLanguageTag("vi-VN"));}catch(Exception ignored2){}
        }
        float tone=pitch>0?pitch:autoPitch>0?autoPitch:usedSherpaFallback?OfflineSpeech.selectedSherpaPitch(owner):SettingsPanel.PITCH[index];
        float rate=baseRate;
        android.os.Bundle bundle=params(owner);
        if(prefs.getBoolean("emotion",true)){
            EmotionTone emotion=EmotionTone.detect(line,source);
            tone=EmotionTone.clamp(tone*emotion.pitchMul,0.65f,1.65f);
            rate=EmotionTone.clamp(baseRate*emotion.rateMul,0.65f,2.0f);
            float vol=EmotionTone.clamp(level(owner)*emotion.volumeMul,0f,1f);
            bundle.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,vol);
        }
        tts.setPitch(tone);
        tts.setSpeechRate(rate);
        int rc;
        try{
            rc=tts.speak(line,TextToSpeech.QUEUE_FLUSH,bundle,utterance);
        }catch(Exception e){rc=-1;}
        if(rc<0){
            // Guaranteed fallback to default system vi-VN voice when selected voice fails.
            try{
                tts.setLanguage(Locale.forLanguageTag("vi-VN"));
                tts.setPitch(1.0f);
                tts.setSpeechRate(baseRate);
                return tts.speak(line,TextToSpeech.QUEUE_FLUSH,params(owner),utterance);
            }catch(Exception ignored){return -1;}
        }
        return rc;
    }
}
