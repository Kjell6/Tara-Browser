import WebKit
import XCTest

@testable import ZenCompanion

/// A player's fullscreen button makes WebKit move the whole web view into a
/// window of its own. The browser updates meanwhile, and must leave it there.
@MainActor
final class PageHostFullscreenTests: XCTestCase {
    func testNativeVideoFullscreenRouting() async throws {
        let webView = WKWebView(frame: .zero)
        let result = try await webView.evaluateJavaScript("""
        (() => {
          const calls = [];
          Element.prototype.requestFullscreen = function(option) { calls.push(this.tagName + option); };
          HTMLVideoElement.prototype.webkitEnterFullscreen = function() {
            if (this.id === 'blocked') throw new Error();
            calls.push(this.id);
            this.dispatchEvent(new Event('webkitbeginfullscreen'));
          };
          HTMLVideoElement.prototype.webkitExitFullscreen = function() {
            this.dispatchEvent(new Event('webkitendfullscreen'));
          };
          \(NativeVideoFullscreen.script)
          const box = document.createElement('div');
          const video = document.createElement('video');
          video.id = 'movie';
          Object.defineProperties(video, {
            webkitSupportsFullscreen: {value: true}, videoWidth: {value: 640},
            getBoundingClientRect: {value: () => ({width: 640, height: 360})}
          });
          document.documentElement.append(box);
          const originalExit = document.exitFullscreen;
          document.addEventListener('fullscreenchange', () => {
            calls.push(document.fullscreenElement?.tagName ?? 'off');
          });
          box.requestFullscreen(1);
          box.append(video);
          calls.push(box.requestFullscreen() instanceof Promise);
          calls.push(document.exitFullscreen() instanceof Promise);
          calls.push(document.exitFullscreen === originalExit);
          video.requestFullscreen();
          video.dispatchEvent(new Event('webkitendfullscreen'));
          video.style.visibility = 'hidden';
          box.requestFullscreen(4);
          video.style.visibility = 'visible';
          box.style.opacity = '0';
          box.requestFullscreen(5);
          box.style.opacity = '1';
          video.id = 'blocked';
          box.requestFullscreen(2);
          video.id = 'movie';
          box.append(document.createElement('video'));
          box.requestFullscreen(3);
          return calls.join(',');
        })()
        """)
        XCTAssertEqual(result as? String, "DIV1,movie,DIV,true,off,true,true,movie,VIDEO,off,DIV4,DIV5,DIV2,DIV3")
    }

    func testNativeFullscreenHandlesLateBeginAndRetainedExit() async throws {
        let webView = WKWebView(frame: .zero)
        let result = try await webView.callAsyncJavaScript("""
        Element.prototype.requestFullscreen = function(option) {};
        HTMLVideoElement.prototype.webkitEnterFullscreen = function() {
          if (this.id === 'late') {
            setTimeout(() => {
              Object.defineProperty(this, 'webkitDisplayingFullscreen', {value: true, configurable: true});
              this.dispatchEvent(new Event('webkitbeginfullscreen'));
            }, 3200);
            return;
          }
          if (this.id === 'cancel') {
            setTimeout(() => this.dispatchEvent(new Event('webkitendfullscreen')), 10);
            return;
          }
          this.dispatchEvent(new Event('webkitbeginfullscreen'));
        };
        HTMLVideoElement.prototype.webkitExitFullscreen = function() {
          this.dispatchEvent(new Event('webkitendfullscreen'));
        };
        \(NativeVideoFullscreen.script)
        const originalExit = document.exitFullscreen;
        const events = [];
        document.addEventListener('fullscreenchange', () => {
          events.push(document.fullscreenElement?.id ?? 'off');
        });
        function makeVideo(id) {
          const video = document.createElement('video');
          video.id = id;
          Object.defineProperties(video, {
            webkitSupportsFullscreen: {value: true}, videoWidth: {value: 640},
            getBoundingClientRect: {value: () => ({width: 640, height: 360})}
          });
          document.documentElement.append(video);
          return video;
        }

        const late = makeVideo('late');
        const entry = late.requestFullscreen();
        let rejected = false;
        entry.catch(() => { rejected = true; });
        await new Promise(resolve => setTimeout(resolve, 3100));
        if (rejected) throw new Error('The entry was rejected while later presenting');
        await entry;
        if (document.fullscreenElement !== late) throw new Error('Late entry lost fullscreen state');
        const retainedExit = document.exitFullscreen;
        await retainedExit();
        if (document.fullscreenElement !== null) throw new Error('Exit did not clear fullscreen state');

        const second = makeVideo('second');
        await second.requestFullscreen();
        if (document.fullscreenElement !== second) throw new Error('Second entry lost fullscreen state');
        const retained = retainedExit();
        if (!(retained instanceof Promise)) throw new Error('Retained exit did not return a promise');
        await retained;
        if (document.fullscreenElement !== null) throw new Error('Retained exit did not close the new session');

        const cancel = makeVideo('cancel');
        let cancelled = false;
        try { await cancel.requestFullscreen(); }
        catch (error) { cancelled = true; }
        if (!cancelled) throw new Error('A cancelled entry resolved');
        if (document.exitFullscreen !== originalExit) throw new Error('Document exit was not restored');
        return events.join(',');
        """, arguments: [:], in: nil, contentWorld: .page)
        XCTAssertEqual(result as? String, "late,off,second,off")
    }

    private var window: UIWindow?

    override func tearDown() async throws {
        window?.isHidden = true
        window = nil
    }

    func testUpdatesLeaveAFullscreenPageToWebKitAndTakeItBackAfterwards() async throws {
        let (host, webView) = try await fullscreenPage()
        let fullscreenParent = webView.superview
        let fullscreenFrame = webView.frame
        XCTAssertFalse(fullscreenParent === host)

        // The browser underneath updates, as it does when the phone turns.
        host.show(current: webView, previous: nil, next: nil, slidingColor: nil, topOverflow: 59)
        host.frame.size = CGSize(width: 390, height: 500)
        host.layoutIfNeeded()
        webView.setBottomClearance(80)

        XCTAssertTrue(webView.superview === fullscreenParent)
        XCTAssertEqual(webView.frame, fullscreenFrame)
        XCTAssertEqual(webView.scrollView.contentInset.bottom, 0)

        try await leaveFullscreen(webView)
        try await wait("the page returns to its host") { webView.superview === host }

        XCTAssertTrue(webView.superview === host)
        XCTAssertEqual(webView.frame.width, 390)
        XCTAssertEqual(webView.scrollView.contentInset.bottom, 80)
    }

    /// The host moved on to another page while the video filled the screen.
    func testAPageNoHostShowsAnyMoreDoesNotComeBack() async throws {
        let (host, webView) = try await fullscreenPage()
        let other = MiniBrowserWebView(frame: .zero, configuration: WKWebViewConfiguration())
        host.show(current: other, previous: nil, next: nil, slidingColor: nil, topOverflow: 0)

        try await leaveFullscreen(webView)
        // A page that must not come back: give WebKit's teardown a turn to
        // prove it stays out of the host.
        try await Task.sleep(for: .milliseconds(200))

        XCTAssertFalse(webView.superview === host)
        XCTAssertTrue(other.superview === host)
    }

    func testThePageHearsOfItsOwnWidthAgainAfterwards() async throws {
        let (host, webView) = try await fullscreenPage()
        var widths: [CGFloat] = []
        host.pageWidthDidChange = { widths.append($0) }

        try await leaveFullscreen(webView)
        try await wait("the page's width report") { !widths.isEmpty }

        XCTAssertEqual(widths, [402])
    }

    /// A private tab that locks closes its media, and must not leave WebKit's
    /// fullscreen window over the lock's cover.
    func testClosingAllMediaEndsFullscreen() async throws {
        let (host, webView) = try await fullscreenPage()

        webView.closeAllMediaPresentations(completionHandler: nil)

        try await wait("fullscreen ends") { webView.fullscreenState == .notInFullscreen }
        try await wait("the page returns to its host") { webView.superview === host }
        XCTAssertTrue(webView.superview === host)
    }

    private func fullscreenPage() async throws -> (PageHostView, MiniBrowserWebView) {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let window = UIWindow(windowScene: scene)
        window.rootViewController = UIViewController()
        window.makeKeyAndVisible()
        self.window = window
        let host = PageHostView(frame: CGRect(x: 0, y: 59, width: 402, height: 700))
        window.rootViewController?.view.addSubview(host)

        let configuration = WKWebViewConfiguration()
        configuration.preferences.isElementFullscreenEnabled = true
        let webView = MiniBrowserWebView(frame: .zero, configuration: configuration)
        host.show(current: webView, previous: nil, next: nil, slidingColor: nil, topOverflow: 0)
        webView.loadHTMLString(
            "<body><div id='player' style='background:green;height:200px'>Player</div></body>",
            baseURL: URL(string: "https://example.com/")
        )
        try await wait("the page loads") { !webView.isLoading && webView.url != nil }
        _ = try? await webView.evaluateJavaScript("document.getElementById('player').requestFullscreen(); true")
        try await wait("fullscreen starts") { webView.fullscreenState == .inFullscreen }
        return (host, webView)
    }

    private func leaveFullscreen(_ webView: WKWebView) async throws {
        _ = try? await webView.evaluateJavaScript("document.exitFullscreen(); true")
        try await wait("fullscreen ends") { webView.fullscreenState == .notInFullscreen }
    }

    private func wait(_ what: String, until done: () -> Bool) async throws {
        // Up to a minute: WebKit's processes start slowly on a busy Mac.
        for _ in 0..<600 where !done() { try await Task.sleep(for: .milliseconds(100)) }
        guard done() else {
            XCTFail("Timed out before \(what)")
            throw CancellationError()
        }
    }
}
