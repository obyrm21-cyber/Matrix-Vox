package com.obyrm21.matrixvox

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.widget.ImageView as AndroidImageView
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.TextView
import org.eclipse.paho.client.mqttv3.*
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONObject
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.integration.android.IntentIntegrator
import org.webrtc.*
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.UUID

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var room: EditText
    private var mqtt: MqttAsyncClient? = null
    private var peer: PeerConnection? = null
    private var factory: PeerConnectionFactory? = null
    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var source: AudioSource? = null
    private var track: AudioTrack? = null
    private var topic = ""
    private var clientId = ""
    private var muted = false
    private var lastSentDescription = ""
    private val queuedIce = mutableListOf<IceCandidate>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        (getSystemService(AUDIO_SERVICE) as AudioManager).apply {
            mode = AudioManager.MODE_IN_COMMUNICATION
            isSpeakerphoneOn = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 26, 28, 26)
            setBackgroundColor(Color.rgb(8, 20, 38))
        }
        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.vox_logo)
            contentDescription = "MATRIX VOX logo"
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(116, 116).apply { bottomMargin = 12 })
        root.addView(TextView(this).apply {
            text = "MATRIX VOX"
            textSize = 29f
            letterSpacing = 0.12f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "HEAR. CONNECT. ANYWHERE."
            textSize = 11f
            letterSpacing = 0.16f
            setTextColor(Color.rgb(32, 199, 255))
            gravity = Gravity.CENTER
            setPadding(0, 5, 0, 12)
        })
        room = EditText(this).apply {
            hint = "Oda kodu (6-12 karakter)"
            maxLines = 1
            textSize = 18f
        }
        status = TextView(this).apply {
            text = "Hazır"
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 22, 0, 22)
        }
        room.setTextColor(Color.WHITE)
        room.setHintTextColor(Color.rgb(135, 158, 184))
        room.setSingleLine(true)
        room.setPadding(18, 14, 18, 14)
        room.background = GradientDrawable().apply {
            setColor(Color.rgb(17, 38, 63))
            cornerRadius = 18f
            setStroke(1, Color.rgb(35, 105, 145))
        }
        root.addView(room, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 20; bottomMargin = 14 })
        root.addView(Button(this).apply {
            text = "ODA OLUŞTUR"
            setOnClickListener {
                val code = UUID.randomUUID().toString().replace("-", "").take(8).uppercase()
                room.setText(code)
                begin(code, true)
                showRoomQr(code)
            }
        })
        root.addView(Button(this).apply {
            text = "QR İLE BAĞLAN"
            setOnClickListener { startQrScan() }
        })
        root.addView(Button(this).apply {
            text = "QR KODU GÖSTER"
            setOnClickListener {
                val code = room.text.toString().trim().uppercase()
                if (code.length in 6..12) showRoomQr(code)
                else setStatus("Önce oda oluştur")
            }
        })
        root.addView(Button(this).apply {
            text = "KODLA BAĞLAN"
            setOnClickListener { begin(room.text.toString().trim().uppercase(), false) }
        })
        root.addView(Button(this).apply {
            text = "MİKROFONU KAPAT / AÇ"
            setOnClickListener {
                muted = !muted
                track?.setEnabled(!muted)
                setStatus(if (muted) "Mikrofon kapalı" else "Mikrofon açık")
            }
        })
        root.addView(Button(this).apply {
            text = "BAĞLANTIYI KES"
            setOnClickListener { stopSession() }
        })
        root.addView(status)
        setContentView(root)
        styleButtons(root)

        requestInitialPermissions()
    }

    private fun requestInitialPermissions() {
        val missing = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.CAMERA)
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.RECORD_AUDIO)
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), 43)
        }
    }

    private fun styleButtons(root: LinearLayout) {
        for (i in 0 until root.childCount) {
            val view = root.getChildAt(i)
            if (view is Button) {
                view.isAllCaps = false
                view.textSize = 14f
                view.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                view.setTextColor(Color.WHITE)
                view.background = GradientDrawable().apply {
                    setColor(if (i == 1) Color.rgb(0, 153, 214) else Color.rgb(17, 43, 70))
                    cornerRadius = 18f
                    setStroke(1, Color.rgb(32, 150, 205))
                }
                view.setPadding(18, 13, 18, 13)
                view.layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = 7
                    bottomMargin = 7
                }
            }
        }
        status.setTextColor(Color.rgb(145, 207, 232))
    }

    private fun startQrScan() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 42)
            return
        }
        try {
            IntentIntegrator(this)
                .setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
                .setPrompt("MATRIX VOX oda QR kodunu okut")
                .setBeepEnabled(false)
                .setOrientationLocked(false)
                .initiateScan()
        } catch (e: Exception) {
            setStatus("QR tarayıcı açılamadı: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 42) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startQrScan()
            } else {
                setStatus("QR için kamera izni verilmedi. Android Ayarları'ndan kamera iznini aç.")
            }
        } else if (requestCode == 43) {
            val micGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val cameraGranted = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            setStatus(
                when {
                    micGranted && cameraGranted -> "Mikrofon ve kamera izinleri hazır"
                    micGranted -> "Mikrofon hazır. QR için kamera izni gerekli."
                    cameraGranted -> "Kamera hazır. Sesli bağlantı için mikrofon izni gerekli."
                    else -> "Mikrofon ve kamera izinleri verilmedi. Özellikler için izinleri aç."
                }
            )
        }
    }

    @Deprecated("Legacy QR scanner result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        val result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
        if (result != null) {
            if (result.contents != null) {
                val raw = result.contents.trim()
                val scanned = raw.substringAfter("MATRIXVOX|", raw).uppercase()
                room.setText(scanned)
                begin(scanned, false)
            } else setStatus("QR taraması iptal edildi")
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun showRoomQr(code: String) {
        try {
            val hints = mapOf(EncodeHintType.MARGIN to 2)
            val matrix = QRCodeWriter().encode("MATRIXVOX|$code", BarcodeFormat.QR_CODE, 640, 640, hints)
            val bitmap = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
            for (x in 0 until 640) for (y in 0 until 640) {
                bitmap.setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
            }
            val image = AndroidImageView(this).apply {
                setImageBitmap(bitmap)
                setPadding(24, 24, 24, 24)
                adjustViewBounds = true
            }
            AlertDialog.Builder(this)
                .setTitle("MATRIX VOX • Oda QR")
                .setMessage("Diğer telefonda “QR İLE BAĞLAN” düğmesine basıp bu kodu okut.")
                .setView(image)
                .setPositiveButton("KAPAT", null)
                .show()
        } catch (e: Exception) {
            setStatus("QR oluşturulamadı: ${e.message}")
        }
    }

    private fun begin(code: String, caller: Boolean) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            setStatus("Mikrofon izni gerekli")
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 41)
            return
        }
        if (code.length !in 6..12) {
            setStatus("Oda kodu 6-12 karakter olmalı")
            return
        }
        stopSession()
        topic = "matrixvox/v1/$code/signal"
        clientId = "vox-" + UUID.randomUUID().toString().replace("-", "").take(20)
        setStatus("Ses motoru hazırlanıyor…")
        try {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(this).createInitializationOptions()
            )
            val adm = JavaAudioDeviceModule.builder(this)
                .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                .setUseHardwareAcousticEchoCanceler(true)
                .setUseHardwareNoiseSuppressor(false)
                .createAudioDeviceModule()
            audioDeviceModule = adm
            factory = PeerConnectionFactory.builder().setAudioDeviceModule(adm).createPeerConnectionFactory()
            val captureConstraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "false"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "false"))
                mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "false"))
            }
            source = factory!!.createAudioSource(captureConstraints)
            track = factory!!.createAudioTrack("matrix-vox-audio", source)
            track?.setEnabled(true)

            val servers = listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
            )
            val config = PeerConnection.RTCConfiguration(servers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            }
            peer = factory!!.createPeerConnection(config, object : PeerConnection.Observer {
                override fun onSignalingChange(state: PeerConnection.SignalingState) {}
                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                    runOnUiThread { setStatus("Ses bağlantısı: $state") }
                }
                override fun onIceConnectionReceivingChange(receiving: Boolean) {}
                override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
                    if (state == PeerConnection.IceGatheringState.COMPLETE) runOnUiThread { publishLocalDescription() }
                }
                override fun onIceCandidate(candidate: IceCandidate) {}
                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
                override fun onAddStream(stream: MediaStream) {}
                override fun onRemoveStream(stream: MediaStream) {}
                override fun onDataChannel(channel: DataChannel) {}
                override fun onRenegotiationNeeded() {}
                override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {
                    (receiver.track() as? AudioTrack)?.apply {
                        setEnabled(true)
                        setVolume(1.0)
                    }
                }
                override fun onTrack(transceiver: RtpTransceiver) {
                    (transceiver.receiver.track() as? AudioTrack)?.apply {
                        setEnabled(true)
                        setVolume(1.0)
                    }
                }
            })
            peer?.addTrack(track, listOf("vox-audio"))
            connectSignal(caller)
        } catch (e: Exception) {
            setStatus("Başlatma hatası: ${e.message}")
        }
    }

    private fun connectSignal(caller: Boolean) {
        try {
            val client = MqttAsyncClient("ssl://broker.emqx.io:8883", clientId, MemoryPersistence())
            mqtt = client
            client.setCallback(object : MqttCallback {
                override fun connectionLost(cause: Throwable?) {
                    runOnUiThread { setStatus("Sinyal sunucusu bağlantısı kesildi") }
                }
                override fun messageArrived(topicName: String?, message: MqttMessage?) {
                    try {
                        val payload = message?.payload ?: return
                        val data = JSONObject(String(payload, Charsets.UTF_8))
                        if (data.optString("from") == clientId) return
                        runOnUiThread {
                            try { receive(data) }
                            catch (e: Exception) { setStatus("Sinyal verisi hatası: ${e.message}") }
                        }
                    } catch (e: Exception) {
                        runOnUiThread { setStatus("Geçersiz bağlantı verisi alındı") }
                    }
                }
                override fun deliveryComplete(token: IMqttDeliveryToken?) {}
            })
            val options = MqttConnectOptions().apply {
                isCleanSession = true
                isAutomaticReconnect = true
                connectionTimeout = 15
                keepAliveInterval = 30
            }
            client.connect(options, null, object : IMqttActionListener {
                override fun onSuccess(token: IMqttToken?) {
                    client.subscribe(topic, 1)
                    runOnUiThread {
                        if (caller) makeOffer()
                        else setStatus("Oda dinleniyor • Karşı telefonun bağlanması bekleniyor")
                    }
                }
                override fun onFailure(token: IMqttToken?, error: Throwable?) {
                    runOnUiThread { setStatus("Sinyal bağlantı hatası: ${error?.message}") }
                }
            })
        } catch (e: Exception) {
            setStatus("Sinyal hatası: ${e.message}")
        }
    }

    private fun makeOffer() {
        peer?.createOffer(object : SdpObserverAdapter() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null) return
                peer?.setLocalDescription(object : SdpObserverAdapter() {
                    override fun onSetSuccess() {
                        publishLocalDescription()
                        runOnUiThread { setStatus("Oda açık • Diğer telefonda kodu gir") }
                    }
                    override fun onSetFailure(error: String?) {
                        runOnUiThread { setStatus("Teklif kurulamadı: $error") }
                    }
                }, tunedDescription(desc))
            }
            override fun onCreateFailure(error: String?) {
                runOnUiThread { setStatus("Teklif oluşturulamadı: $error") }
            }
        }, MediaConstraints())
    }

    private fun receive(data: JSONObject) {
        when (data.optString("type")) {
            "offer" -> {
                val offer = SessionDescription(SessionDescription.Type.OFFER, data.getString("sdp"))
                peer?.setRemoteDescription(object : SdpObserverAdapter() {
                    override fun onSetSuccess() {
                        flushIce()
                        peer?.createAnswer(object : SdpObserverAdapter() {
                            override fun onCreateSuccess(answer: SessionDescription?) {
                                if (answer == null) return
                                peer?.setLocalDescription(object : SdpObserverAdapter() {
                                    override fun onSetSuccess() { publishLocalDescription() }
                                }, tunedDescription(answer))
                            }
                        }, MediaConstraints())
                    }
                }, offer)
            }
            "answer" -> {
                val answer = SessionDescription(SessionDescription.Type.ANSWER, data.getString("sdp"))
                peer?.setRemoteDescription(object : SdpObserverAdapter() {
                    override fun onSetSuccess() { flushIce() }
                }, answer)
            }
            "ice" -> {
                val ice = IceCandidate(data.optString("mid"), data.optInt("line"), data.getString("candidate"))
                if (peer?.remoteDescription == null) queuedIce.add(ice) else peer?.addIceCandidate(ice)
            }
        }
    }

    // Keep voice mono and enable Opus in-band FEC so short packet losses are less audible.
    private fun tunedDescription(desc: SessionDescription): SessionDescription {
        val lines = desc.description.split(Regex("\\r?\\n")).toMutableList()
        val payload = lines.firstNotNullOfOrNull { line ->
            Regex("^a=rtpmap:(\\d+) opus/48000", RegexOption.IGNORE_CASE)
                .find(line)?.groupValues?.get(1)
        } ?: return desc
        val prefix = "a=fmtp:$payload"
        val index = lines.indexOfFirst { it.startsWith("$prefix ") }
        val settings = linkedMapOf<String, String>()
        if (index >= 0) {
            lines[index].substringAfter(' ').split(';').forEach { part ->
                val pair = part.trim().split('=', limit = 2)
                if (pair.size == 2) settings[pair[0]] = pair[1]
            }
        }
        settings["maxaveragebitrate"] = "32000"
        settings["useinbandfec"] = "1"
        settings["usedtx"] = "0"
        settings["stereo"] = "0"
        settings["sprop-stereo"] = "0"
        val fmtp = "$prefix " + settings.entries.joinToString(";") { "${it.key}=${it.value}" }
        if (index >= 0) lines[index] = fmtp
        else {
            val rtpIndex = lines.indexOfFirst { it.startsWith("a=rtpmap:$payload ") }
            if (rtpIndex >= 0) lines.add(rtpIndex + 1, fmtp)
        }
        return SessionDescription(desc.type, lines.joinToString("\r\n"))
    }

    private fun publishLocalDescription() {
        val desc = peer?.localDescription ?: return
        if (peer?.iceGatheringState() != PeerConnection.IceGatheringState.COMPLETE) return
        if (desc.description == lastSentDescription) return
        lastSentDescription = desc.description
        val isOffer = desc.type == SessionDescription.Type.OFFER
        send(JSONObject().put("type", if (isOffer) "offer" else "answer").put("sdp", desc.description), retained = isOffer)
    }

    private fun flushIce() {
        queuedIce.toList().forEach { peer?.addIceCandidate(it) }
        queuedIce.clear()
    }

    private fun send(data: JSONObject, retained: Boolean = false) {
        try {
            data.put("from", clientId)
            val msg = MqttMessage(data.toString().toByteArray(Charsets.UTF_8)).apply {
                qos = 1
                isRetained = retained
            }
            mqtt?.publish(topic, msg)
        } catch (_: Exception) {
            runOnUiThread { setStatus("Sinyal gönderilemedi") }
        }
    }

    private fun stopSession() {
        try { mqtt?.disconnect() } catch (_: Exception) {}
        try { mqtt?.close() } catch (_: Exception) {}
        mqtt = null
        try { peer?.close(); peer?.dispose() } catch (_: Exception) {}
        peer = null
        try { track?.dispose(); source?.dispose(); factory?.dispose(); audioDeviceModule?.release() } catch (_: Exception) {}
        track = null
        source = null
        factory = null
        queuedIce.clear()
        muted = false
        lastSentDescription = ""
        setStatus("Bağlantı kapatıldı")
    }

    private fun setStatus(message: String) {
        if (::status.isInitialized) status.text = message
    }

    override fun onDestroy() {
        stopSession()
        (getSystemService(AUDIO_SERVICE) as AudioManager).mode = AudioManager.MODE_NORMAL
        super.onDestroy()
    }

    private open class SdpObserverAdapter : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {}
        override fun onSetFailure(error: String?) {}
    }
}
