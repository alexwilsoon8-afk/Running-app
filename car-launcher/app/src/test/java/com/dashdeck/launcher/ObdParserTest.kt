package com.dashdeck.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdParserTest {

    @Test fun speedWithSpaces() = assertEquals(60, ObdParser.speed("41 0D 3C\r\r"))

    @Test fun speedWithoutSpaces() = assertEquals(60, ObdParser.speed("410D3C\r"))

    @Test fun speedWithHeaders() = assertEquals(50, ObdParser.speed("7E8 03 41 0D 32\r"))

    @Test fun rpmAfterProtocolSearch() = assertEquals(1726, ObdParser.rpm("SEARCHING...\r41 0C 1A F8\r"))

    @Test fun rpmNeedsTwoBytes() = assertNull(ObdParser.rpm("41 0C 1A\r"))

    @Test fun coolant() = assertEquals(83, ObdParser.temperature("41 05 7B", "05"))

    @Test fun coolantBelowZero() = assertEquals(-10, ObdParser.temperature("41051E", "05"))

    @Test fun throttle() = assertEquals(100, ObdParser.percent("41 11 FF", "11"))

    @Test fun noData() = assertNull(ObdParser.speed("NO DATA\r"))

    @Test fun errorReply() = assertNull(ObdParser.speed("?\r"))

    @Test fun wrongPidIgnored() = assertNull(ObdParser.speed("41 0C 1A F8"))

    @Test fun voltage() = assertEquals(12.6, ObdParser.voltage("12.6V")!!, 0.001)

    @Test fun voltageNoDecimal() = assertEquals(14.0, ObdParser.voltage("14V\r")!!, 0.001)

    @Test fun noVoltage() = assertNull(ObdParser.voltage("?"))

    @Test fun carNotAnswering() = assertTrue(ObdParser.noCar("SEARCHING...\rUNABLE TO CONNECT\r"))

    @Test fun carAnswering() = assertFalse(ObdParser.noCar("41 00 BE 3E B8 11\r"))
}
