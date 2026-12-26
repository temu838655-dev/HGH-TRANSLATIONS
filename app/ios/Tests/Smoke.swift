import XCTest

final class Smoke: XCTestCase {
    private func expectLayout(_ app: XCUIApplication, portrait: Bool) {
        let matches = NSPredicate { _,_ in
            let frame = app.windows.firstMatch.frame
            return portrait ? frame.height > frame.width : frame.width > frame.height
        }
        let ready = XCTNSPredicateExpectation(predicate: matches, object: app)
        XCTAssertEqual(XCTWaiter.wait(for: [ready], timeout: 12), .completed)
    }
    func testWebTranslationControls() throws {
        let app = XCUIApplication()
        app.launch()
        let web = app.buttons["Dịch video trên web"]
        XCTAssertTrue(web.waitForExistence(timeout:20))
        if !web.isHittable { app.swipeUp() }
        web.tap()
        XCTAssertTrue(app.textFields["Địa chỉ video HTTPS"].waitForExistence(timeout:10))
        try capture("web.png")
        app.buttons["Mở"].tap()
        XCTAssertTrue(app.staticTexts["Hãy nhập địa chỉ HTTPS."].waitForExistence(timeout:6))
    }

    func testVoiceSources() {
        let app = XCUIApplication()
        app.launch()
        let voice = app.buttons["Giọng đọc"]
        XCTAssertTrue(voice.waitForExistence(timeout:20))
        if !voice.isHittable { app.swipeUp() }
        voice.tap()
        let basic = app.buttons["Giọng cơ bản"]
        XCTAssertTrue(basic.waitForExistence(timeout:8))
        basic.tap()
        let refresh = app.buttons["Làm mới danh sách giọng"]
        XCTAssertTrue(refresh.waitForExistence(timeout:5))
        refresh.tap()
        app.buttons["Giọng AI"].tap()
        XCTAssertTrue(app.buttons["Giọng AI"].isSelected)
        XCTAssertFalse(refresh.exists)
        basic.tap()
        XCTAssertTrue(refresh.waitForExistence(timeout:5))
    }

    func testTVGuide() {
        let app = XCUIApplication()
        app.launch()
        let tv = app.buttons["Phụ đề trên TV"]
        XCTAssertTrue(tv.waitForExistence(timeout:20))
        tv.tap()
        let next = app.buttons["Tiếp tục"]
        XCTAssertTrue(next.waitForExistence(timeout:8))
        if !next.isHittable { app.swipeUp() }
        next.tap()
        let pair = app.buttons["Tiếp tục ghép TV"]
        if !pair.waitForExistence(timeout:4) { app.swipeUp() }
        XCTAssertTrue(pair.waitForExistence(timeout:5))
    }

    func testPersonalGeminiSettings() throws {
        let app = XCUIApplication()
        app.launch()
        let settings = app.buttons["Cách dịch"]
        XCTAssertTrue(settings.waitForExistence(timeout:20))
        if !settings.isHittable { app.swipeUp() }
        settings.tap()
        let gemini = app.buttons["Google Gemini"]
        XCTAssertTrue(gemini.waitForExistence(timeout:8))
        try capture("engine.png")
        gemini.tap()
        let key = app.secureTextFields["geminiKey"]
        for _ in 0..<3 where !key.exists { app.swipeUp() }
        XCTAssertTrue(key.waitForExistence(timeout:5))
        let save = app.buttons["Lưu khóa"]
        if !save.exists { app.swipeUp() }
        XCTAssertTrue(save.waitForExistence(timeout:5))
        XCTAssertFalse(save.isEnabled)
        for _ in 0..<3 where !app.buttons["Dịch máy"].isHittable { app.swipeDown() }
        app.buttons["Dịch máy"].tap()
    }

    func testHomeSettings() {
        let app = XCUIApplication()
        app.launch()
        XCTAssertTrue(app.staticTexts["HGH Translator"].waitForExistence(timeout:20))
        app.buttons["Thuyết minh"].tap()
        XCTAssertTrue(app.buttons["Thuyết minh"].isSelected)
        app.buttons["Dịch"].tap()
        XCTAssertTrue(app.buttons["Dịch"].isSelected)
        app.buttons["Cài đặt"].tap()
        let done = app.buttons["Xong"]
        XCTAssertTrue(done.waitForExistence(timeout:8))
        done.tap()
        XCTAssertTrue(app.buttons["Ghép và chơi PS4 / PS5"].waitForExistence(timeout:8))
    }

    func testVideoAndOCR() {
        let app = XCUIApplication()
        app.launch()
        expectLayout(app, portrait: true)
        let play = app.buttons["Ghép và chơi PS4 / PS5"]
        XCTAssertTrue(play.waitForExistence(timeout:20))
        if !play.isHittable { app.swipeUp() }
        play.tap()
        let legacy = app.buttons["legacyPlaySettings"]
        XCTAssertTrue(legacy.waitForExistence(timeout:10))
        legacy.tap()
        let demo = app.buttons["Thử H.264 và Vietsub"]
        XCTAssertTrue(demo.waitForExistence(timeout:10))
        demo.tap()
        let caption = app.staticTexts["captions"]
        XCTAssertTrue(caption.waitForExistence(timeout:30))
        XCTAssertTrue(caption.label.contains("Nam"))
        expectLayout(app, portrait: true)
        let regions = app.buttons["Phụ đề và vùng quét"]
        for action in ["Hủy","Xong"] {
            XCTAssertTrue(regions.waitForExistence(timeout:5))
            regions.tap()
            let edit = app.buttons["Chỉnh vùng quét"]
            XCTAssertTrue(edit.waitForExistence(timeout:5))
            edit.tap()
            let finish = app.buttons[action]
            XCTAssertTrue(finish.waitForExistence(timeout:5))
            finish.tap()
        }
        XCTAssertTrue(caption.waitForExistence(timeout:30))
        app.buttons["rotateGameplay"].tap()
        expectLayout(app, portrait: false)
        // The landscape controls auto-hide five seconds after rotation.
        // Exercise the same reopen path a player uses instead of tapping a stale button.
        let bubble = app.descendants(matching:.any).matching(
            NSPredicate(format:"label == %@", "Mở thanh công cụ")).firstMatch
        guard bubble.waitForExistence(timeout:20) else {
            XCTFail("Không tìm thấy nút mở lại thanh công cụ")
            return
        }
        bubble.tap()
        let finish = app.buttons["Kết thúc"]
        guard finish.waitForExistence(timeout:5), finish.isHittable else {
            XCTFail("Không bấm được Kết thúc sau khi mở lại thanh công cụ")
            return
        }
        finish.tap()
        XCTAssertTrue(demo.waitForExistence(timeout:20), "Chưa trở về màn hình chơi sau khi kết thúc")
        expectLayout(app, portrait: true)
    }
    func testLocalCatalog() {
        let app = XCUIApplication()
        app.launch()
        let link = app.buttons["Kho game"]
        XCTAssertTrue(link.waitForExistence(timeout:20))
        if !link.isHittable { app.swipeUp() }
        XCTAssertTrue(link.isHittable)
        link.tap()
        let search = app.textFields["gameSearch"]
        XCTAssertTrue(search.waitForExistence(timeout:10))
        search.tap()
        search.typeText("Astro Bot\n")
        let title = app.staticTexts["firstGameMatch"]
        for _ in 0..<3 {
            if title.exists { break }
            app.swipeUp()
        }
        XCTAssertTrue(title.waitForExistence(timeout:5))
        XCTAssertEqual(title.label,"Kết quả đầu tiên · Astro Bot")
    }
    func testGameCastAndCover() throws {
        let app = XCUIApplication()
        app.launch()
        let library = app.buttons["Kho game"]
        XCTAssertTrue(library.waitForExistence(timeout:20))
        if !library.isHittable { app.swipeUp() }
        library.tap()
        let search = app.textFields["gameSearch"]
        XCTAssertTrue(search.waitForExistence(timeout:10))
        XCTAssertTrue(app.buttons["PS4"].exists)
        XCTAssertTrue(app.buttons["PS5"].exists)
        XCTAssertFalse(app.buttons["Xbox One"].exists)
        XCTAssertFalse(app.buttons["Xbox Series"].exists)
        let rows = app.buttons.matching(NSPredicate(format:"identifier BEGINSWITH %@", "catalogRow."))
        XCTAssertTrue(rows.firstMatch.waitForExistence(timeout:8))
        let filter = app.buttons["castFilter"]
        XCTAssertTrue(filter.isHittable)
        XCTAssertGreaterThan(filter.frame.width,filter.frame.height)
        try capture("library.png")
        search.tap()
        search.typeText("GTA 6\n")
        let game = app.buttons.matching(NSPredicate(format:"label == %@", "Grand Theft Auto VI")).firstMatch
        XCTAssertTrue(game.waitForExistence(timeout:10))
        if !game.isHittable { app.swipeUp() }
        game.tap()
        let all = app.descendants(matching:.any)
        for prefix in ["cast.Jason", "cast.Lucia"] {
            let actor = all.matching(NSPredicate(format:"identifier BEGINSWITH %@",prefix)).firstMatch
            XCTAssertTrue(actor.waitForExistence(timeout:8),prefix)
        }
        XCTAssertTrue(all.matching(identifier:"gameCover").firstMatch.waitForExistence(timeout:8))
        try capture("catalog.png")
        let jason = all.matching(NSPredicate(format:"identifier BEGINSWITH %@", "cast.Jason")).firstMatch
        jason.tap()
        XCTAssertTrue(app.buttons["Nghe thử giọng trên thiết bị"].waitForExistence(timeout:8))
    }

    private func capture(_ filename:String) throws {
        let shot = XCUIScreen.main.screenshot()
        let copy = XCTAttachment(screenshot:shot)
        copy.name = filename
        copy.lifetime = .keepAlways
        add(copy)
        let folder = try FileManager.default.url(for:.documentDirectory, in:.userDomainMask,
                                                 appropriateFor:nil,create:true)
        try shot.pngRepresentation.write(to:folder.appendingPathComponent(filename))
    }
    func testSettingsWithoutStandaloneTranslation() throws {
        let app = XCUIApplication()
        app.launch()
        XCTAssertTrue(app.buttons["Cài đặt"].waitForExistence(timeout:20))
        XCTAssertFalse(app.buttons["Nhận diện/OCR"].exists)
        app.buttons["Cài đặt"].tap()
        XCTAssertTrue(app.buttons["Xong"].waitForExistence(timeout:10))
        try capture("settings.png")
        XCTAssertFalse(app.buttons["Dịch văn bản"].exists)
        app.swipeUp()
        XCTAssertFalse(app.buttons["Dịch văn bản"].exists)
        XCTAssertFalse(app.buttons["Chọn ảnh phụ đề"].exists)
    }
}
