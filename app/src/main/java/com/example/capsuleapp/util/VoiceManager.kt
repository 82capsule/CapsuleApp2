package com.example.capsuleapp.util

import android.content.Context
import android.util.Log
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine

object VoiceManager {
    // ⚠️ [필수] Agora Console에서 발급받은 App ID를 여기에 넣으세요!
    private const val APP_ID = "b4ba33b217664b7e91149d7f15632f34"

    private var rtcEngine: RtcEngine? = null

    // 이벤트 콜백 (UI 업데이트용)
    var onJoinChannelSuccess: ((channel: String, uid: Int) -> Unit)? = null
    var onUserJoined: ((Int) -> Unit)? = null
    var onUserOffline: ((Int) -> Unit)? = null
    var onError: ((Int) -> Unit)? = null
    var onConnectionStateChanged: ((state: Int, reason: Int) -> Unit)? = null

    fun init(context: Context) {
        if (rtcEngine != null) return
        try {
            val config = io.agora.rtc2.RtcEngineConfig()
            config.mContext = context.applicationContext
            config.mAppId = APP_ID
            config.mEventHandler = object : IRtcEngineEventHandler() {
                override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
                    Log.i("VoiceManager", "JOIN_OK channel=$channel uid=$uid elapsed=$elapsed")
                    if (!channel.isNullOrBlank()) onJoinChannelSuccess?.invoke(channel, uid)
                }

                override fun onUserJoined(uid: Int, elapsed: Int) {
                    Log.i("VoiceManager", "REMOTE_JOIN uid=$uid elapsed=$elapsed")
                    onUserJoined?.invoke(uid)
                }

                override fun onUserOffline(uid: Int, reason: Int) {
                    Log.i("VoiceManager", "REMOTE_LEFT uid=$uid reason=$reason")
                    onUserOffline?.invoke(uid)
                }

                override fun onError(err: Int) {
                    // ⚠️ 여기서 109/110 같이 토큰 관련 에러가 자주 뜸
                    Log.e("VoiceManager", "AGORA_ERROR err=$err")
                    onError?.invoke(err)
                }

                override fun onConnectionStateChanged(state: Int, reason: Int) {
                    Log.i("VoiceManager", "CONN state=$state reason=$reason")
                    onConnectionStateChanged?.invoke(state, reason)
                }
            }
            rtcEngine = RtcEngine.create(config)
            rtcEngine?.setChannelProfile(Constants.CHANNEL_PROFILE_COMMUNICATION)
            rtcEngine?.setClientRole(Constants.CLIENT_ROLE_BROADCASTER)
            rtcEngine?.enableAudio()
            rtcEngine?.setEnableSpeakerphone(true)
            Log.i("VoiceManager", "INIT_OK")
        } catch (e: Exception) {
            Log.e("VoiceManager", "INIT_FAIL ${e.message}")
            e.printStackTrace()
        }
    }

    fun joinChannel(channelName: String, token: String? = null, uid: Int = 0): Int {
        val engine = rtcEngine
        if (engine == null) {
            Log.e("VoiceManager", "JOIN_REQ but engine is null")
            return -1
        }

        Log.i(
            "VoiceManager",
            "JOIN_REQ channel=$channelName token=${if (token.isNullOrBlank()) "<null>" else "<set>"} uid=$uid"
        )
        val ret = engine.joinChannel(token, channelName, null, uid)
        Log.i("VoiceManager", "JOIN_RET ret=$ret")
        return ret
    }

    fun leaveChannel() {
        Log.i("VoiceManager", "LEAVE_REQ")
        rtcEngine?.leaveChannel()
    }

    fun setSpeakerphone(enable: Boolean) {
        Log.i("VoiceManager", "SPEAKER enable=$enable")
        rtcEngine?.setEnableSpeakerphone(enable)
    }

    fun destroy() {
        Log.i("VoiceManager", "DESTROY")
        RtcEngine.destroy()
        rtcEngine = null
    }

    fun clearCallbacks() {
        onJoinChannelSuccess = null
        onUserJoined = null
        onUserOffline = null
        onError = null
        onConnectionStateChanged = null
    }
}
