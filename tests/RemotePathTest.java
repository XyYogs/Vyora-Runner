package id.vyora.runner;
public class RemotePathTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void reject(Runnable r){try{r.run();throw new AssertionError("Invalid input accepted");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args){
        check(RemotePath.child("/","folder").equals("/folder"));
        check(RemotePath.parent("/folder/x").equals("/folder"));
        check(RemotePath.parent("/").equals("/"));
        check(RemotePath.encode("/a+b & c").equals("%2Fa%2Bb+%26+c"));
        for(String bad:new String[]{"..",".","","a/b","a\\b","a\n","\u0000"})reject(()->RemotePath.name(bad));
        for(String bad:new String[]{"a","/a/../b","/a//b","/a/","//","/a\\b"})reject(()->RemotePath.path(bad));
        check(RemotePath.secureUrl("wss://node.example:8443/api/servers/id/ws","wss").startsWith("wss:"));
        check(RemotePath.secureUrl("https://node.example/upload?token=x","https").startsWith("https:"));
        for(String bad:new String[]{"http://node.example","https://u:p@node.example","https://node.example/#x","https://node.example:0","file:///tmp","https://node.example:99999"})reject(()->RemotePath.secureUrl(bad,"https"));
        System.out.println("Remote path and secure URL validation passed");
    }
}
