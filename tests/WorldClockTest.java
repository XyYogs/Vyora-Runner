package id.vyora.runner;
import java.time.*;
import java.util.*;
public class WorldClockTest {
    public static void main(String[] args){
        if(WorldClock.selection(null).size()!=4)throw new AssertionError("default clocks");
        if(!WorldClock.selection("invalid,Asia/Tokyo,Asia/Tokyo").equals(Arrays.asList("Asia/Tokyo")))throw new AssertionError("whitelist/dedup");
        if(WorldClock.selection(String.join(",",WorldClock.ZONES)).size()!=6)throw new AssertionError("limit");
        if(!WorldClock.selection("").equals(Arrays.asList("Asia/Jakarta")))throw new AssertionError("fallback");
        for(String z:WorldClock.ZONES)WorldClock.zone(z);
        Instant january=Instant.parse("2026-01-01T00:00:00Z"),july=Instant.parse("2026-07-01T00:00:00Z");
        if(WorldClock.zone("Europe/London").getRules().getOffset(january).getTotalSeconds()!=0)throw new AssertionError("London winter");
        if(WorldClock.zone("Europe/London").getRules().getOffset(july).getTotalSeconds()!=3600)throw new AssertionError("London DST");
        if(!WorldClock.timeFormat(true).equals("HH:mm:ss")||!WorldClock.timeFormat(false).equals("hh:mm:ss a"))throw new AssertionError("digital format");
        System.out.println("WorldClock tests passed");
    }
}
