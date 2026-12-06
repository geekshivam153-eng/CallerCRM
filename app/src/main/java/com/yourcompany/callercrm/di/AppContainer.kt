package com.yourcompany.callercrm.di

import android.content.Context
import com.yourcompany.callercrm.core.network.NetworkModule
import com.yourcompany.callercrm.core.security.SecureSessionStorage
import com.yourcompany.callercrm.core.session.SessionManager
import com.yourcompany.callercrm.data.repository.AuthRepositoryImpl
import com.yourcompany.callercrm.domain.repository.AuthRepository

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val json = NetworkModule.createJson()
    val secureSessionStorage = SecureSessionStorage(appContext)
    val sessionManager = SessionManager(secureSessionStorage)

    private val okHttpClient = NetworkModule.createOkHttpClient(
        storage = secureSessionStorage,
        sessionManager = sessionManager,
        json = json
    )

    val retrofit = NetworkModule.createRetrofit(okHttpClient, json)
    private val authApiService = NetworkModule.createAuthApi(retrofit)

    val authRepository: AuthRepository = AuthRepositoryImpl(
        authApi = authApiService,
        storage = secureSessionStorage,
        sessionManager = sessionManager,
        json = json
    )
}
