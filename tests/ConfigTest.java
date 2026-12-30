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
    check(s.systems.contains("</system>\\n\\n    <system>"),"XML conserva cada sistema separado por una línea en blanco");
    check(s.systems.contains("    <system>\\n        <name>"),"XML conserva indentación legible de cuatro espacios");
    check(s.rules.contains("</emulator>\\n\\n    <emulator"),"Reglas de emulador separadas por líneas en blanco");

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
    String sourceCommand=c.commandsFor("psp").stream().filter(x->x.contains("%EMULATOR_")).findFirst().orElseThrow(AssertionError::new);
    String sourceRule=Config.firstRule(sourceCommand.substring(sourceCommand.indexOf('\n')+1));
    String sourceLabel="External";
    String sourceText="%EMULATOR_"+sourceRule+"% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%";
    String foreignRules="<ruleList><emulator name='"+sourceRule+"'><rule type='androidpackage'><entry>com.example.foreign/.Main</entry></rule></emulator></ruleList>";
    String foreignSystems="<systemList><system><name>psp</name><fullname>PSP externo</fullname><path>%ROMPATH%/psp</path><extension>.iso .cso</extension><command label='"+sourceLabel+"'>"+sourceText.replace("%EMULATOR_"+sourceRule+"%","%EMULATOR_"+sourceRule+"%")+"</command></system></systemList>";
    Config foreign=new Config(foreignRules,foreignSystems);
    Config.SystemImport imported=c.importSystemsFrom(foreign,Collections.singleton("psp"));
    check(imported.systems==1&&imported.rules==1&&imported.config.validate().ok(),"Importa sistema externo y regla asociada");
    String importedId=imported.renamed.stream().filter(x->x.startsWith("Sistema psp")).map(x->x.substring(x.indexOf(" → ")+3)).findFirst().orElseThrow(AssertionError::new);
    String importedCmd=imported.config.commandsFor(importedId).get(0);
    String remapped=Config.firstRule(importedCmd.substring(importedCmd.indexOf('\n')+1));
    check(!remapped.equals(sourceRule)&&imported.config.emulatorEntries().containsKey(remapped)
        &&imported.config.emulatorEntries().get(remapped).contains("com.example.foreign/.Main"),
        "Renombra la regla conflictiva y reescribe el comando importado");
    check(imported.config.commandsFor("psp").equals(c.commandsFor("psp"))
        &&imported.config.emulatorEntries().get(sourceRule).equals(c.emulatorEntries().get(sourceRule)),
        "No sobrescribe sistema ni regla locales");
    check(foreign.systems.equals(foreignSystems)&&foreign.rules.equals(foreignRules),"No modifica los XML de origen");
    Config localParts=c.createSystem("external-console","Consola local",""," .rom ","arcade","arcade","","PLACEHOLDER %ROM%");
    localParts=localParts.createRule("EXT_RULE",Collections.singletonList("com.local.emu/.Main"));
    String partRules="<ruleList><emulator name='EXT_RULE'><rule type='androidpackage'><entry>com.remote.emu/.Main</entry></rule></emulator><emulator name='SECOND_RULE'><rule type='androidpackage'><entry>com.remote.two/.Main</entry></rule></emulator></ruleList>";
    String partSystems="<systemList><system><name>external-console</name><fullname>Consola externa</fullname><path>%ROMPATH%/external-console</path><extension>.rom</extension><platform>arcade</platform><command label='Abrir remoto'>%EMULATOR_EXT_RULE% %ACTION%=android.intent.action.VIEW %DATA%=%ROM%</command><command label='Abrir alternativo'>%EMULATOR_SECOND_RULE% %ACTION%=android.intent.action.VIEW %DATA%=%ROM%</command></system></systemList>";
    Config partSource=new Config(partRules,partSystems);
    check(partSource.emulatorXmlFragment("EXT_RULE").contains("<emulator")&&partSource.commandXmlFragment("external-console",0).contains("Abrir remoto"),"Extrae fragmentos XML de regla y comando");
    check(partSource.systemCommandDetails("external-console").size()==2,"Lista todas las opciones de apertura en orden");
    Config ruleOnly=localParts.importExternalRuleFrom(partSource,"SECOND_RULE");
    check(ruleOnly.validate().ok()&&ruleOnly.emulatorEntries().containsKey("SECOND_RULE"),"Incorpora una regla externa individual");
    Config ruleConflict=localParts.importExternalRuleFrom(partSource,"EXT_RULE");
    String remappedRule=ruleConflict.emulatorEntries().keySet().stream().filter(x->x.startsWith("EXT_RULE_")).findFirst().orElseThrow(AssertionError::new);
    check(ruleConflict.emulatorEntries().get("EXT_RULE").contains("com.local.emu/.Main")&&ruleConflict.emulatorEntries().get(remappedRule).contains("com.remote.emu/.Main"),"Regla individual conflictiva conserva la local y crea otro ID");
    Config commandAdded=localParts.importExternalCommandFrom(partSource,"external-console",0);
    String importedLaunch=commandAdded.commandsFor("external-console").stream().filter(x->x.contains("Abrir remoto")).findFirst().orElseThrow(AssertionError::new);
    String importedLaunchId=Config.firstRule(importedLaunch.substring(importedLaunch.indexOf('\n')+1));
    check(commandAdded.validate().ok()&&!importedLaunchId.equals("EXT_RULE")&&commandAdded.emulatorEntries().get(importedLaunchId).contains("com.remote.emu/.Main"),"Añade comando individual y remapea regla en conflicto");
    check(localParts.commandsFor("external-console").stream().noneMatch(x->x.contains("Abrir remoto"))&&localParts.emulatorEntries().get("EXT_RULE").contains("com.local.emu/.Main"),"Importación selectiva no muta configuración local original");
    Config repeatedCommand=commandAdded.importExternalCommandFrom(partSource,"external-console",0);
    check(repeatedCommand.systems.equals(commandAdded.systems)&&repeatedCommand.rules.equals(commandAdded.rules),"La misma opción ya importada no se duplica");
    Config conflictSource=new Config(partRules,partSystems.replace("%ACTION%=android.intent.action.VIEW","%ACTION%=android.intent.action.MAIN"));
    boolean labelConflict=false;try{commandAdded.importExternalCommandFrom(conflictSource,"external-console",0);}catch(java.io.IOException e){labelConflict=true;}
    check(labelConflict,"No reemplaza una opción local con la misma etiqueta y otro comando");
    check(partSource.rules.equals(partRules)&&partSource.systems.equals(partSystems),"Los XML de origen permanecen intactos");
    SourceSpec gh=SourceSpec.github("Mi fuente","https://github.com/owner/repo","feature/branch","perfiles/saf");
    check(gh.isGitHub()&&gh.repo.equals("owner/repo")&&gh.ref.equals("feature/branch"),"Conectar repositorio y rama");
    SourceSpec automatic=SourceSpec.github("Rama por defecto","owner/repo","","perfiles/saf");
    check(automatic.isGitHub()&&automatic.ref.isEmpty()&&automatic.description().contains("predeterminada"),"Permite rama predeterminada sin imponer main");
    String sha="0123456789abcdef0123456789abcdef01234567";
    List<String> queries=new ArrayList<>(),formats=new ArrayList<>();
    SourceSpec.Fetch fixture=(url,token,accept)->{
       queries.add(url);formats.add(accept);
       if(!url.startsWith("https://api.github.com/")||!token.equals("synthetic-token"))throw new AssertionError("Ámbito del token");
       if(url.contains("/commits/"))return sha+"\n";
       if(url.endsWith(Config.RULES+"?ref="+sha))return c.rules;
       if(url.endsWith(Config.SYSTEMS+"?ref="+sha))return c.systems;
       throw new AssertionError(url);
    };
    Config downloaded=automatic.download("synthetic-token",fixture);
    check(queries.get(0).endsWith("/commits/HEAD")&&formats.get(0).equals("application/vnd.github.sha"),"Rama predeterminada resuelta con HEAD");
    check(queries.size()==3&&queries.get(1).contains("/contents/perfiles/saf/"+Config.RULES+"?ref="+sha)&&queries.get(2).contains("/contents/perfiles/saf/"+Config.SYSTEMS+"?ref="+sha)&&formats.get(1).equals("application/vnd.github.raw+json")&&formats.get(2).equals("application/vnd.github.raw+json"),"Ambos XML se descargan del mismo SHA");
    check(downloaded.rules.equals(c.rules)&&downloaded.systems.equals(c.systems),"Conserva ambos XML íntegros");
    for(String ref:Arrays.asList("master","feature/branch","v2.0",sha)){
      queries.clear();formats.clear();SourceSpec explicit=SourceSpec.github("Explícita","owner/repo",ref,"carpeta con espacios/sub");
      explicit.download("synthetic-token",fixture);
      check(queries.get(0).endsWith("/commits/"+SourceSpec.segment(ref))&&queries.get(1).contains("/contents/carpeta%20con%20espacios/sub/"),"Respeta referencia explícita "+ref);
    }
    queries.clear();blocked=false;try{SourceSpec.github("Inválida","owner/repo","inexistente","").download("",(url,token,accept)->{queries.add(url);throw new java.io.IOException("HTTP 422");});}catch(java.io.IOException e){blocked=true;}
    check(blocked&&queries.size()==1&&queries.get(0).endsWith("/commits/inexistente"),"No cambia rama explícita inexistente");
    queries.clear();blocked=false;try{automatic.download("",(url,token,accept)->{queries.add(url);return "{\"nested\":{\"sha\":\""+sha+"\"}}";});}catch(java.io.IOException e){blocked=true;}
    check(blocked&&queries.size()==1,"Rechaza respuesta SHA de formato no previsto");
    SourceSpec https=SourceSpec.https("Mi servidor","https://example.org/a.xml","https://example.org/b.xml");check(!https.isGitHub()&&https.rules.endsWith("a.xml"),"Conectar dos URLs HTTPS");
    queries.clear();Config publicPair=https.download("not-for-https",(url,token,accept)->{
      if(!token.isEmpty()||accept!=null)throw new AssertionError("Token no debe ir a fuentes HTTPS");queries.add(url);return url.endsWith("a.xml")?c.rules:c.systems;
    });
    check(queries.equals(Arrays.asList(https.rules,https.systems))&&publicPair.rules.equals(c.rules)&&publicPair.systems.equals(c.systems),"Fuente HTTPS conserva URLs y no usa token GitHub");
    blocked=false;try{SourceSpec.https("No","http://example.org/a.xml","https://example.org/b.xml");}catch(Exception e){blocked=true;}check(blocked,"Rechaza HTTP");
    blocked=false;try{SourceSpec.https("No","https://user:pass@example.org/a.xml","https://example.org/b.xml");}catch(Exception e){blocked=true;}check(blocked,"No guarda credenciales en URLs");
    Config duplicated=c.duplicateSystem("psp","psp-copy","PSP copia");check(duplicated.commandsFor("psp-copy").equals(c.commandsFor("psp"))&&duplicated.systemMetadata("psp-copy")[2].equals("%ROMPATH%/psp-copy"),"Duplica todos los comandos y define nueva ruta");
    for(String id:new String[]{"pcfx","xbox360"}){
       String[] m=c.systemMetadata(id);Config changed=c.editSystem(id,id,m[1]+" editado",m[2],m[3],m[4],m[5]);
       String[] updated=changed.systemMetadata(id);check(updated[1].equals(m[1]+" editado")&&updated[2].equals(m[2])&&updated[3].equals(m[3])&&changed.commandsFor(id).equals(c.commandsFor(id)),"Permite editar "+id+" sin tocar extensiones de catálogo");
       check(c.editSystem(id,m[0],m[1],m[2],m[3],m[4],m[5])==c,"No reescribe "+id+" sin cambios");
    }
    Config legacy=new Config(c.rules,"<systemList><system><name>console ++</name><fullname>Consola</fullname><path>/storage/TEST/roms</path><extension>.xiso.iso CUE .</extension><command label='Duplicado'>abc</command><command label='Duplicado'>def</command><!-- nota --></system></systemList>");
    String[] l=legacy.systemMetadata("console ++");
    Config legacyEdited=legacy.editSystem(l[0],l[0],"Nombre nuevo",l[2],l[3],l[4],l[5]);
    check(legacyEdited.systemMetadata(l[0])[2].equals(l[2])&&legacyEdited.systemMetadata(l[0])[3].equals(l[3])&&legacyEdited.systemMetadata(l[0])[4].isEmpty()&&legacyEdited.systemMetadata(l[0])[5].isEmpty()&&legacyEdited.systems.contains("<!-- nota -->"),"Conserva ruta absoluta, identificador legado, campos ausentes y extensiones");
    check(legacyEdited.commandsFor(l[0]).equals(legacy.commandsFor(l[0])),"Editar nombre no cambia comandos existentes");
    Config legacyCommand=legacy.replaceCommand(l[0],0,"Duplicado","nuevo",false);
    check(legacyCommand.commandsFor(l[0]).get(0).equals("Duplicado\nnuevo")&&legacyCommand.commandsFor(l[0]).get(1).equals("Duplicado\ndef"),"Permite editar comando con etiqueta repetida preexistente");
    check(legacy.replaceCommand(l[0],0,"Duplicado","abc",false)==legacy,"Aceptar comando sin cambios no reescribe");
    check(legacy.duplicateSystem(l[0],"console ++-copia","Copia").commandsFor("console ++-copia").equals(legacy.commandsFor(l[0])),"Duplica identificador legado con espacios y signos");
    check(c.createSystem("Consola ++","Consola","/storage/TEST/roms",".xiso.iso .","","","","PLACEHOLDER %ROM%").systemMetadata("Consola ++")[3].equals(".xiso.iso ."),"Admite extensiones compuestas, carpeta y ruta absoluta al crear");
    String[] badMetadata=l.clone();blocked=false;try{legacy.editSystem(l[0],l[0],l[1],"/storage/../oops",l[3],l[4],l[5]);}catch(Exception e){blocked=true;}check(blocked,"Rechaza nueva ruta con directorios superiores");
    blocked=false;try{legacy.editSystem(l[0],l[0],l[1],l[2],l[3]+" <mal>",l[4],l[5]);}catch(Exception e){blocked=true;}check(blocked,"Rechaza extensión nueva inválida aunque existan legadas");
    check(legacy.editSystem(l[0],l[0],l[1],l[2],l[3]+" .iso",l[4],l[5]).systemMetadata(l[0])[3].contains("CUE"),"Conserva token legado al añadir extensión válida");
    check(c.replaceEntries("EDEN",c.emulatorEntries().get("EDEN"))==c,"Aceptar regla sin cambios conserva bytes");
    blocked=false;try{c.createRule("VACIA",Collections.singletonList(" "));}catch(Exception e){blocked=true;}check(blocked,"No crea regla vacía");
    Config twoBad=new Config("<ruleList>","<systemList>");
    check(!twoBad.validate().ok()&&twoBad.validate().errors.size()==2&&twoBad.validate().detail().contains(Config.RULES)&&twoBad.validate().detail().contains(Config.SYSTEMS),"Diagnóstico nombra ambos XML dañados");
    Config partial=new Config("<ruleList/>",twoBad.systems);
    check(partial.validateDocument(true).ok()&&!partial.validateDocument(false).ok()&&!partial.validate().ok(),"Valida archivo individual sin declarar válido el par incompleto");
    Config partialCatalog=new Config("<ruleList><emulator/><emulator name='CUSTOM'><rule type='androidpackage'><entry>com.example.custom/.Main</entry></rule></emulator><emulator name='EDEN'><rule type='androidpackage'><entry>com.example.eden/.Custom</entry><entry/></rule></emulator></ruleList>","<systemList><system/><system><name>psp</name><fullname>Mi PSP</fullname><path>/mis/roms</path><extension></extension><command label='Propio'>%EMULATOR_CUSTOM% %ROM%</command><!-- personal --></system></systemList>");
    Config.Merge filled=partialCatalog.completeOfficial(c);
    check(filled.config.validate().ok()&&filled.emptyBlocks==3&&filled.repaired>0&&filled.config.emptySystems()==0,"Completa originales y retira exclusivamente bloques literalmente vacíos");
    check(filled.config.validate().systems==195&&filled.config.validate().emulators==107,"Recupera sistemas y reglas oficiales sin borrar personalizados");
    check(filled.config.systemMetadata("psp")[1].equals("Mi PSP")&&filled.config.systemMetadata("psp")[2].equals("/mis/roms")&&filled.config.systemMetadata("psp")[3].equals(c.systemMetadata("psp")[3]),"Conserva nombre/ruta personalizados y rellena extensión oficial");
    check(filled.config.commandsFor("psp").contains("Propio\n%EMULATOR_CUSTOM% %ROM%")&&filled.config.systems.contains("<!-- personal -->"),"Conserva comando y comentario personalizado");
    check(filled.config.emulatorEntries().get("EDEN").get(0).equals("com.example.eden/.Custom")&&filled.config.emulatorEntries().get("EDEN").containsAll(c.emulatorEntries().get("EDEN")),"Mantiene prioridad de componentes y añade los originales");
    Config.Merge repeat=filled.config.completeOfficial(c);
    check(repeat.config.rules.equals(filled.config.rules)&&repeat.config.systems.equals(filled.config.systems),"Completar originales es idempotente");
    check(c.completeOfficial(c).config.rules.equals(c.rules)&&c.completeOfficial(c).config.systems.equals(c.systems),"Catálogo oficial intacto no se reescribe");
    check(s.completeOfficial(c).config.systems.equals(s.systems),"No cambia un perfil SAF existente al completar originales");
    String[] firstPsp=c.commandsFor("psp").get(0).split("\n",2);
    Config emptyCommand=new Config(c.rules,"<systemList><system><name>psp</name><command label='"+firstPsp[0]+"'> </command></system></systemList>");
    check(emptyCommand.completeOfficial(c).config.commandsFor("psp").contains(c.commandsFor("psp").get(0)),"Rellena comando vacío solo si etiqueta oficial coincide");
    Config unknownEmpty=new Config(c.rules,"<systemList><system><name>custom</name><command label='Personal'></command></system></systemList>");
    Config.Merge stillInvalid=unknownEmpty.completeOfficial(c);check(!stillInvalid.config.validate().ok()&&stillInvalid.config.commandsFor("custom").stream().anyMatch(x->x.endsWith("\n")),"No adivina ni borra un comando vacío personalizado; permite completar otros originales");
    String agsStart="<systemList><system><name>ags</name><path>/mis/ags</path>";
    String agsEnd="</system></systemList>";
    String own="<command label='Propio'>custom-action %ROM%</command>";
    for(String commands:new String[]{"<command/>"+own,own+"<command>  </command>"}){
        Config.Merge ags=new Config(c.rules,agsStart+commands+agsEnd).completeOfficial(c);
        check(ags.config.validate().ok()&&ags.config.commandsFor("ags").equals(
            Collections.singletonList("Propio\ncustom-action %ROM%")),"AGS conserva solo el comando propio");
        check(ags.emptyBlocks==1&&ags.config.systemMetadata("ags")[2].equals("/mis/ags"),
            "AGS cuenta el hueco retirado y conserva la ruta");
        Config.Merge again=ags.config.completeOfficial(c);
        check(again.config.rules.equals(ags.config.rules)&&again.config.systems.equals(ags.config.systems)
            &&again.repaired==0&&again.emptyBlocks==0&&again.commands==0,"AGS es idempotente");
    }
    Config missing=new Config(c.rules,agsStart+"<command/>"+agsEnd);
    check(missing.completeOfficial(c).config.commandsFor("ags").equals(c.commandsFor("ags")),
        "AGS recupera el provisional si falta un comando real");
    Config mixed=new Config(c.rules,agsStart+"<command>PLACEHOLDER %ROM%</command>"+own+agsEnd);
    Config gaps=new Config(c.rules,agsStart+"<command/><command label='Propio'/>"+agsEnd);
    check(gaps.completeOfficial(mixed).config.commandsFor("ags").equals(
        Collections.singletonList("Propio\ncustom-action %ROM%")),"AGS prioriza también la orden recuperada");
    for(String gap:new String[]{"<command label='Local'/>","<command label=''/>","<command extra='1'/>",
            "<command><![CDATA[ ]]></command>","<command/><command><!-- pendiente --></command>",
            "<command><!-- pendiente --></command>","<command/><command/>"}){
        Config ambiguous=new Config(c.rules,agsStart+gap+own+agsEnd);
        Config.Merge draft=ambiguous.completeOfficial(c);
        check(draft.emptyBlocks==0&&!draft.config.validate().ok()
            &&draft.config.commandsFor("ags").equals(ambiguous.commandsFor("ags")),
            "AGS conserva el hueco ambiguo "+gap);
    }
    String placeholderId=c.systemLabels().stream().map(Config::systemId).filter(x->{try{return c.commandsFor(x).size()==1&&c.commandsFor(x).get(0).contains("PLACEHOLDER %ROM%");}catch(Exception e){return false;}}).findFirst().orElseThrow(AssertionError::new);
    Config existingReal=c.addManualCommand(placeholderId,"Emulador propio","custom-action %ROM%");
    check(existingReal.completeOfficial(c).config.commandsFor(placeholderId).equals(existingReal.commandsFor(placeholderId)),"No vuelve a añadir placeholder oficial si hay comando personalizado");
    Config provisional=new Config(c.rules,"<systemList><system><name>psp</name><command>PLACEHOLDER %ROM%</command></system></systemList>");
    Config.Merge resolved=provisional.completeOfficial(c);
    check(resolved.config.commandsFor("psp").equals(c.commandsFor("psp")),"El placeholder provisional no deja de lanzar PSP como primera opción");
    check(resolved.config.completeOfficial(c).config.systems.equals(resolved.config.systems),"Completar provisional es idempotente");
    check(provisional.officialDiff(resolved.config,c).contains("+ psp")||provisional.officialDiff(resolved.config,c).contains("~ psp"),"Diff muestra comandos oficiales añadidos");
    check(provisional.officialDiff(resolved.config,c).contains("- psp · PLACEHOLDER %ROM%"),"Vista previa del provisional retirado");
    guidedRepairs();
    removalPreview();
    suggestions(c,s);
    System.out.println(n+" pruebas aprobadas");
 }
 static void guidedRepairs()throws Exception{
    String start="<systemList><system><name>ags</name><path>/mis juegos</path>";
    String end="</system></systemList>";
    String own="<command label='Propio' extra='ok'>launch %ROM%</command><!-- conservar -->";
    Config bad=new Config("<ruleList/>",start+"<command label='A'/>"+own+"<command label='B' opt='2'/>"+end);
    Config.Report report=bad.validate();
    Config.Problem second=report.problems.get(1);
    check(report.problems.size()==2&&second.opensCommand()&&second.index==2&&second.system.equals("ags")
        &&second.title().contains("comando 3")&&second.title().contains("B"),"La guía distingue errores idénticos por posición");
    Config first=bad.replaceCommand(second.system,second.index,"B","launch-b %ROM%",false);
    check(first.validate().errors.size()==1&&first.validate().problems.get(0).index==0,"Permite reparar primero el segundo error");
    check(first.commandsFor("ags").equals(Arrays.asList("A\n","Propio\nlaunch %ROM%","B\nlaunch-b %ROM%"))
        &&first.rules.equals(bad.rules)&&first.systems.contains("<!-- conservar -->")&&first.systems.contains("opt=\"2\"")
        &&first.systems.contains("extra=\"ok\"")&&first.systems.contains("/mis juegos"),"Conserva prioridad, ruta, atributos y comentario");
    check(bad.validate().errors.size()==2,"La operación no altera el original");
    Config repeated=new Config(bad.rules,start+"<command label='X'/><command label='X'/>"+end);
    Config.Problem last=repeated.validate().problems.get(1);
    check(last.opensCommand()&&repeated.replaceCommand(last.system,last.index,"X","second",false)
        .commandsFor("ags").equals(Arrays.asList("X\n","X\nsecond")),"No confunde dos etiquetas idénticas");
    Config fixed=first.replaceCommand("ags",0,"A","launch-a %ROM%",false);
    check(fixed.validate().ok()&&fixed.validate().problems.isEmpty(),"La última reparación valida los dos XML");
    check(fixed.replaceCommand("ags",0,"A","launch-a %ROM%",false)==fixed,"Repetir la corrección deja el XML intacto");
    check(bad.replaceCommand("ags",0,"A","",true).validate().problems.get(0).index==1,"Actualiza los índices tras una eliminación explícita");
    rejectEdit(bad,0,"A","%EMULATOR_ROTO %ROM%","Impide sustituir un error por otro");
    rejectEdit(bad,1,"Propio","otra orden","Impide cambios parciales sin progreso");
    rejectEdit(bad,2,"A","launch-b %ROM%","No crea etiquetas duplicadas");
    rejectEdit(fixed,0,"A"," ","Un XML válido no pasa a inválido");
    rejectEdit(fixed,0,"A","%EMULATOR_ROTO %ROM%","No introduce una variable incompleta en un par válido");
    Config broken=new Config(bad.rules,start+"<command label='A'>%EMULATOR_ROTO %ROM%</command><command/>"+end);
    check(broken.validate().problems.get(0).opensCommand()&&broken.replaceCommand("ags",0,"A","fixed",false)
        .validate().errors.size()==1,"Guía la reparación de una variable incompleta");
    Config duplicate=new Config(bad.rules,start+"<command/></system>\n<system><name>ags</name><command/>"+end);
    check(!duplicate.validate().problems.get(0).opensCommand()&&duplicate.validate().problems.get(1).line(duplicate)==2,
        "Un sistema duplicado abre el XML sin adivinar el destino");
    rejectEdit(duplicate,0,"","x","No edita el primer sistema por accidente");
    Config nested=new Config(bad.rules,start+"\r\n<!-- <command/> -->\r\n<command><!-- nota --><![CDATA[ ]]></command>"+end);
    Config.Problem special=nested.validate().problems.get(0);
    check(!special.opensCommand()&&special.line(nested)==3,"Abre XML en la línea real con comentarios y CDATA");
    rejectEdit(nested,0,"","x","No aplana contenido XML especial");
    Config rules=new Config("<ruleList><emulator name='R'><rule type='androidpackage'>\n<entry>bad</entry></rule></emulator></ruleList>",bad.systems);
    Config.Problem entry=rules.validate().problems.get(0);
    check(entry.rules&&!entry.opensCommand()&&entry.line(rules)==2,"Abre la entrada de regla inválida en su archivo");
    Config partial=rules.replaceCommand("ags",0,"A","fixed",false);
    check(partial.rules.equals(rules.rules)&&partial.validate().errors.size()==2,
        "Una reparación de sistemas conserva los errores pendientes del otro XML");
    Config malformed=new Config("<ruleList>\n</wrong>","<systemList/>");
    check(malformed.validate().problems.get(0).rules&&malformed.validate().problems.get(0).line(malformed)==2,
        "La guía conserva la línea indicada por el parser XML");
 }
 static void rejectEdit(Config cfg,int index,String label,String command,String reason)throws Exception{
    try{cfg.replaceCommand("ags",index,label,command,false);throw new AssertionError(reason);}
    catch(java.io.IOException expected){check(true,reason);}
 }
 static void removalPreview()throws Exception{
    String start="<systemList><system><name>ags</name>",end="</system></systemList>";
    String own="<command label='Propio'>launch %ROM%</command>";
    Config official=new Config("<ruleList/>",start+"<command>PLACEHOLDER %ROM%</command>"+end);
    Config before=new Config(official.rules,start+"<command/>"+own+end);
    Config after=before.completeOfficial(official).config;
    check(before.officialDiff(after,official).equals("- ags · comando vacío sin etiqueta"),"Una retirada aislada figura en la comparación");
    Config again=after.completeOfficial(official).config;
    check(again.systems.equals(after.systems)&&after.officialDiff(again,official).equals("Sin diferencias de contenido."),
        "La segunda comparación no inventa retiradas");
    Config missing=new Config(official.rules,start+"<command/>"+end);
    String fill=missing.officialDiff(missing.completeOfficial(official).config,official);
    check(fill.contains("~ ags")&&!fill.contains("- ags"),"Completar un hueco no equivale a retirarlo");
    Config ambiguous=new Config(official.rules,start+"<command label='X'/>"+own+end);
    check(!ambiguous.officialDiff(ambiguous.completeOfficial(official).config,official).contains("- ags"),"Una orden ambigua conservada no figura como retirada");
    String rule="<emulator name='R'><rule type='androidpackage'><entry>org.example/.Main</entry></rule></emulator>";
    Config catalog=new Config("<ruleList>"+rule+"</ruleList>","<systemList/>");
    Config gaps=new Config("<ruleList><emulator/>"+rule.replace("<entry>","<entry/><entry>")+"</ruleList>","<systemList><system/></systemList>");
    String changes=gaps.officialDiff(gaps.completeOfficial(catalog).config,catalog);
    check(changes.contains("- Regla vacía")&&changes.contains("- Sistema vacío")&&changes.contains("- R · componente vacío"),
        "Muestra retiradas de sistemas, reglas y componentes vacíos");
 }
 static void suggestions(Config official,Config saf)throws Exception{
    String prefix="<systemList><system><name>adam</name>",suffix="</system></systemList>";
    String label="MAME4droid Current [Diskette] (Standalone)";
    String cmd="%EMULATOR_MAME4DROID-CURRENT %ACTION%=android.intent.action.VIEW %EXTRA_cli_params%=\"-rompath '%GAMEDIRRAW%;%ROMPATHRAW%/adam' -flop1 '%ROMRAW%'\" %DATA%=adam";
    String tag="<command label='"+label+"'>";
    String xml=prefix+tag+cmd+"</command><command label='Propio'>launch %ROM%</command>"+suffix;
    Config damaged=new Config(official.rules,xml);
    check(damaged.validate().errors.size()==1,"Reproduce el delimitador ausente de Adam");
    Config.MissingPercent issue=Config.missingPercent(cmd);
    check(issue!=null&&issue.offset==cmd.indexOf(" %ACTION%")&&issue.start==0,"El cursor señala el lugar exacto del signo ausente");
    Config.Report diagnosis=damaged.validate();
    check(diagnosis.problems.get(0).title().contains("Falta el signo % después de «MAME4DROID-CURRENT», antes del espacio.")
        &&diagnosis.problems.get(0).title().contains("comando 1")&&diagnosis.problems.get(0).title().contains(label),
        "El aviso identifica signo, variable y posición del comando");
    check(diagnosis.warnings.isEmpty(),"No confunde una variable sin cerrar con una regla ausente");
    check(Config.missingPercent("  %EMULATOR_TEST").message.contains("al final del comando"),"Detecta el cierre al final");
    check(Config.missingPercent("x\n%EMULATOR_TEST\t%ROM%").offset=="x\n%EMULATOR_TEST".length(),"Respeta saltos y tabuladores");
    check(Config.missingPercent("%EMULATOR_TEST% %ROM%")==null,"El aviso desaparece tras cerrar la variable");
    Config.Suggestion fix=damaged.suggestCommand("adam",0,official);
    check(fix!=null&&fix.explanation.contains("oficial")&&official.commandsFor("adam").contains(label+"\n"+fix.command),
        "Propone la variante oficial Diskette del sistema Adam");
    check(damaged.systems.equals(xml)&&fix.command.equals(cmd.replace("-CURRENT ","-CURRENT% ")),"La vista previa solo propone el signo ausente");
    Config repaired=damaged.replaceCommand("adam",0,label,fix.command,false);
    check(repaired.validate().ok()&&repaired.rules.equals(official.rules)&&repaired.commandsFor("adam").get(1).equals("Propio\nlaunch %ROM%"),
        "Reparar no cambia alternativas ni reglas");
    check(repaired.suggestCommand("adam",0,official)==null,"No se propone una segunda corrección");
    String custom=cmd.replace("-flop1","-skip_gameinfo  -flop1");
    Config mine=new Config(official.rules,xml.replace(cmd,custom));
    check(mine.suggestCommand("adam",0,official).command.equals(custom.replace("-CURRENT ","-CURRENT% ")),"Respeta argumentos y espacios propios");
    Config unknown=new Config(official.rules,xml.replace("MAME4DROID-CURRENT","DESCONOCIDO"));
    check(unknown.suggestCommand("adam",0,official)==null,"No inventa una regla desconocida");
    Config empty=new Config(official.rules,xml.replace(cmd,""));
    check(empty.suggestCommand("adam",0,official).command.equals(fix.command),"Rellena un comando vacío por sistema y etiqueta");
    check(new Config(official.rules,empty.systems.replace(label,"Sin coincidencia")).suggestCommand("adam",0,official)==null,
        "No escoge el primer emulador por posición");
    check(new Config(official.rules,empty.systems.replace("Propio",label)).suggestCommand("adam",0,official)==null,
        "Respeta etiquetas ambiguas");
    check(new Config(official.rules,empty.systems.replace("</command>","<!-- nota --></command>")).suggestCommand("adam",0,official)==null,
        "Conserva comandos con contenido XML especial");
    String core=saf.commandsFor("genesis").get(0).split("\n",2)[1];
    Config missingCore=new Config(saf.rules,saf.systems.replace(core,""));
    check(missingCore.suggestCommand("genesis",0,official).command.equals(core),"La propuesta de RetroArch conserva SAF");
 }
}
