import AppKit
import Carbon.HIToolbox

/// Register one fixed global chord. Never capture or store typed keys.
final class CharacterShortcut {
    private var handler: EventHandlerRef?
    private var key: EventHotKeyRef?
    private(set) var label = "Menu only"
    var action: (() -> Void)?
    func install() {
        guard handler == nil else { return }
        var event = EventTypeSpec(eventClass: OSType(kEventClassKeyboard), eventKind: UInt32(kEventHotKeyPressed))
        let result = InstallEventHandler(GetApplicationEventTarget(), { _, event, opaque in
            guard let event, let opaque else { return OSStatus(eventNotHandledErr) }
            var hotKey = EventHotKeyID(signature: 0, id: 0)
            let status = GetEventParameter(event, EventParamName(kEventParamDirectObject),
                EventParamType(typeEventHotKeyID), nil, MemoryLayout<EventHotKeyID>.size, nil, &hotKey)
            guard status == noErr, hotKey.signature == 0x4F524254, hotKey.id == 1 else {
                return OSStatus(eventNotHandledErr)
            }
            let owner = Unmanaged<CharacterShortcut>.fromOpaque(opaque).takeUnretainedValue()
            owner.action?()
            return noErr
        }, 1, &event, Unmanaged.passUnretained(self).toOpaque(), &handler)
        guard result == noErr else { return }
        for (code, name) in [(kVK_ANSI_J, "J"), (kVK_ANSI_K, "K"), (kVK_ANSI_L, "L")] {
            let id = EventHotKeyID(signature: 0x4F524254, id: 1)
            if RegisterEventHotKey(UInt32(code), UInt32(cmdKey | optionKey | shiftKey), id,
                                   GetApplicationEventTarget(), 0, &key) == noErr {
                label = "⌥⇧⌘" + name
                return
            }
        }
    }
    func remove() {
        if let key { UnregisterEventHotKey(key) }
        if let handler { RemoveEventHandler(handler) }
        key = nil
        handler = nil
    }
}

extension OrbitApp {
    func enableShortcuts() {
        if !bench {
            switchShortcut.action = { [weak self] in self?.quickSwitch() }
            switchShortcut.install()
        }
        // Only poll aggregate modifier flags. No event tap, input monitoring or text capture.
        let timer = Timer(timeInterval: 0.075, repeats: true) { [weak self] _ in
            guard let self else { return }
            let flags = NSEvent.modifierFlags.intersection([.control, .option, .shift, .command, .function])
            let matches = self.holdEnabled && flags == [.control,.option] &&
                !NSWorkspace.shared.isVoiceOverEnabled && NSApp.modalWindow == nil
            if self.holdShortcut.poll(matched: matches, at: ProcessInfo.processInfo.systemUptime), !self.bench {
                self.openChat()
            }
        }
        timer.tolerance = 0.012
        RunLoop.main.add(timer, forMode: .common)
        shortcutTimer = timer
    }
    func quickSwitch() {
        let now = ProcessInfo.processInfo.systemUptime
        guard now - lastSwitch > 0.4 else { return }
        lastSwitch = now
        if character.avatar != .lite { chooseAvatar(.lite) }
        else {
            let previous = Avatar(rawValue: UserDefaults.standard.string(forKey: "lastDetailed") ?? "") ?? .nova
            chooseAvatar(previous.available && previous != .lite ? previous : .nova)
        }
    }
    func chooseAvatar(_ choice: Avatar, announce: Bool = true) {
        guard choice.available else { say("Avatar unavailable in this build.", voice: false); return }
        guard choice == .lite || !thermal.restricted else {
            say("Orbit Lite is active until the Mac cools down.", voice: false)
            return
        }
        target = nil
        dragging = false
        pressAt = nil
        character.pose = .idle
        character.select(choice)
        chatEditor?.avatar = character.avatar
        if !bench {
            UserDefaults.standard.set(character.avatar.rawValue, forKey: "avatar")
            if character.avatar != .lite {
                UserDefaults.standard.set(character.avatar.rawValue, forKey: "lastDetailed")
            }
        }
        adjustRate()
        if announce && !hidden { say(character.avatar.title, seconds: 2, voice: false) }
    }
    func adjustRate() {
        let frames = hidden ? 1 : (character.avatar == .lite ? 12 : 30)
        if tick != nil && currentRate == frames { return }
        tick?.invalidate()
        let timer = Timer(timeInterval: 1.0 / Double(frames), repeats: true) { [weak self] _ in self?.step() }
        timer.tolerance = 0.1 / Double(frames)
        RunLoop.main.add(timer, forMode: .common)
        tick = timer
        currentRate = frames
    }
}
