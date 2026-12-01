import Foundation

final class CastDiagnostics: @unchecked Sendable {
    private struct Event: Encodable {
        let time: Date
        let kind: String
        let values: [String: Int]
    }

    private let lock = NSLock()
    private var events = [Event]()
    private var next = 0
    private let capacity = 256
    private var videoSent = 0
    private var videoBytes = 0
    private var discardedControl = 0

    func record(_ kind: String, _ values: [String: Int] = [:]) {
        lock.lock()
        defer { lock.unlock() }
        let event = Event(time: Date(), kind: kind, values: values)
        if events.count < capacity { events.append(event) }
        else { events[next] = event }
        next = (next + 1) % capacity
    }

    func countVideoBytes(_ count: Int) {
        lock.lock()
        videoSent += 1
        videoBytes += count
        lock.unlock()
    }

    func countDiscardedControl() {
        lock.lock()
        discardedControl += 1
        lock.unlock()
    }

    func takeTransportSample() -> [String: Int] {
        lock.lock()
        defer { lock.unlock() }
        let values = ["send_completed": videoSent, "avc_bytes": videoBytes, "discarded_control": discardedControl]
        videoSent = 0
        videoBytes = 0
        discardedControl = 0
        return values
    }

    func export(to url: URL) throws {
        lock.lock()
        let snapshot = events.count == capacity ? Array(events[next...] + events[..<next]) : events
        lock.unlock()
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        encoder.outputFormatting = [.sortedKeys, .prettyPrinted]
        try encoder.encode(snapshot).write(to: url, options: .atomic)
    }
}
