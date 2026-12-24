package com.batteryscout.app.data

import com.batteryscout.app.data.model.TrendDay

/**
 * 解析 assets/trend_seed.json。
 *
 * 文件是固定 schema 的数组，元素形如：
 * `{"d":"2025-12-25","fcc":3073,"cycle":952,"tAvg":28.3,"charges":5,"avgW":1.36,"eff":90}`。
 * 手写正则解析，不依赖 org.json，便于纯 JVM 单元测试。
 */
object TrendSeedReader {
    private val DAY_REGEX = Regex(
        """\{\s*"d"\s*:\s*"([^"]+)"\s*,\s*"fcc"\s*:\s*(-?\d+)\s*,\s*"cycle"\s*:\s*(-?\d+)\s*,\s*"tAvg"\s*:\s*(-?\d+(?:\.\d+)?)\s*,\s*"charges"\s*:\s*(-?\d+)\s*,\s*"avgW"\s*:\s*(-?\d+(?:\.\d+)?)\s*,\s*"eff"\s*:\s*(-?\d+)\s*\}"""
    )

    fun parse(json: String): List<TrendDay> =
        DAY_REGEX.findAll(json).map { match ->
            val g = match.groupValues
            TrendDay(
                d = g[1],
                fcc = g[2].toInt(),
                cycle = g[3].toInt(),
                tAvg = g[4].toDouble(),
                charges = g[5].toInt(),
                avgW = g[6].toDouble(),
                eff = g[7].toInt(),
            )
        }.toList()
}
