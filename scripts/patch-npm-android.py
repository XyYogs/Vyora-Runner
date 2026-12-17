#!/usr/bin/env python3
"""Apply the small, version-checked npm lifecycle compatibility adapter."""
import pathlib
import shutil
import sys

root = pathlib.Path(sys.argv[1])
lib = root / 'node_modules/@npmcli/run-script/lib'
source = lib / 'make-spawn-args.js'
helper = lib / 'vyora-android-cli.cjs'
old = '  return [cmd, args, spawnOpts]'
new = "  return [require('./vyora-android-cli.cjs')(cmd, spawnEnv), args, spawnOpts]"
s = source.read_text()
if s.count(old) == 1:
    source.write_text(s.replace(old, new, 1))
elif s.count(new) != 1:
    raise SystemExit('Unexpected npm run-script source; refusing lifecycle patch')
shutil.copyfile(pathlib.Path(__file__).with_name('npm-android-cli.cjs'), helper)
print('VYORA npm Android CLI adapter installed')
