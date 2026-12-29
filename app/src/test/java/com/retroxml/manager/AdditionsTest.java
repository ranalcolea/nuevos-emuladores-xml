package com.retroxml.manager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class AdditionsTest {
    @Test public void choicesPreserveCustomizations() throws Exception { SelectionChecks.run(); }

    @Test public void historyPinsBothFilesAndLaterPages() throws Exception {
        String id="886945e19ed1b5ae74f5a8f894e6ffe081dc898b";
        List<String> urls=new ArrayList<>();
        OfficialHistory h=new OfficialHistory(url->{
            urls.add(url);
            if(url.contains("commits?")) return "[{\"id\":\""+id+"\",\"parent_ids\":[],\"title\":\"Pixl8\",\"committed_date\":\"2026-10-28\"}]";
            return url.contains("es_find_rules")?"<ruleList/>":"<systemList/>";
        });
        assertEquals(id,h.page(1).get(0).id);
        assertTrue(h.read(id).validate().ok());
        h.page(2);
        assertTrue(urls.get(0).contains("path=resources%2Fsystems%2Fandroid"));
        assertTrue(urls.get(1).endsWith("es_find_rules.xml/raw?ref="+id));
        assertTrue(urls.get(2).endsWith("es_systems.xml/raw?ref="+id));
        assertTrue(urls.get(3).contains("ref_name="+id));
        assertTrue(urls.get(3).endsWith("page=2"));
    }
}
