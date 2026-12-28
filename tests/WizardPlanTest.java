package com.retroxml.manager;
import java.nio.file.*;
import java.util.*;
public class WizardPlanTest{
 static int n;
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);n++;System.out.println("OK "+label);}
 public static void main(String[] args)throws Exception{
    Path p=Paths.get("app/src/main/assets/catalog");
    Config c=new Config(Files.readString(p.resolve(Config.RULES)),Files.readString(p.resolve(Config.SYSTEMS)));
    String legacy="dev.legacy.eden_emulator/org.yuzu.yuzu_emu.activities.EmulationActivity";
    String normal="dev.eden.eden_emulator/org.yuzu.yuzu_emu.activities.EmulationActivity";
    WizardPlan plan=new WizardPlan(c,legacy,"Eden Legacy");
    List<String> oldRules=c.emulatorEntries().get("EDEN");List<String> oldCommands=c.commandsFor("switch");
    check(oldRules.size()>1&&plan.sources.contains("EDEN")&&!plan.ruleId.equals("EDEN"),"Eden Legacy obtiene regla exclusiva, no elige primera variante");
    check(plan.destinations().equals(Collections.singleton("switch")),"Destino conocido de Eden");
    List<WizardPlan.Choice> choices=plan.choices("switch",plan.ruleId);check(choices.size()==1,"Un comando Eden real para Switch");
    WizardPlan.Choice choice=choices.get(0);
    String originalCommand=c.commandRows("EDEN").get(0).split("\\n",2)[1];
    check(choice.command.equals(originalCommand.replace("%EMULATOR_EDEN%","%EMULATOR_"+plan.ruleId+"%")),"Conserva exactamente acción y argumentos de origen");
    Config added=c.add(plan.ruleId,legacy,"switch",choice.label,choice.command);
    check(added.emulatorEntries().get(plan.ruleId).equals(Collections.singletonList(legacy))&&added.exclusiveRule(plan.ruleId,legacy),"Regla se resuelve solo a la actividad seleccionada");
    check(added.emulatorEntries().get("EDEN").equals(oldRules)&&added.commandsFor("switch").subList(0,oldCommands.size()).equals(oldCommands),"No modifica familia ni alternativas preexistentes");
    WizardPlan pNormal=new WizardPlan(added,normal,"Eden");
    check(!pNormal.ruleId.equals(plan.ruleId)&&!pNormal.ruleId.equals("EDEN"),"Normal y Legacy tienen reglas distintas");
    WizardPlan.Choice choice2=pNormal.choices("switch",pNormal.ruleId).get(0);
    Config both=added.add(pNormal.ruleId,normal,"switch",choice2.label,choice2.command);
    check(both.exclusiveRule(pNormal.ruleId,normal)&&both.exclusiveRule(plan.ruleId,legacy)&&both.commandsFor("switch").size()==oldCommands.size()+2,"Coexisten dos variantes, sin duplicar original");
    WizardPlan again=new WizardPlan(both,legacy,"Eden Legacy");
    check(again.ruleId.equals(plan.ruleId)&&again.choices("switch",again.ruleId).size()==1,"Reutiliza la regla exclusiva y deduplica plantilla equivalente");
    WizardPlan.Choice repeat=again.choices("switch",again.ruleId).get(0);
    check(both.add(again.ruleId,legacy,"switch",repeat.label,repeat.command)==both,"Repetir alta no duplica ni reescribe");
    boolean rejected=false;try{c.add("EDEN",legacy,"switch","No permitido",originalCommand);}catch(java.io.IOException e){rejected=true;}check(rejected,"Impide reutilizar regla familiar desde el asistente");
    rejected=false;try{c.add("SEEDLESSDS",legacy,"switch","No permitido","%EMULATOR_SEEDLESSDS% %DATA%=%ROMSAF%");}catch(java.io.IOException e){rejected=true;}check(rejected,"Impide añadir un componente distinto a regla exclusiva");
    String ra="com.retroarch.aarch64/com.retroarch.browser.retroactivity.RetroActivityFuture";
    WizardPlan normalRa=new WizardPlan(c,ra,"RetroArch 64");
    WizardPlan.Choice normalCore=normalRa.choices("snes",normalRa.ruleId).get(0);
    Config dedicated=c.add(normalRa.ruleId,ra,"snes",normalCore.label,normalCore.command);
    check(dedicated.validate().retroNormal==c.validate().retroNormal+1,"Cuenta la variante RetroArch exclusiva añadida");
    Config converted=dedicated.profile(true);
    check(converted.validate().retroNormal==0&&converted.validate().retroSaf==dedicated.validate().retroNormal,"SAF convierte también la regla exclusiva");
    check(converted.rules.equals(dedicated.rules)&&converted.exclusiveRule(normalRa.ruleId,ra),"SAF conserva regla y variante exacta");
    check(converted.commandsFor("snes").stream().anyMatch(x->x.equals(normalCore.label+"\n"+normalCore.command.replace("%EXTRA_ROM%=%ROM%","%EXTRA_ROM%=%ROMSAF%"))),"Conserva núcleo y todos los argumentos de alternativa exclusiva");
    check(converted.profile(false).systems.equals(dedicated.systems)&&converted.profile(false).rules.equals(dedicated.rules),"Normal restaura exactamente el catálogo con regla exclusiva");
    String exactRules="<ruleList><emulator name='RX-ONLY'><rule type='androidpackage'><entry>com.retroarch/.browser.retroactivity.RetroActivityFuture</entry></rule></emulator>"+
      "<emulator name='OTHER'><rule type='androidpackage'><entry>example.emulator/.LaunchGame</entry></rule></emulator>"+
      "<emulator name='MIXED'><rule type='androidpackage'><entry>"+ra+"</entry><entry>example.emulator/.LaunchGame</entry></rule></emulator></ruleList>";
    String fallback="<command label='built-in &gt; label'>%EMULATOR_RETROARCH% %EXTRA_ROM%=%ROM% %EXTRA_LIBRETRO%=core</command>";
    String cdata="<command label='%EXTRA_ROM%=%ROM% >'><![CDATA[%EMULATOR_RX-ONLY% %EXTRA_ROM%=\"%ROM%\" %EXTRA_LIBRETRO%=core]]></command>";
    String entity="<command label='encoded'>%EMULATOR_RX-ONLY% %EXTRA_ROM%=&#37;ROM&#37;</command>";
    String other="<command label='other %EMULATOR_RETROARCH%'>%EMULATOR_OTHER% %EXTRA_ROM%=%ROM% %EXTRA_hint%=%EMULATOR_RETROARCH%</command>";
    String mixed="<command label='mixed'>%EMULATOR_MIXED% %EXTRA_ROM%=%ROM%</command>";
    String quoted="<command label='string'>%EMULATOR_RX-ONLY% %EXTRA_other%=\"text %EXTRA_ROM%=%ROM% text\"</command>";
    String suffix="<command label='suffix'>%EMULATOR_RX-ONLY% %EXTRA_ROM%=%ROM%/suffix</command>";
    String duplicateRom="<command label='duplicate ROM'>%EMULATOR_RX-ONLY% %EXTRA_ROM%=%ROM% %EXTRA_ROM%=%ROMSAF%</command>";
    String comment="<!-- <command>%EMULATOR_RETROARCH% %EXTRA_ROM%=%ROM%</command> -->";
    String beginning="<systemList>\r\n<system><name>fixture</name>\r\n";
    String ending="</system>\r\n</systemList>";
    Config lexical=new Config(exactRules,beginning+comment+fallback+cdata+entity+other+mixed+quoted+suffix+duplicateRom+ending);
    check(lexical.validate().ok()&&lexical.validate().retroNormal==3&&lexical.validate().retroSaf==0,"Cuenta solo componentes exactos, regla integrada, y argumentos ROM inequívocos");
    String intended=beginning+comment+fallback.replace("%EXTRA_ROM%=%ROM%","%EXTRA_ROM%=%ROMSAF%")+
      cdata.replace("%EXTRA_ROM%=\"%ROM%\"","%EXTRA_ROM%=\"%ROMSAF%\"")+entity.replace("&#37;ROM&#37;","%ROMSAF%")+other+mixed+quoted+suffix+duplicateRom+ending;
    Config lexicalSaf=lexical.profile(true);
    check(lexicalSaf.systems.equals(intended)&&lexicalSaf.rules.equals(exactRules),"Preserva atributos, comentarios, CRLF y comandos ajenos; convierte CDATA y entidad del valor");
    check(lexicalSaf.validate().retroSaf==3&&lexicalSaf.validate().retroNormal==0&&lexicalSaf.profile(true).systems.equals(intended),"Perfil SAF cuenta las mismas alternativas y es idempotente");
    check(lexicalSaf.profile(false).systems.equals(lexical.systems.replace("&#37;ROM&#37;","%ROM%")),"Normal revierte solo los valores ROM convertidos");
    Config wrongName=new Config("<ruleList><emulator name='RETROARCH'><rule type='androidpackage'><entry>example.emulator/.LaunchGame</entry></rule></emulator></ruleList>",beginning+fallback+ending);
    check(wrongName.validate().retroNormal==0&&wrongName.profile(true).systems.equals(wrongName.systems),"No convierte una regla llamada RetroArch que apunta a otro emulador");
    Config splitValue=new Config(exactRules,beginning+"<command>%EMULATOR_RX-ONLY% %EXTRA_ROM%=%RO<!-- comentario -->M%</command>"+ending);
    rejected=false;try{splitValue.profile(true);}catch(java.io.IOException e){rejected=true;}
    check(rejected,"No elimina marcas XML internas para forzar una conversión");
    Config saf=c.profile(true);WizardPlan rPlan=new WizardPlan(saf,ra,"RetroArch 64");
    List<WizardPlan.Choice> cores=rPlan.choices("snes",rPlan.ruleId);
    check(cores.size()>1,"RetroArch tiene varios comandos de núcleos reales, no un supuesto VIEW");
    for(WizardPlan.Choice co:cores)check(co.command.contains("%EXTRA_ROM%=%ROMSAF%")&&co.command.contains("%EXTRA_LIBRETRO%=")&&co.command.startsWith("%EMULATOR_"+rPlan.ruleId+"%"),"Conserva núcleo y SAF de "+co.label);
    WizardPlan seed=new WizardPlan(c,"com.seedlessds.app/.LaunchGame","SeedlessDS");
    check(seed.ruleId.equals("SEEDLESSDS"),"Reutiliza regla singleton con componente abreviado equivalente");
    WizardPlan u1=new WizardPlan(c,"example.emulator/.LaunchGame","Emulador nuevo");
    WizardPlan u2=new WizardPlan(c,"example.emulator/.OtherActivity","Emulador nuevo");
    check(!u1.ruleId.equals(u2.ruleId),"Mismo paquete, distinta activity: reglas distintas");
    check(new WizardPlan(c,"example.emulator/example.emulator.LaunchGame","Emulador nuevo").ruleId.equals(u1.ruleId),"Normaliza shorthand en identificador estable");
    rejected=false;try{c.add(u1.ruleId,u1.component,"switch","Mal","%EMULATOR_"+u1.ruleId+"%oops");}catch(java.io.IOException e){rejected=true;}check(rejected,"Rechaza identificador pegado a texto");
    System.out.println(n+" pruebas aprobadas");
 }
}
