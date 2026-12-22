import AVFoundation
import ImageIO
import PhotosUI
import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// The search engines that take a picture instead of words. The others have no
/// upload, so they offer no image search at all.
enum ImageSearchEngine: String, CaseIterable {
    case google
    case bing

    /// The search engine with this id as an image search, nil when it takes no
    /// pictures.
    init?(engineID: String) {
        self.init(rawValue: engineID)
    }

    /// What the address field offers: nothing until the reader turned image
    /// search on, and nothing with an engine that takes no pictures.
    @MainActor
    static func offered(
        engineID: String,
        preferences: PreferencesStoring = AppServices.preferences
    ) -> ImageSearchEngine? {
        guard preferences.bool(PreferenceKeys.imageSearch, scope: .standard) else { return nil }
        return ImageSearchEngine(engineID: engineID)
    }

    /// Where the engine's own page posts a picture.
    var uploadURL: URL {
        switch self {
        case .google:
            URL(string: "https://lens.google.com/v3/upload?ep=ccm&s=&st=1")!
        case .bing:
            URL(string: "https://www.bing.com/images/search?view=detailv2&iss=sbiupload&FORM=SBIHMP&sbisrc=ImgPicker")!
        }
    }
}

/// One picture on its way to a search engine. The tab posts it itself, like a
/// form on the engine's page, so the result belongs to the tab's own cookies
/// and a private tab stays private.
struct ImageSearch {
    let engine: ImageSearchEngine
    let jpeg: Data

    var url: URL { engine.uploadURL }

    func request(boundary: String = "TaraImage-\(UUID().uuidString)") -> URLRequest {
        var body = Data()
        body.append(Data("--\(boundary)\r\n".utf8))
        switch engine {
        case .google:
            body.append(Data("Content-Disposition: form-data; name=\"encoded_image\"; filename=\"image.jpg\"\r\n".utf8))
            body.append(Data("Content-Type: image/jpeg\r\n\r\n".utf8))
            body.append(jpeg)
        case .bing:
            // Bing's page sends the picture as base64 text.
            body.append(Data("Content-Disposition: form-data; name=\"imageBin\"\r\n\r\n".utf8))
            body.append(jpeg.base64EncodedData())
        }
        body.append(Data("\r\n--\(boundary)--\r\n".utf8))
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        request.httpBody = body
        return request
    }

    // MARK: - Preparing the picture

    /// Enough for an engine to recognise what is shown, small enough to send
    /// over a slow connection.
    static let maxSide = 1200

    /// A fresh JPEG of the picture, upright and scaled down. Only pixels are
    /// carried over: the place and the camera a photo names stay on the phone.
    static func jpeg(from data: Data) -> Data? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, [
                kCGImageSourceCreateThumbnailFromImageAlways: true,
                kCGImageSourceCreateThumbnailWithTransform: true,
                kCGImageSourceThumbnailMaxPixelSize: maxSide
              ] as CFDictionary)
        else { return nil }
        return jpeg(from: UIImage(cgImage: image))
    }

    static func jpeg(from image: UIImage) -> Data? {
        let pixels = CGSize(width: image.size.width * image.scale, height: image.size.height * image.scale)
        let longest = max(pixels.width, pixels.height)
        guard longest > 0 else { return nil }
        let factor = min(1, CGFloat(maxSide) / longest)
        let size = CGSize(
            width: max(1, (pixels.width * factor).rounded()),
            height: max(1, (pixels.height * factor).rounded())
        )
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        format.preferredRange = .standard
        return UIGraphicsImageRenderer(size: size, format: format).jpegData(withCompressionQuality: 0.85) { context in
            // JPEG has no transparency, and a cut-out reads best on white.
            UIColor.white.setFill()
            context.fill(CGRect(origin: .zero, size: size))
            image.draw(in: CGRect(origin: .zero, size: size))
        }
    }
}

/// Where the picture comes from.
enum ImageSearchSource {
    case library
    case camera
    case pasteboard
}

/// The address field's picture button with its menu.
///
/// SwiftUI takes the tap and UIKit shows the menu. A `Menu`, or any UIKit view
/// that takes its own touches, keeps its touch area where the field had been
/// when a new page turns private and the field moves: the tap then went to the
/// private button beside it.
struct ImageSearchButton: View {
    var ink: Color
    var onPick: (ImageSearchSource) -> Void

    @State private var menu = ImageSearchMenuButton.Handle()

    var body: some View {
        if #available(iOS 17.4, *) {
            Button { menu.button?.performPrimaryAction() } label: {
                ImageSearchMenuButton(ink: ink, onPick: onPick, handle: menu)
                    .allowsHitTesting(false)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        } else {
            ImageSearchMenuButton(ink: ink, onPick: onPick, handle: menu)
        }
    }
}

/// UIKit's own `UIButton` with a menu, opened through [handle].
private struct ImageSearchMenuButton: UIViewRepresentable {
    final class Handle {
        weak var button: UIButton?
    }

    var ink: Color
    var onPick: (ImageSearchSource) -> Void
    var handle: Handle

    final class Coordinator {
        var onPick: (ImageSearchSource) -> Void = { _ in }
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> UIButton {
        var configuration = UIButton.Configuration.plain()
        configuration.image = UIImage(systemName: "photo.badge.magnifyingglass")
        configuration.preferredSymbolConfigurationForImage = UIImage.SymbolConfiguration(
            pointSize: 17, weight: .semibold, scale: .medium
        )
        configuration.contentInsets = .zero
        let button = UIButton(configuration: configuration)
        button.showsMenuAsPrimaryAction = true
        button.preferredMenuElementOrder = .fixed
        for axis in [NSLayoutConstraint.Axis.horizontal, .vertical] {
            button.setContentHuggingPriority(.defaultLow, for: axis)
            button.setContentCompressionResistancePriority(.defaultLow, for: axis)
        }
        button.accessibilityLabel = String(localized: "browser.image_search")
        let coordinator = context.coordinator
        // Built each time it opens: what the clipboard holds changes.
        button.menu = UIMenu(children: [
            UIDeferredMenuElement.uncached { [weak coordinator] provide in
                provide(Self.actions { coordinator?.onPick($0) })
            }
        ])
        update(button, context: context)
        return button
    }

    func updateUIView(_ button: UIButton, context: Context) {
        update(button, context: context)
    }

    private func update(_ button: UIButton, context: Context) {
        handle.button = button
        context.coordinator.onPick = onPick
        button.configuration?.baseForegroundColor = UIColor(ink).withAlphaComponent(0.4)
        button.tintColor = UIColor(ink)
    }

    private static func actions(_ pick: @escaping (ImageSearchSource) -> Void) -> [UIAction] {
        func action(_ title: String, _ symbol: String, _ source: ImageSearchSource) -> UIAction {
            UIAction(title: title, image: UIImage(systemName: symbol)) { _ in pick(source) }
        }
        var actions = [action(String(localized: "browser.image_search.library"), "photo.on.rectangle", .library)]
        if ImageSearchPicker.hasCamera {
            actions.append(action(String(localized: "browser.image_search.camera"), "camera", .camera))
        }
        // Asking whether there is an image shows no paste question.
        if UIPasteboard.general.hasImages {
            actions.append(action(String(localized: "browser.image_search.paste"), "doc.on.clipboard", .pasteboard))
        }
        return actions
    }
}

/// Gets a picture from the system's own screens. The photo picker runs outside
/// the app, so no access to the library is asked for.
@MainActor
final class ImageSearchPicker: NSObject {
    enum Outcome {
        case picked(Data)
        case cancelled
        case failed
        /// The camera is turned off for the whole app.
        case cameraOff
    }

    static var hasCamera: Bool { UIImagePickerController.isSourceTypeAvailable(.camera) }

    private var continuation: CheckedContinuation<Outcome, Never>?

    static func pick(from source: ImageSearchSource) async -> Outcome {
        let picker = ImageSearchPicker()
        return await picker.run(source)
    }

    private func run(_ source: ImageSearchSource) async -> Outcome {
        switch source {
        case .pasteboard:
            guard let image = UIPasteboard.general.image else { return .failed }
            return ImageSearch.jpeg(from: image).map(Outcome.picked) ?? .failed
        case .camera:
            guard Self.hasCamera else { return .failed }
            guard await AVCaptureDevice.requestAccess(for: .video) else { return .cameraOff }
            let camera = UIImagePickerController()
            camera.sourceType = .camera
            // Over the browser, not in its place: taken off the screen, the
            // browser would end its session and the search with it.
            camera.modalPresentationStyle = .overFullScreen
            camera.delegate = self
            return await show(camera)
        case .library:
            var configuration = PHPickerConfiguration()
            configuration.filter = .images
            configuration.selectionLimit = 1
            configuration.preferredAssetRepresentationMode = .current
            let library = PHPickerViewController(configuration: configuration)
            library.delegate = self
            return await show(library)
        }
    }

    private func show(_ controller: UIViewController) async -> Outcome {
        guard let presenter = BrowserDownloads.topViewController() else { return .failed }
        return await withCheckedContinuation { continuation in
            self.continuation = continuation
            presenter.present(controller, animated: true)
            controller.presentationController?.delegate = self
        }
    }

    private func finish(_ outcome: Outcome) {
        continuation?.resume(returning: outcome)
        continuation = nil
    }
}

extension ImageSearchPicker: PHPickerViewControllerDelegate {
    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        guard let provider = results.first?.itemProvider else {
            picker.dismiss(animated: true) { self.finish(.cancelled) }
            return
        }
        picker.dismiss(animated: true)
        provider.loadDataRepresentation(forTypeIdentifier: UTType.image.identifier) { data, _ in
            let jpeg = data.flatMap(ImageSearch.jpeg(from:))
            Task { @MainActor in self.finish(jpeg.map(Outcome.picked) ?? .failed) }
        }
    }
}

extension ImageSearchPicker: UIImagePickerControllerDelegate, UINavigationControllerDelegate {
    func imagePickerController(
        _ picker: UIImagePickerController,
        didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]
    ) {
        let jpeg = (info[.originalImage] as? UIImage).flatMap(ImageSearch.jpeg(from:))
        picker.dismiss(animated: true)
        finish(jpeg.map(Outcome.picked) ?? .failed)
    }

    func imagePickerControllerDidCancel(_ picker: UIImagePickerController) {
        picker.dismiss(animated: true) { self.finish(.cancelled) }
    }
}

extension ImageSearchPicker: UIAdaptivePresentationControllerDelegate {
    /// Swiped away: the picker itself does not always say so.
    func presentationControllerDidDismiss(_ presentationController: UIPresentationController) {
        finish(.cancelled)
    }
}
