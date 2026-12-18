package id.vyora.runner;
public class TerminalPaletteTest {
    static void eq(Object a,Object b){if(!a.equals(b))throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        eq(TerminalPalette.plain("\u001b[31mnpm error\u001b[0m\r\n"),"npm error\n");
        eq(TerminalPalette.plain("\u001b]0;title\u0007ok"),"ok");
        eq(TerminalPalette.kind("npm error MODULE_NOT_FOUND"),TerminalPalette.Kind.ERROR);
        eq(TerminalPalette.kind("npm WARN deprecated"),TerminalPalette.Kind.WARN);
        eq(TerminalPalette.kind("[Exit 0]"),TerminalPalette.Kind.SUCCESS);
        eq(TerminalPalette.kind("[Exit 1]"),TerminalPalette.Kind.ERROR);
        eq(TerminalPalette.kind("$ start"),TerminalPalette.Kind.VYORA);
        eq(TerminalPalette.visible("npm error fail",true,"ERROR"),true);
        eq(TerminalPalette.visible("connected",true,""),false);
        eq(TerminalPalette.kind("[Runner] connected"),TerminalPalette.Kind.SUCCESS);
        System.out.println("TerminalPaletteTest passed");
    }
}
