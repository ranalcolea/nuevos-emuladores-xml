package com.retroxml.manager;

import java.io.IOException;
import java.util.*;
import java.util.regex.*;
import org.w3c.dom.*;
import static com.retroxml.manager.Config.*;

/** A selection is applied to fresh documents, never to the source DOM or to ES-DE. */
final class Additions {
    static final class Item {
        final String system, label, command, rule, entry;
        final Element template;
        Item(String system,String label,String command,String rule,String entry,Element template) {
            this.system=system; this.label=label; this.command=command;
            this.rule=rule; this.entry=entry; this.template=template;
        }
        String title() {
            if(template!=null) return "Sistema · "+system+" · "+label;
            if(!entry.isEmpty()) return "Actividad · "+rule;
            return system+" · "+label;
        }
        String detail() {
            if(template!=null) {
                StringBuilder s=new StringBuilder(value(template,"path")+"\n"+value(template,"extension"));
                for(Element c:children(template,"command")) s.append("\n").append(c.getAttribute("label")).append("\n").append(c.getTextContent());
                return s.toString();
            }
            return entry.isEmpty()?command:entry;
        }
    }

    private static final Pattern REFS=Pattern.compile("%EMULATOR_([^%]+)%");
    final Config base,source;
    private final Map<String,List<String>> local,remote;
    private final Map<String,Element> systems=new LinkedHashMap<>();
    private final Set<String> components=new HashSet<>();
    private final Map<String,List<String>> uses=new HashMap<>();
    final List<Item> items=new ArrayList<>();
    final List<String> protectedRows=new ArrayList<>();
    private final boolean saf;
    private final Set<String> covered;

    Additions(Config base,Config catalog) throws Exception {
        this.base=base;
        Report report=base.validate();
        if(!report.ok()) throw new IOException("Repara primero los errores del borrador.");
        saf=report.retroSaf>0 && report.retroNormal==0;
        if(!catalog.validate().ok()) throw new IOException("Catálogo no válido.");
        source=catalog==base?base:catalog.profile(saf);
        local=base.emulatorEntries();
        remote=source.emulatorEntries();
        for(List<String> list:local.values()) for(String x:list) components.add(normalizeComponent(x));
        Element root=parse(base.systems).getDocumentElement();
        covered=separateLaunches(root);
        for(Element s:children(root,"system")) {
            String id=value(s,"name");
            if(id.isEmpty()) continue;
            systems.put(id,s);
            for(Element c:children(s,"command"))
                uses.computeIfAbsent(c.getTextContent(),key->new ArrayList<>()).add(id);
        }
    }

    private static boolean sameApp(List<String> a,List<String> b) {
        if(a==null || b==null) return false;
        for(String x:a) for(String y:b) if(normalizeComponent(x).equals(normalizeComponent(y))) return true;
        return false;
    }

    private static boolean plain(Element e) {
        if(e.getAttributes().getLength()>(e.hasAttribute("label")?1:0)) return false;
        for(Node n=e.getFirstChild();n!=null;n=n.getNextSibling()) if(n.getNodeType()!=Node.TEXT_NODE) return false;
        return true;
    }

    private boolean eligible(Item item,Element dest) {
        String id=firstRule(item.command);
        if(id.isEmpty() || item.label.trim().isEmpty()) return false;
        for(Element c:children(dest,"command")) {
            String existing=c.getTextContent().trim(),oldId=firstRule(existing);
            if(existing.equals(item.command.trim())) return false;
            if(!oldId.isEmpty() && !oldId.equals(id) && sameApp(local.get(oldId),remote.get(id))) {
                if(existing.replace("%EMULATOR_"+oldId+"%","%EMULATOR_"+id+"%").equals(item.command.trim())) return false;
                if(oldId.replace("-","").equalsIgnoreCase(id.replace("-","")) ||
                    c.getAttribute("label").replace("-","").equalsIgnoreCase(item.label.replace("-",""))) {
                    protectedRows.add(item.title()+" · misma aplicación con otros argumentos");
                    return false;
                }
            }
            if(item.label.equalsIgnoreCase(c.getAttribute("label").trim())) {
                protectedRows.add(item.title()+" · etiqueta en uso");
                return false;
            }
        }
        return true;
    }

    private static Set<String> refs(Item i) {
        Set<String> ids=new LinkedHashSet<>();
        Matcher m=REFS.matcher(i.template==null?i.command:i.template.getTextContent());
        while(m.find()) ids.add(m.group(1));
        return ids;
    }

    private boolean compatible(Item i) {
        for(String id:refs(i)) {
            List<String> a=local.get(id),b=remote.get(id);
            if((a==null && (b==null || b.isEmpty())) ||
                (a!=null && (a.isEmpty() || (b!=null && !sameApp(a,b))))) {
                protectedRows.add(i.title()+" · revisa la regla "+id);
                return false;
            }
        }
        return true;
    }

    /** When previous is supplied, only offer additions made in this revision. */
    void compare(Config previous,boolean systemsOnly) throws Exception {
        Map<String,Element> old=new HashMap<>();
        Map<String,List<String>> prior=Collections.emptyMap();
        if(previous!=null) {
            Config adapted=previous.profile(saf);
            prior=adapted.emulatorEntries();
            for(Element s:children(parse(adapted.systems).getDocumentElement(),"system")) old.put(value(s,"name"),s);
        }
        for(Element s:children(parse(source.systems).getDocumentElement(),"system")) {
            String k=value(s,"name");
            if(k.isEmpty()) continue;
            Element dest=systems.get(k);
            if(dest==null) {
                if(old.containsKey(k)) continue;
                boolean real=false;
                for(Element c:children(s,"command")) if(!c.getTextContent().trim().isEmpty()
                    && !"PLACEHOLDER %ROM%".equals(c.getTextContent().trim())) real=true;
                Item i=new Item(k,value(s,"fullname"),"","","",s);
                if(real && compatible(i)) items.add(i);
                continue;
            }
            if(systemsOnly) continue;
            for(Element c:children(s,"command")) {
                if(!plain(c) || alreadySeparate(covered,dest,c)) continue;
                String t=c.getTextContent(),label=c.getAttribute("label");
                boolean existed=false;
                if(old.containsKey(k)) for(Element o:children(old.get(k),"command"))
                    if(o.getTextContent().equals(t) && o.getAttribute("label").equals(label)) existed=true;
                Item i=new Item(k,label,t,"","",null);
                if(!existed && eligible(i,dest) && compatible(i)) items.add(i);
            }
        }
        if(systemsOnly) return;
        for(Map.Entry<String,List<String>> e:remote.entrySet()) {
            String rule=e.getKey();
            if(!local.containsKey(rule)) continue; // new rules travel with their command
            for(String x:e.getValue()) {
                if(components.contains(normalizeComponent(x)) || sameApp(prior.get(rule),Collections.singletonList(x))) continue;
                items.add(new Item("","","",rule,x,null));
            }
        }
    }

    List<Item> templates() throws Exception {
        Map<String,Item> choices=new LinkedHashMap<>();
        for(Element s:systems.values()) for(Element c:children(s,"command")) {
            String t=c.getTextContent(),l=c.getAttribute("label");
            if(!plain(c) || firstRule(t).isEmpty() || l.trim().isEmpty()) continue;
            Item i=new Item(value(s,"name"),l,t,"","",null);
            if(compatible(i)) choices.putIfAbsent(l+"\n"+t,i);
        }
        return new ArrayList<>(choices.values());
    }

    void destinations(String label,String command) throws Exception {
        if(label.trim().isEmpty() || label.length()>180 || command.length()>4000 || firstRule(command).isEmpty())
            throw new IOException("Comprueba la etiqueta y el comando.");
        for(Map.Entry<String,Element> e:systems.entrySet()) {
            Item i=new Item(e.getKey(),label,command,"","",null);
            if(eligible(i,e.getValue()) && compatible(i)) items.add(i);
        }
    }

    /** Build the proposed rule and command in memory. An empty selection never creates a rule. */
    static Additions manual(Config base,String label,String rule,String component,String input) throws Exception {
        label=label.trim(); rule=rule.trim(); component=component.trim(); input=input.trim();
        if(label.isEmpty() || label.contains("\n") || label.contains("\r"))
            throw new IOException("Indica el nombre que aparecerá en ES-DE.");
        String explicit=firstRule(input);
        if(input.startsWith("%EMULATOR_") && explicit.isEmpty())
            throw new IOException("Revisa la variable de emulador del comando.");
        if(rule.isEmpty()) rule=explicit;
        if(!explicit.isEmpty() && !explicit.equals(rule))
            throw new IOException("La regla del comando y la elegida no coinciden.");
        Map<String,List<String>> known=base.emulatorEntries();
        if(!component.isEmpty() && (!component.contains("/") || !validComponent(component)))
            throw new IOException("Usa el formato paquete/actividad, por ejemplo com.ejemplo.app/.MainActivity.");
        if(rule.isEmpty()) {
            if(component.isEmpty()) throw new IOException("Escribe el paquete y la actividad o elige una regla existente.");
            String id=java.text.Normalizer.normalize(label,java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}","").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+","-").replaceAll("^-|-$","");
            if(id.length()>60) id=id.substring(0,60);
            if(id.isEmpty()) id="EMULADOR";
            boolean existingComponent=false;
            for(List<String> entries:known.values()) if(sameApp(entries,Collections.singletonList(component))) existingComponent=true;
            if(known.containsKey(id) || existingComponent)
                id=base.dedicatedRuleId(id,component);
            rule=id;
        }
        if(!rule.matches("[A-Za-z0-9_!+.-]{1,80}")) throw new IOException("Identificador de regla no válido.");
        Config catalog=base;
        if(known.containsKey(rule)) {
            if(known.get(rule).isEmpty()) throw new IOException("La regla elegida no tiene actividades.");
            if(!component.isEmpty() && !base.exclusiveRule(rule,component))
                throw new IOException("La regla ya apunta a otras actividades. Deja el identificador vacío para generar uno propio.");
        } else {
            if(component.isEmpty()) throw new IOException("Para una regla nueva indica el paquete y la actividad.");
            catalog=base.createRule(rule,Collections.singletonList(component));
        }
        String command=explicit.isEmpty()?"%EMULATOR_"+rule+"%"+(input.isEmpty()?"":" "+input):input;
        Matcher references=REFS.matcher(command);
        while(references.find()) if(!references.group(1).equals(rule) && !known.containsKey(references.group(1)))
            throw new IOException("Falta la regla "+references.group(1));
        Additions plan=new Additions(base,catalog);
        plan.destinations(label,command);
        return plan;
    }

    void core(String label,String file) throws Exception {
        if(!file.matches("[A-Za-z0-9_+-][A-Za-z0-9_.+-]{0,148}\\.so") || file.contains(".."))
            throw new IOException("Escribe solo el nombre del archivo del núcleo terminado en .so");
        for(Element s:children(parse(source.systems).getDocumentElement(),"system"))
            for(Element c:children(s,"command")) {
                String t=c.getTextContent();
                Matcher m=Pattern.compile("(/cores/)[A-Za-z0-9_.+-]+\\.so(?=\\s|$)").matcher(t);
                if(firstRule(t).equals("RETROARCH") && m.find() && t.endsWith(saf?"%EXTRA_ROM%=%ROMSAF%":"%EXTRA_ROM%=%ROM%")) {
                    destinations(label,t.substring(0,m.end(1))+file+t.substring(m.end()));
                    return;
                }
            }
        throw new IOException("No hay una plantilla válida de RetroArch.");
    }

    String fullName(String key) {
        Element system=systems.get(key);
        return system==null?"":value(system,"fullname");
    }

    String describe(Item item) {
        StringBuilder text=new StringBuilder(item.detail());
        if(!item.command.isEmpty()) {
            List<String> others=uses.getOrDefault(item.command,Collections.emptyList());
            if(!others.isEmpty()) text.append("\nYa se usa en ").append(String.join(", ",others));
        }
        Element dest=systems.get(item.system);
        if(dest!=null && provisional(children(dest,"command"))) text.append("\nSustituye el único marcador provisional sin etiqueta.");
        for(String id:refs(item)) if(!local.containsKey(id))
            text.append("\n+ Regla ").append(id).append("\n").append(String.join("\n",remote.get(id)));
        return text.toString();
    }

    private static boolean provisional(List<Element> cs) {
        return cs.size()==1 && !cs.get(0).hasAttributes() && plain(cs.get(0))
            && cs.get(0).getChildNodes().getLength()==1 && cs.get(0).getTextContent().equals("PLACEHOLDER %ROM%");
    }

    Config apply(Collection<Item> selection) throws Exception {
        if(selection.isEmpty()) return base;
        Document rd=parse(base.rules),sd=parse(base.systems);
        Element rules=rd.getDocumentElement(),root=sd.getDocumentElement();
        boolean ruleChange=false,systemChange=false;
        for(Item i:new LinkedHashSet<>(selection)) {
            if(!items.contains(i)) throw new IOException("Repite la comparación.");
            if(!i.entry.isEmpty()) {
                Element em=find(rules,"emulator",i.rule,true),group=null;
                for(Element g:children(em,"rule")) if("androidpackage".equals(g.getAttribute("type"))) group=g;
                if(group==null) throw new IOException("Revisa la regla "+i.rule);
                Element entry=rd.createElement("entry");entry.setTextContent(i.entry);group.appendChild(entry);
                ruleChange=true;
                continue;
            }
            for(String id:refs(i)) if(find(rules,"emulator",id,true)==null) {
                Element em=rd.createElement("emulator"),group=rd.createElement("rule");
                em.setAttribute("name",id);group.setAttribute("type","androidpackage");
                for(String x:remote.get(id)) {
                    Element entry=rd.createElement("entry");entry.setTextContent(x);group.appendChild(entry);
                }
                em.appendChild(group);rules.appendChild(em);ruleChange=true;
            }
            systemChange=true;
            if(i.template!=null) { root.appendChild(sd.importNode(i.template,true));continue; }
            Element sys=find(root,"system",i.system,false);
            List<Element> cs=children(sys,"command");
            for(Element c:cs) if(c.getAttribute("label").equals(i.label)) throw new IOException("Etiqueta repetida en "+i.system);
            Element cmd=sd.createElement("command");cmd.setAttribute("label",i.label);cmd.setTextContent(i.command);
            if(provisional(cs)) sys.replaceChild(cmd,cs.get(0));
            else if(cs.isEmpty()) {
                List<Element> platforms=children(sys,"platform");
                sys.insertBefore(cmd,platforms.isEmpty()?null:platforms.get(0));
            }
            else sys.insertBefore(cmd,cs.get(cs.size()-1).getNextSibling());
        }
        Config out=new Config(ruleChange?serialize(rd):base.rules,systemChange?serialize(sd):base.systems);
        Report result=out.validate();
        if(!result.ok()) throw new IOException(result.detail());
        return out;
    }
}
