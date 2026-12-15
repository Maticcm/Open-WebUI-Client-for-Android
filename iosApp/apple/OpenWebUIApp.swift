import OWUI
import SwiftUI
import UIKit

@main
struct OpenWebUIApp: App {
    var body: some Scene {
        WindowGroup {
            ChatHost().ignoresSafeArea()
        }
    }
}

private struct ChatHost: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        #if targetEnvironment(simulator)
        if let stage = ProcessInfo.processInfo.environment["OWUI_SESSION_PROBE"] {
            let passed = SessionProbe.shared.checkStage(stage: stage)
            let marker = FileManager.default.temporaryDirectory.appendingPathComponent("account-check.txt")
            try? (passed ? stage : "failed").write(to: marker, atomically: true, encoding: .utf8)
            return UIViewController()
        }
        #endif
        return MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
