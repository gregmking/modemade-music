package com.gregmking.modemade.music.ui
import com.gregmking.modemade.music.ui.parity.recapNeedsExplicitTick
import org.junit.Assert.*
import org.junit.Test

class RecapFeedbackTest {
    @Test fun onlyNothingButtonsAlreadyOwnSelectionFeedback() {
        assertFalse(recapNeedsExplicitTick("nothing",true))
        assertTrue(recapNeedsExplicitTick("nothing",false))
        assertTrue(recapNeedsExplicitTick("material",true))
        assertTrue(recapNeedsExplicitTick("material",false))
    }
}
