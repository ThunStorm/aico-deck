import AppKit
import Foundation

private final class LocalHealthSession: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}

enum CastAgentStatus {
    static func snapshot() async -> Data {
        let config = URLSessionConfiguration.ephemeral
        config.connectionProxyDictionary = [:]
        config.timeoutIntervalForRequest = 2
        config.timeoutIntervalForResource = 3
        let session = URLSession(configuration: config, delegate: LocalHealthSession(), delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        do {
            let url = URL(string: "http://127.0.0.1:8317/api/health")!
            let (bytes, response) = try await session.bytes(from: url)
            guard (response as? HTTPURLResponse)?.statusCode == 200 else { return Data([2]) }
            var body = Data()
            for try await byte in bytes {
                guard body.count < 4096, !Task.isCancelled else { return Data([2]) }
                body.append(byte)
            }
            struct Health: Decodable {
                let service: String
                let status: String
                let active_tasks: UInt32
            }
            let health = try JSONDecoder().decode(Health.self, from: body)
            guard health.service == "LocalAiMux", health.status == "ok" else { return Data([2]) }
            let timestamp = UInt64(Date().timeIntervalSince1970)
            return Data([0]) + be(timestamp) + be(health.active_tasks)
        } catch { return Data([2]) }
    }
}

final class CastTerminal {
    private let master: Int32
    private let pid: pid_t
    private let timer: DispatchSourceTimer
    private var exitDeadline: TimeInterval?

    init?(columns: UInt16, rows: UInt16, queue: DispatchQueue, readable: @escaping () -> Void) {
        var fd: Int32 = -1
        let child = cast_pty_open(&fd, NSHomeDirectory(), columns, rows)
        guard child > 0 else { return nil }
        master = fd
        pid = child
        timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now(), repeating: .milliseconds(30), leeway: .milliseconds(10))
        timer.setEventHandler(handler: readable)
        timer.resume()
    }

    deinit {
        timer.cancel()
        cast_pty_stop(pid, master)
    }

    func resize(columns: UInt16, rows: UInt16) -> Bool {
        cast_pty_resize(master, columns, rows) == 0
    }

    func write(_ bytes: Data) -> Bool {
        bytes.withUnsafeBytes { Darwin.write(master, $0.baseAddress, $0.count) == $0.count }
    }

    func read() -> Data? {
        let now = ProcessInfo.processInfo.systemUptime
        if exitDeadline == nil && cast_pty_exited(pid) != 0 { exitDeadline = now + 0.5 }
        if let exitDeadline, exitDeadline <= now { return nil }
        var bytes = Data(count: 4096)
        let length = bytes.withUnsafeMutableBytes { Darwin.read(master, $0.baseAddress, $0.count) }
        if length < 0 && errno == EINTR { return Data() }
        if length < 0 && errno == EAGAIN { return exitDeadline == nil ? Data() : nil }
        guard length > 0 else { return nil }
        bytes.removeSubrange(length..<bytes.count)
        return bytes
    }
}
