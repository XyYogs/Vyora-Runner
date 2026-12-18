package id.vyora.runner;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

final class TerminalStyle {
    static CharSequence render(String raw,boolean problems,String search){
        String clean=TerminalPalette.plain(raw);
        SpannableStringBuilder out=new SpannableStringBuilder();
        int start=0;
        TerminalPalette.Kind last=null;int spanStart=0;
        while(start<clean.length()){
            int end=clean.indexOf('\n',start);if(end<0)end=clean.length();
            String line=clean.substring(start,end);
            if(TerminalPalette.visible(line,problems,search)){
                TerminalPalette.Kind kind=TerminalPalette.kind(line);
                if(last!=kind){
                    if(last!=null&&out.length()>spanStart)out.setSpan(new ForegroundColorSpan(last.color),spanStart,out.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    spanStart=out.length();last=kind;
                }
                out.append(line);if(end<clean.length())out.append('\n');
            }
            start=end+1;
        }
        if(last!=null&&out.length()>spanStart)out.setSpan(new ForegroundColorSpan(last.color),spanStart,out.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if(out.length()==0&&(problems||(search!=null&&!search.isEmpty())))return "Tidak ada log yang cocok.";
        return out;
    }
}
