package com.example.fastfood

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.fastfood.data.FastFoodDatabaseHelper
import com.example.fastfood.data.GoodsInputMode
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
    fun persistenceAndPdfGeneration_survivesDatabaseReopenAndCreatesValidPdf() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        // Verify plastic case defaults: 9 for cheese & french, 20 for matlou3
        val initialGoods = db.getGoodsItems().associateBy { it.key }
        assertEquals(9, initialGoods.getValue(GoodsKeys.CHEESE_BREAD).unitsPerCase)
        assertEquals(9, initialGoods.getValue(GoodsKeys.FRENCH_BREAD).unitsPerCase)
        assertEquals(20, initialGoods.getValue(GoodsKeys.MATLOU3).unitsPerCase)

        // Add user custom items in all 3 parts and modify values
        db.updateSingleGoodsItem(initialGoods.getValue(GoodsKeys.CHEESE_BREAD).copy(casesCount = 5.0))
        val customGoodKey = db.addCustomGoodsItem("Oeufs", GoodsInputMode.BY_UNITY, 30.0, 20.0)
        val yaourt = db.getServicePurchases().first { it.key == PurchaseKeys.YAOURT_NATUREL }
        db.updateServicePurchase(yaourt.id, quantity = 3.0, unitPrice = 50.0)
        db.addCustomServicePurchase("Fromage", quantity = 1.0, unitPrice = 400.0)
        val customFoodKey = db.addCustomFoodItem("Tacos", isDrink = false, price = 400.0, breadKey = "")
        db.updateFoodSoldCount(customFoodKey, 3)

        // Close and reopen DB to verify full persistence across restarts
        db.close()
        db = FastFoodDatabaseHelper(context, "test_fast_food.db")

        val reopenedGoods = db.getGoodsItems().associateBy { it.key }
        assertEquals(5.0, reopenedGoods.getValue(GoodsKeys.CHEESE_BREAD).casesCount, 1e-4)
        assertTrue(reopenedGoods.containsKey(customGoodKey))

        val ticket = db.buildEndOfServiceTicket()
        assertEquals(550.0, ticket.servicePurchasesCost, 1e-4)
        assertEquals(1200.0, ticket.totalSalesRevenue, 1e-4)

        val pdfFile = PdfTicketGenerator.generateTicketPdf(context, ticket)
        assertTrue(pdfFile.exists() && pdfFile.length() > 500)
    }
}
