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
    @Test public void initialCatalogAndHome(){has("PLAYER 1 · TU CATÁLOGO");has("Guardar cambios en ES-DE");has("Fuentes y repositorios");has("Exportar borrador (ZIP)");}
    @Test public void editorBackReturnsHome(){click("Editar");has("EDITOR DE CONFIGURACIÓN");a.onBackPressed();has("PLAYER 1 · TU CATÁLOGO");}
    @Test public void backupBackReturnsHome(){click("Copias");has("SAVE POINTS");a.onBackPressed();has("PLAYER 1 · TU CATÁLOGO");}
    @Test public void rawRulesCancelReturnsEditor(){click("Editar");click("Editar es_find_rules.xml");has("es_find_rules.xml");click("Cancelar edición");has("EDITOR DE CONFIGURACIÓN");}
    @Test public void rawSystemsBackReturnsEditor(){click("Editar");click("Editar es_systems.xml");has("es_systems.xml");a.onBackPressed();has("EDITOR DE CONFIGURACIÓN");}
    @Test public void changedRawEditorConfirmsDiscard(){click("Editar");click("Editar es_find_rules.xml");EditText e=editor(a.getWindow().getDecorView());assertNotNull(e);e.append(" ");a.onBackPressed();AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(d);d.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();has("es_find_rules.xml");a.onBackPressed();ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("EDITOR DE CONFIGURACIÓN");}
    @Test public void invalidDraftStaysInEditor(){click("Editar");click("Editar es_find_rules.xml");EditText e=editor(a.getWindow().getDecorView());e.setText("<bad>");click("Validar y aceptar borrador");assertNotNull(ShadowAlertDialog.getLatestAlertDialog());has("es_find_rules.xml");}
    @Test public void validDraftReturnsEditor(){click("Editar");click("Editar es_find_rules.xml");click("Validar y aceptar borrador");has("EDITOR DE CONFIGURACIÓN");}
    @Test public void downloadDialogCancelReturnsHome(){click("Fuentes y repositorios");AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(d);d.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();has("PLAYER 1 · TU CATÁLOGO");}
    @Test public void detectorTabHasControlsAndBack(){click("Detectar");has("RADAR DE EMULADORES");has("Escanear emuladores");a.onBackPressed();has("PLAYER 1 · TU CATÁLOGO");}
    @Test public void candidateWizardCanCancel()throws Exception{
        android.content.pm.ApplicationInfo ai=new android.content.pm.ApplicationInfo();ai.packageName="com.example.fake";
        Detector.App fake=new Detector.App(ai,"Emulador sintético",false);
        Detector.Candidate ca=new Detector.Candidate("com.example.fake/com.example.fake.GameActivity","Candidata sintética",25,false,false);
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("wizard",Detector.App.class,Detector.Candidate.class);method.setAccessible(true);method.invoke(a,fake,ca);
        has("NUEVO LANZAMIENTO");has("Seleccionar ROM local");has("Probar el comando");has("Añadir al borrador");click("Volver al detector");
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("RADAR DE EMULADORES");
    }
    @Test public void profileCancelDoesNotChangeCatalog(){click("Editar");click("Adaptar RetroArch a SAF");ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();has("EDITOR DE CONFIGURACIÓN");}
    @Test public void newSystemCancelReturnsEditor(){click("Editar");click("Nuevo sistema");has("NUEVO SISTEMA");has("Crear sistema manual");has("Crear y detectar emulador");click("Cancelar");has("EDITOR DE CONFIGURACIÓN");}
    @Test public void sourceChooserSupportsGenericSources(){click("Fuentes y repositorios");AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(d);d.getListView().performItemClick(d.getListView().getAdapter().getView(1,null,d.getListView()),1,1);idle();has("CONECTAR GITHUB");has("Guardar fuente");a.onBackPressed();ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("PLAYER 1 · TU CATÁLOGO");}
    @Test public void newRuleCancelReturnsEditor(){click("Editar");click("Nueva regla manual");has("NUEVA REGLA");has("Crear regla");click("Cancelar");has("EDITOR DE CONFIGURACIÓN");}
    @Test public void managerOpensSystemChooser(){click("Editar");click("Gestionar sistemas");assertNotNull(ShadowAlertDialog.getLatestAlertDialog());ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();has("EDITOR DE CONFIGURACIÓN");}
}
