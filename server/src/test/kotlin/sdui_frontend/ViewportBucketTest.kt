package sdui_frontend

import sdui_frontend.ui.viewport.ViewportBucket
import kotlin.test.Test
import kotlin.test.assertEquals

class ViewportBucketTest {

    @Test
    fun `header values are trimmed and matched case-insensitively`() {
        assertEquals(ViewportBucket.COMPACT, ViewportBucket.fromHeaderValue("compact"))
        assertEquals(ViewportBucket.MEDIUM, ViewportBucket.fromHeaderValue(" MEDIUM "))
        assertEquals(ViewportBucket.EXPANDED, ViewportBucket.fromHeaderValue("Expanded"))
    }

    @Test
    fun `missing or unknown headers fall back to compact`() {
        assertEquals(ViewportBucket.COMPACT, ViewportBucket.fromHeaderValue(null))
        assertEquals(ViewportBucket.COMPACT, ViewportBucket.fromHeaderValue(""))
        assertEquals(ViewportBucket.COMPACT, ViewportBucket.fromHeaderValue("huge"))
    }

    @Test
    fun `list columns grow with the bucket`() {
        assertEquals(1, ViewportBucket.COMPACT.listColumns)
        assertEquals(2, ViewportBucket.MEDIUM.listColumns)
        assertEquals(3, ViewportBucket.EXPANDED.listColumns)
    }
}
