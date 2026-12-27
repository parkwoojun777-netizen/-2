package app.seethrough.mobile.layers

/** Korean names for the part tags See-through puts on its layers. */
object PartNames {
    private val names = mapOf(
        "front hair" to "앞머리",
        "back hair" to "뒷머리",
        "hair" to "머리카락",
        "hairf" to "앞머리",
        "hairb" to "뒷머리",
        "head" to "머리",
        "headwear" to "머리 장식",
        "face" to "얼굴",
        "eyes" to "눈",
        "eyer" to "오른눈",
        "eyel" to "왼눈",
        "irides" to "눈동자",
        "eyebrow" to "눈썹",
        "browr" to "오른쪽 눈썹",
        "browl" to "왼쪽 눈썹",
        "eyewhite" to "흰자위",
        "eyelash" to "속눈썹",
        "eyewear" to "안경",
        "ears" to "귀",
        "earr" to "오른쪽 귀",
        "earl" to "왼쪽 귀",
        "earwear" to "귀걸이",
        "nose" to "코",
        "mouth" to "입",
        "neck" to "목",
        "neckwear" to "목 장식",
        "topwear" to "상의",
        "handwear" to "팔·손",
        "bottomwear" to "하의",
        "legwear" to "다리",
        "footwear" to "신발",
        "tail" to "꼬리",
        "wings" to "날개",
        "objects" to "소품",
    )

    private val suffixes = mapOf(
        "l" to "왼쪽",
        "r" to "오른쪽",
        // Depth splits number their pieces from the nearest one.
        "0" to "앞",
        "1" to "뒤",
    )

    /** "handwear-1-r" becomes "팔·손 뒤 오른쪽". Tags it does not know come back unchanged. */
    fun korean(tag: String): String {
        val parts = tag.trim().split('-')
        val base = names[parts.first().lowercase().replace('_', ' ')] ?: return tag
        val rest = parts.drop(1).map { suffixes[it.lowercase()] ?: return tag }
        return (listOf(base) + rest).joinToString(" ")
    }

    enum class Region { HAIR, FACE, CLOTHES, EXTRA }

    /** Which area of the character a tag belongs to, used to colour-code the layer list. */
    fun region(tag: String): Region = when (tag.trim().substringBefore('-').lowercase()) {
        "front hair", "back hair", "hair", "hairf", "hairb" -> Region.HAIR
        "head", "face", "eyes", "eyer", "eyel", "irides", "eyebrow", "browr", "browl", "eyewhite",
        "eyelash", "ears", "earr", "earl", "nose", "mouth", "neck",
        -> Region.FACE
        "topwear", "handwear", "bottomwear", "legwear", "footwear" -> Region.CLOTHES
        else -> Region.EXTRA
    }
}
