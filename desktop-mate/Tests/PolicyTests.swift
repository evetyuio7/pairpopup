import Foundation

@main
enum Tests {
    static func main() {
        var hold = HoldShortcut()
        precondition(!hold.poll(matched: true, at: 1))
        precondition(!hold.poll(matched: true, at: 1.44))
        precondition(hold.poll(matched: true, at: 1.46))
        precondition(!hold.poll(matched: true, at: 3))
        precondition(!hold.poll(matched: false, at: 4))
        precondition(!hold.poll(matched: true, at: 5))
        precondition(hold.poll(matched: true, at: 5.5))
        var policy = ThermalPolicy()
        precondition(policy.sample(at: 0, state: .critical, cpu: 0) == .quit)
        for sec in 1...31 {
            let action = policy.sample(at: Double(sec), state: .serious, cpu: 5)
            precondition(action == (sec == 31 ? .quit : .lite))
        }
        precondition(policy.sample(at: 32, state: .fair, cpu: 5) == .stay)
        for sec in 33...63 {
            let action = policy.sample(at: Double(sec), state: .nominal, cpu: 90)
            precondition(action == (sec < 43 ? .stay : (sec == 63 ? .quit : .lite)))
        }
        precondition(policy.sample(at: 65, state: .nominal, cpu: 2) == .stay)
        precondition(policy.sample(at: 68, state: .nominal, cpu: 100) == .stay)
        precondition(policy.sample(at: 200, state: .nominal, cpu: 100) == .stay)
        var window = CPUWindow()
        for i in 0...60 { window.add(Double(i)) }
        window.add(.nan)
        precondition(window.mean == 30.5 && window.peak == 60 && window.samples.count == 60)
        print("Shortcut latch, CPU window, critical/serious heat, overload and recovery checks passed.")
    }
}
