"""Small deterministic OpenAI-compatible provider for disposable UI tests."""

import argparse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import time


MODEL = "fixture-model"
MODELS = (MODEL, "fixture-notes")
ANSWER = "This is the deterministic Android test response."
READING_DEMO = (
    "## A readable reply\n\n"
    "This local fixture checks **native Markdown**, spacious reading, and code.\n\n"
    "- First, choose a model.\n- Then, try a prompt.\n\n"
    "```kotlin\nval verified = true\n```\n\n"
    "| Surface | Result |\n| --- | --- |\n| Composer | Ready |\n| Sources | Available |"
)
SOURCES = [{"source": {"name": "Local reading fixture"}, "document": ["Synthetic reference excerpt."]}]
LONG_DEMO = "\n\n".join(f"## Section {index}\n\nThis section checks a stable reading position during a live stream."
                          for index in range(1, 21))


class FixtureHandler(BaseHTTPRequestHandler):
    def reply(self, body, status=200, content_type="application/json"):
        if isinstance(body, dict):
            body = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path.rstrip("/") == "/v1/models":
            self.reply({"object": "list", "data": [
                {"id": model, "object": "model", "created": 0, "owned_by": "local"} for model in MODELS
            ]})
        else:
            self.reply({"error": "Unsupported fixture route"}, 404)

    def do_POST(self):
        route = self.path.rstrip("/")
        if route not in ("/v1/chat/completions", "/v1/embeddings"):
            self.reply({"error": "Unsupported fixture route"}, 404)
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if not 0 < length <= 2 * 1024 * 1024:
                self.reply({"error": "Invalid fixture request size"}, 400)
                return
            request = json.loads(self.rfile.read(length))
            if not isinstance(request, dict):
                raise ValueError("Expected a JSON object")
        except ValueError:
            self.reply({"error": "Invalid JSON request"}, 400)
            return
        if route == "/v1/embeddings":
            inputs = request.get("input", [])
            inputs = inputs if isinstance(inputs, list) else [inputs]
            self.reply({"object": "list", "model": "fixture-embedding", "data": [
                {"object": "embedding", "index": index, "embedding": [1.0, 0.0, 0.0]}
                for index, _ in enumerate(inputs)
            ], "usage": {"prompt_tokens": 1, "total_tokens": 1}})
            return
        metadata = {"id": "chatcmpl-fixture", "created": 0, "model": MODEL}
        messages = request.get("messages", [])
        last_user = next((message.get("content") for message in reversed(messages)
                          if isinstance(message, dict) and message.get("role") == "user"), None)
        truncated = last_user == "Show the interrupted demo"
        reading_demo = truncated or last_user == "Show the reading demo"
        long_demo = last_user == "Show the scroll demo"
        image_resolved = isinstance(last_user, list) and any(
            isinstance(part, dict) and part.get("type") == "image_url" and
            str(part.get("image_url", {}).get("url", "")).startswith("data:image/")
            for part in last_user
        )
        document_retrieved = "marmalade-orbit-624" in json.dumps(messages)
        title_task = isinstance(last_user, str) and last_user.startswith(
            "### Task:\nGenerate a concise title summarizing the chat history."
        )
        if title_task:
            answer = json.dumps({"title": "Mobile fixture conversation"})
        elif reading_demo:
            answer = READING_DEMO
        elif long_demo:
            answer = LONG_DEMO
        elif image_resolved:
            answer = "Open WebUI resolved the attached image and sent its pixels to the provider."
        elif document_retrieved:
            answer = "The retrieved document contains the marker marmalade-orbit-624."
        else:
            answer = ANSWER
        if request.get("stream"):
            events = []
            if reading_demo:
                events.append(f"data: {json.dumps({'sources': SOURCES})}\n\n")
            chunks = []
            if reading_demo:
                chunks.append(({"reasoning_content": "Check the screen hierarchy before finalizing the layout."}, None))
            chunks.extend(({"content": answer[index:index + 36]}, None) for index in range(0, len(answer), 36))
            chunks.append(({}, "stop"))
            for delta, reason in chunks:
                event = dict(metadata, object="chat.completion.chunk", choices=[
                    {"index": 0, "delta": delta, "finish_reason": reason}
                ])
                events.append(f"data: {json.dumps(event)}\n\n")
            events.append("data: [DONE]\n\n")
            if truncated:
                # Sources, reasoning, then one text delta. End without finish_reason or [DONE].
                events = events[:3]
            parts = [event.encode() for event in events]
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream")
            self.send_header("Content-Length", str(sum(len(part) for part in parts)))
            self.end_headers()
            try:
                for part in parts:
                    self.wfile.write(part)
                    self.wfile.flush()
                    if reading_demo:
                        time.sleep(.25)
                    if long_demo:
                        time.sleep(.22)
            except (BrokenPipeError, ConnectionResetError):
                pass
        else:
            self.reply(dict(metadata, object="chat.completion", choices=[
                {"index": 0, "message": {"role": "assistant", "content": answer},
                 "finish_reason": "stop"}
            ], usage={"prompt_tokens": 1, "completion_tokens": 1, "total_tokens": 2}))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=19000)
    options = parser.parse_args()
    with ThreadingHTTPServer((options.host, options.port), FixtureHandler) as server:
        server.serve_forever()
