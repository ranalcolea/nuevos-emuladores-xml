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
        app("com.retroarch.aarch64","Different label","GameActivity");
        app("example.unknown","Obscure name","LaunchGame");
        Config bad=new Config("<invalid","<invalid");
        Detector d=new Detector(ctx);List<Detector.App> result=d.apps(bad,true,"");
        assertTrue(result.stream().anyMatch(a->a.info.packageName.equals("com.retroarch.aarch64")&&a.known));
        assertTrue(result.stream().anyMatch(a->a.info.packageName.equals("example.unknown")&&a.suggested));
        Detector.App target=result.stream().filter(a->a.info.packageName.equals("example.unknown")).findFirst().get();
        List<Detector.Candidate> cs=d.activities(target,bad,null,null);assertEquals(1,cs.size());assertEquals("example.unknown/example.unknown.LaunchGame",cs.get(0).component);
    }
    @Test public void pagePartitionPreservesUnicodeAndNewlines() throws Exception {
        String original=catalog.systems+"\r\n<!-- "+String.join("", Collections.nCopies(11000,"😀"))+" -->\r\n";
        XmlPages pages=new XmlPages(original);assertTrue(pages.size()>1);assertEquals(original,pages.join());
        for(int i=0;i<pages.size();i++){String p=pages.page(i);if(!p.isEmpty()){assertFalse(Character.isHighSurrogate(p.charAt(p.length()-1)));assertFalse(Character.isLowSurrogate(p.charAt(0)));}}
        String first=pages.page(0);pages.replace(0,first+"x");assertEquals(original.substring(0,first.length())+"x"+original.substring(first.length()),pages.join());
    }
}
