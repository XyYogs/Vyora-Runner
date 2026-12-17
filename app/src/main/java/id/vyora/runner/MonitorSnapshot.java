package id.vyora.runner;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

/** Reads only fresh, bounded local telemetry from the running Node process(es). */
final class MonitorSnapshot {
    static final MonitorSnapshot EMPTY=new MonitorSnapshot(0,0,0);
    final int processes;
    final long rss;
    final double cpu;
    MonitorSnapshot(int processes,long rss,double cpu){this.processes=processes;this.rss=rss;this.cpu=cpu;}
    static MonitorSnapshot read(File dir,long now){
        File[] files=dir.listFiles(f->f.getName().matches("[0-9]+\\.metric"));
        if(files==null||files.length>128)return EMPTY;
        int count=0;long rss=0;double cpu=0;
        for(File f:files){
            try{
                if(Files.isSymbolicLink(f.toPath())||!f.isFile()||f.length()>128)continue;
                String[] parts=new String(Files.readAllBytes(f.toPath()),StandardCharsets.US_ASCII).trim().split(",");
                if(parts.length!=3)continue;
                long timestamp=Long.parseLong(parts[0]), memory=Long.parseLong(parts[1]);
                double load=Double.parseDouble(parts[2]);
                if(timestamp<now-5500||timestamp>now+2000||memory<0||memory>64L*1024*1024*1024||!Double.isFinite(load)||load<0||load>3200)continue;
                count++;rss+=memory;cpu+=load;
            }catch(Exception ignored){}
        }
        return count==0?EMPTY:new MonitorSnapshot(count,rss,cpu);
    }
    String memoryText(){return processes==0?"—":String.format(Locale.US,"%.0f MB",rss/1048576.0);}
    String cpuText(){return processes==0?"—":String.format(Locale.US,"%.1f%%",cpu);}
}
