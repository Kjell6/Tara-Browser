import SwiftUI
import UIKit

/// What a hardware keyboard can ask the browser for. The keys are the ones
/// Safari, Chrome and Firefox have on the iPad, and Zen on the desktop.
///
/// Android port: `KeyboardShortcut` in `ui/browser/KeyboardShortcuts.kt`.
enum KeyboardShortcut: String, CaseIterable {
    case newTab, newPrivateTab, reopenTab, closeTab
    case nextTab, previousTab, tabSwitcher
    case editAddress, reload, hardReload, back, forward
    case find, print, history, copyLink
    /// Ends what lies over the page: the address, the menu, the tab switcher.
    case cancel

    struct Keys: Equatable {
        let input: String
        let modifiers: UIKeyModifierFlags

        init(_ input: String, _ modifiers: UIKeyModifierFlags = .command) {
            self.input = input
            self.modifiers = modifiers
        }
    }

    /// The first ones are shown in the menu, the others work as well.
    var keys: [Keys] {
        switch self {
        case .newTab: [Keys("t")]
        // Safari's, then Zen's.
        case .newPrivateTab: [Keys("n", [.command, .shift]), Keys("p", [.command, .shift])]
        case .reopenTab: [Keys("t", [.command, .shift])]
        case .closeTab: [Keys("w")]
        case .nextTab: [Keys("\t", .control)]
        case .previousTab: [Keys("\t", [.control, .shift])]
        case .tabSwitcher: [Keys("\\", [.command, .shift])]
        case .editAddress: [Keys("l")]
        case .reload: [Keys("r")]
        case .hardReload: [Keys("r", [.command, .shift])]
        case .back: [Keys("["), Keys(UIKeyCommand.inputLeftArrow)]
        case .forward: [Keys("]"), Keys(UIKeyCommand.inputRightArrow)]
        case .find: [Keys("f")]
        case .print: [Keys("p")]
        case .history: [Keys("y")]
        case .copyLink: [Keys("c", [.command, .shift])]
        case .cancel: [Keys(UIKeyCommand.inputEscape, [])]
        }
    }

    var title: String {
        switch self {
        case .newTab: "New Tab"
        case .newPrivateTab: "New Private Tab"
        case .reopenTab: "Reopen Closed Tab"
        case .closeTab: "Close Tab"
        case .nextTab: "Switch Tab"
        case .previousTab: "Switch Tab Backward"
        case .tabSwitcher: "Show All Tabs"
        case .editAddress: "Edit Address"
        case .reload: "Reload Page"
        case .hardReload: "Reload Without Cache"
        case .back: "Back"
        case .forward: "Forward"
        case .find: "Find on Page"
        case .print: "Print"
        case .history: "Show History"
        case .copyLink: "Copy Link"
        case .cancel: "Cancel"
        }
    }

    /// The system moves the focus with Tab; here it switches tabs. ⌘ and an
    /// arrow stay with a text field being typed in, which moves its caret.
    private var beatsSystem: Bool { self == .nextTab || self == .previousTab }

    @MainActor
    fileprivate var commands: [UIKeyCommand] {
        keys.enumerated().map { index, keys in
            let command = UIKeyCommand(
                title: title,
                action: #selector(TaraAppDelegate.taraKeyboardShortcut(_:)),
                input: keys.input,
                modifierFlags: keys.modifiers,
                // Two entries with the same action need to tell themselves apart.
                propertyList: [rawValue, String(index)],
                attributes: index > 0 || self == .cancel ? .hidden : []
            )
            command.wantsPriorityOverSystemBehavior = beatsSystem
            // Held down, only switching goes on: ⌘W must not empty the browser.
            if #available(iOS 26.0, *) { command.repeatBehavior = beatsSystem ? .repeatable : .nonRepeatable }
            return command
        }
    }

    init?(_ command: UICommand) {
        guard let name = (command.propertyList as? [String])?.first else { return nil }
        self.init(rawValue: name)
    }
}

/// Puts the shortcuts into the iPad's menu bar, which is also the list that
/// shows while ⌘ is held.
@MainActor
enum KeyboardShortcutMenu {
    static func build(with builder: UIMenuBuilder) {
        guard builder.system == .main else { return }
        // The app has one window, and its pages are no documents.
        for menu in [UIMenu.Identifier.newScene, .openRecent, .document, .close, .print] { builder.remove(menu: menu) }

        func section(_ shortcuts: [KeyboardShortcut]) -> UIMenu {
            UIMenu(options: .displayInline, children: shortcuts.flatMap(\.commands))
        }
        builder.insertChild(section([.print]), atStartOfMenu: .file)
        builder.insertChild(section([.closeTab, .reopenTab]), atStartOfMenu: .file)
        builder.insertChild(section([.newTab, .newPrivateTab, .editAddress]), atStartOfMenu: .file)

        // The system's own Find, where there is one, asks the focused view.
        builder.remove(menu: .find)
        builder.insertChild(section([.find, .copyLink]), atEndOfMenu: .edit)

        builder.insertChild(section([.nextTab, .previousTab, .tabSwitcher]), atStartOfMenu: .view)
        builder.insertChild(section([.reload, .hardReload, .cancel]), atStartOfMenu: .view)
        builder.insertSibling(
            UIMenu(title: "History", children: [section([.back, .forward]), section([.history])]),
            afterMenu: .view
        )
    }
}

/// The browser that answers the shortcuts: the one on screen, or the one in
/// the link sheet above it.
@MainActor
final class KeyboardShortcutTarget {
    static let shared = KeyboardShortcutTarget()

    private var views: [Weak] = []
    private struct Weak { weak var view: KeyboardShortcutView? }

    fileprivate func add(_ view: KeyboardShortcutView) {
        views.removeAll { $0.view == nil || $0.view === view }
        views.append(Weak(view: view))
    }

    private var front: KeyboardShortcutView? { views.last { $0.view?.window != nil }?.view }

    func offers(_ shortcut: KeyboardShortcut) -> Bool {
        guard let front, !front.isCovered else { return false }
        return front.offers(shortcut)
    }

    func perform(_ shortcut: KeyboardShortcut) {
        guard offers(shortcut) else { return }
        front?.perform(shortcut)
    }
}

/// The browser's end of the shortcuts: an unseen view behind it. While the tab
/// switcher is up it has the keyboard focus, for the arrow keys.
struct KeyboardShortcutReceiver: UIViewRepresentable {
    /// The tab switcher is up, with nothing above it.
    var takesArrows: Bool
    var offers: (KeyboardShortcut) -> Bool
    var perform: (KeyboardShortcut) -> Void
    var onSwitcherKey: (TabSwitcherKey) -> Void

    func makeUIView(context: Context) -> KeyboardShortcutView {
        let view = KeyboardShortcutView()
        view.isUserInteractionEnabled = false
        view.isAccessibilityElement = false
        return view
    }

    func updateUIView(_ view: KeyboardShortcutView, context: Context) {
        view.offers = offers
        view.perform = perform
        view.onSwitcherKey = onSwitcherKey
        view.takesArrows = takesArrows
    }
}

final class KeyboardShortcutView: UIView {
    fileprivate(set) var offers: (KeyboardShortcut) -> Bool = { _ in false }
    fileprivate(set) var perform: (KeyboardShortcut) -> Void = { _ in }
    fileprivate var onSwitcherKey: (TabSwitcherKey) -> Void = { _ in }
    fileprivate var takesArrows = false {
        didSet {
            guard takesArrows != oldValue else { return }
            // Outside SwiftUI's update, which asks for the focus itself.
            DispatchQueue.main.async { [weak self] in self?.followFocus() }
        }
    }

    override var canBecomeFirstResponder: Bool { takesArrows }

    override func didMoveToWindow() {
        super.didMoveToWindow()
        if window != nil { KeyboardShortcutTarget.shared.add(self) }
        followFocus()
    }

    private func followFocus() {
        guard window != nil else { return }
        if takesArrows {
            if !isFirstResponder { becomeFirstResponder() }
        } else if isFirstResponder {
            resignFirstResponder()
        }
    }

    /// A sheet, an alert or a menu lies over the browser.
    fileprivate var isCovered: Bool {
        var responder: UIResponder? = self
        while let next = responder?.next {
            if let controller = next as? UIViewController { return controller.presentedViewController != nil }
            responder = next
        }
        return false
    }

    override var keyCommands: [UIKeyCommand]? {
        guard takesArrows else { return nil }
        return TabSwitcherKey.allCases.map { key in
            let command = UIKeyCommand(input: key.input, modifierFlags: [], action: #selector(switcherKey(_:)))
            command.wantsPriorityOverSystemBehavior = true
            return command
        }
    }

    @objc private func switcherKey(_ sender: UIKeyCommand) {
        guard let key = TabSwitcherKey.allCases.first(where: { $0.input == sender.input }) else { return }
        onSwitcherKey(key)
    }
}

/// The keys that pick a card in the tab switcher.
enum TabSwitcherKey: CaseIterable {
    case left, right, up, down, open

    var input: String {
        switch self {
        case .left: UIKeyCommand.inputLeftArrow
        case .right: UIKeyCommand.inputRightArrow
        case .up: UIKeyCommand.inputUpArrow
        case .down: UIKeyCommand.inputDownArrow
        case .open: "\r"
        }
    }

    /// The card an arrow leads to from the one at `index`. In the grid up and
    /// down go a row further; the deck has only one.
    func next(from index: Int, count: Int, columns: Int?) -> Int {
        let step: Int
        switch self {
        case .left: step = -1
        case .right: step = 1
        case .up: step = -(columns ?? 0)
        case .down: step = columns ?? 0
        case .open: step = 0
        }
        let target = index + step
        if target >= 0, target < count { return target }
        // The last row can be short: down still leads to its last card.
        if self == .down, let columns, (count - 1) / columns > index / columns { return count - 1 }
        return index
    }
}

/// The card the arrow keys marked in the tab switcher, and what the keyboard
/// asks of it.
@MainActor
@Observable
final class TabSwitcherSelection {
    enum Request: Equatable { case key(TabSwitcherKey), close, leaveGroup }

    var cardID: String?
    /// The latest request; its number tells two of the same kind apart.
    private(set) var request: (number: Int, what: Request) = (0, .close)

    func send(_ what: Request) { request = (request.number + 1, what) }
}
