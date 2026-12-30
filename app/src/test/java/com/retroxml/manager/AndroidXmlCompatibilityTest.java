package com.retroxml.manager;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import javax.xml.parsers.*;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.xml.sax.InputSource;
import org.w3c.dom.*;
import java.io.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk=35)
public class AndroidXmlCompatibilityTest {
    @Test public void harmonyDomSerializesRealCatalogAndRoundTripsUnicode() throws Exception {
        String xml=Config.read(RuntimeEnvironment.getApplication().getAssets().open("catalog/es_find_rules.xml"));
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance("org.apache.harmony.xml.parsers.DocumentBuilderFactoryImpl",getClass().getClassLoader());
        f.setNamespaceAware(false);
        for(String feature:new String[]{"http://apache.org/xml/features/disallow-doctype-decl","http://xml.org/sax/features/external-general-entities","http://xml.org/sax/features/external-parameter-entities"})try{f.setFeature(feature,feature.contains("disallow-doctype"));}catch(ParserConfigurationException ignored){}
        f.setExpandEntityReferences(false);
        DocumentBuilder b=f.newDocumentBuilder();
        Document d=b.parse(new InputSource(new StringReader(xml)));
        assertEquals("ruleList",d.getDocumentElement().getTagName());
        Element e=d.createElement("emulator");e.setAttribute("name","prueba & ñ");e.appendChild(d.createComment("Prueba 😀"));d.getDocumentElement().appendChild(e);
        String out=Config.serialize(d);
        Document re=b.parse(new InputSource(new StringReader(out)));
        assertTrue(re.getDocumentElement().getTextContent()!=null);
        Element last=null;
        for(Node node=re.getDocumentElement().getLastChild();node!=null;node=node.getPreviousSibling())
            if(node instanceof Element){last=(Element)node;break;}
        assertNotNull(last);
        assertEquals("prueba & ñ",last.getAttribute("name"));
    }
}
