import SwiftUI
import UniformTypeIdentifiers
import XianqiUI

private struct Library: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        XianqiHostSingleton.shared.viewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

@main
struct XianqiApp: App {
    @StateObject private var host = XianqiHostSingleton.shared

    var body: some Scene {
        WindowGroup {
            Library().ignoresSafeArea()
                .fileImporter(isPresented: $host.picking, allowedContentTypes: [.audio],
                              allowsMultipleSelection: true) { result in
                    switch result {
                    case .success(let files): host.add(files)
                    case .failure: host.pickerFailed()
                    }
                }
        }
    }
}
