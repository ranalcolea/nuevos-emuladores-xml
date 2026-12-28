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
    private static final int FOLDER=10,IMPORT=11,EXPORT=12,ROM=13;
    private LinearLayout root,body,bar; private ScrollView scroll;
    private Config work,base;private Uri directory,testRom;private Storage storage;private Detector detector;
    private File exportFile;private Detector.App currentApp;private Detector.Candidate currentCandidate;
    private String currentPage="Inicio",testState="Pendiente · no probado";private boolean launchPending=false;private String testedKey="",pendingKey="";
    private EditText ruleField,labelField,cmdField,rawPath;private TextView testLabel;private Spinner systemSpinner;
    private java.util.function.BooleanSupplier editGuard=()->false;
    private String activeSource="Catálogo oficial incluido";private String preferredSystem="";
    private final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    interface Task<T>{T run()throws Exception;}
    interface Result<T>{void accept(T result)throws Exception;}
    @Override public void onCreate(Bundle state){super.onCreate(state);storage=new Storage(this);detector=new Detector(this);
        try{
            String folder=getPreferences(0).getString("folder","");
            if(!folder.isEmpty()){directory=Uri.parse(folder);try{base=Storage.readZipUnchecked(new FileInputStream(new File(getFilesDir(),"base.zip")));}catch(Exception e){base=null;}}
            try{work=Storage.readZipUnchecked(new FileInputStream(new File(getFilesDir(),"draft.zip")));activeSource="Borrador recuperado";}catch(Exception e){
                if(directory!=null){try{work=storage.load(directory);base=work;saveLocal("base.zip",base);activeSource="Carpeta ES-DE";}catch(Exception ignored){}}
                if(work==null)work=new Config(Config.read(getAssets().open("catalog/es_find_rules.xml")),Config.read(getAssets().open("catalog/es_systems.xml")));
            }
        }catch(Exception e){error(e);}
        render("Inicio");
    }
    private Config readLocal(String name)throws Exception{return Storage.readZip(new FileInputStream(new File(getFilesDir(),name)));}
    private void saveLocal(String name,Config c)throws Exception{
        File dst=new File(getFilesDir(),name),tmp=new File(getFilesDir(),name+".tmp");
        try(FileOutputStream out=new FileOutputStream(tmp)){Storage.writeZip(c,out);out.getFD().sync();}if(!tmp.renameTo(dst))throw new IOException("No se pudo guardar borrador local");
    }
    private void draft(Config c,String source)throws Exception{int blanks=c.emptySystems();c=c.cleanEmptySystems();if(blanks>0)source+=" · "+blanks+" bloque(s) vacío(s) limpiado(s)";if(!c.validate().ok())throw new IOException(c.validate().detail());saveLocal("draft.zip",c);work=c;activeSource=source;}
    private int dp(float x){return (int)(getResources().getDisplayMetrics().density*x+.5f);}
    private GradientDrawable box(int bg,int stroke,int radius){GradientDrawable g=new GradientDrawable();g.setColor(bg);g.setCornerRadius(dp(radius));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);return t;}
    private void gap(LinearLayout p,int h){View v=new View(this);p.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
    private void heading(String a,String b){body.addView(text(a,23,TEAL,true));gap(body,6);body.addView(text(b,14,MUTED,false));gap(body,14);}
    private LinearLayout card(LinearLayout p){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(13),dp(13),dp(13),dp(13));l.setBackground(box(CARD,0xff35405e,14));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);p.addView(l,lp);return l;}
    private void button(LinearLayout p,String title,int c,Runnable action){Button b=new Button(this);b.setAllCaps(false);b.setText(title);b.setTextColor(c);b.setTextSize(15);b.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);b.setMinHeight(dp(48));b.setBackground(box(0xff202842,c,10));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);p.addView(b,lp);b.setOnClickListener(v->action.run());}
    private EditText field(LinearLayout p,String label,String value,boolean multi){p.addView(text(label,12,GOLD,true));EditText e=new EditText(this);e.setText(value);e.setTextColor(TEXT);e.setHintTextColor(MUTED);e.setTextSize(14);e.setSingleLine(!multi);if(multi){e.setMinLines(3);e.setMaxLines(9);e.setGravity(Gravity.TOP|Gravity.START);e.setTypeface(Typeface.MONOSPACE);}e.setPadding(dp(10),dp(9),dp(10),dp(9));e.setBackground(box(0xff101529,0xff3d4968,8));p.addView(e,new LinearLayout.LayoutParams(-1,-2));gap(p,9);return e;}
    private void msg(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void error(Exception e){new AlertDialog.Builder(this).setTitle("No se pudo completar").setMessage(String.valueOf(e.getMessage())).setPositiveButton("Cerrar",null).show();}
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
        LinearLayout title=new LinearLayout(this);title.setOrientation(1);title.setPadding(dp(12),0,0,0);title.addView(text("RETRO XML",24,PINK,true));title.addView(text("ES-DE  /  CONFIG LAB",12,TEAL,true));banner.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        bar=new LinearLayout(this);bar.setPadding(dp(7),dp(7),dp(7),dp(7));
        for(String p:new String[]{"Inicio","Detectar","Editar","Copias"}){TextView b=text(p,12,p.equals(page)?TEAL:MUTED,true);b.setGravity(Gravity.CENTER);b.setMinHeight(dp(45));b.setBackground(box(p.equals(page)?0xff24354b:CARD,p.equals(page)?TEAL:0xff35405e,7));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(45),1);lp.setMargins(dp(2),0,dp(2),0);bar.addView(b,lp);b.setOnClickListener(v->navigate(p));}
        root.addView(bar,new LinearLayout.LayoutParams(-1,-2));scroll=new ScrollView(this);scroll.setFillViewport(true);body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(15),dp(10),dp(15),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);root.requestApplyInsets();
        if(work==null){button(body,"Cargar carpeta",TEAL,this::chooseFolder);return;}
        switch(page){case "Detectar":detectPage();break;case "Editar":editPage();break;case "Copias":backupPage();break;default:homePage();break;}
    }
    private void navigate(String page){if(page.equals(currentPage))return;if(editGuard.getAsBoolean())confirm("Salir sin aceptar","Los cambios de este formulario no se guardarán.",()->render(page));else render(page);}
    @Override public void onBackPressed(){
        switch(currentPage){case "Inicio":super.onBackPressed();break;case "Asistente":navigate("Detectar");break;case "Fuentes":navigate("Inicio");break;case "Editar XML":case "Regla":case "Comando":case "Sistema":navigate("Editar");break;default:navigate("Inicio");break;}
    }
    private void homePage(){
        heading("PLAYER 1 · TU CATÁLOGO","Gestor independiente para ES-DE. Las ROMs se quedan en tu dispositivo.");
        LinearLayout c=card(body);Config.Report r=work.validate();c.addView(text(r.ok()?"● ARCHIVOS LISTOS":"● REVISAR CONFIGURACIÓN",14,r.ok()?TEAL:GOLD,true));gap(c,6);c.addView(text(r.summary(),15,TEXT,false));gap(c,8);c.addView(text(activeSource+(directory==null?"\nSin carpeta vinculada; modo borrador.":"\nCarpeta vinculada · "+(base!=null&&storage.same(base,work)?"Sin cambios":"Hay cambios por guardar")),13,MUTED,false));
        button(c,"Seleccionar carpeta custom_systems",TEAL,this::chooseFolder);button(c,"Recargar XML de la carpeta",MUTED,()->{if(directory==null){chooseFolder();return;}confirm("Recargar","Descartar el borrador y leer los archivos actuales.",()->loadFolder(directory));});
        button(c,"Validar configuración",GOLD,()->info("Validación",work.validate().detail()));
        button(c,"Guardar cambios en ES-DE",TEAL,this::saveToFolder);
        LinearLayout d=card(body);d.addView(text("MIS FUENTES",17,PINK,true));d.addView(text("Conecta cualquier repositorio o fuente HTTPS. Descarga y compara sin sustituir el catálogo.",13,MUTED,false));
        button(d,"Fuentes y repositorios",PINK,this::downloadDialog);
        button(d,"Abrir ZIP de dos XML",MUTED,()->pick(IMPORT,"application/zip"));
        button(d,"Exportar borrador (ZIP)",TEAL,()->exportConfig(work));
        if(storage.pending())button(body,"RECUPERAR OPERACIÓN INTERRUMPIDA",GOLD,this::recover);
    }
    private void chooseFolder(){if(storage.pending()){msg("Recupera primero la operación interrumpida.");return;}Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,FOLDER);}
    private void loadFolder(Uri uri){async("Leyendo carpeta",()->storage.present(uri),n->{
        if(n==1){info("Carpeta incompleta","Hay solo uno de los dos XML. No se sobrescribirá. Selecciona la carpeta correcta o copia el otro XML desde tu respaldo.");return;}
        if(n==0){Config next=work;confirm("Inicializar carpeta","No existen los XML. Se crearán los dos archivos del borrador, sin tocar otros ficheros.",()->async("Creando configuración",()->storage.initialize(uri,next),c->bindFolder(uri,c)));return;}
        async("Leyendo XML",()->storage.load(uri),c->{
            if(work!=null&&!storage.same(work,c)){
                new AlertDialog.Builder(this).setTitle("Vincular carpeta").setMessage("Los XML de la carpeta difieren del borrador. Puedes abrirlos o conservarlos y añadir las configuraciones que falten. Se conserva copia del borrador anterior.").setPositiveButton("Abrir archivos",(d,w)->{try{storage.snapshot(work);bindFolder(uri,c);}catch(Exception e){error(e);}}).setNeutralButton("Fusionar borrador",(d,w)->{try{Config.Merge m=c.merge(work);confirm("Fusionar",m.summary()+"\nNo se guardará hasta confirmar Guardar.",()->{try{storage.snapshot(work);bindFolder(uri,c);draft(m.config,"Carpeta y borrador fusionados");render("Inicio");}catch(Exception e){error(e);}});}catch(Exception e){error(e);}}).setNegativeButton("Cancelar",null).show();
            }else bindFolder(uri,c);
        });
    });}
    private void bindFolder(Uri uri,Config c)throws Exception{
        directory=uri;base=c;work=c;activeSource="Carpeta ES-DE";getPreferences(0).edit().putString("folder",uri.toString()).apply();
        saveLocal("base.zip",c);saveLocal("draft.zip",c);
        if(c.validate().ok()&&c.emptySystems()>0)draft(c,"Bloques vacíos limpiados en el borrador");
        else if(!c.validate().ok())info("Revisar XML",c.validate().detail());
        render("Inicio");
    }
    private void saveToFolder(){if(directory==null){msg("Selecciona la carpeta ES-DE. También puedes exportar el ZIP.");return;}if(base==null){msg("Recarga los archivos antes de guardar.");return;}
        if(!work.validate().ok()){info("Revisa el XML",work.validate().detail());return;}if(storage.same(base,work)){msg("No hay cambios pendientes.");return;}
        Config from=base,to=work;Uri dir=directory;
        confirm("Guardar los dos XML","Se verificará que no hayan cambiado y se guardará una copia de seguridad antes de escribir.\n\n"+to.validate().summary(),()->async("Guardando",()->storage.commit(dir,from,to),f->{base=to;saveLocal("base.zip",to);saveLocal("draft.zip",to);activeSource="Guardado en ES-DE";render("Inicio");info("Configuración guardada","Copia: "+f.getName()+"\nReinicia ES-DE y comprueba el juego desde allí.");}));
    }
    private void detectPage(){heading("RADAR DE EMULADORES","Catálogo + actividades exportadas + claves de Intent. No se inventan actividades.");
        LinearLayout c=card(body);EditText query=field(c,"Buscar por nombre o paquete","",false);CheckBox all=new CheckBox(this);all.setText("Mostrar también otras aplicaciones instaladas");all.setTextColor(TEXT);c.addView(all);
        LinearLayout results=new LinearLayout(this);results.setOrientation(1);
        Runnable run=()->{final boolean showAll=all.isChecked();final String search=query.getText().toString();final Config snapshot=work;async("Detectando aplicaciones",()->detector.apps(snapshot,showAll,search),apps->{results.removeAllViews();results.addView(text(apps.size()+" candidatas · toca una para examinar",14,TEAL,true));for(Detector.App a:apps){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(6),dp(8),dp(6),dp(8));ImageView icon=new ImageView(this);try{icon.setImageDrawable(getPackageManager().getApplicationIcon(a.info));}catch(Exception ignored){}row.addView(icon,new LinearLayout.LayoutParams(dp(44),dp(44)));LinearLayout labels=new LinearLayout(this);labels.setOrientation(1);labels.setPadding(dp(10),0,0,0);labels.addView(text(a.label+(a.known?"  ✓":"  ?"),16,a.known?TEAL:TEXT,true));labels.addView(text(a.info.packageName,11,MUTED,false));row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));row.setBackground(box(CARD,0xff35405e,8));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(6);results.addView(row,lp);row.setOnClickListener(v->inspect(a));}if(apps.isEmpty())results.addView(text("No hay coincidencias visibles. Prueba «otras aplicaciones».",14,GOLD,false));});};
        button(c,"Elegir ROM para orientar la detección",GOLD,()->pick(ROM,"*/*"));button(c,"Escanear emuladores",TEAL,run);body.addView(results);run.run();}
    private void inspect(Detector.App a){currentApp=a;testState="Pendiente · actividad candidata";async("Analizando actividades",()->detector.activities(a,work,testRom,testRom==null?null:getContentResolver().getType(testRom)),list->{
        if(list.isEmpty()){info("Sin actividad accesible","No se detectó una actividad exportada y accesible. Puede que este emulador no admita lanzamiento externo.");return;}
        String[] items=new String[list.size()];for(int i=0;i<items.length;i++)items[i]=list.get(i).toString();
        new AlertDialog.Builder(this).setTitle(a.label+" · elige actividad").setItems(items,(d,w)->{currentCandidate=list.get(w);wizard(a,list.get(w));}).setNegativeButton("Cancelar",null).show();
    });}
    private void wizard(Detector.App a,Detector.Candidate candidate){
        currentApp=a;currentCandidate=candidate;render("Asistente");body.removeAllViews();
        heading("NUEVO LANZAMIENTO",a.label+"\n"+candidate.component+"\n"+candidate.reason);
        LinearLayout c=card(body);String id=a.label.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+","-").replaceAll("^-|-$","");if(id.isEmpty())id="EMULADOR";
        List<String> known=new ArrayList<>();String key=id;
        try{for(Map.Entry<String,List<String>> e:work.emulatorEntries().entrySet())for(String component:e.getValue())if(Detector.normalized(component).equals(candidate.component)){known.add(e.getKey());key=e.getKey();break;}}catch(Exception ignored){}
        ruleField=field(c,"Nombre interno de regla",key,false);labelField=field(c,"Etiqueta alternativa",a.label+" (Standalone)",false);
        c.addView(text("Sistema de destino",12,GOLD,true));systemSpinner=new Spinner(this);List<String> systems;
        try{systems=work.systemLabels();}catch(Exception e){error(e);return;}ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,systems);systemSpinner.setAdapter(adapter);c.addView(systemSpinner);
        if(!known.isEmpty())try{List<String> rows=work.commandRows(known.get(0));if(!rows.isEmpty()){String s=rows.get(0).split(" · ",2)[0];for(int i=0;i<systems.size();i++)if(Config.systemId(systems.get(i)).equals(s)){systemSpinner.setSelection(i);break;}}}catch(Exception ignored){}
        if(!preferredSystem.isEmpty())for(int i=0;i<systems.size();i++)if(Config.systemId(systems.get(i)).equals(preferredSystem)){systemSpinner.setSelection(i);break;}
        cmdField=field(c,"Comando ES-DE (editable)","%EMULATOR_"+key+"% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%",true);
        if(!known.isEmpty()){final String k=known.get(0);button(c,"Tomar comando conocido de "+k,TEAL,()->{try{List<String> rows=work.commandRows(k);if(rows.isEmpty()){msg("No hay comandos en el catálogo.");return;}new AlertDialog.Builder(this).setTitle("Comandos del catálogo").setItems(rows.toArray(new String[0]),(d,w)->{String x=rows.get(w);cmdField.setText(x.substring(x.indexOf('\n')+1).replace("%EMULATOR_"+k+"%","%EMULATOR_"+ruleField.getText()+"%"));}).show();}catch(Exception e){error(e);}});}
        button(c,"Plantillas de lanzamiento",PINK,()->templates(a));
        rawPath=field(c,"Ruta física opcional (solo para probar %ROM%)","",false);
        TextView test=text("PRUEBA: "+testState+"\n"+(testRom==null?"Ninguna ROM seleccionada":displayName(testRom)),13,GOLD,false);c.addView(test);testLabel=test;
        button(c,"Seleccionar ROM local",TEAL,()->pick(ROM,"*/*"));
        button(c,"Probar el comando",GOLD,()->testLaunch(test));
        button(c,"Añadir al borrador",TEAL,()->{try{
            String id2=ruleField.getText().toString().trim(),label=labelField.getText().toString().trim(),command=cmdField.getText().toString().trim();
            String sys=Config.systemId(String.valueOf(systemSpinner.getSelectedItem()));String verification=getPreferences(0).getBoolean("verified:"+testKey(candidate.component,command),false)?"Juego cargado en prueba local; falta probar desde ES-DE":"Comando no verificado";
            Config next=work.add(id2,candidate.component,sys,label,command);
            confirm("Añadir alternativa","Sistema: "+sys+"\n"+candidate.component+"\n"+command+"\n\n"+verification+"\nSe guardará primero como borrador, sin tocar los originales.",()->{try{draft(next,"Emulador añadido al borrador");render("Inicio");}catch(Exception e){error(e);}});
        }catch(Exception e){error(e);}});
        editGuard=()->true;button(c,"Volver al detector",MUTED,()->navigate("Detectar"));
    }
    private void templates(Detector.App a){String prefix="%EMULATOR_"+ruleField.getText().toString().trim()+"%";
        List<String> names=new ArrayList<>(Arrays.asList("VIEW + documento SAF","VIEW + FileProvider ES-DE","VIEW + ruta física","MAIN (solo menú; no confirmado)"));
        List<String> values=new ArrayList<>(Arrays.asList(prefix+" %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%",prefix+" %ACTION%=android.intent.action.VIEW %DATA%=%ROMPROVIDER%",prefix+" %ACTION%=android.intent.action.VIEW %DATA%=%ROM%",prefix+" %ACTION%=android.intent.action.MAIN"));
        async("Buscando claves en la APK",()->detector.extraHints(a),hints->{for(String key:hints){names.add("Posible extra: "+key+" (URI, MAIN)");values.add(prefix+" %ACTION%=android.intent.action.MAIN %EXTRA_"+key+"%=%ROMSAF%");names.add("Posible extra: "+key+" (ruta, VIEW)");values.add(prefix+" %ACTION%=android.intent.action.VIEW %EXTRA_"+key+"%=%ROM%");}
            new AlertDialog.Builder(this).setTitle("Plantillas candidatas · no verificadas").setItems(names.toArray(new String[0]),(d,w)->cmdField.setText(values.get(w))).setNegativeButton("Cancelar",null).show();
        });
    }
    private String displayName(Uri u){try(Cursor c=getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())return c.getString(0);}catch(Exception ignored){}return "Archivo seleccionado";}
    private void testLaunch(TextView status){
        try{
            if(testRom==null)throw new IOException("Selecciona una ROM local de prueba.");
            String cmd=cmdField.getText().toString().trim();String action="android.intent.action.MAIN";String mime=null,data=null;int flags=Intent.FLAG_GRANT_READ_URI_PERMISSION;
            Map<String,String> extras=new LinkedHashMap<>();List<String> cats=new ArrayList<>();
            String[] tokens=cmd.split("\\s+");if(tokens.length<1||!tokens[0].matches("%EMULATOR_[A-Za-z0-9_!+.-]+%"))throw new IOException("Comando no válido");
            for(int i=1;i<tokens.length;i++){String t=tokens[i];if(t.startsWith("%ACTION%="))action=t.substring(9);else if(t.startsWith("%DATA%="))data=t.substring(7);else if(t.startsWith("%MIMETYPE%="))mime=t.substring(11);else if(t.startsWith("%CATEGORY%="))cats.add(t.substring(11));else if(t.equals("%ACTIVITY_CLEAR_TASK%"))flags|=Intent.FLAG_ACTIVITY_CLEAR_TASK|Intent.FLAG_ACTIVITY_NEW_TASK;else if(t.equals("%ACTIVITY_CLEAR_TOP%"))flags|=Intent.FLAG_ACTIVITY_CLEAR_TOP;else if(t.startsWith("%EXTRA_")&&t.contains("%=")){int p=t.indexOf("%=");extras.put(t.substring(7,p),t.substring(p+2));}else throw new IOException("Este comando complejo debe probarse desde ES-DE: "+t);}
            Intent i=new Intent(action);i.setComponent(ComponentName.unflattenFromString(currentCandidate.component));i.addFlags(flags);
            i.setClipData(ClipData.newRawUri("ROM local",testRom));for(String cat:cats)i.addCategory(cat);
            if(data!=null){Uri u=data.equals("%ROM%")?Uri.fromFile(new File(physical())):uriFor(data);if(data.equals("%ROM%"))throw new IOException("Android no permite compartir file:// desde esta app. Prueba la ruta física desde ES-DE.");if(mime!=null)i.setDataAndType(u,mime);else i.setData(u);}
            else if(mime!=null)i.setType(mime);
            for(Map.Entry<String,String> e:extras.entrySet()){
                String val=e.getValue();if(val.equals("%ROM%"))val=physical();else if(val.equals("%ROMSAF%")||val.equals("%ROMPROVIDER%"))val=testRom.toString();else if(val.contains("%"))throw new IOException("Parámetro de ES-DE no simulable: "+val);
                i.putExtra(e.getKey(),val);
            }
            pendingKey=testKey(currentCandidate.component,cmd);startActivity(i);launchPending=true;testState="Intent enviado · comprueba si cargó el juego";status.setText(testState);
        }catch(Exception e){error(e);}
    }
    private String testKey(String component,String command){try{byte[] b=java.security.MessageDigest.getInstance("SHA-256").digest((component+"\n"+command).getBytes(java.nio.charset.StandardCharsets.UTF_8));return android.util.Base64.encodeToString(b,android.util.Base64.NO_WRAP);}catch(Exception e){throw new IllegalStateException(e);}}
    private String physical()throws Exception{String p=rawPath.getText().toString().trim();if(!p.startsWith("/"))throw new IOException("Introduce la ruta física del juego para %ROM%.");return p;}
    private Uri uriFor(String v)throws Exception{if(v.equals("%ROMSAF%")||v.equals("%ROMPROVIDER%"))return testRom;throw new IOException("URI no simulable: "+v);}
    @Override protected void onResume(){super.onResume();if(launchPending){launchPending=false;new AlertDialog.Builder(this).setTitle("¿Arrancó el juego?").setMessage("Abrir el emulador no basta. Confirma solo si viste el juego cargado. La prueba definitiva es desde ES-DE.").setPositiveButton("Sí, cargó",(d,w)->{testState="Juego cargado en prueba local; falta ES-DE";testedKey=pendingKey;getPreferences(0).edit().putBoolean("verified:"+testedKey,true).apply();if(testLabel!=null)testLabel.setText(testState);msg(testState);}).setNegativeButton("No / solo menú",(d,w)->{testState="No confirmado";if(!pendingKey.isEmpty())getPreferences(0).edit().remove("verified:"+pendingKey).apply();if(testLabel!=null)testLabel.setText(testState);msg(testState);}).show();}}
    private void editPage(){heading("EDITOR DE CONFIGURACIÓN","Edición como borrador. El catálogo no cambia hasta Guardar.");
        LinearLayout c=card(body);button(c,"Editar es_find_rules.xml",TEAL,()->rawEdit(true));button(c,"Editar es_systems.xml",TEAL,()->rawEdit(false));button(c,"Buscar y editar reglas",PINK,this::catalogSearch);button(c,"Nueva regla manual",TEAL,this::newRule);button(c,"Nuevo sistema",TEAL,this::newSystem);button(c,"Gestionar sistemas",PINK,this::manageSystems);button(c,"Editar comandos por consola",PINK,this::systemEditor);button(c,"Limpiar bloques vacíos",GOLD,()->{try{int n=work.emptySystems();if(n==0){msg("No hay bloques de sistema vacíos.");return;}confirm("Limpiar XML","Se eliminarán "+n+" bloques completamente vacíos, sin borrar ningún sistema definido.",()->{try{draft(work.cleanEmptySystems(),"XML limpiado");render("Editar");}catch(Exception e){error(e);}});}catch(Exception e){error(e);}});
        button(c,"Adaptar RetroArch a SAF",GOLD,()->confirm("Perfil SAF","Solo cambia el valor ROM de los comandos RetroArch. El resto se conserva.",()->{try{draft(work.profile(true),"Borrador SAF");render("Inicio");}catch(Exception e){error(e);}}));
        button(c,"Volver a modo normal",MUTED,()->confirm("Perfil normal","Convierte los valores ROM SAF de RetroArch a rutas normales.",()->{try{draft(work.profile(false),"Borrador normal");render("Inicio");}catch(Exception e){error(e);}}));button(c,"Validar XML",GOLD,()->info("Validación",work.validate().detail()));button(c,"Guardar cambios",TEAL,this::saveToFolder);
    }
    private void rawEdit(boolean rules){
        render("Editar XML");body.removeAllViews();heading(rules?Config.RULES:Config.SYSTEMS,"XML completo. Valida antes de aceptar. No modifica el archivo original.");
        EditText ed=field(body,"Contenido",rules?work.rules:work.systems,true);ed.setMaxLines(22);ed.setHorizontallyScrolling(true);ed.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        button(body,"Validar y aceptar borrador",TEAL,()->{try{Config next=new Config(rules?ed.getText().toString():work.rules,rules?work.systems:ed.getText().toString());draft(next,"XML editado");render("Editar");msg("Borrador validado");}catch(Exception e){error(e);}});String initial=rules?work.rules:work.systems;editGuard=()->!initial.equals(ed.getText().toString());button(body,"Cancelar edición",MUTED,()->navigate("Editar"));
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
    private void editCommand(String system,int index,String row){
        render("Comando");body.removeAllViews();heading("EDITAR COMANDO",system);
        int nl=row.indexOf('\n');EditText label=field(body,"Etiqueta",row.substring(0,nl),false);EditText cmd=field(body,"Comando",row.substring(nl+1),true);
        button(body,"Aceptar cambios",TEAL,()->{try{draft(work.replaceCommand(system,index,label.getText().toString(),cmd.getText().toString(),false),"Comando editado");render("Editar");}catch(Exception e){error(e);}});
        button(body,"Eliminar este comando",PINK,()->confirm("Eliminar alternativa","Se elimina solo este comando del borrador; no el sistema ni las ROM.",()->{try{draft(work.replaceCommand(system,index,"","",true),"Alternativa eliminada");render("Editar");}catch(Exception e){error(e);}}));
        editGuard=()->!row.substring(0,nl).equals(label.getText().toString())||!row.substring(nl+1).equals(cmd.getText().toString());button(body,"Cancelar",MUTED,()->navigate("Editar"));
    }
    private void newRule(){
        render("Regla");body.removeAllViews();heading("NUEVA REGLA","Para configuraciones manuales o emuladores aún no instalados.");
        EditText id=field(body,"Identificador de emulador","",false),en=field(body,"Paquete/actividad · uno por línea","",true);
        button(body,"Crear regla",TEAL,()->{try{draft(work.createRule(id.getText().toString().trim(),Arrays.asList(en.getText().toString().split("\n"))),"Regla creada");render("Editar");}catch(Exception e){error(e);}});
        editGuard=()->id.length()>0||en.length()>0;button(body,"Cancelar",MUTED,()->navigate("Editar"));
    }
    private void newSystem(){systemForm(null);}
    private void systemForm(String old){
        render("Sistema");body.removeAllViews();heading(old==null?"NUEVO SISTEMA":"EDITAR SISTEMA",old==null?"Crea una consola y sus propiedades. Luego puedes detectar el emulador o escribir el comando.":"Solo se cambian datos del XML; las carpetas y ROMs no se mueven.");
        String[] m={"","","",".zip .ZIP","",""};try{if(old!=null)m=work.systemMetadata(old);}catch(Exception ex){error(ex);return;}
        final String[] before=m;
        EditText id=field(body,"Identificador interno (ej. mi-consola)",m[0],false);
        EditText full=field(body,"Nombre visible",m[1],false);
        EditText path=field(body,"Ruta ROM (vacía = %ROMPATH%/identificador)",m[2],false);
        EditText ex=field(body,"Extensiones, separadas por espacios",m[3],false);
        EditText platform=field(body,"Plataforma de scraping",m[4],false),theme=field(body,"Tema",m[5],false);
        EditText label=old==null?field(body,"Etiqueta del primer comando","",false):null;
        EditText command=old==null?field(body,"Comando inicial (editable)","PLACEHOLDER %ROM%",true):null;
        if(old==null){
            button(body,"Usar plantilla de otro sistema",PINK,()->{try{List<String> l=work.systemLabels();new AlertDialog.Builder(this).setTitle("Copiar datos y primer comando").setItems(l.toArray(new String[0]),(d,w)->{try{String[] t=work.systemTemplate(Config.systemId(l.get(w)));full.setText(t[0]);ex.setText(t[1]);platform.setText(t[2]);theme.setText(t[3]);label.setText(t[4]);command.setText(t[5]);}catch(Exception e){error(e);}}).setNegativeButton("Cancelar",null).show();}catch(Exception e){error(e);}});
            button(body,"Elegir regla existente",PINK,()->rulePicker(command));
        }
        java.util.function.Consumer<Boolean> save=detect->{try{
            String name=id.getText().toString().trim(),f=full.getText().toString().trim(),p=path.getText().toString().trim(),ext=ex.getText().toString().trim(),pl=platform.getText().toString().trim(),th=theme.getText().toString().trim();
            Config next=old==null?work.createSystem(name,f,p,ext,pl,th,label.getText().toString(),detect?"PLACEHOLDER %ROM%":command.getText().toString()):work.editSystem(old,name,f,p,ext,pl,th);
            draft(next,old==null?"Sistema creado":"Sistema editado");if(detect){preferredSystem=name;render("Detectar");}else render("Editar");
        }catch(Exception e){error(e);}};
        button(body,old==null?"Crear sistema manual":"Aceptar edición",TEAL,()->save.accept(false));
        if(old==null)button(body,"Crear y detectar emulador",TEAL,()->{if(!command.getText().toString().equals("PLACEHOLDER %ROM%"))confirm("Detectar emulador","Se creará sin comando definitivo para añadir la actividad detectada.",()->save.accept(true));else save.accept(true);});
        editGuard=()->!id.getText().toString().equals(before[0])||!full.getText().toString().equals(before[1])||!path.getText().toString().equals(before[2])||!ex.getText().toString().equals(before[3])||!platform.getText().toString().equals(before[4])||!theme.getText().toString().equals(before[5])||(old==null&&(!label.getText().toString().isEmpty()||!command.getText().toString().equals("PLACEHOLDER %ROM%")));
        button(body,"Cancelar",MUTED,()->navigate("Editar"));
    }
    private void rulePicker(EditText command){try{List<String> keys=new ArrayList<>(work.emulatorEntries().keySet());new AlertDialog.Builder(this).setTitle("Regla de emulador").setItems(keys.toArray(new String[0]),(d,w)->command.setText("%EMULATOR_"+keys.get(w)+"% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%")).setNegativeButton("Cancelar",null).show();}catch(Exception e){error(e);}}
    private void manageSystems(){try{List<String> sys=work.systemLabels();new AlertDialog.Builder(this).setTitle("Elige sistema").setItems(sys.toArray(new String[0]),(d,w)->{
        String id=Config.systemId(sys.get(w));new AlertDialog.Builder(this).setTitle(id).setItems(new String[]{"Editar datos del sistema","Añadir comando manual","Detectar emulador","Ver o editar comandos","Duplicar sistema completo","Eliminar sistema del XML"},(d2,k)->{
            if(k==0)systemForm(id);else if(k==1)manualCommand(id);else if(k==2){preferredSystem=id;render("Detectar");}else if(k==3)commandsForSystem(id);else if(k==4)duplicateSystem(id);else confirm("Eliminar sistema","Se retira del XML, sin borrar ninguna ROM o carpeta. Guarda el borrador después si quieres aplicar el cambio.",()->{try{draft(work.removeSystem(id),"Sistema eliminado del borrador");render("Editar");}catch(Exception e){error(e);}});
        }).setNegativeButton("Cancelar",null).show();
    }).setNegativeButton("Cancelar",null).show();}catch(Exception e){error(e);}}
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
    private void backupPage(){heading("SAVE POINTS","Cada escritura crea primero una copia verificada de los dos XML.");
        LinearLayout c=card(body);button(c,"Crear copia del borrador",TEAL,()->async("Creando copia",()->storage.snapshot(work),f->{msg("Copia guardada: "+f.getName());render("Copias");}));button(c,"Exportar borrador ZIP",PINK,()->exportConfig(work));button(c,"Importar ZIP",GOLD,()->pick(IMPORT,"application/zip"));
        if(storage.pending())button(c,"Recuperar copia de operación interrumpida",GOLD,this::recover);
        for(File f:storage.list()){LinearLayout row=card(body);row.addView(text(new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm:ss",Locale.getDefault()).format(new Date(f.lastModified())),16,TEAL,true));row.addView(text(f.getName(),11,MUTED,false));button(row,"Abrir como borrador",TEAL,()->confirm("Restaurar copia","Se cargará como borrador. Los XML de ES-DE no cambian hasta guardar.",()->async("Leyendo copia",()->Storage.readZip(new FileInputStream(f)),copy->{draft(copy,"Copia restaurada como borrador");render("Inicio");})));button(row,"Guardar ZIP fuera de la app",PINK,()->exportBackup(f));}
    }
    private void recover(){confirm("Recuperar operación anterior","Restaurará ambos archivos desde la copia anterior a la escritura interrumpida.",()->async("Recuperando",()->{storage.recover();return true;},unused->{if(directory!=null)loadFolder(directory);else render("Inicio");}));}
    private void pick(int code,String type){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivityForResult(i,code);}
    private void exportConfig(Config c){async("Preparando ZIP",()->storage.snapshot(c),this::exportBackup);}
    private void exportBackup(File f){exportFile=f;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"RetroXML-"+f.getName());startActivityForResult(i,EXPORT);}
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
        EditText b=field(body,github?"Rama, etiqueta o commit":"URL completa de es_systems.xml",old==null?(github?"main":""):github?old.ref:old.systems,false);
        EditText folder=github?field(body,"Carpeta dentro del repositorio (opcional)",old==null?"":old.folder,false):null;
        button(body,"Guardar fuente",TEAL,()->{try{
            SourceSpec spec=github?SourceSpec.github(name.getText().toString(),a.getText().toString(),b.getText().toString(),folder.getText().toString()):SourceSpec.https(name.getText().toString(),a.getText().toString(),b.getText().toString());
            List<SourceSpec> list=sources();if(pos>=0&&pos<list.size())list.set(pos,spec);else list.add(spec);storeSources(list);render("Inicio");downloadDialog();
        }catch(Exception e){error(e);}});
        editGuard=()->true;button(body,"Cancelar",MUTED,()->navigate("Inicio"));
    }
    private void download(SourceSpec spec,String token){async("Descargando configuración",()->spec.download(token),this::offerImport);}
    private void offerImport(Config c)throws Exception{
        Config sanitized=c.cleanEmptySystems();int blanks=c.emptySystems();Config.Report r=sanitized.validate();if(!r.ok())throw new IOException(r.detail());
        Config.Merge m=work.merge(sanitized);new AlertDialog.Builder(this).setTitle("Configuración descargada / importada").setMessage(r.summary()+(blanks>0?"\nLimpiados "+blanks+" bloques vacíos.":"")+"\n\n"+m.summary()+"\n\nConservar actuales mezcla sin sustituir comandos en conflicto. Abrir la copia entera reemplaza solo el borrador, no la carpeta.").setPositiveButton("Conservar y añadir",(d,w)->{try{draft(m.config,"Fusión de catálogo (borrador)");render("Inicio");}catch(Exception e){error(e);}}).setNeutralButton("Abrir copia entera",(d,w)->confirm("Reemplazar borrador","El catálogo actual no se eliminará del dispositivo. Puedes guardar copia primero.",()->{try{storage.snapshot(work);draft(sanitized,"Perfil importado (borrador)");render("Inicio");}catch(Exception e){error(e);}})).setNegativeButton("Cancelar",null).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;Uri u=data.getData();
        try{
            if(request==FOLDER){int flags=data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);getContentResolver().takePersistableUriPermission(u,flags);loadFolder(u);}
            else if(request==IMPORT)async("Leyendo ZIP",()->Storage.readZip(getContentResolver().openInputStream(u)),this::offerImport);
            else if(request==ROM){testRom=u;if(testLabel!=null)testLabel.setText("ROM: "+displayName(u)+"\n"+testState);msg("ROM seleccionada: "+displayName(u));/* Don't recreate wizard or lose edited command. */}
            else if(request==EXPORT&&exportFile!=null){File f=exportFile;async("Exportando copia",()->{try(InputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(u,"rwt")){if(out==null)throw new IOException("No se pudo guardar");byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}return true;},x->msg("Copia ZIP guardada"));}
        }catch(Exception e){error(e);}
    }
}
