package dev.twinshot

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApprovalsTest {
    // Corpus 037: a card recolored (#1A73E8 → #007AFF); 039: the same card recolored differently (#34A853).
    @Test
    fun approvalAppliesUntilEitherSideChanges() {
        val store = File(Fixtures.tempDir(), "approvals")
        val a = Fixtures.base("037")
        val b = Fixtures.target("037")
        Approvals.approve(store, listOf(compare(a, b, Tolerance())), "intended") { _, _ -> true }

        val again = compare(a, b, Tolerance())
        assertEquals(emptyList(), Approvals.apply(store, listOf(again), Tolerance()))
        assertTrue(again.passed)

        val later = compare(a, Fixtures.target("039"), Tolerance())
        Approvals.apply(store, listOf(later), Tolerance())
        assertFalse(later.passed)

        val fixed = compare(a, a, Tolerance())
        val stale = Approvals.apply(store, listOf(fixed), Tolerance())
        assertTrue(fixed.passed && stale.isNotEmpty())
    }

    // Corpus 041: the icon recolored; 042: the same plus a new white dot on the card.
    @Test
    fun approvalDoesNotHideANewDifferenceElsewhere() {
        val store = File(Fixtures.tempDir(), "approvals")
        val a = Fixtures.base("041")
        Approvals.approve(store, listOf(compare(a, Fixtures.target("041"), Tolerance())), "intended") { _, _ -> true }

        val result = compare(a, Fixtures.target("042"), Tolerance())
        Approvals.apply(store, listOf(result), Tolerance())
        assertEquals(1, result.openFindings.size)
        assertEquals("pixels", result.openFindings[0].check)
    }

    @Test
    fun cropsAreNamedAsBefore() {
        // Approvals recorded by the Python implementation must keep resolving: same crop file names.
        val store = File(Fixtures.tempDir(), "approvals")
        Approvals.approve(store, listOf(compare(Fixtures.base("037"), Fixtures.target("037"), Tolerance())), "intended") { _, _ -> true }
        val names = File(store, "crops").list()!!.sorted()
        assertEquals(EXPECTED_CROPS, names)
    }

    companion object {
        val EXPECTED_CROPS = listOf("0314296e81611c80.png", "2abf3213ed9576d5.png")
    }
}
