import OpenWebUI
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
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
