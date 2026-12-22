"""Sign the verified non-debuggable APK with the owner's persistent key.
Only the public certificate SHA-256 is printed. Never publish the key.
"""
import base64
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

def main():
    expected = os.environ.get("VYORA_OWNER_CERT_SHA256", "").replace(":", "").lower().strip()
    # Public certificate fingerprint, never the private keystore or password.
    pinned = "caacb16eb690fd73451fc79a69ea4737ba49caebad325985bfc1dbbb02d8028e"
    if expected != pinned:
        raise ValueError("Owner certificate fingerprint not configured or differs from pinned certificate")
    config = json.loads(os.environ.get("VYORA_OWNER_SIGNING", ""))
    password = config["password"]
    if not isinstance(password, str) or not password or "\n" in password or "\r" in password:
        raise ValueError("Invalid signing password")
    keystore = base64.b64decode(config["keystore"], validate=True)
    signer = Path(os.environ["ANDROID_HOME"]) / "build-tools/35.0.0/apksigner"
    source, target = map(Path, sys.argv[1:3])
    target.parent.mkdir(parents=True, exist_ok=True)
    target.unlink(missing_ok=True)
    with tempfile.TemporaryDirectory(prefix="vyora-sign-") as directory:
        keyfile = Path(directory) / "owner.p12"
        fd = os.open(keyfile, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(fd, "wb") as f:
            f.write(keystore)
        env = os.environ.copy()
        env.pop("VYORA_OWNER_SIGNING", None)
        env["VYORA_SIGN_PASSWORD"] = password
        try:
            subprocess.run([str(signer), "sign", "--ks", str(keyfile), "--ks-type", "PKCS12",
                            "--ks-key-alias", "vyora", "--ks-pass", "env:VYORA_SIGN_PASSWORD",
                            "--key-pass", "env:VYORA_SIGN_PASSWORD", "--v4-signing-enabled", "false",
                            "--out", str(target), str(source)], env=env, capture_output=True, check=True)
            verified = subprocess.run([str(signer), "verify", "--print-certs", str(target)],
                                      env=env, capture_output=True, text=True, check=True)
            certs = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)$",
                               verified.stdout, flags=re.MULTILINE)
            if [v.lower() for v in certs] != [expected]:
                raise ValueError("Signing certificate does not match pinned owner fingerprint")
            print("Owner certificate verified: " + expected)
        except Exception:
            target.unlink(missing_ok=True)
            raise

if __name__ == "__main__":
    try:
        main()
    except Exception:
        # Do not echo the config, exception payload or subprocess output.
        print("Owner signing failed. Check private signing configuration and certificate fingerprint.", file=sys.stderr)
        sys.exit(1)
