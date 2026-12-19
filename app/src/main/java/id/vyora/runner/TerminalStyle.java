package id.vyora.runner;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

final class TerminalStyle {
    static CharSequence render(String raw,boolean problems,String search){
        return render(raw,problems,search,null,false,false);
    }
    static CharSequence render(String raw,boolean problems,String search,TerminalPalette.Kind filter,boolean reveal,boolean compact){
        String clean=TerminalPalette.plain(raw);
        if(!reveal)clean=LogPrivacy.mask(clean);
        SpannableStringBuilder out=new SpannableStringBuilder();
        int start=0;
        TerminalPalette.Kind last=null;int spanStart=0;boolean collapsed=false;
        while(start<clean.length()){
            int end=clean.indexOf('\n',start);if(end<0)end=clean.length();
            String line=clean.substring(start,end);
            TerminalPalette.Kind kind=TerminalPalette.kind(line);
            if(compact&&filter==null&&!problems&&(search==null||search.isEmpty())&&(LogPrivacy.banner(line)||(line.startsWith("[Runner]")&&kind!=TerminalPalette.Kind.ERROR&&kind!=TerminalPalette.Kind.WARN))){
                if(!collapsed){out.append("… Detail teknis disembunyikan …\n");collapsed=true;}
                start=end+1;continue;
            }
            collapsed=false;
            if((filter==null||filter==kind)&&TerminalPalette.visible(line,problems,search)){
                if(last!=kind){
                    if(last!=null&&out.length()>spanStart)out.setSpan(new ForegroundColorSpan(last.color),spanStart,out.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    spanStart=out.length();last=kind;
                }
                out.append(line);if(end<clean.length())out.append('\n');
            }
            start=end+1;
        }
        if(last!=null&&out.length()>spanStart)out.setSpan(new ForegroundColorSpan(last.color),spanStart,out.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if(out.length()==0&&(filter!=null||problems||(search!=null&&!search.isEmpty())))return "Tidak ada log yang cocok.";
        return out;
    }
}
