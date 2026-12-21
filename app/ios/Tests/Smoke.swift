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
    func testPersonalGeminiSettings() {
        let app = XCUIApplication()
        app.launch()
        let settings = app.buttons["Cách dịch"]
        XCTAssertTrue(settings.waitForExistence(timeout:20))
        if !settings.isHittable { app.swipeUp() }
        settings.tap()
        let gemini = app.buttons["Google Gemini"]
        XCTAssertTrue(gemini.waitForExistence(timeout:8))
        gemini.tap()
        let key = app.secureTextFields["geminiKey"]
        if !key.exists { app.swipeUp() }
        XCTAssertTrue(key.waitForExistence(timeout:5))
        XCTAssertFalse(app.buttons["Lưu khóa"].isEnabled)
        app.swipeDown()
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

    func testXboxSetup() {
        let app = XCUIApplication()
        app.launch()
        let xbox = app.buttons["Xbox One / Series X|S"]
        XCTAssertTrue(xbox.waitForExistence(timeout: 20))
        if !xbox.isHittable { app.swipeUp() }
        xbox.tap()
        XCTAssertTrue(app.buttons["xboxDeviceCode"].waitForExistence(timeout:10))
        let official = app.buttons["xboxOfficial"]
        if !official.isHittable { app.swipeUp() }
        XCTAssertTrue(official.waitForExistence(timeout: 10))
        XCTAssertTrue(official.isEnabled)
        app.buttons["Đóng"].tap()
        XCTAssertTrue(xbox.waitForExistence(timeout: 10))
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
        app.buttons["Kết thúc"].tap()
        expectLayout(app, portrait: true)
    }
    func testLocalCatalog() {
        let app = XCUIApplication()
        app.launch()
        let play = app.buttons["Ghép và chơi PS4 / PS5"]
        XCTAssertTrue(play.waitForExistence(timeout:20))
        if !play.isHittable { app.swipeUp() }
        play.tap()
        let legacy = app.buttons["legacyPlaySettings"]
        XCTAssertTrue(legacy.waitForExistence(timeout:10))
        legacy.tap()
        let link = app.buttons["gameCatalog"]
        for _ in 0..<10 {
            if link.isHittable { break }
            app.swipeUp()
        }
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
    func testVietnamese() {
        let app = XCUIApplication()
        app.launch()
        let open = app.buttons["Dịch phụ đề từ ảnh hoặc văn bản"]
        XCTAssertTrue(open.waitForExistence(timeout: 20))
        if !open.isHittable { app.swipeUp() }
        open.tap()
        let picker = app.buttons["sourceLanguage"]
        XCTAssertTrue(picker.waitForExistence(timeout: 10))
        picker.tap()
        app.buttons["Việt"].tap()
        let field = app.textFields["sourceText"]
        XCTAssertTrue(field.waitForExistence(timeout: 10))
        field.tap()
        field.typeText("Xin chao\n")
        app.buttons["Dịch sang tiếng Việt"].tap()
        XCTAssertTrue(app.staticTexts["Phụ đề tiếng Việt"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["Xin chao"].exists)
    }
}
