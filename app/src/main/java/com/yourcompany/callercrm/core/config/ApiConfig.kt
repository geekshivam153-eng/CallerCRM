package com.yourcompany.callercrm.core.config

import com.yourcompany.callercrm.BuildConfig

object ApiConfig {
    const val BASE_URL: String = BuildConfig.BASE_URL
    const val HEADER_AUTHORIZATION = "Authorization"
    const val HEADER_BRANCH_CODE = "X-Branch-Code"
    const val HEADER_DEVICE_ID = "X-Device-Id"
    const val HEADER_APP_VERSION = "X-App-Version"
    const val ERROR_CODE_SESSION_EXPIRED_06AM = "SESSION_EXPIRED_06AM"
    const val ERROR_CODE_DEVICE_REVOKED = "DEVICE_REVOKED"
    const val ERROR_CODE_BRANCH_MISMATCH = "BRANCH_ISOLATION_VIOLATION"
}
