const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs'),path=require('node:path');
const code=fs.readFileSync(path.join(__dirname,'../app/src/main/assets/vyora-monitor.cjs'),'utf8');
for(const [value,expected] of [[undefined,1500],['1500',1500],['3000',3000],['0',1500],['999999',1500]]){
  let ms,unref=false,writes=0,cleanup;
  const mockFs={writeFileSync(){writes++},renameSync(){},unlinkSync(){}};
  const mockProcess={env:{VYORA_MONITOR_DIR:'/test',VYORA_MONITOR_INTERVAL_MS:value},pid:123,
    hrtime:{bigint:()=>1000000000n},cpuUsage:()=>({user:0,system:0}),memoryUsage:()=>({rss:100}),
    once(event,cb){assert.equal(event,'exit');cleanup=cb;}};
  vm.runInNewContext(code,{require:n=>n==='node:fs'?mockFs:path,process:mockProcess,
    setInterval(cb,duration){ms=duration;return {unref(){unref=true}}}});
  assert.equal(ms,expected);assert.equal(writes,1);assert.equal(unref,true);cleanup();
}
console.log('Lite telemetry interval tests passed');
