package id.vyora.runner;

import java.util.*;
import java.time.ZoneId;

/** IANA zones keep DST and local date changes correct without network access. */
final class WorldClock {
    static final String[] CITIES={"Jakarta","Makassar","Jayapura","Singapura","Tokyo","Seoul","Dubai","Riyadh","London","Paris","New York","Los Angeles","Sydney","UTC"};
    static final String[] ZONES={"Asia/Jakarta","Asia/Makassar","Asia/Jayapura","Asia/Singapore","Asia/Tokyo","Asia/Seoul","Asia/Dubai","Asia/Riyadh","Europe/London","Europe/Paris","America/New_York","America/Los_Angeles","Australia/Sydney","UTC"};
    static final int MAX=6;
    static final String DEFAULT="Asia/Jakarta,Asia/Tokyo,Europe/London,America/New_York";
    static List<String> selection(String raw){
        Set<String> allowed=new HashSet<>(Arrays.asList(ZONES));List<String> out=new ArrayList<>();
        for(String zone:(raw==null?DEFAULT:raw).split(",")){
            if(allowed.contains(zone)&&!out.contains(zone)&&out.size()<MAX)out.add(zone);
        }
        if(out.isEmpty())out.add(ZONES[0]);
        return out;
    }
    static String name(String zone){int i=Arrays.asList(ZONES).indexOf(zone);return i<0?zone:CITIES[i];}
    static String timeFormat(boolean use24){return use24?"HH:mm:ss":"hh:mm:ss a";}
    static String dateFormat(){return "EEE, dd MMM · z";}
    static ZoneId zone(String id){return ZoneId.of(id);}
}
