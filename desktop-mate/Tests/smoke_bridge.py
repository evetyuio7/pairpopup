#!/usr/bin/env python3
"""Run only with Orbit running and its bridge enabled. No third-party dependencies."""
import getpass
import json
import urllib.request
import urllib.error

token = getpass.getpass("Orbit bridge token: ").strip()
if not token:
    raise SystemExit("No token supplied.")

def check(payload, expected, auth):
    request = urllib.request.Request(
        "http://127.0.0.1:48765/v1/action",
        data=json.dumps(payload).encode(),
        headers={"Authorization": "Bearer " + auth, "Content-Type": "application/json"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=6) as response:
            code, body = response.status, json.load(response)
    except urllib.error.HTTPError as e:
        code, body = e.code, json.load(e)
    assert code == expected, (payload, code, expected)
    assert body.get("ok") is (expected == 200), body
    print("PASS", payload["action"], code)

check({"action": "speak", "text": "Orbit bridge test"}, 401, "wrong")
check({"action": "speak", "text": "Orbit bridge test"}, 200, token)
check({"action": "setMood", "mood": "happy"}, 200, token)
check({"action": "emote", "name": "dance"}, 200, token)
check({"action": "setMood", "mood": "invalid"}, 422, token)
check({"action": "unsupported"}, 422, token)
print("All bridge smoke checks passed.")
