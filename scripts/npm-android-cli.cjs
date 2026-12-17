// Interpret selected npm JavaScript CLI entrypoints with the packaged Node.
// Do not execute downloaded scripts as native executables, change SDK level,
// suppress install hooks, or pretend that native addons compiled successfully.
'use strict'
const fs = require('node:fs')
const path = require('node:path')
const names = ['prebuild-install', 'node-gyp', 'node-gyp-build', 'node-gyp-build-optional-packages',
  'node-pre-gyp', 'prebuild', 'cmake-js', 'napi', 'npm', 'npx']
const quote = s => "'" + s.replace(/'/g, "'\\''") + "'"
const npmRoot = path.resolve(__dirname, '../../../..')
const nodeGypWrapper = path.join(__dirname, 'node-gyp-bin', 'node-gyp')

function isNodeScript(file) {
  let fd
  try {
    if (!fs.statSync(file).isFile()) return false
    fd = fs.openSync(file, 'r')
    const bytes = Buffer.alloc(256)
    const n = fs.readSync(fd, bytes, 0, bytes.length, 0)
    const first = bytes.subarray(0, n).toString().split(/\r?\n/, 1)[0]
    // Only plain Node interpreter shebangs. Don't drop flags or interpret shell scripts.
    return /^#!\s*(?:\S*\/)?(?:env\s+node|node|nodejs)\s*$/.test(first)
  } catch { return false }
  finally { if (fd !== undefined) fs.closeSync(fd) }
}

function resolveCli(name, env) {
  const dirs = (env.PATH || '').split(path.delimiter).filter(p => path.isAbsolute(p))
  for (const dir of dirs) {
    const candidate = path.join(dir, name)
    if (candidate === nodeGypWrapper && isNodeScript(env.npm_config_node_gyp || '')) {
      return env.npm_config_node_gyp
    }
    try {
      if (!fs.statSync(candidate).isFile()) continue
      // Preserve PATH priority; never substitute a different CLI for a non-JS executable.
      return isNodeScript(candidate) ? candidate : null
    } catch {}
  }
  if (name === 'npm' || name === 'npx') {
    const candidate = path.join(npmRoot, 'bin', name + '-cli.js')
    if (isNodeScript(candidate)) return candidate
  }
  return null
}

module.exports = (cmd, env) => {
  if (env.VYORA_ANDROID_CLI !== '1') return cmd
  const aliases = []
  for (const name of names) {
    // npm scripts are shell source. Alias expansion happens only at command
    // positions (not inside strings or arguments); keep shell grammar intact.
    if (!cmd.includes(name)) continue
    const cli = resolveCli(name, env)
    if (cli) aliases.push('alias ' + name + '=' + quote(quote(process.execPath) + ' ' + quote(cli)))
  }
  // Separate lines are required: the shell must read alias definitions first.
  return aliases.length ? aliases.join('\n') + '\n' + cmd : cmd
}
