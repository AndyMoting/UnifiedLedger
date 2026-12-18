package com.unifiedledger.application.import.wechat

/**
 * P4-03 frozen token tables (spec sections 2.2, 2.3 and 3).
 *
 * Every token below is a frozen contract constant: byte-level header match, the
 * accepted/rejected transaction-type sets, the direction mapping, the settled-status
 * subset and the frozen evidence constants (+08:00 offset, CNY currency). The parser
 * never reads a timezone or currency declaration from any region of the input file.
 */
object WechatSourceTokens {
    /** Frozen 11-column header (0-based row 17), byte-level exact match. */
    val HEADER_TOKENS: List<String> =
        listOf(
            "交易时间",
            "交易类型",
            "交易对方",
            "商品",
            "收/支",
            "金额(元)",
            "支付方式",
            "当前状态",
            "交易单号",
            "商户单号",
            "备注",
        )

    const val HEADER_ROW_INDEX: Int = 17
    const val FIRST_DATA_ROW_INDEX: Int = 18

    /** Frozen ordinary-flow type domain (spec section 3). */
    val ACCEPTED_TX_TYPES: Set<String> = setOf("商户消费", "扫二维码付款", "二维码收款", "赞赏码", "其他")

    /** Frozen self-transfer type set: wallet↔bank own-asset transfer (spec section 2.1). */
    val TRANSFER_SELF_TX_TYPES: Set<String> = setOf("零钱提现", "零钱充值")

    /** Standalone withdrawal-fee transaction type tokens routed as ordinary expenses. */
    val TRANSFER_FEE_TX_TYPES: Set<String> = setOf("零钱提现手续费")

    /** Frozen missing-leg transfer type set: counterparty is external third party (spec section 2.1). */
    val TRANSFER_MISSING_LEG_TX_TYPES: Set<String> = setOf("转账", "群收款")

    /**
     * D-372 batch 2b: the two exact 零钱通 internal-transfer type tokens. The type token itself
     * states the direction (into 零钱通 = out of its source, out of 零钱通 = into 零钱), so the
     * row never depends on column 6 for its direction. The masked 招商银行 source form is not a
     * set literal: it is recognized only by [TRANSFER_QIANBAO_BANK_PREFIX]. Both legs belong to
     * the user, so a refund or counterparty-return marker on such a row is contradictory and
     * rejects.
     */
    val TRANSFER_QIANBAO_TX_TYPES: Set<String> =
        setOf("转入零钱通-来自零钱", "零钱通转出-到零钱")

    /**
     * The bank-card source variant is matched by prefix so a differently masked card still
     * routes; the masked digits are never read into any output field.
     *
     * Only the 招商银行 source form appears in this batch's anonymous baseline evidence. Any
     * other institution's 零钱通 form stays outside the frozen set and therefore fails closed
     * as an unknown token; the plan's "institution family" wording opens nothing without its
     * own evidence.
     */
    const val TRANSFER_QIANBAO_BANK_PREFIX: String = "转入零钱通-来自招商银行"

    /**
     * D-376 batch 1: the three registered red-packet type spellings. They are no longer an
     * out-of-scope rejection set: a normally settled red-packet row routes as an ordinary
     * expense/income candidate carrying [REVIEW_FLAG_RED_PACKET]. A refund-marked red-packet
     * expense keeps its original-expense branch; a refund-marked red-packet income stays the
     * frozen refund-family rejection (it is neither a `-退款` type nor an original expense).
     */
    val RED_PACKET_TX_TYPES: Set<String> = setOf("微信红包", "微信红包（单发）", "微信红包（群红包）")

    /**
     * Refund marker (judgment order 1). The single frozen string `退款`: `已退还` does not
     * contain it, so a returned-transfer row is never read as a refund row.
     */
    const val REFUND_MARKER: String = "退款"

    /**
     * D-372 batch 2b: the returned-transfer status text `对方已退还`. An outgoing transfer whose
     * counterparty later returned the money keeps its own transfer record and carries the review
     * flag, exactly like a refund-marked original expense. It is deliberately NOT a settled status
     * token and does not contain [REFUND_MARKER], so it never enters the refund-income family.
     */
    const val RETURNED_TRANSFER_STATUS: String = "对方已退还"

    /**
     * Review flag for an original expense whose row reports a later return (D-372 batch 2b): the
     * refund-marked original row and the returned-transfer original row share this one flag value.
     */
    const val REVIEW_FLAG_REFUND_MARKER: String = "refund-marker"

    // ---- D-372 batch 3: inbound refund income source ----

    /**
     * Inbound refund rows use a `-退款` type suffix (a non-empty prefix, e.g. synthesized
     * `商户消费-退款` or the exact `转账-退款` / `微信红包-退款` tokens) plus an income direction
     * and one of these verified success statuses. Only the generic suffix and the frozen fixed
     * tokens are read; the merchant prefix is never persisted.
     */
    const val REFUND_TYPE_SUFFIX: String = "-退款"
    private const val REFUND_STATUS_AMOUNT: String = "[¥￥]?[0-9]+(?:\\.[0-9]+)?"
    private val PARTIAL_REFUND_SUCCESS = Regex("已退款(?:\\($REFUND_STATUS_AMOUNT\\)|$REFUND_STATUS_AMOUNT)")

    // The amount cell owns money; a second amount in the status can disprove it, never replace it.
    fun refundStatusAmount(token: String): String? {
        val match = PARTIAL_REFUND_SUCCESS.matchEntire(token) ?: return null
        return match.value
            .removePrefix("已退款")
            .removeSurrounding("(", ")")
            .trimStart('¥', '￥')
    }

    fun isSuccessfulRefundStatus(token: String): Boolean = token == "已全额退款" || token == "已退款" || PARTIAL_REFUND_SUCCESS.matches(token)

    const val FUNDING_RULE_ZERO_AMOUNT: String = "wechat-zero-amount-v1"
    const val FUNDING_RULE_CLOSED_NO_FUNDS: String = "wechat-closed-no-funds-v1"
    const val FUNDING_RULE_UNRESOLVED_STATUS: String = "wechat-unresolved-status-v1"
    const val STATUS_CLOSED: String = "交易关闭"
    const val STATUS_NO_FUNDS: String = "no_funds"
    const val REVIEW_FLAG_UNRECOGNIZED_TYPE: String = "unrecognized-settled-type"
    const val REVIEW_FLAG_MISSING_LEG: String = "missing-leg-as-ordinary"

    /** D-376 batch 1: a normally settled red-packet row admitted as an ordinary candidate. */
    const val REVIEW_FLAG_RED_PACKET: String = "red-packet"

    /** Withdrawal-fee review marker for derived or standalone transfer-fee expenses. */
    const val REVIEW_FLAG_TRANSFER_FEE: String = "transfer-fee"

    /** D-372 batch 3 safe review markers for the inbound refund source. */
    const val REVIEW_FLAG_REFUND_INBOUND: String = "refund-inbound"
    const val REVIEW_FLAG_REFUND_ORIGINAL_ROLE_PENDING: String = "refund-original-role-pending"

    /** Fixed funding-rule provenance of a parser-produced WeChat refund income source. */
    const val FUNDING_RULE_REFUND_INCOME: String = "wechat-refund-income-v1"

    /** The type prefixes whose original role (transfer / red packet) stays under review. */
    val REFUND_ORIGINAL_ROLE_PREFIXES: Set<String> =
        setOf("转账", "微信红包", "微信红包（单发）", "微信红包（群红包）")

    /** Frozen direction mapping; any other token keeps its raw value and stays unresolved. */
    val DIRECTION_TOKEN_MAP: Map<String, String> = mapOf("收入" to "in", "支出" to "out")

    /**
     * Frozen settled-status subset; every other status token stays raw + unresolved.
     *
     * D-372 batch 2b extends the four-token base (`支付成功`, `已存入零钱`, `已到账`,
     * `提现已到账`) with exactly seven statuses: `已转账`, `已收钱`, `对方已收钱`, `充值完成`,
     * `已转入零钱通`, `朋友已收钱` from the group table, and `资金已到账` for the 零钱通-outflow
     * rows (plan group 12).
     */
    val SETTLED_STATUS_TOKENS: Set<String> =
        setOf(
            "支付成功",
            "已存入零钱",
            "已到账",
            "资金已到账",
            "提现已到账",
            "已转账",
            "已收钱",
            "对方已收钱",
            "充值完成",
            "已转入零钱通",
            "朋友已收钱",
        )
    const val STATUS_SETTLED: String = "settled"

    /** Frozen evidence constants (D-099:1536); never read from the file at runtime. */
    const val CURRENCY_CNY: String = "CNY"
    const val UTC_OFFSET: String = "+08:00"

    /** Frozen bounded-input constants (spec section 1.1; evidence bound plus margin). */
    const val MAX_INPUT_BYTES: Int = 10 * 1024 * 1024
    const val MAX_DATA_ROWS: Int = 10_000
    const val TRANSFER_FEE_ORDINAL_OFFSET: Int = MAX_DATA_ROWS

    private val WITHDRAWAL_FEE_REMARK = Regex("^服务费[¥￥]([0-9]+\\.[0-9]{2})$")

    /** Extracts the exact decimal text from a strict `服务费¥X.YY` remark, or null otherwise. */
    fun withdrawalFeeAmountText(remark: String): String? = WITHDRAWAL_FEE_REMARK.matchEntire(remark.trim())?.groupValues?.get(1)

    // Frozen diagnostic field roles (spec section 5 safe-location shape).
    const val FIELD_ROLE_OCCURRED_AT: String = "occurred_at"
    const val FIELD_ROLE_AMOUNT: String = "amount"
    const val FIELD_ROLE_DIRECTION: String = "direction"
    const val FIELD_ROLE_STATUS: String = "status"
}
