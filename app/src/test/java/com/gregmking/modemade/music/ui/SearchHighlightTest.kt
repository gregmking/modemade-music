// Adapted from Refrain MIT HighlightTest, v1.9.3 711d7d3b56832b8f6f97a116242ef65b163a1960.
package com.gregmking.modemade.music.ui
import com.gregmking.modemade.music.library.model.TagNormalizer
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHighlightTest {
    private fun marked(text:String,query:String)=searchMatchRanges(text,TagNormalizer.searchWords(query)).map{text.substring(it)}
    @Test fun matchesInsideWordsAndCase(){
        assertEquals(listOf("light"),marked("Lanternlight","light"))
        assertEquals(listOf("Light"),marked("Porch Light Summer","LIGHT"))
    }
    @Test fun matchesOriginalAccentedText(){
        assertEquals(listOf("Ólaf"),marked("Ólafur Arnalds","olaf"))
        assertEquals(listOf("O\u0301laf"),marked("O\u0301lafur","olaf"))
        assertEquals(listOf("Ça"),marked("Ça plane","ca"))
    }
    @Test fun contextualGreekFinalSigmaMatchesWholeNormalizedSearch(){
        assertEquals(listOf("ΟΣ"),marked("ΟΣ", "ΟΣ"))
        assertEquals(listOf("ΟΣ"),marked("😀ΟΣ", "ΟΣ"))
        assertEquals(listOf("ΌΣ"),marked("ΌΣ", "ος"))
    }
    @Test fun preservesVowelSignsAndMergesMatches(){
        assertEquals(listOf("किताब"),marked("मेरी किताब","किताब"))
        assertEquals(listOf("Vale","Lantern"),marked("Vale · Lanternlight","lantern vale"))
        assertEquals(listOf("aaaa"),marked("aaaa","aa aaa"))
        assertEquals(listOf("Echo"),marked("😀Echo","echo"))
    }
}
