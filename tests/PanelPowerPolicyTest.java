package id.vyora.runner;
public final class PanelPowerPolicyTest {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        String[] signals={"start","stop","restart","kill"};
        String[] states={"offline","starting","running","stopping","unknown"};
        boolean[][] expected={{true,false,false,false,false},{false,true,true,false,false},{false,true,true,false,false},{false,true,true,true,false}};
        int count=0;
        for(int i=0;i<signals.length;i++)for(int j=0;j<states.length;j++){
            String signal=signals[i],state=states[j];
            check(PanelPowerPolicy.can(signal,state,false,true,false)==expected[i][j],signal+" "+state);
            check(!PanelPowerPolicy.can(signal,state,true,true,false),"suspended");
            check(!PanelPowerPolicy.can(signal,state,false,false,false),"denied");
            check(!PanelPowerPolicy.can(signal,state,false,true,true),"busy");
            count+=4;
        }
        check(!PanelPowerPolicy.stateAllows("delete","running"),"unknown action");
        check("control.stop".equals(PanelPowerPolicy.permission("kill")),"kill permission");
        check(PanelPowerPolicy.accepted(204)&&PanelPowerPolicy.accepted(202)&&!PanelPowerPolicy.accepted(403)&&!PanelPowerPolicy.accepted(409),"HTTP accepted");
        for(String state:states){check(PanelPowerPolicy.offlineForUpdate(state,false)==state.equals("offline"),"offline only");check(!PanelPowerPolicy.offlineForUpdate(state,true),"suspended update");}
        check(PanelPowerPolicy.needsRecoveryCheck("start")&&PanelPowerPolicy.needsRecoveryCheck("restart")&&!PanelPowerPolicy.needsRecoveryCheck("stop")&&!PanelPowerPolicy.needsRecoveryCheck("kill"),"recovery policy");
        for(int resource:new int[]{0,401,403,404,500})for(int detail:new int[]{0,200,401,403,500}){
            check(PanelPowerPolicy.disconnectForAuth(resource,detail)==((resource==401||resource==403)&&(detail==401||detail==403)),"disconnect only on confirmed auth rejection");
        }
        System.out.println("PanelPowerPolicyTest passed ("+count+" state/permission checks plus offline/recovery rules)");
    }
}
