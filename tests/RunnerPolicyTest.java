package id.vyora.runner;
import java.io.File;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
final class RunnerPolicyTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        check(RetryPolicy.shouldRetry(true,false,"start",1,0));
        check(RetryPolicy.shouldRetry(true,false,"start",1,2));
        check(!RetryPolicy.shouldRetry(true,false,"start",1,3));
        check(!RetryPolicy.shouldRetry(true,true,"start",1,0));
        check(!RetryPolicy.shouldRetry(false,false,"start",1,0));
        check(!RetryPolicy.shouldRetry(true,false,"start",0,0));
        for(String op:new String[]{"install","npmstart","version"})check(!RetryPolicy.shouldRetry(true,false,op,1,0));
        File dir=Files.createTempDirectory("vyora-stats-test").toFile();
        try{
            long now=System.currentTimeMillis();
            write(dir,"1.metric",now+",1048576,12.5");
            write(dir,"2.metric",now+",2097152,90");
            write(dir,"3.metric",(now-10000)+",1000,20");
            write(dir,"4.metric",now+",0,NaN");
            write(dir,"5.metric",now+",-1,20");
            MonitorSnapshot s=MonitorSnapshot.read(dir,now);
            check(s.processes==2&&s.rss==3145728&&s.cpu==102.5);
            check(s.memoryText().equals("3 MB")&&s.cpuText().equals("102.5%"));
            check(MonitorSnapshot.read(dir,now+10000).processes==0);
        }finally{for(File f:dir.listFiles())f.delete();dir.delete();}
        System.out.println("Auto restart policy and monitor aggregation tests passed");
    }
    static void write(File d,String n,String s)throws Exception{Files.write(new File(d,n).toPath(),s.getBytes(StandardCharsets.US_ASCII));}
}
