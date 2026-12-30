package com.example.ui.viewmodel

import com.example.data.model.CargoCategory
import com.example.data.model.CountryTradeProfile
import com.example.data.model.LandedCostResult
import com.example.data.model.MarginMarkupState
import com.example.domain.calculator.LandedCostCalculator
import com.example.domain.calculator.MarginMarkupSolver
import com.example.domain.calculator.PriceWaterfallEngine
import com.example.domain.calculator.PriceWaterfallResult
import com.example.domain.calculator.PromoBreakEvenEngine
import com.example.domain.calculator.PromoBreakEvenResult
import com.example.util.toCleanDouble
import com.example.util.toCleanInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Controller for FOB/Landed Cost, Margin/Markup Solver, Retail Price Waterfall,
 * and Promo Break-Even modeling.
 */
class PricingMarginController(
    private val session: DealSessionState
) {
    // Landed Cost Matrix
    val selectedCategory = MutableStateFlow(CargoCategory.INDUSTRIAL)
    val selectedCountry = MutableStateFlow(LandedCostCalculator.COUNTRY_PROFILES[0])
    val fobPriceInput = MutableStateFlow("")
    val targetLandedCostInput = MutableStateFlow("")
    val expressCoeffInput = MutableStateFlow("")
    val isLandedReverseMode = MutableStateFlow(false)

    val customLogisticsPct = MutableStateFlow("")
    val customDutyPct = MutableStateFlow("")
    val customVatPct = MutableStateFlow("")
    val recoverableVatPct = MutableStateFlow("0")
    val customBrokerPct = MutableStateFlow("")

    private val _landedCostResult = MutableStateFlow(
        LandedCostCalculator.calculateDirect(
            fobPrice = 0.0,
            coefficient = 1.0,
            logisticsPct = 0.0,
            dutyPct = 0.0,
            vatPct = 0.0,
            brokerFeesPct = 0.0
        )
    )
    val landedCostResult: StateFlow<LandedCostResult> = _landedCostResult.asStateFlow()

    // Margin & Markup
    val marginCostInput = MutableStateFlow("")
    val marginPriceInput = MutableStateFlow("")
    private val _marginState = MutableStateFlow(
        MarginMarkupSolver.fromCostAndPrice(0.0, 0.0)
    )
    val marginState: StateFlow<MarginMarkupState> = _marginState.asStateFlow()

    // Price Waterfall
    val waterfallRsp = MutableStateFlow("")
    val waterfallVat = MutableStateFlow("")
    val waterfallRetailerMargin = MutableStateFlow("")
    val waterfallFrontDiscount = MutableStateFlow("")
    val waterfallBackBonus = MutableStateFlow("")
    val waterfallLogistics = MutableStateFlow("")
    val waterfallCogs = MutableStateFlow("")

    private val _waterfallResult = MutableStateFlow(
        PriceWaterfallEngine.calculate(
            shelfRspWithVat = 0.0,
            vatRatePct = 0.0,
            retailerMarginPct = 0.0,
            frontDiscountPct = 0.0,
            backBonusPct = 0.0,
            logisticsCostPerUnit = 0.0,
            supplierCogs = 0.0
        )
    )
    val waterfallResult: StateFlow<PriceWaterfallResult> = _waterfallResult.asStateFlow()

    // Promo Break-Even
    val promoBasePrice = MutableStateFlow("")
    val promoUnitCost = MutableStateFlow("")
    val promoDiscountPct = MutableStateFlow("")
    val promoBaseVolume = MutableStateFlow("")
    val promoSimulatedLift = MutableStateFlow("")

    private val _promoResult = MutableStateFlow(
        PromoBreakEvenEngine.calculate(
            regularPrice = 0.0,
            unitCost = 0.0,
            promoDiscountPct = 0.0,
            baseVolume = 0,
            simulatedVolumeLiftPct = 0.0
        )
    )
    val promoResult: StateFlow<PromoBreakEvenResult> = _promoResult.asStateFlow()

    fun updateLandedCostCalculations() {
        val fob = fobPriceInput.value.toCleanDouble() ?: 0.0
        val targetLanded = targetLandedCostInput.value.toCleanDouble() ?: 0.0
        val coeff = expressCoeffInput.value.toCleanDouble() ?: 1.0

        val logPct = customLogisticsPct.value.toCleanDouble() ?: 0.0
        val dutyPct = customDutyPct.value.toCleanDouble() ?: 0.0
        val vatPct = customVatPct.value.toCleanDouble() ?: 0.0
        val brokerPct = customBrokerPct.value.toCleanDouble() ?: 0.0

        if (isLandedReverseMode.value) {
            val result = LandedCostCalculator.calculateReverse(
                targetLandedCost = targetLanded,
                coefficient = coeff,
                logisticsPct = logPct,
                dutyPct = dutyPct,
                vatPct = vatPct,
                brokerFeesPct = brokerPct,
                recoverableVatPct = recoverableVatPct.value.toCleanDouble()?.takeIf { it in 0.0..100.0 } ?: 0.0
            )
            _landedCostResult.value = result
            fobPriceInput.value = if (result.fobPrice <= 0.0 && targetLandedCostInput.value.isBlank()) {
                ""
            } else {
                session.formatCleanNum(result.fobPrice)
            }
        } else {
            val result = LandedCostCalculator.calculateDirect(
                fobPrice = fob,
                coefficient = coeff,
                logisticsPct = logPct,
                dutyPct = dutyPct,
                vatPct = vatPct,
                brokerFeesPct = brokerPct,
                recoverableVatPct = recoverableVatPct.value.toCleanDouble()?.takeIf { it in 0.0..100.0 } ?: 0.0
            )
            _landedCostResult.value = result
            targetLandedCostInput.value = if (result.landedCost <= 0.0 && fobPriceInput.value.isBlank()) {
                ""
            } else {
                session.formatCleanNum(result.landedCost)
            }
        }
    }

    fun setLandedReverseMode(reverse: Boolean) {
        isLandedReverseMode.value = reverse
        updateLandedCostCalculations()
    }

    fun applyCargoCategory(category: CargoCategory) {
        selectedCategory.value = category
        if (category != CargoCategory.CUSTOM) {
            expressCoeffInput.value = category.defaultCoeff.toString()
            customLogisticsPct.value = category.avgLogisticsPct.toString()
            customDutyPct.value = category.avgDutyPct.toString()
        }
        updateLandedCostCalculations()
    }

    fun applyCountryTradeProfile(country: CountryTradeProfile) {
        selectedCountry.value = country
        recoverableVatPct.value = "0"
        customVatPct.value = country.defaultVatPct.toString()
        customDutyPct.value = country.defaultDutyPct.toString()
        customLogisticsPct.value = country.defaultLogisticsPct.toString()
        customBrokerPct.value = country.defaultBrokerFeesPct.toString()
        recalculateCustomCoefficient()
    }

    fun recalculateCustomCoefficient() {
        val logPct = customLogisticsPct.value.toCleanDouble() ?: 0.0
        val dutyPct = customDutyPct.value.toCleanDouble() ?: 0.0
        val vatPct = customVatPct.value.toCleanDouble() ?: 0.0
        val brokerPct = customBrokerPct.value.toCleanDouble() ?: 0.0
        val computedCoeff = LandedCostCalculator.buildCoefficientFromComponents(
            logisticsPct = logPct,
            dutyPct = dutyPct,
            vatPct = vatPct,
            brokerFeesPct = brokerPct
        )
        expressCoeffInput.value = session.formatCleanNum(computedCoeff)
        updateLandedCostCalculations()
    }

    fun calibrateCoefficientFromPrices() {
        val fob = fobPriceInput.value.toCleanDouble() ?: 0.0
        val landed = targetLandedCostInput.value.toCleanDouble() ?: 0.0
        val calibrated = LandedCostCalculator.calibrateCoefficient(fob, landed)
        expressCoeffInput.value = session.formatCleanNum(calibrated)
        selectedCategory.value = CargoCategory.CUSTOM
        updateLandedCostCalculations()
        session.emitLocalized(
            "Calibrated Express Multiplier: $calibrated",
            "Вычислен экспресс-коэффициент: $calibrated"
        )
    }

    fun transferLandedCostToMarginSolver() {
        applyFobLandedCostToMargin(_landedCostResult.value.inventoryCost)
    }

    fun applyFobLandedCostToMargin(landedCost: Double) {
        marginCostInput.value = session.formatCleanNum(landedCost)
        val currentPrice = marginPriceInput.value.toCleanDouble() ?: 0.0
        if (currentPrice <= landedCost) {
            val presetPrice = MarginMarkupSolver.fromCostAndMargin(landedCost, 35.0).sellingPrice
            marginPriceInput.value = session.formatCleanNum(presetPrice)
        }
        onMarginCostOrPriceChanged()
        session.emitLocalized(
            "Landed cost ${session.formatCurrency(landedCost)} applied from FOB",
            "Себестоимость ${session.formatCurrency(landedCost)} применена из FOB"
        )
    }

    fun onMarginCostOrPriceChanged(newCost: String? = null, newPrice: String? = null) {
        newCost?.let { marginCostInput.value = it }
        newPrice?.let { marginPriceInput.value = it }
        val cost = marginCostInput.value.toCleanDouble() ?: 0.0
        val price = marginPriceInput.value.toCleanDouble() ?: 0.0
        _marginState.value = MarginMarkupSolver.fromCostAndPrice(cost, price)
    }

    fun applyMarginPercentPreset(marginPct: Double, notify: Boolean = true) {
        val cost = marginCostInput.value.toCleanDouble() ?: 0.0
        _marginState.value = try {
            MarginMarkupSolver.fromCostAndMargin(cost, marginPct)
        } catch (_: IllegalArgumentException) {
            if (notify) session.emitLocalized("Invalid pricing target", "Недопустимое значение для расчёта цены")
            return
        }
        val sp = _marginState.value.sellingPrice
        marginPriceInput.value = session.formatCleanNum(sp)
        if (notify) session.emitLocalized(
            "Target margin ${session.formatCleanNum(marginPct)}% applied (Selling Price: ${session.formatCurrency(sp)})",
            "Установлена целевая маржа ${session.formatCleanNum(marginPct)}% (Цена продажи: ${session.formatCurrency(sp)})"
        )
    }

    fun applyMarkupPercentPreset(markupPct: Double, notify: Boolean = true) {
        val cost = marginCostInput.value.toCleanDouble() ?: 0.0
        _marginState.value = try {
            MarginMarkupSolver.fromCostAndMarkup(cost, markupPct)
        } catch (_: IllegalArgumentException) {
            if (notify) session.emitLocalized("Invalid pricing target", "Недопустимое значение для расчёта цены")
            return
        }
        val sp = _marginState.value.sellingPrice
        marginPriceInput.value = session.formatCleanNum(sp)
        if (notify) session.emitLocalized(
            "Target markup ${session.formatCleanNum(markupPct)}% applied (Selling Price: ${session.formatCurrency(sp)})",
            "Установлена целевая наценка ${session.formatCleanNum(markupPct)}% (Цена продажи: ${session.formatCurrency(sp)})"
        )
    }

    fun updateWaterfallCalculations() {
        val rsp = waterfallRsp.value.toCleanDouble() ?: 0.0
        val vat = waterfallVat.value.toCleanDouble() ?: 0.0
        val retMargin = waterfallRetailerMargin.value.toCleanDouble() ?: 0.0
        val frontDisc = waterfallFrontDiscount.value.toCleanDouble() ?: 0.0
        val backBonus = waterfallBackBonus.value.toCleanDouble() ?: 0.0
        val logistics = waterfallLogistics.value.toCleanDouble() ?: 0.0
        val cogs = waterfallCogs.value.toCleanDouble() ?: 0.0

        _waterfallResult.value = PriceWaterfallEngine.calculate(
            shelfRspWithVat = rsp,
            vatRatePct = vat,
            retailerMarginPct = retMargin,
            frontDiscountPct = frontDisc,
            backBonusPct = backBonus,
            logisticsCostPerUnit = logistics,
            supplierCogs = cogs
        )
    }

    fun importCogsFromLandedCost() {
        val landed = _landedCostResult.value.inventoryCost
        waterfallCogs.value = if (landed > 0.0) session.formatCleanNum(landed) else ""
        updateWaterfallCalculations()
        session.emitLocalized(
            "COGS updated from Landed Cost: ${session.formatCurrency(landed)}",
            "Себестоимость COGS обновлена из Landed Cost: ${session.formatCurrency(landed)}"
        )
    }

    fun updatePromoCalculations() {
        val price = promoBasePrice.value.toCleanDouble() ?: 0.0
        val cost = promoUnitCost.value.toCleanDouble() ?: 0.0
        val disc = promoDiscountPct.value.toCleanDouble() ?: 0.0
        val vol = promoBaseVolume.value.toCleanInt() ?: 0
        val simLift = promoSimulatedLift.value.toCleanDouble() ?: 0.0

        _promoResult.value = PromoBreakEvenEngine.calculate(
            regularPrice = price,
            unitCost = cost,
            promoDiscountPct = disc,
            baseVolume = vol,
            simulatedVolumeLiftPct = simLift
        )
    }

    fun importPromoFromWaterfall() {
        val net = _waterfallResult.value.netNetPrice
        val cogs = _waterfallResult.value.supplierCogs
        promoBasePrice.value = if (net > 0.0) session.formatCleanNum(net) else ""
        promoUnitCost.value = if (cogs > 0.0) session.formatCleanNum(cogs) else ""
        updatePromoCalculations()
        session.emitLocalized(
            "Promo data loaded from Price Waterfall (Price: ${session.formatCurrency(net)}, Cost: ${session.formatCurrency(cogs)})",
            "Данные для промо загружены из Водопада цен (Цена: ${session.formatCurrency(net)}, Себестоимость: ${session.formatCurrency(cogs)})"
        )
    }
}
