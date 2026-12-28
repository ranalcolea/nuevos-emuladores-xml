package com.retroxml.manager;
import android.app.*;
import android.content.DialogInterface;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class MenuJourneyTest {
    private MainActivity a;
    @Before public void setup(){a=Robolectric.buildActivity(MainActivity.class).setup().get();}
    View find(View v,String t){if(v instanceof TextView && ((TextView)v).getText().toString().equals(t))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View r=find(g.getChildAt(i),t);if(r!=null)return r;}}return null;}
    View find(String t){return find(a.getWindow().getDecorView(),t);}
    void click(String s){View v=find(s);assertNotNull("Control no encontrado: "+s,v);v.performClick();}
    void idle(){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    void has(String s){idle();assertNotNull(s,find(s));}
    EditText editor(View v){if(v instanceof EditText)return (EditText)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){EditText e=editor(g.getChildAt(i));if(e!=null)return e;}}return null;}
    void option(int i){AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(d);d.getListView().performItemClick(d.getListView().getAdapter().getView(i,null,d.getListView()),i,i);idle();}
    void xml(int i){click("Editar archivos XML");option(i);}
    void sources(){click("Abrir otra configuración");option(0);}
    @Test public void initialCatalogAndHome(){has("Tu configuración ES-DE");has("3. Guardar cambios");has("Abrir otra configuración");assertNull(find("Exportar borrador (ZIP)"));}
    @Test public void editorBackReturnsHome(){click("Editar");has("Editar configuración");a.onBackPressed();has("Tu configuración ES-DE");}
    @Test public void backupBackReturnsHome(){click("Copias");has("Copias de seguridad");a.onBackPressed();has("Tu configuración ES-DE");}
    @Test public void rawRulesCancelReturnsEditor(){click("Editar");xml(0);has("es_find_rules.xml");click("Cancelar");has("Editar configuración");}
    @Test public void rawSystemsBackReturnsEditor(){click("Editar");xml(1);has("es_systems.xml");a.onBackPressed();has("Editar configuración");}
    @Test public void changedRawEditorConfirmsDiscard(){click("Editar");xml(0);EditText e=editor(a.getWindow().getDecorView());assertNotNull(e);e.append(" ");a.onBackPressed();AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(d);d.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();has("es_find_rules.xml");a.onBackPressed();ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Editar configuración");}
    @Test public void invalidDraftStaysInEditor(){click("Editar");xml(0);EditText e=editor(a.getWindow().getDecorView());e.setText("<bad>");click("Aceptar cambios");assertNotNull(ShadowAlertDialog.getLatestAlertDialog());has("es_find_rules.xml");}
    @Test public void validDraftReturnsEditor(){click("Editar");xml(0);click("Aceptar cambios");has("Editar configuración");}
    @Test public void downloadDialogCancelReturnsHome(){sources();AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(d);d.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();has("Tu configuración ES-DE");}
    @Test public void detectorTabHasControlsAndBack(){click("Emuladores");has("Emuladores instalados");has("Actualizar lista");a.onBackPressed();has("Tu configuración ES-DE");}
    void awaitVisible(String label) throws Exception {long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);while(System.nanoTime()<end){idle();if(find(label)!=null)return;Thread.sleep(25);}has(label);}
    @Test public void installedEmulatorAppearsWithoutTogglingFilters() throws Exception{
        android.content.pm.ApplicationInfo ai=new android.content.pm.ApplicationInfo();ai.packageName="example.unknown.nyushu";ai.enabled=true;ai.nonLocalizedLabel="nyushu Nightly";ai.flags=android.content.pm.ApplicationInfo.FLAG_INSTALLED;
        android.content.pm.ActivityInfo act=new android.content.pm.ActivityInfo();act.packageName=ai.packageName;act.name=ai.packageName+".LaunchGame";act.applicationInfo=ai;act.enabled=true;act.exported=true;
        android.content.pm.PackageInfo pi=new android.content.pm.PackageInfo();pi.packageName=ai.packageName;pi.applicationInfo=ai;pi.activities=new android.content.pm.ActivityInfo[]{act};
        org.robolectric.Shadows.shadowOf(a.getPackageManager()).installPackage(pi);
        click("Emuladores");awaitVisible("nyushu Nightly");
        View label=find("nyushu Nightly");View parent=label;while(parent!=null&&!parent.isClickable())parent=parent.getParent() instanceof View?(View)parent.getParent():null;assertNotNull(parent);parent.performClick();
        long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);AlertDialog dialog=null;while(System.nanoTime()<end){idle();dialog=ShadowAlertDialog.getLatestAlertDialog();if(dialog!=null&&"nyushu Nightly".equals(String.valueOf(org.robolectric.Shadows.shadowOf(dialog).getTitle())))break;Thread.sleep(25);}
        assertNotNull(dialog);assertTrue(org.robolectric.Shadows.shadowOf(dialog).getMessage().toString().contains(".LaunchGame"));dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("NUEVO LANZAMIENTO");has("Elegir sistema");
    }
    @Test public void candidateWizardCanCancel()throws Exception{
        android.content.pm.ApplicationInfo ai=new android.content.pm.ApplicationInfo();ai.packageName="com.example.fake";
        Detector.App fake=new Detector.App(ai,"Emulador sintético",false);
        Detector.Candidate ca=new Detector.Candidate("com.example.fake/com.example.fake.GameActivity","Candidata sintética",25,false,false);
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("wizard",Detector.App.class,Detector.Candidate.class);method.setAccessible(true);method.invoke(a,fake,ca);
        has("NUEVO LANZAMIENTO");has("Seleccionar ROM local");has("Probar el comando");has("Añadir a ES-DE");click("Volver");
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Emuladores instalados");
    }
    <T extends View> T widget(View v,Class<T> cls){if(cls.isInstance(v))return cls.cast(v);if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){T r=widget(g.getChildAt(i),cls);if(r!=null)return r;}}return null;}
    @Test public void systemSearchSelectsRealDestination() throws Exception{
        android.content.pm.ApplicationInfo ai=new android.content.pm.ApplicationInfo();ai.packageName="example.unknown.fork";
        Detector.App fake=new Detector.App(ai,"Unknown",false);
        Detector.Candidate ca=new Detector.Candidate("example.unknown.fork/example.unknown.fork.GameActivity","Prueba",25,false,false);
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("wizard",Detector.App.class,Detector.Candidate.class);method.setAccessible(true);method.invoke(a,fake,ca);
        click("Elegir sistema");AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        EditText search=widget(dialog.getWindow().getDecorView(),EditText.class);assertNotNull(search);search.setText("ps2 ·");idle();
        ListView list=widget(dialog.getWindow().getDecorView(),ListView.class);assertNotNull(list);int target=-1;for(int i=0;i<list.getAdapter().getCount();i++){String item=list.getAdapter().getItem(i).toString();assertTrue(item.toLowerCase(java.util.Locale.ROOT).contains("ps2 ·"));if(item.startsWith("ps2 ·"))target=i;}assertTrue(target>=0);String selected=list.getAdapter().getItem(target).toString();list.performItemClick(list.getAdapter().getView(target,null,list),target,target);idle();has(selected);
        click("Añadir a ES-DE");AlertDialog confirmation=ShadowAlertDialog.getLatestAlertDialog();assertTrue(org.robolectric.Shadows.shadowOf(confirmation).getMessage().toString().contains("Sistema: ps2"));
    }
    @Test public void profileCancelDoesNotChangeCatalog(){click("Editar");click("Herramientas");option(2);option(0);ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();has("Editar configuración");}
    @Test public void newSystemCancelReturnsEditor(){click("Editar");click("Nuevo sistema");has("NUEVO SISTEMA");has("Crear sistema manual");has("Crear y detectar emulador");click("Cancelar");has("Editar configuración");}
    @Test public void sourceChooserSupportsGenericSources(){sources();AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(d);d.getListView().performItemClick(d.getListView().getAdapter().getView(1,null,d.getListView()),1,1);idle();has("CONECTAR GITHUB");has("Guardar fuente");a.onBackPressed();ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Tu configuración ES-DE");}
    @Test public void newRuleCancelReturnsEditor(){click("Editar");click("Reglas de emuladores");option(1);has("NUEVA REGLA");has("Crear regla");click("Cancelar");has("Editar configuración");}
    @Test public void xmlPagingRetainsEditsAcrossPagesAndCancel(){
        click("Editar");xml(1);
        EditText first=editor(a.getWindow().getDecorView());String original=first.getText().toString();
        first.append("<!-- cambio de prueba -->");click("Siguiente");assertNotEquals(original,first.getText().toString());
        click("Anterior");assertEquals(original+"<!-- cambio de prueba -->",first.getText().toString());
        click("Cancelar");ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Editar configuración");
        xml(1);assertEquals(original,editor(a.getWindow().getDecorView()).getText().toString());
    }
    @Test public void pageNavigationDoesNotChangeUneditedDocument(){
        click("Editar");xml(1);EditText ed=editor(a.getWindow().getDecorView());String original=ed.getText().toString();click("Siguiente");click("Anterior");assertEquals(original,ed.getText().toString());click("Aceptar cambios");has("Editar configuración");
    }
    @Test public void managerOpensSystemChooser(){click("Editar");click("Sistemas y consolas");assertNotNull(ShadowAlertDialog.getLatestAlertDialog());ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();has("Editar configuración");}
}
