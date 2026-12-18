import AppKit
import AVFoundation
import ApplicationServices
import ServiceManagement
import UniformTypeIdentifiers
import CryptoKit

private let sampling = CommandLine.arguments.contains("--orbit-benchmark")
final class OrbitApp:NSObject,NSApplicationDelegate {
    let bench = sampling
    var benchmark: DesktopBenchmark? = sampling ? DesktopBenchmark() : nil
    var thermal = ThermalPolicy()
    var cpu = CPUWindow()
    var processMeter = ProcessMeter()
    var statsWindow: NSWindow?
    var statsLabel: NSTextField?
    var metricsTimer: Timer?
    var shortcutTimer: Timer?
    var currentRate = 0
    let switchShortcut = CharacterShortcut()
    var lastSwitch = -10.0
    var holdShortcut = HoldShortcut()
    var holdEnabled = sampling || !UserDefaults.standard.bool(forKey: "holdOff")
    var interacting = false
    let width:CGFloat=150,height:CGFloat=170
    let pet=PetPanel(contentRect:NSRect(x:0,y:0,width:150,height:170),styleMask:[.borderless,.nonactivatingPanel],backing:.buffered,defer:false)
    let bubble=PetPanel(contentRect:NSRect(x:0,y:0,width:280,height:80),styleMask:[.borderless,.nonactivatingPanel],backing:.buffered,defer:false)
    let character=CharacterView(frame:NSRect(x:0,y:0,width:150,height:170))
    let bubbleText=NSTextField(wrappingLabelWithString:"")
    var statusItem:NSStatusItem!
    var settings=sampling ? Preferences() : Storage.load(Preferences.self,"settings.json",fallback:Preferences())
    var history:[Message]=[]
    var archive: [String:[Message]] = [:]
    func profile(_ p: Preferences) -> String {
        let endpoint = [.ollama, .custom].contains(p.provider) ? p.endpoint : ""
        let digest = SHA256.hash(data: Data((p.provider.rawValue + "|" + endpoint).utf8))
        return digest.map { String(format: "%02x", $0) }.joined()
    }
    var reminders=sampling ? [] : Storage.load([Reminder].self,"reminders.json",fallback:[])
    var bridge=Bridge()
    let speech=AVSpeechSynthesizer()
    var tick:Timer?
    var bubbleUntil=Date.distantPast
    var nextDecision=Date().addingTimeInterval(3)
    var nextLookup=Date.distantPast
    var edge: CGRect?
    var lookupBusy=false, hidden=false, dragging=false, chatBusy=false
    var pressAt:CGPoint?, dragOffset=CGPoint.zero, lastTap=Date.distantPast
    var target:CGPoint?, movementStart=Date(), origin=CGPoint.zero
    var motionEnds=Date.distantPast, duration:Double=0.6, activeScreen: NSScreen?
    var settingsWindow:NSWindow?
    var settingsEditor:SettingsEditor?
    var chatGeneration = UUID()
    var chatWindow:NSWindow?
    var chatEditor:ChatEditor?
    var frontPID:pid_t?
    let edgeQueue=DispatchQueue(label:"orbit.window-geometry")
    func applicationDidFinishLaunching(_ notification:Notification) {
        NSApp.setActivationPolicy(.accessory)
        if bench { settings.autoWalk = false; settings.provider = .offline }
        if settings.memory {
            archive = Storage.load([String:[Message]].self, "memory.json", fallback: [:])
            // Import the MVP transcript under the currently selected provider only.
            if archive.isEmpty {
                archive[profile(settings)] = Storage.load([Message].self, "memory.json", fallback: [])
            }
            history = archive[profile(settings)] ?? []
        }
        configure(pet);configure(bubble)
        pet.contentView=character
        bubble.ignoresMouseEvents=true
        let b=NSView(frame:bubble.contentView?.bounds ?? NSRect(x:0,y:0,width:280,height:80))
        b.autoresizingMask=[.width,.height];b.wantsLayer=true;b.layer?.backgroundColor=NSColor(calibratedRed:0.06,green:0.1,blue:0.15,alpha:0.94).cgColor
        b.layer?.cornerRadius=15;b.layer?.borderWidth=1;b.layer?.borderColor=NSColor.white.withAlphaComponent(0.15).cgColor
        bubbleText.textColor = .white;bubbleText.font = .systemFont(ofSize:13,weight:.medium);bubbleText.maximumNumberOfLines=0
        bubbleText.translatesAutoresizingMaskIntoConstraints=false;b.addSubview(bubbleText)
        NSLayoutConstraint.activate([bubbleText.leadingAnchor.constraint(equalTo:b.leadingAnchor,constant:14),bubbleText.trailingAnchor.constraint(equalTo:b.trailingAnchor,constant:-14),bubbleText.topAnchor.constraint(equalTo:b.topAnchor,constant:11),bubbleText.bottomAnchor.constraint(lessThanOrEqualTo:b.bottomAnchor,constant:-11)])
        bubble.contentView=b
        character.hex=settings.color
        character.onPress={ [weak self] ev in self?.press(ev) }
        character.onDrag={ [weak self] ev in self?.drag(ev) }
        character.onRelease={ [weak self] ev in self?.release(ev) }
        character.onMenu={ [weak self] event in self?.showPetMenu(event) }
        character.onFailure = { [weak self] reason in
            guard let self else { return }
            self.chatEditor?.avatar = self.character.avatar
            if self.bench { print("Avatar failure — " + reason) }
            else {
                UserDefaults.standard.set(Avatar.lite.rawValue, forKey: "avatar")
                self.say(String(reason.prefix(150)) + " Switched to Orbit Lite.", voice: false)
            }
            self.adjustRate()
        }
        character.onStatus={ [weak self] msg in self?.say(msg,voice:false) }
        bridge.handle={ [weak self] cmd in self?.handle(cmd) ?? false }
        bridge.status={ [weak self] msg in self?.say(msg,voice:false) }
        statusItem=NSStatusBar.system.statusItem(withLength:NSStatusItem.variableLength)
        statusItem.button?.image=NSImage(systemSymbolName:"sparkle",accessibilityDescription:"Orbit")
        statusItem.button?.toolTip="Orbit desktop companion"
        installEditingCommands()
        enableShortcuts()
        updateMenu()
        let screen=NSScreen.main ?? NSScreen.screens.first
        if let screen {pet.setFrameOrigin(clamp(CGPoint(x:screen.visibleFrame.maxX-width-26,y:screen.visibleFrame.minY+16),screen:screen))}
        pet.orderFrontRegardless()
        if settings.bridge {bridge.start()}
        if !bench {
            let saved = UserDefaults.standard.string(forKey: "avatar").flatMap(Avatar.init(rawValue:))
            let initial = saved ?? (Avatar.custom.available ? Avatar.custom : .nova)
            let hot = ProcessInfo.processInfo.thermalState
            let forceLite = hot == .serious || hot == .critical
            chooseAvatar(forceLite ? .lite : (initial.available ? initial : .nova), announce: false)
        }
        startMonitoring()
        NotificationCenter.default.addObserver(self,selector:#selector(screenChanged),name:NSApplication.didChangeScreenParametersNotification,object:nil)
        NSWorkspace.shared.notificationCenter.addObserver(self,selector:#selector(spaceChanged),name:NSWorkspace.activeSpaceDidChangeNotification,object:nil)
        if !bench {
            let notice = UserDefaults.standard.string(forKey: "guardMessage")
            UserDefaults.standard.removeObject(forKey: "guardMessage")
            let welcome = holdEnabled && !NSWorkspace.shared.isVoiceOverEnabled ?
                "Right-click for controls. Hold ⌃⌥ to chat." : "Right-click for controls and chat."
            say(notice ?? welcome, voice: false)
        }
    }
    func applicationWillTerminate(_ notification:Notification){tick?.invalidate();metricsTimer?.invalidate();shortcutTimer?.invalidate();switchShortcut.remove();character.unload();bridge.stop();speech.stopSpeaking(at:.immediate)}
    func configure(_ panel:PetPanel){
        panel.isOpaque=false;panel.backgroundColor = .clear;panel.hasShadow=false;panel.level = .floating
        panel.hidesOnDeactivate=false;panel.isMovable=false
        applySpaces(panel)
    }
    func applySpaces(_ panel:PetPanel){
        var behaviour:NSWindow.CollectionBehavior=[.stationary,.ignoresCycle]
        if settings.allSpaces {behaviour.insert(.canJoinAllSpaces)}
        if settings.fullscreen {behaviour.insert(.fullScreenAuxiliary)}
        panel.collectionBehavior=behaviour
    }
    func screen(for point:CGPoint)->NSScreen? {NSScreen.screens.first{$0.frame.contains(point)} ?? NSScreen.screens.min{distance(point,center($0.frame))<distance(point,center($1.frame))}}
    func center(_ r:CGRect)->CGPoint{CGPoint(x:r.midX,y:r.midY)}
    func distance(_ a:CGPoint,_ b:CGPoint)->CGFloat{hypot(a.x-b.x,a.y-b.y)}
    func clamp(_ point:CGPoint,screen:NSScreen)->CGPoint {
        let r=screen.visibleFrame
        return CGPoint(x:max(r.minX,min(r.maxX-width,point.x)),y:max(r.minY,min(r.maxY-height,point.y)))
    }
    func clamp(_ point:CGPoint)->CGPoint{guard let s=screen(for:CGPoint(x:point.x+width/2,y:point.y+height/2)) else{return point};return clamp(point,screen:s)}
    @objc func screenChanged(){target=nil;edge=nil;pet.setFrameOrigin(clamp(pet.frame.origin));positionBubble()}
    @objc func spaceChanged(){edge=nil;nextLookup=Date.distantPast}
    func refreshEdge(now:Date) {
        guard now>=nextLookup,!lookupBusy else{return}
        nextLookup=now.addingTimeInterval(1.1)
        guard AXIsProcessTrusted(),let app=NSWorkspace.shared.frontmostApplication,app.processIdentifier != getpid(),let primary=NSScreen.screens.first else{edge=nil;return}
        let pid=app.processIdentifier,top=primary.frame.maxY
        lookupBusy=true;frontPID=pid
        edgeQueue.async { [weak self] in
            let geometry=WindowEdges.focusedRect(pid:pid)
            DispatchQueue.main.async {
                guard let self else{return};self.lookupBusy=false
                guard self.frontPID==pid,NSWorkspace.shared.frontmostApplication?.processIdentifier==pid else{return}
                self.edge=geometry.map{CGRect(x:$0.minX,y:top-$0.maxY,width:$0.width,height:$0.height)}
            }
        }
    }
    func step(){
        if interacting { return }
        let now=Date(),mouse=NSEvent.mouseLocation
        if !hidden {
            if bench { pet.ignoresMouseEvents = true }
            else if dragging || pressAt != nil {pet.ignoresMouseEvents=false}
            else {
                let local=CGPoint(x:mouse.x-pet.frame.minX,y:mouse.y-pet.frame.minY)
                let ignore = !character.bounds.contains(local) || !character.hitCharacter(local)
                if ignore != pet.ignoresMouseEvents { pet.ignoresMouseEvents = ignore }
            }
            let g=CGPoint(x:max(-1,min(1,(mouse.x-pet.frame.midX)/150)),y:max(-1,min(1,(mouse.y-pet.frame.midY)/150)))
            character.render(gaze:g,visible:true)
            if settings.autoWalk && !thermal.restricted { refreshEdge(now:now) }
            if !dragging,let destination=target {
                let p=min(1,max(0,now.timeIntervalSince(movementStart)/duration))
                let ease=p*p*(3-2*p)
                var pos=CGPoint(x:origin.x+(destination.x-origin.x)*ease,y:origin.y+(destination.y-origin.y)*ease)
                if character.pose == .jump {pos.y+=sin(p * .pi)*30}
                pet.setFrameOrigin(pos)
                if p>=1 {target=nil;character.pose = .sit;motionEnds=now.addingTimeInterval(2)}
            } else if !dragging,now>=motionEnds {
                if [.pat,.poke,.dance,.fall,.sleep,.sit].contains(character.pose) {character.pose = .idle}
                if settings.autoWalk,!thermal.restricted,now>=nextDecision {wander();nextDecision=now.addingTimeInterval(Double.random(in:7...14))}
            }
            if now < bubbleUntil {positionBubble()} else if bubble.isVisible {bubble.orderOut(nil)}
        }
        let due=reminders.filter{$0.time<=now}
        if !due.isEmpty {
            reminders.removeAll{$0.time<=now};persistReminders()
            say(due.map{"Reminder: "+$0.text}.joined(separator:"\n"),seconds:18)
            if hidden {toggleHide()}
        }
    }
    func wander(){
        let here=pet.frame.origin
        if let edge,let s=screen(for:center(edge)),edge.width>60 {
            let x=max(edge.minX,min(edge.maxX-width,here.x+CGFloat.random(in:-140...140)))
            let desired=CGPoint(x:x,y:edge.maxY-14)
            let clamped=clamp(desired,screen:s)
            if abs(clamped.y-desired.y)<4 {move(clamped,jump:abs(here.y-clamped.y)>24);return}
        }
        guard let s=screen(for:center(pet.frame)) else{return}
        move(clamp(CGPoint(x:here.x+CGFloat.random(in:-100...100),y:s.visibleFrame.minY+12),screen:s),jump:abs(here.y-s.visibleFrame.minY)>30)
    }
    func move(_ p:CGPoint,jump:Bool){
        let p=clamp(p)
        origin=pet.frame.origin;target=p;movementStart=Date()
        duration=max(0.35,min(1.8,Double(distance(origin,p)/160)));character.pose=jump ? .jump:.walk
        if p.y < origin.y-45 {character.pose = .fall}
    }
    func press(_ event:NSEvent){
        target=nil;pressAt=NSEvent.mouseLocation;dragOffset=CGPoint(x:NSEvent.mouseLocation.x-pet.frame.minX,y:NSEvent.mouseLocation.y-pet.frame.minY)
    }
    func drag(_ event:NSEvent){
        guard let p=pressAt,distance(p,NSEvent.mouseLocation)>5 || dragging else{return}
        dragging=true;character.pose = .drag;let m=NSEvent.mouseLocation
        pet.setFrameOrigin(clamp(CGPoint(x:m.x-dragOffset.x,y:m.y-dragOffset.y)))
    }
    func release(_ event:NSEvent){
        if dragging {dragging=false;character.pose = .fall;motionEnds=Date().addingTimeInterval(0.4);nextDecision=Date().addingTimeInterval(3)}
        else {let isDouble=event.clickCount>1 || Date().timeIntervalSince(lastTap)<0.28;emote(isDouble ? .poke:.pat);lastTap=Date()}
        pressAt=nil
    }
    func emote(_ pose:Pose){target=nil;character.pose=pose;motionEnds=Date().addingTimeInterval(pose == .sleep ? 20:pose == .dance ? 7:pose == .sit ? 8:1.5);nextDecision=motionEnds.addingTimeInterval(2)}
    func positionBubble(){
        guard !hidden,let s=screen(for:center(pet.frame)) else{return}
        let size=bubble.frame.size,r=s.visibleFrame
        let x=max(r.minX,min(r.maxX-size.width,pet.frame.midX-size.width/2))
        let y=pet.frame.maxY+3+size.height<r.maxY ? pet.frame.maxY+3:max(r.minY,pet.frame.minY-size.height-3)
        bubble.setFrameOrigin(CGPoint(x:x,y:y))
    }
    func say(_ text:String,seconds:Double=8,voice:Bool=true){
        let visibleText=String(text.prefix(600));bubbleText.stringValue=visibleText
        let font=bubbleText.font ?? .systemFont(ofSize:13)
        let rect=(visibleText as NSString).boundingRect(with:CGSize(width:252,height:500),options:[.usesLineFragmentOrigin,.usesFontLeading],attributes:[.font:font])
        bubble.setContentSize(CGSize(width:280,height:max(48,min(190,ceil(rect.height)+24))))
        bubbleUntil=Date().addingTimeInterval(seconds)
        if !hidden {positionBubble();bubble.orderFrontRegardless()}
        if settings.sound && voice {speech.stopSpeaking(at:.immediate);speech.speak(AVSpeechUtterance(string:String(text.prefix(1000))))}
    }
    func saveSettings(){guard !bench else {return};do{try Storage.save(settings,"settings.json")}catch{say("Settings could not be saved.",voice:false)}}
    func persistReminders(){do{try Storage.save(reminders,"reminders.json")}catch{say("Reminder changes could not be saved.",voice:false)}}
    func addReminder(_ text:String,time:Date)->Bool{
        let t=text.trimmingCharacters(in:.whitespacesAndNewlines)
        guard !t.isEmpty,t.count<=500,time.timeIntervalSinceNow>0,time.timeIntervalSinceNow<31536000,reminders.count<100 else{return false}
        reminders.append(Reminder(id:UUID(),text:t,time:time));persistReminders();say("Reminder scheduled.",voice:false);return true
    }
    func handle(_ cmd:BridgeCommand)->Bool{
        switch cmd.action {
        case "speak":guard let t=cmd.text,!t.isEmpty,t.count<=1000 else{return false};say(t,seconds:12);return true
        case "emote":guard let n=cmd.name,let p=Pose(rawValue:n),p != .drag else{return false};emote(p);return true
        case "moveTo":guard let x=cmd.x,let y=cmd.y,x.isFinite,y.isFinite,abs(x)<100000,abs(y)<100000 else{return false};move(CGPoint(x:x,y:y),jump:true);return true
        case "remind":guard let text=cmd.text,let time=cmd.time,time.isFinite else{return false};return addReminder(text,time:Date(timeIntervalSince1970:time))
        case "setMood":guard let mood=cmd.mood,moods.contains(mood) else{return false};character.mood=mood;return true
        default:return false
        }
    }
    @objc func toggleHide(){hidden.toggle();adjustRate();character.pause(hidden);if hidden{pet.orderOut(nil);bubble.orderOut(nil)}else{pet.orderFrontRegardless();if Date()<bubbleUntil {positionBubble();bubble.orderFrontRegardless()}};updateMenu()}
    @objc func toggleSound(){settings.sound.toggle();settingsEditor?.voice.state = settings.sound ? .on : .off;if !settings.sound{speech.stopSpeaking(at:.immediate)};saveSettings();updateMenu()}
    @objc func dance(){emote(.dance)}
    @objc func sleep(){emote(.sleep)}
    @objc func quit(){NSApp.terminate(nil)}
    @objc func permission(){
        let alert=NSAlert();alert.messageText="Window-edge tracking";alert.informativeText="Orbit reads only the focused window position and size. Without Accessibility permission, Orbit stays at the desktop floor. You can revoke permission at any time in System Settings."
        alert.addButton(withTitle:"Request permission");alert.addButton(withTitle:"Not now")
        NSApp.activate(ignoringOtherApps:true);if alert.runModal() == .alertFirstButtonReturn {if WindowEdges.requestPermission(){say("Window tracking enabled.",voice:false)}else{say("Enable Orbit in Privacy & Security → Accessibility.",voice:false)}}
    }
    @objc func copyToken(){
        guard settings.bridge,!bridge.token.isEmpty else{say("Enable the Milo bridge in Settings first.",voice:false);return}
        NSPasteboard.general.clearContents();NSPasteboard.general.setString(bridge.token,forType:.string);say("Bridge token copied. Keep it private.",voice:false)
    }
    @objc func importVRM(){
        let p=NSOpenPanel();p.allowedContentTypes=[UTType(filenameExtension:"vrm") ?? .data];p.allowsMultipleSelection=false;p.canChooseDirectories=false
        NSApp.activate(ignoringOtherApps:true)
        guard p.runModal() == .OK,let url=p.url else{return}
        do {
            let size=(try url.resourceValues(forKeys:[.fileSizeKey])).fileSize ?? 0
            guard size>0,size<=40_000_000 else{throw OrbitError.message("Choose a VRM under 40 MB.")}
            let data=try Data(contentsOf:url);try CharacterView.validateVRM(data)
            let stored=Storage.dir.appendingPathComponent("avatar.vrm");try data.write(to:stored,options:.atomic)
            chooseAvatar(.custom)
        }catch{say("Import failed: "+error.localizedDescription,voice:false)}
    }
    @objc func reminderPrompt(){
        NSApp.activate(ignoringOtherApps:true)
        let a=NSAlert();a.messageText="New reminder";a.informativeText="Enter a reminder and delay in minutes."
        let text=NSTextField(string:"");text.placeholderString="Reminder"
        let mins=NSTextField(string:"10");mins.placeholderString="Minutes"
        let stack=NSStackView(views:[text,mins]);stack.orientation = .vertical;stack.alignment = .leading;stack.spacing=8;stack.frame=CGRect(x:0,y:0,width:280,height:55);text.widthAnchor.constraint(equalToConstant:280).isActive=true;mins.widthAnchor.constraint(equalToConstant:280).isActive=true
        a.accessoryView=stack;a.addButton(withTitle:"Schedule");a.addButton(withTitle:"Cancel")
        guard a.runModal() == .alertFirstButtonReturn else{return}
        guard let m=Double(mins.stringValue),m.isFinite,m>0,m<=525600,addReminder(text.stringValue,time:Date().addingTimeInterval(m*60)) else {say("Enter a reminder and a positive delay.",voice:false);return}
    }
    @objc func manageReminders(){
        NSApp.activate(ignoringOtherApps:true)
        let a=NSAlert();a.messageText="Upcoming reminders"
        let sorted=reminders.sorted{$0.time<$1.time}
        if sorted.isEmpty{a.informativeText="No upcoming reminders.";a.runModal();return}
        let popup=NSPopUpButton(frame:NSRect(x:0,y:0,width:320,height:28))
        for r in sorted {popup.addItem(withTitle:String(r.text.prefix(30))+" • "+DateFormatter.localizedString(from:r.time,dateStyle:.short,timeStyle:.short))}
        a.accessoryView=popup;a.addButton(withTitle:"Close");a.addButton(withTitle:"Delete selected")
        if a.runModal() == .alertSecondButtonReturn,sorted.indices.contains(popup.indexOfSelectedItem){let id=sorted[popup.indexOfSelectedItem].id;reminders.removeAll{$0.id==id};persistReminders()}
    }
    @objc func openSettings(){
        if let w=settingsWindow {w.makeKeyAndOrderFront(nil);NSApp.activate(ignoringOtherApps:true);return}
        let editor=SettingsEditor(app:self);settingsEditor=editor
        let w=NSWindow(contentRect:NSRect(x:0,y:0,width:490,height:690),styleMask:[.titled,.closable,.miniaturizable],backing:.buffered,defer:false)
        w.title="Orbit Settings";w.isReleasedWhenClosed=false;w.contentView=editor.view;w.center();settingsWindow=w
        w.makeKeyAndOrderFront(nil);NSApp.activate(ignoringOtherApps:true)
    }
    @objc func openChat(){
        if let w=chatWindow { presentChat(w);return }
        let editor=ChatEditor(app:self);chatEditor=editor
        let w=NSWindow(contentRect:NSRect(x:0,y:0,width:440,height:485),styleMask:[.titled,.closable,.miniaturizable,.resizable],backing:.buffered,defer:false)
        w.minSize=NSSize(width:380,height:364);w.title="Orbit Chat";w.isReleasedWhenClosed=false;w.contentView=editor.view;w.center();chatWindow=w
        w.collectionBehavior = [.moveToActiveSpace, .fullScreenAuxiliary]
        presentChat(w)
    }
    func presentChat(_ w: NSWindow) {
        if w.isMiniaturized { w.deminiaturize(nil) }
        if !w.isVisible, let screen = screen(for: NSEvent.mouseLocation) {
            let r = screen.visibleFrame
            let location = NSEvent.mouseLocation
            let left = min(r.maxX - w.frame.width, max(r.minX, location.x - w.frame.width / 2))
            let bottom = min(r.maxY - w.frame.height, max(r.minY, location.y - w.frame.height / 2))
            w.setFrameOrigin(NSPoint(x: left, y: bottom))
        }
        NSApp.activate()
        w.makeKeyAndOrderFront(nil)
        chatEditor?.focus = UUID()
    }
    func chat(_ input:String){
        guard !bench else { return }
        let text=input.trimmingCharacters(in:.whitespacesAndNewlines)
        guard !chatBusy,!text.isEmpty,text.count<=4000 else{return}
        chatBusy=true;chatEditor?.append("user", text);chatEditor?.setBusy(true)
        let prefs=settings, past=history, generation=chatGeneration
        Task { @MainActor in
            defer {chatBusy=false;chatEditor?.setBusy(false)}
            do {
                let reply=try await ChatClient.answer(text,settings:prefs,history:past)
                guard generation == chatGeneration else { return }
                if prefs.provider != .offline {
                    history.append(Message(role:"user",content:text));history.append(Message(role:"assistant",content:reply));history=Array(history.suffix(24))
                    if settings.memory {
                        archive[profile(settings)] = history
                        do { try Storage.save(archive, "memory.json") }
                        catch { chatEditor?.append("error", "Reply received, but local memory could not be saved.") }
                    }
                }
                chatEditor?.append("assistant", reply);say(reply,seconds:15)
            }catch{guard generation == chatGeneration else {return};chatEditor?.append("error", error.localizedDescription);say("Chat request failed.",voice:false)}
        }
    }
    func apply(_ preferences:Preferences){
        let changed = profile(settings) != profile(preferences)
        let oldBridge=settings.bridge;settings=preferences
        chatEditor?.provider = preferences.provider
        if !settings.memory {
            archive = [:]
            try? FileManager.default.removeItem(at:Storage.dir.appendingPathComponent("memory.json"))
        }
        if changed {
            chatGeneration = UUID()
            history = archive[profile(settings)] ?? []
            chatEditor?.clear()
            for turn in history { chatEditor?.append(turn.role, turn.content) }
        }
        if !settings.sound {speech.stopSpeaking(at:.immediate)}
        if oldBridge != settings.bridge {if settings.bridge{bridge.start()}else{bridge.stop()}}
        if character.avatar != .polybot {character.hex=settings.color};applySpaces(pet);applySpaces(bubble);saveSettings();updateMenu()
    }
}
let application=NSApplication.shared
let delegate=OrbitApp()
application.delegate=delegate
application.run()
