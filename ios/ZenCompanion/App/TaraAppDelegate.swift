import UIKit

/// What SwiftUI's app leaves to UIKit: the orientation during the onboarding
/// and the hardware keyboard's shortcuts.
final class TaraAppDelegate: UIResponder, UIApplicationDelegate {
    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        OrientationLock.mask
    }

    override func buildMenu(with builder: UIMenuBuilder) {
        super.buildMenu(with: builder)
        KeyboardShortcutMenu.build(with: builder)
    }

    /// The app delegate ends every responder chain, so a shortcut arrives here
    /// whatever has the focus, and also when nothing has.
    @objc func taraKeyboardShortcut(_ sender: UICommand) {
        guard let shortcut = KeyboardShortcut(sender) else { return }
        KeyboardShortcutTarget.shared.perform(shortcut)
    }

    override func canPerformAction(_ action: Selector, withSender sender: Any?) -> Bool {
        // A key nobody here has a use for goes on to the page.
        if action == #selector(taraKeyboardShortcut(_:)), let command = sender as? UICommand,
           let shortcut = KeyboardShortcut(command) {
            return KeyboardShortcutTarget.shared.offers(shortcut)
        }
        return super.canPerformAction(action, withSender: sender)
    }
}
