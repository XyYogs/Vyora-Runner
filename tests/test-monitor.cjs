const fs=require('node:fs'), os=require('node:os'), path=require('node:path'), cp=require('node:child_process'), assert=require('node:assert/strict')
const script=path.resolve(__dirname,'../app/src/main/assets/vyora-monitor.cjs')
const root=fs.mkdtempSync(path.join(os.tmpdir(),"vyora telemetry "))
const env={...process.env,VYORA_MONITOR_DIR:root,NODE_OPTIONS:'--require="'+script+'"'}
const wait=ms=>new Promise(resolve=>setTimeout(resolve,ms))
;(async()=>{
  const short=cp.spawnSync(process.execPath,['-e','console.log("ok")'],{env,encoding:'utf8',timeout:5000})
  assert.equal(short.status,0);assert.equal(short.stdout.trim(),'ok')
  assert.equal(fs.readdirSync(root).length,0,'exit should clean telemetry')
  // No signal hooks or stdout interference, process retains original stdin.
  const child=cp.spawn(process.execPath,['-e','process.stdin.on("data",x=>{console.log(x.toString().trim());process.exit(0)});setInterval(()=>{},1000)'],{env,stdio:['pipe','pipe','pipe']})
  try{
    let output='';child.stdout.on('data',b=>output+=b)
    for(let i=0;i<25&&!fs.existsSync(path.join(root,child.pid+'.metric'));i++)await wait(100)
    await wait(1700)
    const metrics=fs.readFileSync(path.join(root,child.pid+'.metric'),'utf8').split(',').map(Number)
    assert.equal(metrics.length,3);assert.ok(Date.now()-metrics[0]<3000);assert.ok(metrics[1]>0);assert.ok(metrics[2]>=0)
    const ended=new Promise(resolve=>child.once('exit',resolve))
    child.stdin.write('halo\n')
    assert.equal(await ended,0);assert.equal(output.trim(),'halo')
    assert.equal(fs.readdirSync(root).length,0)
  }finally{if(child.exitCode===null)child.kill('SIGKILL')}
  // npm-start subprocess inherits the preload; both processes report metrics.
  const project=path.join(root,'project')
  fs.mkdirSync(project)
  fs.writeFileSync(path.join(project,'package.json'),JSON.stringify({name:'vyora-monitor-test',version:'1.0.0',scripts:{start:'node index.js'}}))
  fs.writeFileSync(path.join(project,'index.js'),'setTimeout(()=>console.log("npm child done"),3500)')
  const npm=cp.spawn('npm',['start','--offline'],{cwd:project,env,stdio:['ignore','pipe','pipe']})
  try{
    let output='';npm.stdout.on('data',b=>output+=b);npm.stderr.on('data',b=>output+=b)
    const ended=new Promise((resolve,reject)=>{npm.once('exit',resolve);npm.once('error',reject)})
    let both=false
    for(let i=0;i<50;i++){
      if(fs.readdirSync(root).filter(f=>f.endsWith('.metric')).length>=2){both=true;break}
      if(npm.exitCode!==null)break
      await wait(100)
    }
    assert.ok(both,'expected npm and bot telemetry: '+output)
    assert.equal(await ended,0);assert.match(output,/npm child done/)
    assert.equal(fs.readdirSync(root).filter(f=>f.endsWith('.metric')).length,0)
  }finally{if(npm.exitCode===null)npm.kill('SIGKILL')}
  // A missing telemetry directory must not prevent normal code execution.
  const broken=cp.spawnSync(process.execPath,['-e','console.log("still works")'],{env:{...env,VYORA_MONITOR_DIR:path.join(root,'missing')},encoding:'utf8',timeout:5000})
  assert.equal(broken.status,0);assert.equal(broken.stdout.trim(),'still works')
  console.log('Node telemetry tests passed')
})().finally(()=>fs.rmSync(root,{recursive:true,force:true})).catch(e=>{console.error(e);process.exitCode=1})
