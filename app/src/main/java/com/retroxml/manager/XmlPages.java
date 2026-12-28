package com.retroxml.manager;
import java.util.*;
/** Exact text partition, with no newline insertion/removal or trim. */
final class XmlPages {
    private static final int MAX_CHARS=10000, MAX_LINES=70;
    private final List<String> pages=new ArrayList<>();
    XmlPages(String xml){
        int start=0, lines=0;
        for(int i=0;i<xml.length();i++){
            char c=xml.charAt(i);if(c=='\n')lines++;
            int end=i+1;
            if((lines>=MAX_LINES||end-start>=MAX_CHARS)&&!(Character.isHighSurrogate(c)&&end<xml.length()&&Character.isLowSurrogate(xml.charAt(end)))&&!(c=='\r'&&end<xml.length()&&xml.charAt(end)=='\n')){
                pages.add(xml.substring(start,end)); start=end;lines=0;
            }
        }
        if(start<xml.length()||pages.isEmpty())pages.add(xml.substring(start));
    }
    int size(){return pages.size();}
    String page(int i){return pages.get(i);}
    void replace(int i,String s){pages.set(i,s);}
    String join(){return String.join("",pages);}
}
