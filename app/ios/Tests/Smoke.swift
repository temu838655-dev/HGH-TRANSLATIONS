import XCTest

final class Smoke: XCTestCase {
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
