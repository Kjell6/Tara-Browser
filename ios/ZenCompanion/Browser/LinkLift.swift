import SwiftUI
import UIKit
import WebKit

/// A pressed link as a piece of its page: what a preview grows out of, and
/// shrinks back into.
struct LinkLift {
    /// The link's own lines on `fill`, `padding` wider on every side.
    let image: UIImage
    /// Where `image` sits, in window coordinates.
    let frame: CGRect
    /// The page's colour around the link.
    let fill: UIColor
    /// The lines the link takes up, in `frame`'s own space.
    let lines: [CGRect]
    /// The raised plate's rows: it follows the link's text, line by line.
    var rows: [CGRect] { LinkOutline.rows(of: lines, in: frame.size) }
    /// Whether the page is one plain colour around the link, so its place can
    /// be left empty without showing.
    let isOnPlainColor: Bool
    /// The window at the time. After a rotation the link is elsewhere.
    let windowSize: CGSize

    static let padding: CGFloat = 8
    static let cornerRadius: CGFloat = 8

    /// How much bigger the lifted link is: a few points, whatever its size.
    var liftScale: CGFloat {
        1 + min(0.05, 14 / max(frame.width, frame.height, 1))
    }

    /// `frame` as the lifted link has it.
    var liftedFrame: CGRect {
        let grow = liftScale - 1
        return frame.insetBy(dx: -frame.width * grow / 2, dy: -frame.height * grow / 2)
    }

    /// Finds the link to `url` at `point` in the page and takes its picture.
    /// WebKit takes a finger just beside a link, or between two of its lines,
    /// for the link, so the search reaches as far. Nil when
    /// the page does not say where it is, as for a link in another site's frame.
    @MainActor
    static func capture(_ url: URL, at point: CGPoint, in webView: WKWebView) async -> LinkLift? {
        let zoom = webView.scrollView.zoomScale
        let offset = webView.scrollView.contentOffset
        guard zoom > 0, let window = webView.window else { return nil }
        let result = try? await webView.callAsyncJavaScript(
            linesScript,
            arguments: [
                "x": (point.x + offset.x) / zoom,
                "y": (point.y + offset.y) / zoom,
                "reach": 1 / zoom,
                "url": url.absoluteString
            ],
            contentWorld: .defaultClient
        )
        guard let raw = result as? [[Double]], webView.scrollView.contentOffset == offset else { return nil }
        let visible = webView.bounds
        let lines = raw.compactMap { line -> CGRect? in
            guard line.count == 4 else { return nil }
            let rect = CGRect(
                x: line[0] * zoom - offset.x, y: line[1] * zoom - offset.y,
                width: line[2] * zoom, height: line[3] * zoom
            ).intersection(visible)
            return rect.isNull || rect.width < 1 || rect.height < 1 ? nil : rect
        }
        let union = lines.reduce(CGRect.null) { $0.union($1) }
        guard !union.isNull, union.insetBy(dx: -24, dy: -24).contains(point) else { return nil }
        let frame = union.insetBy(dx: -padding, dy: -padding).intersection(visible).integral

        let configuration = WKSnapshotConfiguration()
        configuration.rect = frame
        configuration.afterScreenUpdates = false
        guard let picture = try? await webView.takeSnapshot(configuration: configuration),
              webView.scrollView.contentOffset == offset, webView.window === window else { return nil }

        let edge = edgeColor(of: picture)
        let fill = edge ?? webView.underPageBackgroundColor ?? .systemBackground
        let local = lines.map { $0.offsetBy(dx: -frame.minX, dy: -frame.minY) }
        let bounds = CGRect(origin: .zero, size: frame.size)
        let format = UIGraphicsImageRendererFormat()
        format.scale = window.screen.scale
        let image = UIGraphicsImageRenderer(size: frame.size, format: format).image { context in
            fill.setFill()
            context.fill(bounds)
            // Only the link itself: the words before and after it in the same
            // line stay on the page.
            if edge != nil {
                context.cgContext.clip(to: local.map { $0.insetBy(dx: -1, dy: -2) })
            }
            picture.draw(in: bounds)
        }
        return LinkLift(
            image: image,
            frame: webView.convert(frame, to: nil),
            fill: fill,
            lines: local,
            isOnPlainColor: edge != nil,
            windowSize: window.bounds.size
        )
    }

    /// The one colour along a picture's edge, or nil when there is none: a
    /// photo or a gradient behind the link. Neighbouring words may cross it.
    static func edgeColor(of image: UIImage) -> UIColor? {
        let side = 48
        var pixels = [UInt8](repeating: 0, count: side * side * 4)
        guard let source = image.cgImage,
              let context = CGContext(
                data: &pixels, width: side, height: side, bitsPerComponent: 8, bytesPerRow: side * 4,
                space: CGColorSpace(name: CGColorSpace.sRGB)!,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
              ) else { return nil }
        context.interpolationQuality = .none
        context.draw(source, in: CGRect(x: 0, y: 0, width: side, height: side))
        var counts: [Int: Int] = [:]
        var total = 0
        for row in 0..<side {
            for column in 0..<side where row == 0 || column == 0 || row == side - 1 || column == side - 1 {
                let index = (row * side + column) * 4
                let color = Int(pixels[index]) << 16 | Int(pixels[index + 1]) << 8 | Int(pixels[index + 2])
                counts[color, default: 0] += 1
                total += 1
            }
        }
        guard let (color, count) = counts.max(by: { $0.value < $1.value }), count * 2 > total else { return nil }
        return UIColor(
            red: CGFloat(color >> 16 & 255) / 255,
            green: CGFloat(color >> 8 & 255) / 255,
            blue: CGFloat(color & 255) / 255,
            alpha: 1
        )
    }

    /// The lines of the link at a point of the document, in the document's
    /// own coordinates. A link around blocks (a card with a picture) has no
    /// useful lines of its own, so the box around its contents counts there.
    private static let linesScript = """
    let px = x - window.scrollX, py = y - window.scrollY, link = null;
    for (const [dx, dy] of [[0, 0], [0, -6], [0, 6], [-6, 0], [6, 0], [0, -14], [0, 14], [-14, 0], [14, 0]]) {
        const hit = document.elementFromPoint(px + dx * reach, py + dy * reach);
        const near = hit && hit.closest('a[href]');
        if (!near || near.href !== url) continue;
        link = near;
        px += dx * reach;
        py += dy * reach;
        break;
    }
    if (!link) return null;
    const box = r => [r.left, r.top, r.width, r.height];
    const seen = r => r[2] > 0 && r[3] > 0;
    const holds = r => px >= r[0] - 4 && px <= r[0] + r[2] + 4 && py >= r[1] - 4 && py <= r[1] + r[3] + 4;
    let lines = Array.from(link.getClientRects(), box).filter(seen);
    const inner = Array.from(link.querySelectorAll('*')).slice(0, 60)
        .map(e => box(e.getBoundingClientRect())).filter(seen);
    const line = Math.max(0, ...lines.map(r => r[3]));
    if (inner.length && (!lines.some(holds) || inner.some(r => r[3] > 2 * line))) {
        const all = lines.concat(inner);
        const left = Math.min(...all.map(r => r[0])), top = Math.min(...all.map(r => r[1]));
        lines = [[
            left, top,
            Math.max(...all.map(r => r[0] + r[2])) - left, Math.max(...all.map(r => r[1] + r[3])) - top
        ]];
    }
    return lines.slice(0, 80).map(r => [r[0] + window.scrollX, r[1] + window.scrollY, r[2], r[3]]);
    """
}

/// The shape around a link's text: one rounded plate that follows its lines, or
/// several where the lines do not lie under each other.
enum LinkOutline {
    /// How far the plate reaches past the text.
    static let reach = CGSize(width: 6, height: 4)

    /// One rectangle per line of text, top to bottom, inside `size`.
    static func rows(of lines: [CGRect], in size: CGSize) -> [CGRect] {
        var rows: [CGRect] = []
        for line in lines.sorted(by: { $0.minY < $1.minY }) {
            if let last = rows.last,
               min(last.maxY, line.maxY) - max(last.minY, line.minY) > min(last.height, line.height) / 2 {
                rows[rows.count - 1] = last.union(line)
            } else {
                rows.append(line)
            }
        }
        let bounds = CGRect(origin: .zero, size: size)
        return rows
            .map { $0.insetBy(dx: -reach.width, dy: -reach.height).intersection(bounds) }
            .filter { !$0.isEmpty }
    }

    /// The rows on their way from the link to the whole of `size`, at `spread`
    /// 0 to 1. Each widens to the full width, the first up and the last down.
    static func spread(_ rows: [CGRect], over size: CGSize, by spread: CGFloat) -> [CGRect] {
        rows.indices.map { index in
            let row = rows[index]
            let top = index == 0 ? 0 : (rows[index - 1].maxY + row.minY) / 2
            let bottom = index == rows.count - 1 ? size.height : (row.maxY + rows[index + 1].minY) / 2
            let minX = row.minX * (1 - spread)
            let minY = row.minY + (top - row.minY) * spread
            let maxX = row.maxX + (size.width - row.maxX) * spread
            let maxY = row.maxY + (bottom - row.maxY) * spread
            return CGRect(x: minX, y: minY, width: max(0, maxX - minX), height: max(0, maxY - minY))
        }
    }

    /// Rows that lie under each other become one shape, with its inner corners
    /// round too. The others stay apart.
    static func path(rows: [CGRect], corner: CGFloat) -> Path {
        var path = Path()
        var group: [CGRect] = []
        for row in rows {
            if let last = group.last, min(last.maxX, row.maxX) - max(last.minX, row.minX) <= corner {
                add(group, to: &path, corner: corner)
                group = []
            }
            group.append(row)
        }
        add(group, to: &path, corner: corner)
        return path
    }

    private static func add(_ group: [CGRect], to path: inout Path, corner: CGFloat) {
        guard let first = group.first, let last = group.last else { return }
        // Down the right side, back up the left one.
        var right = [CGPoint(x: first.maxX, y: first.minY)]
        var left = [CGPoint(x: first.minX, y: first.minY)]
        for (upper, lower) in zip(group, group.dropFirst()) {
            let seam = (upper.maxY + lower.minY) / 2
            right += [CGPoint(x: upper.maxX, y: seam), CGPoint(x: lower.maxX, y: seam)]
            left += [CGPoint(x: upper.minX, y: seam), CGPoint(x: lower.minX, y: seam)]
        }
        right.append(CGPoint(x: last.maxX, y: last.maxY))
        left.append(CGPoint(x: last.minX, y: last.maxY))
        round(right + left.reversed(), in: &path, corner: corner)
    }

    private static func round(_ points: [CGPoint], in path: inout Path, corner: CGFloat) {
        var corners: [CGPoint] = []
        for point in points where corners.last.map({ hypot($0.x - point.x, $0.y - point.y) > 0.5 }) ?? true {
            corners.append(point)
        }
        guard corners.count > 2 else { return }
        for index in corners.indices {
            let point = corners[index]
            let before = corners[(index + corners.count - 1) % corners.count]
            let after = corners[(index + 1) % corners.count]
            let toBefore = hypot(before.x - point.x, before.y - point.y)
            let toAfter = hypot(after.x - point.x, after.y - point.y)
            guard toBefore > 0, toAfter > 0 else { continue }
            let radius = min(corner, toBefore / 2, toAfter / 2)
            func along(_ end: CGPoint, _ length: CGFloat, _ distance: CGFloat) -> CGPoint {
                CGPoint(
                    x: point.x + (end.x - point.x) / length * distance,
                    y: point.y + (end.y - point.y) / length * distance
                )
            }
            let start = along(before, toBefore, radius)
            if index == 0 { path.move(to: start) } else { path.addLine(to: start) }
            // A quarter circle as a curve.
            path.addCurve(
                to: along(after, toAfter, radius),
                control1: along(before, toBefore, radius * 0.448),
                control2: along(after, toAfter, radius * 0.448)
            )
        }
        path.closeSubpath()
    }
}

/// The lifted link over the page: the empty place it left, and the link on a
/// raised plate above it.
@MainActor
final class LinkLiftView: UIView {
    let lift: LinkLift
    private let plate = UIView()

    init(lift: LinkLift, in page: UIView) {
        self.lift = lift
        super.init(frame: page.convert(lift.frame, from: nil))
        isUserInteractionEnabled = false
        accessibilityElementsHidden = true
        if lift.isOnPlainColor {
            for line in lift.lines {
                let gap = UIView(frame: line.insetBy(dx: -1, dy: -2).intersection(bounds))
                gap.backgroundColor = lift.fill
                addSubview(gap)
            }
        }
        plate.frame = bounds
        plate.layer.shadowColor = UIColor.black.cgColor
        plate.layer.shadowRadius = 10
        plate.layer.shadowOffset = CGSize(width: 0, height: 5)
        plate.layer.shadowOpacity = 0
        let outline = LinkOutline.path(rows: lift.rows, corner: LinkLift.cornerRadius).cgPath
        plate.layer.shadowPath = outline
        let picture = UIImageView(image: lift.image)
        picture.frame = bounds
        let shape = CAShapeLayer()
        shape.path = outline
        picture.layer.mask = shape
        plate.addSubview(picture)
        addSubview(plate)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    func liftUp(over duration: TimeInterval) {
        UIView.animate(withDuration: duration, delay: 0, options: [.curveEaseInOut]) {
            self.plate.transform = CGAffineTransform(scaleX: self.lift.liftScale, y: self.lift.liftScale)
            self.plate.layer.shadowOpacity = 0.3
        }
    }

    /// Back onto the page, and gone.
    func layDown() {
        UIView.animate(withDuration: 0.18, delay: 0, options: [.curveEaseOut, .beginFromCurrentState]) {
            self.plate.transform = .identity
            self.plate.layer.shadowOpacity = 0
        } completion: { _ in
            self.removeFromSuperview()
        }
    }

    /// The preview's card starts exactly over the plate and carries on from
    /// there, so only the empty place stays. The plate goes a moment later,
    /// once the card has been drawn over it.
    func handOver() {
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.07) { self.plate.isHidden = true }
    }
}
