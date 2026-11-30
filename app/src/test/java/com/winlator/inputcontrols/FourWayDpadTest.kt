package com.winlator.inputcontrols

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class FourWayDpadTest {
    // Directions in GamepadState.dpad order: up, right, down, left.
    private fun dpad(vararg on: Int) = BooleanArray(4) { it in on }

    private val up = 0
    private val right = 1
    private val down = 2
    private val left = 3

    @Test
    fun oneDirection_passesAsItIs() {
        assertArrayEquals(dpad(down), FourWayDpad.filter(dpad(down), dpad()))
        assertArrayEquals(dpad(), FourWayDpad.filter(dpad(), dpad(down)))
    }

    @Test
    fun pressingHardOnTheHeldDirection_dropsTheNeighbourItRocksOnto() {
        // Down held, then a hard press also reports left or right.
        assertArrayEquals(dpad(down), FourWayDpad.filter(dpad(down, left), dpad(down)))
        assertArrayEquals(dpad(down), FourWayDpad.filter(dpad(down, right), dpad(down)))
        assertArrayEquals(dpad(left), FourWayDpad.filter(dpad(left, up), dpad(left)))
    }

    @Test
    fun theNeighbourOnItsOwn_passesOnceTheHeldDirectionIsLetGo() {
        assertArrayEquals(dpad(left), FourWayDpad.filter(dpad(left), dpad(down)))
    }

    @Test
    fun aDiagonalAllAtOnce_goesToTheVerticalDirection() {
        assertArrayEquals(dpad(up), FourWayDpad.filter(dpad(up, right), dpad()))
        assertArrayEquals(dpad(down), FourWayDpad.filter(dpad(down, left), dpad()))
    }
}
