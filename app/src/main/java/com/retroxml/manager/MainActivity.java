package com.retroxml.manager;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;

public class MainActivity extends Activity {
    private static final int BG=0xff0b0d1c,CARD=0xff151a30,TEAL=0xff4cf9cc,PINK=0xffea60c6,GOLD=0xfff4d268,TEXT=0xfff1f3fc,MUTED=0xffa4afce;
    private static final int FOLDER=10,IMPORT=11,EXPORT=12,ROM=13,IMPORT_RULES=14,IMPORT_SYSTEMS=15,IMPORT_SOURCE_ZIP=16,IMPORT_SOURCE_RULES=17,IMPORT_SOURCE_SYSTEMS=18;
    private LinearLayout root,body,bar; private ScrollView scroll;
    private Config work,base;private boolean choosingSystems,saveFolderPending,choosingSystemSource;private Uri directory,testRom,selectedRulesUri,selectedSystemsUri,pendingPersonalRulesUri;private String folderLabel="";private Storage storage;private Detector detector;
    private String pendingExportName="",pendingExportHash="";private Bundle pendingRomWizard,pendingLaunchWizard;private AlertDialog launchDialog;private Detector.App currentApp;private Detector.Candidate currentCandidate;
    private String currentPage="Inicio",testState="Pendiente · no probado",testRomDisplay="";
    private EditText ruleField,labelField,cmdField,rawPath;private TextView testLabel;
    private java.util.function.BooleanSupplier editGuard=()->false;
    private String activeSource="Catálogo oficial incluido";private String preferredSystem="";
    private final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    interface Task<T>{T run()throws Exception;}
    interface Result<T>{void accept(T result)throws Exception;}
    @Override public void onCreate(Bundle state){super.onCreate(state);storage=new Storage(this);detector=new Detector(this);
        try{
            String folder=getPreferences(0).getString("folder","");
            String savedRules=getPreferences(0).getString("selectedRulesUri","");
            String savedSystems=getPreferences(0).getString("selectedSystemsUri","");
            String pendingRulesUri=getPreferences(0).getString("pendingPersonalRulesUri","");
            if(!pendingRulesUri.isEmpty())pendingPersonalRulesUri=Uri.parse(pendingRulesUri);
            if(!folder.isEmpty()){
                directory=Uri.parse(folder);folderLabel=getPreferences(0).getString("folderLabel",Storage.folderDescription(directory));
                try{
                    base=Storage.readZipUnchecked(new FileInputStream(new File(getFilesDir(),"base.zip")));
                    String expected=getPreferences(0).getString("baseHash","");
                    if(!expected.isEmpty()&&!expected.equals(baseHash(base)))base=null;
                }catch(Exception e){base=null;}
            }
            if(!savedRules.isEmpty()&&!savedSystems.isEmpty())try{
                Uri rules=Uri.parse(savedRules),systems=Uri.parse(savedSystems);
                if(hasPersistedWritePermission(rules)&&hasPersistedWritePermission(systems)){
                    selectedRulesUri=rules;selectedSystemsUri=systems;directory=null;
                    folderLabel=getPreferences(0).getString("selectedOriginalsLabel","XML seleccionados");
                    base=readLocal("base.zip");
                }else clearSelectedOriginals();
            }catch(Exception ignored){clearSelectedOriginals();}
            try{work=Storage.readZipUnchecked(new FileInputStream(new File(getFilesDir(),"draft.zip")));activeSource="Borrador recuperado";}catch(Exception e){
                if(directory!=null){try{work=storage.load(directory);base=work;saveLocal("base.zip",base);rememberFolder(directory,folderLabel,base);activeSource="Carpeta ES-DE";}catch(Exception ignored){base=null;}}
                if(work==null)work=new Config(Config.read(getAssets().open("catalog/es_find_rules.xml")),Config.read(getAssets().open("catalog/es_systems.xml")));
            }
            if(directory!=null&&base!=null&&getPreferences(0).getString("baseHash","").isEmpty())rememberFolder(directory,folderLabel,base);
        }catch(Exception e){error(e);}
        if(state!=null){choosingSystems=state.getBoolean("choosingSystems");saveFolderPending=state.getBoolean("saveFolderPending");pendingExportName=state.getString("exportName","");pendingExportHash=state.getString("exportHash","");}
        render(pendingExportName.isEmpty()?"Inicio":"Copias");
        if(state!=null&&pendingExportName.isEmpty()){
            Bundle romState=state.getBundle("romWizard"),launchState=state.getBundle("launchWizard");
            if(romState!=null){if(restoreExternalWizard(romState))pendingRomWizard=romState;}
            else if(launchState!=null&&restoreExternalWizard(launchState)&&matchesLaunch(launchState))pendingLaunchWizard=launchState;
        }
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putBoolean("choosingSystems",choosingSystems);state.putBoolean("saveFolderPending",saveFolderPending);state.putBoolean("choosingSystemSource",choosingSystemSource);
        if(!pendingExportName.isEmpty()){state.putString("exportName",pendingExportName);state.putString("exportHash",pendingExportHash);}
        if(pendingRomWizard!=null)state.putBundle("romWizard",new Bundle(pendingRomWizard));
        if(pendingLaunchWizard!=null)state.putBundle("launchWizard",new Bundle(pendingLaunchWizard));
    }
    private Config readLocal(String name)throws Exception{return Storage.readZip(new FileInputStream(new File(getFilesDir(),name)));}
    private static String baseHash(Config c)throws Exception{
        java.security.MessageDigest d=java.security.MessageDigest.getInstance("SHA-256");
        for(String xml:new String[]{c.rules,c.systems}){byte[] bytes=xml.getBytes(java.nio.charset.StandardCharsets.UTF_8);d.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());d.update(bytes);}
        return android.util.Base64.encodeToString(d.digest(),android.util.Base64.NO_WRAP);
    }
    private void rememberFolder(Uri uri,String description,Config value)throws Exception{
        if(!getPreferences(0).edit().putString("folder",uri.toString()).putString("folderLabel",description).putString("baseHash",baseHash(value)).commit())throw new IOException("No se pudo guardar el vínculo local con la carpeta.");
    }
    private void saveLocal(String name,Config c)throws Exception{
        File dst=new File(getFilesDir(),name),tmp=new File(getFilesDir(),name+".tmp");
        try(FileOutputStream out=new FileOutputStream(tmp)){Storage.writeZip(c,out);out.getFD().sync();}if(!tmp.renameTo(dst))throw new IOException("No se pudo guardar borrador local");
    }
    private void draft(Config c,String source)throws Exception{
        Config.Report report=c.validate();if(!report.ok())throw new IOException(report.detail());
        int blanks=c.emptySystems();if(blanks>0){c=c.cleanEmptySystems();source+=" · "+blanks+" bloque(s) vacío(s) limpiado(s)";}
        saveLocal("draft.zip",c);work=c;activeSource=source;
    }
    private void acceptRaw(boolean rules,String xml)throws Exception{
        Config next=new Config(rules?xml:work.rules,rules?work.systems:xml);Config.Report pair=next.validate();
        if(pair.ok()){draft(next,"XML editado");render("Editar");msg("XML validados. Pulsa Guardar cambios para aplicarlos a ES-DE.");return;}
        Config.Report own=next.validateDocument(rules),other=next.validateDocument(!rules);
        // Repair a pair of damaged files one at a time, without permitting an invalid ES-DE write.
        if(!work.validate().ok()){
            confirm("Guardar corrección parcial","Se conservará este avance como borrador local. No podrás aplicar los XML a ES-DE hasta corregir todos los errores.\n\n"+pair.detail(),()->{
                try{if(next.rules.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>Config.LIMIT||next.systems.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>Config.LIMIT)throw new IOException("XML demasiado grande");saveLocal("draft.zip",next);work=next;activeSource="Borrador pendiente de corregir";render("Editar");msg("Corrección parcial guardada");}catch(Exception e){error(e);}
            });return;
        }
        throw new IOException(pair.detail());
    }
    private int dp(float x){return (int)(getResources().getDisplayMetrics().density*x+.5f);}
    private GradientDrawable box(int bg,int stroke,int radius){GradientDrawable g=new GradientDrawable();g.setColor(bg);g.setCornerRadius(dp(radius));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);return t;}
    private void gap(LinearLayout p,int h){View v=new View(this);p.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
    private void heading(String a,String b){body.addView(text(a,23,TEAL,true));gap(body,6);body.addView(text(b,14,MUTED,false));gap(body,14);}
    private LinearLayout card(LinearLayout p){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(13),dp(13),dp(13),dp(13));l.setBackground(box(CARD,0xff35405e,14));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);p.addView(l,lp);return l;}
    private void button(LinearLayout p,String title,int c,Runnable action){Button b=new Button(this);b.setAllCaps(false);b.setText(title);b.setTextColor(c);b.setTextSize(15);b.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);b.setMinHeight(dp(48));b.setBackground(box(0xff202842,c,10));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);p.addView(b,lp);b.setOnClickListener(v->action.run());}
    private EditText field(LinearLayout p,String label,String value,boolean multi){p.addView(text(label,12,GOLD,true));EditText e=new EditText(this);e.setText(value);e.setTextColor(TEXT);e.setHintTextColor(MUTED);e.setTextSize(14);e.setSingleLine(!multi);if(multi){e.setMinLines(3);e.setMaxLines(9);e.setGravity(Gravity.TOP|Gravity.START);e.setTypeface(Typeface.MONOSPACE);}e.setPadding(dp(10),dp(9),dp(10),dp(9));e.setBackground(box(0xff101529,0xff3d4968,8));p.addView(e,new LinearLayout.LayoutParams(-1,-2));gap(p,9);return e;}
    private void msg(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void error(Exception e){new AlertDialog.Builder(this).setTitle("No se pudo completar").setMessage(e.getMessage()==null||e.getMessage().trim().isEmpty()?e.getClass().getSimpleName()+": revisa los datos de este formulario.":e.getMessage()).setPositiveButton("Cerrar",null).show();}
    private void searchableChoice(String title,List<String> items,java.util.function.IntConsumer chosen){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(16),dp(8),dp(16),dp(8));
        EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Buscar…");panel.addView(search);
        ListView list=new ListView(this);panel.addView(list,new LinearLayout.LayoutParams(-1,dp(300)));
        List<Integer> indices=new ArrayList<>();ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<>());list.setAdapter(adapter);
        Runnable filter=()->{String term=search.getText().toString().trim().toLowerCase(Locale.ROOT);indices.clear();adapter.clear();for(int i=0;i<items.size();i++)if(items.get(i).toLowerCase(Locale.ROOT).contains(term)){indices.add(i);adapter.add(items.get(i));}adapter.notifyDataSetChanged();};
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence t,int st,int c,int a){}public void onTextChanged(CharSequence t,int st,int before,int count){filter.run();}public void afterTextChanged(android.text.Editable e){}});
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title).setView(panel).setNegativeButton("Cancelar",null).create();
        list.setOnItemClickListener((parent,v,pos,id)->{int selected=indices.get(pos);dialog.dismiss();chosen.accept(selected);});filter.run();dialog.show();dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    private void info(String title,String s){new AlertDialog.Builder(this).setTitle(title).setMessage(s).setPositiveButton("Cerrar",null).show();}
    private void confirm(String title,String s,Runnable yes){new AlertDialog.Builder(this).setTitle(title).setMessage(s).setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",(d,w)->yes.run()).show();}
    private <T> void async(String title,Task<T> t,Result<T> done){
        ProgressDialog dialog=ProgressDialog.show(this,title,"Un momento…",true,false);
        worker.execute(()->{try{T v=t.run();runOnUiThread(()->{dialog.dismiss();if(isFinishing())return;try{done.accept(v);}catch(Exception e){error(e);}});}catch(Exception e){runOnUiThread(()->{dialog.dismiss();if(!isFinishing())error(e);});}});
    }
    private void render(String page){currentPage=page;editGuard=()->false;
        root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,in)->{v.setPadding(0,in.getSystemWindowInsetTop(),0,in.getSystemWindowInsetBottom());return in;});
        LinearLayout banner=new LinearLayout(this);banner.setGravity(Gravity.CENTER_VERTICAL);banner.setPadding(dp(16),dp(12),dp(16),dp(12));banner.setBackground(box(0xff171831,0,0));root.addView(banner,new LinearLayout.LayoutParams(-1,-2));
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.esde_logo);logo.setContentDescription("Logo ES-DE");banner.addView(logo,new LinearLayout.LayoutParams(dp(54),dp(54)));
        LinearLayout title=new LinearLayout(this);title.setOrientation(1);title.setPadding(dp(12),0,0,0);title.addView(text("RETRO XML",24,PINK,true));title.addView(text("ES-DE · 1.23",12,TEAL,true));banner.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        bar=new LinearLayout(this);bar.setPadding(dp(7),dp(7),dp(7),dp(7));
        for(String p:new String[]{"Inicio","Detectar","Editar","Copias"}){TextView b=text(p.equals("Detectar")?"Emuladores":p,12,p.equals(page)?TEAL:MUTED,true);b.setGravity(Gravity.CENTER);b.setMinHeight(dp(45));b.setBackground(box(p.equals(page)?0xff24354b:CARD,p.equals(page)?TEAL:0xff35405e,7));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(45),1);lp.setMargins(dp(2),0,dp(2),0);bar.addView(b,lp);b.setOnClickListener(v->navigate(p));}
        root.addView(bar,new LinearLayout.LayoutParams(-1,-2));scroll=new ScrollView(this);scroll.setFillViewport(true);body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(15),dp(10),dp(15),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);root.requestApplyInsets();
        if(work==null){button(body,"Cargar carpeta",TEAL,this::chooseFolder);return;}
        switch(page){case "Detectar":detectPage();break;case "Editar":editPage();break;case "Copias":backupPage();break;case "Inicio":homePage();break;default:break;}
    }
    private void navigate(String page){if(page.equals(currentPage))return;if(page.equals("Detectar")&&!currentPage.equals("Asistente"))preferredSystem="";if(editGuard.getAsBoolean())confirm("Salir sin aceptar","Los cambios de este formulario no se guardarán.",()->render(page));else render(page);}
    @Override public void onBackPressed(){
        switch(currentPage){case "Inicio":super.onBackPressed();break;case "Asistente":navigate("Detectar");break;case "Fuentes":navigate("Inicio");break;case "Comparar":case "Sistemas":navigate("Editar");break;case "DetalleSistema":manageSystems();break;case "Editar XML":case "Regla":case "Comando":case "Sistema":navigate("Editar");break;default:navigate("Inicio");break;}
    }
    private void saveControls(LinearLayout panel,Config.Report report){
        String status;
        if(storage.pending())status="Hay una escritura interrumpida. Recupérala antes de guardar.";
        else if(!report.ok())status="Corrige los errores antes de guardar en ES-DE.";
        else if(hasSelectedOriginals()&&!selectedOriginalsWritable())status="Android no concedió escritura persistente a los XML seleccionados. Elige la carpeta para guardar.";
        else if(hasSelectedOriginals()&&base==null)status="Vuelve a abrir los XML seleccionados antes de guardar.";
        else if(hasSelectedOriginals()&&storage.same(base,work))status="Sin cambios pendientes";
        else if(hasSelectedOriginals())status="Cambios pendientes de guardar en "+folderLabel;
        else if(directory==null)status="Sin carpeta vinculada. Al guardar, elige ES-DE/custom_systems.";
        else if(base==null)status="Vuelve a elegir la carpeta para guardar sin descartar los cambios.";
        else if(storage.same(base,work))status="Sin cambios pendientes";
        else status="Cambios pendientes de guardar en "+folderLabel;
        panel.addView(text(status,14,GOLD,false));
        button(panel,"3. Guardar cambios",TEAL,this::requestSave);
    }
    private void requestSave(){
        if(storage.pending()){recover();return;}
        if(hasSelectedOriginals()&&selectedOriginalsWritable()&&base!=null){saveToSelectedDocuments();return;}
        if(directory==null || base==null)chooseSaveFolder();
        else saveToFolder();
    }
    private void homePage(){
        heading("Tu configuración ES-DE","Elige la carpeta, añade emuladores y guarda los cambios.");
        LinearLayout c=card(body);
        boolean linked=hasSelectedOriginals()&&selectedOriginalsWritable();
        c.addView(text(linked?"XML originales conectados":directory==null?"1. Conecta ES-DE":"Carpeta conectada",17,TEAL,true));
        c.addView(text(linked?"Destino: "+folderLabel+"\nSe guardará sobre estos dos archivos solo al confirmar.":directory==null?"Selecciona ES-DE/custom_systems.":"Destino: "+folderLabel+"\nTus archivos originales se conservan hasta guardar.",13,MUTED,false));
        button(c,linked?"Cambiar destino ES-DE":directory==null?"Elegir carpeta ES-DE":"Cambiar carpeta ES-DE",TEAL,this::chooseFolder);
        if(work!=null){
            Config.Report r=work.validate();
            c.addView(text(r.ok()?r.summary():"Hay errores en los XML. Revisa Editar → Herramientas.",13,r.ok()?MUTED:GOLD,false));
            saveControls(c,r);
        }
        button(body,"Abrir mis archivos XML",TEAL,this::openPersonalFiles);
        button(body,"Añadir emuladores y núcleos",TEAL,this::quickMenu);
        button(body,"Añadir sistema",PINK,this::newSystem);
        button(body,"2. Emuladores instalados",TEAL,()->navigate("Detectar"));
        button(body,"Abrir otra configuración",PINK,this::openConfigMenu);
        if(storage.pending())button(body,"Recuperar escritura interrumpida",GOLD,this::recover);
    }
    private File pendingRules(){return new File(getFilesDir(),"pending-import-rules.xml");}
    private File pendingExternalRules(){return new File(getFilesDir(),"pending-external-rules.xml");}
    private void infoPickExternalRules(){new AlertDialog.Builder(this).setTitle("1 de 2 · es_find_rules.xml").setMessage("Selecciona las reglas de la otra instalación de ES-DE. Después elegirás es_systems.xml. No se modificarán los archivos originales.").setPositiveButton("Elegir reglas",(d,w)->pick(IMPORT_SOURCE_RULES,"*/*")).setNegativeButton("Cancelar",(d,w)->{choosingSystemSource=false;pendingExternalRules().delete();}).show();}
    private void chooseExternalSystems(Config source){
        try{
            Config.Report validation=source.validate();
            if(!validation.ok())throw new IOException("Los archivos de origen no son válidos: "+validation.detail());
            List<String[]> systems=source.systemDetails();
            if(systems.isEmpty())throw new IOException("El archivo no contiene sistemas importables.");
            List<String> ids=new ArrayList<>(),display=new ArrayList<>();
            for(String[] m:systems){
                ids.add(m[0]);
                String full=m[1].isEmpty()?m[0]:m[1];
                display.add(full+" ("+m[0]+")  ·  "+m[3]+"  ·  "+m[6]+" opción(es) de apertura");
            }
            String[] rows=display.toArray(new String[0]);
            new AlertDialog.Builder(this).setTitle("Consolas encontradas · toca para inspeccionar")
                .setMessage("Abre cada consola para ver sus datos, el XML completo, las reglas de emulador y cada opción de apertura. Nada se añade hasta que lo confirmes.")
                .setItems(rows,(dialog,which)->showExternalSystem(source,ids.get(which)))
                .setPositiveButton("Añadir todas las nuevas",(dialog,which)->importExternalSystems(source,ids))
                .setNegativeButton("Cerrar",null).show();
        }catch(Exception e){error(e);}
    }

    private void showExternalSystem(Config source,String systemId){
        try{
            String[] meta=null;
            for(String[] row:source.systemDetails())if(row[0].equals(systemId)){meta=row;break;}
            if(meta==null)throw new IOException("Sistema de origen no encontrado.");
            List<String> entries=new ArrayList<>();
            List<Runnable> actions=new ArrayList<>();
            entries.add("Ver fragmento XML completo de <system>");
            actions.add(()->showExternalFragment("XML de la consola · "+systemId,safeSystemFragment(source,systemId),null));
            entries.add("Copiar fragmento XML de <system>");
            actions.add(()->copyText(safeSystemFragment(source,systemId),"XML de la consola copiado."));
            entries.add("Añadir esta consola completa al borrador");
            actions.add(()->importExternalSystem(source,systemId));
            entries.add("— EMULADORES ASOCIADOS —");
            actions.add(()->{});
            for(String[] emulator:source.emulatorsForSystem(systemId)){
                String id=emulator[0],packages=emulator[1];
                entries.add("Regla "+id+"\n"+packages);
                actions.add(()->showExternalRule(source,id));
            }
            entries.add("— OPCIONES DE APERTURA —");
            actions.add(()->{});
            List<String[]> commands=source.systemCommandDetails(systemId);
            for(int i=0;i<commands.size();i++){
                final int index=i;
                String label=commands.get(i)[0].trim();
                String summary=label.isEmpty()?"Sin etiqueta":label;
                entries.add("Opción "+(i+1)+" · "+summary);
                actions.add(()->showExternalCommand(source,systemId,index));
            }
            String info="Nombre: "+meta[1]+"\nIdentificador: "+meta[0]+"\nCarpeta ROM: "+meta[2]+"\nExtensiones: "+meta[3]+"\nPlataforma: "+meta[4]+"\nTema: "+meta[5]+"\nOpciones: "+meta[6]+"\n\nSelecciona una sección para inspeccionar o reutilizarla.";
            new AlertDialog.Builder(this).setTitle(meta[1].isEmpty()?systemId:meta[1]).setMessage(info)
                .setItems(entries.toArray(new String[0]),(d,which)->actions.get(which).run())
                .setPositiveButton("Añadir consola completa",(d,w)->importExternalSystem(source,systemId))
                .setNegativeButton("Volver",null).show();
        }catch(Exception e){error(e);}
    }

    private String safeSystemFragment(Config source,String id){
        try{return source.systemXmlFragment(id);}catch(Exception e){return "No se pudo leer el fragmento: "+e.getMessage();}
    }
    private void showExternalRule(Config source,String id){
        try{
            String fragment=source.emulatorXmlFragment(id);
            showExternalFragment("Regla de emulador · "+id,fragment,()->{
                try{Config next=work.importExternalRuleFrom(source,id);commitExternalPart(next,"Regla externa "+id);}
                catch(Exception e){error(e);}
            });
        }catch(Exception e){error(e);}
    }
    private void showExternalCommand(Config source,String systemId,int index){
        try{
            String fragment=source.commandXmlFragment(systemId,index);
            showExternalFragment("Opción de apertura · "+systemId,fragment,()->{
                try{Config next=work.importExternalCommandFrom(source,systemId,index);commitExternalPart(next,"Opción de apertura de "+systemId);}
                catch(Exception e){error(e);}
            });
        }catch(Exception e){error(e);}
    }
    private void showExternalFragment(String title,String fragment,Runnable add){
        TextView content=text(fragment,12,TEXT,false);content.setTypeface(Typeface.MONOSPACE);
        content.setTextIsSelectable(true);content.setPadding(dp(12),dp(10),dp(12),dp(10));
        ScrollView view=new ScrollView(this);view.addView(content);
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(title).setView(view)
            .setPositiveButton("Copiar XML",(d,w)->copyText(fragment,"Fragmento XML copiado."))
            .setNegativeButton("Cerrar",null);
        if(add!=null)builder.setNeutralButton("Añadir al borrador",(d,w)->add.run());
        builder.show();
    }
    private void copyText(String value,String message){
        ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        if(clipboard==null){msg("No se pudo acceder al portapapeles.");return;}
        clipboard.setPrimaryClip(ClipData.newPlainText("Fragmento XML",value));msg(message);
    }
    private void importExternalSystem(Config source,String systemId){
        importExternalSystems(source,Collections.singletonList(systemId));
    }
    private void importExternalSystems(Config source,Collection<String> systemIds){
        Config before=work;
        async("Preparando consolas y sus reglas",()->before.importSystemsFrom(source,new LinkedHashSet<>(systemIds)),result->{
            if(result.systems==0){msg("No hay consolas nuevas para incorporar; las que ya existen se han conservado.");return;}
            String detail=result.summary()+"\n\nSe copiarán los datos y comandos de las consolas seleccionadas junto con las reglas necesarias. No se copiarán juegos ni ROMs. Las rutas se conservarán como aparecen en el origen.";
            confirm("Revisar incorporación",detail,()->{
                try{storage.snapshot(work);draft(result.config,"Importación de consolas externas");render("Editar");msg("Consolas incorporadas al borrador.");}
                catch(Exception e){error(e);}
            });
        });
    }
    private void commitExternalPart(Config next,String label)throws Exception{
        if(next.rules.equals(work.rules)&&next.systems.equals(work.systems)){msg("Ese fragmento ya está incorporado.");return;}
        confirm("Añadir al borrador",label+"\n\nNo se reemplazarán sistemas, reglas ni opciones locales existentes. Se guardará una copia previa.",()->{
            try{storage.snapshot(work);draft(next,"Importación selectiva · "+label);render("Editar");msg("Fragmento añadido al borrador. Todavía no se ha escrito en la carpeta ES-DE.");}
            catch(Exception e){error(e);}
        });
    }

    private void openPersonalFiles(){
        new AlertDialog.Builder(this).setTitle("Abrir mis archivos XML").setItems(
            new String[]{"Carpeta con los dos XML","Elegir los dos XML por separado","Abrir copia ZIP","GitHub u otra fuente"},(d,w)->{
                if(w==0)chooseFolder();else if(w==1){choosingSystems=false;pendingRules().delete();infoPickRules();}
                else if(w==2)pick(IMPORT,"application/zip");else downloadDialog();
            }).setNegativeButton("Cancelar",null).show();
    }
    private void infoPickRules(){new AlertDialog.Builder(this).setTitle("1 de 2 · es_find_rules.xml")
        .setMessage("Selecciona primero el archivo de reglas. Después se abrirá el selector de sistemas. No se modificará ninguno de tus archivos.")
        .setPositiveButton("Elegir reglas",(d,w)->pick(IMPORT_RULES,"*/*")).setNegativeButton("Cancelar",null).show();}
    private void openConfigMenu(){
        new AlertDialog.Builder(this).setTitle("Abrir configuración").setItems(new String[]{"Fuentes y repositorios","Abrir ZIP","Recargar carpeta ES-DE"},(d,w)->{
            if(w==0)downloadDialog();else if(w==1)pick(IMPORT,"application/zip");else if(directory==null)chooseFolder();else confirm("Recargar","Descartar el borrador y leer los archivos actuales.",()->loadFolder(directory));
        }).setNegativeButton("Cancelar",null).show();
    }
    private void chooseFolder(){chooseFolder(false);}
    private void chooseSaveFolder(){
        if(!work.validate().ok()){render("Editar");validationMenu();return;}
        chooseFolder(true);
    }
    private void chooseFolder(boolean saving){
        if(storage.pending()){msg("Recupera primero la operación interrumpida.");return;}
        saveFolderPending=saving;
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if(directory!=null)try{i.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,android.provider.DocumentsContract.buildDocumentUriUsingTree(directory,Storage.folderId(directory)));}catch(Exception ignored){}
        startActivityForResult(i,FOLDER);
    }
    private void loadFolder(Uri uri){
        boolean saving=saveFolderPending;
        saveFolderPending=false;
        inspectDestination(uri,saving);
    }
    private void inspectDestination(Uri uri,boolean saving){
        async("Leyendo carpeta",()->storage.inspectFolder(uri),info->{
            if(info.customSystems!=null){
                AlertDialog.Builder selection=new AlertDialog.Builder(this).setTitle("Abre custom_systems")
                    .setMessage("Has elegido "+info.description+". ES-DE lee las configuraciones en su subcarpeta custom_systems. ¿Quieres abrirla?")
                    .setPositiveButton("Abrir custom_systems",(d,w)->inspectDestination(info.customSystems,saving)).setNegativeButton("Cancelar",null);
                if(info.count==2)selection.setNeutralButton("Abrir estos XML",(d,w)->openFolder(info,saving));
                selection.show();return;
            }
            openFolder(info,saving);
        });
    }
    private void openFolder(Storage.FolderInfo info,boolean saving){
        Uri uri=info.target;
        if(info.count==1){info("Carpeta incompleta","Destino: "+info.description+"\nHay solo uno de los dos XML. No se sobrescribirá. Selecciona la carpeta correcta o copia el otro XML desde tu respaldo.");return;}
        if(info.count==0){
            if(!info.mayInitialize()){new AlertDialog.Builder(this).setTitle("Elige la subcarpeta correcta")
                .setMessage("Destino: "+info.description+"\nNo inicialices la carpeta principal de ES-DE. Crea o selecciona su carpeta custom_systems.")
                .setPositiveButton("Elegir carpeta",(d,w)->chooseFolder(saving)).setNegativeButton("Cancelar",null).show();return;}
            Config next=work;String message="Se crearán los dos XML del borrador en:\n"+info.description+"\nSin tocar otros archivos.";
            if(!info.isCustom())message+="\n\nEsta no es una carpeta llamada custom_systems. Úsala solo si quieres preparar una configuración en otra ubicación.";
            new AlertDialog.Builder(this).setTitle("Crear configuración").setMessage(message).setPositiveButton("Crear aquí",(d,w)->async("Creando configuración",()->storage.initialize(uri,next),c->{
                bindFolder(uri,info.description,c);
                info("Configuración guardada","Se han creado y verificado los dos XML en "+info.description+". Reinicia ES-DE.");
            }))
                .setNeutralButton("Elegir otra carpeta",(d,w)->chooseFolder(saving)).setNegativeButton("Cancelar",null).show();return;
        }
        async("Leyendo XML",()->storage.load(uri),c->{
            if(saving){
                // Attach the selected destination as the base, without replacing the open draft.
                clearSelectedOriginals();
                saveLocal("base.zip",c);saveLocal("draft.zip",work);rememberFolder(uri,info.description,c);
                base=c;directory=uri;folderLabel=info.description;
                render("Editar");
                saveToFolder();return;
            }
            if(work!=null&&!storage.same(work,c)){
                new AlertDialog.Builder(this).setTitle("Vincular carpeta").setMessage("Destino: "+info.description+"\n\nLos XML de la carpeta difieren del borrador. Puedes abrirlos o conservarlos y añadir las configuraciones que falten. Se conserva copia del borrador anterior.").setPositiveButton("Abrir archivos",(d,w)->{try{storage.snapshot(work);bindFolder(uri,info.description,c);}catch(Exception e){error(e);}}).setNeutralButton("Fusionar borrador",(d,w)->{try{Config.Merge m=c.merge(work);confirm("Fusionar",m.summary()+"\nNo se guardará hasta confirmar Guardar.",()->{try{storage.snapshot(work);bindFolder(uri,info.description,c);draft(m.config,"Carpeta y borrador fusionados");render("Inicio");}catch(Exception e){error(e);}});}catch(Exception e){error(e);}}).setNegativeButton("Cancelar",null).show();
            }else bindFolder(uri,info.description,c);
        });
    }
    private void bindFolder(Uri uri,String description,Config c)throws Exception{
        // Record the base identity only after both local files were saved.
        clearSelectedOriginals();
        saveLocal("base.zip",c);saveLocal("draft.zip",c);rememberFolder(uri,description,c);
        directory=uri;folderLabel=description;base=c;work=c;activeSource="Carpeta ES-DE";
        if(c.validate().ok()&&c.emptySystems()>0)draft(c,"Bloques vacíos limpiados en el borrador");
        else if(!c.validate().ok()){render("Editar");validationMenu();return;}
        render("Editar");
    }
    private void saveToFolder(){
        if(storage.pending()){recover();return;}if(directory==null){msg("Selecciona la carpeta ES-DE. También puedes exportar el ZIP.");return;}if(base==null){msg("Recarga los archivos antes de guardar.");return;}
        if(!work.validate().ok()){render("Editar");validationMenu();return;}if(storage.same(base,work)){
            Config expected=work;Uri dir=directory;String description=folderLabel;
            async("Verificando los dos XML",()->storage.load(dir),current->{
                if(!storage.same(current,expected))throw new IOException("Los archivos de la carpeta han cambiado. Revisa la carpeta antes de guardar.");
                info("Sin cambios pendientes","Los dos XML coinciden con la configuración en "+description+".");
            });
            return;
        }
        Config from=base,to=work;Uri dir=directory;String description=folderLabel;
        confirm("Guardar los dos XML","Destino: "+description+"\nSe verificará que no hayan cambiado y se guardará una copia de seguridad antes de escribir.\n\n"+to.validate().summary(),()->async("Guardando",()->storage.commit(dir,from,to),f->{
            try{saveLocal("base.zip",to);saveLocal("draft.zip",to);rememberFolder(dir,description,to);base=to;}
            catch(Exception e){base=null;render("Inicio");throw new IOException("Los XML externos se guardaron y verificaron, pero no se actualizó el vínculo local. Recarga la carpeta antes de otro cambio.",e);}
            activeSource="Guardado en ES-DE";render("Inicio");info("Configuración guardada","Destino: "+description+"\nCopia: "+f.getName()+"\nReinicia ES-DE y comprueba el juego desde allí.");
        }));
    }
    private void detectPage(){
        heading("Emuladores instalados","Toca un emulador para ver su actividad y añadirlo a ES-DE.");
        EditText query=field(body,"Buscar cualquier aplicación","",false);
        LinearLayout results=new LinearLayout(this);results.setOrientation(1);
        List<Detector.App> inventory=new ArrayList<>();int[] page={0};String[] diagnostic={"Pendiente de terminar la búsqueda."};
        Runnable draw=()->{
            results.removeAllViews();String term=query.getText().toString().trim().toLowerCase(Locale.ROOT);
            List<Detector.App> shown=new ArrayList<>();int suggested=0;
            for(Detector.App app:inventory){if(app.suggested)suggested++;if(app.matches(term))shown.add(app);}
            int count=shown.size(),pages=Math.max(1,(count+29)/30);page[0]=Math.max(0,Math.min(page[0],pages-1));
            results.addView(text(suggested+" posibles emuladores · "+inventory.size()+" apps visibles",14,TEAL,true));
            if(count==0){results.addView(text(inventory.isEmpty()?"Android aún no ha devuelto aplicaciones. Pulsa Actualizar lista.":"No hay coincidencias para esta búsqueda.",14,GOLD,false));return;}
            if(suggested==0&&term.isEmpty())results.addView(text("Elige cualquier aplicación de la lista; no se ocultan por su nombre.",13,GOLD,false));
            if(pages>1)results.addView(text("Página "+(page[0]+1)+" de "+pages+" · "+count+" resultados",13,MUTED,false));
            boolean other=false;
            for(int i=page[0]*30;i<Math.min(count,(page[0]+1)*30);i++){
                Detector.App app=shown.get(i);
                if(!app.suggested&&!other){other=true;results.addView(text("Otras aplicaciones",14,MUTED,true));}
                LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(6),dp(8),dp(6),dp(8));row.setMinimumHeight(dp(60));
                ImageView icon=new ImageView(this);try{icon.setImageDrawable(getPackageManager().getApplicationIcon(app.info));}catch(Exception ignored){}
                row.addView(icon,new LinearLayout.LayoutParams(dp(42),dp(42)));LinearLayout labels=new LinearLayout(this);labels.setOrientation(1);labels.setPadding(dp(10),0,0,0);
                labels.addView(text(app.label,16,app.suggested?TEAL:TEXT,true));labels.addView(text(app.info.packageName,11,MUTED,false));
                labels.addView(text(app.evidence,11,MUTED,false));row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
                row.setBackground(box(CARD,0xff35405e,8));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(6);results.addView(row,lp);row.setOnClickListener(v->inspect(app));
            }
        };
        // Page controls remain outside the scrollable result list so they are easy to find.
        LinearLayout pager=new LinearLayout(this);pager.setOrientation(0);
        Button prev=new Button(this),next=new Button(this);
        for(Button b:new Button[]{prev,next}){b.setAllCaps(false);b.setTextColor(TEXT);b.setBackground(box(CARD,0xff35405e,8));pager.addView(b,new LinearLayout.LayoutParams(0,dp(45),1));}
        prev.setText("Anterior");next.setText("Siguiente");
        Runnable redraw=()->{draw.run();String term=query.getText().toString().trim().toLowerCase(Locale.ROOT);int n=0;for(Detector.App app:inventory)if(app.matches(term))n++;prev.setEnabled(page[0]>0);next.setEnabled((page[0]+1)*30<n);pager.setVisibility(n>30?View.VISIBLE:View.GONE);};
        prev.setOnClickListener(v->{page[0]--;redraw.run();});next.setOnClickListener(v->{page[0]++;redraw.run();scroll.smoothScrollTo(0,0);});
        query.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence t,int st,int c,int a){}public void onTextChanged(CharSequence t,int st,int before,int count){page[0]=0;redraw.run();}public void afterTextChanged(android.text.Editable e){}});
        boolean[] scanning={false};int[] scanId={0};LinearLayout screen=body;
        Runnable scan=()->{
            if(scanning[0])return;scanning[0]=true;int id=++scanId[0];Config snapshot=work;
            results.removeAllViews();results.addView(text("Buscando aplicaciones instaladas…",14,TEAL,true));
            worker.execute(()->{
                try{Detector.Scan scanResult=detector.scan(snapshot,true,"");runOnUiThread(()->{
                    scanning[0]=false;if(isFinishing()||body!=screen||id!=scanId[0])return;
                    inventory.clear();inventory.addAll(scanResult.apps);diagnostic[0]=scanResult.diagnostics;page[0]=0;redraw.run();
                });}catch(Exception e){runOnUiThread(()->{scanning[0]=false;if(!isFinishing()&&body==screen){redraw.run();error(e);}});}
            });
        };
        button(body,"Actualizar lista",TEAL,scan);
        TextView details=text("Ver diagnóstico",13,MUTED,false);details.setPadding(dp(6),dp(10),dp(6),dp(10));details.setOnClickListener(v->info("Diagnóstico de detección",diagnostic[0]+"\n\nSolo se pueden consultar las aplicaciones que Android muestra a este perfil."));body.addView(details);body.addView(pager);body.addView(results);scan.run();
    }
    private void inspect(Detector.App a){
        currentApp=a;testState="Pendiente · actividad candidata";
        async("Buscando actividad de juego",()->detector.activities(a,work,testRom,testRom==null?null:getContentResolver().getType(testRom)),list->{
            if(list.isEmpty()){info("Sin actividad accesible","Android detecta "+a.label+", pero no devuelve una actividad exportada accesible. Puedes editar la regla manualmente; no se inventará una actividad.");return;}
            Detector.Candidate recommended=list.get(0);
            new AlertDialog.Builder(this).setTitle(a.label).setMessage("Actividad sugerida:\n"+recommended.component+"\n"+recommended.reason)
              .setPositiveButton("Continuar",(d,w)->wizard(a,recommended))
              .setNeutralButton("Otras actividades",(d,w)->{String[] items=new String[list.size()];for(int i=0;i<items.length;i++)items[i]=list.get(i).toString();new AlertDialog.Builder(this).setTitle("Actividades de "+a.label).setItems(items,(d2,i)->wizard(a,list.get(i))).setNegativeButton("Cancelar",null).show();})
              .setNegativeButton("Cancelar",null).show();
        });
    }
    private void wizard(Detector.App a,Detector.Candidate candidate){wizard(a,candidate,null);}
    private void wizard(Detector.App a,Detector.Candidate candidate,Bundle restored){
        currentApp=a;currentCandidate=candidate;testLabel=null;render("Asistente");body.removeAllViews();
        heading("NUEVO LANZAMIENTO",a.label+"\n"+candidate.component+"\n"+candidate.reason);
        LinearLayout c=card(body);
        final WizardPlan plan;final List<String> systems;
        try{plan=new WizardPlan(work,candidate.component,a.label);systems=work.systemLabels();}catch(Exception e){error(e);render("Detectar");return;}
        if(systems.isEmpty()){info("No hay sistemas","Crea un sistema en Editar → Nuevo sistema antes de añadir el emulador.");render("Editar");return;}
        LinearLayout advanced=new LinearLayout(this);advanced.setOrientation(1);
        ruleField=field(advanced,"Identificador de regla exclusiva",plan.ruleId,false);labelField=field(advanced,"Etiqueta",plan.defaultLabel(),false);
        c.addView(text("Sistema de destino",12,GOLD,true));final int[] selected={-1};
        Button chooseSystem=new Button(this);chooseSystem.setAllCaps(false);chooseSystem.setTextColor(TEXT);chooseSystem.setTextSize(15);chooseSystem.setBackground(box(CARD,TEAL,8));c.addView(chooseSystem,new LinearLayout.LayoutParams(-1,dp(50)));
        try{Set<String> targets=plan.destinations();if(targets.size()==1)for(int i=0;i<systems.size();i++)if(targets.contains(Config.systemId(systems.get(i)))){selected[0]=i;break;}}catch(Exception ignored){}
        if(!preferredSystem.isEmpty())for(int i=0;i<systems.size();i++)if(Config.systemId(systems.get(i)).equals(preferredSystem)){selected[0]=i;break;}
        String initialCommand=plan.defaultCommand(plan.ruleId);
        cmdField=field(advanced,"Comando ES-DE (editable)",initialCommand,true);
        final String[] lastAuto={initialCommand},lastLabel={plan.defaultLabel()};
        java.util.function.Consumer<WizardPlan.Choice> applyChoice=choice->{
            lastAuto[0]=choice.command;lastLabel[0]=choice.label;cmdField.setText(choice.command);labelField.setText(choice.label);
        };
        if(!plan.sources.isEmpty())button(advanced,"Elegir comando del catálogo",TEAL,()->{
            try{
                if(selected[0]<0){msg("Elige primero el sistema");return;}
                List<WizardPlan.Choice> choices=plan.choices(Config.systemId(systems.get(selected[0])),ruleField.getText().toString().trim());
                if(choices.isEmpty()){msg("No hay comandos para este sistema. Puedes elegir una plantilla o editar el comando.");return;}
                String[] labels=new String[choices.size()];for(int i=0;i<choices.size();i++)labels[i]=choices.get(i).label+"\n"+choices.get(i).command;
                if(choices.size()>8)searchableChoice("Comando del sistema",Arrays.asList(labels),w->applyChoice.accept(choices.get(w)));
                else new AlertDialog.Builder(this).setTitle("Comando del sistema").setItems(labels,(d,w)->applyChoice.accept(choices.get(w))).setNegativeButton("Cancelar",null).show();
            }catch(Exception e){error(e);}
        });
        button(advanced,"Plantillas de lanzamiento",PINK,()->templates(a));
        rawPath=field(advanced,"Ruta física opcional (solo para probar %ROM%)","",false);
        advanced.setVisibility(View.GONE);
        java.util.function.IntConsumer selectSystem=pos->{
            selected[0]=pos;chooseSystem.setText(systems.get(pos));
            if(!cmdField.getText().toString().equals(lastAuto[0])||!labelField.getText().toString().equals(lastLabel[0])){msg("Conservamos tu comando manual. Comprueba que corresponde al sistema elegido.");return;}
            try{
                String system=Config.systemId(systems.get(pos)),id=ruleField.getText().toString().trim();
                List<WizardPlan.Choice> choices=plan.choices(system,id);
                if(choices.size()==1)applyChoice.accept(choices.get(0));
                else if(choices.size()>1){
                    // Multiple RetroArch cores/launch templates are not interchangeable. Never invent a default.
                    lastAuto[0]="";lastLabel[0]=plan.defaultLabel();cmdField.setText("");labelField.setText(lastLabel[0]);
                    advanced.setVisibility(View.VISIBLE);msg("Hay varios comandos. Elige el que corresponda.");
                }else{String command=plan.defaultCommand(id);lastAuto[0]=command;lastLabel[0]=plan.uniqueLabel(system,plan.defaultLabel(),command);cmdField.setText(command);labelField.setText(lastLabel[0]);}
            }catch(Exception e){error(e);}
        };
        chooseSystem.setOnClickListener(v->searchableChoice("Elegir sistema",systems,selectSystem));
        if(restored==null){
            if(selected[0]>=0)selectSystem.accept(selected[0]);else chooseSystem.setText("Elegir sistema");
        }else{
            // Restore by system ID, not by a possibly changed position or an automatic proposal.
            selected[0]=-1;String system=restored.getString("system","");
            for(int j=0;j<systems.size();j++)if(Config.systemId(systems.get(j)).equals(system)){selected[0]=j;break;}
            chooseSystem.setText(selected[0]<0?"Elegir sistema":systems.get(selected[0]));
            if(selected[0]<0&&!system.isEmpty())msg("El sistema anterior ya no está disponible. Elige otro.");
            lastAuto[0]=restored.getString("auto",initialCommand);lastLabel[0]=restored.getString("autoLabel",plan.defaultLabel());
            ruleField.setText(restored.getString("rule",plan.ruleId));labelField.setText(restored.getString("label",plan.defaultLabel()));
            cmdField.setText(restored.getString("command",initialCommand));rawPath.setText(restored.getString("raw",""));
            advanced.setVisibility(restored.getBoolean("advanced")?View.VISIBLE:View.GONE);
        }
        button(c,"Opciones del comando",MUTED,()->advanced.setVisibility(advanced.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));
        c.addView(advanced);
        TextView test=text("",13,GOLD,false);c.addView(test);testLabel=test;
        android.text.TextWatcher statusWatcher=new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int st,int c,int a){}
            public void onTextChanged(CharSequence t,int st,int before,int count){refreshTestStatus();}
            public void afterTextChanged(android.text.Editable e){}
        };
        cmdField.addTextChangedListener(statusWatcher);ruleField.addTextChangedListener(statusWatcher);refreshTestStatus();
        button(c,"Seleccionar ROM local",TEAL,()->beginRomPicker(selected[0]<0?"":Config.systemId(systems.get(selected[0])),lastAuto[0],lastLabel[0],advanced.getVisibility()==View.VISIBLE));
        button(c,"Probar el comando",GOLD,()->testLaunch(test,selected[0]<0?"":Config.systemId(systems.get(selected[0])),lastAuto[0],lastLabel[0],advanced.getVisibility()==View.VISIBLE));
        button(c,"Añadir a varios sistemas",TEAL,()->detectedDestinations(candidate.component));
        button(c,"Añadir a ES-DE",TEAL,()->{try{
            String id2=ruleField.getText().toString().trim(),label=labelField.getText().toString().trim(),command=cmdField.getText().toString().trim();
            if(selected[0]<0){msg("Elige primero el sistema");return;}
            if(command.isEmpty()){advanced.setVisibility(View.VISIBLE);msg("Elige el comando del catálogo o escribe uno manual");return;}
            String sys=Config.systemId(systems.get(selected[0]));String verification=isVerifiedCommand(candidate.component,command)?"Juego cargado en prueba local; falta probar desde ES-DE":"Comando no verificado";
            Config next=work.add(id2,candidate.component,sys,label,command);
            if(next==work){msg("Esta alternativa ya existe. No se ha duplicado.");render("Inicio");return;}
            confirm("Añadir alternativa","Sistema: "+sys+"\nEtiqueta: "+label+"\n"+candidate.component+"\n"+command+"\n\n"+verification+"\nSe guardará primero como borrador, sin tocar los originales.",()->{try{draft(next,"Emulador añadido al borrador");render("Inicio");}catch(Exception e){error(e);}});
        }catch(Exception e){error(e);}});
        editGuard=()->true;button(c,"Volver",MUTED,()->navigate("Detectar"));
    }
    private Bundle captureWizard(String system,String auto,String autoLabel,boolean advanced)throws IOException{
        Bundle saved=new Bundle();saved.putString("component",currentCandidate.component);saved.putString("appLabel",currentApp.label);
        saved.putString("system",system);saved.putString("auto",auto);saved.putString("autoLabel",autoLabel);saved.putBoolean("advanced",advanced);
        saved.putString("rule",ruleField.getText().toString());saved.putString("label",labelField.getText().toString());
        saved.putString("command",cmdField.getText().toString());saved.putString("raw",rawPath.getText().toString());
        saved.putString("rom",testRom==null?"":testRom.toString());saved.putString("romDisplay",testRomDisplay);
        // Bound the saved-instance transaction; never put the XML or the ROM contents in it.
        int chars=0;for(String key:saved.keySet()){Object val=saved.get(key);if(val instanceof String)chars+=((String)val).length();}
        if(chars>32768)throw new IOException("El formulario es demasiado largo para conservarlo durante la prueba. Reduce el comando y vuelve a intentarlo.");
        return saved;
    }
    private void beginRomPicker(String system,String auto,String autoLabel,boolean advanced){
        try{pendingRomWizard=captureWizard(system,auto,autoLabel,advanced);pick(ROM,"*/*");}
        catch(Exception e){pendingRomWizard=null;error(e);}
    }
    private boolean restoreExternalWizard(Bundle saved){
        try{
            ComponentName component=ComponentName.unflattenFromString(saved.getString("component",""));
            if(component==null)throw new IOException("No se pudo recuperar el emulador seleccionado.");
            android.content.pm.PackageManager pm=getPackageManager();
            android.content.pm.ActivityInfo activity=pm.getActivityInfo(component,0);
            android.content.pm.ApplicationInfo app=pm.getApplicationInfo(component.getPackageName(),0);
            int componentSetting=pm.getComponentEnabledSetting(component),appSetting=pm.getApplicationEnabledSetting(component.getPackageName());
            if(!component.getPackageName().equals(activity.packageName)||!component.getClassName().equals(activity.name)||!activity.exported||!activity.enabled||!app.enabled||
                componentSetting>android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED||appSetting>android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED||
                (activity.permission!=null&&pm.checkPermission(activity.permission,getPackageName())!=android.content.pm.PackageManager.PERMISSION_GRANTED))
                throw new IOException("La actividad elegida ya no es accesible. Vuelve a detectar los emuladores.");
            testRom=null;testRomDisplay="";String old=saved.getString("rom","");
            if(!old.isEmpty()){
                Uri uri=Uri.parse(old);
                if(isRomUri(uri)&&checkUriPermission(uri,android.os.Process.myPid(),android.os.Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==android.content.pm.PackageManager.PERMISSION_GRANTED){
                    testRom=uri;testRomDisplay=saved.getString("romDisplay","Archivo seleccionado");
                }
            }
            String label=saved.getString("appLabel",String.valueOf(pm.getApplicationLabel(app)));
            wizard(new Detector.App(app,label,false),new Detector.Candidate(component.flattenToString(),"Actividad seleccionada anteriormente (sigue accesible)",0,false,false),saved);
            if(!"Asistente".equals(currentPage))return false;
            if(!old.isEmpty()&&testRom==null)msg("Vuelve a seleccionar la ROM anterior si quieres probarla.");
            return true;
        }catch(Exception e){render("Inicio");info("Emulador no disponible","No se pudo recuperar la actividad elegida. Vuelve a detectarla; no se ha cambiado ningún XML.");return false;}
    }
    private static boolean isRomUri(Uri uri){return uri!=null&&"content".equals(uri.getScheme())&&uri.getAuthority()!=null&&!uri.getAuthority().isEmpty();}
    private void completeRomPicker(int result,Intent data){
        Bundle pending=pendingRomWizard;pendingRomWizard=null;
        if(pending==null||!"Asistente".equals(currentPage))return;
        if(result!=RESULT_OK)return;
        Uri uri=data==null?null:data.getData();
        if(!isRomUri(uri)){info("ROM no disponible","Vuelve a elegir un archivo local desde Archivos.");return;}
        testRom=uri;testRomDisplay=displayName(uri);refreshTestStatus();msg("ROM seleccionada: "+testRomDisplay);
    }
    private void templates(Detector.App a){String prefix="%EMULATOR_"+ruleField.getText().toString().trim()+"%";
        List<String> names=new ArrayList<>(Arrays.asList("VIEW + documento SAF","VIEW + FileProvider ES-DE","VIEW + ruta física","MAIN (solo menú; no confirmado)"));
        List<String> values=new ArrayList<>(Arrays.asList(prefix+" %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%",prefix+" %ACTION%=android.intent.action.VIEW %DATA%=%ROMPROVIDER%",prefix+" %ACTION%=android.intent.action.VIEW %DATA%=%ROM%",prefix+" %ACTION%=android.intent.action.MAIN"));
        async("Buscando claves en la APK",()->detector.extraHints(a),hints->{for(String key:hints){names.add("Posible extra: "+key+" (URI, MAIN)");values.add(prefix+" %ACTION%=android.intent.action.MAIN %EXTRA_"+key+"%=%ROMSAF%");names.add("Posible extra: "+key+" (ruta, VIEW)");values.add(prefix+" %ACTION%=android.intent.action.VIEW %EXTRA_"+key+"%=%ROM%");}
            new AlertDialog.Builder(this).setTitle("Plantillas candidatas · no verificadas").setItems(names.toArray(new String[0]),(d,w)->cmdField.setText(values.get(w))).setNegativeButton("Cancelar",null).show();
        });
    }
    private String displayName(Uri u){try(Cursor c=getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())return c.getString(0);}catch(Exception ignored){}return "Archivo seleccionado";}
    private void testLaunch(TextView status,String system,String auto,String autoLabel,boolean advanced){
        try{
            String cmd=cmdField.getText().toString().trim(),key=ruleField.getText().toString().trim();
            boolean romArgument=hasRomArgument(cmd);
            if(romArgument&&testRom==null)throw new IOException("Selecciona una ROM local de prueba.");
            if(!key.equals(Config.firstRule(cmd))||key.isEmpty())throw new IOException("Elige un comando que empiece por la regla exclusiva seleccionada.");
            if(work.emulatorEntries().containsKey(key)&&!work.exclusiveRule(key,currentCandidate.component))throw new IOException("La regla apunta a otras variantes. Usa una regla exclusiva para probar y añadir esta actividad.");
            String action="android.intent.action.MAIN";String mime=null,data=null;int flags=Intent.FLAG_GRANT_READ_URI_PERMISSION;
            Map<String,Object> extras=new LinkedHashMap<>();List<String> cats=new ArrayList<>();
            String[] tokens=cmd.split("\\s+");if(tokens.length<1||!tokens[0].matches("%EMULATOR_[A-Za-z0-9_!+.-]+%"))throw new IOException("Comando no válido");
            for(int j=1;j<tokens.length;j++){
                String t=tokens[j];
                if(t.startsWith("%ACTION%="))action=t.substring(9);
                else if(t.startsWith("%DATA%="))data=t.substring(7);
                else if(t.startsWith("%MIMETYPE%="))mime=t.substring(11);
                else if(t.startsWith("%CATEGORY%="))cats.add(t.substring(11));
                else if(t.equals("%ACTIVITY_CLEAR_TASK%"))flags|=Intent.FLAG_ACTIVITY_CLEAR_TASK|Intent.FLAG_ACTIVITY_NEW_TASK;
                else if(t.equals("%ACTIVITY_CLEAR_TOP%"))flags|=Intent.FLAG_ACTIVITY_CLEAR_TOP;
                else if(t.startsWith("%EXTRA_")||t.startsWith("%EXTRABOOL_")||t.startsWith("%EXTRAINTEGER_")){
                    String prefix=t.startsWith("%EXTRABOOL_")?"%EXTRABOOL_":t.startsWith("%EXTRAINTEGER_")?"%EXTRAINTEGER_":"%EXTRA_";
                    int end=t.indexOf("%=",prefix.length());
                    if(end<0||end==prefix.length()||end+2==t.length())throw new IOException("Parámetro de lanzamiento incompleto: "+t);
                    String name=t.substring(prefix.length(),end),value=t.substring(end+2);
                    if(name.contains("%")||name.contains("=")||extras.containsKey(name))throw new IOException("Nombre de parámetro no válido o repetido: "+name);
                    // ES-DE has distinct String, boolean and integer extras. Do not send typed values as strings.
                    if(prefix.equals("%EXTRABOOL_")){
                        if(!value.equals("true")&&!value.equals("false"))throw new IOException("El parámetro booleano "+name+" debe ser true o false literales. Los valores dinámicos se prueban desde ES-DE.");
                        extras.put(name,Boolean.valueOf(value));
                    }else if(prefix.equals("%EXTRAINTEGER_")){
                        if(!value.matches("-?[0-9]+"))throw new IOException("El parámetro entero "+name+" necesita un número literal. Los valores dinámicos se prueban desde ES-DE.");
                        try{extras.put(name,Integer.valueOf(value));}catch(NumberFormatException e){throw new IOException("Entero fuera de rango: "+name);}
                    }else extras.put(name,value);
                }else throw new IOException("Este comando complejo debe probarse desde ES-DE: "+t);
            }
            Intent i=new Intent(action);i.setComponent(ComponentName.unflattenFromString(currentCandidate.component));i.addFlags(romArgument?flags:flags&~Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if(romArgument)i.setClipData(ClipData.newRawUri("ROM local",testRom));for(String cat:cats)i.addCategory(cat);
            if(data!=null){Uri u=data.equals("%ROM%")?Uri.fromFile(new File(physical())):uriFor(data);if(data.equals("%ROM%"))throw new IOException("Android no permite compartir file:// desde esta app. Prueba la ruta física desde ES-DE.");if(mime!=null)i.setDataAndType(u,mime);else i.setData(u);}
            else if(mime!=null)i.setType(mime);
            for(Map.Entry<String,Object> e:extras.entrySet()){
                Object value=e.getValue();
                if(value instanceof Boolean){i.putExtra(e.getKey(),(boolean)(Boolean)value);continue;}
                if(value instanceof Integer){i.putExtra(e.getKey(),(int)(Integer)value);continue;}
                String val=(String)value;if(val.equals("%ROM%"))val=physical();else if(val.equals("%ROMSAF%")||val.equals("%ROMPROVIDER%"))val=testRom.toString();else if(val.contains("%"))throw new IOException("Parámetro de ES-DE no simulable: "+val);
                i.putExtra(e.getKey(),val);
            }
            if(romArgument){
                Bundle saved=captureWizard(system,auto,autoLabel,advanced);
                saved.putString("testKey",testKey(currentCandidate.component,cmd));pendingLaunchWizard=saved;
            }else pendingLaunchWizard=null;
            startActivity(i);
            testState=romArgument?"Intent enviado · comprueba si cargó el juego":"Actividad abierta sin enviar ROM · no confirmado";status.setText(testState);
        }catch(Exception e){pendingLaunchWizard=null;error(e);}
    }
    private static boolean hasRomArgument(String command){
        for(String t:command.trim().split("\\s+")){
            if(t.matches("%DATA%=%(?:ROMSAF|ROMPROVIDER|ROM)%"))return true;
            if(t.startsWith("%EXTRA_")){int end=t.indexOf("%=");if(end>7&&t.substring(end+2).matches("%(?:ROMSAF|ROMPROVIDER|ROM)%"))return true;}
        }
        return false;
    }
    private boolean isVerifiedCommand(String component,String command){
        return hasRomArgument(command)&&getPreferences(0).getBoolean("verified:"+testKey(component,command),false);
    }
    private void refreshTestStatus(){
        if(!"Asistente".equals(currentPage)||testLabel==null||currentCandidate==null||ruleField==null||cmdField==null)return;
        String cmd=cmdField.getText().toString().trim(),id=ruleField.getText().toString().trim();
        boolean matches=!id.isEmpty()&&id.equals(Config.firstRule(cmd));
        boolean verified=matches&&isVerifiedCommand(currentCandidate.component,cmd);
        testState=cmd.isEmpty()?"Elige un comando":verified?"Comando probado localmente; falta probar desde ES-DE":"Pendiente · no probado";
        testLabel.setText("PRUEBA: "+testState+"\n"+(testRom==null?"Ninguna ROM seleccionada":testRomDisplay));
    }
    private String testKey(String component,String command){try{byte[] b=java.security.MessageDigest.getInstance("SHA-256").digest((component+"\n"+command).getBytes(java.nio.charset.StandardCharsets.UTF_8));return android.util.Base64.encodeToString(b,android.util.Base64.NO_WRAP);}catch(Exception e){throw new IllegalStateException(e);}}
    private String physical()throws Exception{String p=rawPath.getText().toString().trim();if(!p.startsWith("/"))throw new IOException("Introduce la ruta física del juego para %ROM%.");return p;}
    private Uri uriFor(String v)throws Exception{if(v.equals("%ROMSAF%")||v.equals("%ROMPROVIDER%"))return testRom;throw new IOException("URI no simulable: "+v);}
    private boolean matchesLaunch(Bundle launched){
        if(!"Asistente".equals(currentPage)||currentCandidate==null||ruleField==null||cmdField==null)return false;
        String command=cmdField.getText().toString().trim(),rule=ruleField.getText().toString().trim();
        return hasRomArgument(command)&&rule.equals(Config.firstRule(command))&&testKey(currentCandidate.component,command).equals(launched.getString("testKey",""));
    }
    private void finishLaunch(Bundle launched,Boolean loaded){
        if(pendingLaunchWizard!=launched)return;
        pendingLaunchWizard=null;
        if(!matchesLaunch(launched)){msg("El comando ha cambiado. No se registra el resultado.");refreshTestStatus();return;}
        String verified="verified:"+launched.getString("testKey","");
        if(Boolean.TRUE.equals(loaded))getPreferences(0).edit().putBoolean(verified,true).apply();
        else if(Boolean.FALSE.equals(loaded))getPreferences(0).edit().remove(verified).apply();
        refreshTestStatus();
        msg(Boolean.TRUE.equals(loaded)?"Juego cargado en prueba local; falta ES-DE":loaded==null?"Prueba sin confirmar":"No confirmado");
    }
    @Override protected void onResume(){
        super.onResume();
        Bundle launched=pendingLaunchWizard;
        if(launched==null||(launchDialog!=null&&launchDialog.isShowing()))return;
        if(!matchesLaunch(launched)){pendingLaunchWizard=null;refreshTestStatus();return;}
        launchDialog=new AlertDialog.Builder(this).setTitle("¿Arrancó el juego?")
            .setMessage("Abrir el emulador no basta. Confirma solo si viste el juego cargado. La prueba definitiva es desde ES-DE.\n\n"+launched.getString("romDisplay",""))
            .setPositiveButton("Sí, cargó",(d,w)->finishLaunch(launched,true))
            .setNegativeButton("No / solo menú",(d,w)->finishLaunch(launched,false))
            .setOnCancelListener(d->finishLaunch(launched,null)).create();
        launchDialog.setOnDismissListener(d->launchDialog=null);launchDialog.show();
    }
    private void editPage(){
        heading("Editar configuración","Elige qué quieres modificar. Guarda al terminar.");
        Config.Report report=work.validate();
        LinearLayout review=card(body);
        String pending=report.errors.size()==1?"1 error por corregir":report.errors.size()+" errores por corregir";
        review.addView(text(report.ok()?"XML válidos · "+report.systems+" sistemas":pending,17,report.ok()?TEAL:GOLD,true));
        saveControls(review,report);
        button(review,"Revisar errores y avisos",GOLD,this::validationMenu);
        button(review,"Elegir novedades de GitLab",TEAL,()->currentCatalog(false));
        button(review,"Historial oficial de Android",PINK,()->historyPage(new OfficialHistory(),1));
        button(review,"Comparar con originales ES-DE",TEAL,this::completeOfficial);
        button(body,"Añadir emuladores y núcleos",TEAL,this::quickMenu);
        button(body,"Añadir consola",TEAL,this::newSystem);
        button(body,"Ver mis consolas y sus emuladores",TEAL,this::manageSystems);
        button(body,"Reglas de emuladores",PINK,this::rulesMenu);
        button(body,"Editar archivos XML",PINK,this::xmlMenu);
        button(body,"Herramientas",GOLD,this::toolsMenu);
    }
    private void rulesMenu(){new AlertDialog.Builder(this).setTitle("Reglas de emuladores").setItems(new String[]{"Buscar y editar","Nueva regla manual"},(d,w)->{if(w==0)catalogSearch();else newRule();}).setNegativeButton("Cancelar",null).show();}
    private void xmlMenu(){new AlertDialog.Builder(this).setTitle("Editar archivo").setItems(new String[]{"es_find_rules.xml","es_systems.xml"},(d,w)->rawEdit(w==0)).setNegativeButton("Cancelar",null).show();}
    private void toolsMenu(){
        new AlertDialog.Builder(this).setTitle("Herramientas").setItems(new String[]{"Validar XML","Limpiar bloques vacíos","Modo de RetroArch (SAF o normal)","Completar desde el catálogo oficial"},(d,w)->{
            if(w==0)validationMenu();
            else if(w==1)try{int n=work.emptySystems();if(n==0){msg("No hay bloques vacíos");return;}confirm("Limpiar XML","Se eliminarán "+n+" bloques completamente vacíos.",()->{try{draft(work.cleanEmptySystems(),"XML limpiado");render("Editar");}catch(Exception e){error(e);}});}catch(Exception e){error(e);}
            else if(w==3)completeOfficial();
            else new AlertDialog.Builder(this).setTitle("Modo RetroArch").setItems(new String[]{"SAF","Normal"},(d2,i)->confirm("Cambiar modo","Solo se adaptarán los valores ROM de RetroArch.",()->{try{draft(work.profile(i==0),"Modo RetroArch actualizado");render("Editar");}catch(Exception e){error(e);}})).setNegativeButton("Cancelar",null).show();
        }).setNegativeButton("Cancelar",null).show();
    }
    private void validationMenu(){
        Config source=work;
        Config.Report report=source.validate();
        AlertDialog.Builder dialog=new AlertDialog.Builder(this)
            .setPositiveButton("Editar sistemas",(d,w)->rawEdit(false,firstErrorLine(false)))
            .setNeutralButton("Editar reglas",(d,w)->rawEdit(true,firstErrorLine(true))).setNegativeButton("Cerrar",null);
        if(report.ok()){
            dialog.setTitle("Validación de los XML").setMessage(report.detail()).show();
            return;
        }
        List<String> rows=new ArrayList<>();
        for(Config.Problem problem:report.problems)rows.add(problem.title());
        rows.add("Ver informe completo y avisos");
        dialog.setTitle("Reparación guiada · elige un error").setItems(rows.toArray(new String[0]),(d,i)->{
            if(work!=source){validationMenu();return;}
            if(i==report.problems.size()){info("Validación de los XML",report.detail());return;}
            Config.Problem problem=report.problems.get(i);
            try{
                if(problem.opensCommand()){
                    String row=source.commandsFor(problem.system).get(problem.index);
                    editCommand(problem.system,problem.index,row);
                }else rawEdit(problem.rules,problem.line(source),problem.title());
            }catch(Exception e){error(e);}
        }).show();
    }
    private int firstErrorLine(boolean rules){
        Config.Report report=work.validateDocument(rules);
        return report.problems.isEmpty()?1:report.problems.get(0).line(work);
    }
    private void completeOfficial(){
        try{
            Config official=new Config(Config.read(getAssets().open("catalog/es_find_rules.xml")),Config.read(getAssets().open("catalog/es_systems.xml")));
            Config.Merge completed=work.completeOfficial(official);
            boolean unchanged=storage.same(work,completed.config);
            String diff=work.officialDiff(completed.config,official);
            render("Comparar");scroll.removeView(body);root.removeView(scroll);body.removeAllViews();body.setPadding(dp(10),dp(6),dp(10),dp(6));
            root.addView(body,new LinearLayout.LayoutParams(-1,0,1));heading("Comparar con ES-DE",completed.summary()+"\n+ Añadido · ~ Completado · - Retirado · = Conservado");
            // Render individual rows, never put a complete large XML or diff into one TextView.
            body.addView(text("Compara con el catálogo oficial incluido. No se sustituye ningún comando personalizado.",14,MUTED,false));
            if(!unchanged)button(body,"Aplicar cambios oficiales",TEAL,()->confirm("Completar catálogo oficial",completed.summary()+"\nSe conservará una copia del borrador anterior.",()->{
                try{storage.snapshot(work);if(completed.config.validate().ok())draft(completed.config,"Originales oficiales añadidos");else{saveLocal("draft.zip",completed.config);work=completed.config;activeSource="Originales añadidos · pendiente de reparar";}render("Editar");}catch(Exception e){error(e);}
            }));
            if(unchanged)body.addView(text("No hay originales pendientes de añadir.",14,TEAL,false));
            button(body,"Cancelar",MUTED,()->navigate("Editar"));
            ListView changes=new ListView(this);String[] lines=diff.split("\n");
            changes.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,lines){
                @Override public View getView(int i,View recycled,ViewGroup parent){String line=getItem(i);TextView row=recycled instanceof TextView?(TextView)recycled:text("",13,MUTED,false);row.setText(line);row.setTextColor(line.startsWith("+")?TEAL:line.startsWith("~")?GOLD:line.startsWith("-")?PINK:MUTED);row.setPadding(0,dp(5),0,dp(5));return row;}
            });
            body.addView(changes,new LinearLayout.LayoutParams(-1,0,1));
        }catch(Exception e){error(e);}
    }
    private void rawEdit(boolean rules){rawEdit(rules,1);}
    private void rawEdit(boolean rules,int line){rawEdit(rules,line,null);}
    private void rawEdit(boolean rules,int line,String problem){
        render("Editar XML");
        scroll.removeView(body);root.removeView(scroll);body.removeAllViews();body.setPadding(dp(10),dp(6),dp(10),dp(6));
        root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        String initial=rules?work.rules:work.systems;
        XmlPages chunks=new XmlPages(initial);
        body.addView(text(rules?Config.RULES:Config.SYSTEMS,18,TEAL,true));
        if(problem!=null)body.addView(text("Línea "+line+" · "+problem,13,GOLD,false));
        body.addView(text("Desliza todo el XML. Toca una parte del texto para editarla.",12,MUTED,false));
        ListView list=new ListView(this);list.setDividerHeight(dp(1));list.setSaveEnabled(false);
        BaseAdapter adapter=new BaseAdapter(){
            public int getCount(){return chunks.size();}
            public Object getItem(int i){return chunks.page(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View recycled,ViewGroup parent){
                TextView v=recycled instanceof TextView?(TextView)recycled:text("",13,TEXT,false);
                v.setTypeface(Typeface.MONOSPACE);v.setText(chunks.page(i));v.setPadding(dp(6),dp(3),dp(6),dp(3));return v;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent,v,pos,id)->editXmlChunk(chunks,pos,adapter,list));
        body.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout actions=new LinearLayout(this);actions.setOrientation(0);body.addView(actions);
        LinearLayout left=new LinearLayout(this),right=new LinearLayout(this),center=new LinearLayout(this);
        actions.addView(left,new LinearLayout.LayoutParams(0,-2,1));actions.addView(center,new LinearLayout.LayoutParams(0,-2,1));actions.addView(right,new LinearLayout.LayoutParams(0,-2,1));
        button(left,"Cancelar",MUTED,()->navigate("Editar"));
        button(center,"Buscar",GOLD,()->{
            EditText input=new EditText(this);input.setSingleLine(true);input.setHint("Texto o número de línea");
            new AlertDialog.Builder(this).setTitle("Buscar en XML").setView(input).setNegativeButton("Cancelar",null).setPositiveButton("Buscar",(d,w)->{
                String term=input.getText().toString().trim();if(term.isEmpty())return;
                try{int n=Integer.parseInt(term);if(n>0){list.setSelection(chunks.chunkForLine(n));return;}}catch(NumberFormatException ignored){}
                int i=chunks.find(term);if(i<0)msg("No se encontró el texto");else list.setSelection(i);
            }).show();
        });
        button(right,"Aceptar cambios",TEAL,()->{try{acceptRaw(rules,chunks.join());}catch(Exception e){error(e);}});
        editGuard=()->!initial.equals(chunks.join());
        if(line>1)list.setSelection(chunks.chunkForLine(line));
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    private void editXmlChunk(XmlPages chunks,int pos,BaseAdapter adapter,ListView list){
        EditText ed=new EditText(this);ed.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        ed.setTypeface(Typeface.MONOSPACE);ed.setTextSize(13);ed.setGravity(Gravity.TOP|Gravity.START);ed.setMaxLines(12);ed.setMinLines(4);
        ed.setSaveEnabled(false);ed.setText(chunks.page(pos));ed.setSelection(0);
        ed.setFilters(new android.text.InputFilter[]{(src,start,end,dest,dstart,dend)->{
            if(dest.length()-(dend-dstart)+(end-start)>64000){msg("Pega un fragmento inferior a 64.000 caracteres o abre el XML completo como archivo.");return dest.subSequence(dstart,dend);}
            return null;
        }});
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Editar texto XML").setView(ed).setNegativeButton("Cancelar",null).setPositiveButton("Aplicar texto",null).create();
        dialog.show();dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            String replacement=ed.getText().toString();
            if(chunks.join().length()-chunks.page(pos).length()+replacement.length()>Config.LIMIT){msg("XML demasiado grande");return;}
            chunks.replace(pos,replacement);adapter.notifyDataSetChanged();list.setSelection(pos);dialog.dismiss();
        });
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    private void catalogSearch(){try{
        Map<String,List<String>> rules=work.emulatorEntries();EditText q=new EditText(this);q.setHint("Nombre o paquete");new AlertDialog.Builder(this).setTitle("Buscar emulador").setView(q).setPositiveButton("Buscar",(d,w)->{List<String> ids=new ArrayList<>();String f=q.getText().toString().toLowerCase(Locale.ROOT);for(Map.Entry<String,List<String>> e:rules.entrySet())if((e.getKey()+" "+e.getValue()).toLowerCase(Locale.ROOT).contains(f))ids.add(e.getKey());if(ids.isEmpty()){msg("Sin resultados");return;}new AlertDialog.Builder(this).setTitle("Reglas encontradas").setItems(ids.toArray(new String[0]),(d2,w2)->{try{String k=ids.get(w2);editRule(k,rules.get(k));}catch(Exception e){error(e);}}).show();}).setNegativeButton("Cancelar",null).show();
    }catch(Exception e){error(e);}}
    private void editRule(String id,List<String> entries){
        render("Regla");body.removeAllViews();heading(id,"Una actividad por línea. Se respeta el orden de búsqueda de ES-DE.");
        EditText ed=field(body,"Paquete/actividad",String.join("\n",entries),true);
        button(body,"Aceptar cambios de regla",TEAL,()->{try{draft(work.replaceEntries(id,Arrays.asList(ed.getText().toString().split("\n"))),"Regla editada");render("Editar");}catch(Exception e){error(e);}});
        button(body,"Eliminar regla no utilizada",PINK,()->confirm("Eliminar regla","Solo se permite si ningún comando de esta configuración la usa. No se desinstala ninguna aplicación.",()->{try{draft(work.removeRule(id),"Regla eliminada");render("Editar");}catch(Exception e){error(e);}}));
        button(body,"Ver comandos que la usan",PINK,()->{try{info(id,String.join("\n\n",work.commandRows(id)));}catch(Exception e){error(e);}});
        String initial=String.join("\n",entries);editGuard=()->!initial.equals(ed.getText().toString());button(body,"Cancelar",MUTED,()->navigate("Editar"));
    }
    private void systemEditor(){try{
        List<String> systems=work.systemLabels();new AlertDialog.Builder(this).setTitle("Elige consola").setItems(systems.toArray(new String[0]),(d,w)->{
            String sy=Config.systemId(systems.get(w));try{List<String> cmds=work.commandsFor(sy);new AlertDialog.Builder(this).setTitle(sy+" · comandos").setItems(cmds.toArray(new String[0]),(d2,i)->editCommand(sy,i,cmds.get(i))).setNegativeButton("Cancelar",null).show();}catch(Exception e){error(e);}
        }).setNegativeButton("Cancelar",null).show();
    }catch(Exception e){error(e);}}
    private void repairCommand(Config source,String system,int index,String label,Config.Suggestion proposal){
        try{
            if(work!=source)throw new IOException("La configuración ha cambiado. Vuelve a abrir el error.");
            Config next=source.replaceCommand(system,index,label,proposal.command,false);
            if(next==source)return;
            Config.Report report=next.validate();
            // The repair is limited to this command. Do not clean unrelated blank blocks.
            storage.snapshot(source);
            saveLocal("draft.zip",next);
            work=next;activeSource="Comando reparado";
            render("Editar");
            if(report.ok())msg("Comando reparado. Pulsa Guardar cambios para aplicarlo a ES-DE.");
            else validationMenu();
        }catch(Exception e){error(e);}
    }

    private void editCommand(String system,int index,String row){
        Config source=work;
        int nl=row.indexOf('\n');
        String originalLabel=row.substring(0,nl),raw=row.substring(nl+1);
        render("Comando");body.removeAllViews();
        heading("EDITAR COMANDO",system+" · comando "+(index+1)+(originalLabel.isEmpty()?"":" · "+originalLabel));
        TextView warning=text("",15,GOLD,true);
        warning.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(warning);
        LinearLayout proposal=card(body);
        EditText label=field(body,"Etiqueta",originalLabel,false);
        EditText cmd=field(body,"Comando",raw,true);
        Config.MissingPercent initial=Config.missingPercent(raw);
        if(initial!=null||raw.trim().isEmpty()){
            Config.Suggestion suggestion=null;
            try{suggestion=source.suggestCommand(system,index,includedCatalog());}
            catch(Exception unavailable){/* The exact error and manual editor remain available offline. */}
            if(suggestion==null){
                proposal.addView(text("No hay una corrección segura para esta alternativa. Puedes editarla a mano.",13,GOLD,false));
            }else{
                Config.Suggestion proposed=suggestion;
                proposal.addView(text("Corrección propuesta",16,TEAL,true));
                proposal.addView(text(proposed.explanation,14,MUTED,false));
                TextView example=text(proposed.command,13,TEXT,false);
                if(initial!=null){
                    android.text.SpannableString preview=new android.text.SpannableString(proposed.command);
                    preview.setSpan(new android.text.style.BackgroundColorSpan(TEAL),initial.offset,initial.offset+1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    preview.setSpan(new android.text.style.ForegroundColorSpan(BG),initial.offset,initial.offset+1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    example.setText(preview);
                }
                example.setTextIsSelectable(true);
                proposal.addView(example);
                proposal.addView(text("Solo se corregirá este comando en el borrador.",13,MUTED,false));
                button(proposal,"Reparar",TEAL,()->{
                    if(!originalLabel.contentEquals(label.getText())||!raw.contentEquals(cmd.getText())){
                        msg("Conservamos tu edición manual. Revisa el comando antes de aceptarlo.");return;
                    }
                    repairCommand(source,system,index,originalLabel,proposed);
                });
            }
        }
        android.text.style.UnderlineSpan mark=new android.text.style.UnderlineSpan();
        Runnable refresh=()->{
            android.text.Editable editable=cmd.getText();
            editable.removeSpan(mark);
            String current=editable.toString();
            Config.MissingPercent issue=Config.missingPercent(current);
            boolean empty=current.trim().isEmpty();
            warning.setVisibility(empty||issue!=null?View.VISIBLE:View.GONE);
            warning.setText(empty?"Falta el comando de lanzamiento.":issue==null?"":issue.message);
            if(issue!=null)editable.setSpan(mark,issue.start,issue.offset,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            boolean unchanged=raw.equals(current)&&originalLabel.contentEquals(label.getText());
            proposal.setVisibility(unchanged&&proposal.getChildCount()>0?View.VISIBLE:View.GONE);
        };
        android.text.TextWatcher watcher=new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int st,int count,int after){}
            public void onTextChanged(CharSequence t,int st,int before,int count){}
            public void afterTextChanged(android.text.Editable t){refresh.run();}
        };
        cmd.addTextChangedListener(watcher);label.addTextChangedListener(watcher);
        refresh.run();
        if(initial!=null)cmd.setSelection(initial.offset);
        button(body,"Aceptar cambios",TEAL,()->applyCommand(source,system,index,label.getText().toString(),cmd.getText().toString(),false));
        button(body,"Eliminar este comando",PINK,()->confirm("Eliminar alternativa","Se elimina solo este comando del borrador; no el sistema ni las ROM.",()->applyCommand(source,system,index,"","",true)));
        editGuard=()->!row.substring(0,nl).equals(label.getText().toString())||!row.substring(nl+1).equals(cmd.getText().toString());button(body,"Cancelar",MUTED,()->navigate("Editar"));
    }
    private void applyCommand(Config source,String system,int index,String label,String command,boolean remove){
        try{
            if(source!=work)throw new IOException("El borrador ha cambiado. Vuelve a abrir el comando.");
            Config next=source.replaceCommand(system,index,label,command,remove);
            Config.Report report=next.validate();
            if(next==source&&!report.ok()){msg("Corrige el comando para continuar.");return;}
            if(report.ok()){
                draft(next,remove?"Alternativa eliminada":"Comando editado");
                render("Editar");
                return;
            }
            String pending=report.errors.size()==1?"Queda 1 error.":"Quedan "+report.errors.size()+" errores.";
            confirm("Guardar corrección parcial",pending+" Solo se actualizará el borrador local. Continúa la reparación antes de guardar en ES-DE.",()->{
                try{
                    if(source!=work)throw new IOException("El borrador ha cambiado. Revisa los errores pendientes.");
                    saveLocal("draft.zip",next);
                    work=next;activeSource="Borrador pendiente de corregir";
                    render("Editar");validationMenu();
                }catch(Exception e){error(e);}
            });
        }catch(Exception e){error(e);}
    }
    private void newRule(){
        render("Regla");body.removeAllViews();heading("NUEVA REGLA","Para configuraciones manuales o emuladores aún no instalados.");
        EditText id=field(body,"Identificador de emulador","",false),en=field(body,"Paquete/actividad · uno por línea","",true);
        button(body,"Crear regla",TEAL,()->{try{draft(work.createRule(id.getText().toString().trim(),Arrays.asList(en.getText().toString().split("\n"))),"Regla creada");render("Editar");}catch(Exception e){error(e);}});
        editGuard=()->id.length()>0||en.length()>0;button(body,"Cancelar",MUTED,()->navigate("Editar"));
    }
    private Config includedCatalog() throws Exception {
        return new Config(Config.read(getAssets().open("catalog/es_find_rules.xml")),
                          Config.read(getAssets().open("catalog/es_systems.xml")));
    }

    private void quickMenu() {
        new AlertDialog.Builder(this).setTitle("Añadir sin escribir XML")
            .setItems(new String[]{"Comparar con GitLab · actualizado","Historial oficial de Android",
                "Comparar sin conexión","Reutilizar un emulador o núcleo","Nuevo núcleo de RetroArch",
                "Detectar una app instalada","Copiar un sistema completo","Añadir emulador a mano"},(d,w)->{
                switch(w) {
                    case 0: currentCatalog(false); break;
                    case 1: historyPage(new OfficialHistory(),1); break;
                    case 2: currentCatalog(true); break;
                    case 3: reuseCommand(); break;
                    case 4: coreForm(); break;
                    case 5: navigate("Detectar"); break;
                    case 6: copySystem(); break;
                    case 7: manualEmulator(); break;
                }
            }).setNegativeButton("Cancelar",null).show();
    }

    private void currentCatalog(boolean offline) {
        Config before=work;
        async("Buscando novedades",()->{
            Config catalog;
            if(offline) catalog=includedCatalog();
            else {
                OfficialHistory history=new OfficialHistory();
                List<OfficialHistory.Revision> rows=history.page(1);
                if(rows.isEmpty()) throw new IOException("GitLab no devolvió revisiones. Puedes comparar sin conexión.");
                catalog=history.read(rows.get(0).id);
            }
            Additions plan=new Additions(before,catalog);
            plan.compare(null,false);
            return plan;
        },plan->review(plan,offline?"Catálogo incluido":"ES-DE Android · GitLab",true,null));
    }

    private void historyPage(OfficialHistory history,int page) {
        async("Leyendo historial de GitLab",()->history.page(page),rows->{
            if(rows.isEmpty()){info("Historial","Has llegado al final del historial disponible.");return;}
            List<String> titles=new ArrayList<>();
            for(OfficialHistory.Revision rev:rows) titles.add(rev.title);
            AlertDialog.Builder menu=new AlertDialog.Builder(this).setTitle("ES-DE Android · página "+page)
                .setItems(titles.toArray(new String[0]),(d,w)->revision(history,page,rows,w))
                .setNegativeButton("Cerrar",null);
            if(page>1) menu.setNeutralButton("Más recientes",(d,w)->historyPage(history,page-1));
            if(rows.size()==OfficialHistory.SIZE) menu.setPositiveButton("Más antiguas",(d,w)->historyPage(history,page+1));
            menu.show();
        });
    }

    private void revision(OfficialHistory history,int page,List<OfficialHistory.Revision> rows,int index) {
        OfficialHistory.Revision rev=rows.get(index);
        Config before=work;
        Runnable older=()->{
            if(index+1<rows.size()) revision(history,page,rows,index+1);
            else if(rows.size()==OfficialHistory.SIZE) historyPage(history,page+1);
            else info("Historial","Fin de las revisiones disponibles.");
        };
        async("Comparando "+rev.id.substring(0,8),()->{
            Additions plan=new Additions(before,history.read(rev.id));
            Config previous=null;
            if(!rev.parent.isEmpty()) {
                try { previous=history.read(rev.parent); }
                catch(IOException e) {
                    if(!"La fuente respondió HTTP 404".equals(e.getMessage())) throw e;
                    plan.protectedRows.add("No hay pareja de XML anterior. Se compara toda esta versión con el borrador.");
                }
            }
            plan.compare(previous,false);
            return plan;
        },plan->review(plan,rev.title+"\nVersión histórica. Puede incluir opciones retiradas.",true,older));
    }

    private void copySystem() {
        try {
            List<String> systems=work.systemLabels();
            searchableChoice("Copiar con todos sus emuladores",systems,i->duplicateSystem(Config.systemId(systems.get(i))));
        } catch(Exception e){error(e);}
    }

    private void reuseCommand() {
        Config before=work;
        async("Leyendo tus emuladores",()->new Additions(before,before).templates(),choices->{
            if(choices.isEmpty()){info("Emuladores","No hay comandos para reutilizar. Prueba el catálogo o el detector.");return;}
            List<String> labels=new ArrayList<>();
            for(Additions.Item i:choices) labels.add(i.label+" · "+i.system+"\n"+i.command);
            searchableChoice("Elige un comando de tu borrador",labels,n->{
                Additions.Item i=choices.get(n);
                async("Buscando destinos",()->{
                    Additions plan=new Additions(before,before);
                    plan.destinations(i.label,i.command);
                    return plan;
                },plan->review(plan,i.label+"\nSe copiarán los argumentos exactos. Comprueba las rutas y los formatos.",false,null));
            });
        });
    }

    private void detectedDestinations(String component) {
        final Config before=work;
        String id=ruleField.getText().toString().trim(),label=labelField.getText().toString().trim();
        String command=cmdField.getText().toString().trim();
        if(!id.equals(Config.firstRule(command)) || id.isEmpty()){msg("Elige un comando para esta actividad.");return;}
        async("Preparando destinos",()->{
            Config source=before;
            if(!before.exclusiveRule(id,component))
                source=before.createRule(id,Collections.singletonList(component));
            Additions plan=new Additions(before,source);
            plan.destinations(label,command);
            return plan;
        },plan->review(plan,label+"\n"+component+"\nPrueba la compatibilidad en cada sistema.",false,null));
    }

    private void manualEmulator() {
        render("Comando");
        heading("Añadir a mano","No hace falta instalar la app. Introduce su actividad Android o elige una regla guardada.");
        Config before=work;
        EditText label=field(body,"Nombre visible en ES-DE","",false);
        EditText component=field(body,"Paquete/actividad Android","",false);
        component.setHint("com.ejemplo.app/.MainActivity");
        EditText id=field(body,"Regla (automática si se deja vacía)","",false);
        button(body,"Usar una regla existente",PINK,()->{
            try {
                List<String> keys=new ArrayList<>(before.emulatorEntries().keySet());
                if(keys.isEmpty()){msg("Aún no hay reglas. Escribe el paquete y la actividad.");return;}
                searchableChoice("Regla de emulador",keys,i->{
                    Runnable change=()->{id.setText(keys.get(i));component.setText("");};
                    if(component.length()>0) confirm("Usar regla guardada","Se usará su actividad en lugar de la que escribiste.",change);
                    else change.run();
                });
            } catch(Exception e){error(e);}
        });
        String[] names={"Abrir juego con SAF","Abrir mediante FileProvider","Abrir por ruta física","Solo abrir el menú"};
        String view="%ACTION%=android.intent.action.VIEW %DATA%=";
        String[] values={view+"%ROMSAF%",view+"%ROMPROVIDER%",view+"%ROM%","%ACTION%=android.intent.action.MAIN"};
        body.addView(text("Elige una plantilla o escribe los argumentos. Si pegas un comando completo se respetará su regla.",14,MUTED,false));
        EditText command=field(body,"Argumentos o comando completo",values[0],true);
        button(body,"Elegir plantilla",PINK,()->new AlertDialog.Builder(this).setTitle("Cómo abrir el juego")
            .setItems(names,(d,i)->{
                if(!Arrays.asList(values).contains(command.getText().toString()) && command.length()>0)
                    confirm("Cambiar plantilla","¿Sustituir el comando escrito?",()->command.setText(values[i]));
                else command.setText(values[i]);
            }).setNegativeButton("Cancelar",null).show());
        button(body,"Elegir uno o varios sistemas",TEAL,()->{
            String name=label.getText().toString().trim(),rule=id.getText().toString().trim();
            String activity=component.getText().toString().trim(),args=command.getText().toString().trim();
            if(args.isEmpty()){msg("Elige una plantilla o escribe el comando completo.");return;}
            async("Preparando comando",()->Additions.manual(before,name,rule,activity,args),
                plan->review(plan,name+"\nSelecciona los sistemas de destino. Comando sin probar.",false,null));
        });
        editGuard=()->label.length()>0 || component.length()>0 || id.length()>0 || !values[0].equals(command.getText().toString());
        button(body,"Cancelar",MUTED,()->navigate("Editar"));
    }

    private void coreForm() {
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);form.setPadding(dp(16),dp(12),dp(16),dp(12));
        EditText name=field(form,"Nombre visible","",false),file=field(form,"Archivo del núcleo instalado","",false);
        file.setHint("ejemplo_libretro_android.so");
        ScrollView container=new ScrollView(this);container.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Nuevo núcleo de RetroArch")
            .setView(container).setNegativeButton("Cancelar",null).setPositiveButton("Elegir sistemas",null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            Config before=work;
            String label=name.getText().toString().trim(),filename=file.getText().toString().trim();
            async("Preparando núcleo",()->{
                Additions plan=new Additions(before,includedCatalog());
                plan.core(label,filename);
                return plan;
            },plan->{dialog.dismiss();review(plan,label+"\nSelecciona los sistemas compatibles. El núcleo debe estar instalado.",false,null);});
        });
    }

    private void review(Additions plan,String title,boolean guided,Runnable older) {
        if(work!=plan.base || isDestroyed()) return;
        new Review(plan,title,older).open(guided);
    }

    private final class Review {
        final Additions plan;
        final String title;
        final Runnable older;
        final Set<Additions.Item> selected=new LinkedHashSet<>();
        Review(Additions plan,String title,Runnable older){this.plan=plan;this.title=title;this.older=older;}

        void open(boolean guided) {
            if(plan.items.isEmpty()) {
                AlertDialog.Builder end=new AlertDialog.Builder(MainActivity.this).setTitle("Sin novedades para añadir")
                    .setMessage(title+notes()).setNegativeButton("Cerrar",null);
                if(older!=null) end.setPositiveButton("Revisión anterior",(d,w)->older.run());
                end.show();
            } else if(guided) step(0);
            else list();
        }

        String notes() {
            if(plan.protectedRows.isEmpty()) return "";
            return "\n\nConservados sin cambios\n"+String.join("\n",plan.protectedRows);
        }

        void step(int index) {
            if(index==plan.items.size()){preview();return;}
            Additions.Item item=plan.items.get(index);
            LinearLayout panel=new LinearLayout(MainActivity.this);panel.setOrientation(1);
            panel.setPadding(dp(18),dp(10),dp(18),dp(10));
            panel.addView(text(title,13,MUTED,false));gap(panel,8);
            panel.addView(text(item.title(),17,TEAL,true));gap(panel,8);
            panel.addView(text(plan.describe(item),14,TEXT,false));
            if(selected.contains(item)) panel.addView(text("Marcado para añadir",14,GOLD,true));
            ScrollView wrap=new ScrollView(MainActivity.this);wrap.setBackgroundColor(BG);wrap.addView(panel);
            AlertDialog dialog=new AlertDialog.Builder(MainActivity.this)
                .setTitle((index+1)+" de "+plan.items.size()+" · "+selected.size()+" marcados")
                .setView(wrap).setNegativeButton("Omitir",(d,w)->{selected.remove(item);step(index+1);})
                .setPositiveButton("Añadir",(d,w)->{selected.add(item);step(index+1);})
                .setNeutralButton("Ver lista",(d,w)->list()).create();
            if(index>0) button(panel,"Volver al anterior",MUTED,()->{dialog.dismiss();step(index-1);});
            dialog.show();
        }

        void list() {
            LinearLayout panel=new LinearLayout(MainActivity.this);panel.setOrientation(1);
            EditText search=new EditText(MainActivity.this);search.setHint("Buscar sistema o emulador");search.setSingleLine(true);panel.addView(search);
            ListView list=new ListView(MainActivity.this);panel.addView(list,new LinearLayout.LayoutParams(-1,dp(280)));
            list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
            List<Additions.Item> visible=new ArrayList<>();
            ArrayAdapter<String> rows=new ArrayAdapter<>(MainActivity.this,android.R.layout.simple_list_item_multiple_choice,new ArrayList<String>());
            list.setAdapter(rows);
            Runnable update=()->{
                String term=search.getText().toString().toLowerCase(Locale.ROOT).trim();
                visible.clear();list.clearChoices();rows.setNotifyOnChange(false);rows.clear();
                for(Additions.Item item:plan.items) {
                    String row=item.title()+(item.entry.isEmpty()?"":"\n"+item.entry);
                    if(!item.system.isEmpty() && item.template==null) {
                        String full=plan.fullName(item.system);
                        if(!full.isEmpty()) row+="\n"+full;
                    }
                    if(row.toLowerCase(Locale.ROOT).contains(term)){visible.add(item);rows.add(row);}
                }
                rows.notifyDataSetChanged();
                for(int n=0;n<visible.size();n++) list.setItemChecked(n,selected.contains(visible.get(n)));
            };
            search.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence t,int st,int count,int after){}
                public void onTextChanged(CharSequence t,int st,int before,int count){update.run();}
                public void afterTextChanged(android.text.Editable t){}
            });
            list.setOnItemClickListener((p,v,n,id)->{
                if(list.isItemChecked(n)) selected.add(visible.get(n));else selected.remove(visible.get(n));
            });
            update.run();
            new AlertDialog.Builder(MainActivity.this).setTitle(title).setView(panel)
                .setPositiveButton("Revisar",(d,w)->preview()).setNeutralButton("Uno a uno",(d,w)->step(0))
                .setNegativeButton("Cancelar",null).show();
        }

        void preview() {
            StringBuilder s=new StringBuilder(title);
            for(Additions.Item item:selected) s.append("\n\n+ ").append(item.title()).append("\n").append(plan.describe(item));
            if(selected.isEmpty()) s.append("\n\nNo se ha seleccionado nada.");
            s.append(notes());
            AlertDialog.Builder dialog=new AlertDialog.Builder(MainActivity.this)
                .setTitle(selected.size()==1?"1 cambio seleccionado":selected.size()+" cambios seleccionados")
                .setNeutralButton("Cambiar",(d,w)->list()).setNegativeButton("Cancelar",null);
            if(selected.isEmpty()){
                if(older!=null)dialog.setPositiveButton("Revisión anterior",(d,w)->older.run());
                dialog.setMessage(s).show();
                return;
            }
            s.append("\n\nElige dónde guardar. Podrás confirmar la carpeta antes de escribir los XML.");
            LinearLayout options=new LinearLayout(MainActivity.this);
            options.setPadding(dp(16),0,dp(16),dp(8));
            AlertDialog preview=dialog.setMessage(s).setView(options)
                .setPositiveButton("Guardar en ES-DE",(d,w)->applySelection(true)).create();
            button(options,"Solo borrador local",MUTED,()->{preview.dismiss();applySelection(false);});
            preview.show();
        }

        private void applySelection(boolean saveNow){
            async("Comprobando selección",()->plan.apply(selected),next->{
                if(work!=plan.base || isDestroyed())return;
                storage.snapshot(work);
                saveLocal("draft.zip",next);
                work=next;activeSource="Selección de emuladores y sistemas";
                render("Editar");
                if(saveNow){requestSave();return;}
                msg("Solo guardado en RetroXML. ES-DE no ha cambiado.");
                if(older!=null)confirm("Historial","¿Revisar el cambio anterior?",older);
            });
        }
    }

    private void newSystem(){systemForm(null);}
    private void systemForm(String old){
        render("Sistema");body.removeAllViews();heading(old==null?"Añadir una consola":"Editar consola",old==null?"Primero indica el nombre y los formatos de tus juegos. Después podrás buscar la app que los abre.":"Cambia los datos que aparecen en ES-DE. Tus juegos y carpetas no se mueven.");
        if(old==null) {
            button(body,"Añadir consolas del catálogo ES-DE",TEAL,()->{
                Config before=work;
                Runnable load=()->async("Buscando sistemas",()->{
                    Additions plan=new Additions(before,includedCatalog());
                    plan.compare(null,true); return plan;
                },plan->review(plan,"Sistemas completos del catálogo incluido",false,null));
                if(editGuard.getAsBoolean()) confirm("Cambiar de método","Al aplicar el catálogo se descartará este formulario.",load);
                else load.run();
            });
            button(body,"Copiar una consola que ya tengo",PINK,()->{
                if(editGuard.getAsBoolean()) confirm("Cambiar de método","Al duplicar se descartará este formulario.",this::copySystem);
                else copySystem();
            });
            button(body,"Copiar consolas desde otra configuración",GOLD,()->{
                Runnable action=()->new AlertDialog.Builder(this).setTitle("Importar sistemas externos").setItems(new String[]{"Seleccionar ZIP con los dos XML","Seleccionar es_find_rules.xml y es_systems.xml"},(d,w)->{if(w==0)pick(IMPORT_SOURCE_ZIP,"application/zip");else{choosingSystemSource=true;infoPickExternalRules();}}).setNegativeButton("Cancelar",null).show();
                if(editGuard.getAsBoolean())confirm("Cambiar de método","Se descartará este formulario sin modificar los XML.",action);else action.run();
            });
        }
        String[] m={"","","",".zip .ZIP","",""};try{if(old!=null)m=work.systemMetadata(old);}catch(Exception ex){error(ex);return;}
        final String[] before=m;
        EditText full=field(body,"Nombre de la consola (por ejemplo, PlayStation 2)",m[1],false);
        EditText ex=field(body,"Formatos de los juegos (por ejemplo, .iso .chd)",m[3],false);
        LinearLayout quickActions=new LinearLayout(this);quickActions.setOrientation(1);body.addView(quickActions);
        LinearLayout options=new LinearLayout(this);options.setOrientation(1);
        button(body,"Más opciones (identificador, carpeta y tema)",MUTED,()->options.setVisibility(options.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));body.addView(options);options.setVisibility(old==null?View.GONE:View.VISIBLE);
        EditText id=field(options,"Identificador (automático si vacío)",m[0],false);
        EditText path=field(options,"Ruta ROM (automática si vacía)",m[2],false);
        EditText platform=field(options,"Plataforma de scraping",m[4],false),theme=field(options,"Tema",m[5],false);
        LinearLayout manual=old==null?card(body):null;
        if(manual!=null)manual.addView(text("Comando manual (opcional si vas a detectar)",14,GOLD,true));
        EditText label=old==null?field(manual,"Etiqueta del primer comando","",false):null;
        EditText command=old==null?field(manual,"Comando inicial (editable)","PLACEHOLDER %ROM%",true):null;
        if(old==null){
            button(body,"Usar plantilla de otro sistema",PINK,()->{try{List<String> l=work.systemLabels();new AlertDialog.Builder(this).setTitle("Copiar datos y primer comando").setItems(l.toArray(new String[0]),(d,w)->{try{String[] t=work.systemTemplate(Config.systemId(l.get(w)));full.setText(t[0]);ex.setText(t[1]);platform.setText(t[2]);theme.setText(t[3]);label.setText(t[4]);command.setText(t[5]);}catch(Exception e){error(e);}}).setNegativeButton("Cancelar",null).show();}catch(Exception e){error(e);}});
            button(manual,"Elegir regla existente",PINK,()->rulePicker(command));
        }
        java.util.function.Consumer<Boolean> save=detect->{try{
            String name=id.getText().toString().trim(),f=full.getText().toString().trim(),p=path.getText().toString().trim(),ext=ex.getText().toString().trim(),pl=platform.getText().toString().trim(),th=theme.getText().toString().trim();
            if(old==null&&name.isEmpty())name=java.text.Normalizer.normalize(f,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-").replaceAll("^-|-$","");
            Config next=old==null?work.createSystem(name,f,p,ext,pl,th,detect?"":label.getText().toString(),detect?"PLACEHOLDER %ROM%":command.getText().toString()):work.editSystem(old,name,f,p,ext,pl,th);
            draft(next,old==null?"Sistema creado":"Sistema editado");if(detect){preferredSystem=name;render("Detectar");}else render("Editar");
        }catch(Exception e){error(e);}};
        if(old==null)button(quickActions,"Crear consola y buscar la app que abre sus juegos",TEAL,()->{if(!command.getText().toString().equals("PLACEHOLDER %ROM%"))confirm("Detectar emulador","Se creará sin comando definitivo para añadir la actividad detectada.",()->save.accept(true));else save.accept(true);});
        button(body,old==null?"Crear consola":"Guardar datos de la consola",old==null?PINK:TEAL,()->{
            save.accept(false);
        });
        editGuard=()->!id.getText().toString().equals(before[0])||!full.getText().toString().equals(before[1])||!path.getText().toString().equals(before[2])||!ex.getText().toString().equals(before[3])||!platform.getText().toString().equals(before[4])||!theme.getText().toString().equals(before[5])||(old==null&&(!label.getText().toString().isEmpty()||!command.getText().toString().equals("PLACEHOLDER %ROM%")));
        button(body,"Cancelar",MUTED,()->navigate("Editar"));
    }
    private void rulePicker(EditText command){try{List<String> keys=new ArrayList<>(work.emulatorEntries().keySet());searchableChoice("Regla de emulador",keys,w->command.setText("%EMULATOR_"+keys.get(w)+"% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%"));}catch(Exception e){error(e);}}
    private void manageSystems(){
        try{
            List<String[]> details=work.systemDetails();
            if(details.isEmpty()){info("Sistemas","Todavía no hay sistemas en esta configuración.");return;}
            render("Editar");currentPage="Sistemas";body.removeAllViews();
            heading("Tus sistemas y consolas","Busca una consola por su nombre. Abre una para ver sus opciones y emuladores.");
            body.addView(text(details.size()+" consolas disponibles",13,MUTED,false));
            EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Buscar consola, nombre o identificador…");
            search.setTextColor(TEXT);search.setHintTextColor(MUTED);search.setPadding(dp(12),dp(10),dp(12),dp(10));search.setBackground(box(0xff101529,0xff3d4968,9));
            body.addView(search,new LinearLayout.LayoutParams(-1,-2));gap(body,8);
            ListView list=new ListView(this);list.setDivider(box(0xff35405e,0,1));list.setDividerHeight(dp(1));
            List<Integer> shown=new ArrayList<>();
            ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_2,new ArrayList<String>()){
                @Override public View getView(int position,View convert,ViewGroup parent){
                    LinearLayout row=convert instanceof LinearLayout?(LinearLayout)convert:new LinearLayout(MainActivity.this);
                    row.setOrientation(1);row.setPadding(dp(12),dp(10),dp(12),dp(10));
                    row.removeAllViews();
                    String[] meta=details.get(shown.get(position));
                    TextView name=text(meta[1].isEmpty()?meta[0]:meta[1],16,TEXT,true);
                    TextView sub=text(meta[0]+"   ·   "+meta[3]+"   ·   "+meta[6]+" emulador(es)",12,MUTED,false);
                    row.addView(name);row.addView(sub);
                    return row;
                }
            };
            list.setAdapter(adapter);
            Runnable filter=()->{
                String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);
                shown.clear();adapter.clear();
                for(int i=0;i<details.size();i++){
                    String[] m=details.get(i);
                    String hay=String.join(" ",m).toLowerCase(Locale.ROOT);
                    if(hay.contains(q)){shown.add(i);adapter.add(m[0]);}
                }
                adapter.notifyDataSetChanged();
            };
            search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence t,int st,int c,int a){}public void onTextChanged(CharSequence t,int st,int b,int c){filter.run();}public void afterTextChanged(android.text.Editable e){}});
            list.setOnItemClickListener((parent,v,pos,rowId)->{
                if(pos<0||pos>=shown.size())return;
                openSystemActions(details.get(shown.get(pos))[0]);
            });
            body.addView(list,new LinearLayout.LayoutParams(-1,0,1));
            button(body,"Volver a editar",MUTED,()->navigate("Editar"));
            filter.run();
        }catch(Exception e){error(e);}
    }
    private void openSystemActions(String id){showSystemDetails(id);}

    private void showSystemDetails(String id){
        try{
            String[] meta=work.systemMetadata(id);
            List<String> commands=work.commandsFor(id);
            List<String[]> emulators=work.emulatorsForSystem(id);
            String full=meta[1].isEmpty()?id:meta[1];
            render("DetalleSistema");body.removeAllViews();
            heading(full,"Detalles de esta consola · "+id);
            LinearLayout summary=card(body);
            summary.addView(text("Datos principales",16,TEAL,true));
            summary.addView(text("Carpeta de juegos: "+meta[2]+"\\nFormatos: "+meta[3]+"\\nPlataforma: "+(meta[4].isEmpty()?"No indicada":meta[4])+"\\nTema: "+(meta[5].isEmpty()?"No indicado":meta[5]),13,MUTED,false));
            button(summary,"Editar nombre y datos",TEAL,()->systemForm(id));

            LinearLayout xmlCard=card(body);
            xmlCard.addView(text("1. Fragmento XML de esta consola",17,TEAL,true));
            xmlCard.addView(text("Este es el bloque real de es_systems.xml que define el sistema seleccionado.",13,MUTED,false));
            TextView xml=text(work.systemXmlFragment(id),12,TEXT,false);
            xml.setTypeface(Typeface.MONOSPACE);xml.setTextIsSelectable(true);xml.setPadding(dp(10),dp(10),dp(10),dp(10));
            xml.setBackground(box(0xff101529,0xff3d4968,8));
            xmlCard.addView(xml,new LinearLayout.LayoutParams(-1,-2));
            button(xmlCard,"Editar este fragmento XML",PINK,()->editSystemXmlFragment(id));

            LinearLayout emulatorCard=card(body);
            emulatorCard.addView(text("2. Emuladores asociados",17,TEAL,true));
            emulatorCard.addView(text("Son las reglas que aparecen en los comandos de esta consola.",13,MUTED,false));
            if(emulators.isEmpty())emulatorCard.addView(text("No hay emuladores asociados todavía.",14,GOLD,false));
            for(String[] emulator:emulators){
                LinearLayout item=card(emulatorCard);
                item.addView(text(emulator[0],15,TEXT,true));
                item.addView(text(emulator[1],12,MUTED,false));
            }
            button(emulatorCard,"Ver y editar opciones de apertura",TEAL,()->commandsForSystem(id));
            button(emulatorCard,"Añadir otro emulador",PINK,()->manualCommand(id));

            LinearLayout commandsCard=card(body);
            commandsCard.addView(text("3. Opciones para abrir los juegos",17,TEAL,true));
            if(commands.isEmpty())commandsCard.addView(text("Esta consola todavía no tiene comandos de apertura.",14,GOLD,false));
            for(int i=0;i<commands.size();i++){
                String row=commands.get(i);int nl=row.indexOf('\n');
                String label=nl<0?"Sin etiqueta":row.substring(0,nl);
                String command=nl<0?row:row.substring(nl+1);
                LinearLayout item=card(commandsCard);
                item.addView(text(label.isEmpty()?"Opción "+(i+1):label,14,TEXT,true));
                TextView commandText=text(command,12,MUTED,false);commandText.setTypeface(Typeface.MONOSPACE);commandText.setTextIsSelectable(true);item.addView(commandText);
                final int index=i;button(item,"Editar esta opción",TEAL,()->editCommand(id,index,row));
            }

            button(body,"Detectar una app para esta consola",GOLD,()->{preferredSystem=id;render("Detectar");});
            button(body,"Duplicar consola completa",MUTED,()->duplicateSystem(id));
            button(body,"Eliminar consola",PINK,()->confirm("Eliminar consola","Se quitará de la configuración ES-DE. No se borrarán juegos, carpetas ni archivos.",()->{try{draft(work.removeSystem(id),"Sistema eliminado del borrador");render("Editar");}catch(Exception e){error(e);}}));
            saveControls(card(body),work.validate());
            button(body,"Volver a mis consolas",MUTED,()->manageSystems());
        }catch(Exception e){error(e);}
    }

    private void editSystemXmlFragment(String id){
        try{
            String original=work.systemXmlFragment(id);
            EditText editor=new EditText(this);
            editor.setText(original);editor.setTextSize(13);editor.setTypeface(Typeface.MONOSPACE);
            editor.setGravity(Gravity.TOP|Gravity.START);editor.setMinLines(10);editor.setMaxLines(22);
            editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            editor.setFilters(new android.text.InputFilter[]{(source,start,end,dest,dstart,dend)->{
                if(dest.length()-(dend-dstart)+(end-start)>Config.LIMIT){msg("El fragmento supera el tamaño permitido.");return dest.subSequence(dstart,dend);}
                return null;
            }});
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Editar XML · "+id).setView(editor)
                .setNegativeButton("Cancelar",null).setPositiveButton("Validar y guardar",null).create();
            dialog.show();
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
                try{
                    Config updated=work.replaceSystemXmlFragment(id,editor.getText().toString());
                    if(updated==work){dialog.dismiss();return;}
                    storage.snapshot(work);draft(updated,"Fragmento XML de "+id+" editado");
                    dialog.dismiss();showSystemDetails(id);msg("Fragmento XML validado y guardado en el borrador.");
                }catch(Exception e){error(e);}
            });
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }catch(Exception e){error(e);}
    }

    private void duplicateSystem(String old){
        render("Sistema");body.removeAllViews();heading("DUPLICAR SISTEMA",old+" · copia todas las extensiones y comandos, sin copiar ROMs.");
        EditText id=field(body,"Nuevo identificador",old+"-copia",false),full=field(body,"Nuevo nombre visible",old+" copia",false);
        button(body,"Duplicar al borrador",TEAL,()->{try{draft(work.duplicateSystem(old,id.getText().toString().trim(),full.getText().toString().trim()),"Sistema duplicado");render("Editar");}catch(Exception e){error(e);}});
        editGuard=()->true;button(body,"Cancelar",MUTED,()->navigate("Editar"));
    }
    private void commandsForSystem(String sy){try{List<String> rows=work.commandsFor(sy);new AlertDialog.Builder(this).setTitle(sy+" · comandos").setItems(rows.toArray(new String[0]),(d,w)->editCommand(sy,w,rows.get(w))).setNegativeButton("Cancelar",null).show();}catch(Exception e){error(e);}}
    private void manualCommand(String system){
        render("Comando");body.removeAllViews();heading("NUEVO COMANDO MANUAL",system);
        EditText label=field(body,"Etiqueta","",false),cmd=field(body,"Comando ES-DE","",true);
        button(body,"Elegir regla existente",PINK,()->rulePicker(cmd));
        button(body,"Añadir comando",TEAL,()->{try{draft(work.addManualCommand(system,label.getText().toString().trim(),cmd.getText().toString().trim()),"Nuevo comando manual");render("Editar");}catch(Exception e){error(e);}});
        editGuard=()->label.length()>0||cmd.length()>0;button(body,"Cancelar",MUTED,()->navigate("Editar"));
    }
    private void backupPage(){
        heading("Copias de seguridad","Antes de guardar se crea una copia automática.");
        button(body,"Crear copia",TEAL,()->async("Creando copia",()->storage.snapshot(work),f->{msg("Copia guardada");render("Copias");}));
        button(body,"Abrir copia ZIP",PINK,()->pick(IMPORT,"application/zip"));
        if(storage.pending())button(body,"Recuperar escritura interrumpida",GOLD,this::recover);
        File[] files=storage.list();
        if(files.length==0)body.addView(text("Aún no tienes copias.",14,MUTED,false));
        Map<String,String> labels=Storage.backupLabels(files);
        for(File f:files){button(body,labels.get(f.getName()),MUTED,()->new AlertDialog.Builder(this).setTitle("Copia de seguridad").setItems(new String[]{"Restaurar copia","Guardar ZIP"},(d,w)->{if(w==0)restoreBackup(f);else exportBackup(f);}).setNegativeButton("Cancelar",null).show());}
    }
    private void restoreBackup(File selected){
        // A locally created backup can be a faithful copy of broken XML. Validate the ZIP
        // structure first, then offer a separate local repair path without weakening normal import.
        async("Leyendo copia",()->Storage.readZipUnchecked(new ByteArrayInputStream(storage.exportBytes(selected.getName()))),copy->{
            Config.Report report=copy.validate();
            if(report.ok()){
                confirm("Restaurar copia","Copia: "+selected.getName()+"\n\nSe conservará una copia del borrador anterior y se cargará esta configuración como borrador. Los XML de ES-DE no cambian hasta guardar.\n\n"+report.summary(),()->applyBackup(copy,true));
            }else{
                int count=Math.min(8,report.errors.size());String details=String.join("\n",report.errors.subList(0,count));
                if(details.length()>1800)details=details.substring(0,1800)+"…";
                if(report.errors.size()>count)details+="\nHay más errores. Consulta Editar → Herramientas → Validar XML.";
                new AlertDialog.Builder(this).setTitle("Abrir copia para reparar")
                    .setMessage("Copia: "+selected.getName()+"\n\nLa copia contiene errores en los XML. Puedes abrirla tal cual para corregirlos. Se hará una copia exacta del borrador actual. No podrás aplicar los XML a ES-DE hasta que ambos sean válidos.\n\n"+details)
                    .setPositiveButton("Abrir para reparar",(d,w)->applyBackup(copy,false)).setNegativeButton("Cancelar",null).show();
            }
        });
    }
    private void applyBackup(Config copy,boolean valid){
        try{
            storage.snapshot(work);
            if(valid){draft(copy,"Copia restaurada");render("Inicio");}
            else{saveLocal("draft.zip",copy);work=copy;activeSource="Copia recuperada · pendiente de reparar";render("Editar");msg("Corrige los XML antes de guardar en ES-DE.");}
        }catch(Exception e){error(e);}
    }
    static boolean sameGrantedDocumentUri(Uri granted,Uri requested){
        if(granted==null||requested==null)return false;
        if(granted.equals(requested))return true;
        try{return Storage.sameDocument(granted,requested);}catch(RuntimeException ignored){return false;}
    }
    static int persistableModeFlags(int resultFlags){
        return resultFlags&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
    }
    private boolean hasPersistedWritePermission(Uri uri){
        if(uri==null)return false;
        for(android.content.UriPermission permission:getContentResolver().getPersistedUriPermissions())
            if(sameGrantedDocumentUri(permission.getUri(),uri)&&permission.isReadPermission()&&permission.isWritePermission())return true;
        return false;
    }
    private boolean hasSelectedOriginals(){return selectedRulesUri!=null&&selectedSystemsUri!=null;}
    private boolean selectedOriginalsWritable(){return hasPersistedWritePermission(selectedRulesUri)&&hasPersistedWritePermission(selectedSystemsUri);}
    private void persistDocumentGrant(Uri uri,Intent data){
        // ACTION_OPEN_DOCUMENT may return the granted READ/WRITE bits without echoing
        // FLAG_GRANT_PERSISTABLE_URI_PERMISSION. The resolver is the authority on whether
        // the grant can actually be persisted, so attempt it and handle providers that refuse.
        int flags=persistableModeFlags(data.getFlags());
        if(flags!=0)try{getContentResolver().takePersistableUriPermission(uri,flags);}
        catch(RuntimeException ignored){/* Non-persistable providers remain a local-draft fallback. */}
    }
    private String selectedDocumentName(Uri uri,String fallback){
        try(Cursor cursor=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(cursor!=null&&cursor.moveToFirst()){String name=cursor.getString(0);if(name!=null&&!name.trim().isEmpty())return name;}
        }catch(Exception ignored){}
        return fallback;
    }
    private void clearSelectedOriginals(){
        selectedRulesUri=null;selectedSystemsUri=null;
        getPreferences(0).edit().remove("selectedRulesUri").remove("selectedSystemsUri").remove("selectedOriginalsLabel").commit();
    }
    private void clearFolderBinding(){
        directory=null;base=null;folderLabel="";
        getPreferences(0).edit().remove("folder").remove("folderLabel").remove("baseHash").commit();
        new File(getFilesDir(),"base.zip").delete();
    }
    private void clearPendingPersonalRules(){
        pendingPersonalRulesUri=null;pendingRules().delete();
        getPreferences(0).edit().remove("pendingPersonalRulesUri").commit();
    }
    private void bindSelectedDocuments(Uri rules,Uri systems,Config c)throws Exception{
        if(rules==null||systems==null||Storage.sameDocument(rules,systems))throw new IOException("Selecciona dos documentos distintos: es_find_rules.xml y es_systems.xml.");
        clearSelectedOriginals();clearFolderBinding();
        String label=selectedDocumentName(rules,"es_find_rules.xml")+" + "+selectedDocumentName(systems,"es_systems.xml");
        saveLocal("base.zip",c);saveLocal("draft.zip",c);
        if(!getPreferences(0).edit().putString("selectedRulesUri",rules.toString()).putString("selectedSystemsUri",systems.toString()).putString("selectedOriginalsLabel",label).commit())
            throw new IOException("No se pudo recordar el acceso a los XML originales.");
        selectedRulesUri=rules;selectedSystemsUri=systems;base=c;work=c;directory=null;folderLabel=label;activeSource="XML originales seleccionados";
        render("Editar");
    }
    private void saveToSelectedDocuments(){
        if(storage.pending()){recover();return;}
        if(!selectedOriginalsWritable()){msg("El proveedor de archivos no concedió acceso permanente de escritura a los dos XML. Vuelve a seleccionarlos o elige su carpeta ES-DE; el borrador local se conserva.");return;}
        if(base==null){msg("Vuelve a abrir los dos XML originales antes de guardar.");return;}
        if(!work.validate().ok()){render("Editar");validationMenu();return;}
        Uri rules=selectedRulesUri,systems=selectedSystemsUri;Config from=base,to=work;String destination=folderLabel;
        if(storage.same(from,to)){
            async("Verificando los originales",()->storage.loadDocuments(rules,systems),current->{
                if(!storage.same(current,to))throw new IOException("Los XML seleccionados han cambiado fuera de RetroXML. Ábrelos de nuevo antes de continuar.");
                info("Sin cambios pendientes","Los dos archivos originales ya contienen este borrador.");
            });return;
        }
        confirm("Guardar en los XML seleccionados","Destino: "+destination+"\nSe comprobará que ninguno haya cambiado y se guardará una copia de seguridad antes de escribir los dos originales.\n\n"+to.validate().summary(),()->async("Guardando XML originales",()->storage.commitDocuments(rules,systems,from,to),backup->{
            try{saveLocal("base.zip",to);saveLocal("draft.zip",to);base=to;}
            catch(Exception e){base=null;render("Inicio");throw new IOException("Los XML originales se guardaron y verificaron, pero no se actualizó el vínculo local. Vuelve a abrir los originales antes de otro cambio.",e);}
            activeSource="Guardado en XML originales";render("Inicio");
            info("Configuración guardada","Se actualizaron los dos archivos seleccionados. Copia de seguridad: "+backup.getName()+". Reinicia ES-DE para cargar los cambios.");
        }));
    }
    private void refreshSelectedOriginals(){
        if(!hasSelectedOriginals()){render("Inicio");return;}
        async("Comprobando XML seleccionados",()->storage.loadDocuments(selectedRulesUri,selectedSystemsUri),current->{
            saveLocal("base.zip",current);base=current;
            render("Inicio");
            if(storage.same(current,work))msg("La escritura ya estaba completa.");
            else msg("Se recuperó el estado anterior. El borrador pendiente se conserva sin sobrescribir los originales.");
        });
    }
    private void recover(){
        try{boolean direct=storage.pendingIsDirect();Uri pending=storage.pendingTarget();String destination=direct?"los dos XML seleccionados":Storage.folderDescription(pending);String warning=storage.pendingIsLegacy()?"\nRegistro de una versión anterior: se hará una copia de los XML actuales antes de restaurar los dos archivos.":"\nSe comprobará si la escritura terminó o se recuperarán los archivos que se modificaron. No se forzarán cambios externos inesperados.";confirm("Recuperar operación anterior","Destino: "+destination+warning,()->async("Recuperando",storage::recover,result->{if(direct)refreshSelectedOriginals();else loadFolder(result);}));}catch(Exception e){error(e);}
    }
    static Intent documentPickerIntent(int code,String type){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE);
        if(code==IMPORT_RULES||code==IMPORT_SYSTEMS)i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        else i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return i;
    }
    private void pick(int code,String type){startActivityForResult(documentPickerIntent(code,type),code);}
    private void exportConfig(Config c){async("Preparando ZIP",()->storage.snapshot(c),this::exportBackup);}
    private void exportBackup(File f){
        try{
            String name=f.getName(),hash=Storage.exportHash(storage.exportBytes(name));
            pendingExportName=name;pendingExportHash=hash;
            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"RetroXML-"+name);
            startActivityForResult(i,EXPORT);
        }catch(Exception e){pendingExportName="";pendingExportHash="";error(e);}
    }
    private void completeExport(int result,Intent data){
        String name=pendingExportName,hash=pendingExportHash;pendingExportName="";pendingExportHash="";
        if(result!=RESULT_OK)return;
        if(data==null||data.getData()==null||name.isEmpty()||hash.isEmpty()){error(new IOException("No se pudo recuperar la copia seleccionada. Vuelve a elegirla en Copias."));return;}
        Uri destination=data.getData();
        async("Guardando ZIP",()->{
            byte[] bytes=storage.exportBytes(name);
            if(!hash.equals(Storage.exportHash(bytes)))throw new IOException("La copia seleccionada ha cambiado. Vuelve a elegirla en Copias.");
            // Only open the user-selected destination after confirming the exact local backup.
            try(OutputStream out=getContentResolver().openOutputStream(destination,"rwt")){if(out==null)throw new IOException("No se pudo guardar");out.write(bytes);}
            return true;
        },x->msg("Copia ZIP guardada"));
    }
    private List<SourceSpec> sources(){
        List<SourceSpec> result=new ArrayList<>();try{org.json.JSONArray a=new org.json.JSONArray(getPreferences(0).getString("sources","[]"));for(int i=0;i<a.length();i++){org.json.JSONObject x=a.getJSONObject(i);result.add(x.optString("repo").isEmpty()?SourceSpec.https(x.getString("name"),x.getString("rules"),x.getString("systems")):SourceSpec.github(x.getString("name"),x.getString("repo"),x.getString("ref"),x.optString("folder")));}}catch(Exception ignored){}return result;
    }
    private void storeSources(List<SourceSpec> s)throws Exception{org.json.JSONArray a=new org.json.JSONArray();for(SourceSpec x:s){org.json.JSONObject j=new org.json.JSONObject();j.put("name",x.name);j.put("repo",x.repo);j.put("ref",x.ref);j.put("folder",x.folder);j.put("rules",x.rules);j.put("systems",x.systems);a.put(j);}if(!getPreferences(0).edit().putString("sources",a.toString()).commit())throw new IOException("No se guardó la fuente.");}
    private void downloadDialog(){
        List<SourceSpec> saved=sources();List<String> rows=new ArrayList<>(Arrays.asList("Catálogo oficial ES-DE","Añadir repositorio GitHub","Añadir fuente HTTPS"));
        for(SourceSpec x:saved)rows.add(x.name+" · "+x.description().replace("\n"," / "));
        new AlertDialog.Builder(this).setTitle("Fuentes configurables").setItems(rows.toArray(new String[0]),(d,w)->{
            try{if(w==0)download(SourceSpec.official(),"");else if(w==1)sourceForm(true,null,-1);else if(w==2)sourceForm(false,null,-1);else sourceActions(saved.get(w-3),w-3);}catch(Exception e){error(e);}
        }).setNegativeButton("Cancelar",null).show();
    }
    private void sourceActions(SourceSpec spec,int pos){
        List<String> options=new ArrayList<>(Arrays.asList("Descargar (público)","Editar fuente","Quitar fuente"));if(spec.isGitHub())options.add("Descargar repositorio privado con token");
        new AlertDialog.Builder(this).setTitle(spec.name).setItems(options.toArray(new String[0]),(d,w)->{
            if(w==0)download(spec,"");else if(w==1)sourceForm(spec.isGitHub(),spec,pos);else if(w==2)confirm("Quitar fuente","No borra archivos ni configuraciones descargadas.",()->{try{List<SourceSpec> current=sources();if(pos<current.size())current.remove(pos);storeSources(current);msg("Fuente eliminada");}catch(Exception e){error(e);}});
            else {EditText token=new EditText(this);token.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);token.setHint("Token temporal de solo lectura");new AlertDialog.Builder(this).setTitle("Acceso GitHub privado").setMessage("Se enviará directamente a api.github.com para esta descarga. No se guarda. Usa un token con permiso de lectura del repositorio.").setView(token).setPositiveButton("Descargar",(a,b)->{String secret=token.getText().toString();token.setText("");download(spec,secret);}).setNegativeButton("Cancelar",null).show();}
        }).setNegativeButton("Cancelar",null).show();
    }
    private void sourceForm(boolean github,SourceSpec old,int pos){
        render("Fuentes");body.removeAllViews();heading(github?"CONECTAR GITHUB":"CONECTAR FUENTE HTTPS","Se guardan solo las direcciones. La descarga nunca modifica los XML sin confirmación.");
        EditText name=field(body,"Nombre de la fuente",old==null?"":old.name,false);
        EditText a=field(body,github?"Propietario/repositorio o URL GitHub":"URL completa de es_find_rules.xml",old==null?"":github?old.repo:old.rules,false);
        EditText b=field(body,github?"Rama, etiqueta o commit (opcional)":"URL completa de es_systems.xml",old==null?"":github?old.ref:old.systems,false);
        if(github)b.setHint("Vacío = rama predeterminada");
        EditText folder=github?field(body,"Carpeta dentro del repositorio (opcional)",old==null?"":old.folder,false):null;
        button(body,"Guardar fuente",TEAL,()->{try{
            SourceSpec spec=github?SourceSpec.github(name.getText().toString(),a.getText().toString(),b.getText().toString(),folder.getText().toString()):SourceSpec.https(name.getText().toString(),a.getText().toString(),b.getText().toString());
            List<SourceSpec> list=sources();if(pos>=0&&pos<list.size())list.set(pos,spec);else list.add(spec);storeSources(list);render("Inicio");downloadDialog();
        }catch(Exception e){error(e);}});
        editGuard=()->true;button(body,"Cancelar",MUTED,()->navigate("Inicio"));
    }
    private void download(SourceSpec spec,String token){async("Descargando configuración",()->spec.download(token),this::offerImport);}
    private void offerPersonalImport(Config c,Uri rules,Uri systems,boolean writable)throws Exception{
        if(!c.validate().ok()){offerImport(c);return;}
        new AlertDialog.Builder(this).setTitle("Abrir mis XML").setMessage(c.validate().summary()+"\nSe conservará una copia del borrador anterior. Los originales no cambiarán hasta que confirmes Guardar cambios."+ (writable?"\n\nLa app ha obtenido permiso persistente de escritura para ambos archivos.":"\n\nAviso: Android no ha concedido escritura persistente a ambos archivos. Se abrirán como borrador local; para escribir en ES-DE tendrás que seleccionar su carpeta."))
            .setPositiveButton("Abrir mis XML",(d,w)->{try{
                storage.snapshot(work);
                if(rules!=null&&systems!=null&&writable){
                    bindSelectedDocuments(rules,systems,c);
                    msg("XML originales vinculados. Los cambios se escribirán ahí solo cuando confirmes Guardar cambios.");
                }else{
                    clearSelectedOriginals();clearFolderBinding();saveLocal("draft.zip",c);work=c;base=null;directory=null;folderLabel="";activeSource="Mis XML (borrador local)";render("Editar");
                    if(rules!=null&&systems!=null)msg("Android no concedió escritura persistente a ambos originales. Se guardó el borrador local; selecciona la carpeta ES-DE para escribirlo.");
                }
            }catch(Exception e){error(e);}})
            .setNegativeButton("Cancelar",(d,w)->clearPendingPersonalRules()).setOnCancelListener(d->clearPendingPersonalRules()).show();
    }
    private void offerImport(Config c)throws Exception{
        Config.Report imported=c.validate();
        if(!imported.ok()){
            new AlertDialog.Builder(this).setTitle("Abrir para reparar").setMessage(imported.detail()+"\n\nSe abrirá un borrador, sin modificar los originales. Se guardará una copia de la configuración anterior.")
                .setPositiveButton("Abrir para reparar",(d,w)->{try{storage.snapshot(work);saveLocal("draft.zip",c);work=c;activeSource="Importación pendiente de reparar";render("Editar");validationMenu();}catch(Exception e){error(e);}})
                .setNegativeButton("Cancelar",null).show();return;
        }
        Config sanitized=c.cleanEmptySystems();int blanks=c.emptySystems();Config.Report r=sanitized.validate();
        Config previous=work;
        Config.Merge merge=null;String reason="";
        Config.Report local=previous.validate();
        if(!local.ok())reason="El borrador actual contiene errores. No puede fusionarse hasta corregirlos.";
        else try{merge=previous.merge(sanitized);}catch(Exception e){reason="No se pueden fusionar estos catálogos: "+(e.getMessage()==null?"resultado no válido":e.getMessage());}
        final Config.Merge available=merge;
        Runnable replace=()->confirm("Reemplazar borrador","Se guardará automáticamente una copia exacta del borrador anterior. Los XML de la carpeta ES-DE no cambiarán hasta que confirmes Guardar cambios.",()->{
            try{storage.snapshot(work);draft(sanitized,"Perfil importado (borrador)");render("Editar");}catch(Exception e){error(e);}
        });
        String summary=r.summary()+(blanks>0?"\nLimpiados "+blanks+" bloques vacíos.":"")+"\n\n";
        AlertDialog.Builder choices=new AlertDialog.Builder(this).setTitle("Configuración descargada / importada").setNegativeButton("Cancelar",null);
        if(available==null){
            choices.setMessage(summary+reason+"\n\nPuedes abrir la copia válida como borrador. Se conservará una copia del borrador anterior.")
                .setPositiveButton("Abrir copia entera",(d,w)->replace.run());
        }else{
            choices.setMessage(summary+available.summary()+"\n\nConservar actuales mezcla sin sustituir comandos en conflicto. Abrir la copia entera reemplaza solo el borrador, no la carpeta.")
                .setPositiveButton("Conservar y añadir",(d,w)->{try{storage.snapshot(work);draft(available.config,"Fusión de catálogo (borrador)");render("Editar");}catch(Exception e){error(e);}})
                .setNeutralButton("Abrir copia entera",(d,w)->replace.run());
        }
        choices.show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==EXPORT){completeExport(result,data);return;}if(request==ROM){completeRomPicker(result,data);return;}if(result!=RESULT_OK||data==null||data.getData()==null){if(request==IMPORT_RULES||request==IMPORT_SYSTEMS){choosingSystems=false;pendingRules().delete();clearPendingPersonalRules();}if(request==IMPORT_SOURCE_RULES||request==IMPORT_SOURCE_SYSTEMS){choosingSystemSource=false;pendingExternalRules().delete();}if(request==FOLDER)saveFolderPending=false;return;}Uri u=data.getData();
        try{
            if(request==FOLDER){int flags=data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);getContentResolver().takePersistableUriPermission(u,flags);loadFolder(u);}
            else if(request==IMPORT)async("Leyendo ZIP",()->Storage.readZipUnchecked(getContentResolver().openInputStream(u)),this::offerImport);
            else if(request==IMPORT_SOURCE_ZIP)async("Leyendo XML externos",()->Storage.readZip(getContentResolver().openInputStream(u)),this::chooseExternalSystems);
            else if(request==IMPORT_SOURCE_RULES)async("Leyendo reglas externas",()->Config.read(getContentResolver().openInputStream(u)),raw->{
                try(FileOutputStream out=new FileOutputStream(pendingExternalRules())){out.write(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
                new AlertDialog.Builder(this).setTitle("2 de 2 · es_systems.xml").setMessage("Ahora selecciona el archivo de sistemas de esa misma instalación.")
                    .setPositiveButton("Elegir sistemas",(d,w)->pick(IMPORT_SOURCE_SYSTEMS,"*/*"))
                    .setNegativeButton("Cancelar",(d,w)->{choosingSystemSource=false;pendingExternalRules().delete();}).setOnCancelListener(d->{choosingSystemSource=false;pendingExternalRules().delete();}).show();
            });
            else if(request==IMPORT_SOURCE_SYSTEMS){
                if(!pendingExternalRules().isFile())throw new IOException("Vuelve a elegir los dos XML externos.");
                choosingSystemSource=false;
                async("Leyendo sistemas externos",()->{try{return new Config(Config.read(new FileInputStream(pendingExternalRules())),Config.read(getContentResolver().openInputStream(u)));}finally{pendingExternalRules().delete();}},this::chooseExternalSystems);
            }
            else if(request==IMPORT_RULES){persistDocumentGrant(u,data);pendingPersonalRulesUri=u;getPreferences(0).edit().putString("pendingPersonalRulesUri",u.toString()).commit();async("Leyendo reglas",()->Config.read(getContentResolver().openInputStream(u)),raw->{
                try(FileOutputStream out=new FileOutputStream(pendingRules())){out.write(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
                choosingSystems=true;
                new AlertDialog.Builder(this).setTitle("2 de 2 · es_systems.xml").setMessage("Ahora selecciona el archivo de sistemas.")
                    .setPositiveButton("Elegir sistemas",(d,w)->pick(IMPORT_SYSTEMS,"*/*"))
                    .setNegativeButton("Cancelar",(d,w)->{choosingSystems=false;clearPendingPersonalRules();}).setOnCancelListener(d->{choosingSystems=false;clearPendingPersonalRules();}).show();
            });}
            else if(request==IMPORT_SYSTEMS){
                if(!choosingSystems||!pendingRules().isFile())throw new IOException("Vuelve a elegir los dos XML.");
                choosingSystems=false;persistDocumentGrant(u,data);
                Uri rules=pendingPersonalRulesUri;
                boolean writable=rules!=null&&hasPersistedWritePermission(rules)&&hasPersistedWritePermission(u);
                async("Leyendo sistemas",()->{try{return new Config(Config.read(new FileInputStream(pendingRules())),Config.read(getContentResolver().openInputStream(u)));}finally{pendingRules().delete();}},c->{clearPendingPersonalRules();offerPersonalImport(c,rules,u,writable);});
            }

        }catch(Exception e){error(e);}
    }
}
