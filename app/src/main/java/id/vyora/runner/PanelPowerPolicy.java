package id.vyora.runner;

/** A pure state policy. Status is always from the actual panel, never inferred from uptime. */
final class PanelPowerPolicy {
    static boolean stateAllows(String signal,String state){
        if("start".equals(signal))return "offline".equals(state);
        if("stop".equals(signal)||"restart".equals(signal))return "starting".equals(state)||"running".equals(state);
        if("kill".equals(signal))return "starting".equals(state)||"running".equals(state)||"stopping".equals(state);
        return false;
    }
    static String permission(String signal){
        switch(signal){
            case "start":case "restart":case "stop":return "control."+signal;
            case "kill":return "control.stop";
            default:throw new IllegalArgumentException("Aksi panel tidak dikenal.");
        }
    }
    static boolean authRejected(int code){return code==401||code==403;}
    static boolean disconnectForAuth(int resourceStatus,int detailStatus){return authRejected(resourceStatus)&&authRejected(detailStatus);}
    static boolean accepted(int code){return code==204||code==202;}
    static boolean offlineForUpdate(String state,boolean suspended){return !suspended&&"offline".equals(state);}
    static boolean can(String signal,String state,boolean suspended,boolean permission,boolean busy){
        return !suspended&&permission&&!busy&&stateAllows(signal,state);
    }
    static boolean needsRecoveryCheck(String signal){
        return "start".equals(signal)||"restart".equals(signal);
    }
}
