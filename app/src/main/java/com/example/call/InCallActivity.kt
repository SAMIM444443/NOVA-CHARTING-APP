package com.example.call

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapCalls
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.models.ActiveCarrierCall
import com.example.data.models.AudioRouteOption
import com.example.data.models.CarrierCallState
import com.example.telecom.TelecomBridge
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.components.NetworkQualityBadge
import com.example.ui.components.PulsingRingAvatar
import com.example.ui.theme.CallDeclineRed
import com.example.ui.theme.Emerald500
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NexusConnectTheme
import com.example.ui.theme.NexusThemeMode
import com.example.webrtc.WebRtcCallManager
import com.example.webrtc.WebRtcCallState
import com.example.webrtc.WebRtcPhase
import kotlinx.coroutines.delay
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

class InCallActivity : ComponentActivity() {

    private var isInPipMode by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        val webRtcManager = WebRtcCallManager.getInstance(this)
        val autoAccept = intent.getBooleanExtra(EXTRA_AUTO_ACCEPT, false)
        val callId = intent.getStringExtra(EXTRA_WEBRTC_CALL_ID) ?: ""
        if (autoAccept && callId.isNotBlank()) {
            webRtcManager.acceptIncomingCall(callId)
        }

        setContent {
            NexusConnectTheme(themeMode = NexusThemeMode.DARK) {
                val carrierCall by TelecomBridge.activeCall.collectAsStateWithLifecycle()
                val hasWaiting by TelecomBridge.hasWaitingCall.collectAsStateWithLifecycle()
                val webRtcState by webRtcManager.callState.collectAsStateWithLifecycle()

                LaunchedEffect(carrierCall, webRtcState.phase) {
                    if (carrierCall == null && webRtcState.phase == WebRtcPhase.IDLE) {
                        delay(300)
                        if (TelecomBridge.activeCall.value == null && webRtcManager.callState.value.phase == WebRtcPhase.IDLE) {
                            finish()
                        }
                    }
                }

                when {
                    webRtcState.phase != WebRtcPhase.IDLE -> {
                        WebRtcInCallScreen(
                            state = webRtcState,
                            isPip = isInPipMode,
                            webRtcManager = webRtcManager,
                            onEnterPip = { triggerPip() }
                        )
                    }
                    carrierCall != null -> {
                        CarrierInCallScreen(
                            call = carrierCall!!,
                            hasWaitingCall = hasWaiting
                        )
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Call ended", color = MaterialTheme.colorScheme.onBackground)
                        }
                    }
                }
            }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }

    private fun triggerPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(9, 16))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    companion object {
        const val EXTRA_CALL_MODE = "extra_call_mode"
        const val EXTRA_WEBRTC_CALL_ID = "extra_webrtc_call_id"
        const val EXTRA_AUTO_ACCEPT = "extra_auto_accept"
        const val MODE_CARRIER = "CARRIER"
        const val MODE_WEBRTC = "WEBRTC"
    }
}

@Composable
private fun CarrierInCallScreen(
    call: ActiveCarrierCall,
    hasWaitingCall: Boolean
) {
    var showDtmf by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableLongStateOf(0L) }

    LaunchedEffect(call.state, call.startTimeMillis) {
        while (call.state == CarrierCallState.ACTIVE || call.state == CarrierCallState.HOLDING) {
            elapsedSec = ((System.currentTimeMillis() - call.startTimeMillis) / 1000L).coerceAtLeast(0L)
            delay(1000)
        }
    }

    val statusText = when (call.state) {
        CarrierCallState.RINGING -> "Incoming SIM Call"
        CarrierCallState.DIALING -> "Calling via Carrier..."
        CarrierCallState.ACTIVE -> formatSeconds(elapsedSec)
        CarrierCallState.HOLDING -> "On Hold • ${formatSeconds(elapsedSec)}"
        CarrierCallState.DISCONNECTING, CarrierCallState.DISCONNECTED -> "Disconnecting..."
        CarrierCallState.IDLE -> ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF03140E), Color(0xFF060B09), Color(0xFF040605))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "HD Carrier Voice",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.height(22.dp))
                PulsingRingAvatar(
                    name = call.callerName ?: call.phoneNumber,
                    photoUrl = call.photoUri,
                    isPulsing = call.state == CarrierCallState.RINGING || call.state == CarrierCallState.DIALING
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = call.callerName ?: call.phoneNumber,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                if (!call.callerName.isNullOrBlank()) {
                    Text(
                        text = call.phoneNumber,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.7f),
                        fontFamily = JetBrainsMono
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.titleMedium,
                    color = Emerald500,
                    fontFamily = JetBrainsMono
                )
                if (!call.spamWarning.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = call.spamWarning,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            AnimatedVisibility(visible = showDtmf, enter = fadeIn(), exit = fadeOut()) {
                DtmfPadOverlay(onDigit = { TelecomBridge.playDtmf(it) })
            }

            if (call.state == CarrierCallState.RINGING) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RoundCallControl(
                        icon = Icons.Filled.CallEnd,
                        label = "Decline",
                        containerColor = CallDeclineRed,
                        contentColor = Color.White,
                        size = 72.dp,
                        tag = "carrier_reject_button",
                        onClick = { TelecomBridge.rejectOrEndCall() }
                    )
                    RoundCallControl(
                        icon = Icons.Filled.Call,
                        label = "Answer",
                        containerColor = Emerald500,
                        contentColor = Color.Black,
                        size = 72.dp,
                        tag = "carrier_answer_button",
                        onClick = { TelecomBridge.answerCall() }
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        RoundCallControl(
                            icon = if (call.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            label = if (call.muted) "Unmute" else "Mute",
                            active = call.muted,
                            tag = "carrier_mute_button",
                            onClick = { TelecomBridge.toggleMute() }
                        )
                        RoundCallControl(
                            icon = Icons.Filled.Dialpad,
                            label = "Keypad",
                            active = showDtmf,
                            tag = "carrier_dtmf_button",
                            onClick = { showDtmf = !showDtmf }
                        )
                        RoundCallControl(
                            icon = Icons.Filled.VolumeUp,
                            label = "Speaker",
                            active = call.audioRoute == AudioRouteOption.SPEAKER,
                            tag = "carrier_speaker_button",
                            onClick = {
                                val next = if (call.audioRoute == AudioRouteOption.SPEAKER) {
                                    AudioRouteOption.EARPIECE
                                } else {
                                    AudioRouteOption.SPEAKER
                                }
                                TelecomBridge.setAudioRoute(next)
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        RoundCallControl(
                            icon = if (call.state == CarrierCallState.HOLDING) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            label = if (call.state == CarrierCallState.HOLDING) "Resume" else "Hold",
                            active = call.state == CarrierCallState.HOLDING,
                            tag = "carrier_hold_button",
                            onClick = { TelecomBridge.toggleHold() }
                        )
                        if (call.bluetoothAvailable) {
                            RoundCallControl(
                                icon = Icons.Filled.BluetoothAudio,
                                label = "Bluetooth",
                                active = call.audioRoute == AudioRouteOption.BLUETOOTH,
                                tag = "carrier_bluetooth_button",
                                onClick = { TelecomBridge.setAudioRoute(AudioRouteOption.BLUETOOTH) }
                            )
                        }
                        if (hasWaitingCall) {
                            RoundCallControl(
                                icon = Icons.Filled.SwapCalls,
                                label = "Swap",
                                tag = "carrier_swap_button",
                                onClick = { TelecomBridge.swapWaitingCall() }
                            )
                        }
                    }
                    RoundCallControl(
                        icon = Icons.Filled.CallEnd,
                        label = "End",
                        containerColor = CallDeclineRed,
                        contentColor = Color.White,
                        size = 68.dp,
                        tag = "carrier_end_button",
                        onClick = { TelecomBridge.rejectOrEndCall() }
                    )
                }
            }
        }
    }
}

@Composable
private fun WebRtcInCallScreen(
    state: WebRtcCallState,
    isPip: Boolean,
    webRtcManager: WebRtcCallManager,
    onEnterPip: () -> Unit
) {
    var elapsedSec by remember { mutableLongStateOf(0L) }
    var localView by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    var remoteView by remember { mutableStateOf<SurfaceViewRenderer?>(null) }

    LaunchedEffect(state.phase, state.connectedAtMillis) {
        while (state.phase == WebRtcPhase.CONNECTED || state.phase == WebRtcPhase.RECONNECTING) {
            if (state.connectedAtMillis > 0L) {
                elapsedSec = ((System.currentTimeMillis() - state.connectedAtMillis) / 1000L).coerceAtLeast(0L)
            }
            delay(1000)
        }
    }

    DisposableEffect(state.isVideo) {
        onDispose {
            webRtcManager.detachRenderers()
        }
    }

    val statusText = when (state.phase) {
        WebRtcPhase.INCOMING_RINGING -> if (state.isVideo) "Incoming Nexus Video Call" else "Incoming Nexus Audio Call"
        WebRtcPhase.OUTGOING_RINGING -> "Ringing..."
        WebRtcPhase.CONNECTING -> "Connecting encrypted stream..."
        WebRtcPhase.CONNECTED -> formatSeconds(elapsedSec)
        WebRtcPhase.RECONNECTING -> "Reconnecting..."
        WebRtcPhase.ENDED, WebRtcPhase.IDLE -> "Ended"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF041711), Color(0xFF060A09)))
            )
    ) {
        if (state.isVideo && (state.phase == WebRtcPhase.CONNECTED || state.phase == WebRtcPhase.CONNECTING || state.phase == WebRtcPhase.OUTGOING_RINGING)) {
            AndroidView(
                factory = { ctx ->
                    SurfaceViewRenderer(ctx).apply {
                        setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                        remoteView = this
                        webRtcManager.attachRenderers(localView, this)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            if (!isPip && state.cameraEnabled) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceViewRenderer(ctx).apply {
                            setZOrderMediaOverlay(true)
                            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                            localView = this
                            webRtcManager.attachRenderers(this, remoteView)
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                        .size(width = 112.dp, height = 164.dp)
                        .clip(RoundedCornerShape(18.dp))
                )
            }
        }

        if (!isPip) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(22.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NetworkQualityBadge(state.networkQuality)
                    if (state.isVideo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        IconButton(onClick = onEnterPip) {
                            Icon(
                                Icons.Filled.PictureInPictureAlt,
                                contentDescription = "Picture in Picture",
                                tint = Color.White
                            )
                        }
                    }
                }

                if (!state.isVideo || state.phase == WebRtcPhase.INCOMING_RINGING || state.phase == WebRtcPhase.OUTGOING_RINGING) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PulsingRingAvatar(
                            name = state.peerName,
                            photoUrl = state.peerPhotoUrl,
                            isPulsing = state.phase == WebRtcPhase.INCOMING_RINGING || state.phase == WebRtcPhase.OUTGOING_RINGING
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = state.peerName,
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.titleMedium,
                            color = Emerald500,
                            fontFamily = JetBrainsMono
                        )
                        if (!state.isVideo) {
                            Spacer(Modifier.height(20.dp))
                            AudioWaveformVisualizer(
                                audioLevel = state.audioLevel,
                                isActive = state.phase == WebRtcPhase.CONNECTED && !state.muted,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                        }
                    }
                } else {
                    Text(
                        text = "${state.peerName} • $statusText",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontFamily = JetBrainsMono
                    )
                }

                if (state.phase == WebRtcPhase.INCOMING_RINGING) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        RoundCallControl(
                            icon = Icons.Filled.CallEnd,
                            label = "Decline",
                            containerColor = CallDeclineRed,
                            contentColor = Color.White,
                            size = 72.dp,
                            tag = "webrtc_reject_button",
                            onClick = { webRtcManager.rejectIncomingCall(state.callId) }
                        )
                        RoundCallControl(
                            icon = if (state.isVideo) Icons.Filled.Videocam else Icons.Filled.Call,
                            label = "Accept",
                            containerColor = Emerald500,
                            contentColor = Color.Black,
                            size = 72.dp,
                            tag = "webrtc_accept_button",
                            onClick = { webRtcManager.acceptIncomingCall(state.callId) }
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = Color.Black.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RoundCallControl(
                                icon = if (state.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                label = "Mute",
                                active = state.muted,
                                tag = "webrtc_mute_button",
                                onClick = { webRtcManager.toggleMute() }
                            )
                            if (state.isVideo) {
                                RoundCallControl(
                                    icon = if (state.cameraEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                                    label = "Video",
                                    active = !state.cameraEnabled,
                                    tag = "webrtc_camera_toggle",
                                    onClick = { webRtcManager.toggleCamera() }
                                )
                                RoundCallControl(
                                    icon = Icons.Filled.Cameraswitch,
                                    label = "Flip",
                                    tag = "webrtc_camera_switch",
                                    onClick = { webRtcManager.switchCamera() }
                                )
                            } else {
                                RoundCallControl(
                                    icon = Icons.Filled.VolumeUp,
                                    label = "Speaker",
                                    active = state.audioRoute == AudioRouteOption.SPEAKER,
                                    tag = "webrtc_speaker_button",
                                    onClick = {
                                        val next = if (state.audioRoute == AudioRouteOption.SPEAKER) {
                                            AudioRouteOption.EARPIECE
                                        } else {
                                            AudioRouteOption.SPEAKER
                                        }
                                        webRtcManager.setAudioRoute(next)
                                    }
                                )
                            }
                            RoundCallControl(
                                icon = Icons.Filled.CallEnd,
                                label = "End",
                                containerColor = CallDeclineRed,
                                contentColor = Color.White,
                                size = 60.dp,
                                tag = "webrtc_end_button",
                                onClick = { webRtcManager.endCall() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DtmfPadOverlay(onDigit: (Char) -> Unit) {
    val rows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
        listOf('*', '0', '#')
    )
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Black.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    row.forEach { d ->
                        Surface(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .clickable { onDigit(d) },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.12f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = d.toString(),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                    fontFamily = JetBrainsMono
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundCallControl(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    containerColor: Color = if (active) Color.White else Color.White.copy(alpha = 0.14f),
    contentColor: Color = if (active) Color.Black else Color.White,
    size: androidx.compose.ui.unit.Dp = 56.dp,
    tag: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .testTag(tag),
            shape = CircleShape,
            color = containerColor
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(26.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
    }
}

private fun formatSeconds(sec: Long): String {
    val m = sec / 60
    val s = sec % 60
    return "%02d:%02d".format(m, s)
}
