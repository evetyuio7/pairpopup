import Foundation

/// A CPU sample is relative to one logical CPU, just like Activity Monitor.
struct CPUWindow {
    private(set) var samples: [Double] = []
    mutating func add(_ value: Double) {
        guard value.isFinite, value >= 0 else { return }
        samples.append(value)
        if samples.count > 60 { samples.removeFirst() }
    }
    var mean: Double { samples.reduce(0,+) / Double(max(samples.count,1)) }
    var peak: Double { samples.max() ?? 0 }
    var current: Double { samples.last ?? 0 }
}

struct ThermalPolicy {
    enum Action: Equatable { case stay, lite, quit }
    private var seriousSince: TimeInterval?
    private var busySince: TimeInterval?
    private var lastCheck: TimeInterval?
    private(set) var restricted = false
    mutating func sample(at time: TimeInterval, state: ProcessInfo.ThermalState, cpu: Double) -> Action {
        // Discard discontinuities (sleep / debugger stops). A single burst is fine.
        if let lastCheck, time - lastCheck > 3 || time < lastCheck {
            busySince = nil
            seriousSince = nil
        }
        lastCheck = time
        if state == .critical { return .quit }
        if state == .serious {
            if seriousSince == nil { seriousSince = time }
            if time - (seriousSince ?? time) >= 30 { return .quit }
        } else { seriousSince = nil }
        if cpu >= 85 {
            if busySince == nil { busySince = time }
        } else { busySince = nil }
        let busy = time - (busySince ?? time)
        if busy >= 30 { return .quit }
        restricted = state == .serious || busy >= 10
        return restricted ? .lite : .stay
    }
}

struct HoldShortcut {
    private var start: TimeInterval?
    private var fired = false
    mutating func poll(matched: Bool, at time: TimeInterval) -> Bool {
        guard matched else { start = nil; fired = false; return false }
        if start == nil { start = time }
        guard !fired, time - (start ?? time) >= 0.45 else { return false }
        fired = true
        return true
    }
}
