package vn.hgh;

import androidx.test.ext.junit.rules.ActivityScenarioRule;
import org.junit.Rule;
import org.junit.Test;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.onData;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.*;

public class SmokeTest {
 @Rule public ActivityScenarioRule<Main> start=new ActivityScenarioRule<>(Main.class);
 @Test public void videoAndOCR() throws Exception {
    onView(withText("Ghép và chơi PS4 / PS5")).perform(scrollTo(),click());
    onView(withText("Thử H.264 và Vietsub")).perform(scrollTo(),click());
    for(int i=0;i<30;i++){
        try{
            onView(withTagValue(is((Object)"captions"))).check(matches(withText(containsString("Nam"))));
            onView(withText("Kết thúc")).perform(click());
            return;
        }catch(AssertionError e){if(i==29)throw e;Thread.sleep(1000);}
    }
 }
 @Test public void invalidAddress(){
    onView(isAssignableFrom(android.widget.EditText.class)).perform(replaceText("999.0.0.1"),closeSoftKeyboard());
    onView(withText("Dò trong mạng")).perform(scrollTo(),click());
    onView(withText("IPv4 không hợp lệ")).check(matches(isDisplayed()));
 }
 @Test public void vietnamesePassThrough(){
    onView(withText("Dịch phụ đề từ ảnh hoặc văn bản")).perform(scrollTo(),click());
    onView(withTagValue(is((Object)"sourceLanguage"))).perform(scrollTo(),click());
    onData(is("Tiếng Việt")).perform(click());
    onView(withTagValue(is((Object)"sourceText"))).perform(scrollTo(),replaceText("Xin chào"),closeSoftKeyboard());
    onView(withText("Dịch trên thiết bị")).perform(scrollTo(),click());
    onView(allOf(withText("Xin chào"),not(isAssignableFrom(android.widget.EditText.class)))).perform(scrollTo()).check(matches(isDisplayed()));
 }
}

