import AppIntents
import CryptoKit
import Foundation
import SwiftUI
@_weakLinked import AlarmKit

// MARK: - Bridge Functions

enum AlarmsFunctions {

    // MARK: Alarms.Status

    class Status: BridgeFunction {
        func execute(parameters: [String: Any]) throws -> [String: Any] {
            guard #available(iOS 26.0, *) else {
                return BridgeResponse.success(data: [
                    "supported": false,
                    "authorization": "denied",
                    "exact": false,
                    "fullScreen": false,
                ])
            }

            return BridgeResponse.success(data: [
                "supported": true,
                "authorization": AlarmsKitBridge.authorizationName(AlarmManager.shared.authorizationState),
                "exact": true,
                "fullScreen": true,
            ])
        }
    }

    // MARK: Alarms.RequestPermission

    class RequestPermission: BridgeFunction {
        func execute(parameters: [String: Any]) throws -> [String: Any] {
            guard #available(iOS 26.0, *) else {
                AlarmsEvents.permissionChanged("denied")

                return BridgeResponse.success(data: ["requested": false])
            }

            Task {
                let state = (try? await AlarmManager.shared.requestAuthorization()) ?? .denied
                AlarmsEvents.permissionChanged(AlarmsKitBridge.authorizationName(state))
            }

            return BridgeResponse.success(data: ["requested": true])
        }
    }

    // MARK: Alarms.Schedule

    class Schedule: BridgeFunction {
        func execute(parameters: [String: Any]) throws -> [String: Any] {
            guard let id = parameters["id"] as? String, !id.isEmpty else {
                return BridgeResponse.error(code: "INVALID_PARAMETERS", message: "id is required")
            }
            guard let firesAt = AlarmsStore.number(parameters["firesAt"]) else {
                return BridgeResponse.error(code: "INVALID_PARAMETERS", message: "firesAt is required")
            }

            guard #available(iOS 26.0, *) else {
                return BridgeResponse.success(data: ["scheduled": false, "reason": "unsupported"])
            }

            let spec = AlarmSpec(
                id: id,
                firesAt: firesAt,
                title: parameters["title"] as? String ?? "Alarm",
                stopLabel: parameters["stopLabel"] as? String ?? "Stop",
                repeatLabel: parameters["repeatLabel"] as? String,
                repeatSeconds: AlarmsStore.number(parameters["repeatSeconds"]),
                url: parameters["url"] as? String,
                tint: parameters["tint"] as? String
            )

            let attempt = AlarmsKitBridge.AlarmAttempt()
            let result = AlarmsKitBridge.blocking(timeout: 60) {
                await AlarmsKitBridge.schedule(spec, isAbandoned: attempt.isAbandoned)
            }
            if result == nil {
                attempt.abandon()
            }

            switch result {
            case .some(nil):
                return BridgeResponse.success(data: ["scheduled": true])
            case .some(let reason?):
                return BridgeResponse.success(data: ["scheduled": false, "reason": reason])
            case .none:
                return BridgeResponse.success(data: ["scheduled": false, "reason": "timeout"])
            }
        }
    }

    // MARK: Alarms.Cancel

    class Cancel: BridgeFunction {
        func execute(parameters: [String: Any]) throws -> [String: Any] {
            guard let id = parameters["id"] as? String, !id.isEmpty else {
                return BridgeResponse.error(code: "INVALID_PARAMETERS", message: "id is required")
            }

            if #available(iOS 26.0, *) {
                AlarmsKitBridge.cancel(id)
            }

            return BridgeResponse.success(data: ["cancelled": true])
        }
    }

    // MARK: Alarms.CancelAll

    class CancelAll: BridgeFunction {
        func execute(parameters: [String: Any]) throws -> [String: Any] {
            if #available(iOS 26.0, *) {
                for spec in AlarmsStore.all() {
                    AlarmsKitBridge.cancel(spec.id)
                }
            }

            return BridgeResponse.success(data: ["cancelled": true])
        }
    }

    // MARK: Alarms.Scheduled

    class Scheduled: BridgeFunction {
        func execute(parameters: [String: Any]) throws -> [String: Any] {
            guard #available(iOS 26.0, *) else {
                return BridgeResponse.success(data: ["alarms": []])
            }

            let live = (try? AlarmManager.shared.alarms) ?? []
            let states = Dictionary(live.map { ($0.id, $0.state) }, uniquingKeysWith: { first, _ in first })

            var alarms: [[String: Any]] = []

            for spec in AlarmsStore.all() {
                guard let state = states[AlarmsStore.uuid(for: spec.id)] else {
                    AlarmsStore.remove(spec.id)
                    continue
                }

                var entry: [String: Any] = [
                    "id": spec.id,
                    "title": spec.title,
                    "firesAt": Int(spec.firesAt),
                    "ringing": state == .alerting,
                ]
                if let url = spec.url { entry["url"] = url }
                alarms.append(entry)
            }

            return BridgeResponse.success(data: ["alarms": alarms])
        }
    }
}

// MARK: - Stored alarms

/// What the app asked for, kept so the repeat button can ring the same alarm
/// again and Scheduled can report titles. AlarmKit only knows UUIDs.
struct AlarmSpec: Codable {
    var id: String
    var firesAt: Double
    var title: String
    var stopLabel: String
    var repeatLabel: String?
    var repeatSeconds: Double?
    var url: String?
    var tint: String?
}

enum AlarmsStore {
    private static let key = "techenby.alarms.specs"
    private static let lock = NSLock()

    static func all() -> [AlarmSpec] {
        lock.lock()
        defer { lock.unlock() }

        return Array(read().values)
    }

    static func spec(_ id: String) -> AlarmSpec? {
        lock.lock()
        defer { lock.unlock() }

        return read()[id]
    }

    static func save(_ spec: AlarmSpec) {
        lock.lock()
        defer { lock.unlock() }

        var specs = read()
        specs[spec.id] = spec
        write(specs)
    }

    static func remove(_ id: String) {
        lock.lock()
        defer { lock.unlock() }

        var specs = read()
        specs.removeValue(forKey: id)
        write(specs)
    }

    /// The same app id always maps to the same AlarmKit UUID, so an alarm can
    /// be replaced or cancelled after the app restarts.
    static func uuid(for id: String) -> UUID {
        if let uuid = UUID(uuidString: id) {
            return uuid
        }

        var bytes = Array(SHA256.hash(data: Data("techenby.alarms:\(id)".utf8)).prefix(16))
        bytes[6] = (bytes[6] & 0x0F) | 0x50
        bytes[8] = (bytes[8] & 0x3F) | 0x80

        return UUID(uuid: (
            bytes[0], bytes[1], bytes[2], bytes[3], bytes[4], bytes[5], bytes[6], bytes[7],
            bytes[8], bytes[9], bytes[10], bytes[11], bytes[12], bytes[13], bytes[14], bytes[15]
        ))
    }

    static func number(_ value: Any?) -> Double? {
        switch value {
        case let value as Double: return value
        case let value as Int: return Double(value)
        case let value as NSNumber: return value.doubleValue
        case let value as String: return Double(value)
        default: return nil
        }
    }

    private static func read() -> [String: AlarmSpec] {
        guard let data = UserDefaults.standard.data(forKey: key) else {
            return [:]
        }

        return (try? JSONDecoder().decode([String: AlarmSpec].self, from: data)) ?? [:]
    }

    private static func write(_ specs: [String: AlarmSpec]) {
        UserDefaults.standard.set(try? JSONEncoder().encode(specs), forKey: key)
    }
}

// MARK: - Events

enum AlarmsEvents {
    static func stopped(_ id: String, url: String?) {
        var payload: [String: Any] = ["id": id]
        if let url { payload["url"] = url }
        send("Techenby\\Alarms\\Events\\AlarmStopped", payload)
    }

    static func repeated(_ id: String, firesAt: Double) {
        send("Techenby\\Alarms\\Events\\AlarmRepeated", ["id": id, "firesAt": Int(firesAt)])
    }

    static func permissionChanged(_ authorization: String) {
        send("Techenby\\Alarms\\Events\\PermissionChanged", ["authorization": authorization])
    }

    private static func send(_ event: String, _ payload: [String: Any]) {
        DispatchQueue.main.async {
            LaravelBridge.shared.send?(event, payload)
        }
    }
}

// MARK: - AlarmKit

@available(iOS 26.0, *)
struct NativePHPAlarmMetadata: AlarmMetadata {}

@available(iOS 26.0, *)
enum AlarmsKitBridge {
    static func authorizationName(_ state: AlarmManager.AuthorizationState) -> String {
        switch state {
        case .authorized: return "authorized"
        case .denied: return "denied"
        case .notDetermined: return "notDetermined"
        @unknown default: return "denied"
        }
    }

    /// Schedule (or replace) an alarm. Returns nil when it is scheduled, or
    /// why it isn't: "denied", "failed" or "timeout". A caller that stopped
    /// waiting (the user took too long on the permission prompt) has already
    /// told PHP "no", so the alarm must not be scheduled behind its back.
    static func schedule(_ spec: AlarmSpec, isAbandoned: @escaping @Sendable () -> Bool = { false }) async -> String? {
        let manager = AlarmManager.shared

        var state = manager.authorizationState
        if state == .notDetermined {
            state = (try? await manager.requestAuthorization()) ?? .denied
            AlarmsEvents.permissionChanged(authorizationName(state))
        }
        guard state == .authorized else {
            return "denied"
        }
        guard !isAbandoned() else {
            return "timeout"
        }

        let uuid = AlarmsStore.uuid(for: spec.id)
        try? manager.cancel(id: uuid)

        let secondaryButton = spec.repeatLabel.flatMap { label -> AlarmButton? in
            spec.repeatSeconds == nil ? nil : AlarmButton(
                text: LocalizedStringResource(stringLiteral: label),
                textColor: .white,
                systemImageName: "repeat"
            )
        }

        // iOS 26.1 draws its own Stop button and ignores stopButton, but this
        // initializer is the one every iOS 26 SDK has.
        let alert = AlarmPresentation.Alert(
            title: LocalizedStringResource(stringLiteral: spec.title),
            stopButton: AlarmButton(
                text: LocalizedStringResource(stringLiteral: spec.stopLabel),
                textColor: .white,
                systemImageName: "stop.circle"
            ),
            secondaryButton: secondaryButton,
            secondaryButtonBehavior: secondaryButton == nil ? nil : .custom
        )

        let attributes = AlarmAttributes<NativePHPAlarmMetadata>(
            presentation: AlarmPresentation(alert: alert),
            metadata: NativePHPAlarmMetadata(),
            tintColor: color(spec.tint)
        )

        let stopIntent: any LiveActivityIntent = spec.url == nil
            ? StopAlarmIntent(alarmId: spec.id)
            : StopAlarmAndOpenIntent(alarmId: spec.id)

        let configuration = AlarmManager.AlarmConfiguration<NativePHPAlarmMetadata>(
            schedule: .fixed(Date(timeIntervalSince1970: max(spec.firesAt, Date().timeIntervalSince1970 + 1))),
            attributes: attributes,
            stopIntent: stopIntent,
            secondaryIntent: secondaryButton == nil ? nil : RepeatAlarmIntent(alarmId: spec.id)
        )

        do {
            _ = try await manager.schedule(id: uuid, configuration: configuration)

            if isAbandoned() {
                try? manager.cancel(id: uuid)

                return "timeout"
            }

            AlarmsStore.save(spec)

            return nil
        } catch {
            print("Alarms.Schedule error: \(error)")

            return "failed"
        }
    }

    static func cancel(_ id: String) {
        let uuid = AlarmsStore.uuid(for: id)
        try? AlarmManager.shared.stop(id: uuid)
        try? AlarmManager.shared.cancel(id: uuid)
        AlarmsStore.remove(id)
    }

    /// Run async AlarmKit work from a synchronous bridge call. Returns nil
    /// when it takes longer than the timeout, such as a permission prompt
    /// left open.
    static func blocking<T>(timeout: TimeInterval = 30, _ work: @escaping @Sendable () async -> T) -> T? {
        let semaphore = DispatchSemaphore(value: 0)
        let box = ResultBox<T>()

        Task.detached {
            box.value = await work()
            semaphore.signal()
        }

        return semaphore.wait(timeout: .now() + timeout) == .success ? box.value : nil
    }

    final class AlarmAttempt: @unchecked Sendable {
        private let lock = NSLock()
        private var abandoned = false

        func abandon() {
            lock.lock()
            abandoned = true
            lock.unlock()
        }

        @Sendable func isAbandoned() -> Bool {
            lock.lock()
            defer { lock.unlock() }

            return abandoned
        }
    }

    private final class ResultBox<T>: @unchecked Sendable {
        var value: T?
    }

    private static func color(_ hex: String?) -> Color {
        guard let hex, let value = UInt32(hex.trimmingCharacters(in: CharacterSet(charactersIn: "#")), radix: 16) else {
            return .accentColor
        }

        return Color(
            red: Double((value >> 16) & 0xFF) / 255,
            green: Double((value >> 8) & 0xFF) / 255,
            blue: Double(value & 0xFF) / 255
        )
    }
}

// MARK: - Alarm buttons

@available(iOS 26.0, *)
struct StopAlarmIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Stop Alarm"
    static let isDiscoverable: Bool = false

    @Parameter(title: "Alarm")
    var alarmId: String

    init() {}

    init(alarmId: String) {
        self.alarmId = alarmId
    }

    func perform() async throws -> some IntentResult {
        AlarmsIntentActions.stop(alarmId, open: false)

        return .result()
    }
}

@available(iOS 26.0, *)
struct StopAlarmAndOpenIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Stop Alarm and Open"
    static let isDiscoverable: Bool = false
    static let openAppWhenRun: Bool = true

    @Parameter(title: "Alarm")
    var alarmId: String

    init() {}

    init(alarmId: String) {
        self.alarmId = alarmId
    }

    func perform() async throws -> some IntentResult {
        AlarmsIntentActions.stop(alarmId, open: true)

        return .result()
    }
}

@available(iOS 26.0, *)
struct RepeatAlarmIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Repeat Alarm"
    static let isDiscoverable: Bool = false

    @Parameter(title: "Alarm")
    var alarmId: String

    init() {}

    init(alarmId: String) {
        self.alarmId = alarmId
    }

    func perform() async throws -> some IntentResult {
        guard var spec = AlarmsStore.spec(alarmId), let seconds = spec.repeatSeconds else {
            try? AlarmManager.shared.stop(id: AlarmsStore.uuid(for: alarmId))

            return .result()
        }

        try? AlarmManager.shared.stop(id: AlarmsStore.uuid(for: alarmId))

        spec.firesAt = Date().timeIntervalSince1970 + seconds

        if await AlarmsKitBridge.schedule(spec) == nil {
            AlarmsEvents.repeated(spec.id, firesAt: spec.firesAt)
        }

        return .result()
    }
}

@available(iOS 26.0, *)
enum AlarmsIntentActions {
    static func stop(_ id: String, open: Bool) {
        let url = AlarmsStore.spec(id)?.url

        try? AlarmManager.shared.stop(id: AlarmsStore.uuid(for: id))
        AlarmsStore.remove(id)
        AlarmsEvents.stopped(id, url: url)

        if open, let url, let link = URL(string: url) {
            DispatchQueue.main.async {
                DeepLinkRouter.shared.handle(url: link)
            }
        }
    }
}
