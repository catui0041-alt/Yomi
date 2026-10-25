"""Inspect pinned real extension APKs on GitHub, before any dynamic loading."""

import hashlib
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys
import urllib.parse
import urllib.request
import zipfile


def command(*args):
    return subprocess.run(args, check=True, capture_output=True, text=True).stdout


def download(fixture, folder):
    url = fixture["url"]
    if not url.startswith("https://github.com/keiyoushi/extensions/releases/download/"):
        raise ValueError("Unexpected fixture origin")
    request = urllib.request.Request(url, headers={"User-Agent": "Yomi-M2-inventory"})
    with urllib.request.urlopen(request, timeout=60) as response:
        if urllib.parse.urlsplit(response.url).scheme != "https":
            raise ValueError("Fixture download left HTTPS")
        data = response.read(fixture["size"] + 1)
    if len(data) != fixture["size"]:
        raise ValueError(f"{fixture['key']}: size mismatch")
    if hashlib.sha256(data).hexdigest() != fixture["sha256"]:
        raise ValueError(f"{fixture['key']}: SHA-256 mismatch")
    path = folder / f"{fixture['key']}.apk"
    path.write_bytes(data)
    return path


def main():
    if os.environ.get("GITHUB_ACTIONS") != "true":
        raise SystemExit("Run this inventory on GitHub Actions only")
    # --stage also places the verified APKs where the instrumentation APK packs
    # them as assets. Only verified bytes ever reach that folder.
    stage = "--stage" in sys.argv[1:]
    staged = pathlib.Path("compatibility/assets")
    lock_path = pathlib.Path("compatibility/fixtures.json")
    if stage:
        (staged / "apks").mkdir(parents=True, exist_ok=True)
        shutil.copyfile(lock_path, staged / "fixtures.json")
    lock = json.loads(lock_path.read_text())
    output = pathlib.Path("build/compatibility/inventory")
    output.mkdir(parents=True, exist_ok=True)
    downloads = pathlib.Path("build/compatibility/apks")
    downloads.mkdir(parents=True, exist_ok=True)
    sdk = pathlib.Path(os.environ["ANDROID_HOME"])
    apksigner = sdk / "build-tools/37.0.0/apksigner"
    aapt2 = sdk / "build-tools/37.0.0/aapt2"
    apkanalyzer = shutil.which("apkanalyzer") or str(next(sdk.glob("cmdline-tools/*/bin/apkanalyzer")))
    reports = []
    for fixture in lock["extensions"]:
        apk = download(fixture, downloads)
        if stage:
            shutil.copyfile(apk, staged / "apks" / f"{fixture['key']}.apk")
        signature = command(str(apksigner), "verify", "--verbose", "--print-certs", str(apk))
        (output / f"{fixture['key']}-signature.txt").write_text(signature)
        # Build Tools 37 prints "V2 Signer:"; earlier tools printed "Signer #1".
        # One signer may be reported for several verified signature schemes.
        certificates = sorted(set(re.findall(
            r"^(?:Signer #\d+|V\d+(?:\.\d+)? Signer(?: #\d+)?):? certificate SHA-256 digest: ([0-9a-f]{64})$",
            signature,
            re.MULTILINE,
        )))
        if "Number of signers: 1\n" not in signature or len(certificates) != 1:
            raise ValueError("Expected one current signing certificate")
        pinned = fixture["certificateSha256"]
        if pinned is not None and certificates[0] != pinned:
            raise ValueError(f"{fixture['key']}: certificate mismatch")

        # Keep the analyzer's XML as evidence, but parse identity from badging:
        # analyzer output can contain unescaped '&' in labels and is not XML.
        manifest = command(apkanalyzer, "manifest", "print", str(apk))
        (output / f"{fixture['key']}-manifest.xml").write_text(manifest)
        badging = command(str(aapt2), "dump", "badging", str(apk))
        (output / f"{fixture['key']}-badging.txt").write_text(badging)
        package = re.search(
            r"^package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'",
            badging,
            re.MULTILINE,
        )
        if package is None:
            raise ValueError("Missing package identity in badging")
        if package.group(1) != fixture["packageName"]:
            raise ValueError("Package identity mismatch")
        if package.group(3) != fixture["versionName"]:
            raise ValueError("Version name mismatch")
        if package.group(2) != str(fixture["versionCode"]):
            raise ValueError("Version code mismatch")
        features = re.findall(r"^\s*uses-feature: name='([^']+)'", badging, re.MULTILINE)
        if "tachiyomi.extension" not in features:
            raise ValueError("Missing extension feature")
        # apkanalyzer prints float-typed values as raw IEEE-754 bits
        # ("1070386368.000000" for 1.6). aapt2 prints the declared value, so
        # read metadata from it and keep the analyzer XML for structure only.
        tree = command(str(aapt2), "dump", "xmltree", "--file", "AndroidManifest.xml", str(apk))
        (output / f"{fixture['key']}-manifest-tree.txt").write_text(tree)
        metadata = {}
        metadata_name = None
        for line in tree.splitlines():
            line = line.strip()
            if line.startswith("E: meta-data"):
                metadata_name = None
            elif line.startswith("A: ") and ":name(" in line:
                metadata_name = re.search(r'="([^"]+)"', line).group(1)
            elif line.startswith("A: ") and ":value(" in line and metadata_name:
                value = re.search(r'\)=(?:"([^"]*)"|(\S+))', line)
                metadata[metadata_name] = value.group(1) if value.group(1) is not None else value.group(2)
        if metadata.get("tachiyomix.extensionLib") != lock["api"]:
            raise ValueError(
                f"Extension API mismatch: {metadata.get('tachiyomix.extensionLib')!r} != {lock['api']!r}"
            )
        if not metadata.get("tachiyomi.extension.class"):
            raise ValueError("Missing source entry point")
        with zipfile.ZipFile(apk) as archive:
            native = [name for name in archive.namelist() if name.startswith("lib/") and name.endswith(".so")]
            if native:
                raise ValueError("Native extension code is outside the M2 probe")
        defined = command(apkanalyzer, "dex", "packages", "--defined-only", str(apk))
        (output / f"{fixture['key']}-dex.txt").write_text(defined)
        references = command(apkanalyzer, "dex", "packages", str(apk))
        (output / f"{fixture['key']}-dex-references.txt").write_text(references)
        # R8 may rename KeiSource in a release APK; a missing name is evidence
        # about obfuscation, not a failure of the package/signature inventory.
        try:
            abi = command(apkanalyzer, "dex", "code", "--class", "keiyoushi.source.KeiSource", str(apk))
            kei_source = "PRESENT"
        except subprocess.CalledProcessError:
            abi = "keiyoushi.source.KeiSource not present under that name (likely R8-renamed)\n"
            kei_source = "RENAMED_OR_ABSENT"
        (output / f"{fixture['key']}-keisource.txt").write_text(abi)
        report = {
            **fixture,
            "certificateSha256": certificates[0],
            "certificatePreviouslyPinned": pinned is not None,
            "metadata": metadata,
            "permissions": re.findall(r"^\s*uses-permission: name='([^']+)'", badging, re.MULTILINE),
            "keiSourceClass": kei_source,
            "inventory": "PASS",
            "runtime": "NOT_RUN",
        }
        reports.append(report)
        print(json.dumps(report, ensure_ascii=False))
    (output / "inventory.json").write_text(json.dumps(reports, ensure_ascii=False, indent=2) + "\n")
    print("Inventory verified for three APKs; no extension code was executed. EXIT=0")


if __name__ == "__main__":
    main()
