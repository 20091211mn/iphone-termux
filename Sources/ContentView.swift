import SwiftUI
import SwiftTerm

struct TerminalContainer: UIViewRepresentable {
    let controller: TerminalController

    func makeUIView(context: Context) -> TerminalView {
        DispatchQueue.main.async { _ = controller.view.becomeFirstResponder() }
        return controller.view
    }

    func updateUIView(_ uiView: TerminalView, context: Context) {}
}

struct ContentView: View {
    @StateObject private var controller = TerminalController()

    var body: some View {
        VStack(spacing: 0) {
            TerminalContainer(controller: controller)
            ExtraKeysView(controller: controller)
        }
        .background(Color.black)
    }
}
