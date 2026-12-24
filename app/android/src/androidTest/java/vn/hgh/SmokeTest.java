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
 private void openToolbarIfCollapsed(String targetDesc){
    for(int i=0;i<10;i++){
        try{
            onView(withContentDescription("Mở thanh công cụ")).check(matches(isDisplayed())).perform(click());
            Thread.sleep(260);
        }catch(Throwable ignored){}
        try{
            onView(withContentDescription(targetDesc)).check(matches(isDisplayingAtLeast(90)));
            return;
        }catch(Throwable ignored){
            try{Thread.sleep(150);}catch(InterruptedException ignored2){}
        }
    }
 }
 @Test public void translationToolsWithoutPairedHost(){
    start.getScenario().onActivity(home->home.startActivity(new android.content.Intent(home,Play.class)
        .putExtra("translate",true).putExtra("host","")));
    for(String title:new String[]{"Khung","Chữ","TV","Giọng","Tắt màn","Cài đặt"})
        onView(withText(endsWith("\n"+title))).check(matches(isDisplayed()));
    onView(withText(endsWith("\nKhung"))).perform(click());
    onView(withText("Hiển thị trên TV")).perform(click());
    onView(withText(containsString("Hiển thị thử trên TV"))).perform(scrollTo()).check(matches(isDisplayed()));
    onView(withText(containsString("Xong"))).perform(scrollTo(),click());
    onView(withText(endsWith("\nTắt màn"))).perform(click());
    onView(withContentDescription("Chạm để bật màn hình")).perform(click());
    onView(withText(endsWith("\nChữ"))).perform(click());
    onView(withText("Vị trí phụ đề trên điện thoại")).check(matches(isDisplayed()));
 }
 @Test public void startToPairingWizard(){
    onView(withText("Ghép và chơi PS4 / PS5")).perform(scrollTo(),click());
    onView(withText("Kết nối")).check(matches(isDisplayed()));
    onView(withText(startsWith("Ghép nối máy"))).perform(scrollTo(),click());
    onView(withText("Bước 1 · Tìm máy chơi game")).check(matches(isDisplayed()));
    onView(withText(startsWith("Nhập địa chỉ bằng tay"))).perform(scrollTo()).check(matches(isDisplayed()));
 }
 @Test public void videoAndOCR() throws Exception {
    awaitLayout(true);
    start.getScenario().onActivity(home->home.startActivity(new android.content.Intent(home,Play.class)));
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
        openToolbarIfCollapsed("Phụ đề và vùng dịch");
        onView(withContentDescription("Phụ đề và vùng dịch")).perform(click());
        onView(withText("Chỉnh vùng quét")).perform(click());
        onView(withText(action)).perform(click());
    }
    openToolbarIfCollapsed("rotateGameplay");
    onView(withContentDescription("rotateGameplay")).perform(click());
    awaitLayout(true);
    // The decor can resize before WindowManager updates the visible display frame.
    for(int i=0;i<50;i++){
        java.util.concurrent.atomic.AtomicBoolean visible=new java.util.concurrent.atomic.AtomicBoolean();
        onView(withContentDescription("Kết thúc")).check((view,missing)->{
            if(missing!=null)throw missing;
            visible.set(view.hasWindowFocus() && isDisplayingAtLeast(90).matches(view));
        });
        if(visible.get())break;
        Thread.sleep(200);
    }
    onView(withContentDescription("Kết thúc")).perform(click());
    awaitLayout(true);
 }
 @Test public void cloudTranslationIsOptIn(){
    start.getScenario().onActivity(home->home.startActivity(new android.content.Intent(home,Play.class)));
    androidx.test.espresso.ViewInteraction provider=onView(withTagValue(is((Object)"psTranslationProvider")));
    provider.check(matches(withSpinnerText("Dịch trên máy")));
    for(String choice:new String[]{"Gửi chữ OCR tới Gemini","Gửi chữ OCR tới OpenAI","Dịch trên máy"}){
        provider.perform(scrollTo(),click());
        onData(is(choice)).perform(click());
        provider.check(matches(withSpinnerText(choice)));
    }
 }
 private void awaitFirstGame(String expected)throws Exception{
    for(int i=0;i<50;i++){
        java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean();
        onView(isAssignableFrom(android.widget.ListView.class)).check((view,missing)->{
            if(missing!=null)throw missing;
            android.widget.ListView list=(android.widget.ListView)view;
            ready.set(list.isEnabled()&&list.getCount()>0&&(expected==null||expected.equals(list.getItemAtPosition(0))));
        });
        if(ready.get())return;
        Thread.sleep(100);
    }
    org.junit.Assert.fail("No result for "+expected);
 }
 // Render only the isolated catalog dialog with the fixture game selected.
 // Never include the underlying pairing screen or the rest of the desktop.
 private void catalogScreenshot(String file)throws Exception{
    if(!"true".equals(androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("captureHghDialog"))
            || android.os.Build.VERSION.SDK_INT<29)return;
    android.content.Context context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext();
    java.util.concurrent.atomic.AtomicReference<android.graphics.Bitmap> rendered=new java.util.concurrent.atomic.AtomicReference<>();
    onView(isRoot()).check((root,missing)->{
        if(missing!=null)throw missing;
        android.view.View dialog=root.findViewById(android.R.id.content);
        org.junit.Assert.assertNotNull(dialog);
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(dialog.getWidth(),dialog.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas=new android.graphics.Canvas(bitmap);
        canvas.drawColor(0xff141214);
        dialog.draw(canvas);
        rendered.set(bitmap);
    });
    android.graphics.Bitmap bitmap=rendered.get();
    android.content.ContentValues values=new android.content.ContentValues();
    values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME,file);
    values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE,"image/png");
    values.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,"Pictures/HGH-tests/");
    android.content.ContentResolver storage=context.getContentResolver();
    android.net.Uri uri=storage.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
    org.junit.Assert.assertNotNull(uri);
    try(java.io.OutputStream out=storage.openOutputStream(uri)){
        org.junit.Assert.assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out));
    }finally{bitmap.recycle();}
 }
 @Test public void catalogCoverAndCharacters()throws Exception{
    onView(withText("Ghép và chơi PS4 / PS5")).perform(scrollTo(),click());
    onView(withText(containsString("Game đang chơi"))).perform(scrollTo(),click());
    // The dashboard launches Play with catalog=true, which opens the existing game picker.
    onView(withText("PS4")).check(matches(isDisplayed()));
    onView(withText("PS5")).check(matches(isDisplayed()));
    onView(withText("Xbox One")).check(doesNotExist());
    awaitFirstGame(null);
    Thread.sleep(450);
    catalogScreenshot("HGH-catalog.png");
    onView(withHint("Tìm tên game")).perform(replaceText("GTA 6"),closeSoftKeyboard());
    onView(withText("Tìm trên máy")).perform(click());
    awaitFirstGame("Grand Theft Auto VI");
    onData(anything()).inAdapterView(isAssignableFrom(android.widget.ListView.class)).atPosition(0).perform(click());
    onView(withTagValue(is((Object)"gameCharacters"))).check(matches(allOf(isDisplayed(),withText(containsString("Jason")))));
    onView(withTagValue(is((Object)"gameCharacters"))).check(matches(allOf(isDisplayed(),withText(containsString("Lucia")))));
    for(int n=0;n<40;n++){
        java.util.concurrent.atomic.AtomicBoolean loaded=new java.util.concurrent.atomic.AtomicBoolean();
        onView(withContentDescription("Ảnh bìa Grand Theft Auto VI")).check((image,missing)->loaded.set(missing==null));
        if(loaded.get())break;
        Thread.sleep(100);
    }
    onView(withContentDescription("Ảnh bìa Grand Theft Auto VI")).check(matches(isDisplayed()));
    catalogScreenshot("HGH-cast.png");
    onView(withText("Chọn game")).perform(click());
    android.content.Context ctx=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext();
    android.content.SharedPreferences prefs=SettingsPanel.prefs(ctx);
    String id=prefs.getString("game","");
    org.json.JSONObject cast=new org.json.JSONObject(prefs.getString("cast."+id,"{}"));
    org.junit.Assert.assertTrue(cast.has("Jason")&&cast.has("Lucia"));
 }
 @Test public void localGameGuide() throws Exception {
    onView(withText("Ghép và chơi PS4 / PS5")).perform(scrollTo(),click());
    onView(withText(containsString("Game đang chơi"))).perform(scrollTo(),click());
    // The dashboard launches Play with catalog=true, which opens the existing game picker.
    onView(withHint("Tìm tên game")).perform(replaceText("Elden Ring"),closeSoftKeyboard());
    onView(withText("Tìm trên máy")).perform(click());
    awaitFirstGame("Elden Ring");
    onData(anything()).inAdapterView(isAssignableFrom(android.widget.ListView.class)).atPosition(0).perform(click());
    onView(withTagValue(is((Object)"gameCharacters"))).check(matches(allOf(isDisplayed(),withText(containsString("Melina")))));
    onView(withText("Chọn game")).perform(click());
    onView(withText(containsString("Elden Ring"))).perform(scrollTo()).check(matches(isDisplayed()));
    android.content.Context ctx=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext();
    android.content.SharedPreferences prefs=SettingsPanel.prefs(ctx);
    org.junit.Assert.assertEquals("elden-ring",prefs.getString("game",""));
    org.json.JSONObject cast=new org.json.JSONObject(prefs.getString("cast.elden-ring","{}"));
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
        onView(withText(containsString("Chưa cấu hình Client ID"))).perform(scrollTo()).check(matches(isDisplayed()));
    }
    onView(withText("Mở Xbox Remote Play")).perform(scrollTo()).check(matches(isDisplayed()));
    onView(withText("Bật dịch nổi")).perform(scrollTo()).check(matches(isDisplayed()));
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
 @Test public void geminiErrorClassificationDoesNotRevokeOnServerFailure() throws Exception {
    org.json.JSONObject misleading=new org.json.JSONObject()
        .put("error",new org.json.JSONObject()
            .put("message","Invalid API key while upstream service failed"));
    java.io.IOException failure=GeminiKeys.failure(500,null,misleading,1700000000000L);
    org.junit.Assert.assertFalse(failure instanceof GeminiKeys.Refusal);
    org.json.JSONObject invalid=new org.json.JSONObject()
        .put("error",new org.json.JSONObject().put("details",
            new org.json.JSONArray().put(new org.json.JSONObject().put("reason","API_KEY_INVALID"))));
    java.io.IOException refused=GeminiKeys.failure(403,null,invalid,1700000000000L);
    org.junit.Assert.assertTrue(refused instanceof GeminiKeys.Refusal);
    org.junit.Assert.assertEquals(Long.MAX_VALUE,((GeminiKeys.Refusal)refused).until);
    java.io.IOException throttle=GeminiKeys.failure(429,"30",new org.json.JSONObject(),1700000000000L);
    org.junit.Assert.assertTrue(throttle instanceof GeminiKeys.Refusal);
    org.junit.Assert.assertEquals(1700000030000L,((GeminiKeys.Refusal)throttle).until);
 }

}

