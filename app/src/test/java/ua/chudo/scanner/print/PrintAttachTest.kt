package ua.chudo.scanner.print

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Печать этикеток: реестр подключается без Firestore, пока бэкенд — Supabase. */
class PrintAttachTest {
    @Test fun supabaseAttachesWithoutFirestore() {
        assertTrue(PrinterRegistry.canAttach(isSupabase = true, firestoreReady = false))
        assertTrue(PrinterRegistry.canAttach(isSupabase = true, firestoreReady = true))
    }

    @Test fun firestoreRollbackStillNeedsFirestore() {
        assertFalse(PrinterRegistry.canAttach(isSupabase = false, firestoreReady = false))
        assertTrue(PrinterRegistry.canAttach(isSupabase = false, firestoreReady = true))
    }

    @Test fun registryConstructsWithoutFirestore() {
        PrinterRegistry(null, "shop-1")
    }
}
