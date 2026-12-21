package id.vyora.runner;

public class PanelEndpointTest {
    static void check(boolean x){if(!x)throw new AssertionError();}
    static void reject(String host,String id){try{new PanelEndpoint(host,id);throw new AssertionError("accepted invalid endpoint");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args){
        PanelEndpoint e=new PanelEndpoint("panel.example.com/","1A7CE997");
        check(e.url("/resources").equals("https://panel.example.com/api/client/servers/1a7ce997/resources"));
        check(new PanelEndpoint("https://panel.example.com:8443","1a7ce997-259b-452e-8b4e-cecc464142ca").url("/power").endsWith("cecc464142ca/power"));
        for(String h:new String[]{"http://panel.example.com","https://panel.example.com/server/abc","https://user@panel.example.com","https://panel.example.com?x=y","https://panel.example.com/#x","https://panel.example.com:99999","https://panel.example.com:0"})reject(h,"1a7ce997");
        reject("panel.example.com","../1a7ce997");reject("panel.example.com","1a7ce997?x");reject("panel.example.com","123");
        try{PanelEndpoint.token("ptla_123456789012345678901");throw new AssertionError();}catch(IllegalArgumentException expected){}
        try{PanelEndpoint.token("ptlc_1234567890123456789\r\nX:a");throw new AssertionError();}catch(IllegalArgumentException expected){}
        check(PanelEndpoint.token("ptlc_123456789012345678901").startsWith("ptlc_"));
        check(PanelEndpoint.signal("kill").equals("kill"));
        try{PanelEndpoint.signal("delete");throw new AssertionError();}catch(IllegalArgumentException expected){}
        check(PanelEndpoint.explain(403).contains("403"));
        System.out.println("Panel endpoint, credential and control validation passed");
    }
}
