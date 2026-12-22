package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.ServiceList
import org.junit.Assert.assertEquals
import org.junit.Test

class ServiceListTest {
    private val pkg = "com.brumeh.pocketbolts"
    private val cls = "com.brumeh.pocketbolts.automation.SetupAutomation"
    private val ours = "$pkg/$cls"
    private val other = "com.example.buttons/com.example.buttons.KeyService"

    @Test fun otherServicesStayAndOursGoes() {
        val list = ServiceList.parse("$other:$ours")
        assertEquals(listOf(other), ServiceList.remove(list, pkg, cls))
        // A service turned on during the run is in the list read again, and stays.
        assertEquals(listOf(other, "b/b.C"), ServiceList.remove(ServiceList.parse("$other:$ours:b/b.C"), pkg, cls))
    }

    @Test fun emptyAndNullReadAsNoServices() {
        assertEquals(emptyList<String>(), ServiceList.parse(""))
        assertEquals(emptyList<String>(), ServiceList.parse("null\n"))
        assertEquals(listOf(ours), ServiceList.add(ServiceList.parse("null"), pkg, cls))
        assertEquals(emptyList<String>(), ServiceList.remove(ServiceList.parse(ours), pkg, cls))
    }

    @Test fun oursAlreadyThereIsNotAddedTwice() {
        assertEquals(listOf(other, ours), ServiceList.add(listOf(other, ours), pkg, cls))
        // The short form Android writes when the class is under the package.
        val short = "$pkg/.automation.SetupAutomation"
        assertEquals(listOf(short), ServiceList.add(listOf(short), pkg, cls))
        assertEquals(listOf(other), ServiceList.remove(listOf(short, other), pkg, cls))
        // The debug build's class is not under its package: only the full form names it.
        assertEquals(listOf("$pkg.debug/$cls"), ServiceList.add(emptyList(), "$pkg.debug", cls))
    }
}
