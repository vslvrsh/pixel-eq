package dev.pixeleq.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AutoEqCatalogRepositoryTest {
    @Test
    fun parseIndexMarkdown_avoidsDoubleEncodingPercent20_andDoesNotTruncateAt600() {
        val sb = StringBuilder()
        sb.appendLine("- [Sony WH-1000XM5 (ANC On)](./oratory1990/over-ear/Sony%20WH-1000XM5)")
        for (i in 1..700) {
            sb.appendLine("- [Model $i](./crinacle/in-ear/Model%20$i)")
        }
        val entries = AutoEqCatalogRepository.parseIndexMarkdown(sb.toString())
        assertEquals(701, entries.size)
        val sony = entries.first()
        assertFalse("URL was double-encoded: ${sony.source}", sony.source.contains("%2520"))
        assertEquals(
            "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/oratory1990/over-ear/Sony%20WH-1000XM5/Sony%20WH-1000XM5%20GraphicEQ.txt",
            sony.source
        )
    }
}
