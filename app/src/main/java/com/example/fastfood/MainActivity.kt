package com.example.fastfood

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.fastfood.data.FastFoodDatabaseHelper
import com.example.fastfood.data.FoodSaleItem
import com.example.fastfood.data.Formatters
import com.example.fastfood.data.GoodsInputMode
import com.example.fastfood.data.GoodsItem
import com.example.fastfood.data.GoodsKeys
import com.example.fastfood.data.PdfTicketGenerator
import com.example.fastfood.data.ServicePurchaseItem
import com.example.fastfood.data.ServiceTicket
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private enum class AppPart {
        PART1_GOODS,
        PART2_PURCHASES,
        PART3_SALES
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var db: FastFoodDatabaseHelper

    private var currentPart: AppPart = AppPart.PART1_GOODS

    private lateinit var screenPart1Goods: View
    private lateinit var screenPart2Purchases: View
    private lateinit var screenPart3Sales: View
    private lateinit var navTab1: TextView
    private lateinit var navTab2: TextView
    private lateinit var navTab3: TextView

    private data class GoodsEditorHolder(
        val baseItem: GoodsItem,
        val etPrimary: EditText,
        val etSecondaryInt: EditText?,
        val etPrice: EditText,
        val tvHint: TextView
    ) {
        fun buildCurrentItemOrNull(): GoodsItem? {
            val primary = etPrimary.text.toString().trim().replace(',', '.').toDoubleOrNull()
            val price = etPrice.text.toString().trim().replace(',', '.').toDoubleOrNull()
            if (primary == null || primary < 0.0 || price == null || price < 0.0) return null

            return when (baseItem.mode) {
                GoodsInputMode.PLASTIC_CASE -> {
                    baseItem.copy(
                        casesCount = primary,
                        price = price
                    )
                }
                GoodsInputMode.MEAT_KG_BOULES -> {
                    val boules = etSecondaryInt?.text?.toString()?.trim()?.toIntOrNull() ?: return null
                    if (boules < 0) return null
                    baseItem.copy(
                        quantity = primary,
                        boulesCount = boules,
                        price = price
                    )
                }
                GoodsInputMode.BY_UNITY, GoodsInputMode.WEIGHT_KG -> {
                    baseItem.copy(
                        quantity = primary,
                        price = price
                    )
                }
            }
        }
    }

    private val goodsHolders = mutableListOf<GoodsEditorHolder>()

    private data class PurchaseEditorHolder(
        val item: ServicePurchaseItem,
        val etQty: EditText,
        val etUnitPrice: EditText,
        val tvLineTotal: TextView
    ) {
        fun currentQty(): Double? =
            etQty.text.toString().trim().replace(',', '.').let {
                if (it.isEmpty()) 0.0 else it.toDoubleOrNull()
            }?.takeIf { it >= 0.0 }

        fun currentPrice(): Double? =
            etUnitPrice.text.toString().trim().replace(',', '.').let {
                if (it.isEmpty()) 0.0 else it.toDoubleOrNull()
            }?.takeIf { it >= 0.0 }
    }

    private val purchaseHolders = mutableListOf<PurchaseEditorHolder>()

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        applySavedNightMode()
        ensureFrenchOrArabicLocale()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        db = FastFoodDatabaseHelper(this)
        currentPart = loadSavedPart()

        bindShellViews()
        setupTopBarControls()
        setupPart1GoodsScreen()
        setupPart2PurchasesScreen()
        setupPart3SalesScreen()
        setupBackNavigation()

        navigateTo(currentPart, autoPersistPrevious = false)
    }

    override fun onPause() {
        persistDraftsSilently()
        super.onPause()
    }

    override fun onDestroy() {
        persistDraftsSilently()
        db.close()
        super.onDestroy()
    }

    // =========================================================================
    // THEME (BLACK MODE) & LOCALE (FR <-> AR) WITHOUT STATE CORRUPTION
    // =========================================================================

    private fun isDarkModeEnabled(): Boolean = prefs.getBoolean(KEY_DARK_MODE, false)

    private fun applySavedNightMode() {
        val targetMode = if (isDarkModeEnabled()) {
            AppCompatDelegate.MODE_NIGHT_YES
        } else {
            AppCompatDelegate.MODE_NIGHT_NO
        }
        if (AppCompatDelegate.getDefaultNightMode() != targetMode) {
            AppCompatDelegate.setDefaultNightMode(targetMode)
        }
    }

    private fun loadSavedPart(): AppPart {
        val raw = prefs.getString(KEY_ACTIVE_PART, AppPart.PART1_GOODS.name)
        return runCatching { AppPart.valueOf(raw ?: AppPart.PART1_GOODS.name) }
            .getOrDefault(AppPart.PART1_GOODS)
    }

    private fun saveActivePart(part: AppPart) {
        prefs.edit().putString(KEY_ACTIVE_PART, part.name).apply()
    }

    private fun ensureFrenchOrArabicLocale() {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        val currentLang = if (!appLocales.isEmpty) {
            appLocales[0]?.language.orEmpty()
        } else {
            Locale.getDefault().language
        }
        if (currentLang != "fr" && currentLang != "ar") {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("fr"))
        }
    }

    private fun activeLanguageCode(): String {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        val lang = if (!appLocales.isEmpty) {
            appLocales[0]?.language.orEmpty()
        } else {
            resources.configuration.locales[0]?.language.orEmpty()
        }
        return if (lang == "ar") "ar" else "fr"
    }

    private fun setupTopBarControls() {
        // 1. Dark / Black Mode toggle
        val btnDark = findViewById<TextView>(R.id.btnToggleDarkMode)
        val darkActive = isDarkModeEnabled()
        btnDark.setText(if (darkActive) R.string.mode_light_short else R.string.mode_dark_short)
        btnDark.setOnClickListener {
            persistDraftsSilently()
            val nextDark = !isDarkModeEnabled()
            prefs.edit().putBoolean(KEY_DARK_MODE, nextDark).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (nextDark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            )
        }

        // 2. Language toggle (FR | عربي)
        val btnFr = findViewById<TextView>(R.id.btnLangFr)
        val btnAr = findViewById<TextView>(R.id.btnLangAr)
        val isArabic = activeLanguageCode() == "ar"
        styleSegmentTab(btnFr, selected = !isArabic)
        styleSegmentTab(btnAr, selected = isArabic)

        btnFr.setOnClickListener {
            if (activeLanguageCode() != "fr") {
                persistDraftsSilently()
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("fr"))
            }
        }
        btnAr.setOnClickListener {
            if (activeLanguageCode() != "ar") {
                persistDraftsSilently()
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar"))
            }
        }
    }

    private fun bindShellViews() {
        screenPart1Goods = findViewById(R.id.screenPart1Goods)
        screenPart2Purchases = findViewById(R.id.screenPart2Purchases)
        screenPart3Sales = findViewById(R.id.screenPart3Sales)
        navTab1 = findViewById(R.id.navTab1)
        navTab2 = findViewById(R.id.navTab2)
        navTab3 = findViewById(R.id.navTab3)

        navTab1.setOnClickListener { navigateTo(AppPart.PART1_GOODS) }
        navTab2.setOnClickListener { navigateTo(AppPart.PART2_PURCHASES) }
        navTab3.setOnClickListener { navigateTo(AppPart.PART3_SALES) }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (currentPart) {
                    AppPart.PART3_SALES -> navigateTo(AppPart.PART2_PURCHASES)
                    AppPart.PART2_PURCHASES -> navigateTo(AppPart.PART1_GOODS)
                    AppPart.PART1_GOODS -> {
                        persistDraftsSilently()
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    private fun persistDraftsSilently() {
        if (!::db.isInitialized) return
        if (goodsHolders.isNotEmpty()) {
            val validGoods = goodsHolders.mapNotNull { it.buildCurrentItemOrNull() }
            if (validGoods.isNotEmpty()) {
                db.saveGoodsItems(validGoods)
            }
        }
        if (purchaseHolders.isNotEmpty()) {
            val updatedPurchases = purchaseHolders.mapNotNull { h ->
                val q = h.currentQty() ?: return@mapNotNull null
                val p = h.currentPrice() ?: return@mapNotNull null
                h.item.copy(quantity = q, unitPrice = p)
            }
            if (updatedPurchases.isNotEmpty()) {
                db.saveServicePurchases(updatedPurchases)
            }
        }
    }

    private fun navigateTo(part: AppPart, autoPersistPrevious: Boolean = true) {
        if (autoPersistPrevious) {
            persistDraftsSilently()
        }
        hideKeyboard()
        currentPart = part
        saveActivePart(part)

        screenPart1Goods.visibility = if (part == AppPart.PART1_GOODS) View.VISIBLE else View.GONE
        screenPart2Purchases.visibility = if (part == AppPart.PART2_PURCHASES) View.VISIBLE else View.GONE
        screenPart3Sales.visibility = if (part == AppPart.PART3_SALES) View.VISIBLE else View.GONE

        styleBottomNavTab(navTab1, selected = part == AppPart.PART1_GOODS)
        styleBottomNavTab(navTab2, selected = part == AppPart.PART2_PURCHASES)
        styleBottomNavTab(navTab3, selected = part == AppPart.PART3_SALES)

        when (part) {
            AppPart.PART1_GOODS -> refreshPart1GoodsUi()
            AppPart.PART2_PURCHASES -> refreshPart2PurchasesUi()
            AppPart.PART3_SALES -> refreshPart3SalesUi()
        }
    }

    // =========================================================================
    // PART 1: INITIAL GOODS (PLASTIC CASES: CHEESE ×9, FRENCH ×9, MATLOU3 ×20, MEAT & BOULES, VEGGIES + CUSTOM)
    // =========================================================================

    private fun setupPart1GoodsScreen() {
        findViewById<TextView>(R.id.btnAddCustomGood).setOnClickListener {
            persistDraftsSilently()
            showAddCustomGoodDialog()
        }
        findViewById<TextView>(R.id.btnSaveGoods).setOnClickListener {
            savePart1GoodsExplicitly()
        }
    }

    private fun refreshPart1GoodsUi() {
        val breadsContainer = findViewById<LinearLayout>(R.id.containerGoodsBreads)
        val meatContainer = findViewById<LinearLayout>(R.id.containerGoodsMeat)
        val weightsContainer = findViewById<LinearLayout>(R.id.containerGoodsWeights)

        breadsContainer.removeAllViews()
        meatContainer.removeAllViews()
        weightsContainer.removeAllViews()
        goodsHolders.clear()

        val ticketSnapshot = db.buildEndOfServiceTicket()
        val inflater = LayoutInflater.from(this)

        for (detail in ticketSnapshot.goodsDetails) {
            val item = detail.item
            when {
                item.mode == GoodsInputMode.PLASTIC_CASE && !item.isCustom -> {
                    // Built-in breads in plastic cases (Cheese=9, French=9, Matlou3=20)
                    addTwoInputGoodsRow(
                        inflater = inflater,
                        parent = breadsContainer,
                        item = item,
                        qtyLabel = getString(R.string.label_plastic_cases_fmt, item.unitsPerCase),
                        priceLabel = getString(R.string.label_price_per_case),
                        initialPrimaryVal = item.casesCount,
                        usedUnitsOrKg = detail.usedUnitsOrKg
                    )
                }

                item.mode == GoodsInputMode.MEAT_KG_BOULES -> {
                    val row = inflater.inflate(R.layout.item_goods_three_inputs, meatContainer, false)
                    row.findViewById<TextView>(R.id.tvGoodsName).text = item.localizedName(this)
                    row.findViewById<TextView>(R.id.tvField1Label).setText(R.string.label_meat_kg)
                    row.findViewById<TextView>(R.id.tvField2Label).setText(R.string.label_boules_from_kg)
                    row.findViewById<TextView>(R.id.tvField3Label).setText(R.string.label_price_per_kg)

                    val tvHint = row.findViewById<TextView>(R.id.tvGoodsLiveHint)
                    val etKg = row.findViewById<EditText>(R.id.etField1).apply { isSaveEnabled = false }
                    val etBoules = row.findViewById<EditText>(R.id.etField2).apply { isSaveEnabled = false }
                    val etPrice = row.findViewById<EditText>(R.id.etField3Price).apply { isSaveEnabled = false }

                    etKg.setText(Formatters.formatInputNumber(item.quantity))
                    etBoules.setText(item.boulesCount.toString())
                    etPrice.setText(Formatters.formatInputNumber(item.price))

                    val usedBoules = detail.usedBoules
                    val holder = GoodsEditorHolder(item, etKg, etBoules, etPrice, tvHint)
                    updateGoodsRowHint(holder, 0.0, usedBoules)

                    val watcher = simpleTextWatcher {
                        holder.buildCurrentItemOrNull()?.let { db.updateSingleGoodsItem(it) }
                        updateGoodsRowHint(holder, 0.0, usedBoules)
                        updatePart1TotalHeader()
                    }
                    etKg.addTextChangedListener(watcher)
                    etBoules.addTextChangedListener(watcher)
                    etPrice.addTextChangedListener(watcher)

                    meatContainer.addView(row)
                    goodsHolders.add(holder)
                }

                else -> {
                    val (qtyLbl, priceLbl, initVal) = when (item.mode) {
                        GoodsInputMode.PLASTIC_CASE -> Triple(
                            getString(R.string.label_plastic_cases_fmt, item.unitsPerCase),
                            getString(R.string.label_price_per_case),
                            item.casesCount
                        )
                        GoodsInputMode.BY_UNITY -> Triple(
                            getString(R.string.label_units_count),
                            getString(R.string.label_price_per_unit),
                            item.quantity
                        )
                        else -> Triple(
                            getString(R.string.label_weight_kg),
                            getString(R.string.label_price_per_kg),
                            item.quantity
                        )
                    }
                    addTwoInputGoodsRow(
                        inflater = inflater,
                        parent = weightsContainer,
                        item = item,
                        qtyLabel = qtyLbl,
                        priceLabel = priceLbl,
                        initialPrimaryVal = initVal,
                        usedUnitsOrKg = detail.usedUnitsOrKg
                    )
                }
            }
        }

        updatePart1TotalHeader()
    }

    private fun addTwoInputGoodsRow(
        inflater: LayoutInflater,
        parent: LinearLayout,
        item: GoodsItem,
        qtyLabel: String,
        priceLabel: String,
        initialPrimaryVal: Double,
        usedUnitsOrKg: Double
    ) {
        val row = inflater.inflate(R.layout.item_goods_two_inputs, parent, false)
        row.findViewById<TextView>(R.id.tvGoodsName).text = item.localizedName(this)
        row.findViewById<TextView>(R.id.tvQtyLabel).text = qtyLabel
        row.findViewById<TextView>(R.id.tvPriceLabel).text = priceLabel

        val tvHint = row.findViewById<TextView>(R.id.tvGoodsLiveHint)
        val etQty = row.findViewById<EditText>(R.id.etGoodsQty).apply { isSaveEnabled = false }
        val etPrice = row.findViewById<EditText>(R.id.etGoodsPrice).apply { isSaveEnabled = false }
        val btnDelete = row.findViewById<View>(R.id.btnDeleteCustomGood)

        etQty.setText(Formatters.formatInputNumber(initialPrimaryVal))
        etPrice.setText(Formatters.formatInputNumber(item.price))

        val holder = GoodsEditorHolder(item, etQty, null, etPrice, tvHint)
        updateGoodsRowHint(holder, usedUnitsOrKg, 0)

        val watcher = simpleTextWatcher {
            holder.buildCurrentItemOrNull()?.let { db.updateSingleGoodsItem(it) }
            updateGoodsRowHint(holder, usedUnitsOrKg, 0)
            updatePart1TotalHeader()
        }
        etQty.addTextChangedListener(watcher)
        etPrice.addTextChangedListener(watcher)

        if (item.isCustom) {
            btnDelete.visibility = View.VISIBLE
            btnDelete.setOnClickListener {
                persistDraftsSilently()
                db.deleteCustomGoodsItem(item.key)
                refreshPart1GoodsUi()
            }
        } else {
            btnDelete.visibility = View.GONE
        }

        parent.addView(row)
        goodsHolders.add(holder)
    }

    private fun updateGoodsRowHint(holder: GoodsEditorHolder, usedUnitsOrKg: Double, usedBoules: Int) {
        val current = holder.buildCurrentItemOrNull() ?: holder.baseItem
        holder.tvHint.text = when (current.mode) {
            GoodsInputMode.PLASTIC_CASE -> {
                val totalUnits = current.totalUnits
                if (!current.isCustom) {
                    val left = totalUnits - usedUnitsOrKg
                    getString(
                        R.string.hint_plastic_case_fmt,
                        current.unitsPerCase,
                        Formatters.formatUnits(this, totalUnits),
                        Formatters.formatUnits(this, usedUnitsOrKg),
                        Formatters.formatUnits(this, left),
                        Formatters.formatDa(this, current.totalCost)
                    )
                } else {
                    getString(
                        R.string.hint_custom_case_fmt,
                        current.unitsPerCase,
                        Formatters.formatUnits(this, totalUnits),
                        Formatters.formatDa(this, current.totalCost)
                    )
                }
            }
            GoodsInputMode.BY_UNITY -> {
                getString(
                    R.string.hint_unity_stock_fmt,
                    Formatters.formatUnits(this, current.totalUnits),
                    Formatters.formatDa(this, current.totalCost)
                )
            }
            GoodsInputMode.MEAT_KG_BOULES -> {
                if (current.boulesCount > 0) {
                    val leftBoules = current.boulesCount - usedBoules
                    getString(
                        R.string.hint_meat_summary_fmt,
                        current.gramsPerBoule,
                        usedBoules,
                        leftBoules,
                        Formatters.formatDa(this, current.totalCost)
                    )
                } else {
                    getString(
                        R.string.hint_meat_no_boules_fmt,
                        usedBoules,
                        Formatters.formatDa(this, current.totalCost)
                    )
                }
            }
            GoodsInputMode.WEIGHT_KG -> {
                if (current.key == GoodsKeys.MARINI) {
                    val leftKg = current.quantity - usedUnitsOrKg
                    getString(
                        R.string.hint_marini_summary_fmt,
                        Formatters.formatKg(this, usedUnitsOrKg),
                        Formatters.formatKg(this, leftKg),
                        Formatters.formatDa(this, current.totalCost)
                    )
                } else {
                    getString(
                        R.string.hint_weight_cost_fmt,
                        Formatters.formatKg(this, current.quantity),
                        Formatters.formatDa(this, current.totalCost)
                    )
                }
            }
        }
    }

    private fun updatePart1TotalHeader() {
        val total = goodsHolders.sumOf { (it.buildCurrentItemOrNull() ?: it.baseItem).totalCost }
        findViewById<TextView>(R.id.tvPart1TotalCost).text = Formatters.formatDa(this, total)
    }

    private fun showAddCustomGoodDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_custom_good, null)
        val etName = view.findViewById<EditText>(R.id.etCustomGoodName)
        val chipKg = view.findViewById<TextView>(R.id.chipGoodKg)
        val chipUnity = view.findViewById<TextView>(R.id.chipGoodUnity)
        val chipCase9 = view.findViewById<TextView>(R.id.chipGoodCase9)
        val etQty = view.findViewById<EditText>(R.id.etCustomGoodQty)
        val etPrice = view.findViewById<EditText>(R.id.etCustomGoodPrice)

        var selectedMode = GoodsInputMode.WEIGHT_KG

        fun refreshModeChips() {
            styleOptionChip(chipKg, selectedMode == GoodsInputMode.WEIGHT_KG)
            styleOptionChip(chipUnity, selectedMode == GoodsInputMode.BY_UNITY)
            styleOptionChip(chipCase9, selectedMode == GoodsInputMode.PLASTIC_CASE)
        }
        refreshModeChips()

        chipKg.setOnClickListener {
            selectedMode = GoodsInputMode.WEIGHT_KG
            refreshModeChips()
        }
        chipUnity.setOnClickListener {
            selectedMode = GoodsInputMode.BY_UNITY
            refreshModeChips()
        }
        chipCase9.setOnClickListener {
            selectedMode = GoodsInputMode.PLASTIC_CASE
            refreshModeChips()
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.dialog_add_good_title)
            .setView(view)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_add, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = etName.text.toString().trim()
                val qty = etQty.text.toString().trim().replace(',', '.').toDoubleOrNull()
                val price = etPrice.text.toString().trim().replace(',', '.').toDoubleOrNull()

                if (name.isEmpty()) {
                    etName.error = getString(R.string.err_enter_item_name)
                    return@setOnClickListener
                }
                if (qty == null || qty < 0.0) {
                    etQty.error = getString(R.string.err_invalid_qty)
                    return@setOnClickListener
                }
                if (price == null || price < 0.0) {
                    etPrice.error = getString(R.string.err_invalid_price)
                    return@setOnClickListener
                }

                db.addCustomGoodsItem(
                    name = name,
                    mode = selectedMode,
                    qtyOrCases = qty,
                    price = price,
                    unitsPerCase = GoodsKeys.CASE_UNITS_STANDARD_BREAD
                )
                refreshPart1GoodsUi()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun savePart1GoodsExplicitly() {
        val updated = mutableListOf<GoodsItem>()
        for (holder in goodsHolders) {
            val primary = holder.etPrimary.text.toString().trim().replace(',', '.').toDoubleOrNull()
            if (primary == null || primary < 0.0) {
                holder.etPrimary.error = getString(R.string.err_invalid_qty)
                holder.etPrimary.requestFocus()
                return
            }
            if (holder.etSecondaryInt != null) {
                val sec = holder.etSecondaryInt.text.toString().trim().toIntOrNull()
                if (sec == null || sec < 0) {
                    holder.etSecondaryInt.error = getString(R.string.err_invalid_qty)
                    holder.etSecondaryInt.requestFocus()
                    return
                }
            }
            val price = holder.etPrice.text.toString().trim().replace(',', '.').toDoubleOrNull()
            if (price == null || price < 0.0) {
                holder.etPrice.error = getString(R.string.err_invalid_price)
                holder.etPrice.requestFocus()
                return
            }
            holder.buildCurrentItemOrNull()?.let { updated.add(it) }
        }

        db.saveGoodsItems(updated)
        hideKeyboard()
        refreshPart1GoodsUi()
        Toast.makeText(this, R.string.msg_goods_saved, Toast.LENGTH_SHORT).show()
    }

    // =========================================================================
    // PART 2: GOODS BOUGHT DURING THE SERVICE (PREDEFINED + USER CUSTOM PURCHASES)
    // =========================================================================

    private fun setupPart2PurchasesScreen() {
        findViewById<TextView>(R.id.btnAddCustomPurchase).setOnClickListener {
            persistDraftsSilently()
            showAddCustomPurchaseDialog()
        }
        findViewById<TextView>(R.id.btnSavePurchases).setOnClickListener {
            savePart2PurchasesExplicitly()
        }
    }

    private fun refreshPart2PurchasesUi() {
        val predefinedContainer = findViewById<LinearLayout>(R.id.containerPredefinedPurchases)
        val customContainer = findViewById<LinearLayout>(R.id.containerCustomPurchases)
        val tvNoCustom = findViewById<TextView>(R.id.tvNoCustomPurchases)

        predefinedContainer.removeAllViews()
        customContainer.removeAllViews()
        purchaseHolders.clear()

        val allPurchases = db.getServicePurchases()
        val predefined = allPurchases.filter { it.isPredefined }
        val custom = allPurchases.filter { !it.isPredefined }
        tvNoCustom.visibility = if (custom.isEmpty()) View.VISIBLE else View.GONE

        val inflater = LayoutInflater.from(this)

        for (item in predefined) {
            addPurchaseEditorRow(inflater, predefinedContainer, item, allowDelete = false)
        }
        for (item in custom) {
            addPurchaseEditorRow(inflater, customContainer, item, allowDelete = true)
        }

        updatePart2TotalHeader()
    }

    private fun addPurchaseEditorRow(
        inflater: LayoutInflater,
        parent: LinearLayout,
        item: ServicePurchaseItem,
        allowDelete: Boolean
    ) {
        val row = inflater.inflate(R.layout.item_service_purchase_row, parent, false)
        val tvName = row.findViewById<TextView>(R.id.tvPurchaseName)
        val tvLineTotal = row.findViewById<TextView>(R.id.tvPurchaseLineTotal)
        val btnDelete = row.findViewById<View>(R.id.btnDeleteCustomPurchase)
        val btnMinus = row.findViewById<View>(R.id.btnPurchaseMinus)
        val btnPlus = row.findViewById<View>(R.id.btnPurchasePlus)
        val etQty = row.findViewById<EditText>(R.id.etPurchaseQty).apply { isSaveEnabled = false }
        val etPrice = row.findViewById<EditText>(R.id.etPurchaseUnitPrice).apply { isSaveEnabled = false }

        tvName.text = item.localizedName(this)
        etQty.setText(Formatters.formatInputNumber(item.quantity))
        etPrice.setText(Formatters.formatInputNumber(item.unitPrice))

        val holder = PurchaseEditorHolder(item, etQty, etPrice, tvLineTotal)
        purchaseHolders.add(holder)

        fun refreshLineAndPersist() {
            val q = holder.currentQty() ?: 0.0
            val p = holder.currentPrice() ?: 0.0
            tvLineTotal.text = getString(
                R.string.purchase_line_cost_fmt,
                Formatters.formatDa(this, q * p)
            )
            db.updateServicePurchase(item.id, q, p)
            updatePart2TotalHeader()
        }

        tvLineTotal.text = getString(
            R.string.purchase_line_cost_fmt,
            Formatters.formatDa(this, item.lineCost)
        )

        val watcher = simpleTextWatcher { refreshLineAndPersist() }
        etQty.addTextChangedListener(watcher)
        etPrice.addTextChangedListener(watcher)

        btnMinus.setOnClickListener {
            val cur = holder.currentQty() ?: 0.0
            val next = (cur - 1.0).coerceAtLeast(0.0)
            etQty.setText(Formatters.formatInputNumber(next))
        }

        btnPlus.setOnClickListener {
            val cur = holder.currentQty() ?: 0.0
            val next = cur + 1.0
            etQty.setText(Formatters.formatInputNumber(next))
        }

        if (allowDelete) {
            btnDelete.visibility = View.VISIBLE
            btnDelete.setOnClickListener {
                persistDraftsSilently()
                db.deleteCustomServicePurchase(item.id)
                refreshPart2PurchasesUi()
            }
        } else {
            btnDelete.visibility = View.GONE
        }

        parent.addView(row)
    }

    private fun updatePart2TotalHeader() {
        val total = purchaseHolders.sumOf { h ->
            val q = h.currentQty() ?: 0.0
            val p = h.currentPrice() ?: 0.0
            q * p
        }
        findViewById<TextView>(R.id.tvPart2TotalCost).text = Formatters.formatDa(this, total)
    }

    private fun showAddCustomPurchaseDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_extra_line, null)
        val etName = view.findViewById<EditText>(R.id.etExtraName)
        val etQty = view.findViewById<EditText>(R.id.etExtraQty)
        val etPrice = view.findViewById<EditText>(R.id.etExtraPrice)

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.dialog_add_purchase_title)
            .setView(view)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_add, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = etName.text.toString().trim()
                val qty = etQty.text.toString().trim().replace(',', '.').toDoubleOrNull()
                val price = etPrice.text.toString().trim().replace(',', '.').toDoubleOrNull()

                if (name.isEmpty()) {
                    etName.error = getString(R.string.err_enter_item_name)
                    return@setOnClickListener
                }
                if (qty == null || qty <= 0.0) {
                    etQty.error = getString(R.string.err_invalid_qty)
                    return@setOnClickListener
                }
                if (price == null || price < 0.0) {
                    etPrice.error = getString(R.string.err_invalid_price)
                    return@setOnClickListener
                }

                db.addCustomServicePurchase(name, qty, price)
                refreshPart2PurchasesUi()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun savePart2PurchasesExplicitly() {
        val updated = mutableListOf<ServicePurchaseItem>()
        for (h in purchaseHolders) {
            val q = h.currentQty()
            if (q == null) {
                h.etQty.error = getString(R.string.err_invalid_qty)
                h.etQty.requestFocus()
                return
            }
            val p = h.currentPrice()
            if (p == null) {
                h.etUnitPrice.error = getString(R.string.err_invalid_price)
                h.etUnitPrice.requestFocus()
                return
            }
            updated.add(h.item.copy(quantity = q, unitPrice = p))
        }
        db.saveServicePurchases(updated)
        hideKeyboard()
        refreshPart2PurchasesUi()
        Toast.makeText(this, R.string.msg_purchases_saved, Toast.LENGTH_SHORT).show()
    }

    // =========================================================================
    // PART 3: FOODS WITH + SIGN UNDER EACH FOOD, USER CUSTOM FOODS & PDF TICKET
    // =========================================================================

    private fun setupPart3SalesScreen() {
        findViewById<TextView>(R.id.btnAddCustomFood).setOnClickListener {
            showAddCustomFoodDialog()
        }

        findViewById<TextView>(R.id.btnEndServiceTicket).setOnClickListener {
            persistDraftsSilently()
            showEndOfServiceTicketDialog()
        }

        findViewById<TextView>(R.id.btnNewServiceReset).setOnClickListener {
            confirmStartNewService(onResetComplete = null)
        }
    }

    private fun refreshPart3SalesUi() {
        val allFoods = db.getServiceFoods()
        val meals = allFoods.filter { !it.isDrink }
        val drinks = allFoods.filter { it.isDrink }

        val foodsGrid = findViewById<LinearLayout>(R.id.containerFoodsGrid)
        val drinksGrid = findViewById<LinearLayout>(R.id.containerDrinksGrid)
        foodsGrid.removeAllViews()
        drinksGrid.removeAllViews()

        renderTwoColumnFoodCards(foodsGrid, meals)
        renderTwoColumnFoodCards(drinksGrid, drinks)
        updateLiveSalesSummaryHeader()
    }

    private fun renderTwoColumnFoodCards(container: LinearLayout, items: List<FoodSaleItem>) {
        val inflater = LayoutInflater.from(this)
        val gapPx = (8 * resources.displayMetrics.density).roundToInt()

        for (pair in items.chunked(2)) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = gapPx
                }
            }

            val firstCard = createFoodCardView(inflater, rowLayout, pair[0])
            (firstCard.layoutParams as LinearLayout.LayoutParams).marginEnd = gapPx / 2
            rowLayout.addView(firstCard)

            if (pair.size == 2) {
                val secondCard = createFoodCardView(inflater, rowLayout, pair[1])
                (secondCard.layoutParams as LinearLayout.LayoutParams).marginStart = gapPx / 2
                rowLayout.addView(secondCard)
            } else {
                val spacer = Space(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    ).apply {
                        marginStart = gapPx / 2
                    }
                }
                rowLayout.addView(spacer)
            }

            container.addView(rowLayout)
        }
    }

    private fun createFoodCardView(
        inflater: LayoutInflater,
        parent: LinearLayout,
        initialFood: FoodSaleItem
    ): View {
        val card = inflater.inflate(R.layout.item_food_plus_card, parent, false)
        val root = card.findViewById<View>(R.id.cardFoodContainer)
        val tvName = card.findViewById<TextView>(R.id.tvFoodName)
        val tvSub = card.findViewById<TextView>(R.id.tvFoodSubtitle)
        val tvPrice = card.findViewById<TextView>(R.id.tvFoodPrice)
        val tvSoldBadge = card.findViewById<TextView>(R.id.tvFoodSoldBadge)
        val btnDeleteCustom = card.findViewById<View>(R.id.btnDeleteCustomFood)
        val btnMinus = card.findViewById<View>(R.id.btnFoodMinus)
        val btnPlus = card.findViewById<View>(R.id.btnFoodPlus)

        var currentCount = initialFood.soldCount
        tvName.text = initialFood.localizedName(this)
        tvSub.text = initialFood.localizedSubtitle(this)
        tvPrice.text = Formatters.formatDa(this, initialFood.price)

        if (initialFood.isCustom) {
            btnDeleteCustom.visibility = View.VISIBLE
            btnDeleteCustom.setOnClickListener {
                db.deleteCustomFoodItem(initialFood.key)
                refreshPart3SalesUi()
            }
        } else {
            btnDeleteCustom.visibility = View.GONE
        }

        fun bindCountState() {
            if (currentCount > 0) {
                root.setBackgroundResource(R.drawable.bg_meal_selected)
                btnMinus.visibility = View.VISIBLE
                tvSoldBadge.text = getString(
                    R.string.food_sold_badge_fmt,
                    currentCount,
                    Formatters.formatDa(this, currentCount * initialFood.price)
                )
                tvSoldBadge.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            } else {
                root.setBackgroundResource(R.drawable.bg_card)
                btnMinus.visibility = View.GONE
                tvSoldBadge.setText(R.string.food_zero_sold)
                tvSoldBadge.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
            }
        }

        bindCountState()

        btnPlus.setOnClickListener {
            currentCount += 1
            db.updateFoodSoldCount(initialFood.key, currentCount)
            bindCountState()
            updateLiveSalesSummaryHeader()
        }

        btnMinus.setOnClickListener {
            if (currentCount > 0) {
                currentCount -= 1
                db.updateFoodSoldCount(initialFood.key, currentCount)
                bindCountState()
                updateLiveSalesSummaryHeader()
            }
        }

        return card
    }

    private fun showAddCustomFoodDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_custom_food, null)
        val etName = view.findViewById<EditText>(R.id.etCustomFoodName)
        val chipMeal = view.findViewById<TextView>(R.id.chipCatMeal)
        val chipDrink = view.findViewById<TextView>(R.id.chipCatDrink)
        val layoutBread = view.findViewById<View>(R.id.layoutCustomFoodBread)
        val chipBreadNone = view.findViewById<TextView>(R.id.chipBreadNone)
        val chipBreadCheese = view.findViewById<TextView>(R.id.chipBreadCheese)
        val chipBreadFrench = view.findViewById<TextView>(R.id.chipBreadFrench)
        val chipBreadMatlou = view.findViewById<TextView>(R.id.chipBreadMatlou)
        val etPrice = view.findViewById<EditText>(R.id.etCustomFoodPrice)

        var isDrink = false
        var selectedBreadKey = ""

        fun refreshChips() {
            styleOptionChip(chipMeal, !isDrink)
            styleOptionChip(chipDrink, isDrink)
            layoutBread.visibility = if (isDrink) View.GONE else View.VISIBLE
            styleOptionChip(chipBreadNone, selectedBreadKey.isEmpty())
            styleOptionChip(chipBreadCheese, selectedBreadKey == GoodsKeys.CHEESE_BREAD)
            styleOptionChip(chipBreadFrench, selectedBreadKey == GoodsKeys.FRENCH_BREAD)
            styleOptionChip(chipBreadMatlou, selectedBreadKey == GoodsKeys.MATLOU3)
        }
        refreshChips()

        chipMeal.setOnClickListener {
            isDrink = false
            refreshChips()
        }
        chipDrink.setOnClickListener {
            isDrink = true
            refreshChips()
        }
        chipBreadNone.setOnClickListener {
            selectedBreadKey = ""
            refreshChips()
        }
        chipBreadCheese.setOnClickListener {
            selectedBreadKey = GoodsKeys.CHEESE_BREAD
            refreshChips()
        }
        chipBreadFrench.setOnClickListener {
            selectedBreadKey = GoodsKeys.FRENCH_BREAD
            refreshChips()
        }
        chipBreadMatlou.setOnClickListener {
            selectedBreadKey = GoodsKeys.MATLOU3
            refreshChips()
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.dialog_add_food_title)
            .setView(view)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_add, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = etName.text.toString().trim()
                val price = etPrice.text.toString().trim().replace(',', '.').toDoubleOrNull()

                if (name.isEmpty()) {
                    etName.error = getString(R.string.err_enter_item_name)
                    return@setOnClickListener
                }
                if (price == null || price < 0.0) {
                    etPrice.error = getString(R.string.err_invalid_price)
                    return@setOnClickListener
                }

                db.addCustomFoodItem(
                    name = name,
                    isDrink = isDrink,
                    price = price,
                    breadKey = if (isDrink) "" else selectedBreadKey
                )
                refreshPart3SalesUi()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun updateLiveSalesSummaryHeader() {
        val foods = db.getServiceFoods()
        val totalSold = foods.sumOf { it.soldCount }
        val totalRevenue = foods.sumOf { it.lineRevenue }
        findViewById<TextView>(R.id.tvLiveItemsSoldCount).text =
            getString(R.string.label_live_items_sold_fmt, totalSold)
        findViewById<TextView>(R.id.tvLiveSalesRevenue).text =
            Formatters.formatDa(this, totalRevenue)
    }

    // =========================================================================
    // END-OF-SERVICE DETAILED TICKET & PDF EXPORT (MESSENGER, WHATSAPP, DOWNLOADS)
    // =========================================================================

    private fun showEndOfServiceTicketDialog() {
        val ticket = db.buildEndOfServiceTicket()
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.dialog_service_ticket, null)

        val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)
        val dateStr = dateFmt.format(Date(ticket.generatedAtMillis))
        view.findViewById<TextView>(R.id.tvTicketDateTime).text =
            getString(R.string.ticket_date_fmt, dateStr)

        // 1. Initial Goods & Remaining Stock
        val goodsContainer = view.findViewById<LinearLayout>(R.id.containerTicketGoods)
        for (gDetail in ticket.goodsDetails) {
            val g = gDetail.item
            val subText = when (g.mode) {
                GoodsInputMode.PLASTIC_CASE -> {
                    if (gDetail.hasAutoDeduction) {
                        getString(
                            R.string.ticket_goods_case_detail_fmt,
                            Formatters.formatNumber(g.casesCount),
                            g.unitsPerCase,
                            Formatters.formatUnits(this, g.totalUnits),
                            Formatters.formatUnits(this, gDetail.usedUnitsOrKg),
                            Formatters.formatUnits(this, gDetail.remainingUnitsOrKg)
                        )
                    } else {
                        getString(
                            R.string.ticket_goods_custom_case_fmt,
                            Formatters.formatNumber(g.casesCount),
                            g.unitsPerCase,
                            Formatters.formatUnits(this, g.totalUnits)
                        )
                    }
                }
                GoodsInputMode.BY_UNITY -> getString(
                    R.string.ticket_goods_unity_detail_fmt,
                    Formatters.formatUnits(this, g.totalUnits)
                )
                GoodsInputMode.MEAT_KG_BOULES -> getString(
                    R.string.ticket_goods_meat_detail_fmt,
                    Formatters.formatKg(this, g.quantity),
                    g.boulesCount,
                    gDetail.usedBoules,
                    gDetail.remainingBoules
                )
                GoodsInputMode.WEIGHT_KG -> {
                    if (g.key == GoodsKeys.MARINI) {
                        getString(
                            R.string.ticket_goods_marini_detail_fmt,
                            Formatters.formatKg(this, g.quantity),
                            Formatters.formatKg(this, gDetail.usedUnitsOrKg),
                            Formatters.formatKg(this, gDetail.remainingUnitsOrKg)
                        )
                    } else {
                        getString(
                            R.string.ticket_goods_weight_detail_fmt,
                            Formatters.formatKg(this, g.quantity)
                        )
                    }
                }
            }
            addTicketDetailRow(
                inflater = inflater,
                container = goodsContainer,
                title = g.localizedName(this),
                subtitle = subText,
                amount = Formatters.formatDa(this, g.totalCost)
            )
        }
        view.findViewById<TextView>(R.id.tvTicketGoodsSubtotal).text =
            Formatters.formatDa(this, ticket.initialGoodsCost)

        // 2. Service Purchases
        val purchasesContainer = view.findViewById<LinearLayout>(R.id.containerTicketPurchases)
        for (p in ticket.purchases) {
            addTicketDetailRow(
                inflater = inflater,
                container = purchasesContainer,
                title = p.localizedName(this),
                subtitle = getString(
                    R.string.ticket_purchase_detail_fmt,
                    Formatters.formatNumber(p.quantity),
                    Formatters.formatDa(this, p.unitPrice)
                ),
                amount = Formatters.formatDa(this, p.lineCost)
            )
        }
        view.findViewById<TextView>(R.id.tvTicketPurchasesSubtotal).text =
            Formatters.formatDa(this, ticket.servicePurchasesCost)

        // 3. Sales Details
        view.findViewById<TextView>(R.id.tvTicketSalesCounts).text = getString(
            R.string.ticket_sales_counts_fmt,
            ticket.totalMealsSold,
            ticket.totalDrinksSold
        )
        val salesContainer = view.findViewById<LinearLayout>(R.id.containerTicketSales)
        val soldFoods = ticket.foods.filter { it.soldCount > 0 }
        if (soldFoods.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = getString(R.string.ticket_no_sales_yet)
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
                textSize = 12f
                setPadding(0, 8, 0, 8)
            }
            salesContainer.addView(emptyTv)
        } else {
            for (f in soldFoods) {
                addTicketDetailRow(
                    inflater = inflater,
                    container = salesContainer,
                    title = f.localizedName(this),
                    subtitle = getString(
                        R.string.ticket_sale_detail_fmt,
                        f.soldCount,
                        Formatters.formatDa(this, f.price)
                    ),
                    amount = Formatters.formatDa(this, f.lineRevenue)
                )
            }
        }
        view.findViewById<TextView>(R.id.tvTicketSalesSubtotal).text =
            Formatters.formatDa(this, ticket.totalSalesRevenue)

        // 4. Financial Summary
        view.findViewById<TextView>(R.id.tvTicketSumSales).text =
            Formatters.formatDa(this, ticket.totalSalesRevenue)
        view.findViewById<TextView>(R.id.tvTicketSumPurchases).text =
            "- " + Formatters.formatDa(this, ticket.servicePurchasesCost)
        view.findViewById<TextView>(R.id.tvTicketSumNetCash).text =
            Formatters.formatDa(this, ticket.netCashAfterServicePurchases)
        view.findViewById<TextView>(R.id.tvTicketSumGoods).text =
            "- " + Formatters.formatDa(this, ticket.initialGoodsCost)
        view.findViewById<TextView>(R.id.tvTicketSumExpenses).text =
            Formatters.formatDa(this, ticket.totalExpenses)

        val tvNetProfit = view.findViewById<TextView>(R.id.tvTicketSumNetProfit)
        tvNetProfit.text = Formatters.formatDa(this, ticket.netProfit)
        tvNetProfit.setTextColor(
            ContextCompat.getColor(
                this,
                if (ticket.netProfit < -0.01) R.color.accent_red else R.color.success_green
            )
        )

        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()

        view.findViewById<View>(R.id.btnExportSendPdf).setOnClickListener {
            exportAndSharePdf(ticket)
        }

        view.findViewById<View>(R.id.btnSavePdfDownloads).setOnClickListener {
            savePdfToDownloads(ticket)
        }

        view.findViewById<View>(R.id.btnCloseAndResetService).setOnClickListener {
            confirmStartNewService {
                dialog.dismiss()
            }
        }

        view.findViewById<View>(R.id.btnDismissTicket).setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun addTicketDetailRow(
        inflater: LayoutInflater,
        container: LinearLayout,
        title: String,
        subtitle: String,
        amount: String
    ) {
        val row = inflater.inflate(R.layout.item_ticket_detail_row, container, false)
        row.findViewById<TextView>(R.id.tvTicketRowTitle).text = title
        row.findViewById<TextView>(R.id.tvTicketRowSub).text = subtitle
        row.findViewById<TextView>(R.id.tvTicketRowAmount).text = amount
        container.addView(row)
    }

    private fun exportAndSharePdf(ticket: ServiceTicket) {
        try {
            val pdfFile = PdfTicketGenerator.generateTicketPdf(this, ticket)
            val pdfUri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                pdfFile
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.ticket_header_title))
                putExtra(Intent.EXTRA_STREAM, pdfUri)
                clipData = ClipData.newRawUri(pdfFile.name, pdfUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, getString(R.string.btn_export_send_pdf)).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(chooser)
        } catch (_: Exception) {
            Toast.makeText(this, R.string.msg_pdf_error, Toast.LENGTH_SHORT).show()
        }
    }

    private fun savePdfToDownloads(ticket: ServiceTicket) {
        try {
            val pdfFile = PdfTicketGenerator.generateTicketPdf(this, ticket)
            val fileName = pdfFile.name

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = contentResolver
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("MediaStore insert returned null")
                resolver.openOutputStream(itemUri)?.use { out ->
                    FileInputStream(pdfFile).use { input ->
                        input.copyTo(out)
                    }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                downloadsDir.mkdirs()
                val dest = File(downloadsDir, fileName)
                FileInputStream(pdfFile).use { input ->
                    FileOutputStream(dest).use { out ->
                        input.copyTo(out)
                    }
                }
            }

            Toast.makeText(
                this,
                getString(R.string.msg_pdf_saved_fmt, fileName),
                Toast.LENGTH_LONG
            ).show()
        } catch (_: Exception) {
            Toast.makeText(this, R.string.msg_pdf_error, Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmStartNewService(onResetComplete: (() -> Unit)?) {
        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_reset_service_title)
            .setMessage(R.string.dialog_reset_service_msg)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_confirm_reset) { _, _ ->
                db.resetForNewService()
                onResetComplete?.invoke()
                refreshPart3SalesUi()
                Toast.makeText(this, R.string.msg_new_service_started, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    // =========================================================================
    // UI HELPERS
    // =========================================================================

    private fun simpleTextWatcher(onAfterChanged: () -> Unit): TextWatcher {
        return object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                onAfterChanged()
            }
        }
    }

    private fun styleSegmentTab(tab: TextView, selected: Boolean) {
        if (selected) {
            tab.setBackgroundResource(R.drawable.bg_segment_selected)
            tab.setTextColor(ContextCompat.getColor(this, R.color.white))
        } else {
            tab.background = null
            tab.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        }
    }

    private fun styleOptionChip(chip: TextView, selected: Boolean) {
        if (selected) {
            chip.setBackgroundResource(R.drawable.bg_segment_selected)
            chip.setTextColor(ContextCompat.getColor(this, R.color.white))
        } else {
            chip.setBackgroundResource(R.drawable.bg_chip_unselected)
            chip.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        }
    }

    private fun styleBottomNavTab(tab: TextView, selected: Boolean) {
        if (selected) {
            tab.setBackgroundResource(R.drawable.bg_button_red)
            tab.setTextColor(ContextCompat.getColor(this, R.color.white))
        } else {
            tab.background = null
            tab.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        }
    }

    private fun hideKeyboard() {
        val focus = currentFocus ?: return
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(focus.windowToken, 0)
    }

    companion object {
        private const val PREFS_NAME = "fastfood_prefs"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_ACTIVE_PART = "active_part"
    }
}
