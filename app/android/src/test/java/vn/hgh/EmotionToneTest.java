package vn.hgh;

import static org.junit.Assert.*;
import org.junit.Test;

public class EmotionToneTest {
    @Test public void detectsCoreEmotions() {
        assertEquals("whisper", EmotionTone.detect("Suỵt, nói nhỏ thôi.", "").code);
        assertEquals("surprise", EmotionTone.detect("Không thể nào?!", "").code);
        assertEquals("angry", EmotionTone.detect("Chết tiệt, im đi!", "").code);
        assertEquals("fear", EmotionTone.detect("Cứu với, nguy hiểm quá!", "").code);
        assertEquals("shout", EmotionTone.detect("Dừng lại!!", "").code);
        assertEquals("shout", EmotionTone.detect("Chạy đi", "RUN RIGHT NOW!").code);
        assertEquals("sad", EmotionTone.detect("Xin lỗi, tạm biệt em.", "").code);
        assertEquals("sad", EmotionTone.detect("Có lẽ vậy…", "").code);
        assertEquals("happy", EmotionTone.detect("Tuyệt vời, chúng ta thắng rồi!", "").code);
        assertEquals("neutral", EmotionTone.detect("Hôm nay trời mát.", "").code);
    }

    @Test public void adjustsProsodyAndHandlesSpeakerPrefix() {
        EmotionTone sad = EmotionTone.detect("Jason: Tôi buồn lắm", "");
        assertEquals("sad", sad.code);
        assertTrue(sad.pitchMul < 1.0f);
        assertTrue(sad.rateMul < 1.0f);

        EmotionTone angry = EmotionTone.detect("Kael: Shut up!", "Kael: Shut up!");
        assertEquals("angry", angry.code);
        assertTrue(angry.rateMul > 1.0f);
    }
}
