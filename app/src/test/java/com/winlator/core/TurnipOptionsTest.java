package com.winlator.core;

import com.winlator.container.PictureMode;

import org.junit.Test;
import static org.junit.Assert.*;

// Goal: every chip gets the options that it needs in addition to the ones of the user, because without them the
// picture can flicker. Method: ask for the options of real chips with the options that every container has.
public class TurnipOptionsTest {
    private static final String CONTAINER_OPTIONS = "noconform";

    private static String get(String userOptions, int modelId) {
        return TurnipOptions.get(userOptions, modelId, PictureMode.AUTOMATIC);
    }

    @Test public void newerChipsDrawThePictureAsAWhole() {
        for (int modelId : new int[]{730, 735, 750, 830}) assertEquals("noconform,sysmem", get(CONTAINER_OPTIONS, modelId));
    }

    @Test public void someChipsDrawThePictureInParts() {
        for (int modelId : new int[]{710, 720, 732}) assertEquals("noconform,gmem", get(CONTAINER_OPTIONS, modelId));
    }

    @Test public void olderAndUnknownChipsKeepTheOptionsOfTheUser() {
        assertEquals("noconform", get(CONTAINER_OPTIONS, 660));
        assertEquals("noconform", get(CONTAINER_OPTIONS, 0));
        assertEquals("", get("", 0));
    }

    @Test public void theChoiceOfTheUserCounts() {
        assertEquals("gmem", get("gmem", 750));
        assertEquals("gmem,noubwc,nolrz,flushall", get("gmem", 740));
        assertEquals("sysmem,nolrz", get("sysmem,nolrz", 720));
    }

    @Test public void theDefaultOptionsAreNotLost() {
        assertEquals("sysmem", get("", 750));
        assertEquals("deck_emu,sysmem", get("deck_emu", 750));
    }

    @Test public void theChipOfTheGalaxyTabS9FinishesEveryStep() {
        assertEquals("noconform,sysmem,noubwc,nolrz,flushall", get(CONTAINER_OPTIONS, 740));
    }

    @Test public void theCarefulWayGoesStepByStepOnEveryChip() {
        for (int modelId : new int[]{660, 720, 740}) {
            String options = ","+TurnipOptions.get(CONTAINER_OPTIONS, modelId, PictureMode.CAREFUL)+",";
            assertTrue(options.startsWith(",noconform,"+(modelId == 720 ? "gmem" : "sysmem")+","));
            for (String option : new String[]{"noubwc", "nolrz", "noconcurrentresolves", "noconcurrentunresolves", "flushall", "syncdraw"}) {
                assertTrue(option+" is missing for "+modelId, options.contains(","+option+","));
                assertEquals(options.indexOf(","+option+","), options.lastIndexOf(","+option+","));
            }
        }
    }
}
