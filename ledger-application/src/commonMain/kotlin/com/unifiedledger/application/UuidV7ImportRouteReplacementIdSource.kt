package com.unifiedledger.application

import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionVersionId

/**
 * D-372 batch 4 product [ImportRouteReplacementIdSource] backed by RFC 9562 UUIDv7, mirroring
 * [UuidV7TransactionCorrectionIdSource].
 *
 * Every [next] call mints exactly FOUR UUIDv7 identifiers: the appended replacement
 * [TransactionVersionId], the fresh [PostingSetId] and the two posting ids of the approved one-way
 * shape's posting set (an ordinary entry completed into a self-owned asset transfer, or a
 * refund-fallback income relinked to a linked refund — both have exactly two legs). It never
 * mints a confirmation, command or request id: the request identity is a single UUIDv7 STRING
 * minted by the composition root's independent `importRouteReplacementRequestIdSource`, and the
 * claim-first store owns the command audit rows. Reusing the import-confirm mint
 * ([UuidV7ImportCommitIdSource]) would invent ids this command must never write.
 *
 * Lazy materialization is unchanged: [next] is invoked only inside the claim-winning callback of
 * the persistence `commitOnce` port, so exact replays and identity conflicts consume no ids. The
 * route-replacement path mints its ids after the claim and before the in-transaction plan, so a
 * plan rejection or a lost CAS may discard ids already minted (harmless — UUIDv7 ids need not be
 * gapless).
 */
class UuidV7ImportRouteReplacementIdSource(
    private val generator: UuidV7Generator,
) : ImportRouteReplacementIdSource {
    override fun next(): ImportRouteReplacementIds =
        ImportRouteReplacementIds(
            versionId = TransactionVersionId(generator.next()),
            postingSetId = PostingSetId(generator.next()),
            postingIds = List(POSTING_COUNT) { PostingId(generator.next()) },
        )

    private companion object {
        /** Both approved replacement shapes are balanced two-leg postings. */
        const val POSTING_COUNT = 2
    }
}
