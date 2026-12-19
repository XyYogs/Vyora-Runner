package id.vyora.runner;
public final class LogPrivacyTest {
    private static void check(boolean yes){if(!yes)throw new AssertionError(); }
    public static void main(String[] args){
        String input="Owner: +62 812-3456-7890\nEmail: sample@example.invalid\nMessage 628123456789@s.whatsapp.net\nAuthorization: Bearer EXAMPLESECRET\nAPI key: ptlc_sample_secret123\nPairing code: ABCD-EFGH\n[Exit 0]\nNode v22.22.0";
        String result=LogPrivacy.mask(input);
        for(String secret:new String[]{"+62","3456","sample@example","628123456789","EXAMPLESECRET","ptlc_sample_secret123","ABCD-EFGH"})check(!result.contains(secret));
        check(result.contains("[Exit 0]"));check(result.contains("Node v22.22.0"));
        check(LogPrivacy.mask("{\"token\":\"test-secret\"}").contains("[disamarkan]"));
        check(!LogPrivacy.mask("{\"token\":\"test-secret\"}").contains("test-secret"));
        check(LogPrivacy.banner("████████████"));
        check(!LogPrivacy.banner("Error: package missing"));
        check(LogPrivacy.mask(null).isEmpty());
        System.out.println("Log privacy masking and banner detection passed");
    }
}
