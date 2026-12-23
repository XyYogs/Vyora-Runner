package id.vyora.runner;

/** UI and local telemetry timing only; no changes to the bot or remote control. */
final class LitePolicy {
    static int refreshMs(boolean lite,int tab,boolean loading){
        if(!lite||loading||tab==4)return 500;
        return tab==2?1000:3000;
    }
    static int telemetryMs(boolean lite){return lite?3000:1500;}
    static int trendMs(boolean lite){return lite?3000:2000;}
}
