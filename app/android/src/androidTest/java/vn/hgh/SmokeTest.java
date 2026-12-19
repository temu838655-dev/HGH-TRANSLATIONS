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
 private void awaitLayout(boolean portrait) throws InterruptedException {
    for(int i=0;i<50;i++){
        java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean();
        onView(isRoot()).check((view,missing)->{
            if(missing!=null)throw missing;
            ready.set(portrait ? view.getHeight()>view.getWidth() : view.getWidth()>view.getHeight());
        });
        if(ready.get())return;
        Thread.sleep(200);
    }
    org.junit.Assert.fail("Expected portrait="+portrait);
 }
 @Test public void videoAndOCR() throws Exception {
    awaitLayout(true);
    onView(withText("Ghép và chơi PS4 / PS5")).perform(scrollTo(),click());
    onView(withText("Thử H.264 và Vietsub")).perform(scrollTo(),click());
    for(int i=0;i<60;i++){
        java.util.concurrent.atomic.AtomicBoolean seen=new java.util.concurrent.atomic.AtomicBoolean();
        onView(withTagValue(is((Object)"captions"))).check((view,missing)->{
            if(missing!=null)throw missing;
            seen.set(((android.widget.TextView)view).getText().toString().contains("Nam"));
        });
        if(seen.get())break;
        Thread.sleep(500);
    }
    onView(withTagValue(is((Object)"captions"))).check(matches(withText(containsString("Nam"))));
    awaitLayout(false);
    onView(withContentDescription("rotateGameplay")).perform(click());
    awaitLayout(true);
    onView(withText("Kết thúc")).perform(click());
    awaitLayout(true);
 }
 @Test public void cloudTranslationIsOptIn(){
    onView(withText("Ghép và chơi PS4 / PS5")).perform(scrollTo(),click());
    String cloud="Dịch Gemini · gửi chữ OCR tới Companion và dịch vụ AI đã cấu hình";
    String audio="Thay OCR bằng gửi âm thanh game tới Companion để dịch";
    onView(withText(cloud)).check(matches(isNotChecked())).perform(scrollTo(),click());
    onView(withText(audio)).check(matches(isNotChecked())).perform(scrollTo(),click());
    onView(withText(cloud)).check(matches(isNotChecked()));
    onView(withText(audio)).check(matches(isChecked()));
 }
 @Test public void localGameGuide() throws Exception {
    onView(withText("Ghép và chơi PS4 / PS5")).perform(scrollTo(),click());
    onView(withText(containsString("Kho game"))).perform(scrollTo(),click());
    onView(withHint("Tìm tên game")).perform(replaceText("Elden Ring"),closeSoftKeyboard());
    onView(withText("Tìm trên máy")).perform(click());
    for(int i=0;i<50;i++){
        java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean();
        onView(isAssignableFrom(android.widget.ListView.class)).check((view,missing)->{
            if(missing!=null)throw missing;
            android.widget.ListView list=(android.widget.ListView)view;
            ready.set(list.isEnabled()&&list.getCount()>0&&"Elden Ring".equals(list.getItemAtPosition(0)));
        });
        if(ready.get())break;
        Thread.sleep(100);
    }
    onData(anything()).inAdapterView(isAssignableFrom(android.widget.ListView.class)).atPosition(0).perform(click());
    onView(withText(containsString("Melina"))).check(matches(isDisplayed()));
    onView(withText("Chọn game")).perform(click());
    onView(withText("elden-ring")).check(matches(isAssignableFrom(android.widget.EditText.class)));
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

