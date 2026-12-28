package com.retroxml.manager;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Ranked local evidence. No arbitrary code execution, no model pretending to know hidden extras. */
public final class Detector {
    private final Context ctx; private final PackageManager pm;
    public Detector(Context c){ctx=c;pm=c.getPackageManager();}
    public static class App {
        public final ApplicationInfo info; public final String label; public final boolean known;
        App(ApplicationInfo i,String l,boolean k){info=i;label=l;known=k;}
    }
    public static class Candidate {
        public final String component,reason;public final int score; public final boolean known,view;
        Candidate(String c,String r,int s,boolean k,boolean v){component=c;reason=r;score=s;known=k;view=v;}
        public String toString(){return component+"\n"+reason;}
    }
    static String normalized(String s){
        int slash=s.indexOf('/');if(slash<0)return s;String p=s.substring(0,slash),a=s.substring(slash+1);
        return p+"/"+(a.startsWith(".")?p+a:a);
    }
    public List<App> apps(Config conf,boolean all,String filter)throws Exception{
        Set<String> known=new HashSet<>();for(List<String> es:conf.emulatorEntries().values())for(String e:es)known.add(e.split("/")[0]);
        List<App> r=new ArrayList<>();String f=filter.toLowerCase(Locale.ROOT);
        for(ApplicationInfo a:pm.getInstalledApplications(0)){
            if(!a.enabled||a.packageName.equals(ctx.getPackageName()))continue;
            String label=String.valueOf(pm.getApplicationLabel(a)), text=(a.packageName+" "+label).toLowerCase(Locale.ROOT);
            boolean k=known.contains(a.packageName);
            boolean hint=text.matches(".*(emulator|emulador|retroarch|dolphin|citra|ppsspp|duckstation|vita3k|yuzu|eden|winlator|mame|melonds|nether|azahar|flycast|snes|emucore|pcsx|aethersx|skyline|sudachi).*");
            if(text.contains(f)&&(k||hint||all&&((a.flags&ApplicationInfo.FLAG_SYSTEM)==0||pm.getLaunchIntentForPackage(a.packageName)!=null)))r.add(new App(a,label,k));
        }
        r.sort(Comparator.comparing((App a)->!a.known).thenComparing(a->a.label.toLowerCase(Locale.ROOT)));return r;
    }
    public List<Candidate> activities(App app,Config conf,Uri rom,String mime)throws Exception{
        String pkg=app.info.packageName;Set<String> known=new HashSet<>();for(List<String> es:conf.emulatorEntries().values())for(String e:es)if(e.startsWith(pkg+"/"))known.add(normalized(e));
        Set<String> views=new HashSet<>();
        for(String type:new String[]{mime==null?"application/octet-stream":mime,"application/octet-stream","*/*"}){
            Intent v=new Intent(Intent.ACTION_VIEW).setPackage(pkg);
            v.setDataAndType(rom!=null?rom:Uri.parse("content://com.android.externalstorage.documents/document/primary%3AROMs%2Ftest.rom"),type);
            for(ResolveInfo ri:pm.queryIntentActivities(v,0))if(ri.activityInfo!=null)views.add(pkg+"/"+ri.activityInfo.name);
        }
        Intent launcher=pm.getLaunchIntentForPackage(pkg);
        String launch=launcher==null||launcher.getComponent()==null?"":pkg+"/"+launcher.getComponent().getClassName();
        PackageInfo pi=pm.getPackageInfo(pkg,PackageManager.GET_ACTIVITIES);
        List<Candidate> cs=new ArrayList<>();
        if(pi.activities!=null)for(ActivityInfo ai:pi.activities){
            if(!ai.exported||!ai.enabled||(ai.permission!=null&&pm.checkPermission(ai.permission,ctx.getPackageName())!=PackageManager.PERMISSION_GRANTED))continue;
            String c=pkg+"/"+ai.name,low=ai.name.toLowerCase(Locale.ROOT);
            boolean k=known.contains(c),v=views.contains(c),game=low.matches(".*(emulation|emulator|gameactivity|gameplay|playeractivity|retroactivity|nativeactivity).*");
            int score=(k?100:0)+(v?50:0)+(game?25:0)+(c.equals(launch)?5:0);
            String why=k?"Coincide con tu catálogo":v?"Acepta Intent VIEW con URI":game?"Nombre indica motor de juego (candidata)":c.equals(launch)?"Actividad principal (puede abrir solo menú)":"Actividad exportada, no confirmada";
            cs.add(new Candidate(c,why,score,k,v));
        }
        cs.sort(Comparator.comparingInt((Candidate c)->-c.score).thenComparing(c->c.component));return cs;
    }
    public List<String> extraHints(App app){
        // Bounded scan for literal keys in classes.dex. These are hints, not proof of an intent contract.
        String[] keys={"bootPath","AutoStartFile","rom_uri","gamePath","GamePath","ROM","romPath","path","rom_path","title_id","game_dir","iso_uri","FileNameEx","shortcut_path"};
        Set<String> found=new LinkedHashSet<>();int budget=24*1024*1024;
        List<String> paths=new ArrayList<>();paths.add(app.info.sourceDir);if(app.info.splitSourceDirs!=null)Collections.addAll(paths,app.info.splitSourceDirs);
        for(String path:paths){if(budget<=0)break;if(path==null)continue;try(ZipFile zip=new ZipFile(path)){
            Enumeration<? extends ZipEntry> it=zip.entries();while(it.hasMoreElements()&&budget>0){ZipEntry e=it.nextElement();if(!e.getName().matches("classes[0-9]*\\.dex"))continue;
                try(InputStream in=zip.getInputStream(e)){byte[] buf=new byte[32768];String tail="";int n;while(budget>0&&(n=in.read(buf,0,Math.min(buf.length,budget)))>0){budget-=n;String text=tail+new String(buf,0,n,java.nio.charset.StandardCharsets.ISO_8859_1);for(String key:keys)if(text.contains("\0"+key+"\0")||text.contains((char)key.length()+key+"\0"))found.add(key);tail=text.substring(Math.max(0,text.length()-64));}}
            }
        }catch(Exception ignored){}}
        return new ArrayList<>(found);
    }
}
