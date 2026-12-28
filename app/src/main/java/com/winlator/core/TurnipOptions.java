package com.winlator.core;

import com.winlator.container.PictureMode;

import java.util.Arrays;
import java.util.LinkedHashSet;

/** Chooses the options of the Turnip driver, which are the values of TU_DEBUG. */
public abstract class TurnipOptions {
    /**
     * Adds the options that the chip needs to the ones of the user.
     *
     * The newer chips can draw a picture in parts within their own memory (gmem) or as a whole (sysmem). Without an
     * option, the driver chooses for every picture. Which of the two is reliable depends on the chip.
     */
    public static String get(String userOptions, int adrenoModelId, int pictureMode) {
        LinkedHashSet<String> options = new LinkedHashSet<>(Arrays.asList(userOptions.split("[, ]+")));
        options.remove("");

        boolean careful = pictureMode == PictureMode.CAREFUL;
        if (!options.contains("sysmem") && !options.contains("gmem")) {
            if (isInParts(adrenoModelId)) {
                options.add("gmem");
            }
            else if (adrenoModelId >= 700 || careful) options.add("sysmem");
        }

        // The Adreno 740 can use a picture before all of its six parts are written. Then black blocks of 16x16 pixels
        // flicker. They only go away for sure without compressed pictures (UBWC) and early depth tests (LRZ), and if
        // the chip empties its caches after every step. Its compression also depends on a register that must be the same
        // for all drivers of the device, and Turnip does not know what the others use.
        if (adrenoModelId == 740 || careful) options.addAll(Arrays.asList("noubwc", "nolrz", "flushall"));
        if (careful) options.addAll(Arrays.asList("noconcurrentresolves", "noconcurrentunresolves", "syncdraw"));
        return String.join(",", options);
    }

    private static boolean isInParts(int adrenoModelId) {
        return adrenoModelId == 710 || adrenoModelId == 720 || adrenoModelId == 732;
    }
}
