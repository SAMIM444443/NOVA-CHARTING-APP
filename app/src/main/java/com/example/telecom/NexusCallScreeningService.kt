package com.example.telecom

import android.provider.BlockedNumberContract
import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log

class NexusCallScreeningService : CallScreeningService() {
    override fun onScreenCall(callDetails: Call.Details) {
        val number = callDetails.handle?.schemeSpecificPart ?: ""
        val isBlocked = try {
            number.isNotBlank() &&
                BlockedNumberContract.canCurrentUserBlockNumbers(this) &&
                BlockedNumberContract.isBlocked(this, number)
        } catch (e: SecurityException) {
            Log.d("CallScreening", "Not default dialer for BlockedNumberContract: ${e.message}")
            false
        } catch (_: Exception) {
            false
        }

        val response = CallResponse.Builder()
            .setDisallowCall(isBlocked)
            .setRejectCall(isBlocked)
            .setSkipCallLog(false)
            .setSkipNotification(isBlocked)
            .build()

        respondToCall(callDetails, response)
    }
}
