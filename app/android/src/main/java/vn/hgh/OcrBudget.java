package vn.hgh;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.concurrent.Callable;

/** Bound actual POST attempts across nested key, model and provider loops. */
final class OcrBudget {
    private static final ThreadLocal<OcrBudget> current=new ThreadLocal<>();
    private int sent;
    private boolean rejected;
    private final java.util.function.BooleanSupplier obsolete;
    private OcrBudget(java.util.function.BooleanSupplier obsolete){this.obsolete=obsolete;}

    static String run(java.util.function.BooleanSupplier obsolete,Callable<String> call)throws Exception{
        current.set(new OcrBudget(obsolete));
        try{
            String value=call.call();
            if(value==null||value.trim().isEmpty())throw new IOException("Empty translation");
            return value;
        }finally{current.remove();}
    }
    static void beforePost()throws IOException{
        OcrBudget b=current.get();
        if(b==null)return;
        if(b.obsolete.getAsBoolean()||b.sent>=2||(b.sent>0&&!b.rejected))
            throw new IOException("OCR request already sent or obsolete");
        b.sent++;
        b.rejected=false;
    }
    static void prepare(java.net.HttpURLConnection conn,int bytes)throws IOException{
        if(current.get()==null)return;
        beforePost();
        conn.setFixedLengthStreamingMode(bytes);
        conn.setConnectTimeout(Math.min(conn.getConnectTimeout(),1600));
        conn.setReadTimeout(Math.min(conn.getReadTimeout(),3500));
        GameDatabase.recordAiCall();
    }
    static void status(int code){
        OcrBudget b=current.get();
        if(b!=null)b.rejected=code==401||code==403||code==404||code==429;
    }

    /** UI thread only. Repeated frames never extend the cooldown. */
    static final class Failures {
        private final LinkedHashMap<String,Long> until=new LinkedHashMap<>();
        private int consecutive;
        private long pausedUntil;
        void success(){consecutive=0;pausedUntil=0;}
        void record(String key,long now){
            if(++consecutive>=3){pausedUntil=now+8000;consecutive=0;}
            until.put(key,now+20000);
            if(until.size()>64)until.remove(until.keySet().iterator().next());
        }
        boolean blocked(String key,long now){return now<pausedUntil||now<until.getOrDefault(key,0L);}
        void clear(){until.clear();success();}
    }
}
