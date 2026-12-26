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
 @Test public void communityPackAndMixedDialogue() throws Exception {
    android.content.Context c=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext();
    String game="qa-"+java.util.UUID.randomUUID();
    java.io.File file=CommunityPack.local(c,game);
    String original="Follow the glowing blue path tonight";
    String translated="Đi theo con đường xanh đang phát sáng tối nay";
    try(CommunityPack.PackWriter pack=new CommunityPack.PackWriter(c,"","",new java.util.HashSet<>())){
        pack.row(original,translated);
        pack.out.flush();
        byte[] data=java.nio.file.Files.readAllBytes(pack.tmp.toPath());
        String json=new String(data,java.nio.charset.StandardCharsets.UTF_8)+"]";
        byte[] bytes=json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        LargeDatasetStore.importStream(file,new java.io.ByteArrayInputStream(bytes),false,bytes.length,null);
        GameDatabase.LookupResult answer=GameDatabase.lookup(c,game,original+"\nUnlisted glimmering silver boulders");
        org.junit.Assert.assertTrue(answer.partialHit);
        org.junit.Assert.assertEquals("Unlisted glimmering silver boulders",answer.missingTextForAi());
        org.junit.Assert.assertEquals(translated+"\nCâu còn thiếu",answer.mergeAiLines("Câu còn thiếu"));
        try{pack.row("github_pat_DO_NOT_SHARE","secret");org.junit.Assert.fail();}catch(java.io.IOException expected){}
        try{CommunityPack.copy(new java.io.ByteArrayInputStream(bytes),new java.io.ByteArrayOutputStream(),8);org.junit.Assert.fail();}
        catch(java.io.IOException expected){}
    }finally{LargeDatasetStore.delete(file);}
 }
 @Test public void missingChoiceAndUniqueCount(){
    org.junit.Assert.assertEquals("1. Go home\n2. Talk\n3. Run away",TextDedupe.filterHudLines("1. Go home\nTalk\n3. Run away"));
    org.junit.Assert.assertEquals(0.0,LargeDatasetStore.ocrSimilarity("boardplatform12","boardplatform13"),0);
 }
 @Test public void streamDatabaseAcrossBatches() throws Exception {
    long large=50L*1024*1024*1024;
    org.junit.Assert.assertTrue(DatasetImportActivity.shouldStream(large,"game.json"));
    org.junit.Assert.assertTrue(DatasetImportActivity.shouldStream(-1,"game.JSON"));
    java.io.File dir=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir();
    java.io.File db=new java.io.File(dir,"qa-import.db");
    java.io.File source=new java.io.File(dir,"qa-import.json");
    try {
        try(java.io.Writer out=new java.io.BufferedWriter(new java.io.FileWriter(source))){
            out.write("[");
            String padding=new String(new char[1800]).replace((char)0,' ');
            for(int i=0;i<10001;i++){
                if(i>0)out.write(",");
                out.write("[\"Line "+i+"\",\"Test "+i+"\"]"+padding);
            }
            out.write("]");
        }
        org.junit.Assert.assertTrue(source.length()>LargeDatasetStore.STREAMING_THRESHOLD_BYTES);
        try(java.io.InputStream in=new java.io.FileInputStream(source)){
            LargeDatasetStore.ImportStats stats=LargeDatasetStore.importStream(db,in,true,source.length(),null);
            org.junit.Assert.assertEquals(10001,stats.totalInDb);
            org.junit.Assert.assertEquals(source.length(),stats.bytesRead);
        }
        org.junit.Assert.assertEquals("Test 10000",LargeDatasetStore.lookupNormalized(db,TextDedupe.normalize("Line 10000")));
    } finally {LargeDatasetStore.delete(db);source.delete();}
 }
 @Test public void pairingWelcomePresentation() throws Exception {
    PairWelcome[] shown=new PairWelcome[1];
    try {
        start.getScenario().onActivity(home->shown[0]=new PairWelcome(home,()->{}));
        onView(withText("Đã kết nối thành công"))
            .inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).check(matches(isDisplayed()));
        onView(withText(PairWelcome.LINE)).check((view,missing)->{
            if(missing!=null)throw missing;
            android.widget.TextView label=(android.widget.TextView)view;
            org.junit.Assert.assertTrue(label.getHeight()>=label.getLayout().getHeight()+label.getPaddingTop()+label.getPaddingBottom());
        });
        captureScreen("HGH-welcome.png");
    } finally {
        start.getScenario().onActivity(home->{if(shown[0]!=null)shown[0].close();});
    }
 }
 @Test public void webTranslationControls() throws Exception {
    onView(withText("Dịch video trên web")).perform(scrollTo(),click());
    onView(withContentDescription("Thanh địa chỉ")).check(matches(isDisplayed()));
    onView(withContentDescription("Bắt đầu dịch")).check(matches(isDisplayed()));
    captureScreen("HGH-web.png");
    onView(withContentDescription("Tùy chỉnh dịch web")).perform(click());
    onView(withContentDescription("Cỡ chữ phụ đề")).check(matches(isDisplayed()));
    onView(withContentDescription("Thu gọn")).perform(click());
    onView(withContentDescription("Cỡ chữ phụ đề")).check(matches(not(isDisplayed())));
    onView(withContentDescription("Đóng")).perform(click());
 }
 @Test public void switchVoiceEngines(){
    onView(withText("Giọng đọc")).perform(scrollTo(),click());
    for(String engine:new String[]{"Giọng cơ bản","Giọng AI","Giọng máy","Giọng cơ bản"}){
        onView(withText(engine)).perform(click()).check(matches(isChecked()));
    }
 }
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
    android.content.Context context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext();
    try(androidx.test.core.app.ActivityScenario<Play> play=androidx.test.core.app.ActivityScenario.launch(
            new android.content.Intent(context,Play.class).putExtra("translate",true).putExtra("host",""))){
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
 @Test public void phoneSetupKeepsPlayVisible() throws Exception {
    onView(withText("HGH Translator")).check(matches(isDisplayed()));
    captureScreen("HGH-home.png");
    onView(withContentDescription("Chạm để các bạn đồng hành nhảy lên")).check(doesNotExist());
    onView(withContentDescription("Cài đặt")).check((gear,missing)->{
        if(missing!=null)throw missing;
        int[] position=new int[2];
        gear.getLocationOnScreen(position);
        org.junit.Assert.assertTrue(position[0]>gear.getRootView().getWidth()/2);
    });
    onView(withText("Ghép và chơi PS4 / PS5")).perform(scrollTo(),click());
    onView(withText("Chơi trên điện thoại")).perform(scrollTo(),click());
    onView(withText("Bạn chơi ở đâu?")).check(matches(isDisplayed()));
    onView(withText("Chơi")).check(matches(isCompletelyDisplayed()));
    captureScreen("HGH-play.png");
    onView(withText("Hình và tay cầm")).perform(scrollTo(),click());
    onView(withText("Độ rõ nút ảo")).perform(scrollTo()).check(matches(isDisplayed()));
    onView(withText("Chơi")).check(matches(isCompletelyDisplayed()));
 }
 @Test public void captionPositionSelection() throws Exception {
    onView(withText("Phụ đề")).perform(scrollTo(),click());
    onView(withText("Giữa")).perform(click()).check(matches(isChecked()));
    captureScreen("HGH-caption.png");
    onView(withText("Dưới")).perform(click()).check(matches(isChecked()));
    onView(withText(startsWith("Độ dày viền"))).perform(scrollTo());
    onView(withText("Xong")).check(matches(isCompletelyDisplayed())).perform(click());
 }
 // Render only the active app view with the emulator fixture. Never capture the desktop.
 private void captureScreen(String file)throws Exception{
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
    captureScreen("HGH-catalog.png");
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
    captureScreen("HGH-cast.png");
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
 @Test public void invalidAddress(){
    onView(withText("Dò máy")).perform(scrollTo(),click());
    onView(isAssignableFrom(android.widget.EditText.class)).perform(replaceText("999.0.0.1"),closeSoftKeyboard());
    onView(withText("Dò trong mạng")).perform(scrollTo(),click());
    onView(withText("IPv4 không hợp lệ")).check(matches(isDisplayed()));
 }
 @Test public void settingsAndTranslation() throws Exception {
    onView(withText("Nhận diện/OCR")).check(doesNotExist());
    onView(withContentDescription("Cài đặt")).perform(click());
    onView(withText("Dịch văn bản")).check(doesNotExist());
    onView(withText("Chọn ảnh phụ đề")).check(doesNotExist());
    captureScreen("HGH-settings.png");
    onView(withText("Cách dịch")).perform(scrollTo(),click());
    captureScreen("HGH-engine.png");
    onView(withText("Google Gemini")).perform(scrollTo(),click());
    onView(withContentDescription("Dịch sang")).check(matches(isDisplayed()));
    onView(withContentDescription("Khóa API Gemini")).perform(scrollTo()).check(matches(isDisplayed()));
    onView(withContentDescription("Khóa API OpenAI")).check(matches(not(isDisplayed())));
    onView(withContentDescription("Khóa API Groq")).check(matches(not(isDisplayed())));
    captureScreen("HGH-keys.png");
    android.content.Context context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext();
    GeminiKeys vault=GeminiKeys.get(context);
    if(!vault.has()){
        try{
            onView(withContentDescription("Khóa API Gemini")).perform(replaceText("qa_test_only_1612345678")).check(matches(withText("")));
            for(int wait=0;wait<50&&!vault.has();wait++)Thread.sleep(100);
            org.junit.Assert.assertEquals("qa_test_only_1612345678",vault.firstSecret());
        }finally{
            for(GeminiKeys.Summary entry:vault.summaries())if(entry.mask.endsWith("5678"))vault.remove(entry.id);
        }
    }
    onView(withText("Dịch trên máy")).perform(scrollTo(),click());
    for(String name:OfflinePacks.names)onView(withContentDescription("Gói tiếng "+name)).perform(scrollTo()).check(matches(isDisplayed()));
    java.util.Set<String> models=new java.util.HashSet<>();
    org.junit.Assert.assertFalse(OfflinePacks.ready(models,"en"));
    models.add("vi");
    org.junit.Assert.assertTrue(OfflinePacks.ready(models,"en"));
    org.junit.Assert.assertFalse(OfflinePacks.ready(models,"ja"));
    models.add("ja");
    org.junit.Assert.assertTrue(OfflinePacks.ready(models,"ja"));
    captureScreen("HGH-offline.png");
    onView(withText("Dịch sang   ·   Dịch trên máy")).perform(scrollTo()).check(matches(isDisplayed()));
 }
 @Test public void lgSelection() throws Exception {
    onView(withText("Phụ đề trên TV")).perform(scrollTo(),click());
    onView(withText("TV LG")).perform(scrollTo(),click());
    onView(withText("Tiếp tục")).perform(scrollTo(),click());
    onView(withText(endsWith("TV đời cũ"))).perform(scrollTo(),click());
    onView(withText("◉  TV đời cũ")).check(matches(isDisplayed()));
    onView(withText(startsWith("Lựa chọn này lưu"))).perform(scrollTo());
    captureScreen("HGH-lg.png");
    onView(withText(endsWith("TV đời mới"))).perform(scrollTo(),click());
    onView(withText("◉  TV đời mới")).check(matches(isDisplayed()));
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

 @Test public void defaultOcrRegionAndHudFilterOnEmulator() throws Exception {
    com.google.mlkit.vision.text.TextRecognizer reader=com.google.mlkit.vision.text.TextRecognition.getClient(
        com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS);
    // 1) 1080p frame with 2-line bottom subtitle, left-aligned speaker, and heavy HUD clutter
    android.graphics.Bitmap fullHd=android.graphics.Bitmap.createBitmap(1920,1080,android.graphics.Bitmap.Config.ARGB_8888);
    android.graphics.Bitmap cropHd=null;
    android.graphics.Bitmap letterbox=android.graphics.Bitmap.createBitmap(1920,1080,android.graphics.Bitmap.Config.ARGB_8888);
    android.graphics.Bitmap cropLb=null;
    try{
        android.graphics.Canvas c=new android.graphics.Canvas(fullHd);
        c.drawColor(0xff1e2430);
        android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setColor(android.graphics.Color.WHITE);
        p.setTextSize(46);
        // HUD clutter in top/corners and even near bottom corner
        c.drawText("HP 100/100",60,90,p);
        c.drawText("N NE E",860,70,p);
        c.drawText("$1,250",1650,90,p);
        c.drawText("30 / 120",1640,985,p);
        // Left-aligned 1st line & centered 2nd line inside default 90%x30% (X=96..1824, Y=702..1026)
        p.setTextSize(54);
        c.drawText("Arthur: Stay close to the ridge.",130,805,p);
        c.drawText("The storm is rolling in fast.",480,910,p);

        android.graphics.Rect defRoi=OcrRegion.Box.defaultBottom().toAndroidRect(1920,1080,OcrRegion.Box.fullFrame());
        org.junit.Assert.assertEquals(96,defRoi.left);
        org.junit.Assert.assertEquals(702,defRoi.top);
        org.junit.Assert.assertEquals(1728,defRoi.width());
        org.junit.Assert.assertEquals(324,defRoi.height());

        cropHd=android.graphics.Bitmap.createBitmap(fullHd,defRoi.left,defRoi.top,defRoi.width(),defRoi.height());
        com.google.mlkit.vision.text.Text res1=com.google.android.gms.tasks.Tasks.await(
            reader.process(com.google.mlkit.vision.common.InputImage.fromBitmap(cropHd,0)),
            30,java.util.concurrent.TimeUnit.SECONDS);
        java.util.ArrayList<OcrRegion.DetectedBlock> b1=new java.util.ArrayList<>();
        for(com.google.mlkit.vision.text.Text.TextBlock tb:res1.getTextBlocks()){
            android.graphics.Rect br=tb.getBoundingBox();
            b1.add(new OcrRegion.DetectedBlock(tb.getText(),
                br==null?0f:br.left/(float)cropHd.getWidth(),
                br==null?0f:br.top/(float)cropHd.getHeight(),
                br==null?1f:br.right/(float)cropHd.getWidth(),
                br==null?1f:br.bottom/(float)cropHd.getHeight()));
        }
        OcrRegion.FilteredDialogue dlg1=OcrRegion.extractDialogue(b1,false);
        org.junit.Assert.assertTrue("Expected speaker line, got: "+dlg1.text,dlg1.text.contains("Arthur")&&dlg1.text.contains("ridge"));
        org.junit.Assert.assertTrue("Expected 2nd line, got: "+dlg1.text,dlg1.text.contains("storm"));
        org.junit.Assert.assertFalse("Ammo HUD leaked: "+dlg1.text,dlg1.text.contains("30 / 120"));
        org.junit.Assert.assertFalse("HP HUD leaked: "+dlg1.text,dlg1.text.contains("HP 100"));

        // 2) Cinematic 21:9 letterbox inside 1920x1080 (140px black bars top & bottom)
        android.graphics.Canvas lc=new android.graphics.Canvas(letterbox);
        lc.drawColor(android.graphics.Color.BLACK);
        android.graphics.Paint scene=new android.graphics.Paint();
        scene.setColor(0xff38465a);
        lc.drawRect(0,140,1920,940,scene);
        p.setTextSize(56);
        lc.drawText("Follow the golden light ahead.",460,825,p);

        OcrRegion.Box lbBounds=OcrRegion.detectContentBounds(letterbox);
        org.junit.Assert.assertTrue("Expected letterbox top trim, got "+lbBounds.top,lbBounds.top>=0.11f&&lbBounds.top<=0.15f);
        org.junit.Assert.assertTrue("Expected letterbox bottom trim, got "+lbBounds.bottom,lbBounds.bottom>=0.85f&&lbBounds.bottom<=0.89f);
        android.graphics.Rect lbRoi=OcrRegion.Box.defaultBottom().toAndroidRect(1920,1080,lbBounds);
        org.junit.Assert.assertTrue("Mapped bottom stays above black bar: "+lbRoi.bottom,lbRoi.bottom<=940);
        cropLb=android.graphics.Bitmap.createBitmap(letterbox,lbRoi.left,lbRoi.top,lbRoi.width(),lbRoi.height());
        com.google.mlkit.vision.text.Text res2=com.google.android.gms.tasks.Tasks.await(
            reader.process(com.google.mlkit.vision.common.InputImage.fromBitmap(cropLb,0)),
            30,java.util.concurrent.TimeUnit.SECONDS);
        org.junit.Assert.assertTrue("Expected letterbox subtitle, got: "+res2.getText(),res2.getText().contains("golden"));

        // 3) Per-game saved ROI isolation & clean restore on real SharedPreferences
        android.content.Context ctx=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext();
        android.content.SharedPreferences prefs=SettingsPanel.prefs(ctx);
        android.graphics.RectF customElden=new android.graphics.RectF(0.10f,0.50f,0.90f,0.82f);
        OcrRegion.saveForGame(prefs,"elden-ring",customElden);
        OcrRegion.clearForGame(prefs,"gow-ragnarok");
        android.graphics.RectF loadedElden=OcrRegion.loadSavedForGame(prefs,"elden-ring");
        org.junit.Assert.assertNotNull(loadedElden);
        org.junit.Assert.assertEquals(0.50f,loadedElden.top,0.005f);
        org.junit.Assert.assertNull(OcrRegion.loadSavedForGame(prefs,"gow-ragnarok"));
        OcrRegion.clearForGame(prefs,"elden-ring");
        org.junit.Assert.assertNull(OcrRegion.loadSavedForGame(prefs,"elden-ring"));
    }finally{
        reader.close();
        fullHd.recycle();
        if(cropHd!=null)cropHd.recycle();
        letterbox.recycle();
        if(cropLb!=null)cropLb.recycle();
    }
 }

}


