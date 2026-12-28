package com.retroxml.manager;
import java.util.*;

/** A selected Android component is distinct from a family rule and from its ROM launch template. */
final class WizardPlan {
    static final class Choice {
        final String label,command,sourceRule;
        Choice(String l,String c,String r){label=l;command=c;sourceRule=r;}
    }
    final Config config;final String component,packageName,display,ruleId;final Set<String> sources=new LinkedHashSet<>();
    WizardPlan(Config c,String comp,String label)throws Exception {
        config=c;component=Config.normalizeComponent(comp);packageName=component.split("/",2)[0];display=label;
        for(Map.Entry<String,List<String>> r:c.emulatorEntries().entrySet())for(String e:r.getValue())if(Config.normalizeComponent(e).equals(component)){sources.add(r.getKey());break;}
        String preferred=sources.isEmpty()?display:sources.iterator().next();
        ruleId=c.dedicatedRuleId(preferred,component);
    }
    Set<String> destinations()throws Exception{
        Set<String> targets=new LinkedHashSet<>();
        for(String id:sources)for(String row:config.commandRows(id)){int dot=row.indexOf(" · "),nl=row.indexOf('\n');if(dot>=0&&nl>dot&&id.equals(Config.firstRule(row.substring(nl+1))))targets.add(row.substring(0,dot));}
        return targets;
    }
    String defaultLabel(){return shorten(display, " ("+packageName+")");}
    String defaultCommand(String id){return "%EMULATOR_"+id+"% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%";}
    private static String shorten(String label,String suffix){if(suffix.length()>100)suffix=suffix.substring(0,96)+"…)";int len=Math.min(label.length(),180-suffix.length());if(len>0&&len<label.length()&&Character.isHighSurrogate(label.charAt(len-1)))len--;return label.substring(0,len)+suffix;}
    String uniqueLabel(String system,String label,String command)throws Exception{
        List<String> rows=config.commandsFor(system);String base=label.isEmpty()?defaultLabel():label;String trial=base;
        for(int i=1;i<1000;i++){
            boolean collision=false;
            for(String row:rows){int nl=row.indexOf('\n');if(nl>=0&&row.substring(0,nl).equals(trial)&&!row.substring(nl+1).trim().equals(command.trim()))collision=true;}
            if(!collision)return trial;
            trial=shorten(base," ("+(i+1)+")");
        }
        throw new IllegalStateException("Demasiadas etiquetas iguales");
    }
    List<Choice> choices(String system,String targetRule)throws Exception{
        Map<String,Choice> byCommand=new LinkedHashMap<>();
        for(String row:config.commandsFor(system)){
            int nl=row.indexOf('\n');if(nl<0)continue;String label=row.substring(0,nl),cmd=row.substring(nl+1),from=Config.firstRule(cmd);
            if(!sources.contains(from))continue;
            String leading="%EMULATOR_"+from+"%";String trimmed=cmd.trim();if(!trimmed.startsWith(leading))continue;
            String rebound="%EMULATOR_"+targetRule+"%"+trimmed.substring(leading.length());
            // Prefer a previously saved exact command/label over its family template.
            if(!from.equals(targetRule))label=shorten(label.isEmpty()?display:label," · "+packageName);
            else if(label.isEmpty())label=defaultLabel();
            Choice option=new Choice(uniqueLabel(system,label,rebound),rebound,from);
            if(!byCommand.containsKey(rebound)||from.equals(targetRule))byCommand.put(rebound,option);
        }
        return new ArrayList<>(byCommand.values());
    }
}
