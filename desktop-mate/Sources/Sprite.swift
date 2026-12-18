import AppKit

enum Avatar: String, CaseIterable {
    case nova, lite, polybot, custom
    var title: String {
        switch self {
        case .nova: return "Nova"
        case .lite: return "Orbit Lite"
        case .polybot: return "Polybot"
        case .custom: return "Imported VRM"
        }
    }
    var url: URL? {
        switch self {
        case .polybot: return Bundle.main.url(forResource: "Polybot", withExtension: "vrm")
        case .custom: return Storage.dir.appendingPathComponent("avatar.vrm")
        default: return nil
        }
    }
    var available: Bool {
        switch self {
        case .nova: return Bundle.main.url(forResource: "Nova", withExtension: "png") != nil
        case .lite: return true
        case .polybot, .custom:
            guard let url, let resources = Bundle.main.resourceURL else { return false }
            return FileManager.default.fileExists(atPath: url.path) &&
                FileManager.default.fileExists(atPath: resources.appendingPathComponent("Web/orbit.js").path)
        }
    }
}

/// Two native, predecoded RGBA frames. Hit testing uses the same transform as drawing.
final class FoxSprite {
    private struct Frame {
        let image: CGImage
        let bitmap: NSBitmapImageRep
        init?(_ name: String) {
            guard let url = Bundle.main.url(forResource: name, withExtension: "png"),
                  let data = try? Data(contentsOf: url),
                  let bitmap = NSBitmapImageRep(data: data),
                  let image = bitmap.cgImage else { return nil }
            self.image = image
            self.bitmap = bitmap
        }
    }
    private let awake: Frame
    private let resting: Frame
    private var closed = false
    private var inverse = CGAffineTransform.identity
    private let box = CGRect(x: -66, y: -61, width: 132, height: 132)
    init?() {
        guard let awake = Frame("Nova"), let resting = Frame("NovaBlink") else { return nil }
        self.awake = awake
        self.resting = resting
    }
    func contains(_ point: CGPoint) -> Bool {
        let p = point.applying(inverse)
        guard box.contains(p) else { return false }
        let bitmap = (closed ? resting : awake).bitmap
        let x = min(bitmap.pixelsWide - 1, Int((p.x - box.minX) / box.width * CGFloat(bitmap.pixelsWide)))
        let y = min(bitmap.pixelsHigh - 1, Int((box.maxY - p.y) / box.height * CGFloat(bitmap.pixelsHigh)))
        return (bitmap.colorAt(x: x, y: y)?.alphaComponent ?? 0) > 0.12
    }
    func draw(in ctx: CGContext, bounds: CGRect, pose: Pose, gaze: CGPoint, time t: Double, mood: String) {
        let beat = sin(t * 6)
        var lift = 0.0, tilt = 0.0
        closed = pose == .sleep || (pose == .pat && t < 0.85) || t.truncatingRemainder(dividingBy: 4.8) > 4.59
        switch pose {
        case .walk: lift = abs(sin(t * 9)) * 6; tilt = 0.035 * sin(t * 9)
        case .drag: tilt = -0.10 * sin(t * 5); lift = 5
        case .pat: tilt = 0.06 * sin(t * 4); lift = -2
        case .poke: lift = max(0, sin(min(t * 8, .pi))) * 11; tilt = -0.08 * exp(-t * 3)
        case .sleep: lift = -2; tilt = 0.035
        case .dance: tilt = 0.12 * beat; lift = 7 * abs(beat)
        case .jump: tilt = 0.07; lift = 3
        case .fall: tilt = -0.07
        case .sit: break
        case .idle: tilt = Double(-gaze.x) * 0.035
        }
        if mood == "sad" { tilt += 0.03 }
        if mood == "happy" { lift += abs(sin(t * 3)) * 2 }
        let transform = CGAffineTransform(translationX: bounds.midX, y: 74 + CGFloat(lift))
            .rotated(by: CGFloat(tilt))
        inverse = transform.inverted()
        ctx.saveGState()
        ctx.setFillColor(NSColor.black.withAlphaComponent(0.13).cgColor)
        ctx.fillEllipse(in: CGRect(x: bounds.midX - 39, y: 10, width: 78, height: 7))
        ctx.concatenate(transform)
        ctx.interpolationQuality = .high
        ctx.draw((closed ? resting : awake).image, in: box)
        ctx.restoreGState()
    }
}
