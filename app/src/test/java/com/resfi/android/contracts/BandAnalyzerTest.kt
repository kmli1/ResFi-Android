package com.resfi.android

import com.resfi.android.colors.ColorClassifier
import com.resfi.android.colors.ColorMethod
import com.resfi.android.contracts.ResistorColor
import org.junit.Assert.assertTrue
import org.junit.Test

class BandAnalyzerTest {

    @Test
    fun `kirmizi ve yesil renkleri klasik yontemlerle dogru aday icerir`() {
        val hsvClassifier = ColorClassifier(ColorMethod.HSV_RULE_BASED)
        val labClassifier = ColorClassifier(ColorMethod.LAB_DISTANCE_BASED)

        // Saf Kırmızı (B=10, G=15, R=220)
        val hsvRed = hsvClassifier.classifyBgr(10.0, 15.0, 220.0)
        val labRed = labClassifier.classifyBgr(10.0, 15.0, 220.0)

        assertTrue("HSV kırmızı adayını bulmalı", hsvRed.candidates.contains(ResistorColor.RED))
        assertTrue("Lab kırmızı adayını bulmalı", labRed.candidates.contains(ResistorColor.RED))

        // Saf Yeşil (B=20, G=180, R=20)
        val hsvGreen = hsvClassifier.classifyBgr(20.0, 180.0, 20.0)
        val labGreen = labClassifier.classifyBgr(20.0, 180.0, 20.0)

        assertTrue("HSV yeşil adayını bulmalı", hsvGreen.candidates.contains(ResistorColor.GREEN))
        assertTrue("Lab yeşil adayını bulmalı", labGreen.candidates.contains(ResistorColor.GREEN))
    }
}