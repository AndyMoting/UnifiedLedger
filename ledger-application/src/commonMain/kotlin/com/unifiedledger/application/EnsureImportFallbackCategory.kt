package com.unifiedledger.application

import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.LedgerId

/** The standard expense fallback category name. */
const val IMPORT_FALLBACK_EXPENSE_CATEGORY_NAME: String = "其他支出"

/** The standard income fallback category name. */
const val IMPORT_FALLBACK_INCOME_CATEGORY_NAME: String = "其他收入"

/** The WeChat red-packet fallback category name (created for either kind on demand). */
const val IMPORT_FALLBACK_RED_PACKET_CATEGORY_NAME: String = "微信红包"

/** The transfer-fee fallback expense category name (created on demand). */
const val IMPORT_FALLBACK_FEE_CATEGORY_NAME: String = "手续费"

/**
 * D-376 batch 2: the lazy fallback-category owner.
 *
 * The lookup is exactly the manual option projection's leaf rule: an active leaf of the requested
 * kind whose posting account is a same-ledger EXPENSE/INCOME account, under an active same-ledger
 * parent group. A hit returns the existing id and performs ZERO writes.
 *
 * A miss creates the smallest new structure that satisfies the rule: append a child to an active
 * same-name top-level group when one exists, otherwise create a same-name group with its first
 * child. A name conflict caused by an INACTIVE same-name group is retried under the
 * 「（导入）」 group name, so the fallback is still creatable without reviving the inactive group.
 *
 * Version conflicts and name conflicts are re-read and retried a bounded number of times: a
 * concurrent writer that created the target leaf is reused immediately (zero further writes), and
 * anything else is retried against the latest catalog version. Every other rejection returns null
 * without inventing a category.
 */
class EnsureImportFallbackCategory(
    private val catalogAuthorityReader: CatalogAuthorityReader,
    private val executeCatalogCommand: ExecuteCatalogCommand,
    private val maxConflictRetries: Int = 3,
) : ImportFallbackCategoryPort {
    override fun ensureFallbackCategory(
        ledgerId: LedgerId,
        kind: CategoryKind,
        name: String,
    ): CategoryId? {
        var authority = catalogAuthorityReader.load(ledgerId) ?: return null
        findValidLeaf(authority, ledgerId, kind, name)?.let { return it.id }
        var alternateGroupName = false
        var attempts = 0
        while (attempts < maxConflictRetries) {
            attempts += 1
            val categories = authority.catalog.categories
            val activeGroup =
                categories.firstOrNull { category ->
                    category.ledgerId == ledgerId &&
                        category.parentId == null &&
                        category.kind == kind &&
                        category.active &&
                        category.name == name
                }
            val sameNameGroupExists =
                categories.any { category ->
                    category.ledgerId == ledgerId &&
                        category.parentId == null &&
                        category.kind == kind &&
                        category.name == name
                }
            val result =
                when {
                    !alternateGroupName && activeGroup != null ->
                        executeCatalogCommand.appendCategoryChild(
                            ledgerId = ledgerId,
                            parentId = activeGroup.id,
                            name = name,
                            expectedCatalogVersion = authority.catalogVersion,
                        )

                    !alternateGroupName && !sameNameGroupExists ->
                        executeCatalogCommand.createCategoryGroup(
                            ledgerId = ledgerId,
                            kind = kind,
                            groupName = name,
                            firstChildName = name,
                            expectedCatalogVersion = authority.catalogVersion,
                        )

                    else ->
                        executeCatalogCommand.createCategoryGroup(
                            ledgerId = ledgerId,
                            kind = kind,
                            groupName = "$name（导入）",
                            firstChildName = name,
                            expectedCatalogVersion = authority.catalogVersion,
                        )
                }
            when (result) {
                is CatalogCommandResult.Accepted,
                is CatalogCommandResult.NoChange,
                -> {
                    val reloaded = catalogAuthorityReader.load(ledgerId) ?: return null
                    return findValidLeaf(reloaded, ledgerId, kind, name)?.id
                }

                is CatalogCommandResult.Conflict -> {
                    if (result.failureCode != CatalogFailureCode.CATALOG_VERSION_CONFLICT) return null
                    val reloaded = catalogAuthorityReader.load(ledgerId) ?: return null
                    findValidLeaf(reloaded, ledgerId, kind, name)?.let { return it.id }
                    authority = reloaded
                }

                is CatalogCommandResult.Rejected -> {
                    if (result.failureCode != CatalogFailureCode.CATALOG_NAME_CONFLICT) return null
                    val reloaded = catalogAuthorityReader.load(ledgerId) ?: return null
                    findValidLeaf(reloaded, ledgerId, kind, name)?.let { return it.id }
                    alternateGroupName = true
                    authority = reloaded
                }
            }
        }
        return null
    }

    override fun ensureStandardFallbacks(
        ledgerId: LedgerId,
        needExpenseOther: Boolean,
        needIncomeOther: Boolean,
        needRedPacketExpense: Boolean,
        needRedPacketIncome: Boolean,
    ): ImportFallbackCategories =
        ImportFallbackCategories(
            otherExpenseCategoryId =
                if (needExpenseOther) {
                    ensureFallbackCategory(ledgerId, CategoryKind.EXPENSE, IMPORT_FALLBACK_EXPENSE_CATEGORY_NAME)
                } else {
                    null
                },
            otherIncomeCategoryId =
                if (needIncomeOther) {
                    ensureFallbackCategory(ledgerId, CategoryKind.INCOME, IMPORT_FALLBACK_INCOME_CATEGORY_NAME)
                } else {
                    null
                },
            wechatRedPacketExpenseCategoryId =
                if (needRedPacketExpense) {
                    ensureFallbackCategory(ledgerId, CategoryKind.EXPENSE, IMPORT_FALLBACK_RED_PACKET_CATEGORY_NAME)
                } else {
                    null
                },
            wechatRedPacketIncomeCategoryId =
                if (needRedPacketIncome) {
                    ensureFallbackCategory(ledgerId, CategoryKind.INCOME, IMPORT_FALLBACK_RED_PACKET_CATEGORY_NAME)
                } else {
                    null
                },
        )

    private fun findValidLeaf(
        authority: CatalogAuthority,
        ledgerId: LedgerId,
        kind: CategoryKind,
        name: String,
    ): Category? {
        val accountsById: Map<AccountId, Account> = authority.catalog.accounts.associateBy { it.id }
        val categoriesById: Map<CategoryId, Category> = authority.catalog.categories.associateBy { it.id }
        return authority.catalog.categories.firstOrNull { category ->
            if (category.ledgerId != ledgerId || category.kind != kind || !category.active || category.name != name) {
                return@firstOrNull false
            }
            val parentId = category.parentId ?: return@firstOrNull false
            val postingAccountId = category.postingAccountId ?: return@firstOrNull false
            val parent = categoriesById[parentId] ?: return@firstOrNull false
            if (parent.ledgerId != ledgerId || parent.kind != kind || !parent.active) return@firstOrNull false
            val postingAccount = accountsById[postingAccountId] ?: return@firstOrNull false
            postingAccount.ledgerId == ledgerId && postingAccount.kind == kind.toAccountKind()
        }
    }
}

private fun CategoryKind.toAccountKind(): AccountKind =
    when (this) {
        CategoryKind.EXPENSE -> AccountKind.EXPENSE
        CategoryKind.INCOME -> AccountKind.INCOME
    }
