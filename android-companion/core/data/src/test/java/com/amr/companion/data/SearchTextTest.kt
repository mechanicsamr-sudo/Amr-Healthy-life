package com.amr.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchTextTest {
    @Test fun indexRemovesArticleAndUnifiesLetters() {
        assertEquals("اتفقنا نغير مورد بتاع طلمبات", SearchText.index("اتفقنا نغيّر المورد بتاع الطلمبات"))
        assertEquals("م احمد مشروع جديد tower b", SearchText.index("م. أحمد", "المشروع الجديد", "Tower B"))
        assertEquals("مدرسه", SearchText.index("المدرسة"))
    }

    @Test fun queryUsesSameNormalisation() {
        // "طلمبات" now finds "الطلمبات", and "أحمد" finds "احمد"
        assertEquals("طلمبات* احمد*", SearchText.match("الطلمبات أحمد", all = true))
        assertEquals("مشروع* OR chiller*", SearchText.match("إيه أخبار المشروع والـ chiller؟", all = false))
    }

    @Test fun dropsStopWordsAndUnsafeCharacters() {
        assertNull(SearchText.match("في من على إيه", all = false))
        assertEquals("drop* table*", SearchText.match("\"; DROP TABLE -- *", all = true))
        assertEquals("500*", SearchText.match("B 500", all = true))   // single letters are too broad to search
    }
}
