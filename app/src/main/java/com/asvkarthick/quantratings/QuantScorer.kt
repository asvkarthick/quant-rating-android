// QuantScorer v1.0.0 - Kotlin port of quantrating/scoring.py.
// Not used by the screens in v1.0.0 (they show the published ratings). It is here, with a test
// against the published ratings, ready for on-device re-ranking later.
package com.asvkarthick.quantratings

import kotlin.math.*

object Cfg {
    val factors = linkedMapOf(
        "value" to listOf("pe_fwd" to -1, "pe_ttm" to -1, "peg" to -1, "ev_ebitda" to -1,
            "ev_sales" to -1, "ps_ttm" to -1, "pb" to -1, "p_fcf" to -1),
        "growth" to listOf("rev_growth_yoy" to 1, "eps_growth_yoy" to 1, "rev_growth_fwd" to 1,
            "eps_growth_fwd" to 1, "rev_cagr_3y" to 1, "ebitda_growth_yoy" to 1),
        "profitability" to listOf("gross_margin" to 1, "ebitda_margin" to 1, "op_margin" to 1,
            "net_margin" to 1, "roe" to 1, "roa" to 1, "fcf_margin" to 1),
        "momentum" to listOf("ret_1m" to 1, "ret_3m" to 1, "ret_6m" to 1, "ret_9m" to 1,
            "ret_12m" to 1, "ret_12m_ex1m" to 1, "px_vs_sma50" to 1, "px_vs_sma200" to 1),
        "revisions" to listOf("eps_up_down_30d" to 1, "eps_chg_fy1_90d" to 1, "eps_chg_fy2_90d" to 1,
            "eps_chg_q1_30d" to 1, "rev_chg_fy1" to 1))
    val weights = mapOf("value" to .15, "growth" to .15, "profitability" to .20, "momentum" to .25, "revisions" to .25)
    val negIsWorst = setOf("pe_fwd", "pe_ttm", "peg", "ev_ebitda", "p_fcf")
    val gradeCuts = listOf(97 to "A+", 90 to "A", 83 to "A-", 75 to "B+", 65 to "B", 55 to "B-",
        45 to "C+", 35 to "C", 25 to "C-", 15 to "D+", 8 to "D", 3 to "D-", 0 to "F")
    // highest percentile that still counts as "too weak": D+ ends at 25, D- ends at 8
    val capBelow = mapOf("growth" to 25.0, "momentum" to 25.0, "revisions" to 25.0, "value" to 8.0, "profitability" to 8.0)
}

/** Column table: one DoubleArray per metric, NaN = missing. */
class Table(val tickers: List<String>, val sector: Array<String>, val quoteType: Array<String>,
            val cols: Map<String, DoubleArray>)

class Result(val score: DoubleArray, val rating: Array<String>, val factorPct: Map<String, DoubleArray>)

object QuantScorer {
    fun grade(p: Double) = if (p.isNaN()) "NA" else Cfg.gradeCuts.first { p >= it.first }.second
    fun rating(s: Double) = when {
        s.isNaN() -> "Not Rated"; s >= 4.5 -> "Strong Buy"; s >= 3.5 -> "Buy"
        s >= 2.5 -> "Hold"; s >= 1.5 -> "Sell"; else -> "Strong Sell" }

    /** Average rank (1-based) of v at positions idx; ties share the mean rank. */
    private fun ranks(v: DoubleArray): DoubleArray {
        val o = v.indices.sortedBy { v[it] }; val r = DoubleArray(v.size); var i = 0
        while (i < o.size) {
            var j = i
            while (j + 1 < o.size && v[o[j + 1]] == v[o[i]]) j++
            for (k in i..j) r[o[k]] = (i + j) / 2.0 + 1
            i = j + 1
        }
        return r
    }
    private fun quantile(sorted: DoubleArray, q: Double): Double {
        val h = (sorted.size - 1) * q; val lo = floor(h).toInt(); val hi = min(lo + 1, sorted.size - 1)
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (h - lo)
    }
    /** 0..100 percentile inside one group, winsorised at 5/95 %. Writes into out. */
    private fun rankPct(x: DoubleArray, group: IntArray, sign: Int, out: DoubleArray) {
        val idx = group.filter { !x[it].isNaN() }
        if (idx.isEmpty()) return
        val v = DoubleArray(idx.size) { x[idx[it]] }
        val fin = v.filter { it.isFinite() }.toDoubleArray().also { it.sort() }
        if (fin.size >= 5) {
            val lo = quantile(fin, .05); val hi = quantile(fin, .95)
            for (i in v.indices) if (v[i].isFinite()) v[i] = v[i].coerceIn(lo, hi)
        }
        for (i in v.indices) v[i] *= sign.toDouble()
        if (v.size == 1) { out[idx[0]] = 50.0; return }
        val r = ranks(v)
        for (i in v.indices) out[idx[i]] = (r[i] - 1) / (v.size - 1) * 100
    }
    /** 75 % sector percentile + 25 % market percentile (small sectors lean on the market). */
    fun blended(x: DoubleArray, sectors: Collection<IntArray>, sign: Int): DoubleArray {
        val n = x.size; val sp = DoubleArray(n) { Double.NaN }; val mp = sp.copyOf(); val w = DoubleArray(n)
        rankPct(x, IntArray(n) { it }, sign, mp)
        for (g in sectors) {
            rankPct(x, g, sign, sp)
            val e = .75 * min(1.0, g.count { !x[it].isNaN() } / 8.0)
            for (i in g) w[i] = e
        }
        return DoubleArray(n) { w[it] * sp[it] + (1 - w[it]) * mp[it] }
    }
    private fun pctRank(x: DoubleArray, g: IntArray, out: DoubleArray) {
        val idx = g.filter { !x[it].isNaN() }; if (idx.isEmpty()) return
        val r = ranks(DoubleArray(idx.size) { x[idx[it]] })
        for (i in idx.indices) out[idx[i]] = r[i] / idx.size
    }

    fun score(t: Table, requireAnalysts: Boolean): Result {
        val n = t.tickers.size; val all = IntArray(n) { it }
        val sectors = all.groupBy { t.sector[it] }.values.map { it.toIntArray() }
        val fac = Cfg.factors.mapValues { (_, ms) ->
            val p = ms.map { (m, sign) ->
                var x = t.cols.getValue(m)
                if (m in Cfg.negIsWorst) x = DoubleArray(n) { if (x[it] <= 0) Double.POSITIVE_INFINITY else x[it] }
                blended(x, sectors, sign)
            }
            val need = max(1, ceil(.4 * ms.size).toInt())
            val raw = DoubleArray(n) { i ->
                var s = 0.0; var c = 0
                for (a in p) if (!a[i].isNaN()) { s += a[i]; c++ }
                if (c >= need) s / c else Double.NaN
            }
            blended(raw, sectors, 1)
        }
        val vol = DoubleArray(n) { .5 }; for (g in sectors) pctRank(t.cols.getValue("vol_1y"), g, vol)
        val size = DoubleArray(n) { .5 }
        pctRank(DoubleArray(n) { val c = t.cols.getValue("market_cap")[it]; if (c > 0) log10(c) else Double.NaN }, all, size)
        val nf = IntArray(n)
        val comp = DoubleArray(n) { i ->
            var s = 0.0; var w = 0.0
            for ((f, a) in fac) if (!a[i].isNaN()) { val k = Cfg.weights.getValue(f); s += a[i] * k; w += k; nf[i]++ }
            if (nf[i] >= 3) s / w - 4.0 * vol[i] + 2.0 * size[i] else Double.NaN
        }
        val ok = comp.filter { !it.isNaN() }; val mu = ok.average()
        val sd = sqrt(ok.sumOf { (it - mu) * (it - mu) } / ok.size).let { if (it > 0) it else 1.0 }
        val an = t.cols.getValue("n_analysts")
        val score = DoubleArray(n) { i ->
            var s = 3 + 2 * tanh(.78 * (comp[i] - mu) / sd)
            if (s > 3.49 && Cfg.capBelow.any { (f, c) -> fac.getValue(f)[i] < c }) s = 3.49   // weakest-link cap
            val eligible = t.quoteType[i].let { it == "EQUITY" || it == "" } && (!requireAnalysts || an[i] >= 1)
            if (eligible) Math.rint(s * 100) / 100 else Double.NaN
        }
        return Result(score, Array(n) { rating(score[it]) }, fac)
    }
}
