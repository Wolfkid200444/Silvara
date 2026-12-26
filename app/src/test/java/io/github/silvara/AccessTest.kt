package io.github.silvara

import org.junit.Assert.*
import org.junit.Test

class AccessTest {
    @Test fun serviceFailureDoesNotClaimPermissionOrFolderAccess() {
        for (status in listOf(Access.Missing, Access.Stopped, Access.Unavailable)) {
            assertFalse(status.running)
            assertFalse(status.granted)
            assertEquals("Not checked yet", status.folderInfo(true))
        }
    }

    @Test fun differentiatesPermissionAndFolderProblems() {
        assertTrue(Access.Permission.running)
        assertFalse(Access.Permission.granted)
        assertEquals("Approval needed", Access.Permission.permissionInfo)
        assertTrue(Access.Failed.running)
        assertTrue(Access.Failed.granted)
        assertEquals("Google Play edition not found", Access.Failed.folderInfo(false))
        assertEquals("Access check failed", Access.Failed.folderInfo(true))
    }

    @Test fun onlyReadyReportsFolderAccess() {
        assertEquals(listOf(Access.Ready), Access.entries.filter { it.folderInfo(true) == "Read and write access" })
    }
}
