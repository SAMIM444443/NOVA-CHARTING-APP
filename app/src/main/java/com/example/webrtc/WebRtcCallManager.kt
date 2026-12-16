package com.example.webrtc

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.firebase.NexusFirebaseRepository
import com.example.data.models.AudioRouteOption
import com.example.media.NexusSoundEffects
import com.example.notifications.NotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.UUID
import kotlin.random.Random

enum class WebRtcPhase {
    IDLE,
    OUTGOING_RINGING,
    INCOMING_RINGING,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ENDED
}

enum class NetworkQuality {
    EXCELLENT,
    GOOD,
    POOR
}

data class WebRtcCallState(
    val callId: String = "",
    val peerUid: String = "",
    val peerName: String = "",
    val peerPhotoUrl: String = "",
    val isVideo: Boolean = false,
    val isGroup: Boolean = false,
    val incoming: Boolean = false,
    val phase: WebRtcPhase = WebRtcPhase.IDLE,
    val connectedAtMillis: Long = 0L,
    val muted: Boolean = false,
    val cameraEnabled: Boolean = true,
    val frontCamera: Boolean = true,
    val audioRoute: AudioRouteOption = AudioRouteOption.EARPIECE,
    val networkQuality: NetworkQuality = NetworkQuality.EXCELLENT,
    val audioLevel: Float = 0f,
    val errorMessage: String? = null
)

data class TurnServerConfig(
    val url: String = "",
    val username: String = "",
    val credential: String = ""
)

class WebRtcCallManager private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val rtdb = FirebaseDatabase.getInstance()
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _callState = MutableStateFlow(WebRtcCallState())
    val callState: StateFlow<WebRtcCallState> = _callState.asStateFlow()

    val eglBase: EglBase by lazy { EglBase.create() }
    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null

    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var remoteVideoTrack: VideoTrack? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null

    private var localRenderer: SurfaceViewRenderer? = null
    private var remoteRenderer: SurfaceViewRenderer? = null

    private var incomingListener: ChildEventListener? = null
    private var listeningUid: String? = null
    private var callListener: ValueEventListener? = null
    private var iceListener: ChildEventListener? = null
    private var activeCallId: String? = null
    private var remoteSdpSet = false
    private val pendingIceCandidates = mutableListOf<IceCandidate>()
    private var statsJob: Job? = null
    private var turnConfig: TurnServerConfig = TurnServerConfig()
    private var audioFocusRequest: AudioFocusRequest? = null

    fun setTurnServerConfig(config: TurnServerConfig) {
        turnConfig = config
    }

    fun startListeningForIncomingCalls(uid: String) {
        if (listeningUid == uid && incomingListener != null) return
        stopListeningForIncomingCalls()
        listeningUid = uid

        val ref = rtdb.getReference("incomingCalls/$uid")
        val listener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                val callId = snapshot.key ?: return
                val status = snapshot.child("status").getValue(String::class.java) ?: "RINGING"
                if (status != "RINGING") return
                if (_callState.value.phase != WebRtcPhase.IDLE && _callState.value.phase != WebRtcPhase.ENDED) return

                val callerUid = snapshot.child("callerUid").getValue(String::class.java) ?: return
                if (callerUid == uid) return
                val callerName = snapshot.child("callerName").getValue(String::class.java) ?: "Nexus User"
                val callerPhoto = snapshot.child("callerPhoto").getValue(String::class.java) ?: ""
                val isVideo = snapshot.child("callType").getValue(String::class.java) == "VIDEO"
                val isGroup = snapshot.child("isGroup").getValue(Boolean::class.java) ?: false

                activeCallId = callId
                _callState.value = WebRtcCallState(
                    callId = callId,
                    peerUid = callerUid,
                    peerName = callerName,
                    peerPhotoUrl = callerPhoto,
                    isVideo = isVideo,
                    isGroup = isGroup,
                    incoming = true,
                    phase = WebRtcPhase.INCOMING_RINGING,
                    cameraEnabled = isVideo,
                    audioRoute = if (isVideo) AudioRouteOption.SPEAKER else AudioRouteOption.EARPIECE
                )
                observeCallRoom(callId, isCaller = false)
                NexusSoundEffects.startIncomingRingtone(appContext)
                NotificationHelper.showIncomingWebRtcCallNotification(appContext, callId, callerName, isVideo)
            }

            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {
                val status = snapshot.child("status").getValue(String::class.java) ?: return
                val callId = snapshot.key ?: return
                if (callId == activeCallId && (status == "ENDED" || status == "REJECTED" || status == "MISSED")) {
                    NotificationHelper.cancelWebRtcCallNotification(appContext)
                    cleanupCall(saveLog = true, direction = "MISSED")
                }
            }

            override fun onChildRemoved(snapshot: DataSnapshot) {
                val callId = snapshot.key ?: return
                if (callId == activeCallId && _callState.value.phase == WebRtcPhase.INCOMING_RINGING) {
                    NotificationHelper.cancelWebRtcCallNotification(appContext)
                    cleanupCall(saveLog = false, direction = "MISSED")
                }
            }

            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
            override fun onCancelled(error: DatabaseError) {}
        }
        incomingListener = listener
        ref.addChildEventListener(listener)
    }

    fun stopListeningForIncomingCalls() {
        val uid = listeningUid
        val listener = incomingListener
        if (uid != null && listener != null) {
            rtdb.getReference("incomingCalls/$uid").removeEventListener(listener)
        }
        listeningUid = null
        incomingListener = null
    }

    fun startOutgoingCall(
        peerUid: String,
        peerName: String,
        peerPhotoUrl: String,
        isVideo: Boolean,
        isGroup: Boolean = false
    ): String? {
        val currentUser = Firebase.auth.currentUser ?: return null
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _callState.value = WebRtcCallState(errorMessage = "Microphone permission is required for Internet calling.")
            return null
        }

        val callId = "call_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        activeCallId = callId
        remoteSdpSet = false
        pendingIceCandidates.clear()

        _callState.value = WebRtcCallState(
            callId = callId,
            peerUid = peerUid,
            peerName = peerName,
            peerPhotoUrl = peerPhotoUrl,
            isVideo = isVideo,
            isGroup = isGroup,
            incoming = false,
            phase = WebRtcPhase.OUTGOING_RINGING,
            cameraEnabled = isVideo,
            audioRoute = if (isVideo) AudioRouteOption.SPEAKER else AudioRouteOption.EARPIECE
        )

        startForegroundService(isVideo)
        configureAudioForCall(if (isVideo) AudioRouteOption.SPEAKER else AudioRouteOption.EARPIECE)
        NexusSoundEffects.startOutgoingRingback()
        ensureFactoryInitialized()
        createPeerConnectionAndTracks(callId, isVideo, currentUser.uid)

        val callRoom = mapOf(
            "callId" to callId,
            "callerUid" to currentUser.uid,
            "callerName" to (currentUser.displayName ?: "Nexus User"),
            "calleeUid" to peerUid,
            "participantUids" to mapOf(currentUser.uid to true, peerUid to true),
            "callType" to if (isVideo) "VIDEO" else "AUDIO",
            "isGroup" to isGroup,
            "status" to "RINGING",
            "createdAt" to ServerValue.TIMESTAMP
        )
        rtdb.getReference("calls/$callId").setValue(callRoom)

        val invitePayload = mapOf(
            "callId" to callId,
            "callerUid" to currentUser.uid,
            "callerName" to (currentUser.displayName ?: "Nexus User"),
            "callerPhoto" to (currentUser.photoUrl?.toString() ?: ""),
            "callType" to if (isVideo) "VIDEO" else "AUDIO",
            "isGroup" to isGroup,
            "status" to "RINGING",
            "createdAt" to ServerValue.TIMESTAMP
        )
        rtdb.getReference("incomingCalls/$peerUid/$callId").setValue(invitePayload)

        observeCallRoom(callId, isCaller = true)
        observeRemoteIceCandidates(callId, peerUid)
        createAndSendOffer(callId)
        return callId
    }

    fun acceptIncomingCall(callId: String) {
        val currentUser = Firebase.auth.currentUser ?: return
        val state = _callState.value
        NexusSoundEffects.stopAllCallAudio()
        NotificationHelper.cancelWebRtcCallNotification(appContext)
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _callState.value = state.copy(errorMessage = "Microphone permission required to answer.")
            return
        }

        activeCallId = callId
        remoteSdpSet = false
        pendingIceCandidates.clear()
        _callState.value = state.copy(phase = WebRtcPhase.CONNECTING)

        startForegroundService(state.isVideo)
        configureAudioForCall(state.audioRoute)
        ensureFactoryInitialized()
        createPeerConnectionAndTracks(callId, state.isVideo, currentUser.uid)
        observeCallRoom(callId, isCaller = false)
        observeRemoteIceCandidates(callId, state.peerUid)

        rtdb.getReference("calls/$callId").get().addOnSuccessListener { snap ->
            val offerSdp = snap.child("offer/sdp").getValue(String::class.java)
            if (!offerSdp.isNullOrBlank()) {
                val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
                peerConnection?.setRemoteDescription(SimpleSdpObserver {
                    remoteSdpSet = true
                    flushPendingIceCandidates()
                    createAndSendAnswer(callId)
                }, remoteDesc)
            }
        }
        rtdb.getReference("calls/$callId/status").setValue("CONNECTING")
        rtdb.getReference("incomingCalls/${currentUser.uid}/$callId/status").setValue("CONNECTED")
    }

    fun rejectIncomingCall(callId: String) {
        val uid = Firebase.auth.currentUser?.uid
        NotificationHelper.cancelWebRtcCallNotification(appContext)
        rtdb.getReference("calls/$callId/status").setValue("REJECTED")
        if (uid != null) {
            rtdb.getReference("incomingCalls/$uid/$callId/status").setValue("REJECTED")
            rtdb.getReference("incomingCalls/$uid/$callId").removeValue()
        }
        cleanupCall(saveLog = true, direction = "MISSED")
    }

    fun endCall() {
        val callId = activeCallId ?: _callState.value.callId
        val peerUid = _callState.value.peerUid
        val myUid = Firebase.auth.currentUser?.uid
        if (callId.isNotBlank()) {
            rtdb.getReference("calls/$callId/status").setValue("ENDED")
            if (peerUid.isNotBlank()) {
                rtdb.getReference("incomingCalls/$peerUid/$callId/status").setValue("ENDED")
                rtdb.getReference("incomingCalls/$peerUid/$callId").removeValue()
            }
            if (myUid != null) {
                rtdb.getReference("incomingCalls/$myUid/$callId").removeValue()
            }
        }
        NotificationHelper.cancelWebRtcCallNotification(appContext)
        val dir = if (_callState.value.incoming) "INCOMING" else "OUTGOING"
        cleanupCall(saveLog = true, direction = dir)
    }

    fun toggleMute() {
        val next = !_callState.value.muted
        localAudioTrack?.setEnabled(!next)
        _callState.value = _callState.value.copy(muted = next)
    }

    fun toggleCamera() {
        val next = !_callState.value.cameraEnabled
        localVideoTrack?.setEnabled(next)
        _callState.value = _callState.value.copy(cameraEnabled = next)
    }

    fun switchCamera() {
        val capturer = videoCapturer ?: return
        capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFrontCamera: Boolean) {
                _callState.value = _callState.value.copy(frontCamera = isFrontCamera)
            }

            override fun onCameraSwitchError(errorDescription: String?) {
                Log.w(TAG, "Switch camera failed: $errorDescription")
            }
        })
    }

    fun setAudioRoute(route: AudioRouteOption) {
        configureAudioForCall(route)
        _callState.value = _callState.value.copy(audioRoute = route)
    }

    fun attachRenderers(local: SurfaceViewRenderer?, remote: SurfaceViewRenderer?) {
        localRenderer = local
        remoteRenderer = remote
        local?.let { renderer ->
            try {
                renderer.init(eglBase.eglBaseContext, null)
                renderer.setMirror(_callState.value.frontCamera)
                renderer.setEnableHardwareScaler(true)
                localVideoTrack?.addSink(renderer)
            } catch (_: Exception) {
            }
        }
        remote?.let { renderer ->
            try {
                renderer.init(eglBase.eglBaseContext, null)
                renderer.setEnableHardwareScaler(true)
                remoteVideoTrack?.addSink(renderer)
            } catch (_: Exception) {
            }
        }
    }

    fun detachRenderers() {
        localRenderer?.let {
            localVideoTrack?.removeSink(it)
            try { it.release() } catch (_: Exception) {}
        }
        remoteRenderer?.let {
            remoteVideoTrack?.removeSink(it)
            try { it.release() } catch (_: Exception) {}
        }
        localRenderer = null
        remoteRenderer = null
    }

    private fun ensureFactoryInitialized() {
        if (peerConnectionFactory != null) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
        )
        val encoderFactory = DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
        val decoderFactory = DefaultVideoDecoderFactory(eglBase.eglBaseContext)
        peerConnectionFactory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(encoderFactory)
            .setVideoDecoderFactory(decoderFactory)
            .createPeerConnectionFactory()
    }

    private fun createPeerConnectionAndTracks(callId: String, isVideo: Boolean, myUid: String) {
        val factory = peerConnectionFactory ?: return
        val iceServers = mutableListOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer()
        )
        if (turnConfig.url.isNotBlank()) {
            iceServers.add(
                PeerConnection.IceServer.builder(turnConfig.url)
                    .setUsername(turnConfig.username)
                    .setPassword(turnConfig.credential)
                    .createIceServer()
            )
        }

        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }

        peerConnection = factory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}

            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                scope.launch {
                    when (newState) {
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> {
                            NexusSoundEffects.stopAllCallAudio()
                            val current = _callState.value
                            _callState.value = current.copy(
                                phase = WebRtcPhase.CONNECTED,
                                connectedAtMillis = if (current.connectedAtMillis == 0L) System.currentTimeMillis() else current.connectedAtMillis,
                                networkQuality = NetworkQuality.EXCELLENT
                            )
                            rtdb.getReference("calls/$callId/status").setValue("CONNECTED")
                            startStatsPolling()
                        }
                        PeerConnection.IceConnectionState.DISCONNECTED -> {
                            _callState.value = _callState.value.copy(
                                phase = WebRtcPhase.RECONNECTING,
                                networkQuality = NetworkQuality.POOR
                            )
                            peerConnection?.restartIce()
                        }
                        PeerConnection.IceConnectionState.FAILED -> {
                            _callState.value = _callState.value.copy(
                                phase = WebRtcPhase.RECONNECTING,
                                networkQuality = NetworkQuality.POOR
                            )
                            peerConnection?.restartIce()
                        }
                        else -> {}
                    }
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate == null) return
                val candMap = mapOf(
                    "sdpMid" to candidate.sdpMid,
                    "sdpMLineIndex" to candidate.sdpMLineIndex,
                    "sdp" to candidate.sdp
                )
                rtdb.getReference("calls/$callId/iceCandidates/$myUid").push().setValue(candMap)
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(dataChannel: DataChannel?) {}
            override fun onRenegotiationNeeded() {}

            override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is VideoTrack) {
                    remoteVideoTrack = track
                    scope.launch {
                        remoteRenderer?.let { track.addSink(it) }
                    }
                }
            }
        })

        // Audio Track
        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
        }
        audioSource = factory.createAudioSource(audioConstraints)
        localAudioTrack = factory.createAudioTrack("NEXUS_AUDIO", audioSource).apply { setEnabled(true) }
        peerConnection?.addTrack(localAudioTrack, listOf("NEXUS_STREAM"))

        // Video Track if video call & camera permission granted
        if (isVideo && ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            val enumerator = Camera2Enumerator(appContext)
            val deviceName = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
                ?: enumerator.deviceNames.firstOrNull()
            if (deviceName != null) {
                videoCapturer = enumerator.createCapturer(deviceName, null)
                surfaceTextureHelper = SurfaceTextureHelper.create("NexusCaptureThread", eglBase.eglBaseContext)
                videoSource = factory.createVideoSource(videoCapturer?.isScreencast == true)
                videoCapturer?.initialize(surfaceTextureHelper, appContext, videoSource?.capturerObserver)
                try {
                    videoCapturer?.startCapture(720, 1280, 30)
                } catch (e: Exception) {
                    Log.w(TAG, "Camera capture start error: ${e.message}")
                }
                localVideoTrack = factory.createVideoTrack("NEXUS_VIDEO", videoSource).apply { setEnabled(true) }
                peerConnection?.addTrack(localVideoTrack, listOf("NEXUS_STREAM"))
                localRenderer?.let { localVideoTrack?.addSink(it) }
            }
        }
    }

    private fun createAndSendOffer(callId: String) {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (_callState.value.isVideo) "true" else "false"))
        }
        peerConnection?.createOffer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null) return
                peerConnection?.setLocalDescription(SimpleSdpObserver(), desc)
                rtdb.getReference("calls/$callId/offer").setValue(
                    mapOf("type" to desc.type.canonicalForm(), "sdp" to desc.description)
                )
            }

            override fun onSetSuccess() {}
            override fun onCreateFailure(error: String?) {
                Log.e(TAG, "createOffer failure: $error")
            }

            override fun onSetFailure(error: String?) {}
        }, constraints)
    }

    private fun createAndSendAnswer(callId: String) {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (_callState.value.isVideo) "true" else "false"))
        }
        peerConnection?.createAnswer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null) return
                peerConnection?.setLocalDescription(SimpleSdpObserver(), desc)
                rtdb.getReference("calls/$callId/answer").setValue(
                    mapOf("type" to desc.type.canonicalForm(), "sdp" to desc.description)
                )
            }

            override fun onSetSuccess() {}
            override fun onCreateFailure(error: String?) {
                Log.e(TAG, "createAnswer failure: $error")
            }

            override fun onSetFailure(error: String?) {}
        }, constraints)
    }

    private fun observeCallRoom(callId: String, isCaller: Boolean) {
        callListener?.let { rtdb.getReference("calls/$callId").removeEventListener(it) }
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val status = snapshot.child("status").getValue(String::class.java) ?: ""
                if (status == "ENDED" || status == "REJECTED" || status == "MISSED") {
                    NotificationHelper.cancelWebRtcCallNotification(appContext)
                    cleanupCall(saveLog = true, direction = if (_callState.value.incoming) "INCOMING" else "OUTGOING")
                    return
                }
                if (isCaller && !remoteSdpSet) {
                    val answerSdp = snapshot.child("answer/sdp").getValue(String::class.java)
                    if (!answerSdp.isNullOrBlank()) {
                        val desc = SessionDescription(SessionDescription.Type.ANSWER, answerSdp)
                        peerConnection?.setRemoteDescription(SimpleSdpObserver {
                            remoteSdpSet = true
                            flushPendingIceCandidates()
                        }, desc)
                    }
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        callListener = listener
        rtdb.getReference("calls/$callId").addValueEventListener(listener)
    }

    private fun observeRemoteIceCandidates(callId: String, peerUid: String) {
        if (peerUid.isBlank()) return
        iceListener?.let { rtdb.getReference("calls/$callId/iceCandidates/$peerUid").removeEventListener(it) }
        val listener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                val sdpMid = snapshot.child("sdpMid").getValue(String::class.java) ?: return
                val index = (snapshot.child("sdpMLineIndex").value as? Number)?.toInt() ?: 0
                val sdp = snapshot.child("sdp").getValue(String::class.java) ?: return
                val candidate = IceCandidate(sdpMid, index, sdp)
                if (remoteSdpSet) {
                    peerConnection?.addIceCandidate(candidate)
                } else {
                    pendingIceCandidates.add(candidate)
                }
            }

            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {}
            override fun onChildRemoved(snapshot: DataSnapshot) {}
            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
            override fun onCancelled(error: DatabaseError) {}
        }
        iceListener = listener
        rtdb.getReference("calls/$callId/iceCandidates/$peerUid").addChildEventListener(listener)
    }

    private fun flushPendingIceCandidates() {
        pendingIceCandidates.forEach { peerConnection?.addIceCandidate(it) }
        pendingIceCandidates.clear()
    }

    private fun startStatsPolling() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (_callState.value.phase == WebRtcPhase.CONNECTED || _callState.value.phase == WebRtcPhase.RECONNECTING) {
                peerConnection?.getStats { report ->
                    var audioLevel = 0f
                    var quality = NetworkQuality.EXCELLENT
                    report.statsMap.values.forEach { stats ->
                        if (stats.type == "media-source" || stats.type == "inbound-rtp") {
                            val lvl = (stats.members["audioLevel"] as? Number)?.toFloat()
                            if (lvl != null && lvl > audioLevel) audioLevel = lvl
                            val packetsLost = (stats.members["packetsLost"] as? Number)?.toInt() ?: 0
                            if (packetsLost > 40) quality = NetworkQuality.POOR
                            else if (packetsLost > 10 && quality == NetworkQuality.EXCELLENT) quality = NetworkQuality.GOOD
                        }
                    }
                    val muted = _callState.value.muted
                    _callState.value = _callState.value.copy(
                        audioLevel = if (muted) 0f else audioLevel.coerceIn(0f, 1f),
                        networkQuality = quality
                    )
                }
                delay(500)
            }
        }
    }

    private fun configureAudioForCall(route: AudioRouteOption) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                audioFocusRequest = req
                audioManager.requestAudioFocus(req)
            }
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = audioManager.availableCommunicationDevices
                val target = when (route) {
                    AudioRouteOption.SPEAKER -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    AudioRouteOption.BLUETOOTH -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                    AudioRouteOption.EARPIECE -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                }
                if (target != null) {
                    audioManager.setCommunicationDevice(target)
                }
            } else {
                @Suppress("DEPRECATION")
                when (route) {
                    AudioRouteOption.SPEAKER -> {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = true
                    }
                    AudioRouteOption.BLUETOOTH -> {
                        audioManager.isSpeakerphoneOn = false
                        audioManager.startBluetoothSco()
                        audioManager.isBluetoothScoOn = true
                    }
                    AudioRouteOption.EARPIECE -> {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = false
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio routing error: ${e.message}")
        }
    }

    private fun resetAudio() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.stopBluetoothSco()
                @Suppress("DEPRECATION")
                audioManager.isBluetoothScoOn = false
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            }
        } catch (_: Exception) {
        }
    }

    private fun startForegroundService(isVideo: Boolean) {
        val intent = Intent(appContext, NexusWebRtcService::class.java).apply {
            putExtra(NexusWebRtcService.EXTRA_PEER_NAME, _callState.value.peerName)
            putExtra(NexusWebRtcService.EXTRA_IS_VIDEO, isVideo)
        }
        try {
            ContextCompat.startForegroundService(appContext, intent)
        } catch (e: Exception) {
            Log.w(TAG, "Could not start WebRTC foreground service: ${e.message}")
        }
    }

    private fun stopForegroundService() {
        try {
            appContext.stopService(Intent(appContext, NexusWebRtcService::class.java))
        } catch (_: Exception) {
        }
    }

    private fun cleanupCall(saveLog: Boolean, direction: String) {
        NexusSoundEffects.stopAllCallAudio()
        val snapshot = _callState.value
        val callId = activeCallId
        if (callId != null) {
            callListener?.let { rtdb.getReference("calls/$callId").removeEventListener(it) }
            if (snapshot.peerUid.isNotBlank()) {
                iceListener?.let { rtdb.getReference("calls/$callId/iceCandidates/${snapshot.peerUid}").removeEventListener(it) }
            }
        }
        callListener = null
        iceListener = null
        activeCallId = null
        statsJob?.cancel()

        if (saveLog && snapshot.peerUid.isNotBlank() && Firebase.auth.currentUser != null) {
            val durationSec = if (snapshot.connectedAtMillis > 0L) {
                ((System.currentTimeMillis() - snapshot.connectedAtMillis) / 1000L).coerceAtLeast(0L)
            } else 0L
            scope.launch(Dispatchers.IO) {
                try {
                    NexusFirebaseRepository(appContext).saveCloudCallLog(
                        peerUid = snapshot.peerUid,
                        peerName = snapshot.peerName,
                        callType = if (snapshot.isVideo) "VIDEO" else "AUDIO",
                        direction = if (durationSec == 0L && direction == "INCOMING") "MISSED" else direction,
                        durationSeconds = durationSec
                    )
                } catch (_: Exception) {
                }
            }
        }

        detachRenderers()
        try { videoCapturer?.stopCapture() } catch (_: Exception) {}
        videoCapturer?.dispose()
        videoCapturer = null
        surfaceTextureHelper?.dispose()
        surfaceTextureHelper = null
        localVideoTrack?.dispose()
        localVideoTrack = null
        videoSource?.dispose()
        videoSource = null
        localAudioTrack?.dispose()
        localAudioTrack = null
        audioSource?.dispose()
        audioSource = null
        remoteVideoTrack = null
        peerConnection?.close()
        peerConnection?.dispose()
        peerConnection = null

        resetAudio()
        stopForegroundService()
        _callState.value = WebRtcCallState(phase = WebRtcPhase.IDLE)
    }

    private class SimpleSdpObserver(private val onSet: () -> Unit = {}) : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() { onSet() }
        override fun onCreateFailure(error: String?) {}
        override fun onSetFailure(error: String?) {}
    }

    companion object {
        private const val TAG = "WebRtcCallManager"

        @Volatile
        private var instance: WebRtcCallManager? = null

        fun getInstance(context: Context): WebRtcCallManager {
            return instance ?: synchronized(this) {
                instance ?: WebRtcCallManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
