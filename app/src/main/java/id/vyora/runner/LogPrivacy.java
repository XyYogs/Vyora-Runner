package id.vyora.runner;

import java.util.regex.Pattern;

/** Best-effort masking for display/export. Not a guarantee of anonymous logs. */
final class LogPrivacy {
    private static final Pattern EMAIL=Pattern.compile("(?i)[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}");
    private static final Pattern JID=Pattern.compile("(?i)\\b[0-9]{6,20}(?::[0-9]+)?@(?:s\\.whatsapp\\.net|lid|g\\.us)\\b");
    private static final Pattern PHONE=Pattern.compile("(?<![\\p{Alnum}])\\+?[0-9](?:[ .()-]?[0-9]){7,14}(?![\\p{Alnum}])");
    private static final Pattern PAIR=Pattern.compile("(?i)((?:pairing(?:[ _-]+code)?|kode[ _-]+pairing|otp)\\s*[:=]\\s*)[^\\s]+");
    private static final Pattern TOKEN=Pattern.compile("(?i)\\b(?:ptlc_|ptla_|amk_)[A-Za-z0-9_-]+");
    private static final Pattern SECRET=Pattern.compile("(?i)((?:[\\\"']?(?:api[_ -]?key|access[_ -]?token|refresh[_ -]?token|authorization|password|secret|token)[\\\"']?)\\s*[:=]\\s*)(?:Bearer\\s+)?(?:\\\"[^\\\"\\r\\n]*\\\"|'[^'\\r\\n]*'|[^\\s,;]+)");
    static String mask(String raw){
        if(raw==null)return "";
        String s=PAIR.matcher(raw).replaceAll("$1[disamarkan]");
        s=SECRET.matcher(s).replaceAll("$1[disamarkan]");
        s=TOKEN.matcher(s).replaceAll("[key disamarkan]");
        s=JID.matcher(s).replaceAll("[ID WhatsApp]");
        s=EMAIL.matcher(s).replaceAll("[email disamarkan]");
        return PHONE.matcher(s).replaceAll("[nomor disamarkan]");
    }
    static boolean banner(String line){
        int blocks=0;
        for(int i=0;i<line.length();i++){char c=line.charAt(i);if(c>=0x2500&&c<=0x259f)blocks++;}
        return blocks>=8&&blocks*2>=line.length();
    }
}
