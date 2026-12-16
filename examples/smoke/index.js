console.log("VYORA runner test",process.version,process.platform,process.arch);
process.stdin.setEncoding("utf8");
process.stdin.on("data",chunk=>console.log("Received:",chunk.trim()));
setInterval(()=>{},10000);
