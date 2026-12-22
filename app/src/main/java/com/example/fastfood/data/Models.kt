package com.example.fastfood.data

import android.content.Context
import com.example.fastfood.R
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class GoodsInputMode {
    PLASTIC_CASE,   // Plastic bread crate: cheese=9/case, french=9/case, matlou3=20/case
    BY_UNITY,       // Custom item measured by single units
    MEAT_KG_BOULES, // Meat (kg) + number of boules formed from that kg
    WEIGHT_KG       // Weight in kg (Lettuce, Potato, Tomato, Mariné, or custom kg item)
}

data class GoodsItem(
    val key: String,
    val name: String,
    val mode: GoodsInputMode,
    val casesCount: Double = 0.0,
    val unitsPerCase: Int = 0,
    val quantity: Double = 0.0,
    val boulesCount: Int = 0,
    val price: Double = 0.0,
    val sortOrder: Int = 0,
    val isCustom: Boolean = false
) {
    /**
     * Total bread/unit count:
     * - PLASTIC_CASE: casesCount * unitsPerCase (9 for Cheese/French bread, 20 for Matlou3)
     * - BY_UNITY: quantity
     */
    val totalUnits: Double
        get() = when (mode) {
            GoodsInputMode.PLASTIC_CASE -> casesCount * unitsPerCase
            GoodsInputMode.BY_UNITY -> quantity
            else -> 0.0
        }

    /**
     * Total cost in DA:
     * - PLASTIC_CASE: casesCount * price (price per plastic case)
     * - BY_UNITY: quantity * price (price per unit)
     * - MEAT_KG_BOULES / WEIGHT_KG: quantity * price (price per kg)
     */
    val totalCost: Double
        get() = when (mode) {
            GoodsInputMode.PLASTIC_CASE -> casesCount * price
            GoodsInputMode.BY_UNITY -> quantity * price
            GoodsInputMode.MEAT_KG_BOULES -> quantity * price
            GoodsInputMode.WEIGHT_KG -> quantity * price
        }

    /**
     * Average grams per meat boule when meat kg > 0 and boulesCount > 0.
     */
    val gramsPerBoule: Int
        get() = if (mode == GoodsInputMode.MEAT_KG_BOULES && quantity > 0.0 && boulesCount > 0) {
            ((quantity * 1000.0) / boulesCount).roundToInt()
        } else {
            0
        }

    fun localizedName(context: Context): String = GoodsKeys.localizedName(context, key, name)
}

data class ServicePurchaseItem(
    val id: Long,
    val key: String,
    val name: String,
    val isPredefined: Boolean,
    val quantity: Double,
    val unitPrice: Double,
    val sortOrder: Int
) {
    val lineCost: Double
        get() = quantity * unitPrice

    fun localizedName(context: Context): String = PurchaseKeys.localizedName(context, key, name)
}

data class FoodSaleItem(
    val key: String,
    val name: String,
    val subtitle: String,
    val isDrink: Boolean,
    val price: Double,
    val soldCount: Int,
    val breadKey: String,
    val boulesPerUnit: Int,
    val mariniKgPerUnit: Double,
    val sortOrder: Int,
    val isCustom: Boolean = false
) {
    val lineRevenue: Double
        get() = soldCount * price

    fun localizedName(context: Context): String = FoodKeys.localizedName(context, key, name)

    fun localizedSubtitle(context: Context): String =
        FoodKeys.localizedSubtitle(context, key, subtitle, isDrink, breadKey)
}

data class GoodsUsageDetail(
    val item: GoodsItem,
    val usedUnitsOrKg: Double,
    val remainingUnitsOrKg: Double,
    val usedBoules: Int = 0,
    val remainingBoules: Int = 0,
    val hasAutoDeduction: Boolean = false
)

data class ServiceTicket(
    val generatedAtMillis: Long,
    val goodsDetails: List<GoodsUsageDetail>,
    val purchases: List<ServicePurchaseItem>,
    val foods: List<FoodSaleItem>,
    val initialGoodsCost: Double,
    val servicePurchasesCost: Double,
    val totalExpenses: Double,
    val totalSalesRevenue: Double,
    val netCashAfterServicePurchases: Double,
    val netProfit: Double,
    val totalMealsSold: Int,
    val totalDrinksSold: Int
)

object GoodsKeys {
    const val CHEESE_BREAD = "cheese_bread"
    const val FRENCH_BREAD = "french_bread"
    const val MATLOU3 = "matlou3"
    const val MEAT = "meat"
    const val LETTUCE = "lettuce"
    const val POTATO = "potato"
    const val TOMATO = "tomato"
    const val MARINI = "marini"

    const val CASE_UNITS_STANDARD_BREAD = 9
    const val CASE_UNITS_MATLOU3 = 20

    fun localizedName(context: Context, key: String, fallback: String): String = when (key) {
        CHEESE_BREAD -> context.getString(R.string.goods_cheese_bread)
        FRENCH_BREAD -> context.getString(R.string.goods_french_bread)
        MATLOU3 -> context.getString(R.string.goods_matlou3)
        MEAT -> context.getString(R.string.goods_meat)
        LETTUCE -> context.getString(R.string.goods_lettuce)
        POTATO -> context.getString(R.string.goods_potato)
        TOMATO -> context.getString(R.string.goods_tomato)
        MARINI -> context.getString(R.string.goods_marini)
        else -> fallback
    }
}

object PurchaseKeys {
    const val YAOURT_NATUREL = "yaourt_naturel"
    const val SPICES = "spices"
    const val MAYONNAISE = "mayonnaise"
    const val KETCHUP = "ketchup"
    const val BARBECUE_SAUCE = "barbecue_sauce"

    fun localizedName(context: Context, key: String, fallback: String): String = when (key) {
        YAOURT_NATUREL -> context.getString(R.string.purchase_yaourt_naturel)
        SPICES -> context.getString(R.string.purchase_spices)
        MAYONNAISE -> context.getString(R.string.purchase_mayonnaise)
        KETCHUP -> context.getString(R.string.purchase_ketchup)
        BARBECUE_SAUCE -> context.getString(R.string.purchase_barbecue_sauce)
        else -> fallback
    }
}

object FoodKeys {
    fun localizedName(context: Context, key: String, fallback: String): String = when (key) {
        "frite_omelette" -> context.getString(R.string.meal_frite_omelette)
        "trois_fromages" -> context.getString(R.string.meal_trois_fromages)
        "cheese_poulet" -> context.getString(R.string.meal_cheese_poulet)
        "cheese_poulet_double" -> context.getString(R.string.meal_cheese_poulet_double)
        "cheese_viande" -> context.getString(R.string.meal_cheese_viande)
        "cheese_viande_double" -> context.getString(R.string.meal_cheese_viande_double)
        "poulet_marine" -> context.getString(R.string.meal_poulet_marine)
        "complet_viande_hachee" -> context.getString(R.string.meal_complet_viande)
        "coca_sghira" -> context.getString(R.string.juice_coca)
        "fanta" -> context.getString(R.string.juice_fanta)
        "pepsi" -> context.getString(R.string.juice_pepsi)
        "seven_up" -> context.getString(R.string.juice_seven_up)
        "miranda" -> context.getString(R.string.juice_miranda)
        else -> fallback
    }

    fun localizedSubtitle(
        context: Context,
        key: String,
        fallback: String,
        isDrink: Boolean,
        breadKey: String
    ): String = when (key) {
        "frite_omelette" -> context.getString(R.string.sub_frite_omelette)
        "trois_fromages" -> context.getString(R.string.sub_trois_fromages)
        "cheese_poulet" -> context.getString(R.string.sub_cheese_poulet)
        "cheese_poulet_double" -> context.getString(R.string.sub_cheese_poulet_double)
        "cheese_viande" -> context.getString(R.string.sub_cheese_viande)
        "cheese_viande_double" -> context.getString(R.string.sub_cheese_viande_double)
        "poulet_marine" -> context.getString(R.string.sub_poulet_marine)
        "complet_viande_hachee" -> context.getString(R.string.sub_complet_viande)
        "coca_sghira", "fanta", "pepsi", "seven_up", "miranda" -> context.getString(R.string.sub_juice)
        else -> when {
            isDrink -> context.getString(R.string.sub_juice)
            breadKey.isNotEmpty() -> GoodsKeys.localizedName(context, breadKey, fallback)
            fallback.isNotBlank() -> fallback
            else -> context.getString(R.string.sub_custom_food)
        }
    }
}

object TicketCalculator {
    fun buildTicket(
        goods: List<GoodsItem>,
        purchases: List<ServicePurchaseItem>,
        foods: List<FoodSaleItem>,
        nowMillis: Long = System.currentTimeMillis()
    ): ServiceTicket {
        val usedBreadByKey = mutableMapOf<String, Double>()
        var usedMeatBoules = 0
        var usedMariniKg = 0.0

        for (food in foods) {
            if (food.soldCount <= 0) continue
            if (food.breadKey.isNotEmpty()) {
                usedBreadByKey[food.breadKey] =
                    (usedBreadByKey[food.breadKey] ?: 0.0) + food.soldCount.toDouble()
            }
            if (food.boulesPerUnit > 0) {
                usedMeatBoules += food.soldCount * food.boulesPerUnit
            }
            if (food.mariniKgPerUnit > 0.0) {
                usedMariniKg += food.soldCount * food.mariniKgPerUnit
            }
        }

        val goodsDetails = goods.map { item ->
            when (item.mode) {
                GoodsInputMode.PLASTIC_CASE, GoodsInputMode.BY_UNITY -> {
                    val initialUnits = item.totalUnits
                    val used = usedBreadByKey[item.key] ?: 0.0
                    val isAutoBread = item.key == GoodsKeys.CHEESE_BREAD ||
                        item.key == GoodsKeys.FRENCH_BREAD ||
                        item.key == GoodsKeys.MATLOU3 ||
                        used > 0.0
                    GoodsUsageDetail(
                        item = item,
                        usedUnitsOrKg = used,
                        remainingUnitsOrKg = initialUnits - used,
                        hasAutoDeduction = isAutoBread
                    )
                }
                GoodsInputMode.MEAT_KG_BOULES -> {
                    val estUsedKg = if (item.boulesCount > 0) {
                        (item.quantity / item.boulesCount.toDouble()) * usedMeatBoules
                    } else {
                        0.0
                    }
                    GoodsUsageDetail(
                        item = item,
                        usedUnitsOrKg = estUsedKg,
                        remainingUnitsOrKg = item.quantity - estUsedKg,
                        usedBoules = usedMeatBoules,
                        remainingBoules = item.boulesCount - usedMeatBoules,
                        hasAutoDeduction = true
                    )
                }
                GoodsInputMode.WEIGHT_KG -> {
                    if (item.key == GoodsKeys.MARINI) {
                        GoodsUsageDetail(
                            item = item,
                            usedUnitsOrKg = usedMariniKg,
                            remainingUnitsOrKg = item.quantity - usedMariniKg,
                            hasAutoDeduction = true
                        )
                    } else {
                        GoodsUsageDetail(
                            item = item,
                            usedUnitsOrKg = 0.0,
                            remainingUnitsOrKg = item.quantity,
                            hasAutoDeduction = false
                        )
                    }
                }
            }
        }

        val initialGoodsCost = goods.sumOf { it.totalCost }
        val servicePurchasesCost = purchases.sumOf { it.lineCost }
        val totalExpenses = initialGoodsCost + servicePurchasesCost
        val totalSalesRevenue = foods.sumOf { it.lineRevenue }
        val netCashAfterPurchases = totalSalesRevenue - servicePurchasesCost
        val netProfit = totalSalesRevenue - totalExpenses

        val totalMealsSold = foods.filter { !it.isDrink }.sumOf { it.soldCount }
        val totalDrinksSold = foods.filter { it.isDrink }.sumOf { it.soldCount }

        return ServiceTicket(
            generatedAtMillis = nowMillis,
            goodsDetails = goodsDetails,
            purchases = purchases,
            foods = foods,
            initialGoodsCost = initialGoodsCost,
            servicePurchasesCost = servicePurchasesCost,
            totalExpenses = totalExpenses,
            totalSalesRevenue = totalSalesRevenue,
            netCashAfterServicePurchases = netCashAfterPurchases,
            netProfit = netProfit,
            totalMealsSold = totalMealsSold,
            totalDrinksSold = totalDrinksSold
        )
    }
}

object Formatters {
    private val symbols = DecimalFormatSymbols(Locale.US).apply {
        groupingSeparator = ' '
        decimalSeparator = '.'
    }

    private fun formatAmountNumber(amount: Double): String {
        val rounded = amount.roundToLong()
        return if (abs(amount - rounded) < 0.05) {
            DecimalFormat("#,##0", symbols).format(rounded)
        } else {
            DecimalFormat("#,##0.0", symbols).format(amount)
        }
    }

    fun formatDa(amount: Double): String = "${formatAmountNumber(amount)} DA"

    fun formatDa(context: Context, amount: Double): String =
        context.getString(R.string.currency_da_fmt, formatAmountNumber(amount))

    fun formatKg(value: Double): String {
        val df = DecimalFormat("0.##", symbols)
        return "${df.format(value)} kg"
    }

    fun formatKg(context: Context, value: Double): String {
        val df = DecimalFormat("0.##", symbols)
        return context.getString(R.string.unit_kg_fmt, df.format(value))
    }

    fun formatNumber(value: Double): String {
        val df = DecimalFormat("0.##", symbols)
        return df.format(value)
    }

    fun formatUnits(context: Context, value: Double): String {
        val df = DecimalFormat("0.#", symbols)
        return context.getString(R.string.unit_pieces_fmt, df.format(value))
    }

    fun formatInputNumber(value: Double): String {
        val df = DecimalFormat("0.##", symbols)
        return df.format(value)
    }
}
