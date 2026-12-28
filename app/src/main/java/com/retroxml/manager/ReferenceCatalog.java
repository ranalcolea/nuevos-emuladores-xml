package com.retroxml.manager;
import android.content.Context;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
/** Reference hints only; a matching actual installed component is required for a catalog match. */
final class ReferenceCatalog {
    static final class Entry {
        final String pkg,activity,label,source;
        Entry(String p,String a,String l,String s){pkg=p;activity=a;label=l;source=s;}
        String component(){return pkg+"/"+activity;}
    }
    static Map<String,List<Entry>> read(Context ctx){
        Map<String,List<Entry>> map=new LinkedHashMap<>();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(ctx.getAssets().open("catalog/emulator-references.tsv"),StandardCharsets.UTF_8))){
            for(String line;(line=in.readLine())!=null;){
                String[] x=line.split("\\t",-1);
                if(x.length!=4||x[0].isEmpty()||x[2].isEmpty())continue;
                map.computeIfAbsent(x[0],k->new ArrayList<>()).add(new Entry(x[0],x[1],x[2],x[3]));
            }
        }catch(IOException ignored){}
        return map;
    }
}
