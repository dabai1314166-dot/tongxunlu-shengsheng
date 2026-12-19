package com.tongxunlu.shengsheng

import android.app.Activity
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.telecom.InCallService
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class SmsComposeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            TextView(this).apply {
                text = "短信角色占位页，正在返回主界面。"
                textSize = 18f
                setTextColor(0xFF222222.toInt())
                setBackgroundColor(0xFFFFFFFF.toInt())
                setPadding(40, 120, 40, 40)
            }
        )

        startActivity(
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("from_sms_placeholder", true)
            }
        )
        finish()
    }
}

class DialerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val rawNumber = intent?.data?.schemeSpecificPart.orEmpty()
        setContentView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.TOP
                setBackgroundColor(Color.WHITE)
                setPadding(48, 120, 48, 48)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                addView(TextView(this@DialerActivity).apply {
                    text = "请恢复系统电话应用"
                    textSize = 24f
                    setTextColor(0xFF1E4D46.toInt())
                })
                addView(TextView(this@DialerActivity).apply {
                    text = if (rawNumber.isBlank()) {
                        "本工具不含完整电话界面，请返回应用顶部恢复原默认电话应用。"
                    } else {
                        "收到号码：$rawNumber"
                    }
                    textSize = 16f
                    setTextColor(0xFF333333.toInt())
                    setPadding(0, 28, 0, 28)
                })
                addView(Button(this@DialerActivity).apply {
                    text = "返回主界面"
                    isAllCaps = false
                    setOnClickListener {
                        startActivity(
                            Intent(this@DialerActivity, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                putExtra("from_dialer_placeholder", true)
                            }
                        )
                        finish()
                    }
                })
            }
        )
    }
}

class RespondViaMessageService : Service() {
    override fun onBind(intent: Intent?) = null
}

class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
    }
}

class MmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
    }
}

class AppInCallService : InCallService() {
    // Without an in-call UI, let Telecom fall back to the preinstalled dialer.
    override fun onBind(intent: Intent): android.os.IBinder? = null
}
