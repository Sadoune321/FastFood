package com.example.fastfood

import com.example.fastfood.data.FoodSaleItem
import com.example.fastfood.data.Formatters
import com.example.fastfood.data.GoodsInputMode
import com.example.fastfood.data.GoodsItem
import com.example.fastfood.data.GoodsKeys
import com.example.fastfood.data.PurchaseKeys
import com.example.fastfood.data.ServicePurchaseItem
import com.example.fastfood.data.TicketCalculator
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun plasticCases_cheese9French9AndMatlou20_calculateUnitsAndCostCorrectly() {
        val cheeseBread = GoodsItem(
            key = GoodsKeys.CHEESE_BREAD,
            name = "Pain cheese",
            mode = GoodsInputMode.PLASTIC_CASE,
            casesCount = 4.0,
            unitsPerCase = GoodsKeys.CASE_UNITS_STANDARD_BREAD, // 9
            price = 180.0
        )
        val frenchBread = GoodsItem(
            key = GoodsKeys.FRENCH_BREAD,
            name = "Pain français",
            mode = GoodsInputMode.PLASTIC_CASE,
            casesCount = 5.0,
            unitsPerCase = GoodsKeys.CASE_UNITS_STANDARD_BREAD, // 9
            price = 135.0
        )
        val matlou3 = GoodsItem(
            key = GoodsKeys.MATLOU3,
            name = "Matlou3",
            mode = GoodsInputMode.PLASTIC_CASE,
            casesCount = 3.0,
            unitsPerCase = GoodsKeys.CASE_UNITS_MATLOU3, // 20
            price = 400.0
        )
        val meat = GoodsItem(
            key = GoodsKeys.MEAT,
            name = "Viande hachée",
            mode = GoodsInputMode.MEAT_KG_BOULES,
            quantity = 10.0,
            boulesCount = 125,
            price = 1400.0
        )

        assertEquals(36.0, cheeseBread.totalUnits, 1e-6)
        assertEquals(720.0, cheeseBread.totalCost, 1e-6)

        assertEquals(45.0, frenchBread.totalUnits, 1e-6)
        assertEquals(675.0, frenchBread.totalCost, 1e-6)

        assertEquals(60.0, matlou3.totalUnits, 1e-6)
        assertEquals(1200.0, matlou3.totalCost, 1e-6)

        assertEquals(80, meat.gramsPerBoule)
        assertEquals(14000.0, meat.totalCost, 1e-6)
    }

    @Test
    fun independentThreeParts_usesUserEnteredEndOfServiceLeftovers() {
        val goods = listOf(
            GoodsItem(GoodsKeys.CHEESE_BREAD, "Pain cheese", GoodsInputMode.PLASTIC_CASE, casesCount = 4.0, unitsPerCase = 9, price = 180.0, leftoverQty = 6.0), // 36 initial, 6 left -> 30 used
            GoodsItem(GoodsKeys.MATLOU3, "Matlou3", GoodsInputMode.PLASTIC_CASE, casesCount = 2.0, unitsPerCase = 20, price = 400.0, leftoverQty = 10.0), // 40 initial, 10 left -> 30 used
            GoodsItem(GoodsKeys.MEAT, "Viande hachée", GoodsInputMode.MEAT_KG_BOULES, quantity = 5.0, boulesCount = 60, price = 1400.0, leftoverQty = 1.0, leftoverBoules = 12), // 5kg(60b), left 1kg(12b) -> used 4kg(48b)
            GoodsItem(GoodsKeys.LETTUCE, "Laitue", GoodsInputMode.WEIGHT_KG, quantity = 4.0, price = 120.0, leftoverQty = 1.5) // 4kg, 1.5kg left -> 2.5kg used
        )

        val purchases = listOf(
            ServicePurchaseItem(1, PurchaseKeys.YAOURT_NATUREL, "Yaourt naturel", true, 4.0, 45.0, 1) // 180 DA
        )

        // Independent sales in Part 3 do NOT overwrite leftovers in Part 1
        val foods = listOf(
            FoodSaleItem("cheese_viande", "Cheese viande", "", false, 180.0, soldCount = 50, breadKey = GoodsKeys.CHEESE_BREAD, boulesPerUnit = 1, mariniKgPerUnit = 0.0, sortOrder = 1)
        )

        val ticket = TicketCalculator.buildTicket(goods, purchases, foods, nowMillis = 2000L)
        val detailByKey = ticket.goodsDetails.associateBy { it.item.key }

        assertEquals(6.0, detailByKey.getValue(GoodsKeys.CHEESE_BREAD).remainingUnitsOrKg, 1e-6)
        assertEquals(30.0, detailByKey.getValue(GoodsKeys.CHEESE_BREAD).usedUnitsOrKg, 1e-6)

        assertEquals(10.0, detailByKey.getValue(GoodsKeys.MATLOU3).remainingUnitsOrKg, 1e-6)
        assertEquals(30.0, detailByKey.getValue(GoodsKeys.MATLOU3).usedUnitsOrKg, 1e-6)

        assertEquals(1.0, detailByKey.getValue(GoodsKeys.MEAT).remainingUnitsOrKg, 1e-6)
        assertEquals(4.0, detailByKey.getValue(GoodsKeys.MEAT).usedUnitsOrKg, 1e-6)
        assertEquals(12, detailByKey.getValue(GoodsKeys.MEAT).remainingBoules)
        assertEquals(48, detailByKey.getValue(GoodsKeys.MEAT).usedBoules)

        assertEquals(1.5, detailByKey.getValue(GoodsKeys.LETTUCE).remainingUnitsOrKg, 1e-6)
        assertEquals(2.5, detailByKey.getValue(GoodsKeys.LETTUCE).usedUnitsOrKg, 1e-6)
    }

    @Test
    fun formatters_formatAlgerianDinarsAndWeights() {
        assertEquals("1 880 DA", Formatters.formatDa(1880.0))
        assertEquals("140 DA", Formatters.formatDa(140.0))
        assertEquals("3.2 kg", Formatters.formatKg(3.2))
        assertEquals("\u20661 880\u2069", Formatters.wrapLtr("1 880"))
    }
}
