#!/usr/bin/env python3
"""Exercise the production Mac transport and encoder with an isolated fake ADB."""

import json
import os
from pathlib import Path
import shlex
import socket
import struct
import subprocess
import sys
import tempfile
import time


FIXTURE = r'''
import ApplicationServices
import Foundation

final class EditFixture: CastEditTarget {
    private let ax = AXUIElementCreateSystemWide()
    var open = true
    var writes: [String] = []
    var completion: ((Bool) -> Void)?
    var keys = 0
    func editFocus(hit point: CGPoint) -> CastInput.Focus? {
        open ? CastInput.Focus(pid: getpid(), window: ax, element: ax) : nil
    }
    func validFocus(_ expected: CastInput.Focus) -> Bool { open }
    func focusGeometry(_ focus: CastInput.Focus) -> [UInt16] { [100,200,300,400] }
    func receiveText(_ text: String, on queue: DispatchQueue, bound: CastInput.Focus?, completion: @escaping (Bool) -> Void) {
        writes.append(text)
        self.completion = completion
    }
    func receiveEditKey(_ body: Data, focus: CastInput.Focus) -> UInt8 {
        keys += 1
        return 0
    }
}

func verifyEditLedger() {
    let ledger = CastEditSession()
    let target = EditFixture()
    let queue = DispatchQueue(label: "fixture")
    let payload = Data("你好🙂".utf8)
    var statuses: [UInt8] = []
    ledger.click(3, point: CGPoint(x: 5, y: 5))
    precondition(ledger.bind(click: 2, input: target) == nil)
    let token = ledger.bind(click: 3, input: target)!.0
    func send(_ transaction: UInt64, _ op: UInt8, _ body: Data) {
        ledger.edit(token: token, transaction: transaction, op: op, body: body,
                    input: target, queue: queue) { statuses.append($0) }
    }
    send(1,1,payload)
    send(1,1,payload)
    send(1,3,Data())
    send(2,2,Data([2,51,0]))
    precondition(statuses == [4,4,2] && target.writes == ["你好🙂"] && target.keys == 0)
    target.completion?(true)
    send(1,1,payload)
    send(1,1,Data("different".utf8))
    send(2,2,Data([2,51,0]))
    target.open = false
    send(3,1,payload)
    precondition(statuses == [4,4,2,0,0,2,0,2] && target.keys == 1 && target.writes.count == 1)
    _ = ledger.invalidate()
    send(1,1,payload)
    precondition(statuses.last == 3 && target.writes.count == 1)
}
verifyEditLedger()
let ordinary = VideoMode(size: CGSize(width:3440,height:1935),quality:.text)
let sharp = VideoMode(size: CGSize(width:3440,height:1935),quality:.text,sharpMirror:true)
precondition(ordinary.width == 1280 && ordinary.height == 720)
precondition(sharp.width == 1920 && sharp.height == 1080 && sharp.fps == 20)

let directory = URL(fileURLWithPath: CommandLine.arguments[1])
let diagnostics = CastDiagnostics()
for index in 0..<300 { diagnostics.record("fixture_seed", ["index": index]) }
let mode = VideoMode(size: CGSize(width: 1280, height: 800), low: false)
var host: CastHost!
var stream: CastStream?
host = CastHost(adb: ADB(executable: directory.appendingPathComponent("adb"), keyDirectory: directory), device: nil,
    source: .pattern, mode: mode, allowControl: false, update: { status in
        try? status.write(to: directory.appendingPathComponent("status"), atomically: true, encoding: .utf8)
    }, failed: { _, _ in },
    peerChanged: { generation, source, mode in
        DispatchQueue.main.async {
            stream?.stop()
            stream = nil
            guard let generation, let source else { return }
            let next = CastStream(source: source, mode: mode, host: host, generation: generation)
            stream = next
            Task { try await next.start() }
        }
    }, diagnostics: diagnostics, sourceRequest: { generation in
        DispatchQueue.main.async { host.sendSources(Data("[]".utf8), generation: generation) }
    }, sourceSelected: { _, _ in
        DispatchQueue.main.async { host.select(.pattern, mode: mode, allowControl: false, reason: "switch") }
    }, qualitySelected: { quality, generation in
        DispatchQueue.main.async {
            guard host.isCurrent(generation) else { return }
            host.select(.pattern, mode: VideoMode(size: CGSize(width: 1280, height: 800), quality: quality),
                        allowControl: false, reason: "quality")
        }
    }, deckRequested: { data, generation, sequence in
        DispatchQueue.main.async {
            let status: UInt8 = DeckAction(data) == nil ? 4 : 1
            host.finishDeckAction(status, generation: generation, sequence: sequence)
        }
    }, terminalAllowed: true, approveTerminal: { _, sequence, reply in reply(sequence > 6) })
try host.start()
Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { _ in
    try? diagnostics.export(to: directory.appendingPathComponent("diagnostics.json"))
}
RunLoop.main.run()
'''


def fake_adb(root, args):
    if args == ["devices", "-l"]:
        (root / "discovery").touch()
        for device in (root / "devices").read_text().split():
            serial, transport, *state = device.split(":")
            if state:
                print(f"{serial} {state[0]} usb:fixture transport_id:{transport}")
            else:
                print(f"{serial} device usb:fixture model:X08A device:mi_x08a transport_id:{transport}")
        return
    cmd = args[2:]
    mapping = root / "mapping"
    if cmd == ["reverse", "--list"]:
        if mapping.exists():
            print(f"fixture tcp:28761 {mapping.read_text()}")
    elif cmd[:2] == ["reverse", "--no-rebind"]:
        if mapping.exists():
            return 1
        mapping.write_text(cmd[-1])
    elif cmd[:2] == ["reverse", "--remove"]:
        mapping.unlink(missing_ok=True)
    elif cmd == ["reconnect"]:
        with (root / "reconnect").open("a") as output:
            output.write(args[1] + "\n")
    elif cmd[:3] in (["shell", "am", "start"], ["shell", "am", "broadcast"]):
        token = cmd[cmd.index("token") + 1]
        kind = "start" if cmd[2] == "start" else "grant"
        with (root / kind).open("a") as output:
            output.write(token + "\n")
    else:
        return 1


def poll(read, timeout=4):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            result = read()
            if result:
                return result
        except FileNotFoundError:
            pass
        time.sleep(0.025)
    raise AssertionError("Timed out waiting for fixture state")


def write(peer, kind, body=b""):
    peer.sendall(struct.pack(">BI", kind, len(body)) + body)


def read(peer):
    def read_bytes(size):
        result = bytearray()
        while len(result) < size:
            block = peer.recv(size - len(result))
            if not block:
                raise EOFError()
            result.extend(block)
        return bytes(result)

    kind, length = struct.unpack(">BI", read_bytes(5))
    assert length <= 2 * 1024 * 1024
    return kind, read_bytes(length)


def wait_frame(peer, epoch, wanted, timeout=5):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        kind, body = read(peer)
        if kind == wanted:
            return body
        if kind == 6:
            write(peer, 6, struct.pack(">Q", epoch))
    raise AssertionError(f"Frame {wanted} did not arrive")


def hello(peer, token, extension=b"\x00\x01\x00\x0f"):
    write(peer, 1, b"VC2:" + token.encode("ascii") + extension)


def control(epoch, generation, sequence):
    return struct.pack(">QQQ", epoch, generation, sequence)


def run(root):
    sources = Path(__file__).resolve().parents[1] / "Sources"
    (root / "main.swift").write_text(FIXTURE)
    fake = root / "adb"
    fake.write_text(f"#!/bin/sh\nexec {shlex.quote(sys.executable)} "
                    f"{shlex.quote(__file__)} fake {shlex.quote(str(root))} \"$@\"\n")
    fake.chmod(0o700)
    (root / "devices").write_text("extra:2:unauthorized")
    (root / "adbkey").touch()
    bridge = sources.parent / "Bridge"
    pty_object = root / "CastPTY.o"
    subprocess.run(["xcrun", "clang", "-Wall", "-Wextra", "-Werror", "-c",
                    str(bridge / "CastPTY.c"), "-o", str(pty_object)], check=True)
    subprocess.run(["xcrun", "swiftc", "-import-objc-header", str(bridge / "CastPTY.h"),
                    str(pty_object), "-O", "-swift-version", "5", str(root / "main.swift"),
                    *[str(sources / name) for name in ["Transport.swift", "Stream.swift", "CastDiagnostics.swift", "CastInput.swift", "CastEditSession.swift",
                                                       "DeckAction.swift", "MacCastActions.swift", "CastProductivity.swift"]],
                    "-o", str(root / "host")], check=True)
    host = subprocess.Popen([str(root / "host"), str(root)])
    try:
        poll(lambda: "等待 ADB 密钥" in (root / "status").read_text())
        assert not (root / "discovery").exists(), "ADB must wait for the key"
        (root / "adbkey").write_text("fixture")
        poll(lambda: "USB 调试待授权" in (root / "status").read_text())
        assert not (root / "reconnect").exists() and not (root / "mapping").exists()
        (root / "devices").write_text("fixture:1 extra:2")
        time.sleep(1.6)
        assert not (root / "start").exists(), "ambiguous USB devices must not auto-start"
        (root / "mapping").write_text("tcp:9")
        (root / "devices").write_text("fixture:1")
        time.sleep(1.6)
        assert (root / "mapping").read_text() == "tcp:9" and not (root / "start").exists()
        (root / "mapping").unlink()
        token = poll(lambda: (root / "start").read_text().splitlines()[-1])

        def connect():
            port = int((root / "mapping").read_text().split(":")[1])
            return socket.create_connection(("127.0.0.1", port), timeout=4)

        def reopen():
            grants = root / "grant"
            previous = grants.read_text().splitlines()[-1] if grants.exists() else None
            with connect() as peer:
                write(peer, 12, os.urandom(16).hex().encode("ascii"))
                assert peer.recv(1) == b""
            return poll(lambda: (next_token := grants.read_text().splitlines()[-1]) != previous and next_token)

        for ext, response in [(b"", b""), (b"\x00\x02\x00\x0f", b"\x02"),
                              (b"\x00\x01\x00\x07", b"\x02")]:
            with connect() as peer:
                hello(peer, token, ext)
                assert read(peer) == (3, response)
        with connect() as peer:
            hello(peer, "0" * 32)
            assert read(peer) == (3, b"\x01")
        with connect() as peer:
            peer.sendall(struct.pack(">BI", 1, 40) + b"VC2:")
            assert peer.recv(1) == b"", "partial hello should time out"
        with connect() as peer:
            peer.sendall(struct.pack(">BI", 1, 0xffffffff))
            assert peer.recv(1) == b"", "oversized length reached payload parser"

        # Refresh the one-use launch grant after the intentionally slow frame checks.
        token = reopen()
        epochs = set()
        timings = []
        stops = []
        for index in range(30):
            with connect() as peer:
                started = time.monotonic()
                hello(peer, token)
                kind, body = read(peer)
                assert kind == 2
                version, capabilities, epoch, generation = struct.unpack(">HHQQ", body)
                assert (version, capabilities) == (1, 15) and epoch not in epochs
                epochs.add(epoch)
                config = wait_frame(peer, epoch, 4)
                assert struct.unpack(">Q", config[:8])[0] == generation and config[12] & 1 == 0
                assert wait_frame(peer, epoch, 5)[8] == 1
                timings.append(time.monotonic() - started)
                if index == 0:
                    write(peer, 8, control(epoch, generation, 1))
                    assert wait_frame(peer, epoch, 8) == struct.pack(">Q", generation) + b"[]"
                    write(peer, 9, control(epoch, generation, 2) + b"pattern")
                    reset = wait_frame(peer, epoch, 11)
                    current = struct.unpack(">Q", reset[:8])[0]
                    assert current > generation
                    write(peer, 9, control(epoch, generation, 3) + b"pattern")
                    write(peer, 9, control(epoch, current, 2) + b"pattern")
                    write(peer, 9, control(epoch ^ 1, current, 3) + b"pattern")
                    write(peer, 8, control(epoch, current, 3))
                    assert wait_frame(peer, epoch, 8) == struct.pack(">Q", current) + b"[]"
                    write(peer, 14, struct.pack(">QIIII", current, 10_000, 300, 299, 299))
                stopping = time.monotonic()
                write(peer, 13, struct.pack(">QB", epoch, 1))
                while peer.recv(65536):
                    pass
                stops.append(time.monotonic() - stopping)
            if index == 0:
                with connect() as peer:
                    hello(peer, token)
                    assert read(peer) == (3, b"\x01"), "consumed grant was reused"
            if index < 29:
                time.sleep(1.22)
                token = reopen()

        assert len((root / "start").read_text().splitlines()) == 1
        assert (root / "mapping").read_text() != "tcp:9"
        time.sleep(1.22)
        token = reopen()
        with connect() as peer:
            hello(peer, token)
            assert read(peer)[0] == 2
            peer.sendall(struct.pack(">BI", 7, 33) + b"partial")
            peer.settimeout(2)
            deadline = time.monotonic() + 7.5
            while time.monotonic() < deadline and peer.recv(65536):
                pass
            assert time.monotonic() < deadline, "authenticated truncated frame must not hold a session"
        time.sleep(1.22)
        token = reopen()
        with connect() as peer:
            hello(peer, token, b"\x00\x01\x00\x1f")
            kind, body = read(peer)
            version, capabilities, epoch, generation = struct.unpack(">HHQQ", body)
            assert (kind, version, capabilities) == (2, 1, 31)
            assert wait_frame(peer, epoch, 4)[12] == 0
            for sequence, command, expected in [(1, 1, 4), (2, 3, 12), (3, 2, 8), (4, 4, 0)]:
                write(peer, 15, control(epoch, generation, sequence) + bytes([command]))
                next_generation = struct.unpack(">Q", wait_frame(peer, epoch, 11)[:8])[0]
                assert next_generation > generation
                config = wait_frame(peer, epoch, 4)
                assert struct.unpack(">Q", config[:8])[0] == next_generation
                assert config[12] == expected
                # Old-generation and duplicate commands cannot change the latest settings.
                write(peer, 15, control(epoch, generation, sequence + 1) + b"\x01")
                write(peer, 15, control(epoch, next_generation, sequence) + b"\x01")
                generation = next_generation
            write(peer, 15, control(epoch, generation, 5) + b"\x05")
            host_stats = wait_frame(peer, epoch, 16, timeout=15)
            current, interval, captured, encoded, sent = struct.unpack(">QIIII", host_stats)
            assert current == generation and interval >= 10000 and captured > 0 and encoded > 0 and sent > 0
            write(peer, 15, control(epoch, generation, 6) + b"\x06")

        time.sleep(1.22)
        token = reopen()
        with connect() as peer:
            hello(peer, token, struct.pack(">HH", 1, 63))
            kind, body = read(peer)
            version, capabilities, epoch, generation = struct.unpack(">HHQQ", body)
            assert (kind, version, capabilities) == (2, 1, 63)
            assert wait_frame(peer, epoch, 4)[12] == 0
            write(peer, 7, control(epoch, generation, 1) + struct.pack(">BHHhh", 8, 0, 0, 0, 0))
            write(peer, 17, control(epoch, generation, 2) + bytes([1, 0, 0]))
            write(peer, 18, control(epoch, generation, 3) + "中文👩‍💻e\u0301".encode())
            assert wait_frame(peer, epoch, 18) == struct.pack(">QQB", generation, 3, 1)
            write(peer, 19, control(epoch, generation, 4) + bytes([1]))
            write(peer, 19, control(epoch, generation, 5) + bytes([3]))
            assert wait_frame(peer, epoch, 19) == struct.pack(">QQB", generation, 5, 1)
            # A replay and old-generation offer cannot publish a new response.
            write(peer, 19, control(epoch, generation, 5) + bytes([2]) + b"fixture-only")
            write(peer, 19, control(epoch, generation - 1, 6) + bytes([3]))
            write(peer, 19, control(epoch, generation, 6) + bytes([3]))
            assert wait_frame(peer, epoch, 19) == struct.pack(">QQB", generation, 6, 1)
            peer.sendall(struct.pack(">BI", 18, 24 + 65537))
            while peer.recv(65536):
                pass

        time.sleep(1.22)
        token = reopen()
        with connect() as peer:
            hello(peer, token, struct.pack(">HH", 1, 127))
            kind, body = read(peer)
            version, capabilities, epoch, generation = struct.unpack(">HHQQ", body)
            assert (kind, version, capabilities) == (2, 1, 127)
            assert wait_frame(peer, epoch, 4)[12] == 0
            for sequence, command, expected in [(1, 7, 0x20), (2, 8, 0x30), (3, 3, 0x18), (4, 4, 0)]:
                write(peer, 15, control(epoch, generation, sequence) + bytes([command]))
                current = struct.unpack(">Q", wait_frame(peer, epoch, 11)[:8])[0]
                assert current > generation
                assert wait_frame(peer, epoch, 4)[12] == expected
                generation = current
            write(peer, 21, control(epoch, generation - 1, 5) + b"\x0c")
            write(peer, 21, control(epoch, generation, 4) + b"\x0d")
            write(peer, 21, control(epoch, generation, 5) + b"\xff")
            write(peer, 21, control(epoch, generation, 6) + b"\x0e")
            assert wait_frame(peer, epoch, 21) == struct.pack(">QQB", generation, 6, 1)
            peer.sendall(struct.pack(">BI", 21, 26))
            while peer.recv(65536):
                pass

        time.sleep(1.22)
        token = reopen()
        with connect() as peer:
            hello(peer, token, struct.pack(">HHB", 1, 0x008f, 2) + b"0" * 32)
            assert read(peer) == (3, b"\x03"), "cast handoff without a prepared target"
        with connect() as peer:
            hello(peer, token, struct.pack(">HHB", 1, 0x000f, 1))
            assert read(peer) == (3, b"\x02"), "control kind must negotiate its capability"
        with connect() as peer:
            hello(peer, token, struct.pack(">HHB", 1, 0x008f, 1))
            kind, body = read(peer)
            version, capabilities, epoch, generation = struct.unpack(">HHQQ", body)
            assert (kind, version, capabilities) == (2, 1, 0x008f)
            for index, (request, expected) in enumerate([
                (b"\x01com.apple.finder", 1), (b"\x02com.apple.finder", 1),
                (b"\x03\x00\x01com.apple.finder", 1), (b"\x04\x01", 1),
                (b"\x05\x00\x03" + b"1" * 32 + b"com.apple.finder", 1),
                (b"\x01/bin/sh", 4), (b"\x03\xff\x01com.apple.finder", 4),
                (b"\x03\x00\x10com.apple.finder", 4), (b"\x04\x02", 4),
                (b"\x05\x01\x04" + b"1" * 32 + b"com.apple.finder", 4),
                (b"\x99/bin/sh", 4),
            ], 1):
                time.sleep(0.17)
                write(peer, 23, control(epoch, generation - 1, index) + request)
                write(peer, 23, control(epoch, generation, index) + request)
                while True:
                    packet, body = read(peer)
                    if packet == 6:
                        write(peer, 6, struct.pack(">Q", epoch))
                        continue
                    assert packet == 23 and body == struct.pack(">QQB", generation, index, expected)
                    break
                write(peer, 23, control(epoch, generation, index) + request)
            write(peer, 7, control(epoch, generation, 12) + b"0" * 9)
            while True:
                try:
                    assert read(peer)[0] == 6, "control socket must never contain media"
                except (EOFError, ConnectionResetError):
                    break
        time.sleep(1.22)
        token = reopen()
        with connect() as peer:
            hello(peer, token, struct.pack(">HH", 1, 0x008f))
            kind, body = read(peer)
            version, capabilities, epoch, generation = struct.unpack(">HHQQ", body)
            assert (kind, version, capabilities) == (2, 1, 15)
            wait_frame(peer, epoch, 4)
            write(peer, 23, control(epoch, generation, 1) + b"\x04\x01")
            try:
                while peer.recv(65536):
                    pass
            except ConnectionResetError:
                pass

        time.sleep(1.22)
        token = reopen()
        with connect() as peer:
            hello(peer, token, struct.pack(">HH", 1, 31))
            kind, body = read(peer)
            _, _, epoch, generation = struct.unpack(">HHQQ", body)
            assert kind == 2
            wait_frame(peer, epoch, 4)
            write(peer, 15, control(epoch, generation, 1) + b"\x01")
            assert wait_frame(peer, epoch, 4)[12] & 4 != 0
            write(peer, 13, struct.pack(">QB", epoch, 1))
            while peer.recv(65536):
                pass
        time.sleep(1.22)
        token = reopen()
        with connect() as peer:
            hello(peer, token, struct.pack(">HHB", 1, 0x008f, 1))
            kind, body = read(peer)
            _, _, epoch, generation = struct.unpack(">HHQQ", body)
            assert kind == 2
            write(peer, 23, control(epoch, generation, 1) + b"\x99")
            assert wait_frame(peer, epoch, 23) == struct.pack(">QQB", generation, 1, 1)

        # Focus capability is media-only; missing the underlying virtual input suppresses its echo.
        for offered, expected in [(0x067f, 0x067f), (0x025f, 0x005f)]:
            time.sleep(1.22)
            token = reopen()
            with connect() as peer:
                hello(peer, token, struct.pack(">HH", 1, offered))
                kind, body = read(peer)
                version, capabilities, epoch, generation = struct.unpack(">HHQQ", body)
                assert (kind, version, capabilities) == (2, 1, expected)
                wait_frame(peer, epoch, 4)
                wait_frame(peer, epoch, 5)
                if expected & 0x0200:
                    focus = b"\x01" + struct.pack(">Q", 1) + bytes(16)
                    write(peer, 26, control(epoch, generation-1, 2) + focus)
                    write(peer, 26, control(epoch, generation, 2) + focus)
                    assert wait_frame(peer, epoch, 27) == struct.pack(">QQQB", epoch, generation, 2, 2) + bytes(28)
                    payload = bytes(16) + struct.pack(">QB", 1, 1) + "你好🙂".encode()
                    write(peer, 28, control(epoch, generation, 3) + payload)
                    assert wait_frame(peer, epoch, 29) == struct.pack(">QQQ", epoch, generation, 3) + bytes(16) + struct.pack(">QB", 1, 2)
                    peer.sendall(struct.pack(">BI", 28, 65586))
                    try:
                        while peer.recv(65536):
                            pass
                    except ConnectionResetError:
                        pass
                else:
                    write(peer, 13, struct.pack(">QB", epoch, 1))
                    while peer.recv(65536):
                        pass

        # An ordinary legacy cast resets the previously selected receiver watch mode.
        time.sleep(1.22)
        token = reopen()
        with connect() as peer:
            hello(peer, token)
            assert read(peer)[0] == 2

        time.sleep(1.22)
        token = reopen()
        with connect() as peer:
            hello(peer, token, struct.pack(">HHB", 1, 0x038f, 1))
            kind, body = read(peer)
            version, capabilities, epoch, generation = struct.unpack(">HHQQ", body)
            assert (kind, version, capabilities) == (2, 1, 0x018f)
            prefix = struct.pack(">Q", generation)

            def productivity(packet, sequence, payload):
                write(peer, packet, control(epoch, generation, sequence) + payload)

            def terminal_until(needle):
                output = b""
                while needle not in output:
                    payload = wait_frame(peer, epoch, 25)
                    assert payload.startswith(prefix + b"\x01")
                    output += payload[9:]
                    assert len(output) <= 8192
                return output

            productivity(24, 4, b"\x01")
            assert wait_frame(peer, epoch, 24) == prefix + b"\x01"
            productivity(24, 5, b"\x00")
            productivity(25, 6, struct.pack(">BHH", 0, 80, 24))
            assert wait_frame(peer, epoch, 25) == prefix + b"\x02"
            productivity(25, 7, struct.pack(">BHH", 0, 80, 24))
            assert wait_frame(peer, epoch, 25) == prefix + b"\x00"
            terminal_until(b"aico$ ")
            productivity(25, 8, struct.pack(">BHH", 2, 91, 33))
            productivity(25, 9, b"\x01stty size; id -u; sleep 60 & echo CHILD:$!\r")
            output = terminal_until(b"aico$ ")
            assert b"33 91\r\n" in output and f"\r\n{os.getuid()}\r\n".encode() in output
            import re
            child_pid = int(re.search(rb"CHILD:(\d+)", output)[1])
            assert subprocess.run(["kill", "-0", str(child_pid)], capture_output=True).returncode == 0
            productivity(23, 10, b"\x04\x01")
            assert wait_frame(peer, epoch, 23) == struct.pack(">QQB", generation, 10, 1)
        # Socket loss closes and reaps the PTY and its background child.
        poll(lambda: subprocess.run(["kill", "-0", str(child_pid)], capture_output=True).returncode != 0)
        time.sleep(1.22)
        token = reopen()
        with connect() as peer:
            hello(peer, token, struct.pack(">HHB", 1, 0x038f, 1))
            kind, body = read(peer)
            _, _, epoch, generation = struct.unpack(">HHQQ", body)
            assert kind == 2
            prefix = struct.pack(">Q", generation)
            productivity(25, 7, struct.pack(">BHH", 0, 80, 24))
            assert wait_frame(peer, epoch, 25) == struct.pack(">QB", generation, 0)
            productivity(25, 8, b"\x03")
            # The shell prompt may have arrived before the explicit close.
            while (reply := wait_frame(peer, epoch, 25))[8] == 1:
                pass
            assert reply == struct.pack(">QB", generation, 4)
            productivity(25, 9, struct.pack(">BHH", 0, 80, 24))
            assert wait_frame(peer, epoch, 25) == struct.pack(">QB", generation, 0)
            terminal_until(b"aico$ ")
            productivity(25, 10, b"\x01sleep 60 & echo EXIT_CHILD:$!\r")
            output = terminal_until(b"aico$ ")
            child = int(re.search(rb"EXIT_CHILD:(\d+)", output)[1])
            productivity(25, 11, b"\x01exit\r")
            while (reply := wait_frame(peer, epoch, 25))[8] == 1:
                pass
            assert reply == struct.pack(">QB", generation, 4)
            poll(lambda: subprocess.run(["kill", "-0", str(child)], capture_output=True).returncode != 0)

        events = poll(lambda: (rows := json.loads((root / "diagnostics.json").read_text()))
                      and any(event["kind"] == "receiver_timeout" for event in rows) and rows)
        # Two earlier STOPs: watch-mode release and the media pair without virtual input.
        assert sum(event["kind"] == "receiver_stop" for event in events) == len(stops) + 2
        assert len(events) == 256 and any(row["kind"] == "receiver_sample" for row in events)
        seeds = [row["values"]["index"] for row in events if row["kind"] == "fixture_seed"]
        assert seeds == list(range(seeds[0], 300)) and seeds[0] > 44
        exported = json.dumps(events)
        assert all(value not in exported for value in (root / "grant").read_text().splitlines())
        print(f"30 synthetic reentries; hello to first frame {min(timings):.3f}–{max(timings):.3f}s")
        print(f"Synthetic STOP to socket close {min(stops):.3f}–{max(stops):.3f}s")
        (root / "devices").write_text("fixture:3:unauthorized unrelated:4:unauthorized")
        poll(lambda: "USB 调试待授权" in (root / "status").read_text())
        assert poll(lambda: (root / "reconnect").read_text()).splitlines() == ["3"]
        (root / "mapping").unlink()
        (root / "devices").write_text("fixture:5")
        poll(lambda: (root / "mapping").read_text())
        reopen()
        print("Passed ADB key readiness, unauthorized status and targeted USB recovery")
        print("Passed version/capability, token, frame bounds, USB ownership, generation, stop, watch/quality, virtual input, Phase 4 actions, diagnostics and Phase 5 control isolation and Phase 6 PTY checks")
    finally:
        host.terminate()
        host.wait(timeout=5)


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "fake":
        sys.exit(fake_adb(Path(sys.argv[2]), sys.argv[3:]))
    with tempfile.TemporaryDirectory(prefix="aico-cast-session-") as temporary:
        run(Path(temporary))
