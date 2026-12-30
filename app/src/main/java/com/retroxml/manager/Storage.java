package com.retroxml.manager;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** A directory grant, never MANAGE_EXTERNAL_STORAGE. Compare before commit, journal and read back. */
public final class Storage {
    final Context ctx; final ContentResolver resolver; final File state, backups;
    public Storage(Context c){ctx=c;resolver=c.getContentResolver();state=new File(c.getFilesDir(),"xmlstate");backups=new File(state,"backups");backups.mkdirs();}
    // A selected subdirectory may use a tree URI for the parent grant plus a document ID.
    static String folderId(Uri tree){
        List<String> segments=tree.getPathSegments();
        if(segments.size()>=4&&"tree".equals(segments.get(0))&&"document".equals(segments.get(2)))return DocumentsContract.getDocumentId(tree);
        return DocumentsContract.getTreeDocumentId(tree);
    }
    static String folderDescription(Uri tree){
        if(tree==null)return "";
        String id=folderId(tree);
        return id.startsWith("primary:")?"Almacenamiento interno/"+id.substring(8):id;
    }
    static boolean sameDocument(Uri a,Uri b){
        return a!=null&&b!=null&&Objects.equals(a.getAuthority(),b.getAuthority())&&DocumentsContract.getDocumentId(a).equals(DocumentsContract.getDocumentId(b));
    }
    private static String fallbackName(Uri tree){
        String id=folderId(tree);int i=Math.max(id.lastIndexOf('/'),id.lastIndexOf(':'));return id.substring(i+1);
    }
    static final class FolderInfo{
        final Uri target,customSystems;final String name,description;final int count;
        FolderInfo(Uri t,Uri custom,String n,String d,int c){target=t;customSystems=custom;name=n;description=d;count=c;}
        boolean isCustom(){return "custom_systems".equals(name);}
        boolean isEsdeParent(){return "ES-DE".equalsIgnoreCase(name)||"ESDE".equalsIgnoreCase(name);}
        boolean mayInitialize(){return count==0&&customSystems==null&&!isEsdeParent();}
    }
    private static final String[] COLS={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE};
    private Uri document(Uri folder){return DocumentsContract.buildDocumentUriUsingTree(folder,folderId(folder));}
    private Uri child(Uri tree,String name,boolean directory)throws Exception{
        Uri list=DocumentsContract.buildChildDocumentsUriUsingTree(tree,folderId(tree));Uri hit=null;
        try(Cursor cur=resolver.query(list,COLS,null,null,null)){
            if(cur==null)throw new IOException("No se puede listar la carpeta");
            while(cur.moveToNext())if(name.equals(cur.getString(1))){
                if(hit!=null)throw new IOException("Nombre duplicado: "+name);
                boolean isDir=DocumentsContract.Document.MIME_TYPE_DIR.equals(cur.getString(2));
                if(directory!=isDir)throw new IOException(name+(directory?" no es una carpeta":" no es archivo"));
                hit=DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(0));
            }
        }return hit;
    }
    private Uri child(Uri tree,String name)throws Exception{return child(tree,name,false);}
    FolderInfo inspectFolder(Uri tree)throws Exception{
        String name=fallbackName(tree);
        try(Cursor cur=resolver.query(document(tree),COLS,null,null,null)){if(cur!=null&&cur.moveToFirst()){if(cur.getString(2)!=null&&!DocumentsContract.Document.MIME_TYPE_DIR.equals(cur.getString(2)))throw new IOException("Selecciona una carpeta, no un archivo");if(cur.getString(1)!=null&&!cur.getString(1).isEmpty())name=cur.getString(1);}}catch(RuntimeException ignored){/* Some providers expose children but not root metadata. */}
        String desc=folderDescription(tree);if(!desc.endsWith(name))desc=name+" · "+desc;
        Uri custom="custom_systems".equals(name)?null:child(tree,"custom_systems",true);
        return new FolderInfo(tree,custom,name,desc,present(tree));
    }
    private Uri[] pairUris(Uri dir)throws Exception{
        Uri a=child(dir,Config.RULES),b=child(dir,Config.SYSTEMS);
        if(a==null||b==null)throw new IOException("Selecciona la carpeta custom_systems que contiene los dos XML.");
        if(sameDocument(a,b))throw new IOException("El proveedor devolvió el mismo documento para ambos XML.");
        return new Uri[]{a,b};
    }
    private byte[] readBytes(Uri uri)throws Exception{
        try(InputStream in=resolver.openInputStream(uri)){
            if(in==null)throw new IOException("No se puede leer el XML");
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
            while((n=in.read(buffer))!=-1){if(out.size()+n>Config.LIMIT)throw new IOException("XML demasiado grande");out.write(buffer,0,n);}
            return out.toByteArray();
        }
    }
    private Config loadPair(Uri[] u)throws Exception{return new Config(Config.decode(readBytes(u[0])),Config.decode(readBytes(u[1])));}
    public Config load(Uri dir)throws Exception{return loadPair(pairUris(dir));}
    /** Reads the exact two documents selected with ACTION_OPEN_DOCUMENT. */
    public Config loadDocuments(Uri rules,Uri systems)throws Exception{
        if(rules==null||systems==null||sameDocument(rules,systems))throw new IOException("Selecciona dos archivos XML originales distintos.");
        return loadPair(new Uri[]{rules,systems});
    }
    public int present(Uri dir)throws Exception{return (child(dir,Config.RULES)==null?0:1)+(child(dir,Config.SYSTEMS)==null?0:1);}
    private static final String[] NAMES={Config.RULES,Config.SYSTEMS};
    public synchronized Config initialize(Uri tree,Config c)throws Exception{
        if(pending())throw new IOException("Recupera antes la operación pendiente");
        FolderInfo info=inspectFolder(tree);
        if(!info.mayInitialize())throw new IOException("No se puede inicializar esta carpeta. Elige custom_systems vacía, sin XML preexistentes.");
        if(!c.validate().ok())throw new IOException(c.validate().detail());
        Uri parent=document(tree);List<Uri> created=new ArrayList<>();
        try{
            for(String name:NAMES){Uri u=DocumentsContract.createDocument(resolver,parent,"text/xml",name);if(u==null)throw new IOException("No se pudo crear "+name);created.add(u);}
            Uri[] actual=pairUris(tree);Uri[] own=created.toArray(new Uri[0]);
            // Some providers auto-rename a new file if another file with that name appeared.
            // Write only to the two identities just created, never to a competing existing file.
            checkIdentities(actual,own);
            writeUri(own[0],c.rules);writeUri(own[1],c.systems);
            checkIdentities(pairUris(tree),own);
            Config written=loadPair(own);if(!same(c,written))throw new IOException("La comprobación no coincide");return written;
        }catch(Exception e){for(Uri u:created)try{DocumentsContract.deleteDocument(resolver,u);}catch(Exception ignored){}throw new IOException("No se completó la creación. Revisa la carpeta; no se modificaron XML preexistentes. "+e.getMessage(),e);}
    }
    public boolean same(Config a,Config b){return a.rules.equals(b.rules)&&a.systems.equals(b.systems);}
    private File newBackup(Config c)throws Exception{
        File f=new File(backups,System.currentTimeMillis()+"-"+UUID.randomUUID().toString().substring(0,6)+".zip");
        File tmp=new File(backups,f.getName()+".tmp");try(FileOutputStream s=new FileOutputStream(tmp)){writeZip(c,s);s.getFD().sync();}
        if(!tmp.renameTo(f))throw new IOException("No se pudo guardar copia");
        if(!same(c,readZipUnchecked(new FileInputStream(f))))throw new IOException("Copia no verificable");
        return f;
    }
    public File snapshot(Config c)throws Exception{return newBackup(c);}
    public File[] list(){
        File[] files=backups.listFiles(f->f.isFile()&&f.getName().endsWith(".zip"));if(files==null)return new File[0];
        Arrays.sort(files,Comparator.comparingLong(File::lastModified).reversed().thenComparing(File::getName,Comparator.reverseOrder()));return files;
    }
    /** A stable compact identity avoids showing two different backups as the same timestamp. */
    static Map<String,String> backupLabels(File[] files){
        java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm:ss",Locale.getDefault());
        Map<String,String> labels=new LinkedHashMap<>();Map<String,Integer> counts=new HashMap<>();
        for(File f:files){
            String name=f.getName(),ref=name;
            if(name.matches("[0-9]+-[0-9a-f]{6}\\.zip"))ref=name.substring(name.length()-10,name.length()-4).toUpperCase(Locale.ROOT);
            String label=format.format(new Date(f.lastModified()))+" · "+ref;
            labels.put(name,label);counts.put(label,counts.getOrDefault(label,0)+1);
        }
        // Unlikely but possible: identical short IDs or a copied file with the same timestamp.
        Set<String> used=new HashSet<>();
        for(Map.Entry<String,String> e:labels.entrySet()){
            String label=e.getValue();if(counts.get(label)>1)label+=" · "+e.getKey();
            String distinct=label;int i=2;while(!used.add(distinct))distinct=label+" ("+(i++)+")";
            e.setValue(distinct);
        }
        return labels;
    }
    /** Returns only a bounded, exact local backup selected by name; never a supplied path. */
    byte[] exportBytes(String name)throws IOException{
        if(name==null||!name.endsWith(".zip")||!name.equals(new File(name).getName()))throw new IOException("Selecciona de nuevo la copia ZIP.");
        File f=new File(backups,name).getCanonicalFile();
        if(!backups.getCanonicalFile().equals(f.getParentFile())||!name.equals(f.getName())||!f.isFile())throw new IOException("La copia seleccionada ya no está disponible.");
        try(InputStream in=new FileInputStream(f);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1){if(out.size()+n>Config.LIMIT*2+65536)throw new IOException("Copia ZIP demasiado grande");out.write(buf,0,n);}
            return out.toByteArray();
        }
    }
    static String exportHash(byte[] bytes)throws Exception{return java.util.Base64.getEncoder().encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));}
    public boolean pending(){return new File(state,"pending.txt").exists();}
    void textFile(File f,String s)throws Exception{File tmp=new File(f.getParentFile(),f.getName()+".tmp");try(FileOutputStream o=new FileOutputStream(tmp)){o.write(s.getBytes(StandardCharsets.UTF_8));o.getFD().sync();}if(!tmp.renameTo(f))throw new IOException("No se pudo guardar registro");}
    String readFile(File f)throws Exception{return Config.read(new FileInputStream(f));}
    private void writeUri(Uri u,String data)throws Exception {
        try(OutputStream o=resolver.openOutputStream(u,"rwt")){if(o==null)throw new IOException("Sin permiso de escritura");o.write(data.getBytes(StandardCharsets.UTF_8));o.flush();}
    }
    private void checkIdentities(Uri[] found,Uri[] expected)throws IOException{
        for(int i=0;i<2;i++)if(!sameDocument(found[i],expected[i]))throw new IOException("Cambió la identidad de "+NAMES[i]+". No se sobrescribió otro documento.");
    }
    private void checkCurrent(Uri tree,Uri[] documents,Config expected)throws Exception{
        checkIdentities(pairUris(tree),documents);
        if(!same(loadPair(documents),expected))throw new IOException("Los archivos cambiaron externamente. Recarga antes de guardar.");
    }
    private void checkCurrentDocuments(Uri[] documents,Config expected)throws Exception{
        if(documents[0]==null||documents[1]==null||documents[0].equals(documents[1]))throw new IOException("Los dos documentos originales ya no están disponibles.");
        if(!same(loadPair(documents),expected))throw new IOException("Los XML seleccionados han cambiado fuera de RetroXML. Ábrelos de nuevo antes de guardar.");
    }
    private void journalDocuments(Uri[] documents,File backup,int touched)throws Exception{
        org.json.JSONObject j=new org.json.JSONObject();
        j.put("version",3);j.put("direct",true);j.put("backup",backup.getName());j.put("rules",documents[0].toString());j.put("systems",documents[1].toString());j.put("touched",touched);
        textFile(journalFile(),j.toString());
    }
    private void rollbackDocuments(Uri[] documents,Config old,Config next,int touched)throws Exception{
        if(touched==0)return;
        List<String> conflicts=new ArrayList<>();
        for(int i=0;i<2;i++)if((touched&(1<<i))!=0)try{
            byte[] current=readBytes(documents[i]),original=value(old,i).getBytes(StandardCharsets.UTF_8),intended=value(next,i).getBytes(StandardCharsets.UTF_8);
            if(Arrays.equals(current,original))continue;
            if(!prefix(current,intended))throw new IOException("El archivo cambió después de la escritura. Se conservó su contenido y la copia anterior.");
            writeUri(documents[i],value(old,i));
            if(!Arrays.equals(readBytes(documents[i]),original))throw new IOException("No se verificó la recuperación del XML");
        }catch(Exception e){conflicts.add(NAMES[i]+": "+e.getMessage());}
        if(!conflicts.isEmpty())throw new IOException(String.join(" / ",conflicts));
    }
    private File journalFile(){return new File(state,"pending.txt");}
    private File intendedFile(){return new File(state,"pending-next.zip");}
    private static String value(Config c,int index){return index==0?c.rules:c.systems;}
    private void writeIntended(Config c)throws Exception{
        File tmp=new File(state,"pending-next.zip.tmp");
        try(FileOutputStream s=new FileOutputStream(tmp)){writeZip(c,s);s.getFD().sync();}
        if(!tmp.renameTo(intendedFile())||!same(c,readZipUnchecked(new FileInputStream(intendedFile()))))throw new IOException("No se pudo verificar el registro de destino");
    }
    private void journal(Uri tree,Uri[] documents,File backup,int touched)throws Exception{
        org.json.JSONObject j=new org.json.JSONObject();
        j.put("version",2);j.put("tree",tree.toString());j.put("backup",backup.getName());j.put("rules",documents[0].toString());j.put("systems",documents[1].toString());j.put("touched",touched);
        textFile(journalFile(),j.toString());
    }
    private void finishJournal()throws IOException{
        if(!journalFile().delete())throw new IOException("No se pudo cerrar el registro");
        // Not a visible backup; the original .zip remains in backups.
        intendedFile().delete();
    }
    private static boolean prefix(byte[] actual,byte[] intended){
        if(actual.length>intended.length)return false;
        for(int i=0;i<actual.length;i++)if(actual[i]!=intended[i])return false;
        return true;
    }
    private void rollback(Uri tree,Uri[] documents,Config old,Config next,int touched)throws Exception{
        if(touched==0)return;
        // Restore only files the transaction attempted; try each independently and preserve any
        // unexpected external contents or replacement documents instead of forcing a rollback.
        List<String> conflicts=new ArrayList<>();
        for(int i=0;i<2;i++)if((touched&(1<<i))!=0)try{
            if(!sameDocument(child(tree,NAMES[i]),documents[i]))throw new IOException("Cambió la identidad de "+NAMES[i]);
            byte[] current=readBytes(documents[i]),original=value(old,i).getBytes(StandardCharsets.UTF_8),intended=value(next,i).getBytes(StandardCharsets.UTF_8);
            if(Arrays.equals(current,original))continue;
            if(!prefix(current,intended))throw new IOException(NAMES[i]+" cambió después de la escritura. Se conservó su contenido y la copia anterior.");
            writeUri(documents[i],value(old,i));
            if(!Arrays.equals(readBytes(documents[i]),original))throw new IOException("No se verificó la recuperación de "+NAMES[i]);
        }catch(Exception e){conflicts.add(NAMES[i]+": "+e.getMessage());}
        if(!conflicts.isEmpty())throw new IOException(String.join(" / ",conflicts));
    }
    public synchronized File commit(Uri tree,Config expected,Config next)throws Exception {
        if(pending())throw new IOException("Hay una operación interrumpida. Recupera la copia antes de continuar.");
        if(!next.validate().ok())throw new IOException(next.validate().detail());
        Uri[] documents=pairUris(tree);Config now=loadPair(documents);
        if(!same(now,expected))throw new IOException("Los archivos cambiaron externamente. Recarga antes de guardar.");
        File backup=newBackup(now);writeIntended(next);int touched=0;journal(tree,documents,backup,touched);
        try {
            checkCurrent(tree,documents,now);
            if(!now.rules.equals(next.rules)){
                journal(tree,documents,backup,touched|1);touched|=1;writeUri(documents[0],next.rules);
                checkCurrent(tree,documents,new Config(next.rules,now.systems));
            }
            if(!now.systems.equals(next.systems)){
                checkCurrent(tree,documents,new Config(next.rules,now.systems));
                journal(tree,documents,backup,touched|2);touched|=2;writeUri(documents[1],next.systems);
            }
            checkCurrent(tree,documents,next);
        }catch(Exception e){
            String status;
            try{rollback(tree,documents,now,next,touched);finishJournal();status="Se restauraron solo los archivos modificados por esta operación.";}
            catch(Exception recovery){status="Recuperación pendiente: "+recovery.getMessage()+". Se mantiene la copia anterior y no se fuerza la escritura.";}
            throw new IOException("No se guardó correctamente. "+e.getMessage()+" "+status+" Copia: "+backup.getName(),e);
        }
        // If recording completion fails, don't roll back a pair already verified as saved.
        finishJournal();return backup;
    }
    /** Saves back to the exact XML document URIs selected by the user. */
    public synchronized File commitDocuments(Uri rules,Uri systems,Config expected,Config next)throws Exception{
        if(pending())throw new IOException("Recupera antes la operación pendiente.");
        if(rules==null||systems==null||sameDocument(rules,systems))throw new IOException("Los XML originales seleccionados deben ser dos documentos distintos.");
        Config now=loadDocuments(rules,systems);
        if(!same(now,expected))throw new IOException("Los XML seleccionados han cambiado desde que los abriste. Vuelve a abrirlos para no sobrescribir cambios externos.");
        if(!next.validate().ok())throw new IOException(next.validate().detail());
        File backup=newBackup(now);Uri[] documents={rules,systems};writeIntended(next);int touched=0;journalDocuments(documents,backup,touched);
        try{
            checkCurrentDocuments(documents,now);
            if(!now.rules.equals(next.rules)){
                journalDocuments(documents,backup,touched|1);touched|=1;writeUri(documents[0],next.rules);
                checkCurrentDocuments(documents,new Config(next.rules,now.systems));
            }
            if(!now.systems.equals(next.systems)){
                checkCurrentDocuments(documents,new Config(next.rules,now.systems));
                journalDocuments(documents,backup,touched|2);touched|=2;writeUri(documents[1],next.systems);
            }
            checkCurrentDocuments(documents,next);
        }catch(Exception e){
            String status;
            try{rollbackDocuments(documents,now,next,touched);finishJournal();status="Se restauraron solo los XML modificados por esta operación.";}
            catch(Exception recovery){status="Recuperación pendiente: "+recovery.getMessage()+". Se conserva la copia anterior y no se fuerza la escritura.";}
            throw new IOException("No se guardaron los XML seleccionados. "+e.getMessage()+" "+status+" Copia: "+backup.getName(),e);
        }
        finishJournal();return backup;
    }
    boolean pendingIsLegacy()throws Exception{return !readFile(journalFile()).trim().startsWith("{");}
    boolean pendingIsDirect()throws Exception{
        String raw=readFile(journalFile());
        return raw.trim().startsWith("{")&&new org.json.JSONObject(raw).optBoolean("direct",false);
    }
    Uri pendingTarget()throws Exception{
        String raw=readFile(journalFile());
        if(!raw.trim().startsWith("{"))return Uri.parse(raw.split("\n",2)[0]);
        org.json.JSONObject j=new org.json.JSONObject(raw);
        return Uri.parse(j.optBoolean("direct",false)?j.getString("rules"):j.getString("tree"));
    }
    public synchronized Uri recover()throws Exception{
        String raw=readFile(journalFile());
        if(!raw.trim().startsWith("{")){
            // Legacy 1.5 and earlier: take a fresh backup before an explicitly requested restore.
            String[] x=raw.split("\n");
            if(x.length!=2||!x[1].matches("[0-9]+-[0-9a-f]{6}\\.zip"))throw new IOException("Registro no válido");
            Uri tree=Uri.parse(x[0]);Config old=readZipUnchecked(new FileInputStream(new File(backups,x[1])));
            Uri[] docs=pairUris(tree);Config current=loadPair(docs);newBackup(current);
            if(!same(current,old)){checkCurrent(tree,docs,current);writeUri(docs[0],old.rules);checkCurrent(tree,docs,new Config(old.rules,current.systems));writeUri(docs[1],old.systems);}
            checkCurrent(tree,docs,old);finishJournal();return tree;
        }
        org.json.JSONObject j=new org.json.JSONObject(raw);
        int version=j.getInt("version");if(version!=2&&version!=3)throw new IOException("Registro no válido");
        String name=j.getString("backup");if(!name.matches("[0-9]+-[0-9a-f]{6}\\.zip"))throw new IOException("Registro no válido");
        Uri[] docs={Uri.parse(j.getString("rules")),Uri.parse(j.getString("systems"))};
        int touched=j.getInt("touched");if(touched<0||touched>3)throw new IOException("Registro no válido");
        Config old=readZipUnchecked(new FileInputStream(new File(backups,name))),next=readZipUnchecked(new FileInputStream(intendedFile()));
        if(version==3&&j.optBoolean("direct",false)){
            boolean alreadySaved=false;try{alreadySaved=same(loadPair(docs),next);}catch(Exception ignored){}
            if(!alreadySaved)rollbackDocuments(docs,old,next,touched);
            finishJournal();return docs[0];
        }
        if(version!=2)throw new IOException("Registro no válido");
        Uri tree=Uri.parse(j.getString("tree"));
        boolean alreadySaved=false;try{checkIdentities(pairUris(tree),docs);alreadySaved=same(loadPair(docs),next);}catch(Exception ignored){}
        if(!alreadySaved)rollback(tree,docs,old,next,touched);
        finishJournal();return tree;
    }
    static void writeZip(Config c,OutputStream out)throws Exception{
        try(ZipOutputStream z=new ZipOutputStream(new FilterOutputStream(out){@Override public void close()throws IOException{flush();}})){
            for(String name:new String[]{Config.RULES,Config.SYSTEMS}){
                z.putNextEntry(new ZipEntry(name));z.write((name.equals(Config.RULES)?c.rules:c.systems).getBytes(StandardCharsets.UTF_8));z.closeEntry();
            }
        }
    }
    static Config readZip(InputStream in)throws Exception{Config c=readZipUnchecked(in);if(!c.validate().ok())throw new IOException(c.validate().detail());return c;}
    static Config readZipUnchecked(InputStream in)throws Exception{
        if(in==null)throw new IOException("ZIP no disponible");
        String a=null,b=null;int entries=0,total=0;
        try(ZipInputStream z=new ZipInputStream(in)){ZipEntry e;while((e=z.getNextEntry())!=null){
            if(++entries>30)throw new IOException("Demasiadas entradas");
            boolean isRules=Config.RULES.equals(e.getName()),isSystems=Config.SYSTEMS.equals(e.getName());
            boolean wanted=isRules||isSystems;
            if(wanted&&e.isDirectory())throw new IOException("El XML del ZIP no puede ser una carpeta");
            if(isRules&&a!=null)throw new IOException("Regla duplicada en ZIP");
            if(isSystems&&b!=null)throw new IOException("Sistema duplicado en ZIP");
            ByteArrayOutputStream o=wanted?new ByteArrayOutputStream():null;byte[] buf=new byte[8192];int n,size=0;
            // Do not decode unrelated metadata as UTF-8 XML, but count all inflated bytes.
            while((n=z.read(buf))!=-1){total+=n;size+=n;if(total>Config.LIMIT*2+65536||size>Config.LIMIT)throw new IOException("ZIP demasiado grande");if(wanted)o.write(buf,0,n);}
            if(isRules)a=Config.decode(o.toByteArray());
            if(isSystems)b=Config.decode(o.toByteArray());
            z.closeEntry();
        }}
        if(a==null||b==null)throw new IOException("El ZIP debe contener los dos XML en la raíz");
        return new Config(a,b);
    }
}
