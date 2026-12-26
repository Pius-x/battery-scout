package com.batteryscout.app

import com.batteryscout.app.data.DischargeRun
import com.batteryscout.app.data.Endurance
import com.batteryscout.app.data.comparable
import org.junit.Assert.*
import org.junit.Test

class EnduranceTest {
    private fun runAt(top: Int, alternate: Double = 3.6) =
        DischargeRun(0, 7200, top, top-30, 3.6, 900.0, 27.0, alternate, 4.0)

    @Test fun requiresCoverageAndConsistentIntegration() {
        val stable = Endurance(listOf(runAt(90), runAt(60)))
        assertEquals(12.0, stable.equivalentWh!!, 0.001)
        assertEquals(3000.0, stable.equivalentMah!!, 0.001)
        assertNull(Endurance(listOf(runAt(90), runAt(90))).equivalentWh)
        assertNull(Endurance(listOf(runAt(90, 2.0), runAt(60, 5.2))).equivalentWh)
    }

    @Test fun comparisonUsesEachRunOnceAndRespectsChargeRange() {
        val old = Endurance(listOf(runAt(90)))
        val fresh = Endurance(listOf(runAt(60), runAt(60)))
        assertEquals(1, comparable(old, fresh, false).second.runs.size)
        assertTrue(comparable(old, fresh, true).second.runs.isEmpty())
    }
}
