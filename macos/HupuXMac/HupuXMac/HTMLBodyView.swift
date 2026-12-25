//
//  HTMLBodyView.swift
//  HupuXMac
//
//  帖子正文 HTML 渲染：WKWebView（NSViewRepresentable 版，对应 iOS 的
//  UIViewRepresentable 实现），随内容自适应高度；点链接用默认浏览器打开，
//  点图片回调 onImageTap 在 App 内大图查看（未设置时浏览器打开原图）。
//

import SwiftUI
import WebKit

struct HTMLBodyView: NSViewRepresentable {
    @Environment(\.fontScale) private var fontScale
    let html: String
    @Binding var height: CGFloat
    var onImageTap: ((URL) -> Void)? = nil

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeNSView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.userContentController.add(context.coordinator, name: "bodySize")
        config.userContentController.add(context.coordinator, name: "imageTap")
        config.userContentController.addUserScript(
            WKUserScript(source: Self.sizeScript,
                         injectionTime: .atDocumentEnd,
                         forMainFrameOnly: true)
        )
        let webView = PassThroughWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        webView.setValue(false, forKey: "drawsBackground")
        return webView
    }

    static func dismantleNSView(_ nsView: WKWebView, coordinator: Coordinator) {
        // 移除脚本消息 handler：userContentController 强引用 handler，
        // 不移除会让 Coordinator 与 WebView 互相持有泄漏
        nsView.configuration.userContentController
            .removeScriptMessageHandler(forName: "bodySize")
        nsView.configuration.userContentController
            .removeScriptMessageHandler(forName: "imageTap")
        nsView.navigationDelegate = nil
        nsView.stopLoading()
    }

    func updateNSView(_ webView: WKWebView, context: Context) {
        context.coordinator.parent = self
        let key = "\(fontScale)|" + html
        if context.coordinator.loadedHTML != key {
            context.coordinator.loadedHTML = key
            webView.loadHTMLString(Self.page(html, fontScale: fontScale),
                                   baseURL: URL(string: "https://m.hupu.com/"))
        }
    }

    static func page(_ html: String, fontScale: CGFloat = 1) -> String {
        """
        <!DOCTYPE html><html><head>
        <meta charset="utf-8">
        <style>
        body{background:transparent;color:#1A1C2E;font-size:\(Int(16 * fontScale))px;line-height:1.65;
             font-family:-apple-system,"PingFang SC","Helvetica Neue",sans-serif;
             margin:0;padding:0;word-break:break-word}
        @media(prefers-color-scheme:dark){body{color:#EBEBF0}}
        p{margin:5px 0}a{color:#EA0E20;text-decoration:none}
        img{max-width:min(100%,560px);height:auto;display:block;margin:8px auto;
            border-radius:8px;cursor:zoom-in}
        img.emoji{height:22px;width:auto;display:inline-block;vertical-align:-4px;
                  margin:0 2px;border-radius:0;cursor:default}
        video{max-width:min(100%,560px);width:100%;height:auto;border-radius:8px;
              margin:8px auto;display:block}
        table{max-width:100%}
        </style></head><body>\(html)</body></html>
        """
    }

    /// 内容高度变化（图片加载完等）时通知 Swift 侧调整 frame。
    private static let sizeScript = """
    (function() {
      function report() {
        window.webkit.messageHandlers.bodySize.postMessage(
          Math.ceil(document.documentElement.scrollHeight));
      }
      new ResizeObserver(report).observe(document.body);
      document.querySelectorAll('img').forEach(function(img) {
        function classify() {
          // 虎扑表情是小图：原图宽高都不大时内联小尺寸，不占整行
          if (img.naturalWidth > 0 && img.naturalWidth <= 160 &&
              img.naturalHeight <= 160) {
            img.classList.add('emoji');
          }
          report();
        }
        if (img.complete) { classify(); }
        img.addEventListener('load', classify);
        img.addEventListener('click', function() {
          window.webkit.messageHandlers.imageTap.postMessage(
            img.getAttribute('data-gif') || img.src);
        });
      });
      report();
    })();
    """

    @MainActor
    final class Coordinator: NSObject, WKNavigationDelegate, WKScriptMessageHandler {
        var parent: HTMLBodyView
        var loadedHTML: String?

        init(_ parent: HTMLBodyView) { self.parent = parent }

        func userContentController(_ userContentController: WKUserContentController,
                                   didReceive message: WKScriptMessage) {
            if message.name == "imageTap",
               let src = message.body as? String,
               let url = URL(string: src) {
                if let onImageTap = parent.onImageTap {
                    onImageTap(url)
                } else {
                    NSWorkspace.shared.open(url)
                }
                return
            }
            guard message.name == "bodySize",
                  let value = message.body as? NSNumber else { return }
            let newHeight = CGFloat(value.doubleValue)
            if abs(parent.height - newHeight) > 1 {
                parent.height = newHeight
            }
        }

        func webView(_ webView: WKWebView,
                     decidePolicyFor navigationAction: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            // 正文内链接 / 图片点击走系统浏览器，不在正文 WebView 里跳转。
            if navigationAction.navigationType == .linkActivated,
               let url = navigationAction.request.url {
                NSWorkspace.shared.open(url)
                decisionHandler(.cancel)
                return
            }
            if navigationAction.targetFrame == nil,
               let url = navigationAction.request.url {
                NSWorkspace.shared.open(url)
                decisionHandler(.cancel)
                return
            }
            decisionHandler(.allow)
        }
    }
}

/// 正文 WebView 不自己滚动：滚轮透传给外层 SwiftUI ScrollView，
/// 否则鼠标停在正文（尤其图片）上时页面滑不动。
final class PassThroughWebView: WKWebView {
    override func scrollWheel(with event: NSEvent) {
        nextResponder?.scrollWheel(with: event)
    }
}

/// 评论内容是 HTML 片段：拆成纯文本 + 图片列表渲染（对应 iOS 的 HTMLText）。
enum HTMLText {
    struct Parsed {
        var text: String
        var images: [String]
        var links: [String] = []
    }

    static func parse(_ html: String) -> Parsed {
        var images: [String] = []
        if let regex = try? NSRegularExpression(
            pattern: #"<img[^>]+(?:data-gif|src)=["']([^"']+)["']"#,
            options: .caseInsensitive) {
            let range = NSRange(html.startIndex..., in: html)
            for match in regex.matches(in: html, range: range) {
                if let r = Range(match.range(at: 1), in: html) {
                    images.append(String(html[r]))
                }
            }
        }
        var text = html
        text = text.replacingOccurrences(of: "<br>", with: "\n", options: .caseInsensitive)
        text = text.replacingOccurrences(of: "<br/>", with: "\n", options: .caseInsensitive)
        text = text.replacingOccurrences(of: "</p>", with: "\n", options: .caseInsensitive)
        if let regex = try? NSRegularExpression(pattern: "<[^>]+>") {
            text = regex.stringByReplacingMatches(
                in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "")
        }
        let entities = ["&nbsp;": " ", "&amp;": "&", "&lt;": "<", "&gt;": ">",
                        "&quot;": "\"", "&#39;": "'", "&apos;": "'"]
        for (entity, value) in entities {
            text = text.replacingOccurrences(of: entity, with: value)
        }
        text = text.trimmingCharacters(in: .whitespacesAndNewlines)
        return Parsed(text: text, images: images, links: extractLinks(html))
    }

    /// 正文外链（去重、限 5 条，排除图片直链与虎扑站内帖子链由调用方决定）。
    static func extractLinks(_ html: String) -> [String] {
        var links: [String] = []
        var seen = Set<String>()
        guard let regex = try? NSRegularExpression(
            pattern: #"<a[^>]+href=["'](https?://[^"']+)["']"#,
            options: .caseInsensitive) else { return links }
        let range = NSRange(html.startIndex..., in: html)
        for match in regex.matches(in: html, range: range) {
            guard let r = Range(match.range(at: 1), in: html) else { continue }
            let url = String(html[r]).replacingOccurrences(of: "&amp;", with: "&")
            let lower = url.lowercased()
            if lower.hasSuffix(".jpg") || lower.hasSuffix(".png")
                || lower.hasSuffix(".gif") || lower.hasSuffix(".webp") { continue }
            if seen.insert(url).inserted { links.append(url) }
            if links.count >= 5 { break }
        }
        return links
    }
}
