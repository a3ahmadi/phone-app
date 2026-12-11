import base64
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import configure_ci_signing


class SigningTests(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        (self.root / "android").mkdir()
        self.secrets = {
            "KEYSTORE_BASE64": base64.b64encode(b"test-keystore-bytes").decode("ascii"),
            "STORE_PASSWORD": "test-password",
            "KEY_ALIAS": "release",
            "KEY_PASSWORD": "test-key-password",
        }

    def test_missing_secrets_do_not_create_signing_files(self):
        self.assertFalse(configure_ci_signing.restore_signing(self.root, {}))
        self.assertEqual(list((self.root / "android").iterdir()), [])

    def test_partial_or_invalid_secrets_fail_before_writing_files(self):
        for secrets in ({"KEY_ALIAS": "release"}, {**self.secrets, "KEYSTORE_BASE64": "not base64!"}):
            with self.assertRaises(ValueError):
                configure_ci_signing.restore_signing(self.root, secrets)
        self.assertEqual(list((self.root / "android").iterdir()), [])

    def test_properties_use_real_newlines_and_separate_keys(self):
        self.assertTrue(configure_ci_signing.restore_signing(self.root, self.secrets))
        self.assertEqual((self.root / "android/ci-release.jks").read_bytes(), b"test-keystore-bytes")
        contents = (self.root / "android/key.properties").read_bytes()
        self.assertEqual(contents, b"storeFile=../ci-release.jks\nstorePassword=test-password\nkeyAlias=release\nkeyPassword=test-key-password\n")

    def test_java_properties_special_characters_and_unicode_are_escaped(self):
        self.assertEqual(configure_ci_signing.escape_property(" x\\y\nz\r"), "\\u0020x\\\\y\\nz\\r")
        self.assertEqual(configure_ci_signing.escape_property("\u06a9\U0001f512"), "\\u06a9\\ud83d\\udd12")

    def test_github_output_uses_real_newline_for_branch_selection(self):
        for ready in (True, False):
            with self.subTest(ready=ready):
                output = self.root / f"github-output-{ready}"
                with patch.object(configure_ci_signing, "restore_signing", return_value=ready), patch.dict(
                    configure_ci_signing.os.environ, {"GITHUB_OUTPUT": str(output)}
                ):
                    configure_ci_signing.main()
                self.assertEqual(output.read_bytes(), f"ready={str(ready).lower()}\n".encode("ascii"))


if __name__ == "__main__":
    unittest.main()
