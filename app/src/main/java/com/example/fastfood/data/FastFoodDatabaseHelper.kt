package com.example.fastfood.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class FastFoodDatabaseHelper(
    context: Context,
    dbName: String = DATABASE_NAME
) : SQLiteOpenHelper(context, dbName, null, DATABASE_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        createTables(db)
        seedDefaultData(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 4) {
            createTables(db)
            seedDefaultData(db)
            return
        }
        if (oldVersion < 5) {
            // Non-destructive upgrade from v4 to v5:
            // 1. Add is_custom columns for user-added goods and foods
            addColumnIfMissing(db, TABLE_GOODS, "is_custom", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, TABLE_SERVICE_FOODS, "is_custom", "INTEGER NOT NULL DEFAULT 0")

            // 2. Migrate BY_CASE -> PLASTIC_CASE (9 units/case for Cheese & French bread, 20 units/case for Matlou3)
            db.update(
                TABLE_GOODS,
                ContentValues().apply {
                    put("input_mode", GoodsInputMode.PLASTIC_CASE.name)
                    put("units_per_case", GoodsKeys.CASE_UNITS_STANDARD_BREAD)
                },
                "item_key IN (?, ?)",
                arrayOf(GoodsKeys.CHEESE_BREAD, GoodsKeys.FRENCH_BREAD)
            )

            // Convert Matlou3 to plastic case of 20 breads while preserving total bread count if customized
            var oldMatlouQty = 40.0
            var oldMatlouPrice = 20.0
            db.rawQuery(
                "SELECT input_mode, quantity, cases_count, price FROM $TABLE_GOODS WHERE item_key = ?",
                arrayOf(GoodsKeys.MATLOU3)
            ).use { c ->
                if (c.moveToFirst()) {
                    val mode = c.getString(0)
                    oldMatlouQty = c.getDouble(1)
                    val oldCases = c.getDouble(2)
                    oldMatlouPrice = c.getDouble(3)
                    if (mode == "BY_UNITY") {
                        val cases = if (oldMatlouQty > 0.0) oldMatlouQty / GoodsKeys.CASE_UNITS_MATLOU3 else 2.0
                        val casePrice = if (oldMatlouPrice <= 50.0) {
                            oldMatlouPrice * GoodsKeys.CASE_UNITS_MATLOU3
                        } else {
                            oldMatlouPrice
                        }
                        db.update(
                            TABLE_GOODS,
                            ContentValues().apply {
                                put("input_mode", GoodsInputMode.PLASTIC_CASE.name)
                                put("cases_count", cases)
                                put("units_per_case", GoodsKeys.CASE_UNITS_MATLOU3)
                                put("price", casePrice)
                            },
                            "item_key = ?",
                            arrayOf(GoodsKeys.MATLOU3)
                        )
                    } else if (oldCases >= 0.0) {
                        db.update(
                            TABLE_GOODS,
                            ContentValues().apply {
                                put("input_mode", GoodsInputMode.PLASTIC_CASE.name)
                                put("units_per_case", GoodsKeys.CASE_UNITS_MATLOU3)
                            },
                            "item_key = ?",
                            arrayOf(GoodsKeys.MATLOU3)
                        )
                    }
                }
            }

            // Catch any remaining legacy BY_CASE rows
            db.update(
                TABLE_GOODS,
                ContentValues().apply { put("input_mode", GoodsInputMode.PLASTIC_CASE.name) },
                "input_mode = ?",
                arrayOf("BY_CASE")
            )

            seedDefaultData(db)
        }
    }

    private fun addColumnIfMissing(
        db: SQLiteDatabase,
        table: String,
        column: String,
        definition: String
    ) {
        var exists = false
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (nameIdx >= 0 && c.getString(nameIdx).equals(column, ignoreCase = true)) {
                    exists = true
                    break
                }
            }
        }
        if (!exists) {
            db.execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
        }
    }

    private fun createTables(db: SQLiteDatabase) {
        // Part 1: Goods (Plastic cases: Cheese=9, French=9, Matlou3=20; Meat kg & boules; Veggies/Mariné kg; + user custom items)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_GOODS (
                item_key TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                input_mode TEXT NOT NULL,
                cases_count REAL NOT NULL DEFAULT 0,
                units_per_case INTEGER NOT NULL DEFAULT 0,
                quantity REAL NOT NULL DEFAULT 0,
                boules_count INTEGER NOT NULL DEFAULT 0,
                price REAL NOT NULL DEFAULT 0,
                sort_order INTEGER NOT NULL,
                is_custom INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        // Part 2: Goods bought during service (Yaourt naturel, Spices, Mayonnaise, Ketchup, Barbecue + user custom items)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_SERVICE_PURCHASES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                item_key TEXT NOT NULL UNIQUE,
                name TEXT NOT NULL,
                is_predefined INTEGER NOT NULL DEFAULT 0,
                quantity REAL NOT NULL DEFAULT 0,
                unit_price REAL NOT NULL DEFAULT 0,
                sort_order INTEGER NOT NULL DEFAULT 100
            )
            """.trimIndent()
        )

        // Part 3: Foods & drinks with + counter for service sales (+ user custom items)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_SERVICE_FOODS (
                item_key TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                subtitle TEXT NOT NULL,
                is_drink INTEGER NOT NULL DEFAULT 0,
                price REAL NOT NULL DEFAULT 0,
                sold_count INTEGER NOT NULL DEFAULT 0,
                bread_key TEXT NOT NULL DEFAULT '',
                boules_per_unit INTEGER NOT NULL DEFAULT 0,
                marini_kg_per_unit REAL NOT NULL DEFAULT 0,
                sort_order INTEGER NOT NULL,
                is_custom INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    private fun seedDefaultData(db: SQLiteDatabase) {
        // Part 1 defaults:
        // Cheese bread: plastic case of 9 breads
        // French bread: plastic case of 9 breads
        // Matlou3: plastic case of 20 breads
        val defaultGoods = listOf(
            GoodsItem(
                key = GoodsKeys.CHEESE_BREAD,
                name = "Pain cheese",
                mode = GoodsInputMode.PLASTIC_CASE,
                casesCount = 6.0,
                unitsPerCase = GoodsKeys.CASE_UNITS_STANDARD_BREAD, // 9 breads / plastic case
                price = 180.0,
                sortOrder = 1
            ),
            GoodsItem(
                key = GoodsKeys.FRENCH_BREAD,
                name = "Pain français",
                mode = GoodsInputMode.PLASTIC_CASE,
                casesCount = 6.0,
                unitsPerCase = GoodsKeys.CASE_UNITS_STANDARD_BREAD, // 9 breads / plastic case
                price = 135.0,
                sortOrder = 2
            ),
            GoodsItem(
                key = GoodsKeys.MATLOU3,
                name = "Matlou3",
                mode = GoodsInputMode.PLASTIC_CASE,
                casesCount = 3.0,
                unitsPerCase = GoodsKeys.CASE_UNITS_MATLOU3, // 20 breads / plastic case
                price = 400.0,
                sortOrder = 3
            ),
            GoodsItem(
                key = GoodsKeys.MEAT,
                name = "Viande hachée",
                mode = GoodsInputMode.MEAT_KG_BOULES,
                quantity = 10.0,
                boulesCount = 125,
                price = 1400.0,
                sortOrder = 4
            ),
            GoodsItem(
                key = GoodsKeys.LETTUCE,
                name = "Laitue",
                mode = GoodsInputMode.WEIGHT_KG,
                quantity = 5.0,
                price = 120.0,
                sortOrder = 5
            ),
            GoodsItem(
                key = GoodsKeys.POTATO,
                name = "Pomme de terre",
                mode = GoodsInputMode.WEIGHT_KG,
                quantity = 20.0,
                price = 80.0,
                sortOrder = 6
            ),
            GoodsItem(
                key = GoodsKeys.TOMATO,
                name = "Tomate",
                mode = GoodsInputMode.WEIGHT_KG,
                quantity = 8.0,
                price = 100.0,
                sortOrder = 7
            ),
            GoodsItem(
                key = GoodsKeys.MARINI,
                name = "Poulet mariné",
                mode = GoodsInputMode.WEIGHT_KG,
                quantity = 10.0,
                price = 650.0,
                sortOrder = 8
            )
        )

        for (g in defaultGoods) {
            db.insertWithOnConflict(
                TABLE_GOODS,
                null,
                ContentValues().apply {
                    put("item_key", g.key)
                    put("name", g.name)
                    put("input_mode", g.mode.name)
                    put("cases_count", g.casesCount)
                    put("units_per_case", g.unitsPerCase)
                    put("quantity", g.quantity)
                    put("boules_count", g.boulesCount)
                    put("price", g.price)
                    put("sort_order", g.sortOrder)
                    put("is_custom", 0)
                },
                SQLiteDatabase.CONFLICT_IGNORE
            )
        }

        // Part 2 defaults
        val defaultPurchases = listOf(
            ServicePurchaseItem(0, PurchaseKeys.YAOURT_NATUREL, "Yaourt naturel", true, 0.0, 45.0, 1),
            ServicePurchaseItem(0, PurchaseKeys.SPICES, "Épices", true, 0.0, 200.0, 2),
            ServicePurchaseItem(0, PurchaseKeys.MAYONNAISE, "Mayonnaise", true, 0.0, 350.0, 3),
            ServicePurchaseItem(0, PurchaseKeys.KETCHUP, "Ketchup", true, 0.0, 300.0, 4),
            ServicePurchaseItem(0, PurchaseKeys.BARBECUE_SAUCE, "Sauce barbecue", true, 0.0, 350.0, 5)
        )

        for (p in defaultPurchases) {
            db.insertWithOnConflict(
                TABLE_SERVICE_PURCHASES,
                null,
                ContentValues().apply {
                    put("item_key", p.key)
                    put("name", p.name)
                    put("is_predefined", 1)
                    put("quantity", p.quantity)
                    put("unit_price", p.unitPrice)
                    put("sort_order", p.sortOrder)
                },
                SQLiteDatabase.CONFLICT_IGNORE
            )
        }

        // Part 3 defaults
        val defaultFoods = listOf(
            FoodSaleItem("frite_omelette", "Frite omelette", "Matlou3 · fromage · salade", false, 150.0, 0, GoodsKeys.MATLOU3, 0, 0.0, 1),
            FoodSaleItem("trois_fromages", "3 fromages", "Pain français · 3 fromages", false, 200.0, 0, GoodsKeys.FRENCH_BREAD, 0, 0.0, 2),
            FoodSaleItem("cheese_poulet", "Cheese poulet", "Pain cheese · mariné", false, 140.0, 0, GoodsKeys.CHEESE_BREAD, 0, 0.08, 3),
            FoodSaleItem("cheese_poulet_double", "Cheese poulet (Doublé)", "Pain cheese · double mariné", false, 200.0, 0, GoodsKeys.CHEESE_BREAD, 0, 0.16, 4),
            FoodSaleItem("cheese_viande", "Cheese viande", "Pain cheese · 1 boule", false, 180.0, 0, GoodsKeys.CHEESE_BREAD, 1, 0.0, 5),
            FoodSaleItem("cheese_viande_double", "Cheese viande (Doublé)", "Pain cheese · 2 boules", false, 250.0, 0, GoodsKeys.CHEESE_BREAD, 2, 0.0, 6),
            FoodSaleItem("poulet_marine", "Poulet mariné", "Pain français · mariné", false, 270.0, 0, GoodsKeys.FRENCH_BREAD, 0, 0.15, 7),
            FoodSaleItem("complet_viande_hachee", "Complet viande hachée", "Pain français · 2 boules", false, 370.0, 0, GoodsKeys.FRENCH_BREAD, 2, 0.0, 8),
            FoodSaleItem("coca_sghira", "Coca sghira", "Boisson", true, 50.0, 0, "", 0, 0.0, 101),
            FoodSaleItem("fanta", "Fanta", "Boisson", true, 60.0, 0, "", 0, 0.0, 102),
            FoodSaleItem("pepsi", "Pepsi", "Boisson", true, 60.0, 0, "", 0, 0.0, 103),
            FoodSaleItem("seven_up", "Seven-up", "Boisson", true, 60.0, 0, "", 0, 0.0, 104),
            FoodSaleItem("miranda", "Miranda", "Boisson", true, 60.0, 0, "", 0, 0.0, 105)
        )

        for (f in defaultFoods) {
            db.insertWithOnConflict(
                TABLE_SERVICE_FOODS,
                null,
                ContentValues().apply {
                    put("item_key", f.key)
                    put("name", f.name)
                    put("subtitle", f.subtitle)
                    put("is_drink", if (f.isDrink) 1 else 0)
                    put("price", f.price)
                    put("sold_count", f.soldCount)
                    put("bread_key", f.breadKey)
                    put("boules_per_unit", f.boulesPerUnit)
                    put("marini_kg_per_unit", f.mariniKgPerUnit)
                    put("sort_order", f.sortOrder)
                    put("is_custom", 0)
                },
                SQLiteDatabase.CONFLICT_IGNORE
            )
        }
    }

    // =========================================================================
    // PART 1 — INITIAL GOODS (STOCK BEFORE SERVICE + USER CUSTOM GOODS)
    // =========================================================================

    fun getGoodsItems(): List<GoodsItem> {
        val list = mutableListOf<GoodsItem>()
        readableDatabase.rawQuery(
            """
            SELECT item_key, name, input_mode, cases_count, units_per_case,
                   quantity, boules_count, price, sort_order, is_custom
            FROM $TABLE_GOODS
            ORDER BY is_custom ASC, sort_order ASC, rowid ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val rawMode = c.getString(2)
                val mode = if (rawMode == "BY_CASE") {
                    GoodsInputMode.PLASTIC_CASE
                } else {
                    GoodsInputMode.valueOf(rawMode)
                }
                list.add(
                    GoodsItem(
                        key = c.getString(0),
                        name = c.getString(1),
                        mode = mode,
                        casesCount = c.getDouble(3),
                        unitsPerCase = c.getInt(4),
                        quantity = c.getDouble(5),
                        boulesCount = c.getInt(6),
                        price = c.getDouble(7),
                        sortOrder = c.getInt(8),
                        isCustom = c.getInt(9) == 1
                    )
                )
            }
        }
        return list
    }

    fun updateSingleGoodsItem(item: GoodsItem) {
        writableDatabase.update(
            TABLE_GOODS,
            ContentValues().apply {
                put("cases_count", item.casesCount.coerceAtLeast(0.0))
                put("units_per_case", item.unitsPerCase.coerceAtLeast(0))
                put("quantity", item.quantity.coerceAtLeast(0.0))
                put("boules_count", item.boulesCount.coerceAtLeast(0))
                put("price", item.price.coerceAtLeast(0.0))
            },
            "item_key = ?",
            arrayOf(item.key)
        )
    }

    fun saveGoodsItems(items: List<GoodsItem>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (item in items) {
                db.update(
                    TABLE_GOODS,
                    ContentValues().apply {
                        put("cases_count", item.casesCount.coerceAtLeast(0.0))
                        put("units_per_case", item.unitsPerCase.coerceAtLeast(0))
                        put("quantity", item.quantity.coerceAtLeast(0.0))
                        put("boules_count", item.boulesCount.coerceAtLeast(0))
                        put("price", item.price.coerceAtLeast(0.0))
                    },
                    "item_key = ?",
                    arrayOf(item.key)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun addCustomGoodsItem(
        name: String,
        mode: GoodsInputMode,
        qtyOrCases: Double,
        price: Double,
        unitsPerCase: Int = 0
    ): String {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Goods name must not be empty" }
        val key = "custom_good_${System.nanoTime()}"
        val resolvedUnitsPerCase = if (mode == GoodsInputMode.PLASTIC_CASE) {
            if (unitsPerCase > 0) unitsPerCase else GoodsKeys.CASE_UNITS_STANDARD_BREAD
        } else {
            0
        }
        writableDatabase.insertOrThrow(
            TABLE_GOODS,
            null,
            ContentValues().apply {
                put("item_key", key)
                put("name", cleanName)
                put("input_mode", mode.name)
                put("cases_count", if (mode == GoodsInputMode.PLASTIC_CASE) qtyOrCases.coerceAtLeast(0.0) else 0.0)
                put("units_per_case", resolvedUnitsPerCase)
                put("quantity", if (mode != GoodsInputMode.PLASTIC_CASE) qtyOrCases.coerceAtLeast(0.0) else 0.0)
                put("boules_count", 0)
                put("price", price.coerceAtLeast(0.0))
                put("sort_order", 500)
                put("is_custom", 1)
            }
        )
        return key
    }

    fun deleteCustomGoodsItem(key: String) {
        writableDatabase.delete(
            TABLE_GOODS,
            "item_key = ? AND is_custom = 1",
            arrayOf(key)
        )
    }

    // =========================================================================
    // PART 2 — GOODS BOUGHT DURING THE SERVICE
    // =========================================================================

    fun getServicePurchases(): List<ServicePurchaseItem> {
        val list = mutableListOf<ServicePurchaseItem>()
        readableDatabase.rawQuery(
            """
            SELECT id, item_key, name, is_predefined, quantity, unit_price, sort_order
            FROM $TABLE_SERVICE_PURCHASES
            ORDER BY is_predefined DESC, sort_order ASC, id ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    ServicePurchaseItem(
                        id = c.getLong(0),
                        key = c.getString(1),
                        name = c.getString(2),
                        isPredefined = c.getInt(3) == 1,
                        quantity = c.getDouble(4),
                        unitPrice = c.getDouble(5),
                        sortOrder = c.getInt(6)
                    )
                )
            }
        }
        return list
    }

    fun updateServicePurchase(id: Long, quantity: Double, unitPrice: Double) {
        writableDatabase.update(
            TABLE_SERVICE_PURCHASES,
            ContentValues().apply {
                put("quantity", quantity.coerceAtLeast(0.0))
                put("unit_price", unitPrice.coerceAtLeast(0.0))
            },
            "id = ?",
            arrayOf(id.toString())
        )
    }

    fun saveServicePurchases(items: List<ServicePurchaseItem>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (item in items) {
                db.update(
                    TABLE_SERVICE_PURCHASES,
                    ContentValues().apply {
                        put("quantity", item.quantity.coerceAtLeast(0.0))
                        put("unit_price", item.unitPrice.coerceAtLeast(0.0))
                    },
                    "id = ?",
                    arrayOf(item.id.toString())
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun addCustomServicePurchase(name: String, quantity: Double, unitPrice: Double): Long {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Item name must not be empty" }
        val uniqueKey = "custom_purchase_${System.nanoTime()}"
        return writableDatabase.insertOrThrow(
            TABLE_SERVICE_PURCHASES,
            null,
            ContentValues().apply {
                put("item_key", uniqueKey)
                put("name", cleanName)
                put("is_predefined", 0)
                put("quantity", quantity.coerceAtLeast(0.0))
                put("unit_price", unitPrice.coerceAtLeast(0.0))
                put("sort_order", 200)
            }
        )
    }

    fun deleteCustomServicePurchase(id: Long) {
        writableDatabase.delete(
            TABLE_SERVICE_PURCHASES,
            "id = ? AND is_predefined = 0",
            arrayOf(id.toString())
        )
    }

    // =========================================================================
    // PART 3 — FOODS SOLD DURING SERVICE (+ SIGN, CUSTOM FOODS & TICKET)
    // =========================================================================

    fun getServiceFoods(): List<FoodSaleItem> {
        val list = mutableListOf<FoodSaleItem>()
        readableDatabase.rawQuery(
            """
            SELECT item_key, name, subtitle, is_drink, price, sold_count,
                   bread_key, boules_per_unit, marini_kg_per_unit, sort_order, is_custom
            FROM $TABLE_SERVICE_FOODS
            ORDER BY is_drink ASC, is_custom ASC, sort_order ASC, rowid ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    FoodSaleItem(
                        key = c.getString(0),
                        name = c.getString(1),
                        subtitle = c.getString(2),
                        isDrink = c.getInt(3) == 1,
                        price = c.getDouble(4),
                        soldCount = c.getInt(5),
                        breadKey = c.getString(6),
                        boulesPerUnit = c.getInt(7),
                        mariniKgPerUnit = c.getDouble(8),
                        sortOrder = c.getInt(9),
                        isCustom = c.getInt(10) == 1
                    )
                )
            }
        }
        return list
    }

    fun updateFoodSoldCount(foodKey: String, newCount: Int) {
        writableDatabase.update(
            TABLE_SERVICE_FOODS,
            ContentValues().apply {
                put("sold_count", newCount.coerceAtLeast(0))
            },
            "item_key = ?",
            arrayOf(foodKey)
        )
    }

    fun addCustomFoodItem(
        name: String,
        isDrink: Boolean,
        price: Double,
        breadKey: String = ""
    ): String {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Food name must not be empty" }
        val key = "custom_food_${System.nanoTime()}"
        writableDatabase.insertOrThrow(
            TABLE_SERVICE_FOODS,
            null,
            ContentValues().apply {
                put("item_key", key)
                put("name", cleanName)
                put("subtitle", "")
                put("is_drink", if (isDrink) 1 else 0)
                put("price", price.coerceAtLeast(0.0))
                put("sold_count", 0)
                put("bread_key", if (isDrink) "" else breadKey)
                put("boules_per_unit", 0)
                put("marini_kg_per_unit", 0.0)
                put("sort_order", if (isDrink) 250 else 50)
                put("is_custom", 1)
            }
        )
        return key
    }

    fun deleteCustomFoodItem(foodKey: String) {
        writableDatabase.delete(
            TABLE_SERVICE_FOODS,
            "item_key = ? AND is_custom = 1",
            arrayOf(foodKey)
        )
    }

    fun buildEndOfServiceTicket(nowMillis: Long = System.currentTimeMillis()): ServiceTicket {
        return TicketCalculator.buildTicket(
            goods = getGoodsItems(),
            purchases = getServicePurchases(),
            foods = getServiceFoods(),
            nowMillis = nowMillis
        )
    }

    fun resetForNewService() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.update(
                TABLE_SERVICE_FOODS,
                ContentValues().apply { put("sold_count", 0) },
                null,
                null
            )
            db.delete(TABLE_SERVICE_PURCHASES, "is_predefined = 0", null)
            db.update(
                TABLE_SERVICE_PURCHASES,
                ContentValues().apply { put("quantity", 0.0) },
                "is_predefined = 1",
                null
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        const val DATABASE_NAME = "fast_food.db"
        const val DATABASE_VERSION = 5

        const val TABLE_GOODS = "service_goods"
        const val TABLE_SERVICE_PURCHASES = "service_purchases"
        const val TABLE_SERVICE_FOODS = "service_foods"
    }
}
