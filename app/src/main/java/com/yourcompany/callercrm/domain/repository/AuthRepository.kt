package com.yourcompany.callercrm.domain.repository

import com.yourcompany.callercrm.domain.model.CallerSession

interface AuthRepository {
    suspend fun login(
        identifier: String,
        password: String,
        branchCode: String
    ): Result<CallerSession>

    suspend fun validateSessionWithServer(): Result<CallerSession>

    suspend fun logout()
}
