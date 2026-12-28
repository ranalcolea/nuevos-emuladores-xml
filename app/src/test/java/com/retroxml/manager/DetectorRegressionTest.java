package com.retroxml.manager;
import android.content.*;
import android.content.pm.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import java.util.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk=35)
public class DetectorRegressionTest {
    private Context ctx;
    private Config catalog;
    @Before public void setup() throws Exception {
        ctx=RuntimeEnvironment.getApplication();
        catalog=new Config(Config.read(ctx.getAssets().open("catalog/es_find_rules.xml")),Config.read(ctx.getAssets().open("catalog/es_systems.xml")));
    }
    private void app(String pkg,String title,String activity){
        ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.enabled=true;ai.nonLocalizedLabel=title;ai.flags=ApplicationInfo.FLAG_INSTALLED;
        ActivityInfo act=new ActivityInfo();act.packageName=pkg;act.name=pkg+"."+activity;act.applicationInfo=ai;act.enabled=true;act.exported=true;
        PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pi.activities=new ActivityInfo[]{act};
        org.robolectric.Shadows.shadowOf(ctx.getPackageManager()).installPackage(pi);
    }
    @Test public void screenshotFamiliesPlusUnknownAreVisible() throws Exception {
        String[] names={"RetroArch (AArch64)","Eden","Eden Nightly","Eden Legacy","Eden Legacy Nightly","nyushu","nyushu","ARMSX1","ARMSX3","SeedlessDS","ARMSX2"};
        for(int i=0;i<names.length;i++)app("example.fixture.emu"+i,names[i],"MainActivity");
        app("example.unfamiliar","New unnamed app","MainActivity");
        Detector d=new Detector(ctx);List<Detector.App> list=d.apps(catalog,true,"");
        for(int i=0;i<names.length;i++){String pkg="example.fixture.emu"+i;assertTrue(pkg,list.stream().anyMatch(a->pkg.equals(a.info.packageName)&&a.suggested));}
        assertEquals(2,d.apps(catalog,true,"nyushu").size());
        assertTrue(list.stream().anyMatch(a->a.info.packageName.equals("example.unfamiliar")));
        assertEquals(1,d.apps(catalog,true,"  NEW UNNAMED  ").size());
    }
    @Test public void catalogNotRequiredToFindUnknownAndKnownLabels() throws Exception {
        exactApp("com.retroarch.aarch64","Different label","com.retroarch.browser.retroactivity.RetroActivityFuture");
        app("example.unknown","Obscure name","LaunchGame");
        Config bad=new Config("<invalid","<invalid");
        Detector d=new Detector(ctx);List<Detector.App> result=d.apps(bad,true,"");
        assertTrue(result.stream().anyMatch(a->a.info.packageName.equals("com.retroarch.aarch64")&&a.known));
        assertTrue(result.stream().anyMatch(a->a.info.packageName.equals("example.unknown")&&a.suggested));
        Detector.App target=result.stream().filter(a->a.info.packageName.equals("example.unknown")).findFirst().get();
        List<Detector.Candidate> cs=d.activities(target,bad,null,null);assertEquals(1,cs.size());assertEquals("example.unknown/example.unknown.LaunchGame",cs.get(0).component);
    }
    @Test public void launcherAliasIdentifiesEmulatorDespiteUnrelatedPackageAndApplicationLabel() throws Exception {
        String pkg="example.unrelated.benchmark";
        app(pkg,"Benchmark","MainActivity");
        ActivityInfo alias=new ActivityInfo();alias.packageName=pkg;alias.name=pkg+".LauncherAlias";alias.enabled=true;alias.exported=true;alias.nonLocalizedLabel="nyushu Nightly";alias.applicationInfo=ctx.getPackageManager().getApplicationInfo(pkg,0);
        ResolveInfo result=new ResolveInfo();result.activityInfo=alias;result.nonLocalizedLabel="nyushu Nightly";
        org.robolectric.Shadows.shadowOf(ctx.getPackageManager()).addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),result);
        Detector d=new Detector(ctx);List<Detector.App> list=d.apps(catalog,true,"nyushu");
        assertEquals(1,list.size());Detector.App found=list.get(0);assertEquals(pkg,found.info.packageName);assertEquals("nyushu Nightly",found.label);assertTrue(found.suggested);assertTrue(found.matches("Benchmark"));assertTrue(found.matches("nyushu"));
    }
    @Test public void privateEngineIdentifiesForkButIsNeverSuggestedForLaunch() throws Exception {
        String pkg="example.spoof.game";
        ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.enabled=true;ai.nonLocalizedLabel="Benchmark";ai.flags=ApplicationInfo.FLAG_INSTALLED;
        ActivityInfo main=new ActivityInfo();main.packageName=pkg;main.name=pkg+".MainActivity";main.applicationInfo=ai;main.exported=true;main.enabled=true;
        ActivityInfo engine=new ActivityInfo();engine.packageName=pkg;engine.name="org.yuzu.yuzu_emu.activities.EmulationActivity";engine.applicationInfo=ai;engine.exported=false;engine.enabled=true;
        PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pi.activities=new ActivityInfo[]{main,engine};org.robolectric.Shadows.shadowOf(ctx.getPackageManager()).installPackage(pi);
        Detector d=new Detector(ctx);Detector.App row=d.apps(catalog,true,"Benchmark").get(0);assertTrue(row.suggested);assertFalse(row.known);assertEquals("Motor de emulación detectado",row.evidence);
        assertEquals(1,d.activities(row,catalog,null,null).size());assertFalse(d.activities(row,catalog,null,null).get(0).component.contains("EmulationActivity"));
    }
    @Test public void reportDistinguishesInventoryAndRecognition() throws Exception {
        app("example.unknown","Generic app","MainActivity");Detector.Scan scan=new Detector(ctx).scan(catalog,true,"");
        assertTrue(scan.diagnostics.contains("Permiso de inventario"));assertTrue(scan.diagnostics.contains("Iconos de inicio"));assertTrue(scan.diagnostics.contains("Apps mostradas"));
        assertTrue(scan.apps.stream().anyMatch(a->a.info.packageName.equals("example.unknown")&&!a.suggested));
    }
    private void exactApp(String pkg,String title,String cls){
        ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.enabled=true;ai.nonLocalizedLabel=title;ai.flags=ApplicationInfo.FLAG_INSTALLED;
        ActivityInfo act=new ActivityInfo();act.packageName=pkg;act.name=cls;act.applicationInfo=ai;act.enabled=true;act.exported=true;
        PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pi.activities=new ActivityInfo[]{act};
        org.robolectric.Shadows.shadowOf(ctx.getPackageManager()).installPackage(pi);
    }
    @Test public void allElevenReferenceVariantsRecognizedFromRealIdentifiersInSyntheticInventory() throws Exception {
        String y="org.yuzu.yuzu_emu.activities.EmulationActivity";
        String[][] cases={
            {"com.retroarch.aarch64","com.retroarch.browser.retroactivity.RetroActivityFuture"},
            {"dev.eden.eden_emulator",y},{"dev.eden.eden_nightly",y},{"dev.legacy.eden_emulator",y},{"dev.legacy.eden_emulator.nightly",y},
            {"emuready.nyushu.ABenchMark",y},{"com.futuremark.dmandroid.application",y},
            {"com.nanodata.armsx","com.armsx2.Main"},{"com.armsx3.play","com.armsx2.Main"},{"com.seedlessds.app","com.seedlessds.app.LaunchGame"},{"com.armsx2","com.armsx2.Main"}
        };
        for(String[] pair:cases)exactApp(pair[0],"Generic label",pair[1]);
        Detector d=new Detector(ctx);List<Detector.App> rows=d.apps(catalog,true,"");
        for(String[] pair:cases){
            Detector.App found=rows.stream().filter(a->a.info.packageName.equals(pair[0])).findFirst().orElseThrow(AssertionError::new);
            assertTrue(pair[0],found.suggested);List<Detector.Candidate> activities=d.activities(found,catalog,null,null);assertTrue(pair[0],activities.stream().anyMatch(a->a.component.equals(pair[0]+"/"+pair[1])));
        }
        assertEquals(2,d.apps(catalog,true,"nyushu").size());
    }
    @Test public void spoofPackageWithoutExpectedActivityIsNotAnEmulator() throws Exception {
        exactApp("com.futuremark.dmandroid.application","3DMark","com.futuremark.dmandroid.application.BenchmarkActivity");
        exactApp("com.miHoYo.Yuanshen","Genshin Impact","com.miHoYo.Yuanshen.UnityPlayerActivity");
        Detector d=new Detector(ctx);List<Detector.App> list=d.apps(catalog,true,"");
        for(String pkg:new String[]{"com.futuremark.dmandroid.application","com.miHoYo.Yuanshen"}){
            Detector.App a=list.stream().filter(x->x.info.packageName.equals(pkg)).findFirst().orElseThrow(AssertionError::new);
            assertFalse(pkg,a.suggested);
        }
        assertTrue(d.apps(catalog,true,"nyushu").isEmpty());
    }
    @Test public void referenceCatalogDoesNotCreateRowsForUninstalledApps() throws Exception {
        assertTrue(ReferenceCatalog.read(ctx).size()>=200);
        Detector d=new Detector(ctx);List<Detector.App> rows=d.apps(catalog,true,"");
        assertFalse(rows.stream().anyMatch(a->a.info.packageName.equals("dev.eden.eden_nightly")));
    }
    @Test public void pagePartitionPreservesUnicodeAndNewlines() throws Exception {
        String original=catalog.systems+"\r\n<!-- "+String.join("", Collections.nCopies(11000,"😀"))+" -->\r\n";
        XmlPages pages=new XmlPages(original);assertTrue(pages.size()>1);assertEquals(original,pages.join());
        for(int i=0;i<pages.size();i++){String p=pages.page(i);if(!p.isEmpty()){assertFalse(Character.isHighSurrogate(p.charAt(p.length()-1)));assertFalse(Character.isLowSurrogate(p.charAt(0)));}}
        String first=pages.page(0);pages.replace(0,first+"x");assertEquals(original.substring(0,first.length())+"x"+original.substring(first.length()),pages.join());
    }
}
