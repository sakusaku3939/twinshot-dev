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
        approve(store, compare(a, b, Tolerance()))

        val again = compare(a, b, Tolerance())
        assertEquals(emptyList(), applied(store, again))
        assertTrue(again.passed)

        val later = compare(a, Fixtures.target("039"), Tolerance())
        applied(store, later)
        assertFalse(later.passed)

        val fixed = compare(a, a, Tolerance())
        val stale = applied(store, fixed)
        assertTrue(fixed.passed && stale.isNotEmpty())
    }

    // Corpus 041: the icon recolored; 042: the same plus a new white dot on the card.
    @Test
    fun approvalDoesNotHideANewDifferenceElsewhere() {
        val store = File(Fixtures.tempDir(), "approvals")
        val a = Fixtures.base("041")
        approve(store, compare(a, Fixtures.target("041"), Tolerance()))

        val result = compare(a, Fixtures.target("042"), Tolerance())
        applied(store, result)
        assertEquals(1, result.openFindings.size)
        assertEquals(Check.PIXELS, result.openFindings[0].check)
    }

    @Test
    fun cropsAreNamedAsBefore() {
        // Approvals recorded by the Python implementation must keep resolving: same crop file names.
        val store = File(Fixtures.tempDir(), "approvals")
        approve(store, compare(Fixtures.base("037"), Fixtures.target("037"), Tolerance()))
        val names = File(store, "crops").list()!!.sorted()
        assertEquals(EXPECTED_CROPS, names)
    }

    private fun approve(store: File, result: Result) {
        Approvals(store, Tolerance()).apply { approve(result, "intended") { true } }.save()
    }

    /** Applies the stored approvals to [result]; returns the unused ones. */
    private fun applied(store: File, result: Result): List<Approval> = Approvals(store, Tolerance()).apply { apply(result) }.stale()

    companion object {
        val EXPECTED_CROPS = listOf("0314296e81611c80.png", "2abf3213ed9576d5.png")
    }
}
