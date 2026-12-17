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
    private var modelActive=false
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
        if modelActive {return CGRect(x:bounds.midX-37,y:8,width:74,height:bounds.height-14).contains(point)}
        let body=CGRect(x:bounds.midX-53,y:8,width:106,height:113)
        let x=(point.x-body.midX)/(body.width/2), y=(point.y-body.midY)/(body.height/2)
        return x*x+y*y<1.13 || CGRect(x:bounds.midX-14,y:116,width:28,height:20).contains(point)
    }
    override func draw(_ dirtyRect:NSRect) {
        if modelActive{return}
        let t=Date().timeIntervalSince(epoch)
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
        } else if visible {needsDisplay=true}
    }
    func pause(_ paused:Bool){web?.evaluateJavaScript("window.Orbit?.pause(\(paused ? "true":"false"))",completionHandler:nil)}
    private func js(_ method:String,_ value:String){
        guard rendererReady,let data=try? JSONEncoder().encode(value),let literal=String(data:data,encoding:.utf8) else{return}
        web?.evaluateJavaScript("window.Orbit?.\(method)(\(literal))",completionHandler:nil)
    }
    func resetModel(){
        requestPending=nil;modelActive=false;web?.isHidden=true
        web?.evaluateJavaScript("window.Orbit?.clear()",completionHandler:nil);needsDisplay=true
    }
    func importModel(_ url:URL) {
        guard let page=Bundle.main.resourceURL?.appendingPathComponent("Web/index.html"),FileManager.default.fileExists(atPath:page.path) else {onStatus?("VRM renderer not installed. Rebuild without --native-only.");return}
        requestPending=url
        if rendererReady {loadPending();return}
        if web != nil {return}
        let config=WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        config.userContentController.add(self,name:"orbit")
        let w=PassThroughWebView(frame:bounds,configuration:config)
        w.autoresizingMask=[.width,.height];w.navigationDelegate=self
        w.setValue(false,forKey:"drawsBackground")
        w.isHidden=true;addSubview(w);web=w
        w.loadFileURL(page,allowingReadAccessTo:page.deletingLastPathComponent())
    }
    func webView(_ webView:WKWebView,decidePolicyFor navigationAction:WKNavigationAction,decisionHandler:@escaping (WKNavigationActionPolicy)->Void) {
        let allowed=Bundle.main.resourceURL?.appendingPathComponent("Web/index.html").standardizedFileURL
        decisionHandler(navigationAction.request.url?.standardizedFileURL == allowed ? .allow:.cancel)
    }
    func webView(_ webView:WKWebView,didFail navigation:WKNavigation!,withError error:Error){onStatus?("Renderer error: "+error.localizedDescription);resetModel()}
    func webViewWebContentProcessDidTerminate(_ webView:WKWebView){onStatus?("VRM renderer stopped; using built-in avatar.");resetModel();web?.configuration.userContentController.removeScriptMessageHandler(forName:"orbit");web?.removeFromSuperview();web=nil;rendererReady=false}
    func userContentController(_ userContentController:WKUserContentController,didReceive message:WKScriptMessage){
        guard let body=message.body as? [String:String],let type=body["type"] else{return}
        switch type {
        case "ready":rendererReady=true;loadPending()
        case "loaded": modelActive=true;web?.isHidden=false;js("state",pose.rawValue);js("color",hex);js("mood",mood);needsDisplay=true;onStatus?("VRM avatar loaded.")
        case "error":resetModel();onStatus?("VRM: "+(body["value"] ?? "rendering failed"))
        default:break
        }
    }
    private func loadPending(){
        guard let url=requestPending else{return};requestPending=nil
        do {
            let size=(try url.resourceValues(forKeys:[.fileSizeKey])).fileSize ?? 0
            guard size>=20,size<=40_000_000 else {throw OrbitError.message("VRM file must be under 40 MB.")}
            let bytes=try Data(contentsOf:url)
            try Self.validateVRM(bytes)
            let base64=bytes.base64EncodedString()
            web?.evaluateJavaScript("window.Orbit.load('\(base64)')"){[weak self] _,error in if let error {self?.onStatus?("VRM: "+error.localizedDescription);self?.resetModel()}}
        }catch{onStatus?("VRM: "+error.localizedDescription)}
    }
    static func validateVRM(_ data:Data)throws{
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
