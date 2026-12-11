package com.personal.erpcollector

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var tvNotifStatus: TextView
    private lateinit var tvBatteryStatus: TextView
    private lateinit var etWebhookUrl: EditText
    private lateinit var etSecretKey: EditText
    private lateinit var cbHyundai: CheckBox
    private lateinit var cbKakaoBank: CheckBox
    private lateinit var cbShinhan: CheckBox
    private lateinit var cbKb: CheckBox
    private lateinit var etCustomPackages: EditText
    private lateinit var tvQueueCount: TextView
    private lateinit var tvLogs: TextView

    private val executor = Executors.newSingleThreadExecutor()

    private val logReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshLogsAndQueue()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvNotifStatus = findViewById(R.id.tvNotifStatus)
        tvBatteryStatus = findViewById(R.id.tvBatteryStatus)
        etWebhookUrl = findViewById(R.id.etWebhookUrl)
        etSecretKey = findViewById(R.id.etSecretKey)
        cbHyundai = findViewById(R.id.cbHyundai)
        cbKakaoBank = findViewById(R.id.cbKakaoBank)
        cbShinhan = findViewById(R.id.cbShinhan)
        cbKb = findViewById(R.id.cbKb)
        etCustomPackages = findViewById(R.id.etCustomPackages)
        tvQueueCount = findViewById(R.id.tvQueueCount)
        tvLogs = findViewById(R.id.tvLogs)

        loadSettingsIntoUi()

        findViewById<MaterialButton>(R.id.btnNotifPermission).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        findViewById<MaterialButton>(R.id.btnBatteryPermission).setOnClickListener {
            requestIgnoreBatteryOptimization()
        }

        findViewById<MaterialButton>(R.id.btnSave).setOnClickListener {
            saveCurrentInputs()
            Toast.makeText(this, "설정이 저장되었습니다.", Toast.LENGTH_SHORT).show()
        }

        findViewById<MaterialButton>(R.id.btnTestSend).setOnClickListener {
            saveCurrentInputs()
            sendTestPayload()
        }

        findViewById<MaterialButton>(R.id.btnRetryQueue).setOnClickListener {
            saveCurrentInputs()
            if (PrefsManager.getPendingCount(this) == 0) {
                Toast.makeText(this, "대기 중인 항목이 없습니다.", Toast.LENGTH_SHORT).show()
            } else {
                UploadWorker.schedule(this)
                Toast.makeText(this, "대기열 재전송을 요청했습니다.", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<MaterialButton>(R.id.btnClearLogs).setOnClickListener {
            PrefsManager.clearLogs(this)
        }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            logReceiver,
            IntentFilter(PrefsManager.ACTION_LOGS_UPDATED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(logReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
        refreshLogsAndQueue()
    }

    private fun loadSettingsIntoUi() {
        etWebhookUrl.setText(PrefsManager.getWebhookUrl(this))
        etSecretKey.setText(PrefsManager.getSecretKey(this))
        cbHyundai.isChecked = PrefsManager.isHyundaiEnabled(this)
        cbKakaoBank.isChecked = PrefsManager.isKakaoBankEnabled(this)
        cbShinhan.isChecked = PrefsManager.isShinhanEnabled(this)
        cbKb.isChecked = PrefsManager.isKbEnabled(this)
        etCustomPackages.setText(PrefsManager.getCustomPackages(this))
    }

    private fun saveCurrentInputs() {
        PrefsManager.saveSettings(
            context = this,
            url = etWebhookUrl.text.toString(),
            secret = etSecretKey.text.toString(),
            hyundai = cbHyundai.isChecked,
            kakaoBank = cbKakaoBank.isChecked,
            shinhan = cbShinhan.isChecked,
            kb = cbKb.isChecked,
            customPackages = etCustomPackages.text.toString()
        )
    }

    private fun refreshPermissionStatus() {
        val notifGranted = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        if (notifGranted) {
            tvNotifStatus.text = "알림 접근 권한: 허용됨"
            tvNotifStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        } else {
            tvNotifStatus.text = "알림 접근 권한: 미허용 (필수)"
            tvNotifStatus.setTextColor(ContextCompat.getColor(this, R.color.status_err))
        }

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryIgnored = pm.isIgnoringBatteryOptimizations(packageName)
        if (batteryIgnored) {
            tvBatteryStatus.text = "배터리 제한: 해제됨 (안정)"
            tvBatteryStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        } else {
            tvBatteryStatus.text = "배터리 제한: 최적화 중 (해제 권장)"
            tvBatteryStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
        }
    }

    private fun refreshLogsAndQueue() {
        val pending = PrefsManager.getPendingCount(this)
        tvQueueCount.text = "3. 최근 수집 로그 (대기 ${pending}건)"
        tvLogs.text = PrefsManager.getLogsText(this)
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimization() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun sendTestPayload() {
        val url = PrefsManager.getWebhookUrl(this)
        val secret = PrefsManager.getSecretKey(this)

        if (secret.isBlank()) {
            Toast.makeText(this, "먼저 SECRET_KEY를 입력해 주세요.", Toast.LENGTH_LONG).show()
            return
        }

        Toast.makeText(this, "구글 시트로 테스트 전송 중...", Toast.LENGTH_SHORT).show()

        executor.execute {
            val payload = JSONObject().apply {
                put("secret", secret)
                put("packageName", "com.hyundaicard.appcard")
                put("title", "현대 MX Black 승인")
                put("text", "1,000원 일시불\n앱연동테스트가맹점\n누적 1,000원")
                put("timestamp", System.currentTimeMillis())
            }

            val res = WebhookSender.send(url, payload)
            PrefsManager.appendLog(
                this,
                "테스트:${res.statusLabel}",
                "test",
                res.detail
            )

            runOnUiThread {
                Toast.makeText(
                    this,
                    "[${res.statusLabel}] ${res.detail}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}
