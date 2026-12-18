import AppKit
import SwiftUI

struct ChatLine: Identifiable {
    let id = UUID()
    var role: String
    var text: String
}

final class ChatEditor: ObservableObject {
    weak var app: OrbitApp?
    @Published var transcript: [ChatLine] = []
    @Published var draft = ""
    @Published var busy = false
    @Published var focus = UUID()
    @Published var provider: Provider
    @Published var avatar: Avatar
    lazy var view: NSView = MainActor.assumeIsolated { NSHostingView(rootView: Conversation(editor: self)) }

    init(app: OrbitApp) {
        self.app = app
        provider = app.settings.provider
        avatar = app.character.avatar
        transcript = app.history.map { ChatLine(role: $0.role, text: $0.content) }
    }
    func clear() { transcript.removeAll(); draft = "" }
    func append(_ role: String, _ message: String) {
        transcript.append(ChatLine(role: role, text: message))
        if transcript.count > 80 { transcript.removeFirst(transcript.count - 80) }
    }
    func setBusy(_ working: Bool) { busy = working }
    func submit() {
        let text = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !busy, !text.isEmpty, text.count <= 4000 else { return }
        guard provider != .offline else { app?.openSettings(); return }
        draft = ""
        app?.chat(text)
        focus = UUID()
    }
}

private struct Conversation: View {
    @ObservedObject var editor: ChatEditor
    @FocusState private var typing: Bool
    private let accent = Color(red: 0.20, green: 0.31, blue: 0.74)

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                if editor.avatar == .nova, let url = Bundle.main.url(forResource: "Nova", withExtension: "png"),
                   let image = NSImage(contentsOf: url) {
                    Image(nsImage: image).resizable().scaledToFit().frame(width: 36, height: 36)
                } else {
                    Image(systemName: "sparkles").font(.title2).foregroundStyle(accent)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(editor.avatar.title).font(.headline)
                    Text(editor.provider.rawValue).font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                Button { editor.app?.openSettings() } label: {
                    Image(systemName: "slider.horizontal.3").font(.title3)
                }.buttonStyle(.plain).help("Chat provider and preferences")
            }.padding(.horizontal, 18).padding(.vertical, 12)
            Divider()
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 12) {
                        if editor.transcript.isEmpty {
                            if editor.provider == .offline {
                                Text("Choose a provider to start chatting.").foregroundStyle(.secondary)
                                Button("Choose Provider…") { editor.app?.openSettings() }
                            } else {
                                Text("What would you like help with?").foregroundStyle(.secondary)
                            }
                        }
                        ForEach(editor.transcript) { message in
                            let mine = message.role == "user"
                            HStack(alignment: .top, spacing: 0) {
                                if mine { Spacer(minLength: 46) }
                                Text(verbatim: message.text)
                                    .font(.body)
                                    .textSelection(.enabled)
                                    .lineSpacing(2)
                                    .foregroundStyle(mine ? Color.white : Color.primary)
                                    .padding(.horizontal, 13).padding(.vertical, 9)
                                    .background(mine ? accent : Color(nsColor: .controlBackgroundColor),
                                                in: RoundedRectangle(cornerRadius: 14))
                                    .overlay(RoundedRectangle(cornerRadius: 14)
                                        .stroke(message.role == "error" ? Color.orange : Color.clear))
                                if !mine { Spacer(minLength: 46) }
                            }.id(message.id)
                        }
                        if editor.busy { ProgressView().controlSize(.small).accessibilityLabel("Generating reply") }
                        Color.clear.frame(height: 1).id("bottom")
                    }.padding(16)
                }
                .onAppear { proxy.scrollTo("bottom"); typing = true }
                .onChange(of: editor.transcript.count) { _, _ in proxy.scrollTo("bottom", anchor: .bottom) }
                .onChange(of: editor.focus) { _, _ in typing = true; proxy.scrollTo("bottom", anchor: .bottom) }
            }
            Divider()
            HStack(alignment: .center, spacing: 10) {
                TextField("Message " + editor.avatar.title, text: $editor.draft)
                    .textFieldStyle(.plain).focused($typing).onSubmit { editor.submit() }
                if editor.draft.count > 4000 { Text("4,000 max").font(.caption).foregroundStyle(.orange) }
                Button { editor.submit() } label: {
                    Image(systemName: "arrow.up.circle.fill").font(.system(size: 26))
                }
                .buttonStyle(.plain).foregroundStyle(accent).help("Send")
                .disabled(editor.busy || editor.draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || editor.draft.count > 4000)
            }.padding(15)
        }
        .frame(minWidth: 360, minHeight: 320)
        .background(Color(nsColor: .windowBackgroundColor))
        .onExitCommand { editor.app?.chatWindow?.orderOut(nil) }
    }
}
