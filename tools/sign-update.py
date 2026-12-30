"""Sign a Suixing update in the ORIGINAL build environment. Never installs an APK.

Only the public signing certificate is exported for comparison. Password files
are passed directly to the Android / JDK tools, never read by this script.
"""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile


def require(ok, message):
    if not ok:
        raise SystemExit(message)


def run(*args):
    result = subprocess.run([str(x) for x in args], stdin=subprocess.DEVNULL,
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=False)
    require(result.returncode == 0, f"Tool failed: {Path(args[0]).name}. No new APK was published.")
    return result.stdout.decode('utf-8', 'replace')


def digest(file):
    h = hashlib.sha256()
    with file.open('rb') as stream:
        for part in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(part)
    return h.hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for field in ('jdk', 'build-tools', 'previous', 'unsigned', 'signing-dir', 'out'):
        parser.add_argument('--' + field, type=Path, required=True)
    parser.add_argument('--expected-sha256', required=True)
    args = parser.parse_args()
    suffix = '.exe' if os.name == 'nt' else ''
    java = args.jdk / 'bin' / ('java' + suffix)
    keytool = args.jdk / 'bin' / ('keytool' + suffix)
    aapt = args.build_tools / ('aapt2' + suffix)
    align = args.build_tools / ('zipalign' + suffix)
    signer = args.build_tools / 'lib' / 'apksigner.jar'
    store = args.signing_dir / 'hud-local.p12'
    password = args.signing_dir / 'hud-local.pass'
    require(args.out.suffix.lower() == '.apk' and args.out.parent.is_dir()
            and not os.path.lexists(args.out), 'Choose an unused output APK name in an existing folder.')
    require(all(x.is_file() for x in (java, keytool, signer, aapt, align, args.previous, args.unsigned)),
            'Missing SDK/JDK tools or input APK.')
    require(re.fullmatch(r'[0-9a-fA-F]{64}', args.expected_sha256), 'Expected a SHA-256 value.')

    def package(file):
        label = run(aapt, 'dump', 'badging', file)
        match = re.search(r"^package: name='com\.dog3c\.field' versionCode='(\d+)' versionName='([^']+)'",
                          label, re.MULTILINE)
        require(match and 'application-debuggable' not in label, 'Expected the non-debug Suixing application.')
        return int(match[1]), match[2]

    def verify(file):
        report = run(java, '-jar', signer, 'verify', '--print-certs', file)
        ids = re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})\s*$', report, re.MULTILINE)
        require(len(ids) == 1, 'Expected exactly one verified signer.')
        return ids[0].lower()

    with tempfile.TemporaryDirectory(prefix='suixing-sign-') as temp:
        work = Path(temp)
        candidate = work / 'aligned.apk'
        shutil.copyfile(args.unsigned, candidate)
        require(digest(candidate) == args.expected_sha256.lower(), 'Unsigned build checksum mismatch.')
        require(zipfile.is_zipfile(candidate), 'Expected an APK file.')
        with zipfile.ZipFile(candidate) as apk:
            names = apk.namelist()
            require('classes.dex' in names and len(names) == len(set(names)) and
                    not any(re.match(r'META-INF/.*\.(SF|RSA|DSA|EC)$', name, re.I) for name in names),
                    'Pass the original aligned build output.')
        run(align, '-c', '-P', '16', '4', candidate)
        old = package(args.previous)
        new = package(candidate)
        require(new[0] > old[0], 'The new version code must be higher than the installed version.')
        print(f'Checked {old[1]} ({old[0]}) -> {new[1]} ({new[0]}).')
        expected = verify(args.previous)
        require(store.is_file() and password.is_file(),
                'Original signing files missing. Nothing was generated or installed.')
        cert = work / 'public.der'
        run(keytool, '-exportcert', '-keystore', store, '-storetype', 'PKCS12',
            '-storepass:file', password, '-alias', 'hud-local', '-file', cert)
        require(digest(cert) == expected,
                'The publisher certificate differs. Stopped BEFORE signing. Keep the existing installation.')
        signed = work / 'signed.apk'
        run(java, '-jar', signer, 'sign', '--ks', store, '--ks-pass', 'file:' + str(password.resolve()),
            '--ks-key-alias', 'hud-local', '--v4-signing-enabled', 'false', '--out', signed, candidate)
        run(align, '-c', '-P', '16', '4', signed)
        require(verify(signed) == expected and package(signed) == new,
                'Signature or package changed. No update exported.')
        with args.out.open('xb') as target, signed.open('rb') as src:
            shutil.copyfileobj(src, target)
        print('Verified same publisher. No device was modified.')
        print(digest(args.out), ' ', args.out.name)


if __name__ == '__main__':
    main()
