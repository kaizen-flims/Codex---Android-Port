"""Protocol integration test with a loopback Responses fixture. No credentials."""

import http.server
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import threading

requests = []
headers = []


class Server(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        request = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        requests.append(request)
        headers.append((self.path, self.headers.get("Authorization")))
        key = str(len(requests))
        events = [{"type": "response.created", "response": {"id": key}}]
        if len(requests) == 1:
            item = dict(
                type="function_call",
                call_id="call1",
                id="fc1",
                name="list_files",
                arguments=json.dumps({"path": ".", "offset": 0}),
            )
        else:
            item = dict(
                type="message",
                id="m1",
                role="assistant",
                content=[dict(type="output_text", text="Found README.md")],
            )
            events.extend(
                [
                    dict(
                        type="response.output_item.added", item=dict(item, content=[])
                    ),
                    dict(
                        type="response.output_text.delta",
                        item_id="m1",
                        delta="Found README.md",
                    ),
                ]
            )
        events.extend(
            [
                dict(type="response.output_item.done", item=item),
                dict(
                    type="response.completed",
                    response={"id": key, "status": "completed"},
                ),
            ]
        )
        payload = "".join("data: " + json.dumps(e) + "\n\n" for e in events).encode()
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)


server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Server)
threading.Thread(target=server.serve_forever, daemon=True).start()
with tempfile.TemporaryDirectory() as tmp:
    home = Path(tmp) / "codex"
    home.mkdir()
    (home / "config.toml").write_text(f"""model_provider = "fixture"
[model_providers.fixture]
name = "Local test"
base_url = "http://127.0.0.1:{server.server_port}/v1"
wire_api = "responses"
env_key = "ACCESS_TOKEN"
requires_openai_auth = false
supports_websockets = false
""")
    env = dict(
        PATH=os.environ["PATH"],
        HOME=tmp,
        CODEX_HOME=str(home),
        SHELL="/bin/sh",
        RUST_LOG="error",
        ACCESS_TOKEN="local-fixture-only",
    )
    with subprocess.Popen(
        sys.argv[1:], env=env, text=True, stdin=subprocess.PIPE, stdout=subprocess.PIPE
    ) as p:

        def send(**msg):
            print(json.dumps(msg), file=p.stdin, flush=True)

        def receive():
            obj = json.loads(p.stdout.readline())
            if "error" in obj or obj.get("method") == "error":
                raise RuntimeError(str(obj)[:600])
            return obj

        def call(id, method, **params):
            send(id=id, method=method, params=params)
            while True:
                msg = receive()
                if msg.get("id") == id and "method" not in msg:
                    return msg["result"]

        try:
            info = call(
                1,
                "initialize",
                clientInfo=dict(name="kaizen_android", version="0.1.0"),
                capabilities={"experimentalApi": True},
            )
            print("Platform:", info["platformOs"], flush=True)
            send(method="initialized", params={})
            assert call(2, "account/read")["account"] is None
            assert call(3, "model/list")["data"]
            tool = {
                "name": "list_files",
                "description": "List files",
                "inputSchema": dict(
                    type="object",
                    properties=dict(
                        path=dict(type="string"), offset=dict(type="integer")
                    ),
                    required=["path", "offset"],
                    additionalProperties=False,
                ),
            }
            r = call(
                4,
                "thread/start",
                isolatedDynamicTools=True,
                environments=[],
                ephemeral=True,
                baseInstructions="Coding agent",
                developerInstructions="Use the provided tools.",
                dynamicTools=[tool],
            )
            assert r["isolatedDynamicTools"] is True
            thread = r["thread"]["id"]
            call(
                5,
                "turn/start",
                threadId=thread,
                input=[dict(type="text", text="List files.")],
            )
            seen = []
            while True:
                msg = receive()
                method = msg.get("method")
                seen.append(method)
                if method == "item/tool/call":
                    assert msg["params"]["tool"] == "list_files"
                    send(
                        id=msg["id"],
                        result=dict(
                            success=True,
                            contentItems=[dict(type="inputText", text="README.md")],
                        ),
                    )
                if method == "turn/completed":
                    assert msg["params"]["turn"]["status"] == "completed", msg
                    break
            print(seen)
            assert "item/tool/call" in seen and "item/agentMessage/delta" in seen
            assert len(requests) == 2 and "README.md" in json.dumps(
                requests[1]["input"]
            )
            assert all(path == "/v1/responses" and token == "Bearer local-fixture-only" for path, token in headers), headers
            assert all(r.get("store") is False and r.get("stream") is True for r in requests)
            assert all("previous_response_id" not in r for r in requests)
            print("PASS: configured provider credential, HTTP streaming and non-stored responses")
            print(
                "PASS: initialization, signed-out state, models, isolated thread, tool, streaming and completion"
            )
        finally:
            p.kill()
