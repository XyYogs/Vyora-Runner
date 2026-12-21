// Optional local telemetry only. No network, no stdin/stdout changes.
// Preloaded for bot start commands, not dependency installation.
'use strict'
const fs = require('node:fs')
const path = require('node:path')
const dir = process.env.VYORA_MONITOR_DIR
if (dir && !globalThis[Symbol.for('vyora.monitor.active')]) {
  globalThis[Symbol.for('vyora.monitor.active')] = true
  const final = path.join(dir, process.pid + '.metric')
  const temp = final + '.tmp'
  let prevTime = process.hrtime.bigint()
  let prevCpu = process.cpuUsage()
  function sample() {
    try {
      const now = process.hrtime.bigint()
      const usage = process.cpuUsage()
      const delta = Number(now - prevTime) / 1000
      const cpu = delta >= 100000 ? 100 * (usage.user - prevCpu.user + usage.system - prevCpu.system) / delta : 0
      prevTime = now
      prevCpu = usage
      const rss = process.memoryUsage().rss
      fs.writeFileSync(temp, [Date.now(), rss, Math.max(0, cpu).toFixed(2)].join(','), { mode: 0o600 })
      fs.renameSync(temp, final)
    } catch {} // telemetry failure must never interrupt the bot
  }
  sample()
  const timer = setInterval(sample, process.env.VYORA_MONITOR_INTERVAL_MS === "3000" ? 3000 : 1500)
  timer.unref() // don't keep short-lived scripts alive
  process.once('exit', () => {
    try { fs.unlinkSync(final) } catch {}
    try { fs.unlinkSync(temp) } catch {}
  })
}
