package com.retroxml.manager;
import java.nio.file.*;
import java.util.*;
public class ConfigTest{
 static int n;
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);n++;System.out.println("OK "+label);}
 public static void main(String[] args)throws Exception{
    Path p=Paths.get("app/src/main/assets/catalog");
    Config c=new Config(Files.readString(p.resolve(Config.RULES)),Files.readString(p.resolve(Config.SYSTEMS)));
    Config.Report r=c.validate();check(r.ok(),"XML reales validados: "+r.errors);
    check(r.emulators==106&&r.systems==195&&r.commands==748,"Conserva 106 reglas / 195 sistemas / 748 comandos");
    check(r.retroNormal==432&&r.retroSaf==0,"Perfil oficial normal");
    Config s=c.profile(true);check(s.validate().retroNormal==0&&s.validate().retroSaf==432,"Conversión 432 comandos");
    check(c.rules.equals(s.rules),"Reglas idénticas en SAF");
    check(s.validate().commands==r.commands,"Sin comandos eliminados");
    Config d=c.add("TEST-EMU","com.example.emu/com.example.emu.GameActivity","psp","Test Emu","%EMULATOR_TEST-EMU% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%");
    check(d.validate().emulators==107&&d.validate().commands==749,"Añadir regla y comando");
    check(d.systemLabels().equals(c.systemLabels()),"Sistemas y nombres conservados");
    check(d.emulatorEntries().get("TEST-EMU").size()==1,"Componente único");
    Config dup=d.add("TEST-EMU","com.example.emu/com.example.emu.GameActivity","psp","Test Emu","%EMULATOR_TEST-EMU% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%");
    check(dup.validate().commands==749&&dup.emulatorEntries().get("TEST-EMU").size()==1,"No duplica");
    boolean rejected=false;try{d.add("TEST-EMU","com.example.emu/com.example.emu.GameActivity","psp","Test Emu","%EMULATOR_TEST-EMU%");}catch(Exception e){rejected=true;}check(rejected,"No pisa etiqueta");
    Config.Merge merge=c.merge(d);check(merge.config.validate().commands==749&&merge.config.validate().emulators==107,"Fusión aditiva");
    Config.Merge conflict=c.merge(s);check(conflict.conflicts==432&&conflict.config.validate().retroNormal==432,"Fusión no cambia comandos existentes");
    check(!new Config("<!DOCTYPE ruleList [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><ruleList>&x;</ruleList>",c.systems).validate().ok(),"Bloquea DTD/XXE");
    check(!new Config(c.rules,"<systemList>").validate().ok(),"Rechaza XML incompleto");
    check(!new Config(c.rules,c.systems.replaceFirst("%EMULATOR_MAME4DROID-CURRENT% %ACTION%","%EMULATOR_MAME4DROID-CURRENT %ACTION%")).validate().ok(),"Detecta delimitador MAME");
    Config empty=new Config(c.rules,c.systems.replace("</systemList>","<system> \n </system>\n</systemList>"));
    check(empty.emptySystems()==1&&empty.cleanEmptySystems().emptySystems()==0,"Detecta y limpia bloque completamente vacío");
    check(empty.cleanEmptySystems().validate().systems==195&&empty.cleanEmptySystems().validate().commands==748,"Limpieza no elimina sistemas o comandos");
    Config commented=new Config(c.rules,c.systems.replace("</systemList>","<system><!-- conservar nota --></system></systemList>"));
    check(commented.emptySystems()==0&&commented.cleanEmptySystems().systems.equals(commented.systems),"No elimina comentarios de usuario");
    Config ns=c.createSystem("testconsole","Consola sintética","",".rom .ROM","psp","psp","","PLACEHOLDER %ROM%");
    check(ns.validate().systems==196&&ns.validate().commands==749,"Nuevo sistema con placeholder");
    check(ns.systemMetadata("testconsole")[2].equals("%ROMPATH%/testconsole"),"Ruta ROM automática");
    Config detected=ns.add("DETECT-EMU","com.example.launcher/.GameActivity","testconsole","Detectado","%EMULATOR_DETECT-EMU% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%");
    check(detected.commandsFor("testconsole").size()==1&&!detected.commandsFor("testconsole").get(0).contains("PLACEHOLDER"),"Detector sustituye solo placeholder sin romper el sistema");
    Config manual=detected.createRule("MANUAL",Collections.singletonList("com.example.manual/.GameActivity"));
    manual=manual.addManualCommand("testconsole","Manual","%EMULATOR_MANUAL% %DATA%=%ROMSAF%");
    check(manual.commandsFor("testconsole").size()==2,"Añade comando manual alternativo");
    boolean blocked=false;try{manual.removeRule("MANUAL");}catch(Exception e){blocked=true;}check(blocked,"Regla utilizada no se borra");
    Config renamed=manual.editSystem("testconsole","testconsole2","Otro nombre",""," .rom ","psp","psp");
    check(renamed.commandsFor("testconsole2").size()==2&&renamed.systemMetadata("testconsole2")[1].equals("Otro nombre"),"Editar sistema conserva sus comandos");
    Config removed=renamed.removeSystem("testconsole2");check(removed.validate().systems==195&&removed.validate().commands==748,"Eliminar solo sistema seleccionado");
    SourceSpec gh=SourceSpec.github("Mi fuente","https://github.com/owner/repo","feature/branch","perfiles/saf");
    check(gh.isGitHub()&&gh.repo.equals("owner/repo")&&gh.ref.equals("feature/branch"),"Conectar repositorio y rama");
    SourceSpec https=SourceSpec.https("Mi servidor","https://example.org/a.xml","https://example.org/b.xml");check(!https.isGitHub()&&https.rules.endsWith("a.xml"),"Conectar dos URLs HTTPS");
    blocked=false;try{SourceSpec.https("No","http://example.org/a.xml","https://example.org/b.xml");}catch(Exception e){blocked=true;}check(blocked,"Rechaza HTTP");
    blocked=false;try{SourceSpec.https("No","https://user:pass@example.org/a.xml","https://example.org/b.xml");}catch(Exception e){blocked=true;}check(blocked,"No guarda credenciales en URLs");
    Config duplicated=c.duplicateSystem("psp","psp-copy","PSP copia");check(duplicated.commandsFor("psp-copy").equals(c.commandsFor("psp"))&&duplicated.systemMetadata("psp-copy")[2].equals("%ROMPATH%/psp-copy"),"Duplica todos los comandos y define nueva ruta");
    System.out.println(n+" pruebas aprobadas");
 }
}
