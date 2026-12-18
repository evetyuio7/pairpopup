import AppKit
import Darwin

struct ProcessMeter {
    private var previous = ProcessMeter.read()
    private static func read() -> (wall: Double, cpu: Double) {
        var usage = rusage()
        getrusage(RUSAGE_SELF, &usage)
        let cpu = Double(usage.ru_utime.tv_sec + usage.ru_stime.tv_sec) +
            Double(usage.ru_utime.tv_usec + usage.ru_stime.tv_usec) / 1_000_000
        return (ProcessInfo.processInfo.systemUptime, cpu)
    }
    mutating func poll() -> Double {
        let current = Self.read()
        defer { previous = current }
        return max(0, 100 * (current.cpu - previous.cpu) / max(0.001, current.wall - previous.wall))
    }
}

extension OrbitApp {
    var heatLabel: String {
        switch ProcessInfo.processInfo.thermalState {
        case .nominal: return "Nominal"
        case .fair: return "Fair"
        case .serious: return "Serious"
        case .critical: return "Critical"
        @unknown default: return "Unknown"
        }
    }
    func startMonitoring() {
        processMeter = ProcessMeter()
        let timer = Timer(timeInterval: 1, repeats: true) { [weak self] _ in self?.measure() }
        timer.tolerance = 0.025
        RunLoop.main.add(timer, forMode: .common)
        metricsTimer = timer
        if bench { benchmark?.start(self) }
    }
    func measure() {
        let percent = processMeter.poll()
        cpu.add(percent)
        let state = ProcessInfo.processInfo.thermalState
        let action = thermal.sample(at: ProcessInfo.processInfo.systemUptime, state: state, cpu: percent)
        if bench {
            if action != .stay { benchmark?.abort("Thermal or CPU guard interrupted benchmark") }
            else { benchmark?.sample(self, percent: percent) }
            return
        }
        if action == .quit {
            // Limit the write to an anonymous diagnostic and the safe next-launch selection.
            let message = state == .critical || state == .serious ? "thermal pressure" : "sustained Orbit CPU use"
            UserDefaults.standard.set("Last exit was due to \(message). Starting in Orbit Lite.", forKey: "guardMessage")
            UserDefaults.standard.set(Avatar.lite.rawValue, forKey: "avatar")
            character.unload()
            NSApp.terminate(nil)
            return
        }
        if action == .lite && character.avatar != .lite {
            chooseAvatar(.lite, announce: false)
            say("High load detected. Switched to Orbit Lite.", seconds: 5, voice: false)
        }
        if statsWindow?.isVisible == true { updateStats() }
    }
    func updateStats() {
        statsLabel?.stringValue = """
        \(character.avatar.title) · \(heatLabel)
        \(String(format: "%.2f", cpu.current))% CPU now
        \(String(format: "%.2f", cpu.mean))% average     \(String(format: "%.2f", cpu.peak))% peak
        \(cpu.samples.count) recent samples · 1 per second

        100% is one logical core. Orbit’s process only.
        Excludes WebKit, Ollama and WindowServer.

        Serious heat switches to Lite. Orbit quits at
        critical heat or after 30s of serious heat.
        Sustained ≥85% CPU switches to Lite after
        10s and quits after 30s if it continues.
        """
    }
    @objc func openStats() {
        if statsWindow == nil {
            let window = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 388, height: 300),
                                  styleMask: [.titled, .closable], backing: .buffered, defer: false)
            window.title = "Orbit · Performance"
            window.isReleasedWhenClosed = false
            let label = NSTextField(wrappingLabelWithString: "")
            label.font = .monospacedDigitSystemFont(ofSize: 14, weight: .regular)
            label.isSelectable = true
            label.frame = NSRect(x: 20, y: 14, width: 348, height: 266)
            window.contentView?.addSubview(label)
            statsLabel = label
            window.center()
            statsWindow = window
        }
        updateStats()
        NSApp.activate()
        statsWindow?.makeKeyAndOrderFront(nil)
    }
}

/// Runs inside the real app with window drawing enabled, isolated from user data or providers.
final class DesktopBenchmark {
    private let modes: [(String, Avatar, Pose, Bool)] = [
        ("Nova idle", .nova, .idle, false),
        ("Nova dance", .nova, .dance, false),
        ("Chat open", .nova, .idle, false),
        ("Orbit Lite idle", .lite, .idle, false),
        ("Hidden", .lite, .idle, true)
    ]
    private var index = 0
    private var ticks = 0
    private var startDraws = 0
    private var startTime = 0.0
    private var samples = CPUWindow()
    private var testingVRM = false
    private var vrmNote = "Native-only build"
    private var table = [String]()
    func abort(_ reason: String) {
        FileHandle.standardError.write(Data(("Benchmark failed — " + reason + "\n").utf8))
        exit(2)
    }
    func start(_ app: OrbitApp) {
        guard let screen = NSScreen.screens.first else { abort("No WindowServer display"); return }
        print("Orbit desktop sampling on \(screen.frame) at \(screen.backingScaleFactor)x")
        startPhase(app)
    }
    private func startPhase(_ app: OrbitApp) {
        let mode = modes[index]
        if mode.0 == "Chat open" {
            app.openChat()
            guard app.chatWindow?.isVisible == true else { abort("Chat panel failed to open"); return }
        } else {
            app.chatWindow?.orderOut(nil)
        }
        app.chooseAvatar(mode.1, announce: false)
        if app.hidden != mode.3 { app.toggleHide() }
        app.character.pose = mode.2
        app.motionEnds = .distantFuture
        ticks = 0
        samples = CPUWindow()
    }
    func sample(_ app: OrbitApp, percent: Double) {
        if testingVRM {
            ticks += 1
            if app.character.modelActive {
                vrmNote = "Polybot loaded in WebKit"
                app.chooseAvatar(.lite, announce: false)
                if app.character.modelActive { abort("VRM failed to unload"); return }
                finish(app)
            } else if ticks >= 20 || app.character.avatar != .polybot {
                vrmNote = "Polybot could not load on this host"
                finish(app)
            }
            return
        }
        ticks += 1
        let mode = modes[index]
        guard app.character.avatar == mode.1 && app.character.pose == mode.2 else {
            abort("Unexpected character or pose"); return
        }
        if ticks == 2 {
            startDraws = app.character.draws
            startTime = ProcessInfo.processInfo.systemUptime
            return
        }
        guard ticks > 2 else { return }
        samples.add(percent)
        if samples.samples.count < 10 { return }
        let seconds = ProcessInfo.processInfo.systemUptime - startTime
        let frames = app.character.draws - startDraws
        if !mode.3 && frames < 10 { abort("No visible frame updates for \(mode.0)"); return }
        if mode.0 == "Nova idle" {
            let inside = app.character.hitCharacter(CGPoint(x: 70, y: 78))
            let outside = app.character.hitCharacter(CGPoint(x: 12, y: 142))
            if !inside || outside { abort("Nova alpha mask did not match the sprite"); return }
        }
        if mode.3 && frames != 0 { abort("Unexpected rendering while hidden"); return }
        let row = String(format: "| %@ | %.2f%% | %.2f%% | %.2f | %d | %@ |", mode.0,
                         samples.mean, samples.peak, seconds, frames, app.heatLabel)
        table.append(row)
        print(row)
        index += 1
        if index < modes.count { startPhase(app); return }
        if Avatar.polybot.available {
            testingVRM = true
            ticks = 0
            app.toggleHide()
            app.chooseAvatar(.polybot, announce: false)
        } else { finish(app) }
    }
    private func finish(_ app: OrbitApp) {
        let menu = NSMenu()
        app.menuNeedsUpdate(menu)
        guard menu.items.contains(where: { $0.action == #selector(OrbitApp.openChat) }),
              menu.items.contains(where: { $0.submenu?.items.contains(where: { $0.title == "Nova" }) == true }) else {
            abort("Missing menu items"); return
        }
        app.openChat()
        app.chatWindow?.contentView?.layoutSubtreeIfNeeded()
        guard let editor = app.chatEditor, let window = app.chatWindow, window.isVisible else {
            abort("Chat window did not open"); return
        }
        editor.append("user", "Test")
        editor.append("assistant", "Ready")
        app.openChat()
        guard app.chatWindow === window, editor.transcript.count == 2 else {
            abort("Chat window state was lost"); return
        }
        window.orderOut(nil)
        app.openStats()
        guard app.statsWindow?.isVisible == true else { abort("Stats window did not open"); return }
        app.statsWindow?.orderOut(nil)
        print("Menu, chat window reuse and performance window checks passed.")
        let info = ProcessInfo.processInfo
        let report = """
        ## Orbit CPU usage
        \(info.operatingSystemVersionString) · \(info.activeProcessorCount) logical CPUs

        | Workload | Mean CPU | Peak 1s CPU | Seconds | Native draws | Thermal state at end |
        |---|---:|---:|---:|---:|---|
        \(table.joined(separator: "\n"))

        Two settling intervals, then ten samples per workload. Native process CPU time from getrusage divided by elapsed time. One full logical CPU is 100%. Includes the live event loop, modifiers and overlay. No roaming, Accessibility queries, or AI calls. Clean session without saved preferences or chat data. Excludes WindowServer, GPU, WebKit helpers and AI servers. Short runs vary. This is not a battery test.

        3D smoke test — \(vrmNote). No 3D CPU total is inferred.
        """
        guard let destination = ProcessInfo.processInfo.environment["ORBIT_CPU_REPORT"] else {
            abort("Missing report destination"); return
        }
        do {
            try report.write(toFile: destination, atomically: true, encoding: .utf8)
            print(report)
            NSApp.terminate(nil)
        } catch { abort(error.localizedDescription) }
    }
}
