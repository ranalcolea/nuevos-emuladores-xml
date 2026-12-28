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
        public final ApplicationInfo info; public final String label; public final boolean known, suggested;
        App(ApplicationInfo i,String l,boolean k){this(i,l,k,k||emulatorName(i.packageName+" "+l));}
        App(ApplicationInfo i,String l,boolean k,boolean hint){info=i;label=l;known=k;suggested=k||hint;}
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
    static boolean emulatorName(String value){
        String t=value.toLowerCase(Locale.ROOT);
        for(String word:new String[]{"emulator","emulador","retroarch","dolphin","citra","ppsspp","duckstation","vita3k","yuzu","eden","nyushu","armsx","seedless","winlator","mame","melonds","nether","azahar","flycast","snes","emucore","pcsx","aethersx","skyline","sudachi","ryujinx","citron","suyu","lime3ds","mandarine","drastic","redream","lemuroid","pizzaboy","gambatte","mgba","dosbox","scummvm","retrobox","rpcs3","xenia","cxbx"})if(t.contains(word))return true;
        return false;
    }
    private Map<String,List<String>> catalogEntries(Config conf){
        Map<String,List<String>> result=new LinkedHashMap<>();
        // Detection does not depend on the imported draft being valid or complete.
        try {Config official=new Config(Config.read(ctx.getAssets().open("catalog/es_find_rules.xml")),Config.read(ctx.getAssets().open("catalog/es_systems.xml")));result.putAll(official.emulatorEntries());}catch(Exception ignored){}
        try {for(Map.Entry<String,List<String>> e:conf.emulatorEntries().entrySet())result.computeIfAbsent(e.getKey(),k->new ArrayList<>()).addAll(e.getValue());}catch(Exception ignored){}
        return result;
    }
    public List<App> apps(Config conf,boolean all,String filter)throws Exception{
        Set<String> known=new HashSet<>();for(List<String> es:catalogEntries(conf).values())for(String e:es)known.add(e.split("/")[0]);
        Map<String,ApplicationInfo> inventory=new LinkedHashMap<>();Set<String> launchable=new HashSet<>();
        try{for(ApplicationInfo a:pm.getInstalledApplications(0))if(a!=null)inventory.put(a.packageName,a);}catch(RuntimeException ignored){}
        try{for(PackageInfo p:pm.getInstalledPackages(0))if(p.applicationInfo!=null)inventory.putIfAbsent(p.packageName,p.applicationInfo);}catch(RuntimeException ignored){}
        for(String category:new String[]{Intent.CATEGORY_LAUNCHER,Intent.CATEGORY_LEANBACK_LAUNCHER}){
            try{for(ResolveInfo ri:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category),0))if(ri.activityInfo!=null){
                ActivityInfo ai=ri.activityInfo;launchable.add(ai.packageName);
                if(ai.applicationInfo!=null)inventory.putIfAbsent(ai.packageName,ai.applicationInfo);
                else try{inventory.putIfAbsent(ai.packageName,pm.getApplicationInfo(ai.packageName,0));}catch(Exception ignored){}
            }}catch(RuntimeException ignored){}
        }
        try{
            LauncherApps launcher=(LauncherApps)ctx.getSystemService(Context.LAUNCHER_APPS_SERVICE);
            if(launcher!=null)for(LauncherActivityInfo li:launcher.getActivityList(null,android.os.Process.myUserHandle())){
                ApplicationInfo ai=li.getApplicationInfo();if(ai!=null){launchable.add(ai.packageName);inventory.putIfAbsent(ai.packageName,ai);}
            }
        }catch(RuntimeException ignored){}
        // Direct lookup is useful if an inventory API returns a filtered or partial list.
        for(String p:known)if(!inventory.containsKey(p))try{inventory.put(p,pm.getApplicationInfo(p,0));}catch(Exception ignored){}
        List<App> r=new ArrayList<>();String f=filter.trim().toLowerCase(Locale.ROOT);
        for(ApplicationInfo a:inventory.values()){
            if(a==null||a.packageName==null||!a.enabled||a.packageName.equals(ctx.getPackageName()))continue;
            String label=a.packageName;try{label=String.valueOf(pm.getApplicationLabel(a));}catch(RuntimeException ignored){}
            String text=(a.packageName+" "+label).toLowerCase(Locale.ROOT);
            boolean k=known.contains(a.packageName),hint=emulatorName(text);
            boolean visible=launchable.contains(a.packageName)||(a.flags&ApplicationInfo.FLAG_SYSTEM)==0;
            if(visible&&!hint&&!k)try{PackageInfo pi=pm.getPackageInfo(a.packageName,PackageManager.GET_ACTIVITIES);if(pi.activities!=null)for(ActivityInfo ai:pi.activities)if(ai.exported&&gameActivity(ai.name)){hint=true;break;}}catch(Exception ignored){}
            if(text.contains(f)&&(k||hint||all&&(visible||!f.isEmpty())))r.add(new App(a,label,k,hint));
        }
        r.sort(Comparator.comparing((App a)->!a.suggested).thenComparing(a->!a.known).thenComparing(a->a.label.toLowerCase(Locale.ROOT)).thenComparing(a->a.info.packageName));return r;
    }
    static boolean gameActivity(String name){
        if(name==null)return false;String n=name.toLowerCase(Locale.ROOT);
        return n.contains("emulation")||n.contains("emulator")||n.contains("gameactivity")||n.contains("launchgame")||n.contains("gameplay")||n.contains("playeractivity")||n.contains("retroactivity")||n.contains("nativeactivity");
    }
    public List<Candidate> activities(App app,Config conf,Uri rom,String mime)throws Exception{
        String pkg=app.info.packageName;Set<String> known=new HashSet<>();for(List<String> es:catalogEntries(conf).values())for(String e:es)if(e.startsWith(pkg+"/"))known.add(normalized(e));
        Set<String> views=new HashSet<>();
        Map<String,ActivityInfo> candidates=new LinkedHashMap<>();
        java.util.function.Consumer<ActivityInfo> collect=ai->{if(ai!=null&&ai.name!=null&&pkg.equals(ai.packageName))candidates.put(normalized(pkg+"/"+ai.name),ai);};
        for(String type:new String[]{mime==null?"application/octet-stream":mime,"application/octet-stream","*/*"}){
            Intent v=new Intent(Intent.ACTION_VIEW).setPackage(pkg);
            v.setDataAndType(rom!=null?rom:Uri.parse("content://com.android.externalstorage.documents/document/primary%3AROMs%2Ftest.rom"),type);
            try{for(ResolveInfo ri:pm.queryIntentActivities(v,0))if(ri.activityInfo!=null){views.add(normalized(pkg+"/"+ri.activityInfo.name));collect.accept(ri.activityInfo);}}catch(RuntimeException ignored){}
        }
        String launch="";
        try{Intent launcher=pm.getLaunchIntentForPackage(pkg);if(launcher!=null&&launcher.getComponent()!=null){launch=normalized(pkg+"/"+launcher.getComponent().getClassName());collect.accept(pm.getActivityInfo(launcher.getComponent(),0));}}catch(Exception ignored){}
        try{PackageInfo pi=pm.getPackageInfo(pkg,PackageManager.GET_ACTIVITIES);if(pi.activities!=null)for(ActivityInfo ai:pi.activities)collect.accept(ai);}catch(Exception ignored){}
        for(String c:known)if(!candidates.containsKey(c))try{collect.accept(pm.getActivityInfo(ComponentName.unflattenFromString(c),0));}catch(Exception ignored){}
        List<Candidate> cs=new ArrayList<>();
        for(ActivityInfo ai:candidates.values()){
            if(!ai.exported||!ai.enabled||(ai.permission!=null&&pm.checkPermission(ai.permission,ctx.getPackageName())!=PackageManager.PERMISSION_GRANTED))continue;
            String c=normalized(pkg+"/"+ai.name);
            boolean k=known.contains(c),v=views.contains(c),game=gameActivity(ai.name);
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
