package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.data.CartLine
import ua.chudo.shared.ui.cartIds

/** Кошик на iPhone — та сама стрічка кодів, що на Android. */
class CartIdsTest {
    @Test fun articleCodeBarcode() = assertEquals(
        "арт. 10954 · BOC022446 · 5702016911114",
        cartIds(CartLine(barcode = "5702016911114", name = "LEGO", article = "10954", code1C = "BOC022446")),
    )

    @Test fun siteKeyHidden() = assertEquals("арт. 10954", cartIds(CartLine(barcode = "site:lego", name = "LEGO", article = "10954")))
}
