package id.vyora.runner;
public class LitePolicyTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        for(int tab=0;tab<5;tab++){
            check(LitePolicy.refreshMs(false,tab,false)==500);
            check(LitePolicy.refreshMs(true,tab,true)==500);
        }
        check(LitePolicy.refreshMs(true,0,false)==3000);
        check(LitePolicy.refreshMs(true,1,false)==3000);
        check(LitePolicy.refreshMs(true,2,false)==1000);
        check(LitePolicy.refreshMs(true,3,false)==3000);
        check(LitePolicy.refreshMs(true,4,false)==500);
        check(LitePolicy.telemetryMs(true)==3000&&LitePolicy.telemetryMs(false)==1500);
        check(LitePolicy.trendMs(true)==3000&&LitePolicy.trendMs(false)==2000);
        System.out.println("Lite timing policy passed");
    }
}
