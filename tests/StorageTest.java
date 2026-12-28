package com.retroxml.manager;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
public class StorageTest {
  static int n;
  static void check(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("OK "+label);n++;}
  public static void main(String[] args)throws Exception{
    Path p=Paths.get("app/src/main/assets/catalog");
    Config a=new Config(Files.readString(p.resolve(Config.RULES)),Files.readString(p.resolve(Config.SYSTEMS)));
    Path zip=Files.createTempFile("retroxml-", ".zip");
    try(FileOutputStream file=new FileOutputStream(zip.toFile())){Storage.writeZip(a,file);file.getFD().sync();}
    Config b=Storage.readZip(Files.newInputStream(zip));
    check(a.rules.equals(b.rules)&&a.systems.equals(b.systems),"ZIP de copia conserva bytes de los dos XML");
    Config damaged=new Config(a.rules,"<systemList><system><name>ags</name><command label='A'/><command label='B'/></system></systemList>");
    Config partial=damaged.replaceCommand("ags",1,"B","launch-b %ROM%",false);
    try(FileOutputStream file=new FileOutputStream(zip.toFile())){Storage.writeZip(partial,file);}
    Config resumed=Storage.readZipUnchecked(Files.newInputStream(zip));
    check(resumed.systems.equals(partial.systems)&&resumed.rules.equals(partial.rules)
        &&resumed.validate().problems.get(0).index==0,"El borrador conserva la reparación y el error pendiente al reabrir");
    boolean partialRejected=false;
    try{Storage.readZip(Files.newInputStream(zip));}catch(IOException e){partialRejected=e.getMessage().contains("Comando vacío: ags");}
    check(partialRejected,"La lectura validada no acepta un borrador incompleto");
    Config completed=resumed.replaceCommand("ags",0,"A","launch-a %ROM%",false);
    try(FileOutputStream file=new FileOutputStream(zip.toFile())){Storage.writeZip(completed,file);}
    check(Storage.readZip(Files.newInputStream(zip)).commandsFor("ags").equals(Arrays.asList("A\nlaunch-a %ROM%","B\nlaunch-b %ROM%")),
        "Se puede continuar la reparación tras reabrir sin perder la orden corregida");
    Config invalid=new Config(a.rules,"<systemList>");
    try(FileOutputStream file=new FileOutputStream(zip.toFile())){Storage.writeZip(invalid,file);file.getFD().sync();}
    check(Storage.readZipUnchecked(Files.newInputStream(zip)).systems.equals(invalid.systems),"Copia de recuperación conserva original inválido");
    boolean rejected=false;try{Storage.readZip(Files.newInputStream(zip));}catch(Exception e){rejected=true;}check(rejected,"No permite importar ZIP inválido como borrador");
    try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(zip))){z.putNextEntry(new ZipEntry(Config.RULES));z.write(a.rules.getBytes());z.closeEntry();}
    rejected=false;try{Storage.readZip(Files.newInputStream(zip));}catch(Exception e){rejected=true;}check(rejected,"Rechaza copia incompleta");
    try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(zip))){
      z.putNextEntry(new ZipEntry("__MACOSX/._es_systems.xml"));z.write(new byte[]{0,(byte)0xff,(byte)0xfe,18});z.closeEntry();
      z.putNextEntry(new ZipEntry(Config.RULES));z.write(a.rules.getBytes(java.nio.charset.StandardCharsets.UTF_8));z.closeEntry();
      z.putNextEntry(new ZipEntry(Config.SYSTEMS));z.write(a.systems.getBytes(java.nio.charset.StandardCharsets.UTF_8));z.closeEntry();
    }
    b=Storage.readZip(Files.newInputStream(zip));
    check(a.rules.equals(b.rules)&&a.systems.equals(b.systems),"Ignora metadatos binarios ajenos sin cambiar los XML");
    try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(zip))){
      z.putNextEntry(new ZipEntry(Config.RULES));z.write(a.rules.getBytes(java.nio.charset.StandardCharsets.UTF_8));z.closeEntry();
      z.putNextEntry(new ZipEntry(Config.SYSTEMS));z.write(new byte[]{(byte)0xff,(byte)0xfe});z.closeEntry();
    }
    rejected=false;try{Storage.readZip(Files.newInputStream(zip));}catch(Exception e){rejected=true;}check(rejected,"XML real no UTF-8 sigue rechazado");
    try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(zip))){
      z.putNextEntry(new ZipEntry("metadata.bin"));z.write(new byte[Config.LIMIT+1]);z.closeEntry();
      z.putNextEntry(new ZipEntry(Config.RULES));z.write(a.rules.getBytes(java.nio.charset.StandardCharsets.UTF_8));z.closeEntry();
      z.putNextEntry(new ZipEntry(Config.SYSTEMS));z.write(a.systems.getBytes(java.nio.charset.StandardCharsets.UTF_8));z.closeEntry();
    }
    rejected=false;try{Storage.readZip(Files.newInputStream(zip));}catch(Exception e){rejected=true;}check(rejected,"Metadatos ignorados conservan límite de tamaño");
    Config edit=a.replaceEntries("PPSSPP",Arrays.asList("org.ppsspp.ppsspp/.PpssppActivity","org.ppsspp.ppssppgold/org.ppsspp.ppsspp.PpssppActivity"));
    check(edit.emulatorEntries().get("PPSSPP").get(0).startsWith("org.ppsspp.ppsspp/"),"Orden editable de actividades");
    check(edit.systems.equals(a.systems),"Edición de regla conserva sistemas");
    List<String> rows=a.commandsFor("psp");
    Config rename=a.replaceCommand("psp",0,"Nuevo nombre",rows.get(0).substring(rows.get(0).indexOf('\n')+1),false);
    check(rename.commandsFor("psp").get(0).startsWith("Nuevo nombre\n")&&rename.validate().commands==a.validate().commands,"Edición de etiqueta sin perder comandos");
    if(rows.size()>1){Config removed=a.replaceCommand("psp",0,"","",true);check(removed.validate().commands==747&&removed.rules.equals(a.rules),"Elimina solo comando elegido");}
    Files.delete(zip);System.out.println(n+" pruebas aprobadas");
  }
}
