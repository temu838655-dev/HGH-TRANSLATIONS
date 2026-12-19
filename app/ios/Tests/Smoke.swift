import XCTest

final class Smoke: XCTestCase {
    func testVideoAndOCR() {
        let app = XCUIApplication()
        app.launch()
        let play = app.buttons["Ghép và chơi PS4 / PS5"]
        XCTAssertTrue(play.waitForExistence(timeout:20))
        if !play.isHittable { app.swipeUp() }
        play.tap()
        let demo = app.buttons["Thử H.264 và Vietsub"]
        XCTAssertTrue(demo.waitForExistence(timeout:10))
        demo.tap()
        let caption = app.staticTexts["captions"]
        XCTAssertTrue(caption.waitForExistence(timeout:30))
        XCTAssertTrue(caption.label.contains("Nam"))
        app.buttons["Kết thúc"].tap()
    }
    func testLocalCatalog() {
        let app = XCUIApplication()
        app.launch()
        let play = app.buttons["Ghép và chơi PS4 / PS5"]
        XCTAssertTrue(play.waitForExistence(timeout:20))
        if !play.isHittable { app.swipeUp() }
        play.tap()
        let link = app.buttons["gameCatalog"]
        for _ in 0..<10 {
            if link.isHittable { break }
            app.swipeUp()
        }
        XCTAssertTrue(link.isHittable)
        link.tap()
        let search = app.searchFields.firstMatch
        if !search.waitForExistence(timeout:3) || !search.isHittable { app.swipeDown() }
        XCTAssertTrue(search.waitForExistence(timeout:5))
        search.tap()
        search.typeText("Astro Bot")
        search.typeText("\n")
        let title = app.descendants(matching:.any).matching(NSPredicate(format:"label == %@", "Astro Bot")).firstMatch
        for _ in 0..<4 {
            if title.isHittable { break }
            app.swipeUp()
        }
        XCTAssertTrue(title.exists)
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
