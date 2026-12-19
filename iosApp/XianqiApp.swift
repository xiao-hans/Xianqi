import SwiftUI
import XianqiUI

private struct Library: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        XianqiHostKt.xianqiViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

@main
struct XianqiApp: App {
    var body: some Scene {
        WindowGroup {
            Library().ignoresSafeArea()
        }
    }
}
