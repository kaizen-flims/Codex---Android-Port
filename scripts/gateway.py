"""One prompt per USB session. No server, credentials, or shell input on the wire."""

import argparse
from contextlib import contextmanager
import getpass
import json
import pathlib
import re
import socket
import struct
import subprocess
import tempfile

LIMIT = 256 * 1024


def send(sock, text):
    data = text.encode()
    if len(data) > LIMIT:
        raise ValueError("Message exceeds 256 KiB")
    sock.sendall(struct.pack(">I", len(data)) + data)


def receive(stream):
    size = stream.read(4)
    if len(size) != 4:
        raise ConnectionError("Phone disconnected or request declined")
    n = struct.unpack(">I", size)[0]
    if n > LIMIT:
        raise ValueError("Message exceeds 256 KiB")
    buf = stream.read(n)
    if len(buf) != n:
        raise ConnectionError("Incomplete message")
    return buf.decode()


@contextmanager
def tunnel(port, forwarded):
    if forwarded is not None:
        yield forwarded
        return
    local = int(subprocess.check_output(["adb", "forward", "tcp:0", f"tcp:{port}"]))
    try:
        yield local
    finally:
        subprocess.run(["adb", "forward", "--remove", f"tcp:{local}"], check=False)


def run_pc(task, write):
    print("Folder", pathlib.Path.cwd())
    print("Phone request", json.dumps(task, ensure_ascii=True))
    mode = "workspace-write" if write else "read-only"
    if input(f"Run Codex in {mode} mode? Type yes to approve: ").strip() != "yes":
        return "Declined on computer."
    with tempfile.TemporaryDirectory() as tmp:
        answer = pathlib.Path(tmp) / "reply.txt"
        result = subprocess.run(
            [
                "codex",
                "exec",
                "--ephemeral",
                "--sandbox",
                mode,
                "--output-last-message",
                str(answer),
                "-",
            ],
            input=task,
            text=True,
            timeout=780,
        )
        if result.returncode or not answer.exists():
            return "Codex failed. Review the computer console."
        reply = answer.read_text("utf-8")
        print("Reply", json.dumps(reply, ensure_ascii=True))
        return (
            reply
            if input("Send reply to phone? Type yes: ").strip() == "yes"
            else "Reply withheld."
        )


def exchange(sock, pin, writer, task):
    sock.settimeout(900)
    with sock.makefile("rb") as f:
        send(sock, pin)
        mode = receive(f)
        if mode == "PC":
            send(sock, writer(receive(f)))
        elif mode == "PHONE":
            send(sock, task())
            print("Phone reply", json.dumps(receive(f), ensure_ascii=True))
        else:
            raise ValueError("Unexpected pairing mode")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument(
        "--write",
        action="store_true",
        help="Allow Codex on this PC to edit the working project",
    )
    cli.add_argument(
        "--forwarded-port",
        type=int,
        help="Loopback port already forwarded over SSH or ADB",
    )
    args = cli.parse_args()
    code = getpass.getpass("Pairing code from the phone (port-PIN): ").strip()
    if not re.fullmatch(r"[0-9]{1,5}-[0-9]{8}", code):
        raise ValueError("Invalid code")
    port, pin = code.split("-")
    with tunnel(int(port), args.forwarded_port) as local:
        with socket.create_connection(("127.0.0.1", local), timeout=10) as sock:
            exchange(
                sock,
                pin,
                lambda t: run_pc(t, args.write),
                lambda: input("Task for Android: "),
            )


if __name__ == "__main__":
    main()
