// notebook-watch: reports screen lock/unlock and sleep of this Mac to an ntfy topic, so the
// Zeiterfassung app can start/stop tracking ("notebook unlocked = working").
//
// Usage:
//   notebook-watch <topic> [server]                      run (normally via the LaunchAgent)
//   notebook-watch --test locked|unlocked <topic> [server]   send one event and exit
//
// Events are written to a queue file first and removed once the server accepted them, so an
// event at going to sleep (network already down) is sent after waking, with its original time.

import AppKit
import CoreGraphics
import Foundation

let defaultServer = "https://ntfy.sh"
let supportDir = FileManager.default.homeDirectoryForCurrentUser
    .appendingPathComponent("Library/Application Support/notebook-watch", isDirectory: true)
let queueFile = supportDir.appendingPathComponent("queue.jsonl")
let stateFile = supportDir.appendingPathComponent("last-state")

func log(_ message: String) {
    FileHandle.standardError.write("\(ISO8601DateFormatter().string(from: Date())) \(message)\n".data(using: .utf8)!)
}

func timestamp(_ date: Date) -> String {
    let formatter = ISO8601DateFormatter()
    formatter.timeZone = TimeZone.current
    formatter.formatOptions = [.withInternetDateTime]
    return formatter.string(from: date) // 2026-12-16T08:03:12+01:00
}

final class Reporter {
    let url: URL
    private let lock = NSLock()

    init(server: String, topic: String) {
        url = URL(string: server.trimmingCharacters(in: CharacterSet(charactersIn: "/")) + "/" + topic)!
        try? FileManager.default.createDirectory(at: supportDir, withIntermediateDirectories: true)
    }

    /// Queues a state change; repeats of the last state (lock followed by sleep) are skipped.
    func record(_ state: String, at date: Date = Date()) {
        lock.lock()
        defer { lock.unlock() }
        let last = try? String(contentsOf: stateFile, encoding: .utf8)
        if last == state { return }
        try? state.write(to: stateFile, atomically: true, encoding: .utf8)
        let body: [String: Any] = ["v": 1, "state": state, "time": timestamp(date)]
        guard let data = try? JSONSerialization.data(withJSONObject: body, options: [.withoutEscapingSlashes, .sortedKeys]),
              let line = String(data: data, encoding: .utf8) else { return }
        let existing = (try? String(contentsOf: queueFile, encoding: .utf8)) ?? ""
        try? (existing + line + "\n").write(to: queueFile, atomically: true, encoding: .utf8)
        log("queued \(state)")
    }

    /// Sends queued events in order; stops at the first failure and keeps the rest for later.
    func flush() {
        lock.lock()
        defer { lock.unlock() }
        guard let text = try? String(contentsOf: queueFile, encoding: .utf8) else { return }
        var lines = text.split(separator: "\n").map(String.init)
        while let line = lines.first {
            guard send(line) else { break }
            lines.removeFirst()
        }
        let rest = lines.isEmpty ? "" : lines.joined(separator: "\n") + "\n"
        try? rest.write(to: queueFile, atomically: true, encoding: .utf8)
    }

    private func send(_ line: String) -> Bool {
        var request = URLRequest(url: url, timeoutInterval: 10)
        request.httpMethod = "POST"
        request.httpBody = line.data(using: .utf8)
        request.setValue("min", forHTTPHeaderField: "Priority") // quiet if someone subscribes in the ntfy app
        let done = DispatchSemaphore(value: 0)
        var ok = false
        URLSession.shared.dataTask(with: request) { _, response, error in
            if let http = response as? HTTPURLResponse, http.statusCode == 200 {
                ok = true
            } else {
                log("send failed: \(error?.localizedDescription ?? "HTTP \((response as? HTTPURLResponse)?.statusCode ?? 0)")")
            }
            done.signal()
        }.resume()
        done.wait()
        if ok { log("sent \(line)") }
        return ok
    }
}

func screenIsLocked() -> Bool {
    let session = CGSessionCopyCurrentDictionary() as? [String: Any]
    return (session?["CGSSessionScreenIsLocked"] as? Bool) ?? false
}

// MARK: - main

var args = Array(CommandLine.arguments.dropFirst())
var testState: String?
if args.first == "--test" {
    guard args.count >= 3, ["locked", "unlocked"].contains(args[1]) else {
        print("Usage: notebook-watch --test locked|unlocked <topic> [server]")
        exit(2)
    }
    testState = args[1]
    args.removeFirst(2)
}
guard let topic = args.first, topic.range(of: "^[-_A-Za-z0-9]{1,64}$", options: .regularExpression) != nil else {
    print("Usage: notebook-watch <topic> [server]")
    exit(2)
}
let reporter = Reporter(server: args.count > 1 ? args[1] : defaultServer, topic: topic)

if let state = testState {
    try? FileManager.default.removeItem(at: stateFile) // always send in test mode
    reporter.record(state)
    reporter.flush()
    let pending = (try? String(contentsOf: queueFile, encoding: .utf8)) ?? ""
    print(pending.isEmpty ? "Gesendet: \(state)" : "Nicht gesendet, liegt in der Warteschlange: \(queueFile.path)")
    exit(pending.isEmpty ? 0 : 1)
}

let work = DispatchQueue(label: "notebook-watch")
func report(_ state: String) {
    let now = Date()
    work.async {
        reporter.record(state, at: now)
        reporter.flush()
    }
}

let distributed = DistributedNotificationCenter.default()
distributed.addObserver(forName: NSNotification.Name("com.apple.screenIsLocked"), object: nil, queue: .main) { _ in report("locked") }
distributed.addObserver(forName: NSNotification.Name("com.apple.screenIsUnlocked"), object: nil, queue: .main) { _ in report("unlocked") }
let workspace = NSWorkspace.shared.notificationCenter
workspace.addObserver(forName: NSWorkspace.willSleepNotification, object: nil, queue: .main) { _ in report("locked") }
workspace.addObserver(forName: NSWorkspace.didWakeNotification, object: nil, queue: .main) { _ in
    work.async { reporter.flush() } // the network may need a moment; the timer retries
}
// Retry pending events once a minute (e.g. no network right after waking).
Timer.scheduledTimer(withTimeInterval: 60, repeats: true) { _ in work.async { reporter.flush() } }

log("started for topic \(topic)")
report(screenIsLocked() ? "locked" : "unlocked")
RunLoop.main.run()
