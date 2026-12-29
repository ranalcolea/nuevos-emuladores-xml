package com.retroxml.manager;

import java.io.IOException;
import java.util.*;
import org.json.*;

/** Only public ES-DE URLs. Pin the listing and the two files to immutable revisions. */
final class OfficialHistory {
    static final int SIZE=20;
    private static final String API="https://gitlab.com/api/v4/projects/es-de%2Femulationstation-de/repository/";
    private static final String DIR="resources%2Fsystems%2Fandroid";
    interface Fetch { String read(String url) throws Exception; }
    final Fetch fetch;
    String head="";
    OfficialHistory() { this(url->SourceSpec.raw(url,"",false)); }
    OfficialHistory(Fetch f) { fetch=f; }

    static String sha(String value) throws IOException {
        if(!value.matches("[0-9a-f]{40}")) throw new IOException("Revisión de GitLab no válida.");
        return value;
    }
    static final class Revision {
        final String id,parent,title;
        Revision(JSONObject row) throws Exception {
            id=sha(row.getString("id"));
            JSONArray parents=row.getJSONArray("parent_ids");
            parent=parents.length()==0?"":sha(parents.getString(0));
            String date=row.getString("committed_date");
            title=date.substring(0,Math.min(date.length(),10))+" · "+id.substring(0,8)+"\n"+row.getString("title");
        }
    }

    List<Revision> page(int page) throws Exception {
        if(page<1) throw new IOException("Página no válida.");
        String ref=head.isEmpty()?"master":sha(head);
        JSONArray rows=new JSONArray(fetch.read(API+"commits?ref_name="+ref+"&path="+DIR+"&per_page="+SIZE+"&page="+page));
        List<Revision> out=new ArrayList<>();
        for(int i=0;i<rows.length();i++) out.add(new Revision(rows.getJSONObject(i)));
        if(page==1 && !out.isEmpty()) head=out.get(0).id;
        return out;
    }

    Config read(String id) throws Exception {
        String root=API+"files/"+DIR+"%2F";
        String suffix="/raw?ref="+sha(id);
        return new Config(fetch.read(root+Config.RULES+suffix),fetch.read(root+Config.SYSTEMS+suffix));
    }
}
