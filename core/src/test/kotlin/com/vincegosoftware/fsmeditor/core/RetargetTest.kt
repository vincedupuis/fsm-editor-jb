package com.vincegosoftware.fsmeditor.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** The submachine paths that follow a machine renamed after its name, as test/unit/retarget.test.ts of the VS Code edition checks them. */
class RetargetTest {
    private val w = File(System.getProperty("java.io.tmpdir"), "w").absoluteFile.toPath().normalize()
    private fun at(vararg parts: String) = parts.fold(w) { p, s -> p.resolve(s) }.toString()

    @Test
    fun pointsThePathsThatLeadToTheRenamedFileToItsNewName() {
        val order = TestFiles.example("Order.fsm")
        assertEquals(order.replace("\"submachine\": \"Payment.fsm\"", "\"submachine\": \"Checkout.fsm\""), Hrefs.retarget(order, at("Order.fsm"), at("Payment.fsm"), at("Checkout.fsm")))
    }

    @Test
    fun resolvesThePathsFromTheReferencingFilesFolder() {
        val text = """{"states": [{"submachine": "../lib/./Payment.fsm"}, {"submachine": "Payment.fsm"}]}"""
        assertEquals(
            """{"states": [{"submachine": "../lib/Pay.fsm"}, {"submachine": "Payment.fsm"}]}""",
            Hrefs.retarget(text, at("app", "Order.fsm"), at("lib", "Payment.fsm"), at("lib", "Pay.fsm")),
        )
    }

    @Test
    fun leavesAFileThatUsesAnotherMachineAsItIs() {
        val order = TestFiles.example("Order.fsm")
        assertEquals(order, Hrefs.retarget(order, at("Order.fsm"), at("Other.fsm"), at("Checkout.fsm")))
        assertEquals(order, Hrefs.retarget(order, at("elsewhere", "Order.fsm"), at("Payment.fsm"), at("Checkout.fsm")))
    }

    @Test
    fun readsEscapesInThePathAndChangesNoDocumentationThatQuotesOne() {
        val text = """{"documentation": "\"submachine\": \"Payment.fsm\"", "submachine": "Payment.fsm"}"""
        assertEquals(
            """{"documentation": "\"submachine\": \"Payment.fsm\"", "submachine": "Checkout.fsm"}""",
            Hrefs.retarget(text, at("Order.fsm"), at("Payment.fsm"), at("Checkout.fsm")),
        )
    }
}
