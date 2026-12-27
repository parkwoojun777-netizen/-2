package app.seethrough.mobile.layers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PartNamesTest {
    /** `VALID_BODY_PARTS_V2` and `V3` in the original's `common/live2d/scrap_model.py`, plus the parts it derives. */
    private val tags = listOf(
        "hair", "headwear", "face", "eyes", "eyewear", "ears", "earwear", "nose", "mouth", "neck", "neckwear",
        "topwear", "handwear", "bottomwear", "legwear", "footwear", "tail", "wings", "objects",
        "front hair", "back hair", "head", "irides", "eyebrow", "eyewhite", "eyelash",
        "hairf", "hairb", "eyer", "eyel", "browr", "browl", "handwear-r", "eyelash-l", "handwear-0", "topwear-1-r",
    )

    @Test
    fun everyPartHasAKoreanName() = tags.forEach { assertNotEquals(it, PartNames.korean(it)) }

    @Test
    fun sidesAndDepthsAreSpelledOut() {
        assertEquals("팔·손 오른쪽", PartNames.korean("handwear-r"))
        assertEquals("상의 뒤 왼쪽", PartNames.korean("topwear-1-l"))
        assertEquals("앞머리", PartNames.korean("Front_Hair"))
    }

    @Test
    fun otherNamesStayAsTheyAre() {
        for (name in listOf("Layer 1", "내 레이어", "face-lineart", "", "-")) assertEquals(name, PartNames.korean(name))
    }
}
