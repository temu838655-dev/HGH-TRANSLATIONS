package vn.hgh;

import android.media.MediaDataSource;

/** Only one provider call in flight. Keep the newest pending OCR result. */
final class Spoken {
    private final Play owner;
    private final boolean openAI;
    private String game,style;
    void changeGame(String id){
        seq++;pending=null;recent.clear();cache.evictAll();
        game=id;style=SettingsPanel.prefs(owner).getString("style."+id,"natural");
    }
    private String pending;
    private final java.util.ArrayList<String> recent=new java.util.ArrayList<>();
    // One Spoken instance per game session. Store successful translations only.
    private final android.util.LruCache<java.util.List<String>,String> cache=new android.util.LruCache<>(64);
    private final int contextSize;
    final String destination;
    private LiveText target;
    private final java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newSingleThreadExecutor();
    private int active;
    private long nextAllowedAt;
    private boolean closed;
    int seq;

    Spoken(Play owner,String game,boolean openAI){
        destination=SettingsPanel.destination(SettingsPanel.prefs(owner));
        this.openAI=openAI;
        this.owner=owner;
        this.game=game;
        contextSize=Math.max(0,Math.min(10,SettingsPanel.prefs(owner).getInt("context",4)));
        style=SettingsPanel.prefs(owner).getString("style."+game,"natural");
    }
    void submit(String line,LiveText output){
        target=output;
        pending=line;
        seq++;
        startPending();
    }
    private void startPending(){
        if(active>=1||closed||pending==null)return;
        String line=pending;
        final String game=this.game,style=this.style;
        int current=seq;
        pending=null;
        java.util.List<String> history=new java.util.ArrayList<>(recent.subList(Math.max(0,recent.size()-2),recent.size()));
        android.content.SharedPreferences prefs=SettingsPanel.prefs(owner);
        java.util.List<String> key=new java.util.ArrayList<>(history);
        key.add(game);key.add(style);key.add(prefs.getString("prompt."+game,""));
        key.add(openAI?OpenAI.selectedModel(owner):Gemini.selectedModel(owner));key.add(line);
        String cached=cache.get(key);
        if(cached!=null){
            display(cached);
            return;
        }
        if(android.os.SystemClock.elapsedRealtime()<nextAllowedAt){
            target.local(line,current);
            return;
        }
        active++;
        nextAllowedAt=android.os.SystemClock.elapsedRealtime()+1800L;
        pool.execute(()->{
            String result;
            boolean limited=false;
            try{result=openAI?OpenAI.translate(owner.getApplicationContext(),line,game,style,history,destination):Gemini.translate(owner.getApplicationContext(),line,game,style,history,destination);}
            catch(Exception e){
                result=null;
                limited=GeminiKeys.shortError(e).contains("429");
            }
            String text=result;
            boolean wasLimited=limited;
            owner.runOnUiThread(()->{
                active=Math.max(0,active-1);
                if(wasLimited)nextAllowedAt=android.os.SystemClock.elapsedRealtime()+6000L;
                if(closed)return;
                if(current==seq){
                    if(text!=null){
                        cache.put(key,text);
                        display(text);
                    }
                    else target.local(line,current);
                }
                startPending();
            });
        });
    }
    private void display(String text){
        if(contextSize>0){
            int count=Math.min(200,text.codePointCount(0,text.length()));
            recent.add(text.substring(0,text.offsetByCodePoints(0,count)));
            if(recent.size()>contextSize)recent.remove(0);
        }
        target.display(text);
    }
    void close(){cache.evictAll();recent.clear();closed=true;pending=null;target=null;pool.shutdownNow();}
    static MediaDataSource source(byte[] data){
            return new MediaDataSource(){
                public long getSize(){return data.length;}
                public void close(){}
                public int readAt(long pos,byte[] dest,int offset,int count){
                    if(pos<0||pos>=data.length)return -1;
                    int size=Math.min(count,data.length-(int)pos);
                    System.arraycopy(data,(int)pos,dest,offset,size);return size;
                }
            };
    }
}
