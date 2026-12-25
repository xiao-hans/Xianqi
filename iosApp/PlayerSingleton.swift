import AVFoundation
import Combine
import CommonCrypto
import Foundation
import UIKit
import XianqiUI

/// Process-wide strict singleton owning the sole AVPlayer instance on iOS.
final class PlayerSingleton {
    static let shared = PlayerSingleton()

    let player: AVPlayer
    private(set) var creationCount: Int = 1

    private init() {
        let instance = AVPlayer()
        instance.automaticallyWaitsToMinimizeStalling = true
        self.player = instance
    }

    func configureAudioSession() throws {
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playback, mode: .default)
        try session.setActive(true)
    }

    func load(url: URL) {
        player.replaceCurrentItem(with: AVPlayerItem(url: url))
    }

    func load(item: AVPlayerItem) {
        player.replaceCurrentItem(with: item)
    }

    func play() {
        player.play()
    }

    func pause() {
        player.pause()
    }

    func seek(positionMs: Int64) {
        let target = CMTime(value: max(0, positionMs), timescale: 1000)
        player.seek(to: target)
    }

    func stop() {
        player.pause()
        player.replaceCurrentItem(with: nil)
    }
}

private let allowedFetchHosts: Set<String> = [
    "music.163.com",
    "search.kuwo.cn",
    "antiserver.kuwo.cn",
    "api.bilibili.com",
    "api.audius.co",
    "www.jiosaavn.com",
    "ccmixter.org",
]

private let allowedReferers: Set<String> = [
    "https://www.bilibili.com/",
    "https://ccmixter.org/",
]

private let audiusContentPathRegex = try? NSRegularExpression(
    pattern: "^/content/[A-Za-z0-9_-]{16,128}/(150x150|480x480|1000x1000)\\.(jpg|jpeg|png|webp)$",
    options: [.caseInsensitive]
)

private func isAllowedCoverHost(_ host: String) -> Bool {
    let h = host.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    guard !h.isEmpty else { return false }
    return h.hasSuffix(".music.126.net") ||
        h.hasSuffix(".kuwo.cn") ||
        h.hasSuffix(".hdslb.com") ||
        h.hasSuffix(".saavncdn.com") ||
        h.hasSuffix(".audius.co") ||
        h.hasSuffix(".audius.rocks") ||
        h.hasSuffix(".creatornode.audius.co") ||
        h.hasSuffix(".audius-content.xyz") ||
        h.hasSuffix(".audiusindex.org") ||
        h.hasSuffix(".open-audio-validator.com") ||
        h.hasSuffix(".figment.io") ||
        h.hasSuffix(".monophonic.digital") ||
        h.hasSuffix(".theblueprint.xyz") ||
        h.hasSuffix(".staked.cloud") ||
        h.hasSuffix(".altego.net") ||
        h.hasSuffix(".soundmaxx.xyz") ||
        h == "audius-nodes.com" ||
        h.hasSuffix(".audius-nodes.com") ||
        h.hasSuffix(".stuffisup.com")
}

private func isAudiusArtworkContentUrl(_ url: URL) -> Bool {
    guard url.query == nil, url.fragment == nil, let regex = audiusContentPathRegex else {
        return false
    }
    let path = url.path
    let range = NSRange(location: 0, length: path.utf16.count)
    return regex.firstMatch(in: path, options: [], range: range) != nil
}

private func isAllowedCoverUrl(_ url: URL, host: String) -> Bool {
    isAllowedCoverHost(host) || isAudiusArtworkContentUrl(url)
}

private final class XianqiNetDiskCache {
    static let shared = XianqiNetDiskCache()

    private let ioQueue = DispatchQueue(label: "com.xianqi.music.netcache", qos: .utility)
    private let coverDir: URL?
    private let lyricsDir: URL?
    private let maxCoverBytes: Int64 = 48 * 1024 * 1024
    private let maxLyricsBytes: Int64 = 12 * 1024 * 1024
    private let ttlSeconds: TimeInterval = 14 * 24 * 60 * 60

    private init() {
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first?
            .appendingPathComponent("xianqi_net_cache", isDirectory: true)
        coverDir = base?.appendingPathComponent("covers", isDirectory: true)
        lyricsDir = base?.appendingPathComponent("lyrics", isDirectory: true)
    }

    func readCover(url: String) -> Data? {
        guard let dir = coverDir else { return nil }
        return readFile(dir.appendingPathComponent("\(sha256(url)).img"))
    }

    func writeCover(url: String, data: Data) {
        guard let dir = coverDir, !data.isEmpty, data.count <= 1_500_000 else { return }
        ioQueue.async { [weak self] in
            self?.writeAtomic(dir: dir, name: "\(self?.sha256(url) ?? "").img", data: data, maxBytes: self?.maxCoverBytes ?? 0)
        }
    }

    func readLyrics(url: String) -> String? {
        guard let dir = lyricsDir,
              let data = readFile(dir.appendingPathComponent("\(sha256(url)).lrc")),
              let text = String(data: data, encoding: .utf8),
              !text.isEmpty else {
            return nil
        }
        return text
    }

    func writeLyrics(url: String, text: String) {
        guard let dir = lyricsDir,
              let data = text.data(using: .utf8),
              !data.isEmpty,
              data.count <= 256 * 1024 else { return }
        ioQueue.async { [weak self] in
            self?.writeAtomic(dir: dir, name: "\(self?.sha256(url) ?? "").lrc", data: data, maxBytes: self?.maxLyricsBytes ?? 0)
        }
    }

    private func readFile(_ file: URL) -> Data? {
        let fm = FileManager.default
        guard let attrs = try? fm.attributesOfItem(atPath: file.path),
              let modified = attrs[.modificationDate] as? Date else {
            return nil
        }
        if Date().timeIntervalSince(modified) > ttlSeconds {
            try? fm.removeItem(at: file)
            return nil
        }
        guard let data = try? Data(contentsOf: file), !data.isEmpty else {
            return nil
        }
        try? fm.setAttributes([.modificationDate: Date()], ofItemAtPath: file.path)
        return data
    }

    private func writeAtomic(dir: URL, name: String, data: Data, maxBytes: Int64) {
        guard !name.isEmpty, name != ".img", name != ".lrc" else { return }
        let fm = FileManager.default
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        let target = dir.appendingPathComponent(name)
        try? data.write(to: target, options: .atomic)
        try? fm.setAttributes([.modificationDate: Date()], ofItemAtPath: target.path)
        guard maxBytes > 0,
              let urls = try? fm.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.fileSizeKey, .contentModificationDateKey], options: .skipsHiddenFiles) else {
            return
        }
        var items: [(URL, Int64, Date)] = []
        var total: Int64 = 0
        for item in urls {
            let values = try? item.resourceValues(forKeys: [.fileSizeKey, .contentModificationDateKey])
            let size = Int64(values?.fileSize ?? 0)
            let mod = values?.contentModificationDate ?? Date.distantPast
            total += size
            items.append((item, size, mod))
        }
        guard total > maxBytes else { return }
        for (item, size, _) in items.sorted(by: { $0.2 < $1.2 }) {
            if (try? fm.removeItem(at: item)) != nil {
                total -= size
                if total <= maxBytes { break }
            }
        }
    }

    private func sha256(_ raw: String) -> String {
        let data = Data(raw.utf8)
        var digest = [UInt8](repeating: 0, count: Int(CC_SHA256_DIGEST_LENGTH))
        data.withUnsafeBytes { ptr in
            _ = CC_SHA256(ptr.baseAddress, CC_LONG(data.count), &digest)
        }
        return digest.map { String(format: "%02x", $0) }.joined()
    }
}

private let kuwoVipNoticePath = "/588957081.mp3"

private func isSafePublicHttpsUrl(_ url: URL) -> Bool {
    guard url.scheme?.lowercased() == "https",
          url.user == nil,
          url.password == nil,
          let rawHost = url.host?.lowercased(),
          !rawHost.isEmpty else {
        return false
    }
    if rawHost == "localhost" || rawHost.hasSuffix(".localhost") ||
        rawHost == "0.0.0.0" || rawHost == "::1" || rawHost == "[::1]" {
        return false
    }
    if rawHost.hasPrefix("127.") || rawHost.hasPrefix("10.") ||
        rawHost.hasPrefix("192.168.") || rawHost.hasPrefix("169.254.") {
        return false
    }
    if rawHost.hasPrefix("172.") {
        let parts = rawHost.split(separator: ".")
        if parts.count >= 2, let second = Int(parts[1]), (16...31).contains(second) {
            return false
        }
    }
    return true
}

private func sanitizeHeaders(_ raw: [String: String], forHost host: String?, allowCookie: Bool) -> [String: String] {
    var result: [String: String] = [:]
    for (key, value) in raw {
        let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { continue }
        switch key.lowercased() {
        case "user-agent":
            result["User-Agent"] = trimmed
        case "referer":
            if allowedReferers.contains(trimmed) {
                result["Referer"] = trimmed
            }
        case "cookie":
            if allowCookie && host == "api.bilibili.com" && trimmed.hasPrefix("buvid3=") {
                result["Cookie"] = trimmed
            }
        default:
            break
        }
    }
    return result
}

private final class XianqiNoRedirectDelegate: NSObject, URLSessionTaskDelegate {
    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}

/// Shared pooled URLSession routing streaming audio byte-range tasks to active loaders.
private final class XianqiStreamSessionHub: NSObject, URLSessionDataDelegate {
    private let queue: DispatchQueue
    private let operationQueue: OperationQueue
    private var session: URLSession?
    private var owners: [Int: XianqiStreamResourceLoader] = [:]

    init(queue: DispatchQueue) {
        self.queue = queue
        let opQueue = OperationQueue()
        opQueue.maxConcurrentOperationCount = 1
        opQueue.underlyingQueue = queue
        self.operationQueue = opQueue
        super.init()
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.httpMaximumConnectionsPerHost = 6
        config.httpShouldUsePipelining = false
        config.urlCache = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.timeoutIntervalForRequest = 15
        self.session = URLSession(configuration: config, delegate: self, delegateQueue: opQueue)
    }

    func startTask(for request: URLRequest, owner: XianqiStreamResourceLoader) -> URLSessionDataTask? {
        guard let session = session else { return nil }
        let task = session.dataTask(with: request)
        owners[task.taskIdentifier] = owner
        task.resume()
        return task
    }

    func cancelTasks(ids: Set<Int>) {
        guard !ids.isEmpty, let session = session else { return }
        for id in ids {
            owners.removeValue(forKey: id)
        }
        session.getAllTasks { activeTasks in
            for task in activeTasks where ids.contains(task.taskIdentifier) {
                task.cancel()
            }
        }
    }

    func urlSession(
        _ session: URLSession,
        dataTask: URLSessionDataTask,
        didReceive response: URLResponse,
        completionHandler: @escaping (URLSession.ResponseDisposition) -> Void
    ) {
        guard let owner = owners[dataTask.taskIdentifier] else {
            completionHandler(.cancel)
            return
        }
        owner.handleResponse(taskIdentifier: dataTask.taskIdentifier, response: response, completionHandler: completionHandler)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        owners[dataTask.taskIdentifier]?.handleData(taskIdentifier: dataTask.taskIdentifier, data: data)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let owner = owners.removeValue(forKey: task.taskIdentifier) else { return }
        owner.handleComplete(taskIdentifier: task.taskIdentifier, error: error)
    }
}

/// App-Store-safe custom resource loader injecting Referer/User-Agent without private AVFoundation keys.
private final class XianqiStreamResourceLoader: NSObject, AVAssetResourceLoaderDelegate {
    private let headers: [String: String]
    private let queue: DispatchQueue
    private let hub: XianqiStreamSessionHub
    private var tasks: [Int: AVAssetResourceLoadingRequest] = [:]
    private var cancelled = false

    init(headers: [String: String], queue: DispatchQueue, hub: XianqiStreamSessionHub) {
        self.headers = headers
        self.queue = queue
        self.hub = hub
        super.init()
    }

    func cancelAll() {
        queue.async { [weak self] in
            guard let self = self else { return }
            self.cancelled = true
            let taskIds = Set(self.tasks.keys)
            let pending = Array(self.tasks.values)
            self.tasks.removeAll()
            for req in pending where !req.isFinished && !req.isCancelled {
                req.finishLoading(with: NSError(domain: NSURLErrorDomain, code: NSURLErrorCancelled))
            }
            self.hub.cancelTasks(ids: taskIds)
        }
    }

    func resourceLoader(
        _ resourceLoader: AVAssetResourceLoader,
        shouldWaitForLoadingOfRequestedResource loadingRequest: AVAssetResourceLoadingRequest
    ) -> Bool {
        guard !cancelled,
              let customURL = loadingRequest.request.url,
              var components = URLComponents(url: customURL, resolvingAgainstBaseURL: false) else {
            return false
        }
        components.scheme = "https"
        guard let targetURL = components.url,
              isSafePublicHttpsUrl(targetURL),
              !targetURL.path.hasSuffix(kuwoVipNoticePath) else {
            return false
        }
        var request = URLRequest(url: targetURL)
        request.httpShouldHandleCookies = false
        for (k, v) in headers {
            request.setValue(v, forHTTPHeaderField: k)
        }
        if let dataRequest = loadingRequest.dataRequest {
            let startOffset = dataRequest.currentOffset > 0 ? dataRequest.currentOffset : dataRequest.requestedOffset
            if dataRequest.requestsAllDataToEndOfResource {
                request.setValue("bytes=\(startOffset)-", forHTTPHeaderField: "Range")
            } else if dataRequest.requestedLength > 0 {
                let endOffset = startOffset + Int64(dataRequest.requestedLength) - 1
                request.setValue("bytes=\(startOffset)-\(endOffset)", forHTTPHeaderField: "Range")
            }
        }
        guard let task = hub.startTask(for: request, owner: self) else { return false }
        tasks[task.taskIdentifier] = loadingRequest
        return true
    }

    func resourceLoader(
        _ resourceLoader: AVAssetResourceLoader,
        didCancel loadingRequest: AVAssetResourceLoadingRequest
    ) {
        if let entry = tasks.first(where: { $0.value === loadingRequest }) {
            tasks.removeValue(forKey: entry.key)
            hub.cancelTasks(ids: [entry.key])
        }
    }

    fileprivate func handleResponse(
        taskIdentifier: Int,
        response: URLResponse,
        completionHandler: @escaping (URLSession.ResponseDisposition) -> Void
    ) {
        guard let loadingRequest = tasks[taskIdentifier],
              let http = response as? HTTPURLResponse else {
            completionHandler(.cancel)
            return
        }
        let status = http.statusCode
        let mime = (http.mimeType ?? "").lowercased()
        let okMime = mime.hasPrefix("audio/") || mime == "application/octet-stream" || mime == "video/mp4"
        guard (status == 200 || status == 206) && okMime else {
            tasks.removeValue(forKey: taskIdentifier)
            let err = NSError(domain: "XianqiStream", code: status)
            if !loadingRequest.isFinished && !loadingRequest.isCancelled {
                loadingRequest.finishLoading(with: err)
            }
            completionHandler(.cancel)
            return
        }
        if let info = loadingRequest.contentInformationRequest {
            let isMp3 = mime.contains("mpeg") || (http.url?.path.lowercased().hasSuffix(".mp3") == true)
            info.contentType = isMp3 ? "public.mp3" : "public.mpeg-4"
            info.isByteRangeAccessSupported = true
            if let rangeHeader = http.value(forHTTPHeaderField: "Content-Range"),
               let totalString = rangeHeader.split(separator: "/").last,
               let total = Int64(totalString) {
                info.contentLength = total
            } else if http.expectedContentLength > 0 {
                info.contentLength = http.expectedContentLength
            }
        }
        completionHandler(.allow)
    }

    fileprivate func handleData(taskIdentifier: Int, data: Data) {
        guard let loadingRequest = tasks[taskIdentifier],
              !loadingRequest.isFinished,
              !loadingRequest.isCancelled else {
            return
        }
        loadingRequest.dataRequest?.respond(with: data)
    }

    fileprivate func handleComplete(taskIdentifier: Int, error: Error?) {
        guard let loadingRequest = tasks.removeValue(forKey: taskIdentifier),
              !loadingRequest.isFinished,
              !loadingRequest.isCancelled else {
            return
        }
        if let error = error {
            loadingRequest.finishLoading(with: error)
        } else {
            loadingRequest.finishLoading()
        }
    }
}

/// Keeps a single ComposeUIViewController instance across SwiftUI view updates.
@MainActor
final class XianqiHostSingleton: ObservableObject {
    static let shared = XianqiHostSingleton()

    @Published var picking = false
    private var cachedController: UIViewController?
    private var files: [URL] = []
    private var scopedURL: URL?
    private var ticket = ""
    private var itemObserver: NSKeyValueObservation?
    private var endObserver: NSObjectProtocol?
    private var timeObserver: NSKeyValueObservation?
    private var periodicTimeObserver: Any?
    private var resourceLoader: XianqiStreamResourceLoader?
    private let loaderQueue = DispatchQueue(label: "com.xianqi.music.loader")
    private lazy var streamSessionHub = XianqiStreamSessionHub(queue: loaderQueue)
    private let engine = PlayerSingleton.shared
    private var activeFetchTasks: [String: URLSessionTask] = [:]
    private var cancelledFetchKeys: Set<String> = []
    private lazy var fetchSession: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.httpMaximumConnectionsPerHost = 6
        config.httpShouldUsePipelining = false
        config.urlCache = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.timeoutIntervalForRequest = 10
        config.timeoutIntervalForResource = 15
        return URLSession(configuration: config)
    }()
    private lazy var noRedirectSession: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.httpMaximumConnectionsPerHost = 6
        config.httpShouldUsePipelining = false
        config.urlCache = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.timeoutIntervalForRequest = 8
        return URLSession(configuration: config, delegate: XianqiNoRedirectDelegate(), delegateQueue: nil)
    }()

    private func event(_ kind: String, _ key: String, _ value: String) {
        XianqiHostKt.catalogEvent(event: kind, ticket: key, value: value)
    }

    func add(_ selected: [URL]) {
        for url in selected where url.isFileURL && !files.contains(url) {
            files.append(url)
            event("file", String(files.count), url.lastPathComponent)
        }
    }

    func pickerFailed() { event("pickerError", "", "") }

    private func parseSpec(_ raw: String) -> (url: String, headers: [String: String], mode: String)? {
        guard let data = raw.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let url = json["url"] as? String else {
            return nil
        }
        let mode = (json["mode"] as? String) ?? "body"
        let headers = (json["headers"] as? [String: String]) ?? [:]
        return (url, headers, mode)
    }

    private func command(_ kind: String, _ key: String, _ value: String) {
        switch kind {
        case "search":
            handleFetch(eventName: "search", key: key, urlString: value, rawHeaders: [:], mode: "body")
        case "fetch":
            guard let spec = parseSpec(value) else {
                event("fetch", key, "")
                return
            }
            handleFetch(eventName: "fetch", key: key, urlString: spec.url, rawHeaders: spec.headers, mode: spec.mode)
        case "cancelFetch":
            if let task = activeFetchTasks.removeValue(forKey: key) {
                cancelledFetchKeys.insert(key)
                task.cancel()
            }
        case "pick":
            picking = true
        case "play":
            guard let id = Int(value), id > 0, id <= files.count else {
                event("state", key, "failed")
                return
            }
            play(files[id - 1], key: key, headers: [:])
        case "playUrl":
            guard let spec = parseSpec(value),
                  let url = URL(string: spec.url),
                  isSafePublicHttpsUrl(url),
                  !url.path.hasSuffix(kuwoVipNoticePath) else {
                event("state", key, "failed")
                return
            }
            let headers = sanitizeHeaders(spec.headers, forHost: url.host?.lowercased(), allowCookie: false)
            play(url, key: key, headers: headers)
        case "pause" where ticket == key:
            engine.pause()
        case "resume" where ticket == key:
            engine.play()
        default:
            break
        }
    }

    private func handleFetch(
        eventName: String,
        key: String,
        urlString: String,
        rawHeaders: [String: String],
        mode: String
    ) {
        guard let url = URL(string: urlString),
              isSafePublicHttpsUrl(url),
              let host = url.host?.lowercased() else {
            event(eventName, key, "")
            return
        }
        let isCoverFetch = mode == "base64"
        if isCoverFetch {
            guard isAllowedCoverUrl(url, host: host) else {
                event(eventName, key, "")
                return
            }
            if let cached = XianqiNetDiskCache.shared.readCover(url: urlString) {
                if cancelledFetchKeys.remove(key) != nil { return }
                event(eventName, key, cached.base64EncodedString())
                return
            }
        } else {
            guard allowedFetchHosts.contains(host) else {
                event(eventName, key, "")
                return
            }
        }
        let isLyricFetch = !isCoverFetch && mode != "resolve_redirect" &&
            host == "music.163.com" && url.path == "/api/song/lyric"
        if isLyricFetch, let cached = XianqiNetDiskCache.shared.readLyrics(url: urlString) {
            if cancelledFetchKeys.remove(key) != nil { return }
            event(eventName, key, cached)
            return
        }
        let headers = sanitizeHeaders(rawHeaders, forHost: host, allowCookie: !isCoverFetch)
        if mode == "resolve_redirect" {
            resolveRedirect(url: url, key: key, headers: headers, remainingHops: 5) { [weak self] finalUrl in
                DispatchQueue.main.async {
                    guard let self = self else { return }
                    self.activeFetchTasks.removeValue(forKey: key)
                    if self.cancelledFetchKeys.remove(key) != nil { return }
                    self.event(eventName, key, finalUrl)
                }
            }
            return
        }
        var request = URLRequest(url: url, timeoutInterval: isCoverFetch ? 8 : 10)
        request.httpShouldHandleCookies = false
        for (k, v) in headers {
            request.setValue(v, forHTTPHeaderField: k)
        }
        let task = fetchSession.dataTask(with: request) { [weak self] data, response, _ in
            var body = ""
            if let http = response as? HTTPURLResponse,
               http.statusCode == 200,
               let data = data {
                if isCoverFetch {
                    let mime = (http.value(forHTTPHeaderField: "Content-Type") ?? "").lowercased()
                    let imageOk = mime.isEmpty || mime.hasPrefix("image/") || mime.hasPrefix("application/octet-stream")
                    if imageOk && !data.isEmpty && data.count <= 1_500_000 {
                        XianqiNetDiskCache.shared.writeCover(url: urlString, data: data)
                        body = data.base64EncodedString()
                    }
                } else if data.count <= 2_000_000 {
                    body = String(data: data, encoding: .utf8) ?? ""
                    if isLyricFetch && !body.isEmpty && body.contains("\"lrc\"") {
                        XianqiNetDiskCache.shared.writeLyrics(url: urlString, text: body)
                    }
                }
            }
            let result = body
            DispatchQueue.main.async {
                guard let self = self else { return }
                self.activeFetchTasks.removeValue(forKey: key)
                if self.cancelledFetchKeys.remove(key) != nil { return }
                self.event(eventName, key, result)
            }
        }
        activeFetchTasks[key] = task
        task.resume()
    }

    private func resolveRedirect(
        url: URL,
        key: String,
        headers: [String: String],
        remainingHops: Int,
        completion: @escaping (String) -> Void
    ) {
        guard remainingHops > 0, isSafePublicHttpsUrl(url) else {
            completion("")
            return
        }
        var request = URLRequest(url: url, timeoutInterval: 8)
        request.httpShouldHandleCookies = false
        request.setValue("bytes=0-255", forHTTPHeaderField: "Range")
        for (k, v) in headers {
            request.setValue(v, forHTTPHeaderField: k)
        }
        let task = noRedirectSession.dataTask(with: request) { [weak self] data, response, _ in
            guard let self = self, let http = response as? HTTPURLResponse else {
                completion("")
                return
            }
            let code = http.statusCode
            if code == 200 || code == 206 {
                let mime = (http.mimeType ?? "").lowercased()
                let valid = (mime.hasPrefix("audio/") || mime == "application/octet-stream") && !(data?.isEmpty ?? true)
                completion(valid ? url.absoluteString : "")
                return
            }
            if [301, 302, 303, 307, 308].contains(code),
               let location = http.value(forHTTPHeaderField: "Location"),
               let rawNext = URL(string: location, relativeTo: url)?.absoluteURL,
               let rawHost = rawNext.host?.lowercased(),
               rawHost.hasSuffix(".music.126.net") || rawHost.hasSuffix(".music.163.com"),
               var components = URLComponents(url: rawNext, resolvingAgainstBaseURL: false),
               rawNext.scheme == "http" || rawNext.scheme == "https" {
                components.scheme = "https"
                guard let upgraded = components.url, isSafePublicHttpsUrl(upgraded) else {
                    completion("")
                    return
                }
                DispatchQueue.main.async {
                    if self.cancelledFetchKeys.contains(key) {
                        completion("")
                        return
                    }
                    self.resolveRedirect(url: upgraded, key: key, headers: headers, remainingHops: remainingHops - 1, completion: completion)
                }
                return
            }
            completion("")
        }
        activeFetchTasks[key] = task
        task.resume()
    }

    private func play(_ url: URL, key: String, headers: [String: String]) {
        ticket = key
        itemObserver = nil
        timeObserver = nil
        if let obs = periodicTimeObserver { engine.player.removeTimeObserver(obs) }
        periodicTimeObserver = nil
        if let observer = endObserver { NotificationCenter.default.removeObserver(observer) }
        endObserver = nil
        resourceLoader?.cancelAll()
        resourceLoader = nil
        engine.stop()
        scopedURL?.stopAccessingSecurityScopedResource()
        scopedURL = nil
        do { try engine.configureAudioSession() }
        catch { event("state", key, "failed"); return }
        if url.isFileURL && url.startAccessingSecurityScopedResource() { scopedURL = url }
        if headers.isEmpty || url.isFileURL {
            engine.load(url: url)
        } else {
            guard var components = URLComponents(url: url, resolvingAgainstBaseURL: false) else {
                event("state", key, "failed")
                return
            }
            components.scheme = "xianqi-https"
            guard let customURL = components.url else {
                event("state", key, "failed")
                return
            }
            let loader = XianqiStreamResourceLoader(headers: headers, queue: loaderQueue, hub: streamSessionHub)
            resourceLoader = loader
            let asset = AVURLAsset(url: customURL)
            asset.resourceLoader.setDelegate(loader, queue: loaderQueue)
            engine.load(item: AVPlayerItem(asset: asset))
        }
        guard let item = engine.player.currentItem else { event("state", key, "failed"); return }
        itemObserver = item.observe(\.status, options: [.initial, .new]) { [weak self] item, _ in
            guard item.status == .failed else { return }
            DispatchQueue.main.async { self?.finish(key, "failed") }
        }
        timeObserver = engine.player.observe(\.timeControlStatus, options: [.new]) { [weak self] player, _ in
            let state = player.timeControlStatus
            guard state != .waitingToPlayAtSpecifiedRate else { return }
            DispatchQueue.main.async {
                guard let self = self, self.ticket == key, self.engine.player.currentItem === item else { return }
                self.event("state", key, state == .playing ? "playing" : "paused")
            }
        }
        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] _ in
            DispatchQueue.main.async { self?.finish(key, "ended") }
        }
        let interval = CMTime(seconds: 0.5, preferredTimescale: 1000)
        periodicTimeObserver = engine.player.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] time in
            guard let self = self,
                  self.ticket == key,
                  self.engine.player.currentItem === item,
                  time.isNumeric else {
                return
            }
            let seconds = CMTimeGetSeconds(time)
            if seconds.isFinite && seconds >= 0 {
                self.event("position", key, String(Int64(seconds * 1000)))
            }
        }
        engine.play()
    }

    private func finish(_ key: String, _ state: String) {
        guard ticket == key else { return }
        ticket = ""
        itemObserver = nil
        timeObserver = nil
        if let obs = periodicTimeObserver { engine.player.removeTimeObserver(obs) }
        periodicTimeObserver = nil
        if let observer = endObserver { NotificationCenter.default.removeObserver(observer) }
        endObserver = nil
        resourceLoader?.cancelAll()
        resourceLoader = nil
        engine.stop()
        scopedURL?.stopAccessingSecurityScopedResource()
        scopedURL = nil
        event("state", key, state)
    }

    private init() {}

    func viewController() -> UIViewController {
        if let existing = cachedController {
            return existing
        }
        let created = XianqiHostKt.xianqiViewController { [weak self] command, key, value in
            self?.command(command as String, key as String, value as String)
            return KotlinUnit.shared
        }
        cachedController = created
        return created
    }
}
