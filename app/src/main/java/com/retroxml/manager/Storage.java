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
    private Uri child(Uri tree,String name)throws Exception{
        String id=DocumentsContract.getTreeDocumentId(tree);
        Uri list=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
        String[] cols={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE};
        Uri hit=null;
        try(Cursor cur=resolver.query(list,cols,null,null,null)){
            if(cur==null)throw new IOException("No se puede listar la carpeta");
            while(cur.moveToNext())if(name.equals(cur.getString(1))){
                if(hit!=null)throw new IOException("Nombre duplicado: "+name);
                if(DocumentsContract.Document.MIME_TYPE_DIR.equals(cur.getString(2)))throw new IOException(name+" no es archivo");
                hit=DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(0));
            }
        }return hit;
    }
    public Config load(Uri dir)throws Exception{
        Uri a=child(dir,Config.RULES),b=child(dir,Config.SYSTEMS);
        if(a==null||b==null)throw new IOException("Selecciona la carpeta custom_systems que contiene los dos XML.");
        return new Config(Config.read(resolver.openInputStream(a)),Config.read(resolver.openInputStream(b)));
    }
    public int present(Uri dir)throws Exception{return (child(dir,Config.RULES)==null?0:1)+(child(dir,Config.SYSTEMS)==null?0:1);}
    public Config initialize(Uri tree,Config c)throws Exception{
        if(pending())throw new IOException("Recupera antes la operación pendiente");
        if(present(tree)!=0)throw new IOException("La carpeta ya contiene algún XML. No se sobrescribirá.");
        if(!c.validate().ok())throw new IOException(c.validate().detail());
        Uri parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));List<Uri> created=new ArrayList<>();
        try{
            Uri a=DocumentsContract.createDocument(resolver,parent,"text/xml",Config.RULES);if(a==null)throw new IOException("No se pudo crear "+Config.RULES);created.add(a);
            Uri b=DocumentsContract.createDocument(resolver,parent,"text/xml",Config.SYSTEMS);if(b==null)throw new IOException("No se pudo crear "+Config.SYSTEMS);created.add(b);
            write(tree,Config.RULES,c.rules);write(tree,Config.SYSTEMS,c.systems);Config actual=load(tree);if(!same(c,actual))throw new IOException("La comprobación no coincide");return actual;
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
    public File[] list(){File[] f=backups.listFiles((dir,name)->name.endsWith(".zip"));if(f==null)return new File[0];Arrays.sort(f,Comparator.comparingLong(File::lastModified).reversed());return f;}
    public boolean pending(){return new File(state,"pending.txt").exists();}
    void textFile(File f,String s)throws Exception{File tmp=new File(f.getParentFile(),f.getName()+".tmp");try(FileOutputStream o=new FileOutputStream(tmp)){o.write(s.getBytes(StandardCharsets.UTF_8));o.getFD().sync();}if(!tmp.renameTo(f))throw new IOException("No se pudo guardar registro");}
    String readFile(File f)throws Exception{return Config.read(new FileInputStream(f));}
    private void write(Uri tree,String name,String data)throws Exception {
        Uri u=child(tree,name);
        if(u==null)throw new IOException("El archivo desapareció: "+name);
        try(OutputStream o=resolver.openOutputStream(u,"rwt")){if(o==null)throw new IOException("Sin permiso de escritura");o.write(data.getBytes(StandardCharsets.UTF_8));o.flush();}
    }
    public synchronized File commit(Uri tree,Config expected,Config next)throws Exception {
        if(pending())throw new IOException("Hay una operación interrumpida. Recupera la copia antes de continuar.");
        if(!next.validate().ok())throw new IOException(next.validate().detail());
        Config now=load(tree);if(!same(now,expected))throw new IOException("Los archivos cambiaron externamente. Recarga antes de guardar.");
        File backup=newBackup(now);File journal=new File(state,"pending.txt");
        textFile(journal,tree.toString()+"\n"+backup.getName());
        try {
            if(!now.rules.equals(next.rules))write(tree,Config.RULES,next.rules);
            if(!now.systems.equals(next.systems))write(tree,Config.SYSTEMS,next.systems);
            if(!same(load(tree),next))throw new IOException("La lectura de comprobación no coincide.");
            if(!journal.delete())throw new IOException("No se pudo cerrar el registro");
            return backup;
        }catch(Exception e){
            try{
                write(tree,Config.RULES,now.rules);write(tree,Config.SYSTEMS,now.systems);
                if(same(load(tree),now))journal.delete();
            }catch(Exception ignored){}
            throw new IOException("No se guardó correctamente. Copia disponible: "+backup.getName()+". "+e.getMessage(),e);
        }
    }
    public synchronized void recover()throws Exception{
        File journal=new File(state,"pending.txt");String[] x=readFile(journal).split("\n");
        if(x.length!=2||!x[1].matches("[0-9]+-[0-9a-f]{6}\\.zip"))throw new IOException("Registro no válido");
        Uri tree=Uri.parse(x[0]);Config old=readZipUnchecked(new FileInputStream(new File(backups,x[1])));
        // Caller explicitly requests rollback.
        write(tree,Config.RULES,old.rules);write(tree,Config.SYSTEMS,old.systems);
        if(!same(load(tree),old))throw new IOException("Recuperación no verificada; conserva el ZIP");
        if(!journal.delete())throw new IOException("No se pudo cerrar el registro");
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
            ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;
            while((n=z.read(buf))!=-1){total+=n;if(total>Config.LIMIT*2+65536||o.size()+n>Config.LIMIT)throw new IOException("ZIP demasiado grande");o.write(buf,0,n);}
            String text=Config.decode(o.toByteArray());
            if(Config.RULES.equals(e.getName())){if(a!=null)throw new IOException("Regla duplicada en ZIP");a=text;}
            if(Config.SYSTEMS.equals(e.getName())){if(b!=null)throw new IOException("Sistema duplicado en ZIP");b=text;}
            z.closeEntry();
        }}
        if(a==null||b==null)throw new IOException("El ZIP debe contener los dos XML en la raíz");
        return new Config(a,b);
    }
}
