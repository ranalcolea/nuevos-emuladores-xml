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
    check(r.emulators==133&&r.systems==224&&r.commands==963,"Conserva 133 reglas / 224 sistemas / 963 comandos");
    check(r.retroNormal==551&&r.retroSaf==1,"Perfil original, SAF previo conservado");
    Config s=c.profile(true);check(s.validate().retroNormal==0&&s.validate().retroSaf==552,"Conversión 551 comandos");
    check(c.rules.equals(s.rules),"Reglas idénticas en SAF");
    check(s.validate().commands==r.commands,"Sin comandos eliminados");
    Config d=c.add("TEST-EMU","com.example.emu/com.example.emu.GameActivity","psp","Test Emu","%EMULATOR_TEST-EMU% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%");
    check(d.validate().emulators==134&&d.validate().commands==964,"Añadir regla y comando");
    check(d.systemLabels().equals(c.systemLabels()),"Sistemas y nombres conservados");
    check(d.emulatorEntries().get("TEST-EMU").size()==1,"Componente único");
    Config dup=d.add("TEST-EMU","com.example.emu/com.example.emu.GameActivity","psp","Test Emu","%EMULATOR_TEST-EMU% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%");
    check(dup.validate().commands==964&&dup.emulatorEntries().get("TEST-EMU").size()==1,"No duplica");
    boolean rejected=false;try{d.add("TEST-EMU","com.example.emu/com.example.emu.GameActivity","psp","Test Emu","%EMULATOR_TEST-EMU%");}catch(Exception e){rejected=true;}check(rejected,"No pisa etiqueta");
    Config.Merge merge=c.merge(d);check(merge.config.validate().commands==964&&merge.config.validate().emulators==134,"Fusión aditiva");
    Config.Merge conflict=c.merge(s);check(conflict.conflicts==551&&conflict.config.validate().retroNormal==551,"Fusión no cambia comandos existentes");
    check(!new Config("<!DOCTYPE ruleList [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><ruleList>&x;</ruleList>",c.systems).validate().ok(),"Bloquea DTD/XXE");
    check(!new Config(c.rules,"<systemList>").validate().ok(),"Rechaza XML incompleto");
    check(!new Config(c.rules,c.systems.replaceFirst("%EMULATOR_MAME4DROID-CURRENT% %ACTION%","%EMULATOR_MAME4DROID-CURRENT %ACTION%")).validate().ok(),"Detecta delimitador MAME");
    System.out.println(n+" pruebas aprobadas");
 }
}
