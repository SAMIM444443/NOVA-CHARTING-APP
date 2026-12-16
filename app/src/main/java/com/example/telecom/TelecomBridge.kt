package com.example.telecom

import android.bluetooth.BluetoothDevice
import android.net.Uri
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.InCallService
import android.telecom.VideoProfile
import com.example.data.models.ActiveCarrierCall
import com.example.data.models.AudioRouteOption
import com.example.data.models.CarrierCallState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Live state bridge connecting Android Telecom InCallService with Jetpack Compose / InCallActivity.
 */
object TelecomBridge {
    private var serviceRef: WeakReference<InCallService>? = null
    private var currentCall: Call? = null
    private val callList = mutableListOf<Call>()

    private val _activeCall = MutableStateFlow<ActiveCarrierCall?>(null)
    val activeCall: StateFlow<ActiveCarrierCall?> = _activeCall.asStateFlow()

    private val _hasWaitingCall = MutableStateFlow(false)
    val hasWaitingCall: StateFlow<Boolean> = _hasWaitingCall.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    private val _audioRoute = MutableStateFlow(AudioRouteOption.EARPIECE)
    private val _bluetoothAvailable = MutableStateFlow(false)

    private var cachedCallerName: String? = null
    private var cachedPhotoUri: String? = null
    private var cachedSpamWarning: String? = null
    private var callConnectedMillis: Long = 0L

    fun attachService(service: InCallService) {
        serviceRef = WeakReference(service)
    }

    fun detachService() {
        serviceRef = null
        currentCall = null
        callList.clear()
        _activeCall.value = null
        _hasWaitingCall.value = false
    }

    fun onCallAdded(call: Call, callerName: String?, photoUri: String?, spamWarning: String?) {
        if (!callList.contains(call)) {
            callList.add(call)
        }
        if (currentCall == null || call.details.state == Call.STATE_RINGING || call.details.state == Call.STATE_DIALING) {
            currentCall = call
            cachedCallerName = callerName
            cachedPhotoUri = photoUri
            cachedSpamWarning = spamWarning
            callConnectedMillis = 0L
        }
        _hasWaitingCall.value = callList.size > 1
        publishState()
    }

    fun onCallStateChanged(call: Call, newState: Int) {
        if (call == currentCall) {
            if (newState == Call.STATE_ACTIVE && callConnectedMillis == 0L) {
                callConnectedMillis = System.currentTimeMillis()
            }
            publishState()
        }
    }

    fun onCallRemoved(call: Call) {
        callList.remove(call)
        if (call == currentCall) {
            currentCall = callList.firstOrNull()
            callConnectedMillis = if (currentCall?.details?.state == Call.STATE_ACTIVE) System.currentTimeMillis() else 0L
        }
        _hasWaitingCall.value = callList.size > 1
        publishState()
    }

    @Suppress("DEPRECATION")
    fun onAudioStateChanged(audioState: CallAudioState) {
        _isMuted.value = audioState.isMuted
        _bluetoothAvailable.value = (audioState.supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH) != 0
        _audioRoute.value = when {
            audioState.route == CallAudioState.ROUTE_BLUETOOTH -> AudioRouteOption.BLUETOOTH
            audioState.route == CallAudioState.ROUTE_SPEAKER -> AudioRouteOption.SPEAKER
            else -> AudioRouteOption.EARPIECE
        }
        publishState()
    }

    fun answerCall() {
        currentCall?.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    fun rejectOrEndCall() {
        val call = currentCall ?: return
        if (call.details.state == Call.STATE_RINGING) {
            call.reject(false, null)
        } else {
            call.disconnect()
        }
    }

    fun toggleHold() {
        val call = currentCall ?: return
        if (call.details.state == Call.STATE_HOLDING) {
            call.unhold()
        } else if (call.details.state == Call.STATE_ACTIVE) {
            call.hold()
        }
    }

    fun swapWaitingCall() {
        if (callList.size < 2) return
        val next = callList.firstOrNull { it != currentCall } ?: return
        currentCall?.hold()
        if (next.details.state == Call.STATE_RINGING) {
            next.answer(VideoProfile.STATE_AUDIO_ONLY)
        } else if (next.details.state == Call.STATE_HOLDING) {
            next.unhold()
        }
        currentCall = next
        publishState()
    }

    fun toggleMute() {
        val nextMute = !_isMuted.value
        _isMuted.value = nextMute
        serviceRef?.get()?.setMuted(nextMute)
        publishState()
    }

    @Suppress("DEPRECATION")
    fun setAudioRoute(route: AudioRouteOption) {
        val service = serviceRef?.get() ?: return
        val telecomRoute = when (route) {
            AudioRouteOption.EARPIECE -> CallAudioState.ROUTE_EARPIECE
            AudioRouteOption.SPEAKER -> CallAudioState.ROUTE_SPEAKER
            AudioRouteOption.BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
        }
        service.setAudioRoute(telecomRoute)
        _audioRoute.value = route
        publishState()
    }

    fun playDtmf(digit: Char) {
        val call = currentCall ?: return
        call.playDtmfTone(digit)
        call.stopDtmfTone()
    }

    private fun publishState() {
        val call = currentCall
        if (call == null) {
            _activeCall.value = null
            return
        }
        val handle: Uri? = call.details.handle
        val number = handle?.schemeSpecificPart ?: call.details.callerDisplayName ?: "Unknown"
        val mappedState = when (call.details.state) {
            Call.STATE_DIALING, Call.STATE_CONNECTING -> CarrierCallState.DIALING
            Call.STATE_RINGING -> CarrierCallState.RINGING
            Call.STATE_ACTIVE -> CarrierCallState.ACTIVE
            Call.STATE_HOLDING -> CarrierCallState.HOLDING
            Call.STATE_DISCONNECTING -> CarrierCallState.DISCONNECTING
            Call.STATE_DISCONNECTED -> CarrierCallState.DISCONNECTED
            else -> CarrierCallState.DIALING
        }
        val canHold = (call.details.callCapabilities and Call.Details.CAPABILITY_HOLD) != 0
        val incoming = call.details.callDirection == Call.Details.DIRECTION_INCOMING ||
            mappedState == CarrierCallState.RINGING

        val callId = "${number}_${call.details.creationTimeMillis}"
        _activeCall.value = ActiveCarrierCall(
            callId = callId,
            phoneNumber = number,
            callerName = cachedCallerName ?: call.details.callerDisplayName,
            photoUri = cachedPhotoUri,
            state = mappedState,
            incoming = incoming,
            startTimeMillis = if (callConnectedMillis > 0L) callConnectedMillis else System.currentTimeMillis(),
            muted = _isMuted.value,
            audioRoute = _audioRoute.value,
            canHold = canHold,
            bluetoothAvailable = _bluetoothAvailable.value,
            spamWarning = cachedSpamWarning
        )
    }
}
