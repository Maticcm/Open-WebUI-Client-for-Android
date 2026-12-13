package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BrowserSessionTransitionTest {
    private val owner = "a".repeat(64)
    private val session = "12345678-1234-1234-1234-123456789abc"
    private val user = "user-1"
    private val request = "abcdef01-2345-6789-abcd-ef0123456789"
    private val otherRequest = "abcdef01-2345-6789-abcd-ef0123456788"
    private val identity = BrowserSessionIdentity(owner, session, user)

    private fun record(
        ownerId: String = owner,
        sessionId: String = session,
        userId: String = user,
        journal: BrowserRefreshJournal? = null,
    ) = BrowserSessionRecord(
        ownerId, sessionId, userId, "Name", "old-access-secret", 100,
        "old-refresh-secret", 1000, journal,
    )

    private fun tokens(sessionId: String = session, refresh: String = "new-refresh-secret") =
        BrowserSessionTokens(sessionId, "new-access-secret", 200, refresh, 1200)

    @Test fun prepareIsDurableBeforeSendAndRetryKeepsExactRequest() {
        val initial = BrowserSessionSnapshot(7, record())
        val prepared = assertIs<BrowserRefreshTransition.Ready>(prepareBrowserRefresh(initial, 7, identity, request))
        assertTrue(prepared.writeRequired)
        assertEquals(8L, prepared.snapshot.revision)
        assertEquals(owner, prepared.snapshot.record.ownerId)
        assertEquals("old-refresh-secret", prepared.snapshot.record.preparedRefresh?.oldRefreshToken)
        assertEquals(request, prepared.snapshot.record.preparedRefresh?.requestId)
        assertNull(initial.record.preparedRefresh)

        val retry = assertIs<BrowserRefreshTransition.Ready>(prepareBrowserRefresh(prepared.snapshot, 8, identity, request))
        assertFalse(retry.writeRequired)
        assertSame(prepared.snapshot, retry.snapshot)
        assertEquals(BrowserRefreshTransition.Rejected.ALREADY_PREPARED,
            prepareBrowserRefresh(prepared.snapshot, 8, identity, otherRequest))
        assertEquals(BrowserRefreshTransition.Rejected.STALE_REVISION,
            prepareBrowserRefresh(prepared.snapshot, 7, identity, request))
        assertFalse(prepared.toString().contains("old-refresh-secret"))
        assertFalse(prepared.snapshot.toString().contains("old-refresh-secret"))
    }

    @Test fun rotationPreservesIdentityAndRejectsLateReplay() {
        val prepared = assertIs<BrowserRefreshTransition.Ready>(
            prepareBrowserRefresh(BrowserSessionSnapshot(0, record()), 0, identity, request)).snapshot
        val committed = assertIs<BrowserRefreshTransition.Ready>(
            commitBrowserRefresh(prepared, 1, identity, request, tokens(), user))
        assertTrue(committed.writeRequired)
        assertEquals(2L, committed.snapshot.revision)
        val result = committed.snapshot.record
        assertEquals(owner, result.ownerId)
        assertEquals(session, result.serverSessionId)
        assertEquals(user, result.userId)
        assertEquals("Name", result.displayName)
        assertEquals("new-access-secret", result.accessToken)
        assertEquals(200L, result.accessExpiresAt)
        assertEquals("new-refresh-secret", result.refreshToken)
        assertEquals(1200L, result.refreshExpiresAt)
        assertNull(result.preparedRefresh)
        assertEquals(BrowserRefreshTransition.Rejected.STALE_REVISION,
            commitBrowserRefresh(committed.snapshot, 1, identity, request, tokens(), user))
        assertEquals(BrowserRefreshTransition.Rejected.NOT_PREPARED,
            commitBrowserRefresh(committed.snapshot, 2, identity, request, tokens(), user))
    }

    @Test fun staleResultsCannotCrossOwnerUserOrServerSession() {
        val prepared = assertIs<BrowserRefreshTransition.Ready>(
            prepareBrowserRefresh(BrowserSessionSnapshot(3, record()), 3, identity, request)).snapshot
        val otherOwner = BrowserSessionIdentity("b".repeat(64), session, user)
        val otherSession = BrowserSessionIdentity(owner, "87654321-1234-1234-1234-123456789abc", user)
        val otherUser = BrowserSessionIdentity(owner, session, "user-2")
        for (different in listOf(otherOwner, otherSession, otherUser)) {
            assertEquals(BrowserRefreshTransition.Rejected.IDENTITY_CHANGED,
                commitBrowserRefresh(prepared, 4, different, request, tokens(), user))
        }
        assertEquals(BrowserRefreshTransition.Rejected.RESPONSE_MISMATCH,
            commitBrowserRefresh(prepared, 4, identity, request, tokens(sessionId = otherSession.serverSessionId), user))
        assertEquals(BrowserRefreshTransition.Rejected.RESPONSE_MISMATCH,
            commitBrowserRefresh(prepared, 4, identity, request, tokens(), "user-2"))
        assertEquals(BrowserRefreshTransition.Rejected.RESPONSE_MISMATCH,
            commitBrowserRefresh(prepared, 4, identity, request, tokens(refresh = "old-refresh-secret"), user))
        assertEquals(BrowserRefreshTransition.Rejected.ALREADY_PREPARED,
            commitBrowserRefresh(prepared, 4, identity, otherRequest, tokens(), user))
        assertEquals("old-refresh-secret", prepared.record.refreshToken)
    }

    @Test fun concurrentProposalsRequireStoreCompareAndSwap() {
        var stored = BrowserSessionSnapshot(10, record())
        val first = assertIs<BrowserRefreshTransition.Ready>(prepareBrowserRefresh(stored, 10, identity, request))
        val second = assertIs<BrowserRefreshTransition.Ready>(prepareBrowserRefresh(stored, 10, identity, otherRequest))
        fun compareAndSwap(expected: Long, update: BrowserSessionSnapshot): Boolean {
            if (stored.revision != expected || stored.record.ownerId != identity.ownerId ||
                stored.record.serverSessionId != identity.serverSessionId || stored.record.userId != identity.userId) return false
            stored = update
            return true
        }
        assertTrue(compareAndSwap(10, first.snapshot))
        assertFalse(compareAndSwap(10, second.snapshot))
        assertEquals(request, stored.record.preparedRefresh?.requestId)
        assertEquals(BrowserRefreshTransition.Rejected.ALREADY_PREPARED,
            prepareBrowserRefresh(stored, 11, identity, otherRequest))
        // A new sign-in may reuse a numeric revision but has a different owner.
        stored = BrowserSessionSnapshot(10, record(ownerId = "b".repeat(64)))
        assertFalse(compareAndSwap(10, second.snapshot))
    }

    @Test fun invalidInputAndExhaustedRevisionsAreRejected() {
        val original = BrowserSessionSnapshot(2, record())
        assertEquals(BrowserRefreshTransition.Rejected.INVALID_REQUEST_ID,
            prepareBrowserRefresh(original, 2, identity, "not-a-uuid"))
        assertEquals(BrowserRefreshTransition.Rejected.STALE_REVISION,
            prepareBrowserRefresh(original, -1, identity, request))
        assertEquals(BrowserRefreshTransition.Rejected.REVISION_EXHAUSTED,
            prepareBrowserRefresh(BrowserSessionSnapshot(Long.MAX_VALUE, record()), Long.MAX_VALUE, identity, request))
        assertEquals(BrowserRefreshTransition.Rejected.INVALID_RECORD,
            prepareBrowserRefresh(BrowserSessionSnapshot(2, record(journal = BrowserRefreshJournal("different", request))), 2, identity, request))
        val prepared = assertIs<BrowserRefreshTransition.Ready>(prepareBrowserRefresh(original, 2, identity, request)).snapshot
        assertEquals(BrowserRefreshTransition.Rejected.INVALID_RECORD,
            commitBrowserRefresh(prepared, 3, identity, request, BrowserSessionTokens(session, "", 200, "new", 1200), user))
    }
}
