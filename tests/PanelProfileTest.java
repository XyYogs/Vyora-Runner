package id.vyora.runner;
public class PanelProfileTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void reject(Runnable r){try{r.run();throw new AssertionError("Invalid input accepted");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args){
        PanelEndpoint e=new PanelEndpoint("Panel.Example.com","1A7CE997");
        PanelProfile p=new PanelProfile("  Bot utama  ",e);
        check(p.label.equals("Bot utama"));check(p.display().contains("https://panel.example.com"));
        check(p.same(new PanelProfile("Lain",new PanelEndpoint("https://panel.example.com/","1a7ce997"))));
        check(!p.same(new PanelProfile("Lain",new PanelEndpoint("https://panel.example.com/","1a7ce998"))));
        check(!p.same(new PanelProfile("Lain",new PanelEndpoint("https://other.example.com/","1a7ce997"))));
        reject(()->new PanelProfile("",e));reject(()->new PanelProfile("a\nb",e));
        reject(()->new PanelProfile("ptlc_abcdefghijklmnopqrstuv",e));
        reject(()->new PanelProfile("a".repeat(61),e));
        System.out.println("Panel profile metadata and validation passed");
    }
}
