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

        assertEquals(36.0, cheeseBread.totalUnits, 1e-6) // 4 * 9
        assertEquals(720.0, cheeseBread.totalCost, 1e-6)

        assertEquals(45.0, frenchBread.totalUnits, 1e-6) // 5 * 9
        assertEquals(675.0, frenchBread.totalCost, 1e-6)

        assertEquals(60.0, matlou3.totalUnits, 1e-6) // 3 * 20
        assertEquals(1200.0, matlou3.totalCost, 1e-6)

        assertEquals(80, meat.gramsPerBoule)
        assertEquals(14000.0, meat.totalCost, 1e-6)
    }

    @Test
    fun endOfServiceTicket_includesPlasticCasesCustomItemsPurchasesAndSales() {
        val goods = listOf(
            GoodsItem(GoodsKeys.CHEESE_BREAD, "Pain cheese", GoodsInputMode.PLASTIC_CASE, casesCount = 4.0, unitsPerCase = 9, price = 180.0), // 36 u, 720 DA
            GoodsItem(GoodsKeys.FRENCH_BREAD, "Pain français", GoodsInputMode.PLASTIC_CASE, casesCount = 4.0, unitsPerCase = 9, price = 135.0), // 36 u, 540 DA
            GoodsItem(GoodsKeys.MATLOU3, "Matlou3", GoodsInputMode.PLASTIC_CASE, casesCount = 2.0, unitsPerCase = 20, price = 400.0), // 40 u, 800 DA
            GoodsItem(GoodsKeys.MEAT, "Viande hachée", GoodsInputMode.MEAT_KG_BOULES, quantity = 5.0, boulesCount = 60, price = 1400.0), // 7000 DA
            GoodsItem(GoodsKeys.MARINI, "Poulet mariné", GoodsInputMode.WEIGHT_KG, quantity = 5.0, price = 650.0), // 3250 DA
            GoodsItem("custom_good_1", "Oeufs", GoodsInputMode.BY_UNITY, quantity = 30.0, price = 20.0, isCustom = true) // 600 DA
        )
        // Initial goods = 720 + 540 + 800 + 7000 + 3250 + 600 = 12910 DA

        val purchases = listOf(
            ServicePurchaseItem(1, PurchaseKeys.YAOURT_NATUREL, "Yaourt naturel", true, 4.0, 45.0, 1), // 180
            ServicePurchaseItem(2, PurchaseKeys.SPICES, "Épices", true, 1.0, 200.0, 2), // 200
            ServicePurchaseItem(3, "custom_p_1", "Sachets", false, 1.0, 150.0, 200) // 150
        )
        // Service purchases = 530 DA

        val foods = listOf(
            FoodSaleItem("frite_omelette", "Frite omelette", "", false, 150.0, soldCount = 15, breadKey = GoodsKeys.MATLOU3, boulesPerUnit = 0, mariniKgPerUnit = 0.0, sortOrder = 1), // 2250 DA
            FoodSaleItem("cheese_viande", "Cheese viande", "", false, 180.0, soldCount = 20, breadKey = GoodsKeys.CHEESE_BREAD, boulesPerUnit = 1, mariniKgPerUnit = 0.0, sortOrder = 2), // 3600 DA
            FoodSaleItem("custom_f_1", "Tacos", "", false, 400.0, soldCount = 10, breadKey = "", boulesPerUnit = 0, mariniKgPerUnit = 0.0, sortOrder = 50, isCustom = true), // 4000 DA
            FoodSaleItem("coca_sghira", "Coca sghira", "", true, 50.0, soldCount = 20, breadKey = "", boulesPerUnit = 0, mariniKgPerUnit = 0.0, sortOrder = 101) // 1000 DA
        )
        // Sales = 2250 + 3600 + 4000 + 1000 = 10850 DA

        val ticket = TicketCalculator.buildTicket(goods, purchases, foods, nowMillis = 2000L)

        assertEquals(12910.0, ticket.initialGoodsCost, 1e-6)
        assertEquals(530.0, ticket.servicePurchasesCost, 1e-6)
        assertEquals(13440.0, ticket.totalExpenses, 1e-6)
        assertEquals(10850.0, ticket.totalSalesRevenue, 1e-6)
        assertEquals(10320.0, ticket.netCashAfterServicePurchases, 1e-6)

        val detailByKey = ticket.goodsDetails.associateBy { it.item.key }
        // Cheese bread: 36 initial - 20 = 16 left
        assertEquals(16.0, detailByKey.getValue(GoodsKeys.CHEESE_BREAD).remainingUnitsOrKg, 1e-6)
        // Matlou3: 40 initial - 15 = 25 left
        assertEquals(25.0, detailByKey.getValue(GoodsKeys.MATLOU3).remainingUnitsOrKg, 1e-6)
        // Meat boules: 60 initial - 20 = 40 left
        assertEquals(40, detailByKey.getValue(GoodsKeys.MEAT).remainingBoules)
    }

    @Test
    fun formatters_formatAlgerianDinarsAndWeights() {
        assertEquals("1 880 DA", Formatters.formatDa(1880.0))
        assertEquals("140 DA", Formatters.formatDa(140.0))
        assertEquals("3.2 kg", Formatters.formatKg(3.2))
    }
}
