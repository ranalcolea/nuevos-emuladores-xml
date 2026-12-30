package com.retroxml.manager;
import android.app.*;
import android.content.*;
import android.content.pm.ProviderInfo;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.shadows.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import static org.junit.Assert.*;

/** Simulated document provider with real temporary file descriptors and injected failures. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk=35)
public class SafStorageTest {
    static final String AUTH="retroxml.fixture.documents",ROOT="primary:ES-DE",CHILD="primary:ES-DE/custom_systems";
    static final Config OLD=new Config("<ruleList/>","<systemList/>");
    static final Config NEXT=new Config("<ruleList><!-- changed rules --></ruleList>","<systemList><!-- changed systems --></systemList>");
    static final String EXTERNAL="<systemList><!-- external edit --></systemList>";
    static class Doc{
        final String id,parent,name,mime;final File file;
        Doc(String i,String p,String n,String m,File f){id=i;parent=p;name=n;mime=m;file=f;}
    }
    static class Provider extends ContentProvider {
        final Map<String,Doc> docs=new LinkedHashMap<>();
        File files;int nextId=0,writes=0;boolean raceCreate=false,partialRulesFailure=false,unexpectedRulesFailure=false,externalAfterFirstWrite=false,mutateExternalOnRead=false,partialSystemsWithRulesChange=false;
        @Override public boolean onCreate(){return true;}
        void init(Context c)throws Exception{
            files=new File(c.getCacheDir(),"saf-"+UUID.randomUUID());assertTrue(files.mkdirs());
            addDir(ROOT,null,"ES-DE");addDir(CHILD,ROOT,"custom_systems");
        }
        void addDir(String id,String parent,String name){docs.put(id,new Doc(id,parent,name,DocumentsContract.Document.MIME_TYPE_DIR,null));}
        Doc addFile(String parent,String name,String text)throws IOException{
            String id=parent+"/f"+(++nextId);File file=new File(files,"f"+nextId);
            Files.write(file.toPath(),text.getBytes(StandardCharsets.UTF_8));Doc d=new Doc(id,parent,name,"text/xml",file);docs.put(id,d);return d;
        }
        Doc file(String parent,String name){for(Doc d:docs.values())if(Objects.equals(parent,d.parent)&&name.equals(d.name))return d;return null;}
        String value(String parent,String name)throws Exception{return new String(Files.readAllBytes(file(parent,name).file.toPath()),StandardCharsets.UTF_8);}
        void replace(String parent,String name,String s)throws IOException{Files.write(file(parent,name).file.toPath(),s.getBytes(StandardCharsets.UTF_8));}
        void seed()throws IOException{addFile(CHILD,Config.RULES,OLD.rules);addFile(CHILD,Config.SYSTEMS,OLD.systems);}
        String id(Uri uri){return DocumentsContract.getDocumentId(uri);}
        @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort){
            String[] cols=projection==null?new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE}:projection;
            MatrixCursor cur=new MatrixCursor(cols);String id=id(uri);boolean children=uri.getPathSegments().contains("children");
            for(Doc d:docs.values())if(children?Objects.equals(d.parent,id):d.id.equals(id)){
                Object[] values=new Object[cols.length];for(int i=0;i<cols.length;i++){
                    if(DocumentsContract.Document.COLUMN_DOCUMENT_ID.equals(cols[i]))values[i]=d.id;
                    else if(DocumentsContract.Document.COLUMN_DISPLAY_NAME.equals(cols[i]))values[i]=d.name;
                    else if(DocumentsContract.Document.COLUMN_MIME_TYPE.equals(cols[i]))values[i]=d.mime;
                }
                cur.addRow(values);
            }
            return cur;
        }
        @Override public Bundle call(String method,String arg,Bundle extras){
            try{
                Uri uri=extras.getParcelable("uri");String doc=id(uri);Bundle out=new Bundle();
                if(method.equals("android:createDocument")){
                    String name=extras.getString(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                    if(raceCreate&&name.equals(Config.RULES)){raceCreate=false;addFile(doc,name,"<ruleList><!-- competing file --></ruleList>");name="es_find_rules (1).xml";}
                    Doc result=addFile(doc,name,"");out.putParcelable("uri",DocumentsContract.buildDocumentUriUsingTree(uri,result.id));return out;
                }
                if(method.equals("android:deleteDocument")){Doc d=docs.remove(doc);if(d!=null&&d.file!=null)d.file.delete();return out;}
                return out;
            }catch(Exception e){throw new IllegalStateException(e);}
        }
        @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
            Doc d=docs.get(id(uri));if(d==null||d.file==null)throw new FileNotFoundException();
            try{
                if(mode.contains("w")){
                    writes++;
                    if(d.name.equals(Config.RULES)&&partialRulesFailure){
                        partialRulesFailure=false;Files.write(d.file.toPath(),"<ruleList".getBytes(StandardCharsets.UTF_8));replace(CHILD,Config.SYSTEMS,EXTERNAL);throw new FileNotFoundException("partial simulated write");
                    }
                    if(d.name.equals(Config.RULES)&&unexpectedRulesFailure){
                        unexpectedRulesFailure=false;Files.write(d.file.toPath(),"<ruleList><!-- unexpected external --></ruleList>".getBytes(StandardCharsets.UTF_8));throw new FileNotFoundException("external simulated write");
                    }
                    if(d.name.equals(Config.RULES)&&externalAfterFirstWrite){externalAfterFirstWrite=false;mutateExternalOnRead=true;}
                    if(d.name.equals(Config.SYSTEMS)&&partialSystemsWithRulesChange){partialSystemsWithRulesChange=false;replace(CHILD,Config.RULES,"<ruleList><!-- external rules --></ruleList>");Files.write(d.file.toPath(),"<systemList".getBytes(StandardCharsets.UTF_8));throw new FileNotFoundException("partial systems write");}
                }else if(d.name.equals(Config.RULES)&&mutateExternalOnRead){
                    mutateExternalOnRead=false;replace(CHILD,Config.SYSTEMS,EXTERNAL);
                }
                return ParcelFileDescriptor.open(d.file,ParcelFileDescriptor.parseMode(mode));
            }catch(IOException e){FileNotFoundException f=new FileNotFoundException(e.getMessage());f.initCause(e);throw f;}
        }
        @Override public String getType(Uri uri){Doc d=docs.get(id(uri));return d==null?null:d.mime;}
        @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
        @Override public int update(Uri u,ContentValues v,String sel,String[] a){throw new UnsupportedOperationException();}
        @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    }
    Context ctx;Provider provider;Storage storage;Uri root,child;
    @Before public void setup()throws Exception{
        ctx=RuntimeEnvironment.getApplication();provider=new Provider();ProviderInfo p=new ProviderInfo();p.authority=AUTH;p.exported=true;p.grantUriPermissions=true;provider.attachInfo(ctx,p);
        ShadowContentResolver.registerProviderInternal(AUTH,provider);provider.init(ctx);storage=new Storage(ctx);
        root=DocumentsContract.buildTreeDocumentUri(AUTH,ROOT);child=DocumentsContract.buildDocumentUriUsingTree(root,CHILD);
    }
    @Test public void parentCannotBeInitializedButChildCan()throws Exception{
        Storage.FolderInfo info=storage.inspectFolder(root);assertEquals(CHILD,Storage.folderId(info.customSystems));assertFalse(info.mayInitialize());
        try{storage.initialize(root,OLD);fail();}catch(IOException expected){}
        assertEquals(0,storage.present(root));assertEquals(0,storage.present(child));
        assertTrue(storage.same(OLD,storage.initialize(child,OLD)));assertEquals(2,storage.present(child));assertEquals(0,storage.present(root));
    }
    @Test public void creationWithCompetingFileNeverOverwritesIt()throws Exception{
        provider.raceCreate=true;try{storage.initialize(child,OLD);fail();}catch(IOException expected){}
        assertEquals("<ruleList><!-- competing file --></ruleList>",provider.value(CHILD,Config.RULES));assertNull(provider.file(CHILD,Config.SYSTEMS));assertNull(provider.file(CHILD,"es_find_rules (1).xml"));
    }
    @Test public void verifiedCommitAndExactBackup()throws Exception{
        provider.seed();File backup=storage.commit(child,OLD,NEXT);assertTrue(storage.same(OLD,Storage.readZipUnchecked(new FileInputStream(backup))));assertTrue(storage.same(NEXT,storage.load(child)));assertFalse(storage.pending());
    }
    private Uri selectedDocument(String name){return DocumentsContract.buildDocumentUri(AUTH,provider.file(CHILD,name).id);}
    @Test public void sameSelectedDocumentCannotRepresentBothOriginalXmlFiles()throws Exception{
        provider.seed();Uri rules=selectedDocument(Config.RULES);
        Uri treeAlias=DocumentsContract.buildDocumentUriUsingTree(root,provider.file(CHILD,Config.RULES).id);
        try{storage.loadDocuments(rules,treeAlias);fail();}catch(IOException expected){
            assertTrue(expected.getMessage().contains("distintos"));
        }
        try{storage.commitDocuments(rules,treeAlias,OLD,NEXT);fail();}catch(IOException expected){}
        assertEquals(0,provider.writes);assertFalse(storage.pending());
    }
    @Test public void selectedOriginalDocumentsCanBeSavedDirectlyWithVerifiedBackup()throws Exception{
        provider.seed();Uri rules=selectedDocument(Config.RULES),systems=selectedDocument(Config.SYSTEMS);
        File backup=storage.commitDocuments(rules,systems,OLD,NEXT);
        assertTrue(storage.same(OLD,Storage.readZipUnchecked(new FileInputStream(backup))));
        assertTrue(storage.same(NEXT,storage.loadDocuments(rules,systems)));
        assertEquals(2,provider.writes);assertFalse(storage.pending());
    }
    @Test public void selectedOriginalConflictDoesNotWriteEitherFile()throws Exception{
        provider.seed();Uri rules=selectedDocument(Config.RULES),systems=selectedDocument(Config.SYSTEMS);
        provider.replace(CHILD,Config.SYSTEMS,EXTERNAL);
        try{storage.commitDocuments(rules,systems,OLD,NEXT);fail();}catch(IOException expected){
            assertTrue(expected.getMessage().contains("cambiado"));
        }
        assertEquals(0,provider.writes);assertEquals(OLD.rules,provider.value(CHILD,Config.RULES));
        assertEquals(EXTERNAL,provider.value(CHILD,Config.SYSTEMS));assertFalse(storage.pending());
    }
    @Test public void selectedOriginalPartialWriteRollsBackOnlyTheAttemptedFile()throws Exception{
        provider.seed();Uri rules=selectedDocument(Config.RULES),systems=selectedDocument(Config.SYSTEMS);
        provider.partialRulesFailure=true;
        try{storage.commitDocuments(rules,systems,OLD,NEXT);fail();}catch(IOException expected){}
        assertEquals(OLD.rules,provider.value(CHILD,Config.RULES));
        assertEquals(EXTERNAL,provider.value(CHILD,Config.SYSTEMS));
        assertFalse(storage.pending());
    }
    @Test public void selectedOriginalsJournalCanRecoverAfterInterruptedWrite()throws Exception{
        provider.seed();Uri rules=selectedDocument(Config.RULES),systems=selectedDocument(Config.SYSTEMS);
        File backup=storage.snapshot(OLD);try(FileOutputStream out=new FileOutputStream(new File(storage.state,"pending-next.zip"))){Storage.writeZip(NEXT,out);}
        org.json.JSONObject j=new org.json.JSONObject();j.put("version",3);j.put("direct",true);j.put("backup",backup.getName());j.put("rules",rules.toString());j.put("systems",systems.toString());j.put("touched",1);
        storage.textFile(new File(storage.state,"pending.txt"),j.toString());
        provider.replace(CHILD,Config.RULES,NEXT.rules);
        assertTrue(storage.pendingIsDirect());assertEquals(rules,storage.recover());
        assertTrue(storage.same(OLD,storage.loadDocuments(rules,systems)));assertFalse(storage.pending());
    }
    @Test public void conflictBeforeCommitDoesNotWriteAnything()throws Exception{
        provider.seed();provider.replace(CHILD,Config.SYSTEMS,EXTERNAL);
        try{storage.commit(child,OLD,NEXT);fail();}catch(IOException expected){}
        assertEquals(0,provider.writes);assertEquals(EXTERNAL,provider.value(CHILD,Config.SYSTEMS));assertFalse(storage.pending());
    }
    @Test public void partialWriteRestoresOnlyAttemptedFile()throws Exception{
        provider.seed();provider.partialRulesFailure=true;try{storage.commit(child,OLD,NEXT);fail();}catch(IOException expected){}
        assertEquals(OLD.rules,provider.value(CHILD,Config.RULES));assertEquals(EXTERNAL,provider.value(CHILD,Config.SYSTEMS));assertFalse(storage.pending());
    }
    @Test public void externalEditBetweenWritesIsPreserved()throws Exception{
        provider.seed();provider.externalAfterFirstWrite=true;try{storage.commit(child,OLD,NEXT);fail();}catch(IOException expected){}
        assertEquals(OLD.rules,provider.value(CHILD,Config.RULES));assertEquals(EXTERNAL,provider.value(CHILD,Config.SYSTEMS));assertFalse(storage.pending());
    }
    @Test public void unexpectedTouchedContentNotOverwrittenByRecovery()throws Exception{
        provider.seed();provider.unexpectedRulesFailure=true;try{storage.commit(child,OLD,NEXT);fail();}catch(IOException expected){}
        String value=provider.value(CHILD,Config.RULES);assertTrue(value.contains("unexpected external"));assertTrue(storage.pending());
        try{storage.recover();fail();}catch(IOException expected){}
        assertEquals(value,provider.value(CHILD,Config.RULES));assertTrue(storage.pending());assertTrue(storage.list().length>0);
        provider.replace(CHILD,Config.RULES,"<ruleList");assertEquals(child,storage.recover());assertTrue(storage.same(OLD,storage.load(child)));assertFalse(storage.pending());
    }
    @Test public void rollbackRestoresSafeSecondFileEvenIfFirstHasExternalConflict()throws Exception{
        provider.seed();provider.partialSystemsWithRulesChange=true;
        try{storage.commit(child,OLD,NEXT);fail();}catch(IOException expected){}
        assertEquals("<ruleList><!-- external rules --></ruleList>",provider.value(CHILD,Config.RULES));assertEquals(OLD.systems,provider.value(CHILD,Config.SYSTEMS));assertTrue(storage.pending());
    }
    @Test public void alreadyCompletedWriteOnlyClearsJournal()throws Exception{
        provider.seed();File old=storage.snapshot(OLD);try(FileOutputStream s=new FileOutputStream(new File(storage.state,"pending-next.zip"))){Storage.writeZip(NEXT,s);}
        org.json.JSONObject j=new org.json.JSONObject();j.put("version",2);j.put("tree",child.toString());j.put("backup",old.getName());j.put("rules",DocumentsContract.buildDocumentUriUsingTree(child,provider.file(CHILD,Config.RULES).id).toString());j.put("systems",DocumentsContract.buildDocumentUriUsingTree(child,provider.file(CHILD,Config.SYSTEMS).id).toString());j.put("touched",3);
        storage.textFile(new File(storage.state,"pending.txt"),j.toString());provider.replace(CHILD,Config.RULES,NEXT.rules);provider.replace(CHILD,Config.SYSTEMS,NEXT.systems);
        assertEquals(child,storage.recover());assertTrue(storage.same(NEXT,storage.load(child)));assertFalse(storage.pending());assertEquals(0,provider.writes);
    }
    @Test public void legacyRecoveryPreservesCurrentCopy()throws Exception{
        provider.seed();File old=storage.snapshot(OLD);storage.textFile(new File(storage.state,"pending.txt"),child+"\n"+old.getName());
        provider.replace(CHILD,Config.RULES,NEXT.rules);assertEquals(child,storage.recover());assertTrue(storage.same(OLD,storage.load(child)));assertEquals(2,storage.list().length);
    }
    private void idle(){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private AlertDialog waitDialog(String title)throws Exception{
        long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<end){idle();AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();if(d!=null&&title.equals(String.valueOf(org.robolectric.Shadows.shadowOf(d).getTitle())))return d;Thread.sleep(30);}
        throw new AssertionError("No apareció diálogo "+title);
    }
    @Test public void parentSelectionOffersChildBeforeWriting()throws Exception{
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("loadFolder",Uri.class);method.setAccessible(true);method.invoke(a,root);
        AlertDialog first=waitDialog("Abre custom_systems");assertEquals(0,storage.present(root));assertEquals(0,storage.present(child));
        first.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();AlertDialog second=waitDialog("Crear configuración");
        assertTrue(String.valueOf(org.robolectric.Shadows.shadowOf(second).getMessage()).contains("ES-DE/custom_systems"));
        assertEquals(0,storage.present(root));assertEquals(0,storage.present(child));
        second.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<end){idle();if(a.getPreferences(0).getString("folder","").equals(child.toString()))break;Thread.sleep(30);}
        assertEquals(child.toString(),a.getPreferences(0).getString("folder",""));assertEquals(0,storage.present(root));assertEquals(2,storage.present(child));assertFalse(a.getPreferences(0).getString("baseHash","").isEmpty());
        try(FileOutputStream file=new FileOutputStream(new File(a.getFilesDir(),"base.zip"))){Storage.writeZip(NEXT,file);}
        a.finish();idle();MainActivity reopened=Robolectric.buildActivity(MainActivity.class).setup().get();
        java.lang.reflect.Field base=MainActivity.class.getDeclaredField("base");base.setAccessible(true);assertNull("Base local no coincide con la carpeta vinculada",base.get(reopened));
        int writes=provider.writes;java.lang.reflect.Method save=MainActivity.class.getDeclaredMethod("saveToFolder");save.setAccessible(true);save.invoke(reopened);idle();assertEquals(writes,provider.writes);
    }
    @Test public void healthyZipCanReplaceDamagedLinkedDraftWithoutWritingExternalFiles()throws Exception{
        Config damaged=new Config("<ruleList>","<systemList>");
        provider.addFile(CHILD,Config.RULES,damaged.rules);provider.addFile(CHILD,Config.SYSTEMS,damaged.systems);
        Doc zip=provider.addFile(ROOT,"healthy.zip","");
        try(FileOutputStream file=new FileOutputStream(zip.file)){Storage.writeZip(NEXT,file);}
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("loadFolder",Uri.class);method.setAccessible(true);method.invoke(a,child);
        waitDialog("Vincular carpeta").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        waitDialog("Reparación guiada · elige un error").getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();
        File draft=new File(a.getFilesDir(),"draft.zip");
        assertTrue(storage.same(damaged,Storage.readZipUnchecked(new FileInputStream(draft))));
        int backups=storage.list().length;
        Uri zipUri=DocumentsContract.buildDocumentUriUsingTree(root,zip.id);
        a.onActivityResult(11,Activity.RESULT_OK,new Intent().setData(zipUri));
        AlertDialog choices=waitDialog("Configuración descargada / importada");
        assertTrue(String.valueOf(org.robolectric.Shadows.shadowOf(choices).getMessage()).contains("borrador"));
        choices.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();
        assertTrue(storage.same(damaged,Storage.readZipUnchecked(new FileInputStream(draft))));
        assertEquals(backups,storage.list().length);
        a.onActivityResult(11,Activity.RESULT_OK,new Intent().setData(zipUri));choices=waitDialog("Configuración descargada / importada");
        assertEquals("Abrir copia entera",choices.getButton(DialogInterface.BUTTON_POSITIVE).getText().toString());
        assertFalse(choices.getButton(DialogInterface.BUTTON_NEUTRAL).getVisibility()==android.view.View.VISIBLE);
        choices.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        waitDialog("Reemplazar borrador").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        assertTrue(storage.same(NEXT,Storage.readZip(new FileInputStream(draft))));
        assertTrue(storage.same(damaged,storage.load(child)));
        assertEquals(0,provider.writes);assertEquals(backups+1,storage.list().length);
        boolean found=false;for(File copy:storage.list())if(storage.same(damaged,Storage.readZipUnchecked(new FileInputStream(copy))))found=true;
        assertTrue("Conservar copia exacta del borrador anterior",found);
        a.finish();idle();MainActivity reopened=Robolectric.buildActivity(MainActivity.class).setup().get();
        java.lang.reflect.Field work=MainActivity.class.getDeclaredField("work");work.setAccessible(true);assertTrue(storage.same(NEXT,(Config)work.get(reopened)));
    }

    @Test public void validZipMergeRemainsAvailableAndDoesNotChangeLinkedFiles()throws Exception{
        provider.seed();
        Config added=new Config("<ruleList><emulator name=\"RX_FIXTURE\"><rule type=\"androidpackage\"><entry>com.example.emu/.Play</entry></rule></emulator></ruleList>","<systemList/>");
        assertTrue(added.validate().detail(),added.validate().ok());
        Doc zip=provider.addFile(ROOT,"merge.zip","");
        try(FileOutputStream file=new FileOutputStream(zip.file)){Storage.writeZip(added,file);}
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("loadFolder",Uri.class);method.setAccessible(true);method.invoke(a,child);
        waitDialog("Vincular carpeta").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        Uri zipUri=DocumentsContract.buildDocumentUriUsingTree(root,zip.id);
        a.onActivityResult(11,Activity.RESULT_OK,new Intent().setData(zipUri));
        AlertDialog choices=waitDialog("Configuración descargada / importada");
        assertEquals("Conservar y añadir",choices.getButton(DialogInterface.BUTTON_POSITIVE).getText().toString());
        assertEquals("Abrir copia entera",choices.getButton(DialogInterface.BUTTON_NEUTRAL).getText().toString());
        choices.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        Config draft=Storage.readZip(new FileInputStream(new File(a.getFilesDir(),"draft.zip")));
        assertEquals(Collections.singletonList("com.example.emu/.Play"),draft.emulatorEntries().get("RX_FIXTURE"));
        assertTrue(storage.same(OLD,storage.load(child)));
        assertEquals(0,provider.writes);
    }

    private android.view.View named(android.view.View v,String label){
        if(v instanceof android.widget.TextView&&label.equals(((android.widget.TextView)v).getText().toString()))return v;
        if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++){android.view.View match=named(g.getChildAt(i),label);if(match!=null)return match;}}
        return null;
    }
    private void beginExport(MainActivity a,File backup)throws Exception{
        android.view.View page=named(a.getWindow().getDecorView(),"Copias");assertNotNull(page);page.performClick();idle();
        String date=Storage.backupLabels(storage.list()).get(backup.getName());
        android.view.View row=named(a.getWindow().getDecorView(),date);assertNotNull(row);row.performClick();idle();
        AlertDialog choices=waitDialog("Copia de seguridad");
        choices.getListView().performItemClick(choices.getListView().getAdapter().getView(1,null,choices.getListView()),1,1);idle();
        org.robolectric.shadows.ShadowActivity.IntentForResult next=org.robolectric.Shadows.shadowOf(a).getNextStartedActivityForResult();
        assertNotNull(next);assertEquals(12,next.requestCode);assertEquals(Intent.ACTION_CREATE_DOCUMENT,next.intent.getAction());
        assertEquals("RetroXML-"+backup.getName(),next.intent.getStringExtra(Intent.EXTRA_TITLE));
    }
    private MainActivity recreateWhilePickerOpen(org.robolectric.android.controller.ActivityController<MainActivity> controller){
        Bundle state=new Bundle();controller.pause().saveInstanceState(state).stop().destroy();idle();
        return Robolectric.buildActivity(MainActivity.class).create(state).start().restoreInstanceState(state).resume().visible().get();
    }
    @Test public void exportExactSelectedBackupAfterActivityRecreation()throws Exception{
        File selected=storage.snapshot(OLD);selected.setLastModified(1000000000L);
        File other=storage.snapshot(NEXT);other.setLastModified(2000000000L);
        Doc target=provider.addFile(ROOT,"exported.zip","");Uri dst=DocumentsContract.buildDocumentUriUsingTree(root,target.id);
        org.robolectric.android.controller.ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        beginExport(controller.get(),selected);MainActivity reopened=recreateWhilePickerOpen(controller);
        reopened.onActivityResult(12,Activity.RESULT_OK,new Intent().setData(dst));
        long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<end){idle();if(Arrays.equals(Files.readAllBytes(selected.toPath()),Files.readAllBytes(target.file.toPath())))break;Thread.sleep(25);}
        assertArrayEquals("Debe exportar exactamente la copia elegida, no la más reciente",Files.readAllBytes(selected.toPath()),Files.readAllBytes(target.file.toPath()));
        assertTrue(storage.same(OLD,Storage.readZip(new FileInputStream(target.file))));
        assertTrue(storage.same(NEXT,Storage.readZip(new FileInputStream(other))));
    }

    @Test public void cancelExportThenSelectAnotherCopyDoesNotReuseFirst()throws Exception{
        File first=storage.snapshot(OLD);first.setLastModified(1000000000L);
        File second=storage.snapshot(NEXT);second.setLastModified(2000000000L);
        Doc target=provider.addFile(ROOT,"second.zip","");Uri dst=DocumentsContract.buildDocumentUriUsingTree(root,target.id);
        org.robolectric.android.controller.ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        beginExport(controller.get(),first);MainActivity reopened=recreateWhilePickerOpen(controller);
        reopened.onActivityResult(12,Activity.RESULT_CANCELED,null);idle();assertEquals(0,provider.writes);
        Bundle afterCancel=new Bundle();reopened.onSaveInstanceState(afterCancel);assertFalse(afterCancel.containsKey("exportName"));
        beginExport(reopened,second);reopened.onActivityResult(12,Activity.RESULT_OK,new Intent().setData(dst));
        long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<end){idle();if(Arrays.equals(Files.readAllBytes(second.toPath()),Files.readAllBytes(target.file.toPath())))break;Thread.sleep(25);}
        assertArrayEquals(Files.readAllBytes(second.toPath()),Files.readAllBytes(target.file.toPath()));
        assertEquals(1,provider.writes);assertTrue(storage.same(OLD,Storage.readZip(new FileInputStream(first))));
    }
    @Test public void changedOrMissingBackupCannotOverwriteSelectedDestination()throws Exception{
        File selected=storage.snapshot(OLD);selected.setLastModified(1000000000L);
        File other=storage.snapshot(NEXT);other.setLastModified(2000000000L);
        Doc target=provider.addFile(ROOT,"existing.zip","existing bytes");Uri dst=DocumentsContract.buildDocumentUriUsingTree(root,target.id);
        org.robolectric.android.controller.ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
        beginExport(controller.get(),selected);MainActivity reopened=recreateWhilePickerOpen(controller);
        Files.write(selected.toPath(),Files.readAllBytes(other.toPath()));
        reopened.onActivityResult(12,Activity.RESULT_OK,new Intent().setData(dst));
        AlertDialog error=waitDialog("No se pudo completar");
        assertTrue(String.valueOf(org.robolectric.Shadows.shadowOf(error).getMessage()).contains("ha cambiado"));
        assertEquals(0,provider.writes);assertEquals("existing bytes",new String(Files.readAllBytes(target.file.toPath()),StandardCharsets.UTF_8));
        error.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        beginExport(reopened,other);assertTrue(other.delete());reopened.onActivityResult(12,Activity.RESULT_OK,new Intent().setData(dst));
        error=waitDialog("No se pudo completar");assertTrue(String.valueOf(org.robolectric.Shadows.shadowOf(error).getMessage()).contains("no está disponible"));
        assertEquals(0,provider.writes);assertEquals("existing bytes",new String(Files.readAllBytes(target.file.toPath()),StandardCharsets.UTF_8));
    }
    @Test public void backupExportDoesNotAcceptArbitraryFilePath()throws Exception{
        File selected=storage.snapshot(OLD);
        assertArrayEquals(Files.readAllBytes(selected.toPath()),storage.exportBytes(selected.getName()));
        for(String bad:Arrays.asList("../"+selected.getName(),selected.getAbsolutePath(),"unknown.zip")){
            try{storage.exportBytes(bad);fail("No puede leer un nombre de copia ajeno: "+bad);}catch(IOException expected){}
        }
    }

    private void clickLabel(MainActivity a,String label){
        android.view.View v=named(a.getWindow().getDecorView(),label);assertNotNull(label,v);v.performClick();idle();
    }
    private void beginRestore(MainActivity a,File backup)throws Exception{
        clickLabel(a,"Copias");
        String date=Storage.backupLabels(storage.list()).get(backup.getName());
        clickLabel(a,date);AlertDialog choices=waitDialog("Copia de seguridad");
        choices.getListView().performItemClick(choices.getListView().getAdapter().getView(0,null,choices.getListView()),0,0);idle();
    }
    private android.widget.EditText findEditor(android.view.View v){
        if(v instanceof android.widget.EditText)return (android.widget.EditText)v;
        if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++){android.widget.EditText ed=findEditor(g.getChildAt(i));if(ed!=null)return ed;}}
        return null;
    }
    private android.widget.ListView findList(android.view.View v){
        if(v instanceof android.widget.ListView)return (android.widget.ListView)v;
        if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++){android.widget.ListView list=findList(g.getChildAt(i));if(list!=null)return list;}}
        return null;
    }
    private void repairXml(MainActivity a,int index,String xml)throws Exception{
        clickLabel(a,"Editar archivos XML");AlertDialog pick=waitDialog("Editar archivo");
        pick.getListView().performItemClick(pick.getListView().getAdapter().getView(index,null,pick.getListView()),index,index);idle();
        android.widget.ListView list=findList(a.getWindow().getDecorView());assertNotNull(list);assertEquals(1,list.getAdapter().getCount());
        list.performItemClick(list.getAdapter().getView(0,null,list),0,0);idle();
        AlertDialog edit=waitDialog("Editar texto XML");android.widget.EditText ed=findEditor(edit.getWindow().getDecorView());assertNotNull(ed);ed.setText(xml);
        edit.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();clickLabel(a,"Aceptar cambios");
    }
    @Test public void damagedLocalBackupCanReopenForRepairWithoutChangingLinkedFiles()throws Exception{
        provider.seed();MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("loadFolder",Uri.class);method.setAccessible(true);method.invoke(a,child);
        waitDialog("Vincular carpeta").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        File draft=new File(a.getFilesDir(),"draft.zip");assertTrue(storage.same(OLD,Storage.readZip(new FileInputStream(draft))));
        Config damaged=new Config("<ruleList>","<systemList>");File backup=storage.snapshot(damaged);backup.setLastModified(1000000000L);
        int copies=storage.list().length;beginRestore(a,backup);
        // Versions before the fix confirmed first and then rejected the damaged XML.
        AlertDialog maybe=ShadowAlertDialog.getLatestAlertDialog();
        if(maybe!=null&&"Restaurar copia".equals(String.valueOf(org.robolectric.Shadows.shadowOf(maybe).getTitle()))){maybe.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();}
        AlertDialog warning=waitDialog("Abrir copia para reparar");
        assertTrue(String.valueOf(org.robolectric.Shadows.shadowOf(warning).getMessage()).contains("es_find_rules.xml"));
        warning.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();
        assertTrue(storage.same(OLD,Storage.readZip(new FileInputStream(draft))));assertEquals(copies,storage.list().length);assertEquals(0,provider.writes);
        beginRestore(a,backup);warning=waitDialog("Abrir copia para reparar");warning.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        assertTrue(storage.same(damaged,Storage.readZipUnchecked(new FileInputStream(draft))));assertEquals(copies+1,storage.list().length);assertTrue(storage.same(OLD,storage.load(child)));
        boolean found=false;for(File copy:storage.list())if(storage.same(OLD,Storage.readZipUnchecked(new FileInputStream(copy))))found=true;
        assertTrue("Conservar copia del borrador anterior",found);
        clickLabel(a,"Inicio");clickLabel(a,"3. Guardar cambios");AlertDialog blocked=waitDialog("Reparación guiada · elige un error");blocked.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();assertEquals(0,provider.writes);
        clickLabel(a,"Editar");repairXml(a,0,"<ruleList><!-- repaired rules --></ruleList>");waitDialog("Guardar corrección parcial").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        Config partial=Storage.readZipUnchecked(new FileInputStream(draft));assertTrue(partial.validateDocument(true).ok());assertFalse(partial.validate().ok());
        repairXml(a,1,"<systemList><!-- repaired --></systemList>");assertTrue(Storage.readZip(new FileInputStream(draft)).validate().ok());assertEquals(0,provider.writes);assertTrue(storage.same(OLD,storage.load(child)));
        Config repaired=Storage.readZip(new FileInputStream(draft));a.finish();idle();a=Robolectric.buildActivity(MainActivity.class).setup().get();
        assertTrue(storage.same(repaired,Storage.readZip(new FileInputStream(draft))));
        clickLabel(a,"3. Guardar cambios");waitDialog("Guardar los dos XML").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();waitDialog("Configuración guardada");
        assertTrue(storage.same(repaired,storage.load(child)));assertEquals(2,provider.writes);assertTrue(storage.same(damaged,Storage.readZipUnchecked(new FileInputStream(backup))));
    }

    @Test public void validLocalBackupStillRestoresOnlyAfterConfirmation()throws Exception{
        provider.seed();MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("loadFolder",Uri.class);method.setAccessible(true);method.invoke(a,child);
        waitDialog("Vincular carpeta").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        File draft=new File(a.getFilesDir(),"draft.zip"),copy=storage.snapshot(NEXT);copy.setLastModified(1000000000L);
        int count=storage.list().length;beginRestore(a,copy);AlertDialog restore=waitDialog("Restaurar copia");
        restore.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();assertTrue(storage.same(OLD,Storage.readZip(new FileInputStream(draft))));assertEquals(count,storage.list().length);
        beginRestore(a,copy);restore=waitDialog("Restaurar copia");restore.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        assertTrue(storage.same(NEXT,Storage.readZip(new FileInputStream(draft))));assertTrue(storage.same(OLD,storage.load(child)));assertEquals(0,provider.writes);assertEquals(count+1,storage.list().length);
    }
    @Test public void incompleteBackupAndInvalidExternalImportRemainRejected()throws Exception{
        provider.seed();MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("loadFolder",Uri.class);method.setAccessible(true);method.invoke(a,child);
        waitDialog("Vincular carpeta").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        File draft=new File(a.getFilesDir(),"draft.zip");File incomplete=new File(storage.backups,"incomplete.zip");
        try(java.util.zip.ZipOutputStream z=new java.util.zip.ZipOutputStream(new FileOutputStream(incomplete))){
            z.putNextEntry(new java.util.zip.ZipEntry(Config.RULES));z.write(OLD.rules.getBytes(StandardCharsets.UTF_8));z.closeEntry();
        }
        incomplete.setLastModified(1000000000L);int count=storage.list().length;beginRestore(a,incomplete);
        AlertDialog error=waitDialog("No se pudo completar");assertTrue(String.valueOf(org.robolectric.Shadows.shadowOf(error).getMessage()).contains("dos XML"));error.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        assertTrue(storage.same(OLD,Storage.readZip(new FileInputStream(draft))));assertEquals(count,storage.list().length);
        Doc invalid=provider.addFile(ROOT,"invalid-import.zip","");
        try(FileOutputStream file=new FileOutputStream(invalid.file)){Storage.writeZip(new Config("<ruleList>","<systemList>"),file);}
        a.onActivityResult(11,Activity.RESULT_OK,new Intent().setData(DocumentsContract.buildDocumentUriUsingTree(root,invalid.id)));idle();
        AlertDialog second=waitDialog("Abrir para reparar");
        assertTrue(String.valueOf(org.robolectric.Shadows.shadowOf(second).getMessage()).contains("es_find_rules.xml"));
        second.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();
        assertTrue(storage.same(OLD,Storage.readZip(new FileInputStream(draft))));assertEquals(count,storage.list().length);assertEquals(0,provider.writes);
        a.onActivityResult(11,Activity.RESULT_OK,new Intent().setData(DocumentsContract.buildDocumentUriUsingTree(root,invalid.id)));
        waitDialog("Abrir para reparar").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        waitDialog("Reparación guiada · elige un error").getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();
        Config damaged=Storage.readZipUnchecked(new FileInputStream(draft));assertFalse(damaged.validate().ok());
        assertEquals(0,provider.writes);assertTrue(storage.same(OLD,storage.load(child)));

    }

    private void backupButtons(android.view.View v,String date,List<String> labels){
        if(v instanceof android.widget.Button){String value=((android.widget.Button)v).getText().toString();if(value.startsWith(date))labels.add(value);}
        if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++)backupButtons(g.getChildAt(i),date,labels);}
    }
    @Test public void twoBackupsCreatedInSameSecondHaveDistinctVisibleRows()throws Exception{
        File first=storage.snapshot(OLD),second=storage.snapshot(NEXT);
        long stamp=1000000000L;assertTrue(first.setLastModified(stamp));assertTrue(second.setLastModified(stamp));
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();clickLabel(a,"Copias");
        String date=new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm:ss",Locale.getDefault()).format(new Date(stamp));
        List<String> rows=new ArrayList<>();backupButtons(a.getWindow().getDecorView(),date,rows);
        assertEquals(2,rows.size());assertEquals("Dos configuraciones diferentes no pueden tener botones idénticos",2,new HashSet<>(rows).size());
    }

    @Test public void sameSecondRowsExportAndRestoreTheChosenSnapshots()throws Exception{
        File first=storage.snapshot(OLD),second=storage.snapshot(NEXT);
        long stamp=1000000000L;assertTrue(first.setLastModified(stamp));assertTrue(second.setLastModified(stamp));
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        Doc target=provider.addFile(ROOT,"selected.zip","");Uri dst=DocumentsContract.buildDocumentUriUsingTree(root,target.id);
        beginExport(a,second);a.onActivityResult(12,Activity.RESULT_CANCELED,null);idle();assertEquals(0,provider.writes);
        beginExport(a,first);a.onActivityResult(12,Activity.RESULT_OK,new Intent().setData(dst));idle();
        long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<end){idle();if(Arrays.equals(Files.readAllBytes(first.toPath()),Files.readAllBytes(target.file.toPath())))break;Thread.sleep(25);}
        assertArrayEquals(Files.readAllBytes(first.toPath()),Files.readAllBytes(target.file.toPath()));assertEquals(1,provider.writes);
        beginRestore(a,second);AlertDialog restore=waitDialog("Restaurar copia");
        assertTrue(String.valueOf(org.robolectric.Shadows.shadowOf(restore).getMessage()).contains(second.getName()));
        restore.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        assertTrue(storage.same(NEXT,Storage.readZip(new FileInputStream(new File(a.getFilesDir(),"draft.zip")))));
        assertTrue(storage.same(OLD,Storage.readZip(new FileInputStream(first))));assertTrue(storage.same(NEXT,Storage.readZip(new FileInputStream(second))));
    }
    @Test public void identicalShortReferencesStillHaveStableUniqueLabels()throws Exception{
        File first=new File(storage.backups,"1000000000-aabbcc.zip"),second=new File(storage.backups,"1000000001-aabbcc.zip");
        try(FileOutputStream file=new FileOutputStream(first)){Storage.writeZip(OLD,file);}
        try(FileOutputStream file=new FileOutputStream(second)){Storage.writeZip(NEXT,file);}
        assertTrue(first.setLastModified(1000000000L));assertTrue(second.setLastModified(1000000000L));
        assertTrue(new File(storage.backups,"not-a-backup.zip").mkdir());
        File[] sorted=storage.list();assertArrayEquals(new File[]{second,first},sorted);
        Map<String,String> labels=Storage.backupLabels(sorted);assertEquals(2,new HashSet<>(labels.values()).size());assertEquals(labels,Storage.backupLabels(storage.list()));
        assertTrue(labels.get(first.getName()).contains(first.getName()));assertTrue(labels.get(second.getName()).contains(second.getName()));
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();clickLabel(a,"Copias");
        assertNotNull(named(a.getWindow().getDecorView(),labels.get(first.getName())));assertNotNull(named(a.getWindow().getDecorView(),labels.get(second.getName())));
    }

    @Test public void separateXmlPickersRequestPersistableReadWriteAccess(){
        int read=Intent.FLAG_GRANT_READ_URI_PERMISSION,write=Intent.FLAG_GRANT_WRITE_URI_PERMISSION,persistable=Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION;
        Intent rules=MainActivity.documentPickerIntent(14,"*/*");
        Intent systems=MainActivity.documentPickerIntent(15,"*/*");
        for(Intent picker:Arrays.asList(rules,systems)){
            assertEquals(Intent.ACTION_OPEN_DOCUMENT,picker.getAction());
            assertTrue((picker.getFlags()&read)!=0);
            assertTrue((picker.getFlags()&write)!=0);
            assertTrue((picker.getFlags()&persistable)!=0);
        }
    }
    @Test public void persistableGrantUsesReturnedReadWriteBitsWithoutRequiringPersistableMarker(){
        int read=Intent.FLAG_GRANT_READ_URI_PERMISSION,write=Intent.FLAG_GRANT_WRITE_URI_PERMISSION,persistable=Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION;
        assertEquals(read|write,MainActivity.persistableModeFlags(read|write));
        assertEquals(read|write,MainActivity.persistableModeFlags(read|write|persistable));
        assertEquals(read,MainActivity.persistableModeFlags(read));
    }
    @Test public void persistedGrantRecognizesEquivalentTreeAndDocumentUris()throws Exception{
        provider.seed();
        String id=provider.file(CHILD,Config.RULES).id;
        Uri plain=DocumentsContract.buildDocumentUri(AUTH,id);
        Uri tree=DocumentsContract.buildDocumentUriUsingTree(root,id);
        assertTrue(MainActivity.sameGrantedDocumentUri(plain,tree));
        assertTrue(MainActivity.sameGrantedDocumentUri(tree,plain));
        assertFalse(MainActivity.sameGrantedDocumentUri(plain,selectedDocument(Config.SYSTEMS)));
    }
    @Test public void twoSeparateXmlFilesOpenAsExactDraftWithoutWritingOriginals()throws Exception{
        provider.seed();Doc rules=provider.addFile(ROOT,"mis-reglas.xml",NEXT.rules),systems=provider.addFile(ROOT,"mis-sistemas.xml",NEXT.systems);
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        a.onActivityResult(14,Activity.RESULT_OK,new Intent().setData(DocumentsContract.buildDocumentUriUsingTree(root,rules.id)));
        waitDialog("2 de 2 · es_systems.xml").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        a.onActivityResult(15,Activity.RESULT_OK,new Intent().setData(DocumentsContract.buildDocumentUriUsingTree(root,systems.id)));
        waitDialog("Abrir mis XML").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        assertTrue(storage.same(NEXT,Storage.readZip(new FileInputStream(new File(a.getFilesDir(),"draft.zip")))));
        assertEquals(0,provider.writes);assertTrue(storage.same(OLD,storage.load(child)));
        assertNotNull(named(a.getWindow().getDecorView(),"Comparar con originales ES-DE"));
    }
    @Test public void cancelSecondXmlPickerPreservesDraftAndNoExternalWrite()throws Exception{
        provider.seed();Doc rules=provider.addFile(ROOT,"mis-reglas.xml",NEXT.rules);
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        a.onActivityResult(14,Activity.RESULT_OK,new Intent().setData(DocumentsContract.buildDocumentUriUsingTree(root,rules.id)));
        waitDialog("2 de 2 · es_systems.xml").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        a.onActivityResult(15,Activity.RESULT_CANCELED,null);idle();
        assertFalse(new File(a.getFilesDir(),"draft.zip").exists());assertFalse(new File(a.getFilesDir(),"pending-import-rules.xml").exists());assertEquals(0,provider.writes);
    }
    @Test public void savingImportedDraftToExistingFolderDoesNotReplaceItWithDestination()throws Exception{
        provider.seed();MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        java.lang.reflect.Field work=MainActivity.class.getDeclaredField("work");work.setAccessible(true);work.set(a,NEXT);
        java.lang.reflect.Field pending=MainActivity.class.getDeclaredField("saveFolderPending");pending.setAccessible(true);pending.set(a,true);
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("loadFolder",Uri.class);method.setAccessible(true);method.invoke(a,child);
        AlertDialog confirm=waitDialog("Guardar los dos XML");
        assertTrue(storage.same(NEXT,Storage.readZip(new FileInputStream(new File(a.getFilesDir(),"draft.zip")))));
        assertEquals(0,provider.writes);assertTrue(storage.same(OLD,storage.load(child)));
        confirm.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();waitDialog("Configuración guardada");
        assertTrue(storage.same(NEXT,storage.load(child)));assertEquals(2,provider.writes);
    }
    private AlertDialog previewAddition(MainActivity a)throws Exception{
        provider.seed();
        String system="<systemList><system><name>demo</name><command>PLACEHOLDER %ROM%</command></system></systemList>";
        provider.replace(CHILD,Config.SYSTEMS,system);
        Config source=storage.load(child);
        java.lang.reflect.Method bind=MainActivity.class.getDeclaredMethod("bindFolder",Uri.class,String.class,Config.class);
        bind.setAccessible(true);bind.invoke(a,child,CHILD,source);
        Additions plan=Additions.manual(source,"Prueba","","com.example.demo/.MainActivity","%DATA%=%ROMSAF%");
        assertEquals(1,plan.items.size());
        java.lang.reflect.Method review=MainActivity.class.getDeclaredMethod("review",Additions.class,String.class,boolean.class,Runnable.class);
        review.setAccessible(true);review.invoke(a,plan,"Origen",true,null);
        waitDialog("1 de 1 · 0 marcados").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        return waitDialog("1 cambio seleccionado");
    }
    private Config savedDraft(MainActivity a)throws Exception{
        return Storage.readZip(new FileInputStream(new File(a.getFilesDir(),"draft.zip")));
    }
    @Test public void reviewedSelectionCanSaveAndSurvivesReopening()throws Exception{
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        AlertDialog preview=previewAddition(a);
        assertEquals("Guardar en ES-DE",preview.getButton(DialogInterface.BUTTON_POSITIVE).getText().toString());
        preview.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        AlertDialog confirm=waitDialog("Guardar los dos XML");
        assertEquals(0,provider.writes);
        assertTrue(savedDraft(a).systems.contains("%EMULATOR_PRUEBA%"));
        confirm.getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        waitDialog("Configuración guardada");
        assertEquals(2,provider.writes);
        Config external=storage.load(child);
        assertTrue(external.rules.contains("com.example.demo/.MainActivity"));
        assertTrue(external.systems.contains("%EMULATOR_PRUEBA%"));
        assertTrue(storage.same(external,savedDraft(a)));
        a.finish();idle();
        MainActivity reopened=Robolectric.buildActivity(MainActivity.class).setup().get();
        clickLabel(reopened,"Editar");
        assertNotNull(named(reopened.getWindow().getDecorView(),"Sin cambios pendientes"));
        clickLabel(reopened,"3. Guardar cambios");waitDialog("Sin cambios pendientes");
        assertEquals(2,provider.writes);
    }
    @Test public void localOnlyThenCancelledSaveKeepsDraftAndOriginalFiles()throws Exception{
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        AlertDialog preview=previewAddition(a);
        Config external=storage.load(child);
        android.view.View local=named(preview.getWindow().getDecorView(),"Solo borrador local");
        assertNotNull(local);local.performClick();
        long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<end){
            idle();
            if(named(a.getWindow().getDecorView(),"Cambios pendientes de guardar en "+CHILD)!=null)break;
            Thread.sleep(25);
        }
        assertTrue(savedDraft(a).systems.contains("%EMULATOR_PRUEBA%"));
        assertTrue(storage.same(external,storage.load(child)));assertEquals(0,provider.writes);
        clickLabel(a,"3. Guardar cambios");
        waitDialog("Guardar los dos XML").getButton(DialogInterface.BUTTON_NEGATIVE).performClick();idle();
        assertTrue(savedDraft(a).systems.contains("%EMULATOR_PRUEBA%"));
        assertTrue(storage.same(external,storage.load(child)));assertEquals(0,provider.writes);
    }
    @Test public void choosingAnotherDestinationKeepsSaveIntentAndDraft()throws Exception{
        provider.seed();
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        java.lang.reflect.Field work=MainActivity.class.getDeclaredField("work");
        work.setAccessible(true);work.set(a,NEXT);
        clickLabel(a,"3. Guardar cambios");
        ShadowActivity.IntentForResult picker=Shadows.shadowOf(a).getNextStartedActivityForResult();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE,picker.intent.getAction());
        java.lang.reflect.Method open=MainActivity.class.getDeclaredMethod("loadFolder",Uri.class);
        open.setAccessible(true);
        provider.addDir("primary:otra",ROOT,"otra");
        open.invoke(a,DocumentsContract.buildDocumentUriUsingTree(root,"primary:otra"));
        waitDialog("Crear configuración").getButton(DialogInterface.BUTTON_NEUTRAL).performClick();idle();
        assertNotNull(Shadows.shadowOf(a).getNextStartedActivityForResult());
        open.invoke(a,root);
        waitDialog("Abre custom_systems").getButton(DialogInterface.BUTTON_POSITIVE).performClick();idle();
        waitDialog("Guardar los dos XML");
        assertEquals(0,provider.writes);
        assertTrue(storage.same(NEXT,savedDraft(a)));
        assertTrue(storage.same(OLD,storage.load(child)));
    }
}
