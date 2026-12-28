package com.retroxml.manager;
import java.util.*;
/** Exact text partition, with no newline insertion/removal or trim. */
final class XmlPages {
    private static final int MAX_CHARS=10000, MAX_LINES=70;
    // Keep ordinary edits in their existing page. Reflow only when a page grows substantially.
    private static final int MAX_EDIT_CHARS=2*MAX_CHARS, MAX_EDIT_LINES=2*MAX_LINES;
    private final List<String> pages=new ArrayList<>();
    XmlPages(String xml){pages.addAll(partition(xml));}
    private static boolean lineEnd(String xml,int i){
        char c=xml.charAt(i);
        return c=='\n'||(c=='\r'&&(i+1==xml.length()||xml.charAt(i+1)!='\n'));
    }
    private static List<String> partition(String xml){
        List<String> parts=new ArrayList<>();int start=0,lines=0;
        for(int i=0;i<xml.length();i++){
            char c=xml.charAt(i);if(lineEnd(xml,i))lines++;
            int end=i+1;
            if((lines>=MAX_LINES||end-start>=MAX_CHARS)&&!(Character.isHighSurrogate(c)&&end<xml.length()&&Character.isLowSurrogate(xml.charAt(end)))&&!(c=='\r'&&end<xml.length()&&xml.charAt(end)=='\n')){
                parts.add(xml.substring(start,end)); start=end;lines=0;
            }
        }
        if(start<xml.length()||parts.isEmpty())parts.add(xml.substring(start));
        return parts;
    }
    static boolean needsReflow(String text){
        if(text.length()>MAX_EDIT_CHARS)return true;
        int lines=0;for(int i=0;i<text.length();i++)if(lineEnd(text,i)&&++lines>MAX_EDIT_LINES)return true;
        return false;
    }
    int size(){return pages.size();}
    String page(int i){return pages.get(i);}
    boolean replace(int i,String s){
        if(!needsReflow(s)){pages.set(i,s);return false;}
        List<String> parts=partition(s);pages.set(i,parts.get(0));
        if(parts.size()>1)pages.addAll(i+1,parts.subList(1,parts.size()));
        return parts.size()>1;
    }
    String join(){return String.join("",pages);}
}
