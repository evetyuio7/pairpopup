import AppKit

extension OrbitApp: NSMenuDelegate {
    func updateMenu() {
        if statusItem.menu == nil {
            let root = NSMenu(title: "Orbit")
            root.delegate = self
            statusItem.menu = root
        }
        statusItem.button?.toolTip = "Orbit · " + character.avatar.title
    }

    func menuNeedsUpdate(_ menu: NSMenu) {
        populate(menu)
    }
    func showPetMenu(_ event: NSEvent) {
        let menu = NSMenu(title: "Orbit")
        populate(menu)
        let wasMoving = target != nil
        let start = Date()
        interacting = true
        defer {
            if wasMoving { movementStart.addTimeInterval(Date().timeIntervalSince(start)) }
            interacting = false
        }
        NSMenu.popUpContextMenu(menu, with: event, for: character)
    }
    private func populate(_ root: NSMenu) {
        root.removeAllItems()
        root.autoenablesItems = false
        @discardableResult
        func add(_ menu: NSMenu, _ text: String, _ symbol: String, _ selector: Selector?,
                 represented: String? = nil, checked: Bool = false, enabled: Bool = true) -> NSMenuItem {
            let item = NSMenuItem(title: text, action: selector, keyEquivalent: "")
            item.image = NSImage(systemSymbolName: symbol, accessibilityDescription: nil)
            item.target = self
            item.state = checked ? .on : .off
            item.representedObject = represented
            item.isEnabled = enabled
            menu.addItem(item)
            return item
        }
        func group(_ name: String, _ symbol: String) -> NSMenu {
            let item = add(root, name, symbol, nil)
            let menu = NSMenu(title: name)
            menu.autoenablesItems = false
            item.submenu = menu
            return menu
        }
        let hold = holdEnabled && !NSWorkspace.shared.isVoiceOverEnabled
        add(root, hold ? "Chat…      Hold ⌃⌥" : "Chat…", "bubble.left.and.bubble.right", #selector(openChat))
        add(root, "New Reminder…", "bell.badge", #selector(reminderPrompt))
        add(root, "Manage Reminders… (\(reminders.count))", "checklist", #selector(manageReminders))
        root.addItem(.separator())
        let avatars = group("Character · " + character.avatar.title, "person.crop.circle")
        for choice in Avatar.allCases where choice.available {
            add(avatars, choice.title, choice == .lite ? "leaf" : choice == .nova ? "pawprint" : "cube",
                #selector(avatarAction(_:)), represented: choice.rawValue, checked: character.avatar == choice,
                enabled: choice == .lite || !thermal.restricted)
        }
        avatars.addItem(.separator())
        add(avatars, "Import VRM…", "square.and.arrow.down", #selector(importVRM),
            enabled: Avatar.polybot.available && !thermal.restricted)
        let switchTitle = character.avatar == .lite ? "Restore Character" : "Switch to Orbit Lite"
        add(root, "\(switchTitle)    \(switchShortcut.label)", "bolt", #selector(menuSwitch),
            enabled: character.avatar != .lite || !thermal.restricted)
        let poses = group("Actions", "figure.dance")
        for pose in [Pose.idle, .sit, .walk, .jump, .pat, .poke, .dance, .sleep] {
            add(poses, pose.rawValue.capitalized, "play", #selector(poseAction(_:)),
                represented: pose.rawValue, checked: pose == character.pose)
        }
        let emotions = group("Mood", "face.smiling")
        for name in moods {
            add(emotions, name.capitalized, "circle", #selector(moodAction(_:)),
                represented: name, checked: name == character.mood)
        }
        root.addItem(.separator())
        add(root, "Roam Automatically", "figure.walk", #selector(toggleWalk), checked: settings.autoWalk)
        add(root, "Speak Replies", "speaker.wave.2", #selector(toggleSound), checked: settings.sound)
        add(root, hidden ? "Show Character" : "Hide Character", hidden ? "eye" : "eye.slash", #selector(toggleHide))
        add(root, "Bring Here", "location", #selector(bringHere))
        let more = group("Controls", "slider.horizontal.3")
        add(more, "Hold Control + Option for Chat", "keyboard", #selector(toggleHold), checked: holdEnabled)
        add(more, "Window Tracking Permission…", "macwindow", #selector(permission))
        add(more, "Copy Milo Bridge Token", "link", #selector(copyToken), enabled: settings.bridge && !bridge.token.isEmpty)
        add(root, "CPU & Thermal Status…", "gauge.with.dots.needle.50percent", #selector(openStats))
        root.addItem(.separator())
        add(root, "Settings…", "gearshape", #selector(openSettings))
        add(root, "Quit Orbit", "power", #selector(quit))
    }

    @objc private func menuSwitch() { quickSwitch() }
    @objc private func avatarAction(_ sender: NSMenuItem) {
        if let id = sender.representedObject as? String, let choice = Avatar(rawValue: id) { chooseAvatar(choice) }
    }
    @objc private func poseAction(_ sender: NSMenuItem) {
        guard let id = sender.representedObject as? String, let p = Pose(rawValue: id) else { return }
        if p == .jump || p == .walk {
            var end = pet.frame.origin
            let visible = screen(for: center(pet.frame))?.visibleFrame ?? pet.frame
            end.x += end.x + width + 85 > visible.maxX ? -80 : 80
            move(end, jump: p == .jump)
        } else { emote(p) }
    }
    @objc private func moodAction(_ sender: NSMenuItem) {
        if let mood = sender.representedObject as? String { character.mood = mood }
    }
    @objc private func toggleWalk() {
        settings.autoWalk.toggle()
        if !settings.autoWalk { target = nil; character.pose = .idle; edge = nil }
        settingsEditor?.auto.state = settings.autoWalk ? .on : .off
        saveSettings()
    }
    @objc private func toggleHold() {
        holdEnabled.toggle()
        UserDefaults.standard.set(!holdEnabled, forKey: "holdOff")
    }
    @objc private func bringHere() {
        if hidden { toggleHide() }
        let mouse = NSEvent.mouseLocation
        target = nil
        character.pose = .idle
        pet.setFrameOrigin(clamp(CGPoint(x: mouse.x - width / 2, y: mouse.y - height / 2)))
        nextDecision = Date().addingTimeInterval(8)
    }

    func installEditingCommands() {
        let main = NSMenu()
        let appMenu = NSMenu()
        let appRoot = NSMenuItem()
        main.addItem(appRoot)
        appRoot.submenu = appMenu
        appMenu.addItem(withTitle: "Quit Orbit", action: #selector(NSApplication.terminate(_:)), keyEquivalent: "q")
        let edit = NSMenu(title: "Edit")
        let item = NSMenuItem()
        main.addItem(item)
        item.submenu = edit
        for (name, action, key) in [("Cut","cut:","x"),("Copy","copy:","c"),("Paste","paste:","v"),("Select All","selectAll:","a")] {
            edit.addItem(withTitle: name, action: NSSelectorFromString(action), keyEquivalent: key)
        }
        NSApp.mainMenu = main
    }
}
