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
let supporter = CommandLine.arguments.dropFirst(2).first == "supporter"
let expected = supporter ? ["thank you", "supporting", "continue"]
                         : ["connect to your", "server", "check server", "proxy path"]
if !supporter && (words.contains("email") || words.contains("password")) {
    print("Credentials requested before checking the server")
    exit(1)
}
if !supporter && words.contains("thank you") {
    print("Unexpected appreciation screen")
    exit(1)
}
for label in expected {
    guard words.contains(label) else {
        print("Missing expected text in \(image.lastPathComponent) — \(label)")
        exit(1)
    }
}
print("Expected text found in \(image.lastPathComponent)")
