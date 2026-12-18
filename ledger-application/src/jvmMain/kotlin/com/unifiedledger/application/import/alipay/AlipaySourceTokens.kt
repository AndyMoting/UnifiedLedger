package com.unifiedledger.application.import.alipay

/**
 * P4-05 + RL-04 (P4-05b) frozen token tables (spec sections 1.1, 2.2, 2.4, 3 and the
 * frozen RL-04 yuebao transfer routing design sections 2.2/2.3/3).
 *
 * Every token below is a frozen contract constant: byte-level header match at 0-based
 * line 23, the accepted/rejected category sets, the refund marker, the direction
 * mapping, the settled-status subset, the frozen evidence constants (+08:00 offset,
 * CNY currency) and the RL-04 yuebao transfer subtype tables. The parser never reads
 * a timezone or currency declaration from any region of the input file (the metadata
 * area at lines 0-22 is never read at all).
 *
 * RL-04 negative registrations (frozen in the design matrix, section 3; deliberately
 * NOT part of [YUEBAO_TRANSFER_SUBTYPES]): the parser routes a 投资理财 row to the
 * transfer flow only when its 商品说明 exactly matches a frozen subtype AND its status
 * is 交易成功. Under D-372 batch 3 a registered non-routed family stays pending review
 * (never a transfer, never a typed rejection):
 *   - 余额宝-单次转入  — not frozen (the only real sample is 交易关闭; awaiting a real
 *     success sample; if its 收/付款方式 proves bank-card it would be a missing-leg case).
 *   - 余额宝-转出到银行卡 — not frozen (missing-leg registration: the destination is an
 *     external card, not a self-owned asset account).
 *   - 余额宝-收益发放   — hard negative registration: income (RL-05), TransferFlow routing
 *     forbidden; must never enter the transfer route.
 * These three tokens must never be added to [YUEBAO_TRANSFER_SUBTYPES] unless a future
 * contract amendment explicitly freezes them.
 */
object AlipaySourceTokens {
    /** Frozen 12-column header (0-based line 23), byte-level exact match, fixed order.
     *  Canonical real tokens (spec §9.2, byte-verified across 9 real exports on 2026-08-18):
     *  index 0 交易时间=occurred_at, 1 交易分类=route, 2 交易对方, 3 对方账号, 4 商品说明,
     *  5 收/支=direction, 6 金额=amount, 7 收/付款方式, 8 交易状态=status, 9 交易订单号,
     *  10 商家订单号, 11 备注. Columns 2/3/4/7/9/10/11 are never persisted. */
    val HEADER_TOKENS: List<String> =
        listOf(
            "交易时间",
            "交易分类",
            "交易对方",
            "对方账号",
            "商品说明",
            "收/支",
            "金额",
            "收/付款方式",
            "交易状态",
            "交易订单号",
            "商家订单号",
            "备注",
        )

    const val HEADER_ROW_INDEX: Int = 23
    const val FIRST_DATA_ROW_INDEX: Int = 24

    /**
     * Header and every data row carry a trailing comma: 12 columns + trailing comma =
     * 13 comma-separated fields, the 13th field always empty.
     */
    const val FIELD_COUNT: Int = 13

    /**
     * D-372 batch 3 supersedes the P4-05 accepted/rejected category whitelists: ordinary
     * commercial categories are open (every category not handled by the special branches below
     * is an ordinary flow), and the two business families that need a user decision stay
     * pending review. A category token is therefore never a whole-row admission condition.
     */
    val PENDING_REVIEW_TX_TYPES: Set<String> = setOf("账户存取", "亲友代付")

    /** D-372 batch 3: the 账户存取 family token (kept distinct only for its review marker). */
    const val ACCOUNT_ACCESS_TX_TYPE: String = "账户存取"

    // Categories with an established ordinary route; all others can still use the settled
    // direction fallback. This set controls the review marker, not admission.
    val ORDINARY_CATEGORY_WITH_KNOWN_ROUTE: Set<String> = setOf("网上支付", "扫码支付", "其他", "转账红包")
    const val REVIEW_FLAG_UNRECOGNIZED_TYPE: String = "unrecognized-settled-type"

    /** P4-06 slice 1 (D-107 section 2.3): the 信用借还 family category token. */
    const val CREDIT_TX_TYPE: String = "信用借还"

    /** Refund rows (category or status token containing this marker) are rejected (judgment order 1). */
    const val REFUND_MARKER: String = "退款"

    /** Frozen direction mapping; any other token keeps its raw value and stays unresolved. */
    val DIRECTION_TOKEN_MAP: Map<String, String> = mapOf("收入" to "in", "支出" to "out")

    /** The frozen neutral direction token (P4-05 section 3.1; the refund and credit-family gates read it). */
    const val NEUTRAL_DIRECTION_TOKEN: String = "不计收支"

    /** Frozen settled-status value (D-372 batch 3: the status gate maps source tokens directly). */
    const val STATUS_SETTLED: String = "settled"

    // ---- D-372 batch 3 status/funding-state gate (支付宝状态后置门) ----
    //
    // The observed status tokens route by funding effect, not by category: a successful status
    // is settled, a closed row without a payment method and a failed repayment move no money
    // (no funds / skip), and a closed-but-funded or third-party-paid row keeps its facts but
    // stays pending review. A pending-review row ALWAYS persists the safe non-settlement token
    // below — never the raw column text — so the global route-repair settlement guard cannot
    // mistake it for proof of settlement.

    const val STATUS_PAID: String = "支付成功"

    /** The frozen source token that maps to [STATUS_SETTLED]; never the internal value itself. */
    const val STATUS_TRANSACTION_SUCCESS: String = "交易成功"
    const val STATUS_AWAITING_RECEIPT: String = "等待确认收货"
    const val STATUS_REPAYMENT_SUCCESS: String = "还款成功"
    const val STATUS_REPAYMENT_FAILED: String = "还款失败"
    const val STATUS_CLOSED: String = "交易关闭"
    const val STATUS_PROXY_PAID: String = "代付成功"

    /** Safe non-settlement status token persisted for every pending-review (H) row. */
    const val STATUS_PENDING_REVIEW: String = "pending_review"

    /** Safe non-settlement status token persisted for every no-funds (Z) row. */
    const val STATUS_NO_FUNDS: String = "no_funds"

    /**
     * D-372 batch 3: safe direction token for a row whose 收/支 value is not one of the frozen
     * in/out tokens. It replaces any raw value that could collide with the internal `in`/`out`
     * vocabulary, so a source column can never prove a ledger direction on its own.
     */
    const val DIRECTION_UNRESOLVED: String = "unresolved_direction"

    /** D-372 batch 3 funding-rule ids (persisted facts: which rule decided the funding state). */
    const val FUNDING_RULE_PENDING_REVIEW: String = "alipay-pending-review-v1"
    const val FUNDING_RULE_CLOSED_NO_FUNDS: String = "alipay-closed-no-funds-v1"
    const val FUNDING_RULE_REPAYMENT_FAILED: String = "alipay-repayment-failed-v1"
    const val FUNDING_RULE_ZERO_AMOUNT: String = "alipay-zero-amount-v1"

    /** D-372 batch 3 safe review markers (never raw column text, never identity). */
    const val REVIEW_FLAG_THIRD_PARTY_PAYMENT: String = "third-party-payment"
    const val REVIEW_FLAG_CLOSED_WITH_PAYMENT: String = "closed-with-payment"
    const val REVIEW_FLAG_ACCOUNT_ACCESS_UNVERIFIED: String = "account-access-unverified"
    const val REVIEW_FLAG_UNKNOWN_PAYMENT_METHOD: String = "unknown-payment-method"
    const val REVIEW_FLAG_MULTIPLE_FUNDING_LEGS: String = "multiple-funding-legs"
    const val REVIEW_FLAG_UNKNOWN_INVESTMENT_SUBTYPE: String = "unknown-investment-subtype"
    const val REVIEW_FLAG_INCOME_DISTRIBUTION: String = "income-distribution-not-transfer"

    /** A known credit leg whose 收/支 is missing or neutral: held credit composition. */
    const val REVIEW_FLAG_CREDIT_LEG_UNPROVEN: String = "credit-leg-direction-unproven"

    /** D-372 batch 3: an asset-only inbound refund source (refund route required). */
    const val REVIEW_FLAG_REFUND_INBOUND: String = "refund-inbound"

    /** Fixed funding-rule provenance of a parser-produced Alipay asset-refund income source. */
    const val FUNDING_RULE_REFUND_INCOME: String = "alipay-asset-refund-income-v1"

    /**
     * D-372 batch 3: a well-formed but non-whitelisted payment-leg token whose text names a
     * credit instrument can never be posted as an ordinary asset flow (that would fabricate a
     * funding leg), and no frozen credit shape exists for it. Such a leg is a typed rejection,
     * exactly like a known credit leg with an unknown sibling.
     */
    val SUSPECTED_CREDIT_LEG_MARKERS: List<String> = listOf("花呗", "信用卡", "信用")

    /**
     * RL-04 frozen route category (design section 2.3, evidence 9/9 real samples): every
     * 余额宝 行 carries 交易分类 = 投资理财. The yuebao transfer branch triggers on exactly
     * this category token; for every other category 商品说明 (field 4) is never read.
     */
    const val INVESTMENT_CATEGORY: String = "投资理财"

    /**
     * RL-04 frozen transfer subtype collection (design sections 2.2/3). Exact-match only,
     * and only for 交易分类=投资理财 rows; any other 商品说明 value (empty, unknown, or one of
     * the registered non-frozen families above) stays pending review (D-372 batch 3) and is
     * never routed as a transfer.
     */
    val YUEBAO_TRANSFER_SUBTYPES: Set<String> = setOf("余额宝-自动转入", "余额宝-转出到余额")

    /**
     * D-372 batch 3: the registered 收益发放 family. It is never a transfer; an unknown/收益发放
     * subtype stays pending review and is never routed through the transfer branch.
     */
    const val INCOME_DISTRIBUTION_SUBTYPE: String = "余额宝-收益发放"

    /**
     * RL-04 frozen subtype -> direction mapping (design section 2.2). 余额宝-自动转入 =
     * 余额 -> 余额宝 (wallet is the FROM leg; "out"); 余额宝-转出到余额 = 余额宝 -> 余额 (wallet
     * is the TO leg; "in"). The 收/支 column (field 5) is never read for a routed row:
     * direction is derived only from this exact mapping (P4-04 wechat token-family
     * precedent), provenance rule [YUEBAO_SUBTYPE_DIRECTION_RULE] with exact confidence.
     */
    val YUEBAO_SUBTYPE_DIRECTION_MAP: Map<String, String> =
        mapOf(
            "余额宝-自动转入" to "out",
            "余额宝-转出到余额" to "in",
        )

    /** RL-04 frozen provenance rule for the subtype-derived direction fact (design §2.2, D-097:1455). */
    const val YUEBAO_SUBTYPE_DIRECTION_RULE: String = "yuebao_subtype_direction_v1"

    // ---- P4-06 slice 1 (RL-05 credit, D-107 section 2): payment-leg whitelist ----
    //
    // Column 7 (收/付款方式, 0-based field 7) is a composite token: legs joined by '&',
    // each leg shaped "token(annotation)". Only the normalized whitelist tokens below
    // are ever routed or persisted; masked tails, accounts and raw annotations never
    // leave the parser (privacy boundary). Expansion only via explicit contract
    // amendment; the parser never accepts a new token silently.

    /** Frozen first-batch credit leg (D-107 section 2.1; 花呗分期(N期) folds onto this token). */
    val CREDIT_LEG_TOKENS: Set<String> = setOf("花呗")

    /** Frozen first-batch asset legs (D-107 section 2.1). */
    val ASSET_LEG_TOKENS: Set<String> = setOf("余额宝", "账户余额", "余额", "招商银行储蓄卡")

    /** Exactly a 4-digit numeric mask tail, e.g. 招商银行储蓄卡(0123) (D-107 section 2.2). */
    val LEG_TAIL_4_DIGIT_MASK: Regex = Regex("\\(\\d{4}\\)$")

    /** The frozen qualifier tail (个人余额) (D-107 section 2.2). */
    const val LEG_TAIL_PERSONAL_QUALIFIER: String = "(个人余额)"

    /** The frozen installment family form 花呗分期(N期) folding onto the 花呗 credit leg (D-107 section 2.2). */
    val LEG_TAIL_INSTALLMENT_FORM: Regex = Regex("^花呗分期\\(\\d+期\\)$")

    /** Frozen family status gates (D-107 section 2.5): credit consumption/repayment/refund success tokens. */
    const val CREDIT_EXPENSE_STATUS_SUCCESS: String = "交易成功"
    const val CREDIT_REPAYMENT_STATUS_SUCCESS: String = "还款"
    const val CREDIT_REFUND_STATUS_SUCCESS: String = "退款成功"

    /** Frozen family status persistence values (D-107 section 2.5); refund_settled is the
     *  fact-layer discriminant of the credit refund variant. */
    const val STATUS_SETTLED_VALUE: String = "settled"
    const val STATUS_REFUND_SETTLED_VALUE: String = "refund_settled"

    /** Frozen direction-derivation rules (D-107 section 2.5): repayment -> out, refund -> in. */
    const val CREDIT_REPAYMENT_DIRECTION_RULE: String = "credit_repayment_direction_v1"
    const val CREDIT_REFUND_DIRECTION_RULE: String = "credit_refund_direction_v1"

    /**
     * D-107 section 2.2 frozen bracket stripping: exactly one tail annotation of the
     * three frozen forms is removed (a 4-digit numeric mask, the (个人余额) qualifier, or
     * the 花呗分期(N期) installment form which folds onto the 花呗 credit-leg token); an
     * unbracketed token stays as-is. Returns the stripped text (which may be a non-whitelist
     * bank name, e.g. a valid mask on an unknown institution), or null for a malformed shape.
     */
    fun strippedPaymentLegToken(rawLeg: String): String? =
        when {
            LEG_TAIL_INSTALLMENT_FORM.matches(rawLeg) -> "花呗"
            LEG_TAIL_4_DIGIT_MASK.containsMatchIn(rawLeg) -> rawLeg.dropLast(6).takeIf { it.isNotEmpty() }
            rawLeg.endsWith(LEG_TAIL_PERSONAL_QUALIFIER) -> rawLeg.dropLast(LEG_TAIL_PERSONAL_QUALIFIER.length).takeIf { it.isNotEmpty() }
            rawLeg.contains('(') || rawLeg.contains(')') -> null
            else -> rawLeg
        }

    /**
     * D-107 section 2.2 frozen bracket stripping, satisfying only a whitelist member. An
     * unknown-bank mask is NOT a structure failure: [strippedPaymentLegToken] returns its bank
     * text and the composition gate counts it as an unknown leg (review), never a rejection.
     * Never returns or leaks the raw leg text.
     */
    fun normalizePaymentLegToken(rawLeg: String): String? {
        val stripped = strippedPaymentLegToken(rawLeg) ?: return null
        return if (stripped in CREDIT_LEG_TOKENS || stripped in ASSET_LEG_TOKENS) stripped else null
    }

    /** Marketing or non-card qualifiers that can never appear inside a bank-card link key. */
    private val NON_BANK_CARD_MARKERS: List<String> =
        listOf("红包", "优惠", "立减", "券", "闪购", "随机", "代付", "零钱", "钱包")

    /**
     * The stripped institution name of ONE explicit bank savings-card leg (e.g.
     * `示例银行储蓄卡(0123)` -> `示例银行储蓄卡`), or null for every other shape. The whitelist
     * tables above stay untouched: this helper never admits the text as a funding leg or a
     * payment-profile token; it only supplies the display-side account link key and the
     * refund/credit-repayment preview downgrade. Requires a single leg (no `&`), no credit or
     * suspected-credit text, no marketing marker, a shape `strippedPaymentLegToken` accepts
     * (a plain name, a four-digit mask or the personal-balance qualifier), and a stripped text
     * that contains `银行` and ends with `储蓄卡`.
     */
    fun singleBankSavingsCardLinkKey(rawLeg: String): String? {
        if (rawLeg.isBlank() || '&' in rawLeg) return null
        if (CREDIT_LEG_TOKENS.any { rawLeg.contains(it) }) return null
        if (SUSPECTED_CREDIT_LEG_MARKERS.any { rawLeg.contains(it) }) return null
        val stripped = strippedPaymentLegToken(rawLeg) ?: return null
        if (stripped in CREDIT_LEG_TOKENS) return null
        if (!stripped.endsWith("储蓄卡") || !stripped.contains("银行")) return null
        if (stripped.any { it.isWhitespace() } || stripped.contains('(') || stripped.contains(')')) return null
        if (NON_BANK_CARD_MARKERS.any { stripped.contains(it) }) return null
        return stripped
    }

    /** Frozen evidence constants (D-099:1536); never read from the file at runtime. */
    const val CURRENCY_CNY: String = "CNY"
    const val UTC_OFFSET: String = "+08:00"

    /** Frozen amount precision: exactly two decimal places, a format constant never derived per row. */
    const val AMOUNT_PRECISION: Int = 2

    /** Frozen bounded-input constants (spec section 1.1; evidence bound plus margin). */
    const val MAX_INPUT_BYTES: Int = 10 * 1024 * 1024
    const val MAX_DATA_ROWS: Int = 20_000

    // Frozen diagnostic field roles (spec section 4 safe-location shape).
    const val FIELD_ROLE_OCCURRED_AT: String = "occurred_at"
    const val FIELD_ROLE_AMOUNT: String = "amount"
    const val FIELD_ROLE_DIRECTION: String = "direction"
    const val FIELD_ROLE_STATUS: String = "status"
}
