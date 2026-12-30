package com.retroxml.manager;

import java.io.IOException;
import java.util.*;

final class SelectionChecks {
    static void check(boolean ok) {
        if(!ok) throw new AssertionError();
    }
    static String rule(String id,String entries) {
        return "<emulator name=\""+id+"\"><rule type=\"androidpackage\"><entry>"+entries+"</entry></rule></emulator>";
    }
    static String system(String k,String commands) {
        return "<system><name>"+k+"</name><fullname>"+k+"</fullname><path>%ROMPATH%/"+k+
            "</path><extension>.zip</extension>"+commands+"<platform>"+k+"</platform></system>";
    }
    static String command(String label,String id) {
        return "<command label=\""+label+"\">%EMULATOR_"+id+"% %DATA%=%ROMSAF%</command>";
    }
    static Config config(String rules,String systems) {
        return new Config("<ruleList>"+rules+"</ruleList>","<systemList>"+systems+"</systemList>");
    }
    static void run() throws Exception {
        String local=rule("LOCAL","com.local/.Main");
        String pix=rule("PIXL8","be.codedreams.pixl8/.MainActivity");
        String first=command("Mi lanzador","LOCAL"),added=command("Pixl8","PIXL8");
        String ph="<command>PLACEHOLDER %ROM%</command>";
        Config before=config(local,system("pico8",first)+system("other",ph));
        Config official=config(pix+rule("OTHER","com.other/.Main"),system("pico8",added)+system("new",command("Otro","OTHER")));
        Additions a=new Additions(before,official);
        a.compare(null,false);
        check(a.items.size()==2);
        check(a.apply(Collections.emptyList())==before);
        Config justPix=a.apply(Arrays.asList(a.items.get(0),a.items.get(0)));
        check(justPix.emulatorEntries().containsKey("PIXL8") && !justPix.emulatorEntries().containsKey("OTHER"));
        check(justPix.systemLabels().equals(before.systemLabels()));
        check(justPix.commandsFor("pico8").size()==2 && justPix.commandsFor("pico8").get(0).equals(before.commandsFor("pico8").get(0)));
        Additions second=new Additions(justPix,official);
        second.compare(null,false);
        check(second.items.size()==1 && second.items.get(0).template!=null);
        Config complete=second.apply(second.items);
        check(complete.commandsFor("new").size()==1 && complete.emulatorEntries().containsKey("OTHER"));
        Additions again=new Additions(complete,official);
        again.compare(null,false);
        check(again.items.isEmpty());

        Additions history=new Additions(before,official);
        history.compare(config(pix,system("pico8",added)),false);
        check(history.items.size()==1 && history.items.get(0).system.equals("new"));
        Additions unchanged=new Additions(before,official);
        unchanged.compare(official,false);
        check(unchanged.items.isEmpty());

        String ambiguous="<command label=\"Conservar\">PLACEHOLDER %ROM%</command>";
        Config targets=config(local,system("a",ph)+system("b",ambiguous)+system("c",first));
        Additions reuse=new Additions(targets,targets);
        Additions.Item choice=reuse.templates().get(0);
        reuse.destinations(choice.label,choice.command);
        check(reuse.items.size()==2);
        Config copied=reuse.apply(reuse.items);
        check(copied.commandsFor("a").equals(targets.commandsFor("c")));
        check(copied.commandsFor("b").size()==2 && copied.commandsFor("b").get(0).equals(targets.commandsFor("b").get(0)));
        check(copied.rules.equals(targets.rules));
        Config conflict=config(pix,system("pico8",command("Mi lanzador","PIXL8")));
        Additions locked=new Additions(before,conflict);
        locked.compare(null,false);
        check(locked.items.isEmpty() && !locked.protectedRows.isEmpty());

        Config extra=config(rule("LOCAL","com.local/com.local.Main</entry><entry>com.local.alt/.Main"),system("pico8",first));
        Additions entries=new Additions(before,extra);
        entries.compare(null,false);
        check(entries.items.size()==1);
        Config joined=entries.apply(entries.items);
        check(joined.systems.equals(before.systems));
        check(joined.emulatorEntries().get("LOCAL").equals(Arrays.asList("com.local/.Main","com.local.alt/.Main")));
        String arguments="%ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%";
        Additions manual=Additions.manual(before,"Mi emulador","","org.ejemplo.app/.MainActivity",arguments);
        check(manual.items.size()==2);
        check(manual.apply(Collections.emptyList())==before);
        Config multi=manual.apply(manual.items);
        check(multi.emulatorEntries().size()==2);
        check(multi.emulatorEntries().get("MI-EMULADOR").equals(Collections.singletonList("org.ejemplo.app/.MainActivity")));
        check(multi.commandsFor("pico8").get(0).equals(before.commandsFor("pico8").get(0)));
        check(multi.commandsFor("other").get(0).equals("Mi emulador\n%EMULATOR_MI-EMULADOR% "+arguments));
        check(Additions.manual(multi,"Mi emulador","","org.ejemplo.app/.MainActivity",arguments).items.isEmpty());
        String free="%EMULATOR_LOCAL% %ACTION%=android.intent.action.MAIN %EXTRA_file%=%ROM%";
        Additions custom=Additions.manual(before,"Modo propio","","",free);
        Config one=custom.apply(Collections.singletonList(custom.items.get(0)));
        check(one.rules.equals(before.rules) && one.commandsFor("other").equals(before.commandsFor("other")));
        check(one.commandsFor("pico8").get(1).equals("Modo propio\n"+free));
        check(Additions.manual(before,"Otro modo","LOCAL","",arguments).items.size()==2);
        try { Additions.manual(before,"Error","LOCAL","org.ejemplo.app/.Main",arguments);throw new AssertionError(); }
        catch(IOException expected) { check(expected.getMessage().contains("otras actividades")); }
        try { Additions.manual(before,"Error","LOCAL","","%EMULATOR_B% %ROM%");throw new AssertionError(); }
        catch(IOException expected) { check(expected.getMessage().contains("coinciden")); }
        try { Additions.manual(before,"Error","","mal",arguments);throw new AssertionError(); }
        catch(IOException expected) { check(expected.getMessage().contains("paquete/actividad")); }

        String separate=command("Engine Saga 2","LOCAL").replace("%DATA%","%EXTRA_file%");
        String parent=system("saga",first).replace("<platform>saga","<platform>pc");
        String child=system("saga 2",separate).replace("<platform>saga 2","<platform>pc").replace("/saga 2","/saga2");
        Config pc=config(local,parent+child+system("console",ph));
        Config upstream=config(local,parent.replace(first,first+separate)+system("console",separate));
        Additions filtered=new Additions(pc,upstream);
        filtered.compare(null,false);
        check(filtered.items.size()==1 && filtered.items.get(0).system.equals("console"));
        Config full=pc.completeOfficial(upstream).config;
        check(full.commandsFor("saga").equals(pc.commandsFor("saga")));
        check(full.commandsFor("saga 2").equals(pc.commandsFor("saga 2")));
        Additions historyCheck=new Additions(pc,upstream);
        historyCheck.compare(config(local,parent),false);
        check(historyCheck.items.size()==1 && historyCheck.items.get(0).system.equals("console"));
        Additions intentional=Additions.manual(pc,"Engine Saga 2","LOCAL","","%EXTRA_file%=%ROMSAF%");
        check(intentional.items.stream().anyMatch(i->i.system.equals("saga")));
        try { reuse.core("Invalid","../invalid.so"); throw new AssertionError(); }
        catch(IOException expected) { check(expected.getMessage().contains(".so")); }
    }
        Config detail=config(local,system("pico8",first)+system("other",ph));
        String fragment=detail.systemXmlFragment("pico8");
        check(fragment.contains("<name>pico8</name>"));
        check(fragment.contains("Mi lanzador"));
        check(!fragment.contains("<name>other</name>"));
        List<String[]> associated=detail.emulatorsForSystem("pico8");
        check(associated.size()==1 && associated.get(0)[0].equals("LOCAL"));
        check(associated.get(0)[1].equals("com.local/.Main"));
        String editedFragment=fragment.replace("<fullname>pico8</fullname>","<fullname>PC Engine</fullname>");
        Config edited=detail.replaceSystemXmlFragment("pico8",editedFragment);
        check(edited.systemMetadata("pico8")[1].equals("PC Engine"));
        check(edited.systemMetadata("other")[1].equals("other"));
        try {
            detail.replaceSystemXmlFragment("pico8",fragment.replace("<name>pico8</name>","<name>renamed</name>"));
            throw new AssertionError();
        } catch(IOException expected) {
            check(expected.getMessage().contains("identificador"));
        }

    public static void main(String[] args) throws Exception { run(); }
}
