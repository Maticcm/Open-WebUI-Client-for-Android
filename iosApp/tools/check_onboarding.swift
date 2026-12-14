import Foundation
import Vision

// Validate rendered simulator pixels, including wrapped headings, without logging
// recognized content. Run only on a fresh signed-out simulator.
let request = VNRecognizeTextRequest()
request.recognitionLevel = .accurate
request.recognitionLanguages = ["en-US"]
let image = URL(fileURLWithPath: CommandLine.arguments[1])
try VNImageRequestHandler(url: image, options: [:]).perform([request])
let words = (request.results ?? []).compactMap { $0.topCandidates(1).first?.string }
    .joined(separator: " ").lowercased()
for label in ["connect to your", "server", "email", "password", "sign in"] {
    guard words.contains(label) else {
        print("Missing onboarding text in \(image.lastPathComponent) — \(label)")
        exit(1)
    }
}
print("Onboarding text found in \(image.lastPathComponent)")
