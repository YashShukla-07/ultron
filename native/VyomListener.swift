import Foundation
import AVFoundation
import Speech

// VyomListener - the native macOS voice engine for Vyom.
//
// Uses Apple's on-device speech recognizer (SFSpeechRecognizer) with acoustic
// echo cancellation (AVAudioEngine voice processing), so it's fast, streams as
// you speak, works offline, and never hears Vyom's own voice.
//
// It runs as a subprocess of the Java app and speaks a tiny line protocol:
//   stdout (events):  {"event":"ready"} {"event":"wake"} {"event":"command","text":"..."}
//                     {"event":"interrupt"} {"event":"error","msg":"..."}
//   stdin  (control): "speaking on" | "speaking off" | "arm"
//
// "Hey Vyom, <cmd>" or "Vyom, <cmd>" -> command. A bare "Vyom" -> wake (arm), then
// the next utterance is the command. While Vyom speaks, only a short "stop"/"vyom"
// counts (barge-in). Java sends "arm" to keep listening between conversation turns.

setvbuf(stdout, nil, _IOLBF, 0)

func emit(_ dict: [String: Any]) {
    if let data = try? JSONSerialization.data(withJSONObject: dict),
       let s = String(data: data, encoding: .utf8) {
        print(s)
    }
}

final class VyomListener: NSObject {
    private let engine = AVAudioEngine()
    private let recognizer = SFSpeechRecognizer(locale: Locale(identifier: "en-US"))
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?

    private var speaking = false
    private var armed = false
    private var wakeEmitted = false

    private var currentText = ""
    private var lastChange = Date()
    private let endpoint = 0.8      // seconds of no change = end of utterance
    private var endTimer: Timer?

    private let wakeTokens = ["hey vyom", "ok vyom", "okay vyom", "hey viom", "vyom", "viom", "byom", "vium", "beyom"]
    private let interruptWords = ["stop", "vyom", "viom", "quiet", "cancel", "enough", "wait"]

    func start() {
        SFSpeechRecognizer.requestAuthorization { status in
            guard status == .authorized else { emit(["event": "error", "msg": "speech not authorized"]); exit(1) }
            DispatchQueue.main.async { self.begin() }
        }
        DispatchQueue.global().async { self.readStdin() }
    }

    private func begin() {
        guard let recognizer = recognizer, recognizer.isAvailable else {
            emit(["event": "error", "msg": "recognizer unavailable"]); exit(1)
        }
        do {
            let input = engine.inputNode
            try? input.setVoiceProcessingEnabled(true)   // acoustic echo cancellation
            startTask()
            let fmt = input.outputFormat(forBus: 0)
            input.installTap(onBus: 0, bufferSize: 1024, format: fmt) { [weak self] buf, _ in
                self?.request?.append(buf)
            }
            engine.prepare()
            try engine.start()
            endTimer = Timer.scheduledTimer(withTimeInterval: 0.2, repeats: true) { [weak self] _ in self?.checkEndpoint() }
            emit(["event": "ready"])
        } catch {
            emit(["event": "error", "msg": "\(error.localizedDescription)"]); exit(1)
        }
    }

    private func startTask() {
        let req = SFSpeechAudioBufferRecognitionRequest()
        req.shouldReportPartialResults = true
        if #available(macOS 13.0, *) { req.requiresOnDeviceRecognition = true }
        request = req
        currentText = ""
        wakeEmitted = false
        task = recognizer?.recognitionTask(with: req) { [weak self] result, error in
            guard let self = self else { return }
            if let result = result {
                self.currentText = result.bestTranscription.formattedString
                self.lastChange = Date()
                self.process(self.currentText, isFinal: false)   // early wake detection on partials
            }
            if error != nil { self.restart() }
        }
    }

    private func restart() {
        task?.cancel(); task = nil
        request?.endAudio(); request = nil
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.05) { [weak self] in self?.startTask() }
    }

    // finalize an utterance after a short pause (Siri-like endpointing)
    private func checkEndpoint() {
        if currentText.isEmpty { return }
        if Date().timeIntervalSince(lastChange) >= endpoint {
            let text = currentText
            process(text, isFinal: true)
            restart()
        }
    }

    private func process(_ raw: String, isFinal: Bool) {
        let text = raw.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
        if text.isEmpty { return }

        if speaking {   // Vyom is talking - a short "stop"/"vyom" is a barge-in
            let words = text.split(separator: " ")
            if words.count <= 3 && interruptWords.contains(where: { text.contains($0) }) {
                emit(["event": "interrupt"])
            }
            return
        }

        let (found, after) = wakeSplit(text)
        if found {
            if after.isEmpty {
                if !wakeEmitted { wakeEmitted = true; armed = true; emit(["event": "wake"]) }
            } else if isFinal {
                emit(["event": "command", "text": after]); armed = false
            }
        } else if armed && isFinal {
            emit(["event": "command", "text": text]); armed = false
        }
    }

    private func wakeSplit(_ text: String) -> (Bool, String) {
        for tok in wakeTokens {
            if let r = text.range(of: tok) {
                let after = String(text[r.upperBound...]).trimmingCharacters(in: CharacterSet(charactersIn: " ,.!?-"))
                return (true, after)
            }
        }
        return (false, "")
    }

    private func readStdin() {
        while let line = readLine() {
            switch line.trimmingCharacters(in: .whitespaces) {
            case "speaking on":  speaking = true
            case "speaking off": speaking = false
            case "arm":          armed = true
            default: break
            }
        }
        exit(0)   // parent closed the pipe
    }
}

let listener = VyomListener()
listener.start()
RunLoop.main.run()
