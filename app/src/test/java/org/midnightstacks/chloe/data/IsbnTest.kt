package org.midnightstacks.chloe.data

import org.junit.Assert.*
import org.junit.Test

class IsbnTest {
    @Test fun normalizesEquivalentTenAndThirteenDigitCodes() {
        assertEquals("9780306406157", Isbn.normalize("0-306-40615-2"))
        assertEquals("9780306406157", Isbn.normalize("978-0-306-40615-7"))
    }

    @Test fun rejectsInvalidCheckDigitsAndNonBookEAN() {
        assertNull(Isbn.normalize("9780306406158"))
        assertNull(Isbn.normalize("0306406153"))
        assertNull(Isbn.normalize("4006381333931"))
    }

    @Test fun supportsXCheckDigit() {
        assertEquals("9780804429573", Isbn.normalize("080442957X"))
    }
}
