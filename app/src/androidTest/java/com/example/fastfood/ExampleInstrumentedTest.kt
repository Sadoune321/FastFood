package com.example.fastfood

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.fastfood.data.FastFoodDatabaseHelper
import com.example.fastfood.data.GoodsKeys
import com.example.fastfood.data.PdfTicketGenerator
import com.example.fastfood.data.PurchaseKeys
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {

    private lateinit var db: FastFoodDatabaseHelper

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase("test_fast_food.db")
        db = FastFoodDatabaseHelper(context, "test_fast_food.db")
    }

    @After
    fun tearDown() {
        db.close()
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase("test_fast_food.db")
    }

    @Test
    fun freshStartAndReset_zeroesAllThreePartsAndPersistsLeftoversIntoPdf() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        // 1. Fresh DB starts at 0 in ALL 3 parts
        val freshTicket = db.buildEndOfServiceTicket()
        assertEquals(0.0, freshTicket.initialGoodsCost, 1e-4)
        assertEquals(0.0, freshTicket.servicePurchasesCost, 1e-4)
        assertEquals(0.0, freshTicket.totalSalesRevenue, 1e-4)

        // 2. Populate all 3 parts + end-of-service leftovers
        val cheese = db.getGoodsItems().first { it.key == GoodsKeys.CHEESE_BREAD }
        db.updateSingleGoodsItem(cheese.copy(casesCount = 4.0)) // 36 breads
        db.updateGoodsLeftover(GoodsKeys.CHEESE_BREAD, leftoverQty = 5.0, leftoverBoules = 0)

        val yaourt = db.getServicePurchases().first { it.key == PurchaseKeys.YAOURT_NATUREL }
        db.updateServicePurchase(yaourt.id, quantity = 3.0, unitPrice = 50.0)
        db.updateFoodSoldCount("cheese_viande", 4)

        val ticket = db.buildEndOfServiceTicket()
        val cheeseDetail = ticket.goodsDetails.first { it.item.key == GoodsKeys.CHEESE_BREAD }
        assertEquals(5.0, cheeseDetail.remainingUnitsOrKg, 1e-4)
        assertEquals(31.0, cheeseDetail.usedUnitsOrKg, 1e-4)

        val pdfFile = PdfTicketGenerator.generateTicketPdf(context, ticket)
        assertTrue(pdfFile.exists() && pdfFile.length() > 500)

        // 3. Reset for new service zeroes ALL 3 parts (including Part 1 cases, quantities, boules, leftovers)
        db.resetForNewService()
        val afterReset = db.buildEndOfServiceTicket()
        assertEquals(0.0, afterReset.initialGoodsCost, 1e-4)
        assertEquals(0.0, afterReset.servicePurchasesCost, 1e-4)
        assertEquals(0.0, afterReset.totalSalesRevenue, 1e-4)
        for (gd in afterReset.goodsDetails) {
            assertEquals(0.0, gd.item.casesCount, 1e-4)
            assertEquals(0.0, gd.item.quantity, 1e-4)
            assertEquals(0, gd.item.boulesCount)
            assertEquals(0.0, gd.item.leftoverQty, 1e-4)
            assertEquals(0, gd.item.leftoverBoules)
        }
    }
}
