package com.example.di

import android.content.Context
import com.example.util.OfflineMode
import com.example.data.ai.AiDealRiskAuditor
import com.example.data.ai.CommercialOcrScanner
import com.example.data.repository.AuthRepository
import com.example.data.repository.ClientNegotiationRepository
import com.example.data.repository.DealRepository
import com.example.data.repository.WorkspaceDraftStorage
import com.example.ui.viewmodel.BigDealViewModel

/**
 * Lightweight manual Dependency Injection container (no Hilt/KSP overhead).
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val authRepository: AuthRepository by lazy { if (OfflineMode.strict) AuthRepository() else AuthRepository(appContext) }
    val dealRepository: DealRepository by lazy {
        if (OfflineMode.strict) DealRepository.offline(appContext, OfflineMode.offlineOwner)
        else DealRepository(appContext)
    }
    val clientRepository: ClientNegotiationRepository by lazy { if (OfflineMode.strict) ClientNegotiationRepository() else ClientNegotiationRepository(appContext) }
    val aiRiskAuditor: AiDealRiskAuditor by lazy { AiDealRiskAuditor() }
    val commercialOcrScanner: CommercialOcrScanner by lazy { CommercialOcrScanner() }
    val workspaceDraftStorage: WorkspaceDraftStorage by lazy { WorkspaceDraftStorage(appContext) }

    fun createBigDealViewModel(): BigDealViewModel = BigDealViewModel(
        dealRepository = dealRepository,
        authRepository = authRepository,
        clientRepository = clientRepository,
        aiRiskAuditor = aiRiskAuditor,
        commercialOcrScanner = commercialOcrScanner,
        draftStorage = workspaceDraftStorage
    )
}
