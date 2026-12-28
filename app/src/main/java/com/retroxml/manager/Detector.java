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
        public final ApplicationInfo info; public final String label,searchText,evidence; public final boolean known, suggested;
        App(ApplicationInfo i,String l,boolean k){this(i,l,k,k||emulatorName(i.packageName+" "+l));}
        App(ApplicationInfo i,String l,boolean k,boolean hint){this(i,l,k,hint,i.packageName+" "+l,k?"Coincide con catálogo":hint?"Nombre o actividad de emulación":"Otra aplicación");}
        App(ApplicationInfo i,String l,boolean k,boolean hint,String search,String why){info=i;label=l;known=k;suggested=k||hint;searchText=search.toLowerCase(Locale.ROOT);evidence=why;}
        public boolean matches(String term){return searchText.contains(term.trim().toLowerCase(Locale.ROOT));}
    }
    public static final class Scan {
        public final List<App> apps;public final String diagnostics;
        Scan(List<App> a,String d){apps=a;diagnostics=d;}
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
    private static void rememberLabel(Map<String,LinkedHashSet<String>> labels,String pkg,CharSequence value){
        if(pkg==null||value==null)return;String l=value.toString().trim();if(!l.isEmpty()&&!l.equals(pkg))labels.computeIfAbsent(pkg,k->new LinkedHashSet<>()).add(l);
    }
    private static String className(String component){String n=normalized(component);int at=n.indexOf('/');return at<0?"":n.substring(at+1);}
    private static String expandName(String pkg,String name){return name==null?"":name.startsWith(".")?pkg+name:name;}
    public List<App> apps(Config conf,boolean all,String filter)throws Exception{return scan(conf,all,filter).apps;}
    public Scan scan(Config conf,boolean all,String filter)throws Exception{
        Set<String> engines=new HashSet<>();Map<String,LinkedHashSet<String>> names=new LinkedHashMap<>();Map<String,LinkedHashSet<String>> officialClasses=new LinkedHashMap<>();
        for(Map.Entry<String,List<String>> r:catalogEntries(conf).entrySet())for(String e:r.getValue()){
            String pkg=e.split("/")[0];names.computeIfAbsent(pkg,k->new LinkedHashSet<>()).add(r.getKey());
            String cls=className(e);officialClasses.computeIfAbsent(pkg,k->new LinkedHashSet<>()).add(cls);
            // Shared engine class is useful for variant packages, but generic MainActivity is not proof.
            if(!cls.isEmpty()&&!cls.startsWith(pkg+".")&&gameActivity(cls))engines.add(cls);
        }
        Map<String,List<ReferenceCatalog.Entry>> refs=ReferenceCatalog.read(ctx);
        Set<String> lookup=new LinkedHashSet<>(names.keySet());lookup.addAll(refs.keySet());
        Map<String,ApplicationInfo> inventory=new LinkedHashMap<>();Set<String> launchable=new HashSet<>();Map<String,LinkedHashSet<String>> launchLabels=new LinkedHashMap<>();
        List<String> diagnostics=new ArrayList<>();
        try{List<ApplicationInfo> list=pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS|PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS);diagnostics.add("Aplicaciones: "+list.size());for(ApplicationInfo a:list)if(a!=null&&a.packageName!=null)inventory.put(a.packageName,a);}catch(RuntimeException e){diagnostics.add("Aplicaciones: "+e.getClass().getSimpleName());}
        try{List<PackageInfo> list=pm.getInstalledPackages(PackageManager.MATCH_DISABLED_COMPONENTS|PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS);diagnostics.add("Paquetes: "+list.size());for(PackageInfo p:list)if(p.applicationInfo!=null&&p.packageName!=null)inventory.putIfAbsent(p.packageName,p.applicationInfo);}catch(RuntimeException e){diagnostics.add("Paquetes: "+e.getClass().getSimpleName());}
        for(String category:new String[]{Intent.CATEGORY_LAUNCHER,Intent.CATEGORY_LEANBACK_LAUNCHER}){
            try{List<ResolveInfo> list=pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category),0);diagnostics.add((category.equals(Intent.CATEGORY_LAUNCHER)?"Iconos de inicio: ":"Iconos de TV: ")+list.size());
                for(ResolveInfo ri:list)if(ri.activityInfo!=null){
                    ActivityInfo ai=ri.activityInfo;launchable.add(ai.packageName);
                    try{rememberLabel(launchLabels,ai.packageName,ri.loadLabel(pm));}catch(RuntimeException ignored){}
                    try{rememberLabel(launchLabels,ai.packageName,ai.loadLabel(pm));}catch(RuntimeException ignored){}
                    if(ai.applicationInfo!=null)inventory.putIfAbsent(ai.packageName,ai.applicationInfo);
                    else try{inventory.putIfAbsent(ai.packageName,pm.getApplicationInfo(ai.packageName,0));}catch(Exception ignored){}
                }
            }catch(RuntimeException e){diagnostics.add("Iconos: "+e.getClass().getSimpleName());}
        }
        try{
            LauncherApps launcher=(LauncherApps)ctx.getSystemService(Context.LAUNCHER_APPS_SERVICE);
            if(launcher!=null){List<LauncherActivityInfo> list=launcher.getActivityList(null,android.os.Process.myUserHandle());diagnostics.add("LauncherApps: "+list.size());
                for(LauncherActivityInfo li:list){
                    ApplicationInfo ai=li.getApplicationInfo();if(ai!=null){launchable.add(ai.packageName);inventory.putIfAbsent(ai.packageName,ai);try{rememberLabel(launchLabels,ai.packageName,li.getLabel());}catch(RuntimeException ignored){}}
                }
            }
        }catch(RuntimeException e){diagnostics.add("LauncherApps: "+e.getClass().getSimpleName());}
        int direct=0;
        for(String p:lookup)if(!inventory.containsKey(p)){
            ApplicationInfo found=null;
            try{found=pm.getApplicationInfo(p,PackageManager.MATCH_DISABLED_COMPONENTS);}catch(Exception ignored){}
            if(found==null)try{found=pm.getPackageInfo(p,0).applicationInfo;}catch(Exception ignored){}
            if(found!=null&&p.equals(found.packageName)){inventory.put(p,found);direct++;}
        }
        diagnostics.add("Referencias locales consultadas: "+lookup.size()+" paquetes");
        diagnostics.add("Búsqueda directa del catálogo: "+direct+" adicionales");
        diagnostics.add("Permiso de inventario: "+(pm.checkPermission("android.permission.QUERY_ALL_PACKAGES",ctx.getPackageName())==PackageManager.PERMISSION_GRANTED?"concedido":"no confirmado"));
        diagnostics.add("Android "+android.os.Build.VERSION.RELEASE+" · API "+android.os.Build.VERSION.SDK_INT);
        List<App> r=new ArrayList<>();String f=filter.trim().toLowerCase(Locale.ROOT);
        for(ApplicationInfo a:inventory.values()){
            if(a==null||a.packageName==null||a.packageName.equals(ctx.getPackageName()))continue;
            String label=a.packageName;try{label=String.valueOf(pm.getApplicationLabel(a));}catch(RuntimeException ignored){}
            Set<String> aliases=launchLabels.getOrDefault(a.packageName,new LinkedHashSet<>());
            Set<String> catalog=names.getOrDefault(a.packageName,new LinkedHashSet<>());
            String search=a.packageName+" "+label+" "+String.join(" ",aliases);
            // Use the label shown by the launcher when it is different from ApplicationInfo.
            for(String alias:aliases)if(emulatorName(alias)||label.equals(a.packageName)){label=alias;if(emulatorName(alias))break;}
            boolean k=false,hint=emulatorName(search),engine=false;
            List<ReferenceCatalog.Entry> references=refs.getOrDefault(a.packageName,Collections.emptyList());Set<String> declared=new HashSet<>();
            boolean visible=launchable.contains(a.packageName)||(a.flags&ApplicationInfo.FLAG_SYSTEM)==0||!references.isEmpty();
            if(visible||!catalog.isEmpty()||hint)try{
                PackageInfo pi=pm.getPackageInfo(a.packageName,PackageManager.GET_ACTIVITIES|PackageManager.MATCH_DISABLED_COMPONENTS);
                if(pi.activities!=null)for(ActivityInfo ai:pi.activities){
                    String cls=expandName(a.packageName,ai.name),target=expandName(a.packageName,ai.targetActivity);declared.add(cls);if(!target.isEmpty())declared.add(target);
                    if(engines.contains(cls)||engines.contains(target)||engineActivity(cls)||engineActivity(target))engine=true;
                }
            }catch(Exception ignored){}
            // A package can be reused by an optimized emulator, or by the real game/benchmark.
            // When the catalog names an activity, verify that activity even for official ES-DE rules.
            for(String cls:officialClasses.getOrDefault(a.packageName,new LinkedHashSet<>())){
                if(cls.isEmpty()||declared.contains(cls)){k=true;break;}
                try{ActivityInfo ai=pm.getActivityInfo(new ComponentName(a.packageName,cls),PackageManager.MATCH_DISABLED_COMPONENTS);if(ai!=null&&a.packageName.equals(ai.packageName)&&cls.equals(expandName(a.packageName,ai.name))){k=true;break;}}catch(Exception ignored){}
            }
            if(k)search+=" "+String.join(" ",catalog);
            // Package aliases may collide with genuine games/benchmarks. Match a real declared component.
            boolean refMatch=false;
            for(ReferenceCatalog.Entry reference:references){
                if(reference.activity.isEmpty())continue;
                boolean match=declared.contains(reference.activity);
                if(!match)try{ActivityInfo ai=pm.getActivityInfo(new ComponentName(a.packageName,reference.activity),PackageManager.MATCH_DISABLED_COMPONENTS);match=ai!=null&&a.packageName.equals(ai.packageName)&&reference.activity.equals(expandName(a.packageName,ai.name));}catch(Exception ignored){}
                if(match){refMatch=true;search+=" "+reference.label;if(label.equals(a.packageName)||!emulatorName(label)&&emulatorName(reference.label))label=reference.label;}
            }
            String why=k?"Coincide con catálogo ES-DE":refMatch?"Coincide con referencia y actividad instalada":engine?"Motor de emulación detectado":hint?"Nombre de emulador":"Otra aplicación";
            if(!a.enabled)why+=" · desactivada";
            boolean suggested=k||hint||engine||refMatch;
            if((suggested||all&&(visible||!f.isEmpty()))&&(search+" "+label).toLowerCase(Locale.ROOT).contains(f))r.add(new App(a,label,k,suggested,search+" "+label,why));
        }
        r.sort(Comparator.comparing((App a)->!a.suggested).thenComparing(a->!a.known).thenComparing(a->a.label.toLowerCase(Locale.ROOT)).thenComparing(a->a.info.packageName));
        diagnostics.add("Apps mostradas: "+r.size());
        return new Scan(r,String.join("\n",diagnostics));
    }
    static boolean engineActivity(String name){
        if(name==null)return false;String n=name.toLowerCase(Locale.ROOT);
        // Generic GameActivity/UnityPlayerActivity can be ordinary games, not emulators.
        return n.contains("emulation")||n.contains("emulator")||n.contains("launchgame")||n.contains("retroactivity");
    }
    static boolean gameActivity(String name){
        if(name==null)return false;String n=name.toLowerCase(Locale.ROOT);
        return n.contains("emulation")||n.contains("emulator")||n.contains("gameactivity")||n.contains("launchgame")||n.contains("gameplay")||n.contains("playeractivity")||n.contains("retroactivity")||n.contains("nativeactivity");
    }
    public List<Candidate> activities(App app,Config conf,Uri rom,String mime)throws Exception{
        String pkg=app.info.packageName;Set<String> known=new HashSet<>();for(List<String> es:catalogEntries(conf).values())for(String e:es)if(e.startsWith(pkg+"/"))known.add(normalized(e));
        Set<String> external=new HashSet<>();for(ReferenceCatalog.Entry e:ReferenceCatalog.read(ctx).getOrDefault(pkg,Collections.emptyList()))if(!e.activity.isEmpty())external.add(e.component());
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
        Set<String> exact=new HashSet<>(known);exact.addAll(external);
        for(String c:exact)if(!candidates.containsKey(c))try{collect.accept(pm.getActivityInfo(ComponentName.unflattenFromString(c),0));}catch(Exception ignored){}
        List<Candidate> cs=new ArrayList<>();
        for(ActivityInfo ai:candidates.values()){
            if(!app.info.enabled||!ai.exported||!ai.enabled||(ai.permission!=null&&pm.checkPermission(ai.permission,ctx.getPackageName())!=PackageManager.PERMISSION_GRANTED))continue;
            String c=normalized(pkg+"/"+ai.name);
            boolean k=known.contains(c),ref=external.contains(c),v=views.contains(c),game=gameActivity(ai.name);
            int score=(k?100:ref?90:0)+(v?50:0)+(game?25:0)+(c.equals(launch)?5:0);
            String why=k?"Coincide con catálogo ES-DE":ref?"Coincide con referencia externa y actividad accesible":v?"Acepta Intent VIEW con URI":game?"Nombre indica motor de juego (candidata)":c.equals(launch)?"Actividad principal (puede abrir solo menú)":"Actividad exportada, no confirmada";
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
