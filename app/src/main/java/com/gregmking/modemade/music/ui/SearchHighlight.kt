// Adapted from Refrain (MIT), v1.9.3 711d7d3b56832b8f6f97a116242ef65b163a1960,
// feature/search/Highlight.kt; return inclusive UTF-16 offsets rather than assigning skin styles.
package com.gregmking.modemade.music.ui

import com.gregmking.modemade.music.library.model.TagNormalizer

internal fun searchMatchRanges(text:String,words:List<String>):List<IntRange> {
    if(text.isEmpty() || words.isEmpty())return emptyList()
    val folded=StringBuilder()
    val origin=ArrayList<Int>(text.length)
    var at=0
    while(at<text.length) {
        val n=Character.charCount(text.codePointAt(at))
        TagNormalizer.searchKey(text.substring(at,at+n)).forEach { folded.append(it);origin+=at }
        at+=n
    }
    val marks=BooleanArray(text.length)
    words.filter{it.isNotEmpty()}.forEach { word ->
        var from=0
        while(true){
            val i=folded.indexOf(word,from)
            if(i<0)break
            val first=origin[i]
            val last=origin[i+word.length-1]
            var end=last+Character.charCount(text.codePointAt(last))
            while(end<text.length && Character.getType(text[end])==Character.NON_SPACING_MARK.toInt())end++
            for(k in first until end)marks[k]=true
            from=i+1
        }
    }
    return buildList {
        var i=0
        while(i<marks.size) {
            val start=i
            val highlighted=marks[i]
            while(i<marks.size && marks[i]==highlighted)i++
            if(highlighted)add(start until i)
        }
    }
}
