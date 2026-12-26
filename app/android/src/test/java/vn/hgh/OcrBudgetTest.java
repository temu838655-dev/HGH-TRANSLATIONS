package vn.hgh;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;

public class OcrBudgetTest {
    private int sends(int status,boolean stale)throws Exception{
        int[] count={0};
        OcrBudget.run(()->stale,()->{
            for(int provider=0;provider<3;provider++)for(int key=0;key<8;key++){
                try{OcrBudget.beforePost();}
                catch(IOException blocked){continue;}
                count[0]++;
                if(status!=0)OcrBudget.status(status);
            }
            return "done";
        });
        return count[0];
    }
    @Test public void noReplayOnTimeoutOrBadResponse()throws Exception{
        for(int status:new int[]{0,200,400,500,503})assertEquals(1,sends(status,false));
        assertEquals(0,sends(200,true));
        for(int status:new int[]{401,403,404,429})assertEquals(2,sends(status,false));
    }
    @Test public void emptyResponseAndCleanup()throws Exception{
        try{OcrBudget.run(()->false,()->{OcrBudget.beforePost();return " ";});fail();}
        catch(IOException expected){}
        OcrBudget.beforePost(); // separate non-OCR call is not blocked
    }
    @Test public void pauseAfterThreeDistinctFailures(){
        OcrBudget.Failures f=new OcrBudget.Failures();
        f.record("a",0);f.record("b",100);f.record("c",200);
        assertTrue(f.blocked("d",8199));
        assertFalse(f.blocked("d",8200));
        assertTrue(f.blocked("a",8200));
    }
    @Test public void suppressRepeatedFailures()throws Exception{
        OcrBudget.Failures failed=new OcrBudget.Failures();
        int calls=0;
        for(int frame=0;frame<100;frame++){
            String key=TextDedupe.normalize(frame%2==0?"Open gate 1!":"OPEN GATE 1");
            long now=frame*100L;
            if(failed.blocked(key,now))continue;
            calls+=sends(500,false);
            failed.record(key,now);
        }
        assertEquals(1,calls);
        assertFalse(failed.blocked(TextDedupe.normalize("Open gate 2"),10000));
        assertFalse(failed.blocked(TextDedupe.normalize("Open gate 1"),20000));
    }
}
