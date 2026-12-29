import Foundation

enum AppGroup {
    #if TARA_TEST
    static let id = "group.de.kjell.zencompanion.test"
    #else
    static let id = "group.de.kjell.zencompanion"
    #endif
    static let defaults = UserDefaults(suiteName: id) ?? .standard

    static var container: URL {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: id)
            ?? FileManager.default.temporaryDirectory
    }
}
