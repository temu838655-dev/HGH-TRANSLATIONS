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
 @Test public void invalidAddress(){
    onView(isAssignableFrom(android.widget.EditText.class)).perform(replaceText("999.0.0.1"),closeSoftKeyboard());
    onView(withText("Dò trong mạng")).perform(scrollTo(),click());
    onView(withText("IPv4 không hợp lệ")).check(matches(isDisplayed()));
 }
 @Test public void vietnamesePassThrough(){
    onView(withText("Dịch phụ đề từ ảnh hoặc văn bản")).perform(scrollTo(),click());
    onView(isAssignableFrom(android.widget.Spinner.class)).perform(scrollTo(),click());
    onData(is("Tiếng Việt")).perform(click());
    onView(isAssignableFrom(android.widget.EditText.class)).perform(scrollTo(),replaceText("Xin chào"),closeSoftKeyboard());
    onView(withText("Dịch trên thiết bị")).perform(scrollTo(),click());
    onView(allOf(withText("Xin chào"),not(isAssignableFrom(android.widget.EditText.class)))).perform(scrollTo()).check(matches(isDisplayed()));
 }
}

