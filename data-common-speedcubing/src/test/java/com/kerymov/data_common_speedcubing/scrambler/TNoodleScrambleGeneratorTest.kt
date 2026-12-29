package com.kerymov.data_common_speedcubing.scrambler

import com.kerymov.domain_common_speedcubing.models.Event
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TNoodleScrambleGeneratorTest {

    private val generator = TNoodleScrambleGenerator()

    @Test
    fun `generates valid non-empty scramble and SVG for all supported events 2x2 through 7x7`() = runTest {
        Event.entries.forEach { event ->
            val scramble = generator.generateScramble(event)

            assertTrue("Scramble for $event should not be blank", scramble.scramble.isNotBlank())
            assertNotNull("SVG for $event should not be null", scramble.imageSvg)
            assertTrue(
                "SVG for $event should contain <svg tag",
                scramble.imageSvg!!.contains("<svg")
            )
            assertTrue(
                "SVG for $event should contain closing </svg> tag",
                scramble.imageSvg!!.contains("</svg>")
            )
        }
    }

    @Test
    fun `renderScrambleSvg returns identical cached SVG for same event and scramble`() = runTest {
        val scrambleText = generator.generateScrambleText(Event.THREE_BY_THREE)
        assertTrue(scrambleText.isNotBlank())

        val firstSvg = generator.renderScrambleSvg(Event.THREE_BY_THREE, scrambleText)
        val secondSvg = generator.renderScrambleSvg(Event.THREE_BY_THREE, scrambleText)

        assertTrue(firstSvg.contains("<svg"))
        assertEquals(firstSvg, secondSvg)
    }
}
