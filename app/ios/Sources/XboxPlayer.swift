import SwiftUI
import WebKit

// The local player and the official sign-in page never share a web view or data store.
struct XboxPlayer: UIViewRepresentable {
    let source: URL
    let login: XboxSignIn

    @MainActor final class Coordinator: NSObject, WKNavigationDelegate, WKScriptMessageHandler {
        let source: URL
        let home: XboxHome?
        init(_ source:URL, login:XboxSignIn) {
            self.source = source
            home = source.isFileURL ? XboxHome(login) : nil
        }
        private func trusted(_ url:URL?) -> Bool {
            guard let url else { return false }
            if source.isFileURL { return url == source }
            guard url.scheme == "https", url.user == nil, url.password == nil,
                  url.port == nil || url.port == 443, let host = url.host?.lowercased() else { return false }
            let domains = ["xbox.com","xboxlive.com","login.live.com","account.live.com",
                           "login.microsoftonline.com","account.microsoft.com","login.microsoft.com"]
            return domains.contains { host == $0 || host.hasSuffix("." + $0) }
        }
        func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            guard trusted(action.request.url), !action.shouldPerformDownload else { decisionHandler(.cancel); return }
            if action.targetFrame == nil {
                decisionHandler(.cancel)
                if home == nil { webView.load(action.request) }
                return
            }
            decisionHandler(.allow)
        }
        func webView(_ webView: WKWebView, decidePolicyFor response: WKNavigationResponse,
                     decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void) {
            decisionHandler(trusted(response.response.url) && response.canShowMIMEType ? .allow : .cancel)
        }
        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard let home, let view = message.webView, view.url == source, message.frameInfo.isMainFrame,
                  message.frameInfo.request.url == source, message.name == "hgh",
                  let input = message.body as? String, input.utf8.count < 512_000,
                  let object = try? JSONSerialization.jsonObject(with:Data(input.utf8)) as? XboxHome.Object,
                  let id = object["id"] as? Int, let op = object["op"] as? String,
                  let body = object["body"] as? XboxHome.Object else { return }
            Task { [weak view] in
                let (status,reply) = await home.call(op,body)
                guard let view, view.url == self.source else { return }
                view.callAsyncJavaScript("window.hghReply(id,status,reply)",
                    arguments:["id":id,"status":status,"reply":reply], in:nil, in:.page, completionHandler:nil)
            }
        }
        func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { home?.close() }
    }

    func makeCoordinator() -> Coordinator { Coordinator(source,login:login) }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        config.websiteDataStore = .nonPersistent()
        if source.isFileURL { config.userContentController.add(context.coordinator,name:"hgh") }
        let view = WKWebView(frame:.zero,configuration:config)
        view.navigationDelegate = context.coordinator
        if source.isFileURL { view.loadFileURL(source,allowingReadAccessTo:source) }
        else { view.load(URLRequest(url:source)) }
        return view
    }
    func updateUIView(_ view:WKWebView,context:Context) {}
    static func dismantleUIView(_ view:WKWebView,coordinator:Coordinator) {
        view.configuration.userContentController.removeScriptMessageHandler(forName:"hgh")
        view.stopLoading()
        view.navigationDelegate = nil
        coordinator.home?.close()
    }
}
