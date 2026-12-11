import UIKit
import SwiftTerm

/// Owns the SwiftTerm view and connects it to the built-in shell.
final class TerminalController: NSObject, ObservableObject, TerminalViewDelegate {
    let view = TerminalView(frame: .zero)
    let shell = MiniShell()
    @Published var ctrlOn = false

    override init() {
        super.init()
        view.terminalDelegate = self
        view.font = UIFont.monospacedSystemFont(ofSize: 14, weight: .regular)
        view.nativeBackgroundColor = .black
        view.nativeForegroundColor = .white

        shell.write = { [weak self] text in
            DispatchQueue.main.async { self?.view.feed(text: text) }
        }
        shell.start()
    }

    /// Bytes coming from the keyboard or from the extra-keys row.
    func sendBytes(_ bytes: [UInt8]) {
        var out = bytes
        if ctrlOn, bytes.count == 1, let c = bytes.first {
            if c >= 0x61 && c <= 0x7a { out = [c - 0x60] }
            else if c >= 0x41 && c <= 0x5a { out = [c - 0x40] }
            ctrlOn = false
        }
        shell.handleInput(out)
    }

    func sendText(_ text: String) { sendBytes(Array(text.utf8)) }

    // MARK: TerminalViewDelegate

    func send(source: TerminalView, data: ArraySlice<UInt8>) {
        sendBytes(Array(data))
    }

    func sizeChanged(source: TerminalView, newCols: Int, newRows: Int) {}
    func setTerminalTitle(source: TerminalView, title: String) {}
    func hostCurrentDirectoryUpdate(source: TerminalView, directory: String?) {}
    func scrolled(source: TerminalView, position: Double) {}
    func requestOpenLink(source: TerminalView, link: String, params: [String: String]) {
        if let url = URL(string: link) { UIApplication.shared.open(url) }
    }
    func bell(source: TerminalView) {}
    func clipboardCopy(source: TerminalView, content: Data) {
        UIPasteboard.general.string = String(data: content, encoding: .utf8)
    }
    func iTermContent(source: TerminalView, content: ArraySlice<UInt8>) {}
    func rangeChanged(source: TerminalView, startY: Int, endY: Int) {}
}
