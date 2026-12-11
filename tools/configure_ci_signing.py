"""Restore release signing from CI secrets without printing their contents."""

import base64
import os
from pathlib import Path
from typing import Mapping

SECRET_NAMES = ("KEYSTORE_BASE64", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")


def escape_property(value: str) -> str:
    escaped = value.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r")
    # java.util.Properties.load(InputStream) reads Latin-1 plus Unicode escapes.
    encoded = escaped.encode("utf-16-be")
    return "".join(
        chr(unit) if 32 < unit < 127 else f"\\u{unit:04x}"
        for unit in (
            int.from_bytes(encoded[index:index + 2], "big")
            for index in range(0, len(encoded), 2)
        )
    )


def restore_signing(root: Path, environment: Mapping[str, str]) -> bool:
    values = [environment.get(name, "") for name in SECRET_NAMES]
    if not any(values):
        return False
    if not all(values):
        raise ValueError("All four release signing secrets must be configured.")
    keystore = base64.b64decode(values[0], validate=True)
    if not keystore:
        raise ValueError("The release signing keystore must not be empty.")
    android = root / "android"
    (android / "ci-release.jks").write_bytes(keystore)
    properties = {
        "storeFile": "../ci-release.jks",
        "storePassword": values[1],
        "keyAlias": values[2],
        "keyPassword": values[3],
    }
    (android / "key.properties").write_text(
        "".join(f"{name}={escape_property(value)}\n" for name, value in properties.items()),
        encoding="ascii",
        newline="\n",
    )
    return True


def main() -> None:
    ready = restore_signing(Path(__file__).resolve().parents[1], os.environ)
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8", newline="\n") as output:
        output.write(f"ready={str(ready).lower()}\n")


if __name__ == "__main__":
    main()
