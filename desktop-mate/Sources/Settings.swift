import AppKit
import ServiceManagement

final class SettingsEditor:NSObject {
    weak var app:OrbitApp?
    let view=NSView()
    let provider=NSPopUpButton()
    let model=NSTextField()
    let endpoint=NSTextField()
    let apiKey=NSSecureTextField()
    let personality=NSTextView()
    let memory=NSButton(checkboxWithTitle:"Keep recent chat history in a local memory file",target:nil,action:nil)
    let voice=NSButton(checkboxWithTitle:"Enable text-to-speech",target:nil,action:nil)
    let auto=NSButton(checkboxWithTitle:"Walk and perch automatically",target:nil,action:nil)
    let spaces=NSButton(checkboxWithTitle:"Show on all Spaces",target:nil,action:nil)
    let fullscreen=NSButton(checkboxWithTitle:"Request fullscreen visibility (macOS may restrict this)",target:nil,action:nil)
    let bridge=NSButton(checkboxWithTitle:"Allow Milo commands on localhost (token required)",target:nil,action:nil)
    let login=NSButton(checkboxWithTitle:"Start at login",target:nil,action:nil)
    let color=NSColorWell()
    let feedback=NSTextField(wrappingLabelWithString:"")
    var previousProvider:Provider
    init(app:OrbitApp){
        self.app=app;previousProvider=app.settings.provider;super.init()
        let p=app.settings
        provider.addItems(withTitles:Provider.allCases.map{$0.rawValue});provider.selectItem(withTitle:p.provider.rawValue)
        provider.target=self;provider.action=#selector(providerChanged)
        model.stringValue=p.model;model.placeholderString="Provider model ID"
        endpoint.stringValue=p.endpoint;endpoint.placeholderString="HTTPS or localhost HTTP"
        apiKey.stringValue=Keys.get(p.provider.rawValue);apiKey.placeholderString="Optional for local / custom";apiKey.toolTip="Stored in macOS Keychain, not the settings file"
        personality.string=p.personality;personality.font = .systemFont(ofSize:13);personality.isRichText=false;personality.isAutomaticTextCompletionEnabled=false
        memory.state=p.memory ? .on:.off;voice.state=p.sound ? .on:.off;auto.state=p.autoWalk ? .on:.off;spaces.state=p.allSpaces ? .on:.off;fullscreen.state=p.fullscreen ? .on:.off;bridge.state=p.bridge ? .on:.off
        login.state=SMAppService.mainApp.status == .enabled ? .on:.off
        login.target=self;login.action=#selector(changeLogin)
        color.color=colorFromHex(p.color)
        let scroll=NSScrollView();scroll.documentView=personality;scroll.hasVerticalScroller=true;scroll.borderType = .bezelBorder
        scroll.translatesAutoresizingMaskIntoConstraints=false;scroll.heightAnchor.constraint(equalToConstant:88).isActive=true
        func label(_ t:String)->NSTextField{let l=NSTextField(labelWithString:t);l.font = .systemFont(ofSize:12,weight:.semibold);return l}
        let save=NSButton(title:"Save settings",target:self,action:#selector(save));save.bezelStyle = .rounded
        let clear=NSButton(title:"Clear memory",target:self,action:#selector(clearMemory));clear.bezelStyle = .rounded
        let keys=NSButton(title:"Delete provider key",target:self,action:#selector(clearKey));keys.bezelStyle = .rounded
        let buttons=NSStackView(views:[save,clear,keys]);buttons.orientation = .horizontal;buttons.spacing=8
        feedback.textColor = .secondaryLabelColor;feedback.font = .systemFont(ofSize:11)
        let privacy=NSTextField(wrappingLabelWithString:"Cloud providers receive chat text, your prompt and recent turns. No screenshots, window names, keystrokes or desktop contents are sent. Local memory is off by default.")
        privacy.textColor = .secondaryLabelColor;privacy.font = .systemFont(ofSize:11)
        let stack=NSStackView(views:[label("AI provider"),provider,label("Model"),model,label("Endpoint (Ollama or custom only)"),endpoint,label("API key"),apiKey,label("Personality / instructions"),scroll,memory,voice,auto,spaces,fullscreen,bridge,login,label("Avatar accent / tint"),color,privacy,buttons,feedback])
        stack.orientation = .vertical;stack.alignment = .leading;stack.spacing=6;stack.translatesAutoresizingMaskIntoConstraints=false
        let container=NSView()
        container.translatesAutoresizingMaskIntoConstraints=false;container.addSubview(stack)
        NSLayoutConstraint.activate([stack.leadingAnchor.constraint(equalTo:container.leadingAnchor,constant:16),stack.trailingAnchor.constraint(equalTo:container.trailingAnchor,constant:-16),stack.topAnchor.constraint(equalTo:container.topAnchor,constant:14),stack.bottomAnchor.constraint(equalTo:container.bottomAnchor,constant:-14)])
        for field in [provider as NSView,model,endpoint,apiKey,scroll,privacy,feedback] {field.widthAnchor.constraint(equalTo:stack.widthAnchor).isActive=true}
        let outer=NSScrollView();outer.hasVerticalScroller=true;outer.autohidesScrollers=true;outer.translatesAutoresizingMaskIntoConstraints=false;outer.documentView=container
        view.addSubview(outer);NSLayoutConstraint.activate([outer.leadingAnchor.constraint(equalTo:view.leadingAnchor),outer.trailingAnchor.constraint(equalTo:view.trailingAnchor),outer.topAnchor.constraint(equalTo:view.topAnchor),outer.bottomAnchor.constraint(equalTo:view.bottomAnchor),container.widthAnchor.constraint(equalTo:outer.contentView.widthAnchor)])
        updateEnabled()
    }
    var selected:Provider{Provider(rawValue:provider.titleOfSelectedItem ?? "") ?? .offline}
    func updateEnabled(){endpoint.isEnabled=selected == .ollama || selected == .custom;model.isEnabled=selected != .offline;apiKey.isEnabled=selected != .offline && selected != .ollama}
    @objc func providerChanged(){
        if previousProvider != selected {apiKey.stringValue=Keys.get(selected.rawValue);model.stringValue="";if selected == .ollama {endpoint.stringValue="http://127.0.0.1:11434/api/chat"}else if selected == .custom{endpoint.stringValue=""};previousProvider=selected}
        updateEnabled();feedback.stringValue="Changes take effect after Save."
    }
    @objc func save(){
        guard let app else{return}
        do{
            if selected != .offline && selected != .ollama {try Keys.set(selected.rawValue,apiKey.stringValue)}
            var p=app.settings;p.provider=selected;p.model=model.stringValue;p.endpoint=endpoint.stringValue;p.personality=String(personality.string.prefix(3000))
            p.memory=memory.state == .on;p.sound=voice.state == .on;p.autoWalk=auto.state == .on;p.allSpaces=spaces.state == .on;p.fullscreen=fullscreen.state == .on;p.bridge=bridge.state == .on
            if let c=color.color.usingColorSpace(.sRGB) {p.color=String(format:"#%02X%02X%02X",Int(c.redComponent*255),Int(c.greenComponent*255),Int(c.blueComponent*255))}
            app.apply(p);feedback.stringValue="Saved. Chat provider: "+selected.rawValue
        }catch{feedback.stringValue=error.localizedDescription}
    }
    @objc func changeLogin(){
        do{if login.state == .on{try SMAppService.mainApp.register()}else{try SMAppService.mainApp.unregister()};feedback.stringValue="Login item updated."}
        catch{login.state=SMAppService.mainApp.status == .enabled ? .on:.off;feedback.stringValue=error.localizedDescription}
    }
    @objc func clearMemory(){app?.history=[];try? FileManager.default.removeItem(at:Storage.dir.appendingPathComponent("memory.json"));feedback.stringValue="Local chat memory cleared."}
    @objc func clearKey(){do{try Keys.set(selected.rawValue,"");apiKey.stringValue="";feedback.stringValue="Provider key deleted."}catch{feedback.stringValue=error.localizedDescription}}
}
final class ChatEditor:NSObject {
    weak var app:OrbitApp?
    let view=NSView()
    let transcript=NSTextView()
    let input=NSTextField()
    let send=NSButton(title:"Send",target:nil,action:nil)
    init(app:OrbitApp){
        self.app=app;super.init()
        transcript.isEditable=false;transcript.isRichText=false;transcript.font = .systemFont(ofSize:13)
        transcript.string=app.history.map{"\($0.role == "user" ? "You":"Orbit"): \($0.content)"}.joined(separator:"\n\n")
        if transcript.string.isEmpty {transcript.string="Chat is offline by default. Configure a provider in Settings when you want to connect."}
        let scroll=NSScrollView();scroll.documentView=transcript;scroll.hasVerticalScroller=true;scroll.borderType = .bezelBorder
        input.placeholderString="Type a message…";input.target=self;input.action=#selector(submit)
        send.target=self;send.action=#selector(submit);send.keyEquivalent="\r"
        let row=NSStackView(views:[input,send]);row.orientation = .horizontal;row.spacing=8
        input.setContentHuggingPriority(.defaultLow,for:.horizontal)
        let stack=NSStackView(views:[scroll,row]);stack.orientation = .vertical;stack.alignment = .leading;stack.spacing=10;stack.translatesAutoresizingMaskIntoConstraints=false
        scroll.widthAnchor.constraint(equalTo:stack.widthAnchor).isActive=true;row.widthAnchor.constraint(equalTo:stack.widthAnchor).isActive=true
        view.addSubview(stack)
        NSLayoutConstraint.activate([stack.leadingAnchor.constraint(equalTo:view.leadingAnchor,constant:12),stack.trailingAnchor.constraint(equalTo:view.trailingAnchor,constant:-12),stack.topAnchor.constraint(equalTo:view.topAnchor,constant:12),stack.bottomAnchor.constraint(equalTo:view.bottomAnchor,constant:-12)])
    }
    @objc func submit(){let s=input.stringValue.trimmingCharacters(in:.whitespacesAndNewlines);guard !s.isEmpty,s.count<=4000,app?.chatBusy==false else{return};input.stringValue="";app?.chat(s)}
    func append(_ line:String){transcript.string+="\n\n"+line;transcript.scrollToEndOfDocument(nil)}
    func setBusy(_ busy:Bool){send.isEnabled = !busy;input.isEnabled = !busy;send.title=busy ? "Working…":"Send"}
}
