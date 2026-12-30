package com.retroxml.manager;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import javax.xml.parsers.*;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

/** Paired ES-DE documents. Never executes launch strings or external XML entities. */
public final class Config {
    public static final String RULES="es_find_rules.xml", SYSTEMS="es_systems.xml";
    public static final int LIMIT=2*1024*1024;
    private static final Pattern REF=Pattern.compile("%EMULATOR_([^%]+)%");
    private static final Pattern BROKEN=Pattern.compile("%EMULATOR_([A-Za-z0-9_!+.-]+)(?=\\s|$)");
    public final String rules, systems;
    public Config(String r,String s){rules=r;systems=s;}
    public static Document parse(String xml) throws Exception {
        if(xml.getBytes(StandardCharsets.UTF_8).length>LIMIT) throw new IOException("XML demasiado grande");
        // Reject DOCTYPE and ENTITY proactively; secure parser features are mandatory.
        String upper=xml.toUpperCase(Locale.ROOT);
        if(upper.contains("<!DOCTYPE")||upper.contains("<!ENTITY"))throw new IOException("DTD o entidades externas no permitidas");
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(false);
        feature(f,"http://apache.org/xml/features/disallow-doctype-decl",true);
        feature(f,"http://xml.org/sax/features/external-general-entities",false);
        feature(f,"http://xml.org/sax/features/external-parameter-entities",false);
        f.setExpandEntityReferences(false);
        DocumentBuilder b=f.newDocumentBuilder();
        b.setEntityResolver((pub,sys)->{throw new org.xml.sax.SAXException("Entidad externa");});
        return b.parse(new InputSource(new StringReader(xml.startsWith("\uFEFF")?xml.substring(1):xml)));
    }
    private static void feature(DocumentBuilderFactory f,String k,boolean v){try{f.setFeature(k,v);}catch(ParserConfigurationException ignored){/* preflight rejects DTDs; resolver rejects every external entity */}}
    static List<Element> children(Element p,String tag){
        List<Element> r=new ArrayList<>(); for(Node n=p.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element && (tag==null||tag.equals(n.getNodeName()))) r.add((Element)n); return r;
    }
    static String value(Element p,String tag){for(Element e:children(p,tag))return e.getTextContent().trim();return "";}
    static String id(Element e){return e.getAttribute("name");}
    static Element find(Element root,String tag,String key,boolean attr){
        for(Element e:children(root,tag))if((attr?id(e):value(e,"name")).equals(key))return e; return null;
    }
    /** Keep the actual failing node, never infer an editor target from translated messages. */
    static final class Problem {
        final String message,system;
        final boolean rules;
        final int index;
        private final Element node;
        private final int parseLine;
        Problem(String message,boolean rules,Element node,int line,String system,int index){
            this.message=message;this.rules=rules;this.node=node;this.parseLine=line;
            this.system=system;this.index=index;
        }
        String title(){
            if(index<0)return message+" · "+(rules?RULES:SYSTEMS);
            String label=node.getAttribute("label");
            String suffix=label.isEmpty()?" (sin etiqueta)":message.endsWith(" · "+label)?"":" · "+label;
            return message+" · comando "+(index+1)+suffix;
        }
        boolean opensCommand(){
            return index>=0&&plainCommand(node)&&uniqueSystem(node.getOwnerDocument(),system)!=null;
        }
        int line(Config source){
            if(node==null)return Math.max(1,parseLine);
            // DOM and start tags share document order. Skip fake tags inside XML markup.
            String xml=rules?source.rules:source.systems;
            NodeList elements=node.getOwnerDocument().getElementsByTagName("*");
            int ordinal=0;
            try{
                for(int p=0;(p=xml.indexOf('<',p))>=0;){
                    if(xml.startsWith("<!--",p)){p=afterMarkup(xml,p+4,"-->");continue;}
                    if(xml.startsWith("<![CDATA[",p)){p=afterMarkup(xml,p+9,"]]>");continue;}
                    if(xml.startsWith("<?",p)){p=afterMarkup(xml,p+2,"?>");continue;}
                    if(xml.charAt(p+1)!='/'&&elements.item(ordinal++)==node){
                        int line=1;
                        for(int i=0;i<p;i++)if(xml.charAt(i)=='\n'||(xml.charAt(i)=='\r'&&xml.charAt(i+1)!='\n'))line++;
                        return line;
                    }
                    p=tagEnd(xml,p+1)+1;
                }
            }catch(IOException ignored){/* Fall back to the start of the selected file. */}
            return 1;
        }
    }
    public static final class Report {
        public final List<String> errors=new ArrayList<>(), warnings=new ArrayList<>();
        final List<Problem> problems=new ArrayList<>();
        private void add(Problem problem){problems.add(problem);errors.add(problem.message);}
        private void xml(boolean rules,Exception e){
            int line=e instanceof org.xml.sax.SAXParseException?((org.xml.sax.SAXParseException)e).getLineNumber():1;
            add(new Problem(xmlError(rules?RULES:SYSTEMS,e),rules,null,line,null,-1));
        }
        private void issue(String message,boolean rules,Element node){
            add(new Problem(message,rules,node,1,null,-1));
        }
        public int emulators, systems, commands, retroSaf, retroNormal;
        public boolean ok(){return errors.isEmpty();}
        public String summary(){return emulators+" emuladores · "+systems+" sistemas · "+commands+" comandos\nRetroArch: "+retroNormal+" normal / "+retroSaf+" SAF";}
        public String detail(){return summary()+"\n\n"+(errors.isEmpty()?"Sin errores estructurales.":String.join("\n",errors))+(warnings.isEmpty()?"":"\n\nAvisos:\n"+String.join("\n",warnings));}
    }
    public Report validate() {
        Report r=new Report();
        Element rr=null,ss=null;
        try{rr=parse(rules).getDocumentElement();if(!"ruleList".equals(rr.getTagName()))throw new IOException("Se esperaba ruleList");}catch(Exception e){r.xml(true,e);}
        try{ss=parse(systems).getDocumentElement();if(!"systemList".equals(ss.getTagName()))throw new IOException("Se esperaba systemList");}catch(Exception e){r.xml(false,e);}
        if(!r.ok())return r;
        try{
            Set<String> ids=new HashSet<>(), systemsSeen=new HashSet<>(), retroRules=retroArchRules(rr);
            for(Element e:children(rr,"emulator")){
                String n=id(e);
                if(n.isEmpty()||!ids.add(n))r.issue("Regla vacía o duplicada: "+n,true,e);
                r.emulators++;
                boolean has=false;Set<String> unique=new HashSet<>();
                for(Element rule:children(e,"rule")) if("androidpackage".equals(rule.getAttribute("type")))
                    for(Element en:children(rule,"entry")){
                        String v=en.getTextContent().trim(); has=true;
                        if(!validComponent(v))r.issue("Paquete/actividad inválido: "+n+" · "+v,true,en);
                        if(!unique.add(v))r.warnings.add("Entrada repetida: "+n+" · "+v);
                    }
                if(!has)r.warnings.add("Sin androidpackage: "+n);
            }
            for(Element e:children(ss,"system")){
                String n=value(e,"name");
                if(n.isEmpty()){r.warnings.add("Bloque de sistema vacío (conservado).");continue;}
                r.systems++;
                if(!systemsSeen.add(n))r.issue("Sistema duplicado: "+n,false,e);
                Set<String> labels=new HashSet<>();
                int index=-1;
                for(Element c:children(e,"command")){
                    index++;r.commands++; String t=c.getTextContent();
                    if(t.trim().isEmpty())r.add(new Problem("Comando vacío: "+n,false,c,1,n,index));
                    if(c.hasAttribute("label")&&!labels.add(c.getAttribute("label")))r.warnings.add("Etiqueta repetida: "+n+" · "+c.getAttribute("label"));
                    MissingPercent issue=missingPercent(t);
                    if(issue!=null)r.add(new Problem(issue.message+" · "+n+" · "+c.getAttribute("label"),false,c,1,n,index));
                    // A missing delimiter must not consume the opening % of the next variable.
                    Matcher m=REF.matcher(issue==null?t:BROKEN.matcher(t).replaceAll("$0%"));while(m.find())if(!ids.contains(m.group(1)))r.warnings.add("Regla no incluida en esta copia: "+m.group(1)+" ("+n+")");
                    RomArgument retro=retroRomArgument(t,retroRules);if(retro!=null){if(retro.saf)r.retroSaf++;else r.retroNormal++;}
                }
            }
        }catch(Exception e){r.issue("No se pudo validar el contenido: "+e.getMessage(),false,null);}
        return r;
    }
    private static String xmlError(String file,Exception e){
        String where="";
        if(e instanceof org.xml.sax.SAXParseException){org.xml.sax.SAXParseException p=(org.xml.sax.SAXParseException)e;if(p.getLineNumber()>0)where=" · línea "+p.getLineNumber()+(p.getColumnNumber()>0?", columna "+p.getColumnNumber():"");}
        return file+where+": "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());
    }
    public Report validateDocument(boolean ruleFile){
        return ruleFile?new Config(rules,"<systemList/>").validate():new Config("<ruleList/>",systems).validate();
    }
    static String normalizeComponent(String s){int i=s.indexOf('/');if(i<0)return s;String pkg=s.substring(0,i),a=s.substring(i+1);return pkg+"/"+(a.startsWith(".")?pkg+a:a);}
    static boolean validComponent(String s){
        return s.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+(?:/(?:\\.)?[A-Za-z0-9_$]+(?:\\.[A-Za-z0-9_$]+)*)?");
    }
    /**
     * Writes ES-DE XML in the same readable layout as the shipped configuration:
     * four-space indentation and a blank line between each top-level system/rule.
     * Never emit the DOM transformer's compact, single-line "letter" format.
     */
    private static void removeFormattingWhitespace(Node parent){
        boolean hasElementChild=false;
        for(Node child=parent.getFirstChild();child!=null;child=child.getNextSibling())
            if(child.getNodeType()==Node.ELEMENT_NODE){hasElementChild=true;break;}
        for(Node child=parent.getFirstChild();child!=null;){
            Node next=child.getNextSibling();
            if(hasElementChild&&child.getNodeType()==Node.TEXT_NODE&&child.getNodeValue().trim().isEmpty())
                parent.removeChild(child);
            else if(child.getNodeType()==Node.ELEMENT_NODE)
                removeFormattingWhitespace(child);
            child=next;
        }
    }
    static String serialize(Document d)throws Exception{
        removeFormattingWhitespace(d.getDocumentElement());
        TransformerFactory f=TransformerFactory.newInstance(); Transformer t=f.newTransformer();
        t.setOutputProperty(OutputKeys.ENCODING,"UTF-8");
        t.setOutputProperty(OutputKeys.INDENT,"yes");
        t.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION,"no");
        try{t.setOutputProperty("{http://xml.apache.org/xslt}indent-amount","4");}catch(IllegalArgumentException ignored){}
        StringWriter w=new StringWriter();t.transform(new DOMSource(d),new StreamResult(w));
        String xml=w.toString().replace("\r\n","\n").replace('\r','\n');
        xml=xml.replaceFirst("^<\\?xml[^?]*\\?>","<?xml version=\"1.0\"?>");
        // Pretty transformers may inject indentation inside comment-only commands.
        // That whitespace becomes command text in ES-DE, so collapse only this empty shape.
        xml=xml.replaceAll("(?s)(<command(?:\\\\s+[^>]*)?>)\\\\s*(<!--.*?-->)(\\\\s*</command>)","$1$2</command>");
        String root=d.getDocumentElement().getTagName();
        if("systemList".equals(root))xml=xml.replaceAll("(?m)(</system>)[ \\t]*\\n([ \\t]*<system>)","$1\n\n$2");
        else if("ruleList".equals(root))xml=xml.replaceAll("(?m)(</emulator>)[ \\t]*\\n([ \\t]*<emulator\\b)","$1\n\n$2");
        return xml;
    }
    /** Returns the selected system as a standalone XML fragment for inspection and editing. */
    public String systemXmlFragment(String name)throws Exception{
        Element system=find(parse(systems).getDocumentElement(),"system",name,false);
        if(system==null)throw new IOException("Sistema no encontrado");
        TransformerFactory factory=TransformerFactory.newInstance();
        Transformer transformer=factory.newTransformer();
        transformer.setOutputProperty(OutputKeys.ENCODING,"UTF-8");
        transformer.setOutputProperty(OutputKeys.INDENT,"yes");
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION,"yes");
        StringWriter writer=new StringWriter();
        transformer.transform(new DOMSource(system),new StreamResult(writer));
        return writer.toString();
    }

    /** Returns one complete emulator rule as an independent XML fragment. */
    public String emulatorXmlFragment(String emulatorId)throws Exception{
        Element emulator=find(parse(rules).getDocumentElement(),"emulator",emulatorId,true);
        if(emulator==null)throw new IOException("Regla de emulador no encontrada: "+emulatorId);
        return xmlFragment(emulator);
    }

    /** Returns one launch command from a source system as an independent XML fragment. */
    public String commandXmlFragment(String systemId,int index)throws Exception{
        Element system=find(parse(systems).getDocumentElement(),"system",systemId,false);
        if(system==null)throw new IOException("Sistema de origen no encontrado.");
        List<Element> commands=children(system,"command");
        if(index<0||index>=commands.size())throw new IOException("Comando de origen no encontrado.");
        return xmlFragment(commands.get(index));
    }

    private static String xmlFragment(Element element)throws Exception{
        TransformerFactory factory=TransformerFactory.newInstance();
        Transformer transformer=factory.newTransformer();
        transformer.setOutputProperty(OutputKeys.ENCODING,"UTF-8");
        transformer.setOutputProperty(OutputKeys.INDENT,"yes");
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION,"yes");
        StringWriter writer=new StringWriter();
        transformer.transform(new DOMSource(element),new StreamResult(writer));
        return writer.toString();
    }

    private static String equivalentRuleId(Element root,Element source){
        Element normalized=(Element)source.cloneNode(true);normalized.removeAttribute("name");
        removeFormattingWhitespace(normalized);
        for(Element candidate:children(root,"emulator")){
            Element existing=(Element)candidate.cloneNode(true);existing.removeAttribute("name");
            removeFormattingWhitespace(existing);
            if(existing.isEqualNode(normalized))return id(candidate);
        }
        return null;
    }

    /** Imports a single external rule. A different rule with the same ID gets a fresh ID. */
    public Config importExternalRuleFrom(Config foreign,String sourceId)throws Exception{
        if(!validate().ok())throw new IOException("Repara primero el borrador actual.");
        if(!foreign.validate().ok())throw new IOException("Los XML de origen no son válidos.");
        Element source=find(parse(foreign.rules).getDocumentElement(),"emulator",sourceId,true);
        if(source==null)throw new IOException("Regla externa no encontrada.");
        Document target=parse(rules);Element root=target.getDocumentElement();
        Element current=find(root,"emulator",sourceId,true);
        if(current!=null&&current.isEqualNode(source))return this;
        String equivalent=equivalentRuleId(root,source);
        if(equivalent!=null)return this;
        Set<String> used=new HashSet<>();for(Element e:children(root,"emulator"))used.add(id(e));
        String targetId=sourceId;
        if(current!=null)targetId=freeId(sourceId,used);
        Element copy=(Element)target.importNode(source,true);copy.setAttribute("name",targetId);root.appendChild(copy);
        Config result=new Config(serialize(target),systems);
        Report report=result.validate();if(!report.ok())throw new IOException("La regla no se puede incorporar: "+report.detail());
        return result;
    }

    /** Adds one external launch command to an existing local system without replacing local commands. */
    public Config importExternalCommandFrom(Config foreign,String sourceSystemId,int commandIndex)throws Exception{
        if(!validate().ok())throw new IOException("Repara primero el borrador actual.");
        if(!foreign.validate().ok())throw new IOException("Los XML de origen no son válidos.");
        Document sourceSystems=parse(foreign.systems),sourceRules=parse(foreign.rules);
        Element sourceSystem=find(sourceSystems.getDocumentElement(),"system",sourceSystemId,false);
        if(sourceSystem==null)throw new IOException("Sistema de origen no encontrado.");
        List<Element> sourceCommands=children(sourceSystem,"command");
        if(commandIndex<0||commandIndex>=sourceCommands.size())throw new IOException("Comando de origen no encontrado.");
        Document localSystems=parse(systems),localRules=parse(rules);
        Element localSystem=find(localSystems.getDocumentElement(),"system",sourceSystemId,false);
        if(localSystem==null)throw new IOException("Primero añade la consola completa: no existe ese sistema en tu configuración.");
        Element incoming=sourceCommands.get(commandIndex);
        String label=incoming.getAttribute("label"),commandText=incoming.getTextContent();
        Element localRuleRoot=localRules.getDocumentElement();
        Set<String> used=new HashSet<>();for(Element e:children(localRuleRoot,"emulator"))used.add(id(e));
        Map<String,String> remap=new LinkedHashMap<>();
        Matcher matcher=REF.matcher(commandText);
        while(matcher.find()){
            String sourceId=matcher.group(1);
            if(remap.containsKey(sourceId))continue;
            Element sourceRule=find(sourceRules.getDocumentElement(),"emulator",sourceId,true);
            if(sourceRule==null)throw new IOException("Falta la regla externa "+sourceId+".");
            Element current=find(localRuleRoot,"emulator",sourceId,true);
            String targetId=sourceId;
            if(current!=null&&!current.isEqualNode(sourceRule)){
                String equivalent=equivalentRuleId(localRuleRoot,sourceRule);
                if(equivalent!=null){remap.put(sourceId,equivalent);continue;}
                targetId=freeId(sourceId,used);
            }else if(current==null)used.add(sourceId);
            if(current==null||!current.isEqualNode(sourceRule)){
                Element copy=(Element)localRules.importNode(sourceRule,true);copy.setAttribute("name",targetId);localRuleRoot.appendChild(copy);
            }
            remap.put(sourceId,targetId);
        }
        StringBuffer rewritten=new StringBuffer();matcher=REF.matcher(commandText);
        while(matcher.find())matcher.appendReplacement(rewritten,Matcher.quoteReplacement("%EMULATOR_"+remap.get(matcher.group(1))+"%"));
        matcher.appendTail(rewritten);
        for(Element existing:children(localSystem,"command")){
            if(existing.getAttribute("label").equals(label)){
                if(existing.getTextContent().equals(rewritten.toString()))return this;
                throw new IOException("Ya existe una opción de apertura con la etiqueta «"+label+"». No se ha sustituido.");
            }
        }
        Element copy=(Element)localSystems.importNode(incoming,true);copy.setTextContent(rewritten.toString());
        List<Element> localCommands=children(localSystem,"command");
        if(localCommands.size()==1&&localCommands.get(0).getTextContent().trim().startsWith("PLACEHOLDER "))
            localSystem.replaceChild(copy,localCommands.get(0));
        else localSystem.appendChild(copy);
        Config result=new Config(serialize(localRules),serialize(localSystems));
        Report report=result.validate();if(!report.ok())throw new IOException("El comando no se puede incorporar: "+report.detail());
        return result;
    }

    /** Replaces exactly one system from an edited fragment, without changing its identity. */
    public Config replaceSystemXmlFragment(String originalId,String fragment)throws Exception{
        Document edited=parse(fragment);
        Element replacement=edited.getDocumentElement();
        if(!"system".equals(replacement.getTagName()))throw new IOException("El fragmento debe contener un único elemento <system>.");
        if(!originalId.equals(value(replacement,"name")))throw new IOException("El identificador del sistema no se puede cambiar desde el editor XML. Usa Editar datos de la consola.");
        Document target=parse(systems);
        Element root=target.getDocumentElement();
        Element current=null;
        int matches=0;
        for(Element candidate:children(root,"system"))if(originalId.equals(value(candidate,"name"))){current=candidate;matches++;}
        if(matches!=1||current==null)throw new IOException("El sistema no es único en el XML original.");
        Node imported=target.importNode(replacement,true);
        current.getParentNode().replaceChild(imported,current);
        Config result=new Config(rules,serialize(target));
        Report report=result.validate();
        if(!report.ok())throw new IOException("No se puede aceptar este fragmento XML:\n"+report.detail());
        return result;
    }

    /** Emulator rules referenced by the selected system's launch commands. */
    public List<String[]> emulatorsForSystem(String name)throws Exception{
        Element system=find(parse(systems).getDocumentElement(),"system",name,false);
        if(system==null)throw new IOException("Sistema no encontrado");
        Map<String,List<String>> entries=emulatorEntries();
        LinkedHashSet<String> ids=new LinkedHashSet<>();
        Pattern refs=Pattern.compile("%EMULATOR_([A-Za-z0-9_!+.-]{1,80})%");
        for(Element command:children(system,"command")){
            Matcher matcher=refs.matcher(command.getTextContent());
            while(matcher.find())ids.add(matcher.group(1));
        }
        List<String[]> result=new ArrayList<>();
        for(String id:ids){
            List<String> packages=entries.get(id);
            result.add(new String[]{id,packages==null||packages.isEmpty()?"Sin actividad Android asociada":String.join("\n",packages)});
        }
        return result;
    }

    /** One-pass, display-ready metadata for the system browser and import picker. */
    public List<String[]> systemDetails()throws Exception{
        List<String[]> result=new ArrayList<>();
        for(Element e:children(parse(systems).getDocumentElement(),"system")){
            result.add(new String[]{value(e,"name"),value(e,"fullname"),value(e,"path"),value(e,"extension"),value(e,"platform"),value(e,"theme"),Integer.toString(children(e,"command").size())});
        }
        return result;
    }
    public List<String> systemLabels()throws Exception{
        List<String> l=new ArrayList<>();for(Element e:children(parse(systems).getDocumentElement(),"system")){
            String n=value(e,"name");if(!n.isEmpty())l.add(n+" · "+value(e,"fullname"));
        }return l;
    }
    public static String systemId(String label){int p=label.indexOf(" · ");return p<0?label:label.substring(0,p);}
    public Map<String,List<String>> emulatorEntries()throws Exception{
        Map<String,List<String>> m=new LinkedHashMap<>();
        for(Element e:children(parse(rules).getDocumentElement(),"emulator")){
            List<String> a=new ArrayList<>();
            for(Element rule:children(e,"rule"))if("androidpackage".equals(rule.getAttribute("type")))for(Element en:children(rule,"entry"))a.add(en.getTextContent().trim());
            m.put(id(e),a);
        }return m;
    }
    /** Ordered command labels and raw command text for one source system. */
    public List<String[]> systemCommandDetails(String systemId)throws Exception{
        Element system=find(parse(systems).getDocumentElement(),"system",systemId,false);
        if(system==null)throw new IOException("Sistema no encontrado");
        List<String[]> result=new ArrayList<>();
        for(Element command:children(system,"command"))
            result.add(new String[]{command.getAttribute("label"),command.getTextContent()});
        return result;
    }
    public List<String> commandRows(String emulator)throws Exception{
        List<String> result=new ArrayList<>();
        for(Element e:children(parse(systems).getDocumentElement(),"system"))for(Element c:children(e,"command"))
            if(c.getTextContent().contains("%EMULATOR_"+emulator+"%"))
                result.add(value(e,"name")+" · "+c.getAttribute("label")+"\n"+c.getTextContent());
        return result;
    }
    private static boolean exclusive(Element em,String component){
        if(em==null)return false;
        List<Element> rules=children(em,"rule");if(rules.size()!=1||!"androidpackage".equals(rules.get(0).getAttribute("type")))return false;
        List<Element> entries=children(rules.get(0),"entry");
        return entries.size()==1&&normalizeComponent(entries.get(0).getTextContent().trim()).equals(normalizeComponent(component));
    }
    boolean exclusiveRule(String id,String component)throws Exception{
        return exclusive(find(parse(rules).getDocumentElement(),"emulator",id,true),component);
    }
    String dedicatedRuleId(String preferred,String component)throws Exception{
        if(!validComponent(component)||!component.contains("/"))throw new IOException("Actividad no válida");
        Element root=parse(rules).getDocumentElement();
        if(preferred.matches("[A-Za-z0-9_!+.-]{1,80}")&&exclusive(find(root,"emulator",preferred,true),component))return preferred;
        // A previously created exclusive rule is reused on subsequent visits.
        for(Element em:children(root,"emulator"))if(id(em).matches("[A-Za-z0-9_!+.-]{1,80}")&&exclusive(em,component))return id(em);
        String safe=preferred.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+","-").replaceAll("^-|-$","");if(safe.isEmpty())safe="EMULADOR";
        safe=safe.substring(0,Math.min(45,safe.length()));
        byte[] bytes=java.security.MessageDigest.getInstance("SHA-256").digest(normalizeComponent(component).getBytes(StandardCharsets.UTF_8));
        StringBuilder hash=new StringBuilder();for(int i=0;i<6;i++)hash.append(String.format(Locale.ROOT,"%02X",bytes[i]&255));
        String stem="RX-"+safe+"-"+hash,answer=stem;int suffix=2;
        while(find(root,"emulator",answer,true)!=null)answer=stem+"-"+suffix++;
        return answer;
    }
    static String firstRule(String command){
        if(command==null)return "";Matcher m=Pattern.compile("^%EMULATOR_([A-Za-z0-9_!+.-]{1,80})%(?:\\s|$)").matcher(command.trim());return m.find()?m.group(1):"";
    }
    public Config add(String ruleId,String component,String system,String label,String command)throws Exception{
        if(!ruleId.matches("[A-Za-z0-9_!+.-]{1,80}")||!validComponent(component)||!component.contains("/"))throw new IOException("Identificador o actividad no válidos");
        if(label.trim().isEmpty()||label.length()>180||command.length()>4000||!ruleId.equals(firstRule(command)))throw new IOException("Etiqueta o comando no válidos: el comando debe empezar por %EMULATOR_"+ruleId+"%.");
        Document rd=parse(rules),sd=parse(systems);Element rr=rd.getDocumentElement(),sr=sd.getDocumentElement();
        Element sys=find(sr,"system",system,false);if(sys==null)throw new IOException("Sistema no encontrado");
        Element em=find(rr,"emulator",ruleId,true);boolean created=em==null;
        if(!created&&!exclusive(em,component))throw new IOException("Esta regla apunta a otras variantes. Usa una regla exclusiva para la actividad seleccionada.");
        if(created){
            em=rd.createElement("emulator");em.setAttribute("name",ruleId);rr.appendChild(em);
            Element rule=rd.createElement("rule");rule.setAttribute("type","androidpackage");em.appendChild(rule);
            Element en=rd.createElement("entry");en.setTextContent(component);rule.appendChild(en);
        }
        String newRules=created?serialize(rd):rules;
        for(Element c:children(sys,"command")){
            if(c.getAttribute("label").equals(label)){
                if(c.getTextContent().trim().equals(command.trim()))return created?new Config(newRules,systems):this;
                throw new IOException("Ya existe esa etiqueta. Elige otra o edita el comando explícitamente.");
            }
        }
        Element cmd=sd.createElement("command");cmd.setAttribute("label",label);cmd.setTextContent(command);
        List<Element> cs=children(sys,"command");
        if(cs.size()==1&&cs.get(0).getTextContent().trim().startsWith("PLACEHOLDER "))sys.replaceChild(cmd,cs.get(0));else if(cs.isEmpty())sys.appendChild(cmd);else sys.insertBefore(cmd,cs.get(cs.size()-1).getNextSibling());
        Config result=new Config(newRules,serialize(sd));if(!result.validate().ok())throw new IOException(result.validate().detail());return result;
    }
    private static final Set<String> RETROARCH_COMPONENTS=new HashSet<>(Arrays.asList(
        "com.retroarch.aarch64/com.retroarch.browser.retroactivity.RetroActivityFuture",
        "com.retroarch.ra32/com.retroarch.browser.retroactivity.RetroActivityFuture",
        "com.retroarch/com.retroarch.browser.retroactivity.RetroActivityFuture"));
    /** Custom overlays may omit the built-in RETROARCH rule. A defined rule is authoritative. */
    private static Set<String> retroArchRules(Element root){
        Set<String> result=new HashSet<>(),seen=new HashSet<>(),duplicate=new HashSet<>();
        result.add("RETROARCH");
        for(Element em:children(root,"emulator")){
            String name=id(em);result.remove(name);
            if(!seen.add(name)){duplicate.add(name);continue;}
            List<Element> rr=children(em,"rule");boolean all=!rr.isEmpty(),any=false;
            for(Element rule:rr){
                if(!"androidpackage".equals(rule.getAttribute("type"))){all=false;continue;}
                List<Element> entries=children(rule,"entry");if(entries.isEmpty())all=false;
                for(Element entry:entries){any=true;if(!RETROARCH_COMPONENTS.contains(normalizeComponent(entry.getTextContent().trim())))all=false;}
            }
            if(all&&any&&!duplicate.contains(name))result.add(name);
        }
        result.removeAll(duplicate);return result;
    }
    private static final class RomArgument{
        final int start,end;final boolean saf;
        RomArgument(int a,int b,boolean s){start=a;end=b;saf=s;}
    }
    /** Only a standalone, unambiguous EXTRA_ROM argument of a known RetroArch component. */
    private static RomArgument retroRomArgument(String command,Set<String> known){
        if(!known.contains(firstRule(command)))return null;
        final String prefix="%EXTRA_ROM%=";RomArgument found=null;boolean seen=false;
        for(int p=0;p<command.length();){
            while(p<command.length()&&Character.isWhitespace(command.charAt(p)))p++;
            if(p==command.length())break;
            int start=p;boolean quoted=false;
            while(p<command.length()){
                char ch=command.charAt(p);
                if(ch=='"'&&(p==start||command.charAt(p-1)!='\\'))quoted=!quoted;
                if(!quoted&&Character.isWhitespace(ch))break;
                p++;
            }
            if(quoted)return null;
            if(command.startsWith(prefix,start)){
                if(seen)return null;seen=true;
                int a=start+prefix.length(),b=p;
                if(b>a+1&&command.charAt(a)=='"'&&command.charAt(b-1)=='"'){a++;b--;}
                String value=command.substring(a,b);
                if(value.equals("%ROM%")||value.equals("%ROMSAF%"))found=new RomArgument(a,b,value.equals("%ROMSAF%"));
            }
        }
        return found;
    }
    private static int afterMarkup(String xml,int start,String end)throws IOException{
        int q=xml.indexOf(end,start);if(q<0)throw new IOException("Marca XML sin cerrar");return q+end.length();
    }
    private static int tagEnd(String xml,int start)throws IOException{
        char quote=0;
        for(int i=start;i<xml.length();i++){
            char ch=xml.charAt(i);
            if(quote!=0){if(ch==quote)quote=0;}
            else if(ch=='"'||ch=='\'')quote=ch;
            else if(ch=='>')return i;
        }
        throw new IOException("Etiqueta XML sin cerrar");
    }
    /** Source spans of actual system/command elements, ignoring tags inside comments/CDATA. */
    private static List<int[]> commandSpans(String xml)throws IOException{
        List<int[]> spans=new ArrayList<>();Deque<String> stack=new ArrayDeque<>();int body=-1;
        for(int p=0;(p=xml.indexOf('<',p))>=0;){
            if(xml.startsWith("<!--",p)){p=afterMarkup(xml,p+4,"-->");continue;}
            if(xml.startsWith("<![CDATA[",p)){p=afterMarkup(xml,p+9,"]]>");continue;}
            if(xml.startsWith("<?",p)){p=afterMarkup(xml,p+2,"?>");continue;}
            int end=tagEnd(xml,p+1),n=p+1;boolean close=xml.charAt(n)=='/';
            if(close)n++;
            int stop=n;while(stop<end&&!Character.isWhitespace(xml.charAt(stop))&&xml.charAt(stop)!='/')stop++;
            String name=xml.substring(n,stop);
            if(close){
                if(body>=0&&stack.size()==3&&name.equals("command")){spans.add(new int[]{body,p});body=-1;}
                if(stack.isEmpty()||!stack.pop().equals(name))throw new IOException("Estructura XML no reconocida");
            }else{
                boolean empty=xml.charAt(end-1)=='/';
                if(stack.size()==2&&"system".equals(stack.peek())&&"systemList".equals(stack.peekLast())&&name.equals("command")){
                    if(empty)spans.add(new int[]{end,end});else body=end+1;
                }
                if(!empty)stack.push(name);
            }
            p=end+1;
        }
        return spans;
    }
    /** Map decoded XML command characters to source ranges without serializing unrelated XML. */
    private static final class MappedCommand{
        final StringBuilder text=new StringBuilder();final int[] starts,ends;
        MappedCommand(int capacity){starts=new int[capacity];ends=new int[capacity];}
        void add(char c,int a,int b){int i=text.length();starts[i]=a;ends[i]=b;text.append(c);}
        void literal(String xml,int a,int b){
            for(int i=a;i<b;){int from=i;char c=xml.charAt(i++);if(c=='\r'){if(i<b&&xml.charAt(i)=='\n')i++;c='\n';}add(c,from,i);}
        }
    }
    private static MappedCommand mapCommand(String xml,int start,int end)throws IOException{
        MappedCommand mapped=new MappedCommand(end-start);
        for(int p=start;p<end;){
            if(xml.startsWith("<!--",p)){p=afterMarkup(xml,p+4,"-->");continue;}
            if(xml.startsWith("<![CDATA[",p)){int close=afterMarkup(xml,p+9,"]]>");mapped.literal(xml,p+9,close-3);p=close;continue;}
            if(xml.startsWith("<?",p)){p=afterMarkup(xml,p+2,"?>");continue;}
            if(xml.charAt(p)=='<'){p=tagEnd(xml,p+1)+1;continue;}
            if(xml.charAt(p)=='&'){
                int semi=xml.indexOf(';',p+1);if(semi<0||semi>=end)throw new IOException("Entidad XML no válida");
                String entity=xml.substring(p+1,semi);int cp;
                if(entity.equals("amp"))cp='&';else if(entity.equals("lt"))cp='<';else if(entity.equals("gt"))cp='>';
                else if(entity.equals("apos"))cp='\'';else if(entity.equals("quot"))cp='"';
                else if(entity.startsWith("#x"))cp=Integer.parseInt(entity.substring(2),16);
                else if(entity.startsWith("#"))cp=Integer.parseInt(entity.substring(1));
                else throw new IOException("Entidad XML no reconocida");
                for(char ch:Character.toChars(cp))mapped.add(ch,p,semi+1);
                p=semi+1;continue;
            }
            int q=p+1;while(q<end&&xml.charAt(q)!='<'&&xml.charAt(q)!='&')q++;
            mapped.literal(xml,p,q);p=q;
        }
        return mapped;
    }
    public Config profile(boolean saf)throws Exception{
        Report input=validate();if(!input.ok())throw new IOException(input.detail());
        Set<String> known=retroArchRules(parse(rules).getDocumentElement());
        List<Element> commands=new ArrayList<>();
        // Keep source positions even for empty system blocks.
        for(Element sys:children(parse(systems).getDocumentElement(),"system"))commands.addAll(children(sys,"command"));
        List<int[]> spans=commandSpans(systems);if(spans.size()!=commands.size())throw new IOException("No se pudieron localizar los comandos sin alterar el XML");
        StringBuilder out=new StringBuilder(systems.length());int cursor=0;
        for(int i=0;i<commands.size();i++){
            Element cmd=commands.get(i);if(value((Element)cmd.getParentNode(),"name").isEmpty())continue;
            String decoded=cmd.getTextContent();RomArgument arg=retroRomArgument(decoded,known);
            if(arg==null||arg.saf==saf)continue;
            int[] span=spans.get(i);MappedCommand raw=mapCommand(systems,span[0],span[1]);
            if(!decoded.contentEquals(raw.text))throw new IOException("No se pudo identificar el argumento ROM exacto");
            int start=raw.starts[arg.start],end=raw.ends[arg.end-1];
            // Do not remove any XML markup that happens to be embedded inside the token.
            if(start<cursor||systems.substring(start,end).contains("<"))throw new IOException("El argumento ROM está dividido por marcas XML; no se ha cambiado nada.");
            out.append(systems,cursor,start).append(saf?"%ROMSAF%":"%ROM%");cursor=end;
        }
        out.append(systems,cursor,systems.length());Config result=new Config(rules,out.toString());
        Report verified=result.validate();if(!verified.ok())throw new IOException(verified.detail());
        if(saf?verified.retroNormal!=0||verified.retroSaf!=input.retroSaf+input.retroNormal:verified.retroSaf!=0||verified.retroNormal!=input.retroNormal+input.retroSaf)throw new IOException("La conversión RetroArch no coincide con los comandos identificados");
        return result;
    }
    public List<String> commandsFor(String system)throws Exception{
        Element sys=find(parse(systems).getDocumentElement(),"system",system,false);if(sys==null)throw new IOException("Sistema no encontrado");
        List<String> rows=new ArrayList<>();for(Element c:children(sys,"command"))rows.add(c.getAttribute("label")+"\n"+c.getTextContent());return rows;
    }
    private static Element uniqueSystem(Document doc,String name){
        Element match=null;
        if(name.isEmpty())return null;
        for(Element e:children(doc.getDocumentElement(),"system"))if(name.equals(value(e,"name"))){
            if(match!=null)return null;
            match=e;
        }
        return match;
    }
    private static boolean plainCommand(Element c){
        if(c.getAttribute("label").contains("\n"))return false;
        for(Node n=c.getFirstChild();n!=null;n=n.getNextSibling())if(n.getNodeType()!=Node.TEXT_NODE)return false;
        return true;
    }
    /** Offset is the insertion point in the original command, including any leading spaces. */
    static final class MissingPercent {
        final int start,offset;
        final String message;
        MissingPercent(Matcher match,String command){
            start=match.start();
            offset=match.end();
            String where=offset==command.length()?"al final del comando":
                command.charAt(offset)==' '?"antes del espacio":"antes del separador";
            message="Falta el signo % después de «"+match.group(1)+"», "+where+".";
        }
    }
    static MissingPercent missingPercent(String command){
        Matcher match=BROKEN.matcher(command);
        return match.find()?new MissingPercent(match,command):null;
    }

    static final class Suggestion {
        final String explanation,command;
        Suggestion(String explanation,String command){this.explanation=explanation;this.command=command;}
    }

    /** Preview only. A matching rule permits a delimiter repair, not a change of arguments. */
    Suggestion suggestCommand(String system,int index,Config official)throws Exception{
        Element local=uniqueSystem(parse(systems),system);
        if(local==null)return null;
        List<Element> rows=children(local,"command");
        if(index<0||index>=rows.size()||!plainCommand(rows.get(index)))return null;
        Element current=rows.get(index);
        String label=current.getAttribute("label"),raw=current.getTextContent();
        if(!raw.trim().isEmpty()&&!BROKEN.matcher(raw).find())return null;
        Element source=uniqueSystem(parse(official.systems),system);
        String example=null;
        if(source!=null&&!label.trim().isEmpty()){
            List<Element> matches=new ArrayList<>();
            for(Element c:children(source,"command"))if(label.equals(c.getAttribute("label")))matches.add(c);
            if(matches.size()==1&&plainCommand(matches.get(0))){
                String text=matches.get(0).getTextContent();
                if(!firstRule(text).isEmpty()&&!BROKEN.matcher(text).find()&&text.length()<=4000)example=text;
            }
        }
        if(raw.trim().isEmpty()){
            if(example==null)return null;
            // Do not infer the destination from the order of the commands or a repeated label.
            for(Element c:rows)if(c!=current&&(label.equals(c.getAttribute("label"))||
                example.trim().equals(c.getTextContent().trim())))return null;
            RomArgument arg=retroRomArgument(example,retroArchRules(parse(rules).getDocumentElement()));
            if(arg!=null){
                Report profile=validate();
                if(profile.retroSaf>0&&profile.retroNormal==0)
                    example=example.substring(0,arg.start)+"%ROMSAF%"+example.substring(arg.end);
            }
            return new Suggestion("Comando del catálogo de ES-DE para este sistema y esta etiqueta.",example);
        }

        // Match a whole, known variable. Preserve the rest of the user's text byte for byte.
        Matcher gap=BROKEN.matcher(raw);
        Map<String,List<String>> known=emulatorEntries();
        StringBuilder next=new StringBuilder();
        List<String> tokens=new ArrayList<>();
        int cursor=0;
        while(gap.find()){
            String token=gap.group();
            String id=gap.group(1);
            if(!known.containsKey(id)&&(example==null||!id.equals(firstRule(example))))return null;
            int end=gap.end();
            next.append(raw,cursor,end).append('%');
            cursor=end;
            tokens.add(token+"%");
        }
        String fixed=next.append(raw,cursor,raw.length()).toString();
        if(tokens.isEmpty()||fixed.length()>4000||BROKEN.matcher(fixed).find())return null;
        String reason=fixed.equals(example)?"Coincide con el comando oficial de ES-DE.":
            "Solo se corrige la sintaxis. Se conservan tus parámetros.";
        if(tokens.size()>1)reason+="\nSe cierran estas variables con % · "+String.join(", ",tokens);
        return new Suggestion(reason,fixed);
    }

    public Config replaceCommand(String system,int index,String label,String command,boolean remove)throws Exception{
        Document d=parse(systems);Element sys=uniqueSystem(d,system);
        if(sys==null)throw new IOException("Sistema ausente o duplicado. Revisa es_systems.xml.");
        List<Element> cs=children(sys,"command");if(index<0||index>=cs.size())throw new IOException("Comando no encontrado");Element c=cs.get(index);
        if(remove){if(cs.size()<=1)throw new IOException("El sistema debe conservar al menos un comando");sys.removeChild(c);}
        else{String beforeLabel=c.getAttribute("label"),beforeCommand=c.getTextContent();
            if(beforeLabel.equals(label)&&beforeCommand.equals(command))return this;
            if(!beforeCommand.equals(command)&&(command.trim().isEmpty()||command.length()>4000))throw new IOException("Comando vacío o demasiado largo");
            if(!beforeLabel.equals(label))for(Element x:cs)if(x!=c&&!label.isEmpty()&&label.equals(x.getAttribute("label")))throw new IOException("Etiqueta duplicada");
            if(!beforeLabel.equals(label)){
                if(label.isEmpty())c.removeAttribute("label");else c.setAttribute("label",label);
            }
            if(!beforeCommand.equals(command)){
                if(!plainCommand(c))throw new IOException("Edita este comando en el XML para conservar su contenido especial.");
                MissingPercent issue=missingPercent(command);
                if(issue!=null)throw new IOException(issue.message);
                c.setTextContent(command);
            }
        }
        Config out=new Config(rules,serialize(d));
        Report after=out.validate();
        if(!after.ok()){
            // Only a strict reduction of the existing errors is a partial repair.
            // Equal messages may refer to different commands in the same system.
            Report before=validate();
            if(after.errors.size()>=before.errors.size())throw new IOException(after.detail());
            Map<String,Integer> remaining=new HashMap<>();
            for(String error:before.errors)remaining.merge(error,1,Integer::sum);
            for(String error:after.errors)if(remaining.merge(error,-1,Integer::sum)<0)throw new IOException(after.detail());
        }
        return out;
    }
    public Config replaceEntries(String id,List<String> entries)throws Exception{
        Document d=parse(rules);Element em=find(d.getDocumentElement(),"emulator",id,true);if(em==null)throw new IOException("Regla no encontrada");
        List<String> oldEntries=emulatorEntries().get(id);List<String> clean=new ArrayList<>();for(String x:entries)if(!x.trim().isEmpty())clean.add(x.trim());
        if(!clean.isEmpty()&&clean.equals(oldEntries))return this;
        Set<String> seen=new LinkedHashSet<>(),normalized=new HashSet<>();for(String x:entries){String v=x.trim();if(v.isEmpty())continue;if(!validComponent(v))throw new IOException("Componente no válido: "+v);if(!normalized.add(normalizeComponent(v)))throw new IOException("Componente repetido: "+v);seen.add(v);}
        if(seen.isEmpty())throw new IOException("Conserva al menos un componente");
        Element first=null;for(Element rule:children(em,"rule"))if("androidpackage".equals(rule.getAttribute("type"))){if(first==null)first=rule;else em.removeChild(rule);}
        if(first==null){first=d.createElement("rule");first.setAttribute("type","androidpackage");em.appendChild(first);}
        for(Element e:children(first,"entry"))first.removeChild(e);
        for(String v:seen){Element e=d.createElement("entry");e.setTextContent(v);first.appendChild(e);}
        Config out=new Config(serialize(d),systems);if(!out.validate().ok())throw new IOException(out.validate().detail());return out;
    }
    static boolean emptySystem(Element e){
        if(e.hasAttributes())return false;
        for(Node n=e.getFirstChild();n!=null;n=n.getNextSibling())if(n.getNodeType()!=Node.TEXT_NODE||!n.getTextContent().trim().isEmpty())return false;
        return true;
    }
    public int emptySystems()throws Exception{
        int count=0;for(Element e:children(parse(systems).getDocumentElement(),"system"))if(emptySystem(e))count++;return count;
    }
    public Config cleanEmptySystems()throws Exception{
        Document d=parse(systems);Element root=d.getDocumentElement();int n=0;
        for(Element e:children(root,"system"))if(emptySystem(e)){root.removeChild(e);n++;}
        if(n==0)return this;
        Config c=new Config(rules,serialize(d));Report a=validate(),b=c.validate();if(a.systems!=b.systems||a.commands!=b.commands||a.emulators!=b.emulators)throw new IOException("Limpieza no segura");return c;
    }
    public String[] systemTemplate(String name)throws Exception{
        Element s=find(parse(systems).getDocumentElement(),"system",name,false);if(s==null)throw new IOException("Sistema no encontrado");
        List<Element> cmd=children(s,"command");return new String[]{value(s,"fullname"),value(s,"extension"),value(s,"platform"),value(s,"theme"),cmd.isEmpty()?"":cmd.get(0).getAttribute("label"),cmd.isEmpty()?"PLACEHOLDER %ROM%":cmd.get(0).getTextContent()};
    }
    private static void checkSystemId(String name)throws IOException{
        if(!name.matches("[\\p{L}\\p{N}][\\p{L}\\p{N}_+ .-]{0,79}")||name.contains("..")||!name.equals(name.trim()))throw new IOException("Identificador: letras, números, espacios, guiones y signos +. No uses rutas.");
    }
    private static void checkFullName(String full)throws IOException{if(full.trim().isEmpty()||full.length()>160)throw new IOException("Nombre completo obligatorio (máximo 160 caracteres).");}
    private static String checkedPath(String name,String path)throws IOException{
        if(path.isEmpty())return "%ROMPATH%/"+name;
        if(!path.startsWith("%ROMPATH%/")&&!path.startsWith("/"))throw new IOException("Usa una ruta absoluta o una ruta bajo %ROMPATH%/.");
        if(path.indexOf('\\')>=0||path.chars().anyMatch(x->x<32)||Arrays.asList(path.split("/")).contains(".."))throw new IOException("Ruta ROM no válida: no se permiten directorios superiores ni caracteres de control.");
        return path;
    }
    private static String checkedExtensions(String extensions,String before)throws IOException{
        Set<String> existing=new HashSet<>(Arrays.asList(before.trim().split("\\s+")));
        Set<String> ext=new LinkedHashSet<>();for(String x:extensions.trim().split("\\s+")){
            if(x.isEmpty())continue;
            // ES-DE uses "." for folder games and compound suffixes such as .xiso.iso.
            if(!x.equals(".")&&!x.matches("(?:\\.[A-Za-z0-9_+-]{1,14})+")&&!existing.contains(x))throw new IOException("Extensión inválida: "+x);
            ext.add(x);
        }
        if(ext.isEmpty())throw new IOException("Indica al menos una extensión.");
        return String.join(" ",ext);
    }
    public Config createSystem(String name,String full,String path,String extensions,String platform,String theme,String label,String command)throws Exception{
        checkSystemId(name);checkFullName(full);path=checkedPath(name,path);extensions=checkedExtensions(extensions,"");
        if(platform.trim().isEmpty())platform=name;if(theme.trim().isEmpty())theme=name;
        if(command.trim().isEmpty()||command.length()>4000)throw new IOException("Introduce un comando o PLACEHOLDER %ROM% para configurar después.");
        Matcher refs=REF.matcher(command);Map<String,List<String>> known=emulatorEntries();while(refs.find())if(!known.containsKey(refs.group(1)))throw new IOException("Regla aún no definida: "+refs.group(1));
        Document d=parse(systems);Element root=d.getDocumentElement();if(find(root,"system",name,false)!=null)throw new IOException("Ese sistema ya existe.");
        Element e=d.createElement("system");root.appendChild(e);
        append(d,e,"name",name);append(d,e,"fullname",full);append(d,e,"path",path);append(d,e,"extension",extensions);
        Element c=append(d,e,"command",command);if(!label.trim().isEmpty())c.setAttribute("label",label.trim());append(d,e,"platform",platform);append(d,e,"theme",theme);
        Config out=new Config(rules,serialize(d));if(!out.validate().ok())throw new IOException(out.validate().detail());return out;
    }
    private static Element append(Document d,Element parent,String tag,String value){Element e=d.createElement(tag);e.setTextContent(value);parent.appendChild(e);return e;}
    static void set(Document d,Element parent,String tag,String value){for(Element e:children(parent,tag)){e.setTextContent(value);return;}append(d,parent,tag,value);}
    public String[] systemMetadata(String name)throws Exception{
        Element s=find(parse(systems).getDocumentElement(),"system",name,false);if(s==null)throw new IOException("Sistema desconocido");
        return new String[]{value(s,"name"),value(s,"fullname"),value(s,"path"),value(s,"extension"),value(s,"platform"),value(s,"theme")};
    }
    public Config editSystem(String old,String name,String full,String path,String ex,String platform,String theme)throws Exception{
        Document d=parse(systems);Element root=d.getDocumentElement(),e=find(root,"system",old,false);
        if(e==null)throw new IOException("Sistema no encontrado");
        String[] before=systemMetadata(old);
        String[] fields={"name","fullname","path","extension","platform","theme"};
        String[] after={name,full,path,ex,platform,theme};
        // Imported/official catalogs can contain legacy identifiers, absolute paths and extensions.
        // Validate only modified fields; do not normalize, insert or overwrite untouched metadata.
        if(!name.equals(before[0])){checkSystemId(name);if(find(root,"system",name,false)!=null)throw new IOException("Identificador duplicado.");}
        if(!full.equals(before[1]))checkFullName(full);
        if(!path.equals(before[2]))after[2]=checkedPath(name,path);
        if(!ex.equals(before[3]))after[3]=checkedExtensions(ex,before[3]);
        boolean changed=false;for(int i=0;i<fields.length;i++)if(!after[i].equals(before[i])){set(d,e,fields[i],after[i]);changed=true;}
        if(!changed)return this;
        Config c=new Config(rules,serialize(d));if(!c.validate().ok())throw new IOException(c.validate().detail());return c;
    }
    public Config duplicateSystem(String old,String name,String full)throws Exception{
        checkSystemId(name);checkFullName(full);
        Document d=parse(systems);Element root=d.getDocumentElement(),src=find(root,"system",old,false);
        if(src==null||find(root,"system",name,false)!=null)throw new IOException("Sistema de origen no encontrado o nombre duplicado.");
        Element copy=(Element)src.cloneNode(true);set(d,copy,"name",name);set(d,copy,"fullname",full);set(d,copy,"path","%ROMPATH%/"+name);root.appendChild(copy);
        Config c=new Config(rules,serialize(d));if(!c.validate().ok())throw new IOException(c.validate().detail());return c;
    }
    public Config removeSystem(String name)throws Exception{
        Document d=parse(systems);Element root=d.getDocumentElement(),e=find(root,"system",name,false);if(e==null)throw new IOException("Sistema no encontrado");
        root.removeChild(e);Config c=new Config(rules,serialize(d));if(!c.validate().ok())throw new IOException(c.validate().detail());return c;
    }
    public Config addManualCommand(String system,String label,String command)throws Exception{
        if(label.trim().isEmpty()||command.trim().isEmpty()||command.length()>4000)throw new IOException("Escribe etiqueta y comando.");
        Matcher refs=REF.matcher(command);Map<String,List<String>> known=emulatorEntries();while(refs.find())if(!known.containsKey(refs.group(1)))throw new IOException("Regla aún no definida: "+refs.group(1));
        Document d=parse(systems);Element sys=find(d.getDocumentElement(),"system",system,false);if(sys==null)throw new IOException("Sistema no encontrado");
        List<Element> cs=children(sys,"command");for(Element e:cs)if(e.getAttribute("label").equals(label))throw new IOException("Etiqueta duplicada.");
        Element e=d.createElement("command");e.setAttribute("label",label);e.setTextContent(command);
        if(cs.size()==1&&cs.get(0).getTextContent().trim().startsWith("PLACEHOLDER "))sys.replaceChild(e,cs.get(0));else if(cs.isEmpty())sys.appendChild(e);else sys.insertBefore(e,cs.get(cs.size()-1).getNextSibling());
        Config c=new Config(rules,serialize(d));if(!c.validate().ok())throw new IOException(c.validate().detail());return c;
    }
    public Config createRule(String id,List<String> entries)throws Exception{
        if(!id.matches("[A-Za-z0-9_!+.-]{1,80}"))throw new IOException("Nombre de regla inválido");
        Document d=parse(rules);Element root=d.getDocumentElement();if(find(root,"emulator",id,true)!=null)throw new IOException("La regla ya existe");
        Element e=d.createElement("emulator");e.setAttribute("name",id);root.appendChild(e);
        return new Config(serialize(d),systems).replaceEntries(id,entries);
    }
    public Config removeRule(String id)throws Exception{
        if(!commandRows(id).isEmpty())throw new IOException("No se puede eliminar: hay comandos que usan la regla.");
        Document d=parse(rules);Element root=d.getDocumentElement(),e=find(root,"emulator",id,true);if(e==null)throw new IOException("Regla no encontrada");
        root.removeChild(e);return new Config(serialize(d),systems);
    }
    /** Result of importing complete systems from a foreign ES-DE pair. */
    public static final class SystemImport {
        public final Config config;
        public final int systems, rules;
        public final List<String> renamed;
        SystemImport(Config c,int s,int r,List<String> n){config=c;systems=s;rules=r;renamed=n;}
        public String summary(){
            String out="Sistemas añadidos: "+systems+"\nReglas de emulador incorporadas: "+rules;
            if(!renamed.isEmpty())out+="\nIdentificadores adaptados para evitar conflictos:\n"+String.join("\n",renamed);
            return out;
        }
    }
    private static String freeId(String base,Set<String> used)throws IOException{
        String root=base.replaceAll("[^A-Za-z0-9_!+.-]","-");
        if(root.isEmpty())root="IMPORTADO";
        if(root.length()>65)root=root.substring(0,65);
        String candidate=root+"_IMPORTADO";int n=2;
        while(used.contains(candidate)){
            String suffix="_"+n++;
            candidate=root.substring(0,Math.min(root.length(),80-suffix.length()))+suffix;
        }
        if(!candidate.matches("[A-Za-z0-9_!+.-]{1,80}"))throw new IOException("No se pudo generar un identificador seguro.");
        used.add(candidate);return candidate;
    }
    private static List<String> ruleEntries(Element emulator){
        List<String> out=new ArrayList<>();
        for(Element rule:children(emulator,"rule"))if("androidpackage".equals(rule.getAttribute("type")))
            for(Element entry:children(rule,"entry"))out.add(normalizeComponent(entry.getTextContent().trim()));
        return out;
    }
    /** Import selected systems and only the emulator rules their commands actually reference.
     * Conflicting rule IDs are renamed and every imported command reference is rewritten.
     * Existing systems/rules are never overwritten.
     */
    public SystemImport importSystemsFrom(Config foreign,Collection<String> selected)throws Exception{
        if(!validate().ok())throw new IOException("Repara primero el borrador actual.");
        if(!foreign.validate().ok())throw new IOException("Los XML de origen no son válidos: "+foreign.validate().detail());
        if(selected==null||selected.isEmpty())throw new IOException("Selecciona al menos un sistema.");
        Document localRules=parse(rules),localSystems=parse(systems);
        Document sourceRules=parse(foreign.rules),sourceSystems=parse(foreign.systems);
        Element lr=localRules.getDocumentElement(),ls=localSystems.getDocumentElement();
        Element fr=sourceRules.getDocumentElement(),fs=sourceSystems.getDocumentElement();
        Set<String> usedRuleIds=new HashSet<>(),usedSystemIds=new HashSet<>();
        for(Element e:children(lr,"emulator"))usedRuleIds.add(id(e));
        for(Element e:children(ls,"system"))usedSystemIds.add(value(e,"name"));
        Map<String,String> remap=new LinkedHashMap<>();
        Map<String,Element> sourceRuleMap=new LinkedHashMap<>();
        for(Element e:children(fr,"emulator"))sourceRuleMap.put(id(e),e);
        List<Element> chosen=new ArrayList<>();
        for(String key:selected){
            Element system=find(fs,"system",key,false);
            if(system==null)throw new IOException("No se encuentra el sistema de origen: "+key);
            chosen.add(system);
        }
        List<String> renamed=new ArrayList<>();int addedRules=0,addedSystems=0;
        Matcher matcher=REF.matcher("");
        Set<String> required=new LinkedHashSet<>();
        for(Element system:chosen)for(Element command:children(system,"command")){
            Matcher refs=REF.matcher(command.getTextContent());
            while(refs.find())required.add(refs.group(1));
        }
        for(String sourceId:required){
            Element original=sourceRuleMap.get(sourceId);
            if(original==null)throw new IOException("El XML de origen no contiene la regla "+sourceId+" requerida por los sistemas seleccionados.");
            Element existing=find(lr,"emulator",sourceId,true);
            String target=sourceId;
            if(existing!=null){
                if(existing.isEqualNode(original)){
                    remap.put(sourceId,sourceId);continue;
                }
                target=freeId(sourceId,usedRuleIds);
                renamed.add("Regla "+sourceId+" → "+target);
            }else usedRuleIds.add(sourceId);
            Element copy=(Element)localRules.importNode(original,true);
            copy.setAttribute("name",target);lr.appendChild(copy);remap.put(sourceId,target);addedRules++;
        }
        for(Element original:chosen){
            String old=value(original,"name"),target=old;
            if(usedSystemIds.contains(target)){
                target=freeId(old,usedSystemIds);renamed.add("Sistema "+old+" → "+target);
            }else usedSystemIds.add(target);
            Element copy=(Element)localSystems.importNode(original,true);
            set(localSystems,copy,"name",target);
            String path=value(copy,"path");
            if(path.equals("%ROMPATH%/"+old))set(localSystems,copy,"path","%ROMPATH%/"+target);
            for(Element command:children(copy,"command")){
                String text=command.getTextContent();
                Matcher refs=REF.matcher(text);StringBuffer rewritten=new StringBuffer();
                while(refs.find()){
                    String replacement=remap.get(refs.group(1));
                    if(replacement==null)throw new IOException("No se pudo resolver la regla "+refs.group(1)+".");
                    refs.appendReplacement(rewritten,Matcher.quoteReplacement("%EMULATOR_"+replacement+"%"));
                }
                refs.appendTail(rewritten);command.setTextContent(rewritten.toString());
            }
            ls.appendChild(copy);addedSystems++;
        }
        Config result=new Config(serialize(localRules),serialize(localSystems));
        Report report=result.validate();if(!report.ok())throw new IOException("La importación produciría XML no válido: "+report.detail());
        return new SystemImport(result,addedSystems,addedRules,renamed);
    }

    public static final class Merge {
        public Config config; public int rules,entries,systems,commands,conflicts,repaired,emptyBlocks;
        public String summary(){return "Añade: "+rules+" reglas, "+entries+" componentes, "+systems+" sistemas, "+commands+" comandos. Conflictos conservados sin reemplazar: "+conflicts+(repaired+emptyBlocks==0?"":"\nCampos rellenados: "+repaired+" · elementos retirados: "+emptyBlocks);}
    }
    // A numbered title may already have its own PC folder. Match the actual command
    // and label there, never just the core shared by several unrelated platforms.
    private static final Pattern NUMBERED=Pattern.compile("^(.+?)([0-9]+)$");
    static Set<String> separateLaunches(Element root) {
        Set<String> covered=new HashSet<>();
        for(Element s:children(root,"system")) {
            String name=value(s,"name").toLowerCase(Locale.ROOT).replaceAll("[ _-]","");
            Matcher m=NUMBERED.matcher(name);
            if(!m.matches() || !Arrays.asList(value(s,"platform").split("\\s*,\\s*")).contains("pc")) continue;
            String folder=value(s,"path");
            if(!folder.substring(folder.lastIndexOf('/')+1).toLowerCase(Locale.ROOT).replaceAll("[ _-]","").equals(name)) continue;
            for(Element c:children(s,"command")) {
                String label=c.getAttribute("label").toLowerCase(Locale.ROOT).replaceAll("[ _-]","");
                if(plainCommand(c) && label.contains(name) && !firstRule(c.getTextContent()).isEmpty())
                    covered.add(m.group(1)+"\n"+c.getAttribute("label")+"\n"+c.getTextContent().trim());
            }
        }
        return covered;
    }
    static boolean alreadySeparate(Set<String> covered,Element system,Element command) {
        if(covered.isEmpty() || !Arrays.asList(value(system,"platform").split("\\s*,\\s*")).contains("pc")) return false;
        String id=value(system,"name").toLowerCase(Locale.ROOT).replaceAll("[ _-]","");
        return covered.contains(id+"\n"+command.getAttribute("label")+"\n"+command.getTextContent().trim());
    }

    /** Complete a syntactically readable local catalogue from the pinned official pair.
     * Existing nonempty metadata, command labels, and component order always win.
     * Only literal empty blocks and unambiguous holes matching the official catalogue
     * are repaired. Unknown malformed content remains an error, never silently lost.
     */
    public Merge completeOfficial(Config official)throws Exception{
        if(!official.validate().ok())throw new IOException(official.validate().detail());
        Report localReport=validate();
        if(localReport.retroSaf>0&&localReport.retroNormal==0)official=official.profile(true);
        Document rd=parse(rules),sd=parse(systems),or=parse(official.rules),os=parse(official.systems);
        Element rr=rd.getDocumentElement(),sr=sd.getDocumentElement();
        if(!"ruleList".equals(rr.getTagName())||!"systemList".equals(sr.getTagName()))throw new IOException("Raíz XML no válida");
        int removed=0,filled=0;boolean rulesChanged=false,systemsChanged=false,sourceChanged=false;
        for(Element e:children(rr,"emulator"))if(emptySystem(e)){rr.removeChild(e);removed++;rulesChanged=true;}
        for(Element e:children(sr,"system"))if(emptySystem(e)){sr.removeChild(e);removed++;systemsChanged=true;}
        Set<String> covered=separateLaunches(sr);
        // Match a named system only; never guess where unnamed custom content belongs.
        for(Element original:children(os.getDocumentElement(),"system")){
            String name=value(original,"name");if(name.isEmpty())continue;
            Element local=find(sr,"system",name,false);if(local==null)continue;
            for(String tag:new String[]{"fullname","path","extension","platform","theme"}){
                List<Element> originals=children(original,tag),existing=children(local,tag);
                if(originals.size()!=1||originals.get(0).getTextContent().trim().isEmpty())continue;
                if(existing.isEmpty()){
                    local.appendChild(sd.importNode(originals.get(0),true));filled++;systemsChanged=true;
                }else if(existing.size()==1&&blankText(existing.get(0))){
                    existing.get(0).setTextContent(originals.get(0).getTextContent());filled++;systemsChanged=true;
                }
            }
            // Filter only the imported copy. Nothing is removed from the user's systems.
            for(Element c:children(original,"command")) if(alreadySeparate(covered,local,c)) {
                original.removeChild(c);sourceChanged=true;
            }
            List<Element> localCommands=children(local,"command"),officialCommands=children(original,"command");
            // Defer placeholders until all real commands have been considered.
            Map<Element,String> placeholders=new LinkedHashMap<>();
            for(Element lc:localCommands){
                if(!blankText(lc))continue;
                List<Element> matches=new ArrayList<>();
                for(Element oc:officialCommands)if(oc.getAttribute("label").equals(lc.getAttribute("label")))matches.add(oc);
                if(matches.size()==1&&!matches.get(0).getTextContent().trim().isEmpty()){
                    String command=matches.get(0).getTextContent();
                    if(command.trim().equals("PLACEHOLDER %ROM%")){
                        placeholders.put(lc,command);
                        continue;
                    }
                    lc.setTextContent(command);filled++;systemsChanged=true;
                }
            }
            boolean hasReal=false;
            int blanks=0;
            for(Element lc:localCommands){
                String text=lc.getTextContent().trim();
                if(text.isEmpty())blanks++;
                else if(!text.equals("PLACEHOLDER %ROM%"))hasReal=true;
            }
            for(Element lc:placeholders.keySet()){
                if(!hasReal){
                    lc.setTextContent(placeholders.get(lc));filled++;systemsChanged=true;
                }else if(blanks==1&&emptySystem(lc)){
                    // Never discard ambiguous gaps, attributes or non-text content.
                    local.removeChild(lc);removed++;systemsChanged=true;
                }
            }
            // A sole, unlabelled provisional command must not remain the default
            // when the official catalogue actually has launch commands for this system.
            if(localCommands.size()==1&&localCommands.get(0).getAttributes().getLength()==0
                &&localCommands.get(0).getTextContent().equals("PLACEHOLDER %ROM%")
                &&localCommands.get(0).getChildNodes().getLength()==1
                &&localCommands.get(0).getFirstChild().getNodeType()==Node.TEXT_NODE){
                boolean sourceReal=false;for(Element oc:officialCommands)if(!oc.getTextContent().trim().isEmpty()&&!oc.getTextContent().trim().equals("PLACEHOLDER %ROM%"))sourceReal=true;
                if(sourceReal){local.removeChild(localCommands.get(0));removed++;systemsChanged=true;hasReal=true;}
            }
            if(hasReal)for(Element oc:officialCommands)if(oc.getTextContent().trim().equals("PLACEHOLDER %ROM%")){original.removeChild(oc);sourceChanged=true;}
        }
        // Empty androidpackage entries never resolve. Fill only a named official rule:
        // remove purely blank, attribute-free entries so merge can add the real ones.
        for(Element original:children(or.getDocumentElement(),"emulator")){
            Element local=find(rr,"emulator",id(original),true);if(local==null)continue;
            boolean usable=false;for(Element rule:children(original,"rule"))if("androidpackage".equals(rule.getAttribute("type")))for(Element entry:children(rule,"entry"))if(validComponent(entry.getTextContent().trim()))usable=true;
            if(!usable)continue;
            for(Element rule:children(local,"rule"))if("androidpackage".equals(rule.getAttribute("type")))for(Element entry:children(rule,"entry"))if(emptySystem(entry)){rule.removeChild(entry);removed++;rulesChanged=true;}
        }
        Config repaired=new Config(rulesChanged?serialize(rd):rules,systemsChanged?serialize(sd):systems);
        Config source=sourceChanged?new Config(official.rules,serialize(os)):official;
        Merge result=repaired.mergeInternal(source,!localReport.ok());result.repaired=filled;
        if(!localReport.ok()){
            List<String> oldErrors=new ArrayList<>(localReport.errors);
            for(String error:result.config.validate().errors)if(!oldErrors.remove(error))throw new IOException("La comparación introduciría un error nuevo: "+error);
        }result.emptyBlocks=removed;return result;
    }
    private static int emptyCount(Element parent,String tag){
        int count=0;
        for(Element e:children(parent,tag))if(emptySystem(e))count++;
        return count;
    }
    private static int emptyPackages(Element emulator){
        int count=0;
        for(Element r:children(emulator,"rule"))if("androidpackage".equals(r.getAttribute("type")))
            count+=emptyCount(r,"entry");
        return count;
    }
    private static void removals(List<String> lines,String what,int count){
        if(count>0)lines.add("- "+what+" × "+count);
    }
    /** Semantic preview of the actual proposed changes, plus preserved local alternatives. */
    public String officialDiff(Config next,Config official)throws Exception{
        List<String> lines=new ArrayList<>();
        Element beforeRules=parse(rules).getDocumentElement(),afterRules=parse(next.rules).getDocumentElement();
        removals(lines,"Regla vacía",emptyCount(beforeRules,"emulator")-emptyCount(afterRules,"emulator"));
        for(Element e:children(afterRules,"emulator")){
            Element previous=find(beforeRules,"emulator",id(e),true);
            if(previous==null)lines.add("+ Regla "+id(e));
            else removals(lines,id(e)+" · componente vacío",emptyPackages(previous)-emptyPackages(e));
            Set<String> existing=new HashSet<>();
            if(previous!=null)for(Element r:children(previous,"rule"))for(Element entry:children(r,"entry"))existing.add(r.getAttribute("type")+"|"+entry.getTextContent());
            for(Element r:children(e,"rule"))for(Element entry:children(r,"entry"))if(!existing.contains(r.getAttribute("type")+"|"+entry.getTextContent()))lines.add("+ "+id(e)+" · "+entry.getTextContent());
        }
        Element before=parse(systems).getDocumentElement(),after=parse(next.systems).getDocumentElement(),original=parse(official.systems).getDocumentElement();
        removals(lines,"Sistema vacío",emptyCount(before,"system")-emptyCount(after,"system"));
        for(Element e:children(after,"system")){
            String name=value(e,"name");if(name.isEmpty())continue;
            Element previous=find(before,"system",name,false);
            if(previous==null)lines.add("+ Sistema "+name+" · "+value(e,"fullname"));
            else for(String tag:new String[]{"fullname","path","extension","platform","theme"})if(!value(previous,tag).equals(value(e,tag)))lines.add("~ "+name+" · "+tag+": "+value(e,tag));
            List<Element> old=previous==null?Collections.emptyList():children(previous,"command");
            List<Element> current=children(e,"command");
            // A filled gap keeps its slot. Count slots by label, even if other labels were added.
            int lostSlots=0;
            boolean hadGap=false,hadProvisional=false;
            for(Element c:old)if(c.getAttribute("label").isEmpty()){
                lostSlots++;
                if(emptySystem(c))hadGap=true;
                if(c.getTextContent().equals("PLACEHOLDER %ROM%"))hadProvisional=true;
            }
            for(Element c:current)if(c.getAttribute("label").isEmpty()){
                lostSlots--;
                if(c.getTextContent().equals("PLACEHOLDER %ROM%"))hadProvisional=false;
            }
            if(hadGap&&lostSlots>0)lines.add("- "+name+" · comando vacío sin etiqueta");
            if(hadProvisional)lines.add("- "+name+" · PLACEHOLDER %ROM%");
            for(Element command:current){
                boolean exact=false, label=false;for(Element c:old){if(c.getAttribute("label").equals(command.getAttribute("label"))){label=true;if(c.getTextContent().equals(command.getTextContent()))exact=true;}}
                if(!exact)lines.add((label?"~ ":"+ ")+name+" · "+command.getAttribute("label")+"\n    "+command.getTextContent());
            }
            Element officialSystem=find(original,"system",name,false);
            if(officialSystem!=null)for(Element c:old){
                for(Element oc:children(officialSystem,"command"))if(c.getAttribute("label").equals(oc.getAttribute("label"))&&!c.getTextContent().trim().isEmpty()&&!c.getTextContent().equals(oc.getTextContent())&&!c.getTextContent().equals("PLACEHOLDER %ROM%")){
                    lines.add("= "+name+" · "+c.getAttribute("label")+" (se conserva el comando propio)");break;
                }
            }
        }
        return lines.isEmpty()?"Sin diferencias de contenido.":String.join("\n",lines);
    }
    private static boolean blankText(Element e){
        for(Node n=e.getFirstChild();n!=null;n=n.getNextSibling())if(n.getNodeType()!=Node.TEXT_NODE||!n.getTextContent().trim().isEmpty())return false;
        return true;
    }
    public Merge merge(Config remote)throws Exception{return mergeInternal(remote,false);}
    private Merge mergeInternal(Config remote,boolean allowExistingErrors)throws Exception{
        if(!remote.validate().ok())throw new IOException(remote.validate().detail());
        Document rd=parse(rules), sd=parse(systems), rp=parse(remote.rules),sp=parse(remote.systems);
        Element rr=rd.getDocumentElement(), sr=sd.getDocumentElement();
        Merge m=new Merge();
        for(Element re:children(rp.getDocumentElement(),"emulator")){
            Element local=find(rr,"emulator",id(re),true);
            if(local==null){rr.appendChild(rd.importNode(re,true));m.rules++;continue;}
            for(Element rrule:children(re,"rule")){
                if(!"androidpackage".equals(rrule.getAttribute("type")))continue;
                Element lr=null;for(Element q:children(local,"rule"))if("androidpackage".equals(q.getAttribute("type"))){lr=q;break;}
                if(lr==null){lr=rd.createElement("rule");lr.setAttribute("type","androidpackage");local.appendChild(lr);}
                Set<String> seen=new HashSet<>();for(Element en:children(lr,"entry"))seen.add(normalizeComponent(en.getTextContent().trim()));
                for(Element en:children(rrule,"entry"))if(seen.add(normalizeComponent(en.getTextContent().trim()))){lr.appendChild(rd.importNode(en,true));m.entries++;}
            }
        }
        for(Element e:children(sp.getDocumentElement(),"system")){
            String n=value(e,"name");if(n.isEmpty())continue;
            Element l=find(sr,"system",n,false);
            if(l==null){sr.appendChild(sd.importNode(e,true));m.systems++;continue;}
            for(Element c:children(e,"command")){
                boolean same=false, conflict=false;
                for(Element lc:children(l,"command")){
                    if(lc.getTextContent().equals(c.getTextContent())&&lc.getAttribute("label").equals(c.getAttribute("label")))same=true;
                    else if(lc.getAttribute("label").equals(c.getAttribute("label")))conflict=true;
                }
                if(same)continue;if(conflict){m.conflicts++;continue;}
                List<Element> cs=children(l,"command");Node node=sd.importNode(c,true);
                if(cs.isEmpty())l.appendChild(node);else l.insertBefore(node,cs.get(cs.size()-1).getNextSibling());m.commands++;
            }
        }
        m.config=new Config(m.rules+m.entries==0?rules:serialize(rd),m.systems+m.commands==0?systems:serialize(sd));if(!allowExistingErrors&&!m.config.validate().ok())throw new IOException(m.config.validate().detail());return m;
    }
    static String decode(byte[] bytes)throws IOException{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString();}
    public static String read(InputStream in)throws IOException{
        if(in==null)throw new IOException("No se pudo abrir archivo");
        try(InputStream s=in; ByteArrayOutputStream b=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;while((n=s.read(buf))!=-1){if(b.size()+n>LIMIT)throw new IOException("Archivo demasiado grande");b.write(buf,0,n);}return decode(b.toByteArray());
        }
    }
}
