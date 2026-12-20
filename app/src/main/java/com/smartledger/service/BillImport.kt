package com.smartledger.service

import com.smartledger.util.CurrencyUtil
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs

/**
 * 认微信、支付宝官方账单，以及本应用导出的账单。表头对不上就整份拒绝。
 * 先分成可导入、已入账、不导入，确认之后才写入账本。写入时间用账单上的交易时间。
 */
object BillImport {

    const val UNRECOGNIZED = "无法识别这份账单。请使用微信、支付宝或本应用导出的文件。"

    enum class Decision { IMPORT, ALREADY, SKIP }

    data class LedgerRow(
        val id: Long,
        val amount: Double,
        val type: String,
        val merchant: String?,
        val paymentMethod: String?,
        val transactionTime: Long,
        val notificationKey: String?,
    )

    data class Row(
        val channel: String,
        val orderId: String,
        val time: Long,
        val type: String,
        val amount: Double,
        val counterparty: String?,
        val payMethod: String,
        val categoryName: String? = null,
        val decision: Decision,
        val reason: String,
        val matchedLedgerId: Long? = null,
    )

    data class Parsed(
        val channel: String? = null,
        val rows: List<Row> = emptyList(),
        val error: String? = null,
    )

    fun parse(text: String, ledger: List<LedgerRow> = emptyList()): Parsed {
        val table = logicalLines(text).map { parseCsvLine(it) }
        return classifyTable(table, ledger)
    }

    /** 引号里的换行仍算同一格，不能把商品说明拆成下一笔。 */
    private fun logicalLines(text: String): List<String> {
        val lines = mutableListOf<String>()
        val current = StringBuilder()
        var quoted = false
        var i = 0
        val source = text.removePrefix("\uFEFF")
        while (i < source.length) {
            val ch = source[i]
            if (ch == '"') {
                if (quoted && i + 1 < source.length && source[i + 1] == '"') {
                    current.append("\"\"")
                    i += 2
                    continue
                }
                quoted = !quoted
                current.append(ch)
            } else if (!quoted && (ch == '\n' || ch == '\r')) {
                if (ch == '\r' && i + 1 < source.length && source[i + 1] == '\n') i++
                val line = current.toString().trimEnd()
                if (line.isNotBlank()) lines.add(line)
                current.clear()
            } else {
                current.append(ch)
            }
            i++
        }
        val tail = current.toString().trimEnd()
        if (tail.isNotBlank()) lines.add(tail)
        return lines
    }

    /** 写入前再对一次。只重判当时标成可导入的行。 */
    fun rematchImports(rows: List<Row>, ledger: List<LedgerRow>): List<Row> {
        val drafts = rows.filter { it.decision == Decision.IMPORT }.map { it.asDraft() }
        return matchLedger(drafts, ledger)
    }

    fun parseBytes(bytes: ByteArray, ledger: List<LedgerRow> = emptyList()): Parsed {
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            val table = readXlsx(bytes) ?: return Parsed(error = UNRECOGNIZED)
            return classifyTable(table, ledger)
        }
        val utf8 = parse(bytes.toString(Charsets.UTF_8), ledger)
        if (utf8.error == null) return utf8
        val gbk = parse(bytes.toString(Charset.forName("GB18030")), ledger)
        return if (gbk.error == null) gbk else utf8
    }

    fun billToken(channel: String, orderId: String): String {
        val prefix = when (channel) {
            "微信" -> "bill:wx:"
            "支付宝" -> "bill:ali:"
            else -> "bill:own:"
        }
        return prefix + orderId
    }

    internal fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        quoted = false
                    }
                } else {
                    current.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> quoted = true
                    ',' -> {
                        out.add(current.toString().trim())
                        current.clear()
                    }
                    else -> current.append(ch)
                }
            }
            i++
        }
        out.add(current.toString().trim())
        return out
    }

    private fun classifyTable(table: List<List<String>>, ledger: List<LedgerRow>): Parsed {
        val headerIndex = table.indexOfFirst { isHeader(it) }
        if (headerIndex < 0) return Parsed(error = UNRECOGNIZED)
        val header = table[headerIndex].map { normalizeHeader(it) }
        val channel = when {
            header.any { it == "交易单号" } && header.any { it == "交易时间" } -> "微信"
            (header.any { it == "交易号" } || header.any { it == "交易订单号" }) &&
                header.any { it.contains("金额") } -> "支付宝"
            header.any { it == "日期" } && header.any { it == "时间" } &&
                header.any { it == "类型" } && header.any { it == "商户" } &&
                header.any { it.contains("金额") } -> "记账"
            else -> return Parsed(error = UNRECOGNIZED)
        }
        val columns = header.withIndex().associate { it.value to it.index }
        val built = mutableListOf<Draft>()
        for (cells in table.drop(headerIndex + 1)) {
            if (cells.all { it.isBlank() }) continue
            if (cells.firstOrNull()?.startsWith("-") == true) continue
            draftFrom(channel, columns, cells)?.let { built.add(it) }
        }
        val withRefunds = addRefundRows(built)
        val decided = markFileDuplicates(withRefunds)
        return Parsed(channel = channel, rows = matchLedger(decided, ledger))
    }

    private data class Draft(
        val channel: String,
        val orderId: String,
        val time: Long,
        val type: String,
        val amount: Double,
        val counterparty: String?,
        val payMethod: String,
        val refundAmount: Double,
        val texts: String,
        val kind: String = "",
        val status: String = "",
        val categoryName: String? = null,
        val decision: Decision? = null,
        val reason: String? = null,
    )

    private fun draftFrom(channel: String, columns: Map<String, Int>, cells: List<String>): Draft? {
        fun cell(name: String): String {
            val index = columns[name] ?: columns.entries.firstOrNull { it.key.contains(name) }?.value
            return index?.let { cells.getOrNull(it) }.orEmpty().trim()
        }
        if (channel == "记账") return draftLedger(columns, cells)
        val direction = cell("收/支").ifBlank { cell("收支") }
        val orderId = cell("交易单号").ifBlank { cell("交易号") }.ifBlank { cell("交易订单号") }
        if (orderId.isBlank() || direction.isBlank()) return null
        val timeText = cell("交易时间").ifBlank { cell("付款时间") }.ifBlank { cell("交易创建时间") }
        val time = parseTime(timeText) ?: return null
        val amount = money(cell("金额")) ?: return null
        val counterparty = cell("交易对方").ifBlank { null }
        val payMethod = cell("支付方式").ifBlank { cell("收/付款方式") }
        val status = cell("当前状态").ifBlank { cell("交易状态") }
        val kind = cell("交易类型").ifBlank { cell("交易分类") }.ifBlank { cell("类型") }
        val product = cell("商品").ifBlank { cell("商品名称") }.ifBlank { cell("商品说明") }
        val refundAmount = money(cell("成功退款")) ?: 0.0
        val texts = listOf(direction, kind, product, status, payMethod, counterparty.orEmpty()).joinToString(" ")
        val type = when {
            direction.contains("不计") -> ""
            direction.contains("支出") -> "expense"
            direction.contains("收入") -> "income"
            else -> ""
        }
        return Draft(
            channel, orderId, time, type, amount, counterparty, payMethod, refundAmount, texts,
            kind = kind, status = status,
        )
    }

    private fun draftLedger(columns: Map<String, Int>, cells: List<String>): Draft? {
        fun cell(name: String): String {
            val index = columns[name] ?: columns.entries.firstOrNull { it.key.contains(name) }?.value
            return index?.let { cells.getOrNull(it) }.orEmpty().trim()
        }
        val typeText = cell("类型")
        val type = when {
            typeText.contains("收入") -> "income"
            typeText.contains("支出") -> "expense"
            else -> ""
        }
        val time = parseTime(cell("日期") + " " + cell("时间")) ?: return null
        val amount = money(cell("金额")) ?: return null
        val counterparty = cell("商户").ifBlank { null }
        val payMethod = cell("支付方式").ifBlank { cell("账户") }
        val category = cell("分类").ifBlank { null }
        val cents = CurrencyUtil.toCents(amount)
        val orderId = cell("日期") + " " + cell("时间") + "|" + type + "|" + cents + "|" + (counterparty ?: "")
        val texts = listOf(typeText, payMethod, counterparty.orEmpty()).joinToString(" ")
        return Draft(
            channel = "记账",
            orderId = orderId,
            time = time,
            type = type,
            amount = amount,
            counterparty = counterparty,
            payMethod = payMethod,
            refundAmount = 0.0,
            texts = texts,
            categoryName = category,
        )
    }

    private fun addRefundRows(rows: List<Draft>): List<Draft> {
        val usedIncome = mutableSetOf<String>()
        val out = rows.toMutableList()
        for (row in rows) {
            if (row.type != "expense" || row.refundAmount <= 0.0 || isCredit(row.texts)) continue
            val cover = rows.firstOrNull { other ->
                other.type == "income" &&
                    other.orderId !in usedIncome &&
                    abs(other.amount - row.refundAmount) < 0.001 &&
                    other.texts.contains("退款") &&
                    coversRefund(row, other)
            }
            if (cover != null) {
                usedIncome.add(cover.orderId)
                continue
            }
            out.add(
                row.copy(
                    orderId = row.orderId + "#refund",
                    type = "income",
                    amount = row.refundAmount,
                    refundAmount = 0.0,
                    texts = row.texts + " 退款",
                )
            )
        }
        return out
    }

    /** 同单号的退款行，或另一张单号但同一对方、金额相同、一周内的退款收入。 */
    private fun coversRefund(expense: Draft, income: Draft): Boolean {
        if (income.orderId == expense.orderId) return true
        val left = expense.counterparty?.trim().orEmpty()
        val right = income.counterparty?.trim().orEmpty()
        if (left.isEmpty() || right.isEmpty()) return false
        if (!left.contains(right) && !right.contains(left)) return false
        return abs(income.time - expense.time) <= 7L * 24 * 60 * 60 * 1000
    }

    private fun markFileDuplicates(rows: List<Draft>): List<Draft> {
        val seen = mutableSetOf<String>()
        return rows.map { row ->
            val key = row.orderId + "|" + row.type
            if (!seen.add(key)) {
                row.copy(decision = Decision.SKIP, reason = "文件内重复")
            } else {
                row
            }
        }
    }

    private fun matchLedger(rows: List<Draft>, ledger: List<LedgerRow>): List<Row> {
        val used = mutableSetOf<Long>()
        return rows.map { row ->
            val skipped = row.decision?.let { row.toRow(it, row.reason ?: "不导入") }
                ?: skipReason(row)?.let { row.toRow(Decision.SKIP, it) }
            if (skipped != null) return@map skipped
            val token = billToken(row.channel, row.orderId)
            val byOrder = ledger.firstOrNull { ledgerHasToken(it.notificationKey, token) }
            if (byOrder != null &&
                byOrder.type == row.type &&
                abs(byOrder.amount - row.amount) < 0.001 &&
                byOrder.id !in used
            ) {
                used.add(byOrder.id)
                return@map row.toRow(Decision.ALREADY, "已入账", byOrder.id)
            }
            val incoming = signature(row)
            val match = ledger
                .filter { it.id !in used && importMatches(signature(it), incoming) }
                .minByOrNull { abs(it.transactionTime - row.time) }
            if (match != null) {
                used.add(match.id)
                row.toRow(Decision.ALREADY, "已入账", match.id)
            } else {
                row.toRow(Decision.IMPORT, "待计入")
            }
        }
    }

    private fun skipReason(row: Draft): String? {
        if (row.texts.contains("不计收支")) return "不计收支"
        if (row.type.isBlank()) return "收支不明确"
        if (isCredit(row.texts)) return "信贷消费，不计入"
        val outcome = row.status + row.kind
        if (outcome.contains("失败") || outcome.contains("未支付") ||
            (outcome.contains("关闭") && !outcome.contains("成功"))
        ) {
            return "交易未成功"
        }
        if (isFundMovement(row.kind, row.counterparty.orEmpty())) return "资金划转，不计入"
        if (row.amount <= 0.0) return "没有金额"
        return null
    }

    /** 商品名或支付方式里的「充值」「余额宝」是消费。只排除划转本身。 */
    private fun isFundMovement(kind: String, counterparty: String): Boolean {
        if (counterparty.contains("提现")) return true
        if (kind.contains("提现") || kind.contains("零钱通") || kind.contains("余额宝") || kind.contains("理财通")) {
            return true
        }
        return kind == "充值" || kind.startsWith("零钱充值") || kind.startsWith("账户充值")
    }

    private fun isCredit(text: String): Boolean {
        if (text.contains("京东金条") || text.contains("金条支付") || text.contains("使用金条")) return true
        return text.contains("花呗") || text.contains("白条") || text.contains("信用购") ||
            text.contains("借呗") || Regex("(?<!部)分付").containsMatchIn(text) || text.contains("抖音月付") ||
            text.contains("先用后付") || text.contains("有钱花") || text.contains("分期乐") ||
            text.contains("任性付")
    }

    /** 已经配过对的账会把窗口缩到 15 秒。账单时间常常晚一两分钟，导入时仍视为同一笔。 */
    internal fun importMatches(
        existing: DedupHelper.PaymentSignature,
        incoming: DedupHelper.PaymentSignature,
    ): Boolean {
        if (existing.amountCents != incoming.amountCents || existing.type != incoming.type) return false
        if (abs(existing.transactionTime - incoming.transactionTime) > DedupHelper.CROSS_CHECKOUT_WINDOW_MS) {
            return false
        }
        if (DedupHelper.paymentsAreDuplicate(existing.copy(alreadyPaired = false), incoming)) {
            return true
        }
        val sameChannel = !existing.channelHint.isNullOrBlank() &&
            existing.channelHint == incoming.channelHint
        return sameChannel && DedupHelper.merchantMatch(existing.merchant, incoming.merchant)
    }

    private fun signature(row: Draft): DedupHelper.PaymentSignature {
        if (row.channel == "记账") {
            val hint = when {
                row.payMethod.contains("微信") -> "微信"
                row.payMethod.contains("支付宝") -> "支付宝"
                else -> null
            }
            val origin = when {
                hint != null -> DedupHelper.ORIGIN_WALLET
                row.payMethod.contains("银行") || row.payMethod.contains("信用卡") ||
                    row.payMethod.contains("储蓄卡") || row.payMethod.contains("借记卡") -> DedupHelper.ORIGIN_BANK
                else -> DedupHelper.ORIGIN_WALLET
            }
            return DedupHelper.PaymentSignature(
                amountCents = CurrencyUtil.toCents(row.amount),
                type = row.type,
                merchant = row.counterparty,
                paymentMethod = row.payMethod.ifBlank { null },
                transactionTime = row.time,
                channelHint = hint,
                origin = origin,
            )
        }
        return DedupHelper.PaymentSignature(
            amountCents = CurrencyUtil.toCents(row.amount),
            type = row.type,
            merchant = row.counterparty,
            paymentMethod = row.channel,
            transactionTime = row.time,
            channelHint = row.channel,
            origin = DedupHelper.ORIGIN_WALLET,
        )
    }

    internal fun signature(row: LedgerRow): DedupHelper.PaymentSignature {
        return DedupHelper.PaymentSignature(
            amountCents = CurrencyUtil.toCents(row.amount),
            type = row.type,
            merchant = row.merchant,
            paymentMethod = row.paymentMethod,
            transactionTime = row.transactionTime,
            channelHint = DedupHelper.channelHintFromStoredKey(row.notificationKey),
            origin = DedupHelper.originFromStoredKey(row.notificationKey),
            alreadyPaired = DedupHelper.hasBothSides(row.notificationKey),
        )
    }

    private fun ledgerHasToken(notificationKey: String?, token: String): Boolean {
        return notificationKey?.split(',')?.map { it.trim() }?.any { it == token } == true
    }

    private fun Row.asDraft() = Draft(
        channel = channel,
        orderId = orderId,
        time = time,
        type = type,
        amount = amount,
        counterparty = counterparty,
        payMethod = payMethod,
        refundAmount = 0.0,
        texts = payMethod,
        categoryName = categoryName,
    )

    private fun Draft.toRow(decision: Decision, reason: String, matchedId: Long? = null) = Row(
        channel = channel,
        orderId = orderId,
        time = time,
        type = type,
        amount = amount,
        counterparty = counterparty,
        payMethod = payMethod,
        categoryName = categoryName,
        decision = decision,
        reason = reason,
        matchedLedgerId = matchedId,
    )

    private fun isHeader(cells: List<String>): Boolean {
        val names = cells.map { normalizeHeader(it) }
        val hasDirection = names.any { it == "收/支" || it == "收支" }
        val hasAmount = names.any { it.contains("金额") }
        val hasId = names.any { it == "交易单号" || it == "交易号" || it == "交易订单号" }
        if (hasDirection && hasAmount && hasId) return true
        return names.any { it == "日期" } && names.any { it == "时间" } &&
            names.any { it == "类型" } && names.any { it == "商户" } && hasAmount
    }

    private fun normalizeHeader(value: String): String {
        return value.removePrefix("\uFEFF").trim().replace(" ", "")
    }

    private fun money(raw: String): Double? {
        val cleaned = raw.trim()
            .replace("¥", "")
            .replace("￥", "")
            .replace("元", "")
            .replace("\t", "")
            .trim()
        if (cleaned.isBlank() || cleaned == "-") return null
        return NotificationParser.parseAmountToken(cleaned)
    }

    private fun parseTime(raw: String): Long? {
        val text = raw.trim()
        if (text.isBlank()) return null
        val serial = text.toDoubleOrNull()
        if (serial != null && serial > 20_000 && serial < 80_000) {
            return excelSerialToMillis(serial)
        }
        val patterns = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm")
        for (pattern in patterns) {
            try {
                val format = SimpleDateFormat(pattern, Locale.CHINA)
                format.isLenient = false
                return format.parse(text)?.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    /** 微信导出的 xlsx 把时间写成 Excel 序列。账单注明是东八区。1899-12-30 起算。 */
    private fun excelSerialToMillis(serial: Double): Long {
        val days = kotlin.math.floor(serial).toInt()
        val fraction = serial - days
        val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("GMT+8"), Locale.CHINA)
        calendar.clear()
        calendar.set(1899, java.util.Calendar.DECEMBER, 30, 0, 0, 0)
        calendar.set(java.util.Calendar.MILLISECOND, 0)
        calendar.add(java.util.Calendar.DATE, days)
        calendar.add(java.util.Calendar.SECOND, kotlin.math.round(fraction * 86_400.0).toInt())
        return calendar.timeInMillis
    }

    private fun readXlsx(bytes: ByteArray): List<List<String>>? {
        var shared = ""
        var sheet = ""
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name == "xl/sharedStrings.xml") shared = zip.readBytes().toString(Charsets.UTF_8)
                if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") && sheet.isEmpty()) {
                    sheet = zip.readBytes().toString(Charsets.UTF_8)
                }
                entry = zip.nextEntry
            }
        }
        if (sheet.isBlank()) return null
        val strings = xmlTextList(shared, "si")
        val rows = mutableListOf<List<String>>()
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        val document = factory.newDocumentBuilder().parse(ByteArrayInputStream(sheet.toByteArray()))
        val rowNodes = document.getElementsByTagName("*")
        var current = mutableListOf<String>()
        var currentRow = ""
        for (i in 0 until rowNodes.length) {
            val node = rowNodes.item(i)
            if (node !is Element || node.localName != "c") continue
            val ref = node.getAttribute("r")
            val rowIndex = ref.filter { it.isDigit() }
            if (currentRow.isNotEmpty() && rowIndex != currentRow) {
                rows.add(current)
                current = mutableListOf()
            }
            currentRow = rowIndex
            val col = ref.takeWhile { it.isLetter() }
            while (current.size < columnIndex(col)) current.add("")
            val type = node.getAttribute("t")
            val value = childText(node, "v")
            val text = when (type) {
                "s" -> strings.getOrNull(value.toIntOrNull() ?: -1).orEmpty()
                "inlineStr" -> childText(node, "t")
                else -> value
            }
            current.add(text)
        }
        if (current.isNotEmpty()) rows.add(current)
        return rows
    }

    private fun columnIndex(letters: String): Int {
        var index = 0
        for (ch in letters) {
            index = index * 26 + (ch.uppercaseChar() - 'A' + 1)
        }
        return index - 1
    }

    private fun xmlTextList(xml: String, tag: String): List<String> {
        if (xml.isBlank()) return emptyList()
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        val document = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray()))
        val nodes = document.getElementsByTagName("*")
        val out = mutableListOf<String>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element && node.localName == tag) out.add(node.textContent.orEmpty().trim())
        }
        return out
    }

    private fun childText(node: Element, local: String): String {
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child is Element && child.localName == local) return child.textContent.orEmpty().trim()
        }
        return ""
    }
}
