import SwiftUI

/// Termux-style row of extra keys above the keyboard.
struct ExtraKeysView: View {
    @ObservedObject var controller: TerminalController

    private struct Key: Identifiable {
        let id: String
        let label: String
        let bytes: [UInt8]
    }

    private let keys: [Key] = [
        Key(id: "esc", label: "ESC", bytes: [0x1b]),
        Key(id: "tab", label: "TAB", bytes: [0x09]),
        Key(id: "up", label: "↑", bytes: [0x1b, 0x5b, 0x41]),
        Key(id: "down", label: "↓", bytes: [0x1b, 0x5b, 0x42]),
        Key(id: "left", label: "←", bytes: [0x1b, 0x5b, 0x44]),
        Key(id: "right", label: "→", bytes: [0x1b, 0x5b, 0x43]),
        Key(id: "dash", label: "-", bytes: Array("-".utf8)),
        Key(id: "slash", label: "/", bytes: Array("/".utf8)),
        Key(id: "pipe", label: "|", bytes: Array("|".utf8)),
        Key(id: "tilde", label: "~", bytes: Array("~".utf8)),
        Key(id: "dot", label: ".", bytes: Array(".".utf8)),
    ]

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                keyButton(label: "CTRL", active: controller.ctrlOn) {
                    controller.ctrlOn.toggle()
                }
                ForEach(keys) { key in
                    keyButton(label: key.label, active: false) {
                        controller.sendBytes(key.bytes)
                    }
                }
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 6)
        }
        .background(Color(white: 0.12))
    }

    private func keyButton(label: String, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label)
                .font(.system(size: 15, weight: .semibold, design: .monospaced))
                .foregroundColor(.white)
                .frame(minWidth: 44, minHeight: 36)
                .background(active ? Color.blue : Color(white: 0.25))
                .cornerRadius(6)
        }
    }
}
