package id.vyora.runner;
import java.util.*;
import java.util.regex.Pattern;

/** A semantic palette, not a terminal emulator. Raw logs remain unchanged. */
final class TerminalPalette {
    enum Kind {
        TEXT(0xffe9dcfa), VYORA(0xffca9aff), INFO(0xffb2bfff),
        SUCCESS(0xff89e8c7), WARN(0xffffcf8a), ERROR(0xffff9cb7), MUTED(0xffa99abc);
        final int color; Kind(int value){color=value;}
    }
    private static final Pattern OSC=Pattern.compile("\u001b\\][^\u0007\u001b]*(?:\u0007|\u001b\\\\)");
    private static final Pattern CSI=Pattern.compile("\u001b\\[[0-?]*[ -/]*[@-~]");
    private static final Pattern ERROR=Pattern.compile("(?i)\\b(error|fatal|exception|failed|failure|gagal|denied|enoent|eacces|module_not_found|err!)\\b|gyp err!|\\[exit [1-9][0-9]*\\]");
    private static final Pattern WARN=Pattern.compile("(?i)\\b(warn(?:ing)?|peringatan|deprecated|retry|reconnecting|disconnect(?:ed)?|timeout)\\b");
    private static final Pattern SUCCESS=Pattern.compile("(?i)\\b(success(?:ful|fully)?|berhasil|connected|ready|online|up to date|siap)\\b|\\[exit 0\\]|✓");
    static String plain(String raw){
        if(raw==null)return "";
        return CSI.matcher(OSC.matcher(raw).replaceAll("")).replaceAll("").replace("\r\n","\n").replace('\r','\n').replace("\u001b","");
    }
    static Kind kind(String line){
        String v=line.trim();
        if(v.isEmpty())return Kind.MUTED;
        if(ERROR.matcher(v).find())return Kind.ERROR;
        if(WARN.matcher(v).find())return Kind.WARN;
        if(SUCCESS.matcher(v).find())return Kind.SUCCESS;
        if(v.startsWith("$ ")||v.startsWith("> ")||v.startsWith("[Runner]")||v.startsWith("[VYORA]")||v.contains("VYORA"))return Kind.VYORA;
        if(v.startsWith("[")||v.startsWith("npm ")||v.startsWith("gyp ")||v.startsWith("│")||v.startsWith("├"))return Kind.INFO;
        return Kind.TEXT;
    }
    static boolean visible(String line,boolean problems,String query){
        Kind k=kind(line);if(problems&&k!=Kind.ERROR&&k!=Kind.WARN)return false;
        return query==null||query.isEmpty()||line.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
    }
}
