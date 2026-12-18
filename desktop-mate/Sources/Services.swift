import Foundation
import Security
import Network
import ApplicationServices
import AppKit
#if canImport(FoundationModels)
import FoundationModels
#endif

enum OrbitError: LocalizedError {
    case message(String)
    var errorDescription: String? { if case .message(let s) = self { return s }; return nil }
}
enum Storage {
    static let dir: URL = {
        let root = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        let d = root.appendingPathComponent("Orbit", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700])
        return d
    }()
    static func load<T: Decodable>(_ type: T.Type, _ name: String, fallback: T) -> T {
        guard let data = try? Data(contentsOf: dir.appendingPathComponent(name)), let result = try? JSONDecoder().decode(type, from: data) else { return fallback }
        return result
    }
    static func save<T: Encodable>(_ value: T, _ name: String) throws {
        let url = dir.appendingPathComponent(name)
        let data = try JSONEncoder().encode(value)
        try data.write(to: url, options: .atomic)
        try FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: url.path)
    }
}
enum Keys {
    static func query(_ account: String) -> [String: Any] {
        [kSecClass as String:kSecClassGenericPassword, kSecAttrService as String:"com.orbit.desktopmate", kSecAttrAccount as String:account]
    }
    static func get(_ account: String) -> String {
        var q = query(account); q[kSecReturnData as String] = true; q[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary,&result) == errSecSuccess, let data = result as? Data else { return "" }
        return String(data:data, encoding:.utf8) ?? ""
    }
    static func set(_ account: String, _ value: String) throws {
        let q = query(account)
        if value.isEmpty {
            let status = SecItemDelete(q as CFDictionary)
            guard [errSecSuccess,errSecItemNotFound].contains(status) else { throw OrbitError.message("Keychain deletion failed (\(status)).") }
            return
        }
        let attrs = [kSecValueData as String: Data(value.utf8)]
        var status = SecItemUpdate(q as CFDictionary,attrs as CFDictionary)
        if status == errSecItemNotFound { status = SecItemAdd(q.merging(attrs){_,n in n} as CFDictionary,nil) }
        guard status == errSecSuccess else { throw OrbitError.message("Keychain write failed (\(status)).") }
    }
}
enum Provider: String, CaseIterable, Codable { case offline = "Offline", apple = "Apple on-device", openAI = "OpenAI", anthropic = "Anthropic", gemini = "Gemini", ollama = "Ollama", custom = "Custom (OpenAI-compatible)" }
struct Preferences: Codable {
    var provider: Provider = ChatClient.localAvailable ? .apple : .offline
    var model = ""
    var endpoint = "http://127.0.0.1:11434/api/chat"
    var personality = "You are Orbit, a concise, friendly desktop productivity assistant. Help with tasks and learning. Do not claim to have feelings, a body, or a special relationship with the user."
    var memory = false
    var sound = false
    var autoWalk = true
    var allSpaces = true
    var fullscreen = false
    var bridge = false
    var color = "#58D9DB"
}
struct Message: Codable { let role: String; let content: String }
struct Reminder: Codable { let id: UUID; let text: String; let time: Date }
final class NoRedirect: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) { completionHandler(nil) }
}
struct ChatClient {
    static var localAvailable: Bool {
        #if canImport(FoundationModels)
        if #available(macOS 26.0, *) {
            if case .available = SystemLanguageModel.default.availability { return true }
        }
        #endif
        return false
    }
    private static func onDevice(_ text: String, preferences: Preferences, history: [Message]) async throws -> String {
        #if canImport(FoundationModels)
        if #available(macOS 26.0, *), localAvailable {
            let instructions = "You are Orbit, a concise desktop helper for learning and productivity. Keep replies brief. " + String(preferences.personality.prefix(1000))
            let session = LanguageModelSession(instructions: instructions)
            let context = history.suffix(6).map { $0.role + ": " + String($0.content.prefix(350)) }.joined(separator: "\n")
            let prompt = context.isEmpty ? text : "Recent conversation\n\(context)\nNew message\n\(text)"
            let answer = try await session.respond(to: prompt)
            return String(answer.content.prefix(4000))
        }
        #endif
        throw OrbitError.message("Apple’s on-device model is unavailable. Check Apple Intelligence or choose a different provider in Settings.")
    }
    static func answer(_ text: String, settings: Preferences, history: [Message]) async throws -> String {
        if settings.provider == .offline { return "Offline mode is active. Choose an AI provider in Settings to send chat messages, or add a reminder from the menu." }
        if settings.provider == .apple {
            return try await onDevice(text, preferences: settings, history: history)
        }
        let model = settings.model.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !model.isEmpty else { throw OrbitError.message("Enter a model identifier in Settings.") }
        let key = Keys.get(settings.provider.rawValue)
        let messages = Array(history.suffix(12)) + [Message(role:"user",content:text)]
        let system = Preferences().personality + "\nAdditional preferences: " + settings.personality
        let turns = messages.map { ["role": $0.role, "content": $0.content] }
        var endpoint: String
        var headers = ["Content-Type":"application/json"]
        var body: [String:Any]
        switch settings.provider {
        case .openAI, .custom:
            endpoint = settings.provider == .openAI ? "https://api.openai.com/v1/chat/completions" : settings.endpoint
            if !key.isEmpty { headers["Authorization"] = "Bearer " + key }
            body = ["model":model,"messages":[["role":"system","content":system]] + turns]
        case .anthropic:
            endpoint = "https://api.anthropic.com/v1/messages"
            headers["x-api-key"] = key; headers["anthropic-version"] = "2023-06-01"
            body = ["model":model,"max_tokens":500,"system":system,"messages":turns]
        case .gemini:
            guard model.range(of:"^[A-Za-z0-9_.-]+$",options:.regularExpression) != nil else { throw OrbitError.message("Invalid Gemini model identifier.") }
            endpoint = "https://generativelanguage.googleapis.com/v1beta/models/\(model):generateContent"
            headers["x-goog-api-key"] = key
            body = ["systemInstruction":["parts":[["text":system]]],"contents":messages.map{["role":$0.role == "assistant" ? "model":"user","parts":[["text":$0.content]]]}]
        case .ollama:
            endpoint = settings.endpoint
            body = ["model":model,"stream":false,"messages":[["role":"system","content":system]] + turns]
        case .offline, .apple: return "Offline."
        }
        if [.openAI,.anthropic,.gemini].contains(settings.provider), key.isEmpty { throw OrbitError.message("No API key saved for this provider.") }
        guard let url = URL(string:endpoint), let host = url.host?.lowercased(), url.user == nil, url.password == nil, url.fragment == nil else { throw OrbitError.message("Invalid endpoint URL.") }
        let local = ["localhost","127.0.0.1","::1","[::1]"].contains(host)
        guard url.scheme == "https" || (url.scheme == "http" && local) else { throw OrbitError.message("Use HTTPS or a local loopback HTTP endpoint.") }
        if settings.provider == .ollama && !local { throw OrbitError.message("Ollama is restricted to your local Mac.") }
        var request = URLRequest(url:url, timeoutInterval:40); request.httpMethod = "POST"
        headers.forEach{request.setValue($0.value,forHTTPHeaderField:$0.key)}
        request.httpBody = try JSONSerialization.data(withJSONObject:body)
        let session = URLSession(configuration:.ephemeral,delegate:NoRedirect(),delegateQueue:nil)
        defer { session.finishTasksAndInvalidate() }
        let (data, response) = try await session.data(for:request)
        guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else { throw OrbitError.message("Provider returned HTTP \((response as? HTTPURLResponse)?.statusCode ?? 0). Check model, key and endpoint.") }
        guard data.count < 2_000_000, let json = try JSONSerialization.jsonObject(with:data) as? [String:Any] else { throw OrbitError.message("Invalid provider response.") }
        var result: String?
        switch settings.provider {
        case .openAI,.custom:
            result=((json["choices"] as? [[String:Any]])?.first?["message"] as? [String:Any])?["content"] as? String
        case .ollama: result=(json["message"] as? [String:Any])?["content"] as? String
        case .anthropic: result=(json["content"] as? [[String:Any]])?.compactMap{$0["text"] as? String}.joined(separator:"\n")
        case .gemini:
            let content=(json["candidates"] as? [[String:Any]])?.first?["content"] as? [String:Any]
            result=(content?["parts"] as? [[String:Any]])?.compactMap{$0["text"] as? String}.joined(separator:"\n")
        case .offline, .apple: break
        }
        guard let reply=result, !reply.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty else { throw OrbitError.message("Provider returned no text.") }
        return String(reply.prefix(4000))
    }
}

enum WindowEdges {
    static func requestPermission() -> Bool {
        AXIsProcessTrustedWithOptions([kAXTrustedCheckOptionPrompt.takeUnretainedValue() as String:true] as CFDictionary)
    }
    // AX reports global top-left coordinates. Conversion is performed on the main thread.
    // Read only position and size of the currently focused window; no title or text.
    static func focusedRect(pid: pid_t) -> CGRect? {
        guard AXIsProcessTrusted() else {return nil}
        let app=AXUIElementCreateApplication(pid)
        AXUIElementSetMessagingTimeout(app,0.25)
        var ref: CFTypeRef?
        guard AXUIElementCopyAttributeValue(app,kAXFocusedWindowAttribute as CFString,&ref) == .success,
              let ref, CFGetTypeID(ref)==AXUIElementGetTypeID() else {return nil}
        let window = unsafeBitCast(ref,to:AXUIElement.self)
        AXUIElementSetMessagingTimeout(window,0.25)
        var p:CFTypeRef?, s:CFTypeRef?
        guard AXUIElementCopyAttributeValue(window,kAXPositionAttribute as CFString,&p) == .success,
              AXUIElementCopyAttributeValue(window,kAXSizeAttribute as CFString,&s) == .success,
              let p, let s, CFGetTypeID(p)==AXValueGetTypeID(), CFGetTypeID(s)==AXValueGetTypeID() else { return nil }
        var point=CGPoint.zero, size=CGSize.zero
        guard AXValueGetValue(unsafeBitCast(p,to:AXValue.self),.cgPoint,&point),
              AXValueGetValue(unsafeBitCast(s,to:AXValue.self),.cgSize,&size),
              point.x.isFinite,point.y.isFinite,size.width.isFinite,size.height.isFinite,size.width>20,size.height>20 else {return nil}
        return CGRect(origin:point,size:size)
    }
}
struct BridgeCommand: Codable {
    let action: String
    var text: String?; var name: String?; var mood: String?; var x: Double?; var y: Double?; var time: Double?
}
final class Bridge {
    private let queue=DispatchQueue(label:"orbit.bridge")
    private var listener: NWListener?
    private var connections: [UUID:NWConnection] = [:]
    var token = ""
    var handle: ((BridgeCommand)->Bool)?
    var status: ((String)->Void)?
    func start() {
        guard listener == nil else { return }
        token = UUID().uuidString.replacingOccurrences(of:"-",with:"") + UUID().uuidString.replacingOccurrences(of:"-",with:"")
        do {
            let p=NWParameters.tcp
            p.requiredLocalEndpoint = .hostPort(host:"127.0.0.1", port: 48765)
            let l=try NWListener(using:p); listener=l
            l.stateUpdateHandler={ [weak self] state in
                DispatchQueue.main.async {
                    switch state {
                    case .ready: self?.status?("Milo bridge listening on 127.0.0.1:48765")
                    case .failed(let e): self?.status?("Bridge unavailable: \(e.localizedDescription)"); self?.stop()
                    default:break
                    }
                }
            }
            let secret=token
            l.newConnectionHandler={ [weak self] connection in self?.accept(connection,secret:secret) }
            l.start(queue:queue)
        } catch {status?("Bridge could not start: \(error.localizedDescription)")}
    }
    func stop() {
        listener?.cancel();listener=nil;token=""
        queue.async { [weak self] in self?.connections.values.forEach{$0.cancel()};self?.connections.removeAll() }
    }
    private func accept(_ c:NWConnection, secret:String) {
        guard connections.count<8 else {c.cancel();return}
        let id=UUID();connections[id]=c
        c.stateUpdateHandler={ [weak self] state in
            switch state{case .failed,.cancelled:self?.connections.removeValue(forKey:id);default:break}
        }
        c.start(queue:queue)
        queue.asyncAfter(deadline:.now()+5){[weak self,weak c] in c?.cancel();self?.connections.removeValue(forKey:id)}
        receive(c, data:Data(), secret:secret)
    }
    private func reply(_ c:NWConnection,_ code:Int,_ message:String) {
        let body=Data(message.utf8)
        let reason=[200:"OK",400:"Bad Request",401:"Unauthorized",413:"Payload Too Large",422:"Unprocessable Entity",404:"Not Found"][code] ?? "Error"
        var packet=Data("HTTP/1.1 \(code) \(reason)\r\nContent-Type: application/json\r\nContent-Length: \(body.count)\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n".utf8)
        packet.append(body);c.send(content:packet,completion:.contentProcessed{_ in c.cancel()})
    }
    private func receive(_ c:NWConnection,data:Data,secret:String) {
        c.receive(minimumIncompleteLength:1,maximumLength:16384) { [weak self] bytes,_,done,error in
            guard let self else {c.cancel();return}
            guard error == nil else {c.cancel();return}
            var buffer=data; if let bytes {buffer.append(bytes)}
            guard buffer.count <= 32768 else {self.reply(c,413,"{\"ok\":false}");return}
            guard let boundary=buffer.range(of:Data([13,10,13,10])) else {
                if done {self.reply(c,400,"{\"ok\":false}")}else{self.receive(c,data:buffer,secret:secret)};return
            }
            guard let head=String(data:buffer[..<boundary.lowerBound],encoding:.utf8) else {self.reply(c,400,"{\"ok\":false}");return}
            let lines=head.components(separatedBy:"\r\n")
            guard lines.first == "POST /v1/action HTTP/1.1" || lines.first == "POST /v1/action HTTP/1.0" else {self.reply(c,404,"{\"ok\":false}");return}
            var headers=[String:String]()
            for line in lines.dropFirst() {
                let parts=line.split(separator:":",maxSplits:1,omittingEmptySubsequences:false)
                guard parts.count==2 else {self.reply(c,400,"{\"ok\":false}");return}
                let k=parts[0].lowercased()
                guard headers[k]==nil else {self.reply(c,400,"{\"ok\":false}");return}
                headers[k]=parts[1].trimmingCharacters(in:.whitespaces)
            }
            guard headers["authorization"] == "Bearer "+secret, !secret.isEmpty else {self.reply(c,401,"{\"ok\":false}");return}
            guard headers["transfer-encoding"] == nil, let size=Int(headers["content-length"] ?? ""), size>0,size<=16384 else {self.reply(c,400,"{\"ok\":false}");return}
            let body=buffer[boundary.upperBound...]
            if body.count<size {if done {self.reply(c,400,"{\"ok\":false}")}else{self.receive(c,data:buffer,secret:secret)};return}
            guard body.count==size,let command=try? JSONDecoder().decode(BridgeCommand.self,from:Data(body)) else {self.reply(c,400,"{\"ok\":false}");return}
            DispatchQueue.main.async {
                let ok=self.token == secret && (self.handle?(command) ?? false)
                self.queue.async {self.reply(c,ok ? 200:422,ok ? "{\"ok\":true}":"{\"ok\":false}")}
            }
        }
    }
}
