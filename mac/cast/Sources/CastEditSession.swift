import CryptoKit
import Foundation

protocol CastEditTarget: AnyObject {
    func editFocus(hit point: CGPoint) -> CastInput.Focus?
    func validFocus(_ expected: CastInput.Focus) -> Bool
    func focusGeometry(_ focus: CastInput.Focus) -> [UInt16]
    func receiveText(_ text: String, on queue: DispatchQueue, bound: CastInput.Focus?, completion: @escaping (Bool) -> Void)
    func receiveEditKey(_ body: Data, focus: CastInput.Focus) -> UInt8
}

extension CastInput: CastEditTarget {}

/// Lives on the transport queue. A receipt records event dispatch, not application text.
final class CastEditSession {
    private struct Binding {
        let token: Data
        let focus: CastInput.Focus
        let created: TimeInterval
        var deadline: TimeInterval
    }

    private struct Entry {
        let digest: SHA256.Digest
        let time: TimeInterval
        var status: UInt8
    }

    private var binding: Binding?
    private var receipts: [UInt64: Entry] = [:]
    private var highWater: UInt64 = 0
    private var pending: UInt64?
    private var lastClick: (UInt64, CGPoint, TimeInterval)?
    private var now: TimeInterval { ProcessInfo.processInfo.systemUptime }

    func click(_ sequence: UInt64, point: CGPoint?) {
        lastClick = point.map { (sequence, $0, now) }
    }

    func invalidate(keepingClick: Bool = false) -> Data? {
        let token = binding?.token
        binding = nil
        receipts.removeAll(keepingCapacity: true)
        highWater = 0
        pending = nil
        if !keepingClick { lastClick = nil }
        return token
    }

    func valid(using input: CastEditTarget) -> Bool {
        guard let binding else { return true }
        return now < binding.deadline && input.validFocus(binding.focus)
    }

    func release(token: Data) -> Bool {
        guard binding?.token == token else { return false }
        _ = invalidate()
        return true
    }

    func bind(click sequence: UInt64, input: CastEditTarget) -> (Data, UInt32, [UInt16])? {
        guard let (click, point, at) = lastClick, click == sequence, now-at < 2,
              let target = input.editFocus(hit: point) else { return nil }
        _ = invalidate()
        let token = withUnsafeBytes(of: UUID().uuid) { Data($0) }
        let created = now
        binding = Binding(token: token, focus: target, created: created, deadline: created+30)
        return (token, 30_000, input.focusGeometry(target))
    }

    func edit(token: Data, transaction: UInt64, op: UInt8, body: Data,
              input: CastEditTarget, queue: DispatchQueue, reply: @escaping (UInt8) -> Void) {
        guard transaction > 0, let active = binding, active.token == token else { reply(3); return }
        let time = now
        let digest = SHA256.hash(data: Data([op]) + body)
        receipts = receipts.filter { $0.value.status == 4 || time-$0.value.time < 30 }
        if let result = receipts[transaction] {
            reply(op == 3 || result.digest == digest ? result.status : 2)
            return
        }
        guard time < active.deadline, input.validFocus(active.focus)
        else { reply(2); return }
        guard op != 3, transaction > highWater else { reply(3); return }
        guard pending == nil else { reply(2); return }
        if receipts.count >= 128, let oldest = receipts.min(by: { $0.value.time < $1.value.time })?.key {
            receipts.removeValue(forKey: oldest)
        }
        highWater = transaction
        pending = transaction
        receipts[transaction] = Entry(digest: digest, time: time, status: 4)
        let complete: (UInt8) -> Void = { [weak self] result in
            guard let self else { return }
            if self.binding?.token == token, self.pending == transaction {
                self.pending = nil
                self.receipts[transaction]?.status = result
                self.binding?.deadline = min(active.created+300, self.now+30)
            }
            reply(result)
        }
        if op == 1, let text = String(data: body, encoding: .utf8),
           !text.isEmpty, text.unicodeScalars.allSatisfy({ $0.value >= 32 && !(127...159).contains($0.value) }) {
            input.receiveText(text, on: queue, bound: active.focus) { complete($0 ? 0 : 3) }
        } else if op == 2 {
            complete(input.receiveEditKey(body, focus: active.focus))
        } else {
            complete(2)
        }
    }
}
