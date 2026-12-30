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
    boolean containsText(View v,String value){if(v instanceof TextView&&((TextView)v).getText().toString().contains(value))return true;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(containsText(g.getChildAt(i),value))return true;}return false;}
    void idle(){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    void has(String s){idle();assertNotNull(s,find(s));}
    EditText editor(View v){if(v instanceof EditText)return (EditText)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){EditText e=editor(g.getChildAt(i));if(e!=null)return e;}}return null;}
    void option(int i){AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(d);d.getListView().performItemClick(d.getListView().getAdapter().getView(i,null,d.getListView()),i,i);idle();}
    void xml(int i){click("Editar archivos XML");option(i);}
    ListView xmlList(){ListView l=widget(a.getWindow().getDecorView(),ListView.class);assertNotNull(l);return l;}
    String xmlText(){ListView l=xmlList();StringBuilder b=new StringBuilder();for(int i=0;i<l.getAdapter().getCount();i++)b.append(l.getAdapter().getItem(i));return b.toString();}
    EditText chunk(int index){ListView l=xmlList();l.performItemClick(l.getAdapter().getView(index,null,l),index,index);idle();AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertEquals("Editar texto XML",String.valueOf(org.robolectric.Shadows.shadowOf(d).getTitle()));return editor(d.getWindow().getDecorView());}
    void applyChunk(){ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();}
    void sources(){click("Abrir otra configuración");option(0);}
    @Test public void initialCatalogAndHome(){has("Tu configuración ES-DE");has("3. Guardar cambios");has("Abrir otra configuración");assertNull(find("Exportar borrador (ZIP)"));}
    @Test public void editorBackReturnsHome(){click("Editar");has("Editar configuración");a.onBackPressed();has("Tu configuración ES-DE");}
    @Test public void backupBackReturnsHome(){click("Copias");has("Copias de seguridad");a.onBackPressed();has("Tu configuración ES-DE");}
    @Test public void rawRulesCancelReturnsEditor(){click("Editar");xml(0);has("es_find_rules.xml");click("Cancelar");has("Editar configuración");}
    @Test public void rawSystemsBackReturnsEditor(){click("Editar");xml(1);has("es_systems.xml");a.onBackPressed();has("Editar configuración");}
    @Test public void changedRawEditorConfirmsDiscard(){click("Editar");xml(0);EditText e=chunk(0);assertNotNull(e);e.append(" ");applyChunk();a.onBackPressed();AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(d);d.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();has("es_find_rules.xml");a.onBackPressed();ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Editar configuración");}
    @Test public void invalidDraftStaysInEditor(){click("Editar");xml(0);EditText e=chunk(0);e.setText("<bad>");applyChunk();click("Aceptar cambios");assertNotNull(ShadowAlertDialog.getLatestAlertDialog());has("es_find_rules.xml");}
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
    @Test public void newSystemCancelReturnsEditor(){click("Editar");click("Añadir consola");has("Añadir una consola");has("Crear consola");has("Crear consola y buscar la app que abre sus juegos");click("Cancelar");has("Editar configuración");assertNull(find("Añadir una consola"));}
    @Test public void sourceChooserSupportsGenericSources(){sources();AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(d);d.getListView().performItemClick(d.getListView().getAdapter().getView(1,null,d.getListView()),1,1);idle();has("CONECTAR GITHUB");has("Guardar fuente");a.onBackPressed();ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Tu configuración ES-DE");}
    @Test public void newRuleCancelReturnsEditor(){click("Editar");click("Reglas de emuladores");option(1);has("NUEVA REGLA");has("Crear regla");click("Cancelar");has("Editar configuración");}
    @Test public void xmlScrollRetainsEditsAndCancel()throws Exception{
        click("Editar");xml(1);
        String original=xmlText();
        String full=com.retroxml.manager.Config.read(a.getAssets().open("catalog/es_systems.xml"));
        assertEquals(full,original);assertNull(find("Anterior"));assertNull(find("Siguiente"));assertNull(find("Ir a página"));
        assertTrue(xmlList().getAdapter().getCount()>1);
        int last=xmlList().getAdapter().getCount()-1;EditText ed=chunk(last);ed.append("<!-- cambio de prueba -->");applyChunk();
        assertEquals(original+"<!-- cambio de prueba -->",xmlText());
        click("Cancelar");ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Editar configuración");
        xml(1);assertEquals(original,xmlText());
    }
    @Test public void xmlScrollDoesNotChangeUneditedDocument()throws Exception{
        click("Editar");xml(1);String original=xmlText();ListView list=xmlList();
        assertTrue(list.getAdapter().getCount()>1);assertEquals(1f,((android.widget.LinearLayout.LayoutParams)list.getLayoutParams()).weight,0f);
        for(int i=0;i<list.getAdapter().getCount();i++)assertTrue(list.getAdapter().getItem(i).toString().length()<=10001);
        click("Aceptar cambios");has("Editar configuración");
        com.retroxml.manager.Config saved=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));
        assertEquals(original,saved.systems);
    }
    @Test public void editOfficialSystemWithLegacyExtensionAndReopenDraft() throws Exception{
        com.retroxml.manager.Config original=new com.retroxml.manager.Config(com.retroxml.manager.Config.read(a.getAssets().open("catalog/es_find_rules.xml")),com.retroxml.manager.Config.read(a.getAssets().open("catalog/es_systems.xml")));
        String[] before=original.systemMetadata("pcfx");
        click("Editar");click("Ver mis consolas y sus emuladores");has("Tus sistemas y consolas");
        EditText query=widget(a.getWindow().getDecorView(),EditText.class);assertNotNull(query);query.setText("pcfx");idle();
        ListView list=widget(a.getWindow().getDecorView(),ListView.class);int selected=-1;for(int j=0;j<list.getAdapter().getCount();j++)if(list.getAdapter().getItem(j).toString().equals("pcfx"))selected=j;assertTrue(selected>=0);
        list.performItemClick(list.getAdapter().getView(selected,null,list),selected,selected);idle();has("1. Fragmento XML de esta consola");click("Editar nombre y datos");
        has("Editar consola");editor(a.getWindow().getDecorView()).setText("PC-FX editada");click("Guardar datos de la consola");has("Editar configuración");
        com.retroxml.manager.Config reopened=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));
        assertEquals("PC-FX editada",reopened.systemMetadata("pcfx")[1]);assertEquals(before[3],reopened.systemMetadata("pcfx")[3]);assertEquals(original.commandsFor("pcfx"),reopened.commandsFor("pcfx"));assertEquals(original.rules,reopened.rules);
    }
    @Test public void repairTwoDamagedXmlOneAtATimeWithoutAllowingInvalidPair() throws Exception{
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("work");field.setAccessible(true);field.set(a,new com.retroxml.manager.Config("<ruleList>","<systemList>"));
        click("Editar");xml(0);chunk(0).setText("<ruleList/>");applyChunk();click("Aceptar cambios");
        AlertDialog partial=ShadowAlertDialog.getLatestAlertDialog();assertEquals("Guardar corrección parcial",String.valueOf(org.robolectric.Shadows.shadowOf(partial).getTitle()));
        partial.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Editar configuración");
        com.retroxml.manager.Config draft=Storage.readZipUnchecked(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));
        assertTrue(draft.validateDocument(true).ok());assertFalse(draft.validate().ok());
        try{new Storage(a).commit(android.net.Uri.parse("content://example.invalid/tree/draft"),draft,draft);fail("No puede escribir un par XML incompleto");}catch(java.io.IOException expected){assertTrue(expected.getMessage().contains("es_systems.xml"));}
        a.finish();idle();a=Robolectric.buildActivity(MainActivity.class).setup().get();
        has("Tu configuración ES-DE");click("Editar");
        xml(1);chunk(0).setText("<systemList/>");applyChunk();click("Aceptar cambios");has("Editar configuración");
        com.retroxml.manager.Config repaired=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));assertTrue(repaired.validate().ok());assertEquals("<ruleList/>",repaired.rules);
    }
    void openWizard(String pkg,String cls,String name)throws Exception{
        android.content.pm.ApplicationInfo ai=new android.content.pm.ApplicationInfo();ai.packageName=pkg;
        Detector.App fake=new Detector.App(ai,name,true);Detector.Candidate ca=new Detector.Candidate(pkg+"/"+cls,"Prueba",100,true,false);
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("wizard",Detector.App.class,Detector.Candidate.class);method.setAccessible(true);method.invoke(a,fake,ca);
    }
    void selectWizardSystem(String id)throws Exception{
        click("Elegir sistema");AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        EditText search=widget(dialog.getWindow().getDecorView(),EditText.class);search.setText(id+" ·");idle();
        ListView list=widget(dialog.getWindow().getDecorView(),ListView.class);int selected=-1;for(int j=0;j<list.getAdapter().getCount();j++)if(list.getAdapter().getItem(j).toString().startsWith(id+" ·"))selected=j;assertTrue(selected>=0);
        list.performItemClick(list.getAdapter().getView(selected,null,list),selected,selected);idle();
    }
    @Test public void wizardSavesSelectedEdenVariantAsExclusiveAlternative()throws Exception{
        String pkg="dev.legacy.eden_emulator",cls="org.yuzu.yuzu_emu.activities.EmulationActivity";
        com.retroxml.manager.Config base=new com.retroxml.manager.Config(com.retroxml.manager.Config.read(a.getAssets().open("catalog/es_find_rules.xml")),com.retroxml.manager.Config.read(a.getAssets().open("catalog/es_systems.xml")));
        openWizard(pkg,cls,"Eden Legacy");
        WizardPlan p=new WizardPlan(base,pkg+"/"+cls,"Eden Legacy");assertFalse(p.ruleId.equals("EDEN"));
        click("Añadir a ES-DE");AlertDialog confirmation=ShadowAlertDialog.getLatestAlertDialog();
        String message=String.valueOf(org.robolectric.Shadows.shadowOf(confirmation).getMessage());assertTrue(message.contains(pkg+"/"+cls));assertTrue(message.contains("%EMULATOR_"+p.ruleId+"%"));assertTrue(message.contains("%ACTION%=android.nfc.action.TECH_DISCOVERED"));
        confirmation.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Tu configuración ES-DE");
        com.retroxml.manager.Config draft=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));
        assertEquals(java.util.Collections.singletonList(pkg+"/"+cls),draft.emulatorEntries().get(p.ruleId));assertEquals(base.emulatorEntries().get("EDEN"),draft.emulatorEntries().get("EDEN"));assertEquals(base.commandsFor("switch").size()+1,draft.commandsFor("switch").size());
        openWizard(pkg,cls,"Eden Legacy");click("Añadir a ES-DE");has("Tu configuración ES-DE");
        com.retroxml.manager.Config same=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));assertEquals(draft.rules,same.rules);assertEquals(draft.systems,same.systems);
    }
    @Test public void wizardRequiresCoreChoiceForRetroArch()throws Exception{
        openWizard("com.retroarch.aarch64","com.retroarch.browser.retroactivity.RetroActivityFuture","RetroArch 64");
        selectWizardSystem("snes");has("Elegir comando del catálogo");click("Añadir a ES-DE");has("NUEVO LANZAMIENTO");assertFalse(new java.io.File(a.getFilesDir(),"draft.zip").exists());
        click("Elegir comando del catálogo");AlertDialog chooser=ShadowAlertDialog.getLatestAlertDialog();ListView list=chooser.getListView();if(list==null)list=widget(chooser.getWindow().getDecorView(),ListView.class);
        assertNotNull(list);assertTrue(list.getAdapter().getCount()>1);
        list.performItemClick(list.getAdapter().getView(0,null,list),0,0);idle();click("Añadir a ES-DE");
        AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();assertTrue(String.valueOf(org.robolectric.Shadows.shadowOf(confirm).getMessage()).contains("%EXTRA_LIBRETRO%="));
        confirm.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Tu configuración ES-DE");
    }
    @Test public void changingArgumentsDoesNotShowOldVerification()throws Exception{
        String pkg="dev.legacy.eden_emulator",cls="org.yuzu.yuzu_emu.activities.EmulationActivity";
        openWizard(pkg,cls,"Eden Legacy");
        java.lang.reflect.Field commandField=MainActivity.class.getDeclaredField("cmdField");commandField.setAccessible(true);EditText command=(EditText)commandField.get(a);
        java.lang.reflect.Field statusField=MainActivity.class.getDeclaredField("testLabel");statusField.setAccessible(true);TextView status=(TextView)statusField.get(a);
        String original=command.getText().toString();java.lang.reflect.Method key=MainActivity.class.getDeclaredMethod("testKey",String.class,String.class);key.setAccessible(true);
        String verified=(String)key.invoke(a,pkg+"/"+cls,original);
        a.getPreferences(0).edit().putBoolean("verified:"+verified,true).commit();
        command.setText(original+" ");idle();assertTrue(status.getText().toString().contains("Comando probado localmente"));
        command.setText(original.replace("%ROMPROVIDER%","%ROMSAF%"));idle();assertTrue(status.getText().toString().contains("no probado"));
        command.setText(original);idle();assertTrue(status.getText().toString().contains("Comando probado localmente"));
    }
    @Test public void managerOpensSystemChooser(){click("Editar");click("Ver mis consolas y sus emuladores");has("Tus sistemas y consolas");EditText search=widget(a.getWindow().getDecorView(),EditText.class);assertNotNull(search);assertEquals("Buscar consola, nombre o identificador…",search.getHint().toString());a.onBackPressed();has("Editar configuración");}
    void fields(View view,java.util.List<EditText> out){if(view instanceof EditText)out.add((EditText)view);else if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++)fields(g.getChildAt(i),out);}}
    @Test public void githubDefaultBranchCanBeSavedReopenedAndEdited()throws Exception{
        sources();option(1);has("CONECTAR GITHUB");
        java.util.List<EditText> entries=new java.util.ArrayList<>();fields(a.getWindow().getDecorView(),entries);assertEquals(4,entries.size());
        assertEquals("",entries.get(2).getText().toString());
        entries.get(0).setText("Catálogo genérico");entries.get(1).setText("https://github.com/example/repo");entries.get(3).setText("perfiles/saf");
        click("Guardar fuente");idle();AlertDialog chooser=ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(chooser.getListView().getAdapter().getItem(3).toString().contains("rama predeterminada"));
        org.json.JSONArray saved=new org.json.JSONArray(a.getPreferences(0).getString("sources","[]"));
        assertEquals(1,saved.length());assertEquals("",saved.getJSONObject(0).getString("ref"));assertEquals("example/repo",saved.getJSONObject(0).getString("repo"));
        chooser.dismiss();a.finish();idle();a=Robolectric.buildActivity(MainActivity.class).setup().get();
        sources();option(3);option(1);has("CONECTAR GITHUB");entries.clear();fields(a.getWindow().getDecorView(),entries);
        assertEquals("Catálogo genérico",entries.get(0).getText().toString());assertEquals("",entries.get(2).getText().toString());assertEquals("perfiles/saf",entries.get(3).getText().toString());
        entries.get(2).setText("feature/branch");click("Guardar fuente");idle();chooser=ShadowAlertDialog.getLatestAlertDialog();assertTrue(chooser.getListView().getAdapter().getItem(3).toString().contains("feature/branch"));
        saved=new org.json.JSONArray(a.getPreferences(0).getString("sources","[]"));assertEquals(1,saved.length());assertEquals("feature/branch",saved.getJSONObject(0).getString("ref"));
    }

    EditText wizardField(String name)throws Exception{
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField(name);field.setAccessible(true);return (EditText)field.get(a);
    }
    android.net.Uri pickSyntheticRom()throws Exception{
        click("Seleccionar ROM local");
        org.robolectric.shadows.ShadowActivity.IntentForResult request=org.robolectric.Shadows.shadowOf(a).getNextStartedActivityForResult();
        assertNotNull(request);assertEquals(13,request.requestCode);
        android.net.Uri rom=android.net.Uri.parse("content://example.roms/document/test.bin");
        a.onActivityResult(13,Activity.RESULT_OK,new android.content.Intent().setData(rom));idle();while(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity()!=null){}return rom;
    }
    @Test public void duckStationOfficialCommandDispatchesCorrectBooleanExtra()throws Exception{
        String pkg="com.github.stenzek.duckstation",cls=pkg+".EmulationActivity";
        openWizard(pkg,cls,"DuckStation");
        String command=wizardField("cmdField").getText().toString();assertTrue(command,command.contains("%EXTRABOOL_resumeState%=false"));assertTrue(command.contains("%EXTRA_bootPath%=%ROMSAF%"));
        android.net.Uri rom=pickSyntheticRom();click("Probar el comando");idle();
        android.content.Intent intent=org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull("El comando oficial de DuckStation debe poder probarse localmente",intent);
        assertEquals(new android.content.ComponentName(pkg,cls),intent.getComponent());
        assertTrue(intent.hasExtra("resumeState"));assertEquals(Boolean.FALSE,intent.getExtras().get("resumeState"));
        assertEquals(rom.toString(),intent.getStringExtra("bootPath"));assertEquals(rom,intent.getClipData().getItemAt(0).getUri());
        assertTrue((intent.getFlags()&android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0);
        assertTrue((intent.getFlags()&android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)!=0);
        assertTrue((intent.getFlags()&android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)!=0);
        assertFalse("Enviar Intent no es confirmar carga",a.getPreferences(0).getAll().keySet().stream().anyMatch(k->k.startsWith("verified:")));
        a.onResume();idle();AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();assertEquals("¿Arrancó el juego?",String.valueOf(org.robolectric.Shadows.shadowOf(confirm).getTitle()));
        confirm.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();assertFalse(a.getPreferences(0).getAll().keySet().stream().anyMatch(k->k.startsWith("verified:")));
    }

    @Test public void typedLiteralExtrasPreserveIntentTypesAndUri()throws Exception{
        String pkg="example.unknown.emulator",cls=pkg+".LaunchGame";
        openWizard(pkg,cls,"Emulador sintético");
        String prefix="%EMULATOR_"+wizardField("ruleField").getText().toString()+"%";
        wizardField("cmdField").setText(prefix+" %ACTION%=android.intent.action.VIEW %CATEGORY%=android.intent.category.DEFAULT %MIMETYPE%=application/octet-stream %DATA%=%ROMSAF% %EXTRABOOL_autoStartGame%=true %EXTRAINTEGER_slot%=-2 %EXTRA_slotName%=demo");
        android.net.Uri rom=pickSyntheticRom();click("Probar el comando");idle();
        android.content.Intent intent=org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();assertNotNull(intent);
        assertEquals(new android.content.ComponentName(pkg,cls),intent.getComponent());
        assertEquals(android.content.Intent.ACTION_VIEW,intent.getAction());assertEquals(rom,intent.getData());assertEquals("application/octet-stream",intent.getType());
        assertTrue(intent.hasCategory(android.content.Intent.CATEGORY_DEFAULT));assertEquals(Boolean.TRUE,intent.getExtras().get("autoStartGame"));
        assertEquals(Integer.valueOf(-2),intent.getExtras().get("slot"));assertEquals("demo",intent.getStringExtra("slotName"));
    }
    @Test public void invalidTypedAndDynamicExtrasNeverLaunchOrRecordSuccess()throws Exception{
        openWizard("example.unknown.emulator","example.unknown.emulator.LaunchGame","Emulador sintético");
        String prefix="%EMULATOR_"+wizardField("ruleField").getText().toString()+"% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF% ";
        pickSyntheticRom();
        for(String invalid:new String[]{"%EXTRABOOL_flag%=maybe","%EXTRAINTEGER_slot%=2147483648","%EXTRAINTEGER_app_id%=%INJECT%=%ROM%","%EXTRABOOL_flag%=true %EXTRA_flag%=other","%EXTRAARRAY_args%=-r,%INJECT%=%BASENAME%.psvita","%EXTRA_bootPath%=%EXTERNALDATA%/file"}){
            wizardField("cmdField").setText(prefix+invalid);click("Probar el comando");idle();
            AlertDialog error=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(invalid,error);assertEquals("No se pudo completar",String.valueOf(org.robolectric.Shadows.shadowOf(error).getTitle()));
            assertNull("No debe lanzar: "+invalid,org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());
            assertFalse(a.getPreferences(0).getAll().keySet().stream().anyMatch(k->k.startsWith("verified:")));
            error.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        }
    }

    private void installWizardFixture(String pkg,String cls){
        android.content.pm.ApplicationInfo ai=new android.content.pm.ApplicationInfo();ai.packageName=pkg;ai.enabled=true;ai.nonLocalizedLabel="Emulador sintético";ai.flags=android.content.pm.ApplicationInfo.FLAG_INSTALLED;
        android.content.pm.ActivityInfo act=new android.content.pm.ActivityInfo();act.packageName=pkg;act.name=cls;act.applicationInfo=ai;act.enabled=true;act.exported=true;
        android.content.pm.PackageInfo pi=new android.content.pm.PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pi.activities=new android.content.pm.ActivityInfo[]{act};
        org.robolectric.Shadows.shadowOf(a.getPackageManager()).installPackage(pi);
    }
    private void beginRomPicker(){
        click("Seleccionar ROM local");
        org.robolectric.shadows.ShadowActivity.IntentForResult request=org.robolectric.Shadows.shadowOf(a).getNextStartedActivityForResult();
        assertNotNull(request);assertEquals(13,request.requestCode);
        while(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity()!=null){}
    }
    private void recreateWizard(org.robolectric.android.controller.ActivityController<MainActivity> controller){
        android.os.Bundle state=new android.os.Bundle();controller.pause().saveInstanceState(state).stop().destroy();idle();
        a=Robolectric.buildActivity(MainActivity.class).create(state).start().restoreInstanceState(state).resume().visible().get();
    }
    @Test public void romPickerRestoresExactEditedWizardAfterRecreation()throws Exception{
        org.robolectric.android.controller.ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();String pkg="example.rompicker.emulator",cls=pkg+".LaunchGame";
        installWizardFixture(pkg,cls);openWizard(pkg,cls,"Emulador sintético");selectWizardSystem("psp");
        click("Opciones del comando");String command="%EMULATOR_RX_FIXTURE% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%";
        wizardField("ruleField").setText("RX_FIXTURE");wizardField("labelField").setText("Mi alternativa");wizardField("cmdField").setText(command);wizardField("rawPath").setText("/storage/emulated/0/ROMs/prueba.bin");
        beginRomPicker();recreateWizard(controller);
        android.net.Uri rom=android.net.Uri.parse("content://example.roms/document/picker.bin");
        a.onActivityResult(13,Activity.RESULT_OK,new android.content.Intent().setData(rom).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION));idle();
        has("NUEVO LANZAMIENTO");assertEquals("RX_FIXTURE",wizardField("ruleField").getText().toString());assertEquals("Mi alternativa",wizardField("labelField").getText().toString());assertEquals(command,wizardField("cmdField").getText().toString());assertEquals("/storage/emulated/0/ROMs/prueba.bin",wizardField("rawPath").getText().toString());
        assertTrue(wizardField("ruleField").isShown());
        java.lang.reflect.Field selectedRom=MainActivity.class.getDeclaredField("testRom");selectedRom.setAccessible(true);assertEquals(rom,selectedRom.get(a));
        assertNull(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());assertFalse(a.getPreferences(0).getAll().keySet().stream().anyMatch(k->k.startsWith("verified:")));
        click("Añadir a ES-DE");AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();
        String message=String.valueOf(org.robolectric.Shadows.shadowOf(confirm).getMessage());assertTrue(message.contains("Sistema: psp"));assertTrue(message.contains("Mi alternativa"));assertTrue(message.contains(pkg+"/"+cls));assertTrue(message.contains(command));
        assertFalse(new java.io.File(a.getFilesDir(),"draft.zip").exists());
    }

    @Test public void romPickerCancellationRestoresUnselectedSystemAndDoesNotSave()throws Exception{
        org.robolectric.android.controller.ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();String pkg="example.rompicker.cancel",cls=pkg+".LaunchGame";installWizardFixture(pkg,cls);openWizard(pkg,cls,"Emulador sintético");
        has("Elegir sistema");click("Opciones del comando");wizardField("labelField").setText("Pendiente");
        String before=wizardField("cmdField").getText().toString();
        beginRomPicker();recreateWizard(controller);a.onActivityResult(13,Activity.RESULT_CANCELED,null);idle();
        has("NUEVO LANZAMIENTO");has("Elegir sistema");assertEquals("Pendiente",wizardField("labelField").getText().toString());assertEquals(before,wizardField("cmdField").getText().toString());
        assertTrue(wizardField("labelField").isShown());
        android.os.Bundle after=new android.os.Bundle();a.onSaveInstanceState(after);assertFalse(after.containsKey("romWizard"));
        assertFalse(new java.io.File(a.getFilesDir(),"draft.zip").exists());assertNull(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());
        click("Volver");AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();assertEquals("Salir sin aceptar",String.valueOf(org.robolectric.Shadows.shadowOf(confirm).getTitle()));
        confirm.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Emuladores instalados");
    }
    @Test public void unavailableComponentAfterRecreationDoesNotReceivePickedRom()throws Exception{
        org.robolectric.android.controller.ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();String pkg="example.rompicker.disabled",cls=pkg+".LaunchGame";installWizardFixture(pkg,cls);openWizard(pkg,cls,"Emulador sintético");
        beginRomPicker();a.getPackageManager().setComponentEnabledSetting(new android.content.ComponentName(pkg,cls),android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,android.content.pm.PackageManager.DONT_KILL_APP);
        recreateWizard(controller);AlertDialog error=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(error);assertEquals("Emulador no disponible",String.valueOf(org.robolectric.Shadows.shadowOf(error).getTitle()));
        android.net.Uri rom=android.net.Uri.parse("content://example.roms/document/picker.bin");
        a.onActivityResult(13,Activity.RESULT_OK,new android.content.Intent().setData(rom));idle();has("Tu configuración ES-DE");assertNull(find("NUEVO LANZAMIENTO"));
        java.lang.reflect.Field selectedRom=MainActivity.class.getDeclaredField("testRom");selectedRom.setAccessible(true);assertNull(selectedRom.get(a));
        assertNull(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());assertFalse(new java.io.File(a.getFilesDir(),"draft.zip").exists());
    }
    @Test public void invalidRomResultDoesNotReplacePreviousDocumentOrLaunch()throws Exception{
        openWizard("example.rompicker.bad","example.rompicker.bad.LaunchGame","Emulador sintético");
        android.net.Uri prior=pickSyntheticRom();beginRomPicker();
        a.onActivityResult(13,Activity.RESULT_OK,new android.content.Intent().setData(android.net.Uri.parse("file:///tmp/other.bin")));idle();
        AlertDialog error=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(error);assertEquals("ROM no disponible",String.valueOf(org.robolectric.Shadows.shadowOf(error).getTitle()));
        java.lang.reflect.Field selectedRom=MainActivity.class.getDeclaredField("testRom");selectedRom.setAccessible(true);assertEquals(prior,selectedRom.get(a));assertNull(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());
    }

    private String verificationKey(String component,String command)throws Exception{
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("testKey",String.class,String.class);method.setAccessible(true);return "verified:"+method.invoke(a,component,command);
    }
    private android.content.Intent launchCurrentTest(){
        click("Probar el comando");idle();
        android.content.Intent sent=org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();assertNotNull(sent);return sent;
    }
    @Test public void actualLaunchContextAndConfirmationSurviveActivityRecreation()throws Exception{
        org.robolectric.android.controller.ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();String pkg="example.launch.recreated",cls=pkg+".LaunchGame";installWizardFixture(pkg,cls);openWizard(pkg,cls,"Emulador sintético");selectWizardSystem("psp");
        click("Opciones del comando");String command="%EMULATOR_RX_CONFIRMED% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%";
        wizardField("ruleField").setText("RX_CONFIRMED");wizardField("labelField").setText("Prueba exacta");wizardField("cmdField").setText(command);
        android.net.Uri rom=pickSyntheticRom();android.content.Intent sent=launchCurrentTest();assertEquals(rom,sent.getData());
        String key=verificationKey(pkg+"/"+cls,command);assertFalse(a.getPreferences(0).getBoolean(key,false));
        recreateWizard(controller);has("NUEVO LANZAMIENTO");assertEquals(command,wizardField("cmdField").getText().toString());assertEquals("Prueba exacta",wizardField("labelField").getText().toString());
        assertNull("No relanzar el emulador",org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());assertFalse(a.getPreferences(0).getBoolean(key,false));
        AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(confirm);assertEquals("¿Arrancó el juego?",String.valueOf(org.robolectric.Shadows.shadowOf(confirm).getTitle()));
        confirm.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();assertTrue(a.getPreferences(0).getBoolean(key,false));
        assertEquals(1,a.getPreferences(0).getAll().keySet().stream().filter(k->k.startsWith("verified:")).count());
        android.os.Bundle state=new android.os.Bundle();a.onSaveInstanceState(state);assertFalse(state.containsKey("launchWizard"));
    }

    @Test public void recreatedConfirmationNegativeClearsOnlyTheTestedCommand()throws Exception{
        org.robolectric.android.controller.ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();String pkg="example.launch.negative",cls=pkg+".LaunchGame";installWizardFixture(pkg,cls);openWizard(pkg,cls,"Emulador sintético");
        String command=wizardField("cmdField").getText().toString();String key=verificationKey(pkg+"/"+cls,command),other=verificationKey(pkg+"/"+cls,command+" %EXTRA_other%=one");
        a.getPreferences(0).edit().putBoolean(key,true).putBoolean(other,true).commit();
        pickSyntheticRom();launchCurrentTest();a.onResume();idle();
        assertEquals("¿Arrancó el juego?",String.valueOf(org.robolectric.Shadows.shadowOf(ShadowAlertDialog.getLatestAlertDialog()).getTitle()));
        recreateWizard(controller);AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(confirm);assertEquals("¿Arrancó el juego?",String.valueOf(org.robolectric.Shadows.shadowOf(confirm).getTitle()));
        assertNull(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());
        confirm.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();assertFalse(a.getPreferences(0).getBoolean(key,false));assertTrue(a.getPreferences(0).getBoolean(other,false));
        android.os.Bundle state=new android.os.Bundle();a.onSaveInstanceState(state);assertFalse(state.containsKey("launchWizard"));
    }
    @Test public void cancellingTestConfirmationDoesNotCreateProof()throws Exception{
        String pkg="example.launch.cancel",cls=pkg+".LaunchGame";openWizard(pkg,cls,"Emulador sintético");
        String command=wizardField("cmdField").getText().toString(),key=verificationKey(pkg+"/"+cls,command);
        pickSyntheticRom();launchCurrentTest();a.onResume();idle();AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();assertEquals("¿Arrancó el juego?",String.valueOf(org.robolectric.Shadows.shadowOf(confirm).getTitle()));
        confirm.cancel();idle();assertFalse(a.getPreferences(0).getBoolean(key,false));
        android.os.Bundle state=new android.os.Bundle();a.onSaveInstanceState(state);assertFalse(state.containsKey("launchWizard"));
        a.onResume();idle();assertFalse(confirm.isShowing());
    }
    @Test public void menuOnlyLaunchCannotBePresentedAsVerifiedRomLaunch()throws Exception{
        String pkg="example.launch.menu",cls=pkg+".LaunchGame";openWizard(pkg,cls,"Emulador sintético");selectWizardSystem("psp");
        String rule=wizardField("ruleField").getText().toString(),command="%EMULATOR_"+rule+"% %ACTION%=android.intent.action.MAIN";
        String key=verificationKey(pkg+"/"+cls,command);a.getPreferences(0).edit().putBoolean(key,true).commit();
        wizardField("cmdField").setText(command);
        java.lang.reflect.Field statusField=MainActivity.class.getDeclaredField("testLabel");statusField.setAccessible(true);TextView status=(TextView)statusField.get(a);
        assertTrue(status.getText().toString().contains("no probado"));
        android.content.Intent sent=launchCurrentTest();assertEquals(android.content.Intent.ACTION_MAIN,sent.getAction());assertNull(sent.getData());assertNull(sent.getClipData());assertEquals(0,sent.getFlags()&android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        assertTrue(status.getText().toString().contains("sin enviar ROM"));
        android.os.Bundle state=new android.os.Bundle();a.onSaveInstanceState(state);assertFalse(state.containsKey("launchWizard"));
        click("Añadir a ES-DE");AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();assertTrue(String.valueOf(org.robolectric.Shadows.shadowOf(confirm).getMessage()).contains("Comando no verificado"));
    }

    @Test public void largePasteRemainsOneContinuousDocument()throws Exception{
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("work");field.setAccessible(true);
        field.set(a,new com.retroxml.manager.Config("<ruleList/>","<systemList/>"));
        click("Editar");xml(1);EditText ed=chunk(0);
        String pasted="<systemList>\r\n<!-- "+String.join("",java.util.Collections.nCopies(16000,"😀"))+" -->\r\n</systemList>";
        ed.setText(pasted);applyChunk();assertEquals(pasted,xmlText());assertNull(find("Siguiente"));
        click("Aceptar cambios");has("Editar configuración");
        com.retroxml.manager.Config saved=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));
        assertEquals(pasted,saved.systems);assertEquals("<ruleList/>",saved.rules);
    }
    @Test public void carriageReturnOnlyXmlIsPreservedExactly()throws Exception{
        String original="<systemList>\r<!--"+String.join("",java.util.Collections.nCopies(165,"línea\r"))+"-->\r</systemList>";
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("work");field.setAccessible(true);field.set(a,new com.retroxml.manager.Config("<ruleList/>",original));
        click("Editar");xml(1);assertEquals(original,xmlText());
        click("Aceptar cambios");has("Editar configuración");
        com.retroxml.manager.Config saved=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));assertEquals(original,saved.systems);
    }
    @Test public void cancelLeavingContinuousEditorDoesNotDuplicatePastedText()throws Exception{
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("work");field.setAccessible(true);field.set(a,new com.retroxml.manager.Config("<ruleList/>","<systemList/>"));
        click("Editar");xml(1);EditText ed=chunk(0);
        String pasted="<systemList>\n<!--"+String.join("",java.util.Collections.nCopies(26000,"x"))+"-->\n</systemList>";
        ed.setText(pasted);applyChunk();
        a.onBackPressed();AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();assertEquals("Salir sin aceptar",String.valueOf(org.robolectric.Shadows.shadowOf(confirm).getTitle()));
        confirm.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();has("es_systems.xml");assertEquals(pasted,xmlText());
        click("Aceptar cambios");has("Editar configuración");
        com.retroxml.manager.Config saved=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));assertEquals(pasted,saved.systems);
    }
    @Test public void officialCompletionPreviewCancelAndConfirmPreserveCustomConfig()throws Exception{
        com.retroxml.manager.Config original=new com.retroxml.manager.Config("<ruleList><emulator name='CUSTOM'><rule type='androidpackage'><entry>com.example.custom/.Main</entry></rule></emulator><emulator/></ruleList>","<systemList><system/><system><name>psp</name><fullname>Mi PSP</fullname><command label='Propio'>%EMULATOR_CUSTOM% %ROM%</command><!-- nota --></system></systemList>");
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("work");field.setAccessible(true);field.set(a,original);
        click("Editar");click("Comparar con originales ES-DE");has("Comparar con ES-DE");assertNotNull(widget(a.getWindow().getDecorView(),ListView.class));
        click("Cancelar");assertSame(original,field.get(a));has("Editar configuración");
        click("Comparar con originales ES-DE");click("Aplicar cambios oficiales");ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Editar configuración");
        com.retroxml.manager.Config saved=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));
        assertTrue(saved.validate().ok());assertTrue(saved.validate().systems>=195);assertTrue(saved.rules.contains("com.example.custom/.Main"));assertEquals("Mi PSP",saved.systemMetadata("psp")[1]);assertTrue(saved.systems.contains("<!-- nota -->"));assertTrue(saved.commandsFor("psp").contains("Propio\n%EMULATOR_CUSTOM% %ROM%"));assertEquals(0,saved.emptySystems());
    }

    @Test public void safModeMenuConvertsChosenRetroArchCoreAndKeepsDedicatedComponent()throws Exception{
        String pkg="com.retroarch.aarch64",cls="com.retroarch.browser.retroactivity.RetroActivityFuture";
        openWizard(pkg,cls,"RetroArch 64");selectWizardSystem("snes");click("Elegir comando del catálogo");AlertDialog chooser=ShadowAlertDialog.getLatestAlertDialog();
        ListView list=chooser.getListView();if(list==null)list=widget(chooser.getWindow().getDecorView(),ListView.class);assertNotNull(list);assertTrue(list.getAdapter().getCount()>1);
        list.performItemClick(list.getAdapter().getView(0,null,list),0,0);idle();
        String rule=wizardField("ruleField").getText().toString(),command=wizardField("cmdField").getText().toString(),label=wizardField("labelField").getText().toString();
        assertTrue(command.contains("%EXTRA_ROM%=%ROM%"));assertNotEquals("RETROARCH",rule);
        click("Añadir a ES-DE");ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        java.io.File file=new java.io.File(a.getFilesDir(),"draft.zip");com.retroxml.manager.Config before=Storage.readZip(new java.io.FileInputStream(file));assertEquals(433,before.validate().retroNormal);
        click("Editar");click("Herramientas");option(2);option(0);ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Editar configuración");
        com.retroxml.manager.Config saf=Storage.readZip(new java.io.FileInputStream(file));assertEquals(433,saf.validate().retroSaf);assertEquals(0,saf.validate().retroNormal);assertEquals(before.rules,saf.rules);
        assertEquals(java.util.Collections.singletonList(pkg+"/"+cls),saf.emulatorEntries().get(rule));
        assertTrue(saf.commandsFor("snes").contains(label+"\n"+command.replace("%EXTRA_ROM%=%ROM%","%EXTRA_ROM%=%ROMSAF%")));
        click("Herramientas");option(2);option(1);ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        com.retroxml.manager.Config normal=Storage.readZip(new java.io.FileInputStream(file));assertEquals(before.systems,normal.systems);assertEquals(before.rules,normal.rules);
    }

    @Test public void directAddSystemFromHome(){
        click("Añadir sistema");has("Añadir una consola");has("Crear consola y buscar la app que abre sus juegos");editor(a.getWindow().getDecorView()).setText("Consola de prueba");has("Comando inicial (editable)");
        click("Cancelar");ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Editar configuración");
    }
    @Test public void guidedCommandRepairPersistsOnlyConfirmedProgress()throws Exception{
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("work");field.setAccessible(true);
        com.retroxml.manager.Config original=new com.retroxml.manager.Config("<ruleList/>",
            "<systemList><system><name>ags</name><command label='A'/><command label='Propio'>launch %ROM%</command><command label='B'/></system></systemList>");
        field.set(a,original);
        java.io.File file=new java.io.File(a.getFilesDir(),"draft.zip");
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)){Storage.writeZip(original,out);}
        click("Editar");click("Revisar errores y avisos");option(1);has("EDITAR COMANDO");
        java.util.List<EditText> inputs=new java.util.ArrayList<>();fields(a.getWindow().getDecorView(),inputs);
        assertEquals("B",inputs.get(0).getText().toString());
        inputs.get(1).setText("launch-b %ROM%");click("Aceptar cambios");
        AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("Guardar corrección parcial",String.valueOf(org.robolectric.Shadows.shadowOf(confirm).getTitle()));
        confirm.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();
        assertSame(original,field.get(a));assertEquals(original.systems,Storage.readZipUnchecked(new java.io.FileInputStream(file)).systems);
        click("Aceptar cambios");ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        com.retroxml.manager.Config partial=Storage.readZipUnchecked(new java.io.FileInputStream(file));
        assertEquals(1,partial.validate().errors.size());
        assertEquals(java.util.Arrays.asList("A\n","Propio\nlaunch %ROM%","B\nlaunch-b %ROM%"),partial.commandsFor("ags"));
        try{
            new Storage(a).commit(android.net.Uri.parse("content://example.invalid/tree/draft"),original,partial);
            fail("No debe escribir el borrador pendiente");
        }catch(java.io.IOException expected){assertTrue(expected.getMessage().contains("Comando vacío: ags"));}
        assertEquals(2,ShadowAlertDialog.getLatestAlertDialog().getListView().getAdapter().getCount());
        option(0);inputs.clear();fields(a.getWindow().getDecorView(),inputs);
        assertEquals("A",inputs.get(0).getText().toString());
        inputs.get(1).setText("launch-a %ROM%");click("Aceptar cambios");has("Editar configuración");
        assertEquals(java.util.Arrays.asList("A\nlaunch-a %ROM%","Propio\nlaunch %ROM%","B\nlaunch-b %ROM%"),
            Storage.readZip(new java.io.FileInputStream(file)).commandsFor("ags"));
    }
    @Test public void guidedRepairOpensComplexCommandAsXml()throws Exception{
        String xml="<systemList><system><name>ags</name>\n<command><!-- revisar --></command></system></systemList>";
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("work");field.setAccessible(true);
        field.set(a,new com.retroxml.manager.Config("<ruleList/>",xml));
        click("Editar");click("Revisar errores y avisos");option(0);has("es_systems.xml");
        has("Línea 2 · Comando vacío: ags · comando 1 (sin etiqueta)");
        assertEquals(xml,xmlText());click("Cancelar");has("Editar configuración");
    }
    @Test public void officialPreviewListsTheOnlyRemovalWithoutApplyingIt()throws Exception{
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("work");field.setAccessible(true);
        com.retroxml.manager.Config catalog=(com.retroxml.manager.Config)field.get(a);
        com.retroxml.manager.Config custom=catalog.addManualCommand("ags","Propio","launch %ROM%");
        int pos=custom.systems.indexOf("<command",custom.systems.indexOf("<name>ags</name>"));
        com.retroxml.manager.Config before=new com.retroxml.manager.Config(custom.rules,
            custom.systems.substring(0,pos)+"<command/>"+custom.systems.substring(pos));
        field.set(a,before);click("Editar");click("Comparar con originales ES-DE");has("Aplicar cambios oficiales");
        assertEquals("- ags · comando vacío sin etiqueta",xmlText());
        click("Cancelar");has("Editar configuración");assertSame(before,field.get(a));
    }
    @Test public void partialCorrectionOfSameInvalidXmlIsKept()throws Exception{
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("work");field.setAccessible(true);
        field.set(a,new com.retroxml.manager.Config("<ruleList/>","<systemList><system><name>a</name><command></command><command></command></system></systemList>"));
        click("Editar");click("Revisar errores y avisos");ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        chunk(0).setText("<systemList><system><name>a</name><command>PLACEHOLDER %ROM%</command><command></command></system></systemList>");applyChunk();click("Aceptar cambios");
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();has("Editar configuración");
        com.retroxml.manager.Config draft=Storage.readZipUnchecked(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));
        assertEquals(1,draft.validate().errors.size());assertTrue(draft.systems.contains("PLACEHOLDER %ROM%"));
    }
    @Test public void directImportMenuOpensBothFileOptions(){
        click("Abrir mis archivos XML");AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();assertEquals("Elegir los dos XML por separado",dialog.getListView().getAdapter().getItem(1).toString());option(1);
        assertEquals("1 de 2 · es_find_rules.xml",String.valueOf(org.robolectric.Shadows.shadowOf(ShadowAlertDialog.getLatestAlertDialog()).getTitle()));
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();has("Tu configuración ES-DE");
    }
    @Test public void manualNewSystemReallySavesItsCommand()throws Exception{
        click("Añadir sistema");java.util.List<EditText> input=new java.util.ArrayList<>();fields(a.getWindow().getDecorView(),input);
        assertEquals(8,input.size());input.get(0).setText("Consola Nueva");input.get(1).setText(".iso .ISO");
        input.get(6).setText("Personal");input.get(7).setText("custom-action %ROM%");
        click("Crear consola");has("Editar configuración");
        com.retroxml.manager.Config saved=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));
        assertEquals(".iso .ISO",saved.systemMetadata("consola-nueva")[3]);assertEquals(java.util.Collections.singletonList("Personal\ncustom-action %ROM%"),saved.commandsFor("consola-nueva"));
    }
    @Test public void automaticNewSystemOpensDetectorWithSelectedDestination()throws Exception{
        click("Añadir sistema");editor(a.getWindow().getDecorView()).setText("Consola auto");click("Crear consola y buscar la app que abre sus juegos");has("Emuladores instalados");
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("preferredSystem");field.setAccessible(true);assertEquals("consola-auto",field.get(a));
        com.retroxml.manager.Config saved=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));
        assertEquals(java.util.Collections.singletonList("\nPLACEHOLDER %ROM%"),saved.commandsFor("consola-auto"));
    }
    @Test public void adamSuggestionRequiresAcceptanceAndKeepsCustomAlternatives()throws Exception{
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("work");field.setAccessible(true);
        com.retroxml.manager.Config catalog=(com.retroxml.manager.Config)field.get(a);
        String label="MAME4droid Current [Diskette] (Standalone)";
        String right=catalog.commandsFor("adam").get(0).split("\n",2)[1];
        String wrong=right.replace("MAME4DROID-CURRENT%","MAME4DROID-CURRENT");
        com.retroxml.manager.Config damaged=new com.retroxml.manager.Config(catalog.rules,
            "<systemList><system><name>adam</name><command label='"+label+"'>"+wrong+
            "</command><command label='Propio'>launch %ROM%</command></system></systemList>");
        field.set(a,damaged);
        click("Editar");click("Revisar errores y avisos");idle();
        String warning="Falta el signo % después de «MAME4DROID-CURRENT», antes del espacio.";
        assertTrue(ShadowAlertDialog.getLatestAlertDialog().getListView().getAdapter().getItem(0).toString().contains(warning));
        option(0);has(warning);has("Corrección propuesta");has("Reparar");
        java.util.List<EditText> inputs=new java.util.ArrayList<>();fields(a.getWindow().getDecorView(),inputs);
        EditText command=inputs.get(1);
        assertEquals(wrong,command.getText().toString());
        assertEquals(wrong.indexOf(" %ACTION%"),command.getSelectionStart());
        assertEquals(1,command.getText().getSpans(0,wrong.length(),android.text.style.UnderlineSpan.class).length);
        View alert=find(warning),repair=find("Reparar");
        command.setText("cambio manual");idle();
        assertEquals(View.GONE,alert.getVisibility());assertFalse(repair.isShown());
        command.setText(wrong);idle();assertEquals(View.VISIBLE,alert.getVisibility());
        assertSame(damaged,field.get(a));click("Reparar");idle();
        has("Editar configuración");has("3. Guardar cambios");
        com.retroxml.manager.Config saved=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));
        assertEquals(java.util.Arrays.asList(label+"\n"+right,"Propio\nlaunch %ROM%"),saved.commandsFor("adam"));
        assertTrue(saved.validate().ok());
    }
    @Test public void selectedSystemShowsItsXmlAndOnlyItsLinkedEmulators()throws Exception{
        String rules=SelectionChecks.rule("PCSX2","org.pcsx2/.MainActivity");
        String systems=SelectionChecks.system("ps2",SelectionChecks.command("PCSX2","PCSX2"));
        com.retroxml.manager.Config config=SelectionChecks.config(rules,systems);
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("work");field.setAccessible(true);field.set(a,config);
        click("Editar");click("Ver mis consolas y sus emuladores");
        ListView list=widget(a.getWindow().getDecorView(),ListView.class);assertNotNull(list);assertEquals(1,list.getAdapter().getCount());
        list.performItemClick(list.getAdapter().getView(0,null,list),0,0);idle();
        has("1. Fragmento XML de esta consola");assertTrue(containsText(a.getWindow().getDecorView(),"<name>ps2</name>"));has("2. Emuladores asociados");has("PCSX2");has("org.pcsx2/.MainActivity");
        has("3. Opciones para abrir los juegos");has("Editar este fragmento XML");
        click("Editar este fragmento XML");AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();EditText xml=editor(dialog.getWindow().getDecorView());
        assertNotNull(xml);assertTrue(xml.getText().toString().contains("<name>ps2</name>"));
        xml.setText(xml.getText().toString().replace("<fullname>ps2</fullname>","<fullname>PlayStation 2</fullname>"));
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        has("PlayStation 2");has("3. Guardar cambios");
        com.retroxml.manager.Config saved=Storage.readZip(new java.io.FileInputStream(new java.io.File(a.getFilesDir(),"draft.zip")));
        assertEquals("PlayStation 2",saved.systemMetadata("ps2")[1]);
        assertEquals(1,saved.emulatorsForSystem("ps2").size());
    }

}
