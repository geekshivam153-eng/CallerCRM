package com.yourcompany.callercrm.core.network

import com.yourcompany.callercrm.BuildConfig
import com.yourcompany.callercrm.core.config.ApiConfig
import com.yourcompany.callercrm.core.security.SessionStorage
import okhttp3.Interceptor
import okhttp3.Response

class AuthBranchInterceptor(
    private val storage: SessionStorage
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val builder = original.newBuilder()
            .header(ApiConfig.HEADER_DEVICE_ID, storage.getOrCreateDeviceId())
            .header(ApiConfig.HEADER_APP_VERSION, BuildConfig.VERSION_NAME)

        val token = storage.getAccessToken()
        if (!token.isNullOrBlank() && original.header(ApiConfig.HEADER_AUTHORIZATION) == null) {
            builder.header(ApiConfig.HEADER_AUTHORIZATION, "Bearer $token")
        }

        val branchCode = storage.getBranchCode()
        if (!branchCode.isNullOrBlank() && original.header(ApiConfig.HEADER_BRANCH_CODE) == null) {
            builder.header(ApiConfig.HEADER_BRANCH_CODE, branchCode)
        }

        return chain.proceed(builder.build())
    }
}
