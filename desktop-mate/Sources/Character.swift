import AppKit
import WebKit
import CoreGraphics

enum Pose: String, CaseIterable { case idle, walk, sit, jump, fall, drag, pat, poke, sleep, dance }
let moods = ["neutral","happy","relaxed","surprised","angry","sad"]
func colorFromHex(_ hex:String) -> NSColor {
    let safe=hex.trimmingCharacters(in:CharacterSet(charactersIn:"#"))
    guard safe.count==6,let v=UInt32(safe,radix:16) else {return .systemTeal}
    return NSColor(red:CGFloat((v>>16)&255)/255,green:CGFloat((v>>8)&255)/255,blue:CGFloat(v&255)/255,alpha:1)
}
final class PassThroughWebView: WKWebView {
    override func hitTest(_ point:NSPoint)->NSView? {nil}
}
final class PetPanel: NSPanel {
    override var canBecomeKey: Bool {false}
    override var canBecomeMain: Bool {false}
}
final class CharacterView: NSView, WKNavigationDelegate, WKScriptMessageHandler {
    var avatar: Avatar = .nova
    var onFailure: ((String) -> Void)?
    private var sprite: FoxSprite?
    private var loadingTimeout: DispatchWorkItem?
    private(set) var draws = 0
    private(set) var modelActive = false
    private var lastDrawTime = -10.0
    private var paused = false
    var pose:Pose = .idle {didSet{if pose != oldValue {epoch=Date();js("state",pose.rawValue)}}}
    var mood="neutral" {didSet{js("mood",mood)}}
    var hex="#58D9DB" {didSet{js("color",hex)}}
    var gaze=CGPoint.zero
    var epoch=Date()
    var onPress: ((NSEvent)->Void)?
    var onDrag: ((NSEvent)->Void)?
    var onRelease: ((NSEvent)->Void)?
    var onMenu: ((NSEvent)->Void)?
    var onStatus: ((String)->Void)?
    private var web:PassThroughWebView?
    private var rendererReady=false
    private var requestPending:URL?
    private var lastLook=Date.distantPast
    override var isOpaque:Bool {false}
    override func acceptsFirstMouse(for event:NSEvent?)->Bool {true}
    override func mouseDown(with event:NSEvent){onPress?(event)}
    override func mouseDragged(with event:NSEvent){onDrag?(event)}
    override func mouseUp(with event:NSEvent){onRelease?(event)}
    override func rightMouseDown(with event:NSEvent){onMenu?(event)}
    func hitCharacter(_ point:CGPoint)->Bool {
        // Native silhouette / conservative approximation for imported VRM.
        if avatar == .nova, let sprite { return sprite.contains(point) }
        if modelActive {return CGRect(x:bounds.midX-37,y:8,width:74,height:bounds.height-14).contains(point)}
        let body=CGRect(x:bounds.midX-53,y:8,width:106,height:113)
        let x=(point.x-body.midX)/(body.width/2), y=(point.y-body.midY)/(body.height/2)
        return x*x+y*y<1.13 || CGRect(x:bounds.midX-14,y:116,width:28,height:20).contains(point)
    }
    override func draw(_ dirtyRect:NSRect) {
        guard let surface = NSGraphicsContext.current?.cgContext else { return }
        surface.clear(dirtyRect)
        if modelActive { return }
        draws += 1
        let t=Date().timeIntervalSince(epoch)
        if avatar == .nova, let sprite {
            sprite.draw(in: surface, bounds: bounds, pose: pose, gaze: gaze, time: t, mood: mood)
            return
        }
        let walking=pose == .walk, seated=pose == .sit || pose == .sleep
        let bob=seated ? -8.0 : walking ? abs(sin(t*11))*6 : sin(t*2)*1.8
        let squash=pose == .poke ? 0.88 : pose == .pat ? 0.95 : 1.0
        guard let ctx=NSGraphicsContext.current?.cgContext else{return}
        ctx.saveGState()
        ctx.translateBy(x:bounds.midX,y:CGFloat(62+bob));ctx.scaleBy(x:1,y:squash)
        if pose == .dance {ctx.rotate(by:CGFloat(sin(t*7)*0.15))}
        let accent=colorFromHex(hex)
        func oval(_ r:CGRect,_ c:NSColor){c.setFill();NSBezierPath(ovalIn:r).fill()}
        func round(_ r:CGRect,_ radius:CGFloat,_ c:NSColor){c.setFill();NSBezierPath(roundedRect:r,xRadius:radius,yRadius:radius).fill()}
        let step=walking ? CGFloat(sin(t*11)*7) : 0
        oval(CGRect(x:-38,y:-54,width:76,height:8),.black.withAlphaComponent(0.18))
        round(CGRect(x:-33,y:-48+step,width:24,height:17),8,accent.blended(withFraction:0.4,of:.black) ?? accent)
        round(CGRect(x:9,y:-48-step,width:24,height:17),8,accent.blended(withFraction:0.4,of:.black) ?? accent)
        let arm=pose == .drag ? 14.0 : pose == .dance ? sin(t*7)*12 : 0
        oval(CGRect(x:-52,y:-18+arm,width:24,height:36),accent)
        oval(CGRect(x:28,y:-18-arm,width:24,height:36),accent)
        round(CGRect(x:-44,y:-40,width:88,height:93),30,NSColor(calibratedWhite:0.10,alpha:1))
        round(CGRect(x:-41,y:-37,width:82,height:87),28,accent)
        round(CGRect(x:-32,y:-2,width:64,height:36),16,NSColor(calibratedRed:0.05,green:0.13,blue:0.19,alpha:1))
        let blink=pose == .sleep || t.truncatingRemainder(dividingBy:4.4)>4.18
        let gx=max(-5,min(5,gaze.x*5)),gy=max(-3,min(3,gaze.y*3))
        let eyeHeight:CGFloat=blink ? 2: mood == "surprised" ? 13:9
        oval(CGRect(x:-20+gx,y:15+gy,width:10,height:eyeHeight),.white)
        oval(CGRect(x:10+gx,y:15+gy,width:10,height:eyeHeight),.white)
        let mouth=NSBezierPath()
        mouth.move(to:CGPoint(x:-8,y:6));mouth.curve(to:CGPoint(x:8,y:6),controlPoint1:CGPoint(x:-3,y:mood=="sad" ? 12:1),controlPoint2:CGPoint(x:3,y:mood=="sad" ? 12:1))
        NSColor.white.setStroke();mouth.lineWidth=2;mouth.stroke()
        round(CGRect(x:-4,y:50,width:8,height:14),3,.darkGray)
        oval(CGRect(x:-9,y:61,width:18,height:14),.systemYellow)
        oval(CGRect(x:-8,y:-25,width:16,height:16),.white.withAlphaComponent(0.7))
        ctx.restoreGState()
    }
    func render(gaze:CGPoint,visible:Bool) {
        self.gaze=gaze
        if modelActive {
            if Date().timeIntervalSince(lastLook)>0.10 {lastLook=Date();web?.evaluateJavaScript("window.Orbit?.look(\(Double(gaze.x)),\(Double(gaze.y)))",completionHandler:nil)}
        } else if visible {
            let fps: Double
            switch pose {
            case .sleep: fps = 2
            case .idle, .sit: fps = avatar == .lite ? 5 : 10
            default: fps = avatar == .lite ? 10 : 30
            }
            let now = ProcessInfo.processInfo.systemUptime
            if now - lastDrawTime >= 1.0 / fps - 0.002 {
                lastDrawTime = now
                needsDisplay = true
            }
        }
    }
    func pause(_ paused:Bool){self.paused = paused;web?.evaluateJavaScript("window.Orbit?.pause(\(paused ? "true":"false"))",completionHandler:nil)}
    private func js(_ method:String,_ value:String){
        guard rendererReady,let data=try? JSONEncoder().encode(value),let literal=String(data:data,encoding:.utf8) else{return}
        web?.evaluateJavaScript("window.Orbit?.\(method)(\(literal))",completionHandler:nil)
    }
    func select(_ choice: Avatar) {
        unload()
        avatar = choice
        if choice == .nova {
            sprite = FoxSprite()
            if sprite == nil { fail("Fox artwork unavailable.") }
        } else if let file = choice.url {
            importModel(file)
        }
        needsDisplay = true
    }
    func unload() {
        loadingTimeout?.cancel()
        loadingTimeout = nil
        requestPending = nil
        rendererReady = false
        modelActive = false
        sprite = nil
        // Dropping the entire view also stops the old animation loop and stale JS callbacks.
        if let old = web {
            web = nil
            old.navigationDelegate = nil
            old.configuration.userContentController.removeScriptMessageHandler(forName: "orbit")
            old.stopLoading()
            old.removeFromSuperview()
        }
        needsDisplay = true
    }
    private func fail(_ reason: String) {
        unload()
        avatar = .lite
        onFailure?(reason)
    }
    private func importModel(_ url: URL) {
        guard let page = Bundle.main.resourceURL?.appendingPathComponent("Web/index.html"),
              FileManager.default.fileExists(atPath: page.path) else {
            fail("VRM renderer unavailable in the native-only build.")
            return
        }
        requestPending = url
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        config.userContentController.add(self, name: "orbit")
        let w = PassThroughWebView(frame: bounds, configuration: config)
        w.autoresizingMask = [.width, .height]
        w.navigationDelegate = self
        w.setValue(false, forKey: "drawsBackground")
        w.isHidden = true
        addSubview(w)
        web = w
        let timeout = DispatchWorkItem { [weak self, weak w] in
            guard let self, let w, self.web === w, !self.modelActive else { return }
            self.fail("The 3D avatar took too long to load.")
        }
        loadingTimeout = timeout
        DispatchQueue.main.asyncAfter(deadline: .now() + 18, execute: timeout)
        w.loadFileURL(page, allowingReadAccessTo: page.deletingLastPathComponent())
    }
    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        let allowed = Bundle.main.resourceURL?.appendingPathComponent("Web/index.html").standardizedFileURL
        decisionHandler(navigationAction.request.url?.standardizedFileURL == allowed ? .allow : .cancel)
    }
    func webView(_ view: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        if web === view { fail(error.localizedDescription) }
    }
    func webView(_ view: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        if web === view { fail(error.localizedDescription) }
    }
    func webViewWebContentProcessDidTerminate(_ view: WKWebView) {
        if web === view { fail("The 3D renderer stopped.") }
    }
    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let w = web, w === message.webView, message.frameInfo.isMainFrame,
              let body = message.body as? [String:String], let type = body["type"] else { return }
        switch type {
        case "ready":
            rendererReady = true
            loadPending()
        case "loaded":
            loadingTimeout?.cancel()
            modelActive = true
            w.isHidden = false
            js("state", pose.rawValue)
            if avatar != .polybot { js("color", hex) }
            js("mood", mood)
            pause(paused)
            needsDisplay = true
            onStatus?(avatar.title + " loaded.")
        case "error": fail(body["value"] ?? "VRM rendering failed.")
        default: break
        }
    }
    private func loadPending() {
        guard let url = requestPending, let w = web else { return }
        requestPending = nil
        DispatchQueue.global(qos: .userInitiated).async { [weak self, weak w] in
            let result = Result<String, Error> {
                let size = try url.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
                guard (20...40_000_000).contains(size) else { throw OrbitError.message("Invalid VRM size.") }
                let data = try Data(contentsOf: url)
                try CharacterView.validateVRM(data)
                return data.base64EncodedString()
            }
            DispatchQueue.main.async {
                guard let self, let w, self.web === w else { return }
                switch result {
                case .success(let base64):
                    // Void result avoids asking WebKit to convert a JS Promise into Swift.
                    w.evaluateJavaScript("void window.Orbit.load('\(base64)')") { [weak self, weak w] _, error in
                        if let self, let w, self.web === w, let error { self.fail(error.localizedDescription) }
                    }
                case .failure(let error): self.fail(error.localizedDescription)
                }
            }
        }
    }
    nonisolated static func validateVRM(_ data:Data)throws{
        // Basic GLB validation and strict self-contained geometry/textures.
        func u32(_ start:Int)->Int{(0..<4).reduce(0){$0 | Int(data[start+$1])<<($1*8)}}
        guard data.count>=20,u32(0)==0x46546c67,u32(4)==2,u32(8)==data.count,u32(16)==0x4e4f534a else {throw OrbitError.message("Expected a VRM/GLB 2.0 binary.")}
        let n=u32(12)
        guard n>0,n<=data.count-20,let json=try JSONSerialization.jsonObject(with:data.subdata(in:20..<20+n)) as? [String:Any] else{throw OrbitError.message("Invalid GLB JSON.")}
        let e=json["extensions"] as? [String:Any] ?? [:]
        guard e["VRM"] != nil || e["VRMC_vrm"] != nil else {throw OrbitError.message("No VRM extension detected.")}
        for k in ["images","buffers"] {for entry in json[k] as? [[String:Any]] ?? [] {if let uri=entry["uri"] as? String,!uri.hasPrefix("data:"){throw OrbitError.message("External avatar resources are not supported.")}}}
    }
}
