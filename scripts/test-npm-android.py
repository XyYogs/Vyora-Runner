#!/usr/bin/env python3
"""Offline integration test using the exact npm tree that will be bundled."""
import json
import os
import pathlib
import shutil
import subprocess
import sys
import tempfile
import tarfile

npm = pathlib.Path(sys.argv[1]).resolve() / 'bin/npm-cli.js'
node = shutil.which('node')
assert node and npm.is_file()
with tempfile.TemporaryDirectory(prefix="vyora's cli test ") as temp:
    root = pathlib.Path(temp)
    bin_dir = root / 'node_modules/.bin'
    bin_dir.mkdir(parents=True)
    cli = root / 'mock-cli.js'
    cli.write_text('#!/usr/bin/env node\nconsole.log("JS CLI:", JSON.stringify(process.argv.slice(2))); process.exitCode = process.argv.includes("fail") ? 7 : 0;\n')
    cli.chmod(0o644)  # No direct execution, just like Android's writable data area.
    (bin_dir / 'prebuild-install').symlink_to(cli)
    package = {"name": "vyora-cli-test", "version": "1.0.0", "scripts": {
        "start": "prebuild-install 'two words' && prebuild-install fail || node-gyp --version",
        "failure": "prebuild-install fail",
        "plain": "node -e 'console.log(\"plain node ok\")'",
        "literal": "node -e 'console.log(\"prebuild-install\")'",
    }}
    (root / 'package.json').write_text(json.dumps(package))
    env = dict(os.environ, VYORA_ANDROID_CLI='1', npm_config_script_shell='/bin/sh')
    def run(script, expected, enabled=True):
        e = dict(env, VYORA_ANDROID_CLI='1' if enabled else '0')
        p = subprocess.run([node, str(npm), 'run', script, '--offline'], cwd=root, env=e,
                            text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=30)
        print(p.stdout)
        assert p.returncode in (expected if isinstance(expected, tuple) else (expected,)), (script, p.returncode, expected)
        return p.stdout
    output = run('start', 0)
    assert 'JS CLI: ["two words"]' in output and 'JS CLI: ["fail"]' in output
    assert any(line.startswith('v') and line[1:2].isdigit() for line in output.splitlines())
    run('failure', 7)
    assert 'plain node ok' in run('plain', 0)
    assert 'JS CLI:' not in run('literal', 0)
    assert 'JS CLI:' not in run('failure', (126, 127), enabled=False)
    # Real npm install hook of a packed local dependency (no internet).
    dep = root / 'dep'
    dep.mkdir()
    (dep / 'package.json').write_text(json.dumps({"name": "vyora-fixture", "version": "1.0.0",
        "bin": {"prebuild-install": "cli.js"}}))
    (dep / 'cli.js').write_text(cli.read_text())
    tgz = root / 'fixture.tgz'
    with tarfile.open(tgz, 'w:gz') as archive:
        archive.add(dep / 'package.json', arcname='package/package.json')
        archive.add(dep / 'cli.js', arcname='package/cli.js')
    install_root = root / 'install'
    install_root.mkdir()
    (install_root / 'package.json').write_text(json.dumps({"name": "vyora-install-test",
        "version": "1.0.0", "dependencies": {"vyora-fixture": "file:../fixture.tgz"},
        "scripts": {"postinstall": "prebuild-install 'install hook' && node-gyp --version"}}))
    p = subprocess.run([node, str(npm), 'install', '--offline', '--no-audit', '--no-fund',
                         '--foreground-scripts'], cwd=install_root, env=env,
                        text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=60)
    print(p.stdout)
    assert p.returncode == 0 and 'JS CLI: ["install hook"]' in p.stdout
print('npm Android CLI integration tests passed (host shell, no Android native addon tested).')
