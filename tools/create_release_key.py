"""Create the first release key. Never replace this key for subsequent versions."""

import argparse
import os
from pathlib import Path
import secrets
import shutil
import subprocess

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--keytool", default=shutil.which("keytool"))
args = parser.parse_args()
if not args.keytool:
    parser.error("Pass --keytool with the path to the JDK keytool executable.")

root = Path(__file__).resolve().parents[1]
key = root / "android" / "release-keystore.jks"
properties = root / "android" / "key.properties"
if key.exists() or properties.exists():
    parser.error("Release signing files already exist. Restore/use them; do not generate a replacement.")

password = secrets.token_urlsafe(36)
environment = {**os.environ, "CALL_MANAGER_KEY_PASSWORD": password}
subprocess.run([
    args.keytool, "-genkeypair", "-v", "-keystore", str(key),
    "-storetype", "JKS", "-keyalg", "RSA", "-keysize", "3072",
    "-validity", "10000", "-alias", "modiriat-tamas",
    "-dname", "CN=Modiriat Tamas", "-storepass:env", "CALL_MANAGER_KEY_PASSWORD",
    "-keypass:env", "CALL_MANAGER_KEY_PASSWORD",
], env=environment, check=True)
properties.write_text(
    "storeFile=../release-keystore.jks\n"
    f"storePassword={password}\n"
    "keyAlias=modiriat-tamas\n"
    f"keyPassword={password}\n", encoding="ascii",
)
print("Created android/release-keystore.jks and android/key.properties (git-ignored).")
print("Back up BOTH files securely. Keep the same key and package ID for all updates.")
