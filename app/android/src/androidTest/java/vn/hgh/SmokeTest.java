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
    for(String action:new String[]{"Hủy","Xong"}){
        onView(withContentDescription("Phụ đề và vùng dịch")).perform(click());
        onView(withText("Chỉnh vùng quét")).perform(click());
        onView(withText(action)).perform(click());
    }
    onView(withContentDescription("rotateGameplay")).perform(click());
    awaitLayout(true);
    // The decor can resize before WindowManager updates the visible display frame.
    for(int i=0;i<50;i++){
        java.util.concurrent.atomic.AtomicBoolean visible=new java.util.concurrent.atomic.AtomicBoolean();
        onView(withText("Kết thúc")).check((view,missing)->{
            if(missing!=null)throw missing;
            visible.set(view.hasWindowFocus() && isDisplayingAtLeast(90).matches(view));
        });
        if(visible.get())break;
        Thread.sleep(200);
    }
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
    android.content.Context ctx=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext();
    org.json.JSONObject cast=new org.json.JSONObject(SettingsPanel.prefs(ctx).getString("cast.elden-ring","{}"));
    org.junit.Assert.assertEquals("Mai Anh",cast.getString("Melina"));
 }
 @Test public void xboxSubtitleRegion() throws Exception {
    android.graphics.Bitmap frame=android.graphics.Bitmap.createBitmap(1296,720,android.graphics.Bitmap.Config.ARGB_8888);
    android.graphics.Canvas canvas=new android.graphics.Canvas(frame);
    canvas.drawColor(android.graphics.Color.BLACK);
    android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    paint.setColor(android.graphics.Color.WHITE);
    paint.setTextSize(60);
    canvas.drawText("Follow the trail",320,607,paint);
    java.nio.ByteBuffer raw=java.nio.ByteBuffer.allocateDirect(frame.getByteCount());
    frame.copyPixelsToBuffer(raw);raw.flip();
    android.graphics.Bitmap crop=XboxCaptions.cropBand(raw,frame.getRowBytes(),1280,720,504);
    org.junit.Assert.assertEquals(180,crop.getHeight());
    com.google.mlkit.vision.text.TextRecognizer reader=com.google.mlkit.vision.text.TextRecognition.getClient(
        com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS);
    try{
        String words=com.google.android.gms.tasks.Tasks.await(
            reader.process(com.google.mlkit.vision.common.InputImage.fromBitmap(crop,0)),
            30,java.util.concurrent.TimeUnit.SECONDS).getText();
        org.junit.Assert.assertTrue(words,words.contains("Follow"));
    }finally{reader.close();crop.recycle();frame.recycle();}
 }
 @Test public void xboxSetup(){
    onView(withText("Xbox One / Series X|S")).perform(scrollTo(),click());
    onView(withText("Lấy mã đăng nhập")).perform(scrollTo()).check(matches(isDisplayed()));
    if(BuildConfig.XBOX_CLIENT_ID.isEmpty()){
        onView(withText("Lấy mã đăng nhập")).perform(click());
        onView(withText(containsString("Chưa cấu hình Client ID"))).check(matches(isDisplayed()));
    }
    onView(withText("Mở Xbox Remote Play")).perform(scrollTo()).check(matches(isDisplayed()));
    onView(withText("Bật dịch nổi")).perform(scrollTo()).check(matches(isDisplayed()));
    onView(withHint("https://địa-chỉ-companion")).perform(scrollTo(),replaceText("192.168.1.20"),closeSoftKeyboard());
    onView(withText("Mở trình phát Xbox")).perform(scrollTo(),click());
    onView(withHint("https://địa-chỉ-companion")).check(matches(hasErrorText("Cần HTTPS")));
 }
 @Test public void invalidAddress(){
    onView(withText("Dò máy")).perform(scrollTo(),click());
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

