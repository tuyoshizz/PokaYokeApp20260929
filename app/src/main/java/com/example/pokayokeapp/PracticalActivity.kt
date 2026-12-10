package com.example.pokayokeapp

import android.Manifest
import android.net.Uri
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.graphics.Color
import android.content.Intent
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.pokayokeapp.databinding.ActivityPracticalBinding
import zxingcpp.BarcodeReader
import org.apache.poi.ss.usermodel.Cell
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.AdapterView
import android.widget.Spinner
import android.view.MotionEvent


class PracticalActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPracticalBinding
    private lateinit var cameraExecutor: ExecutorService

    // Android標準のファイル選択画面でExcelを選ぶためのランチャー
    private lateinit var excelFilePicker: androidx.activity.result.ActivityResultLauncher<Array<String>>


    // 音声再生
    private var toneGenerator: ToneGenerator? = null

    private var cameraProvider: ProcessCameraProvider? = null
    private var isCameraRunning = false

    // カメラセッション管理（古い解析結果の無効化）
    @Volatile
    private var cameraSessionId = 0

    @Volatile
    private var isScanRequested = false

    @Volatile
    private var isProcessingScan = false

    // 親品番
    private var parentCode = ""

    // 親品番ごとの子品番一覧
    private val parentChildren =
        mutableMapOf<String, MutableSet<String>>()

    // 親品番ごとの子かんばん必要枚数
    private val parentChildKanbanCounts =
        mutableMapOf<String, MutableMap<String, Int>>()

    // Excel全体に登録されている子品番一覧
    private val allChildren =
        mutableSetOf<String>()

    // 子品番ごとの部品名
    private val childNames =
        mutableMapOf<String, String>()

    // 子品番ごとのロケNo.
    private val childLocationNumbers =
        mutableMapOf<String, String>()

    // 子品番ごとの供給番号（E列）
    private val childSupplyNumbers =
        mutableMapOf<String, String>()

    // 選択中の供給番号
    private var selectedSupplyNumber = ""

    // 1回目に読み取ったQRの種類
    private var firstScanType = ""

    // 1回目に読み取ったQRの中身記憶
    private var firstScanPrefix = ""

    // 選択中の子品番
    private var selectedChildCode = ""
    private var selectedChildName = ""
    private var selectedLocationNumber = ""

    // 親品番確定状態
    private var isParentConfirmed = false

    // 子かんばんチェック中かどうか
    private var isKanbanCheckMode = false

    // 子かんばんチェック対象の必要枚数
    private val requiredKanbanCounts =
        mutableMapOf<String, Int>()

    // 子かんばんチェック対象の実読取枚数
    private val scannedKanbanCounts =
        mutableMapOf<String, Int>()

    // Excel読み込み状態
    private var isExcelLoaded = false

    // 画面遷移中の二重処理防止
    private var isNavigating = false

    // 上側パネル
    private lateinit var topPanel: View

    // =========================================================
    // 言語切り替え設定
    // =========================================================

    private var currentLanguage = "ja"

    private val languagePrefs by lazy {
        getSharedPreferences("language_settings", MODE_PRIVATE)
    }

    private fun loadLanguage() {
        currentLanguage =
            languagePrefs.getString("language", "ja") ?: "ja"
    }

    private fun saveLanguage(language: String) {
        currentLanguage = language

        languagePrefs.edit()
            .putString("language", language)
            .apply()

        updateLanguage()
    }


// =========================================================
// 翻訳辞書
// =========================================================

    private val translations = mapOf(

        "ja" to mapOf(
            "read" to "読み取り",
            "reading" to "読み取り中...",
            "parent_wait" to "親品番のQRコードを読み取ってください",
            "part_wait" to "部品QR待ち",
            "location_wait" to "ロケQR待ち",
            "read_location" to "ロケQRを読み取ってください",
            "success" to "照合完了！",
            "success_status" to "照合成功！",
            "next_part" to "次の部品QRを読み取ってください",
            "mismatch" to "ロケQRが一致しません。\n正しいQRを読んでください",
            "mismatch_toast" to "ロケQRが一致しません",
            "ok" to "OK",
            "part_name" to "部品名",
            "part_code" to "部品品番",
            "location" to "ロケNo.",
            "Supply_number" to "供給番号",
            "parent" to "親品番",
            "reset" to "リセット",
            "parent_part" to "親品番",
            "back" to "メニュー",
            "cycle" to "サイクル",
            "standard" to "標準",
            "unknown" to "名前未登録",
            "not_registered" to "未登録",
            "no_excel" to "Excelを読み込めていません",

            "kanban_check" to "子かんばんチェック",
            "complete_count" to "完了",
            "next_target" to "次の対象",
            "required_count" to "必要枚数",
            "read_count" to "読取済み",
            "sheets" to "枚",
            "read_kanban" to "子かんばんQRを読み取ってください",
            "check_in_progress" to "子かんばんチェック中です\n必要枚数分のQRを読み取ってください",

            "check_excluded" to "段替えチェック対象外の子かんばんです",
            "not_check_target" to "この親品番のチェック対象ではありません",
            "match_reset" to "照合\nリセット",
            "reset_all" to "全て\nリセット",
            "supply_cycle" to "供給サイクル目安",
            "shopping_elapsed" to "経過時間",
            "cycle_unset" to "未設定",
            "time_minutes" to "分",
            "time_seconds" to "秒",
        ),

        "en" to mapOf(
            "read" to "Scan",
            "reading" to "Scanning...",
            "parent_wait" to "Please scan the parent QR code",
            "part_wait" to "Waiting for part QR",
            "location_wait" to "Waiting for location QR",
            "read_location" to "Please scan the location QR",
            "success" to "Matching Complete!",
            "success_status" to "Match successful!",
            "next_part" to "Please scan the next part QR",
            "mismatch" to "Location QR does not match.\nPlease scan the correct QR.",
            "mismatch_toast" to "Location QR mismatch",
            "ok" to "OK",
            "part_name" to "Part Name",
            "part_code" to "Part Number",
            "location" to "Location No.",
            "Supply_number" to "Supply No.",
            "parent" to "Parent Part No.",
            "reset" to "Reset",
            "parent_part" to "Parent Part No.",
            "back" to "menu",
            "cycle" to "Cycle",
            "standard" to "Standard",
            "unknown" to "Unknown",
            "not_registered" to "Not registered",
            "no_excel" to "Excel data is not loaded",

            "kanban_check" to "Kanban Check",
            "complete_count" to "Completed",
            "next_target" to "Next Target",
            "required_count" to "Required",
            "read_count" to "Scanned",
            "sheets" to "pcs",
            "read_kanban" to "Please scan the child kanban QR code",
            "check_in_progress" to "Kanban check in progress.Please\n scan the required number of QR codes",

            "check_excluded" to "This child kanban is not included in the changeover check",
            "not_check_target" to "This item is not a check target for the selected parent part number",
            "match_reset" to "Match Reset",
            "reset_all" to "Reset All",
            "supply_cycle" to "Supply cycle target",
            "shopping_elapsed" to "Elapsed time",
            "cycle_unset" to "Not set",
            "time_minutes" to " min ",
            "time_seconds" to " s",
        ),

        "km" to mapOf(
            "read" to "ស្កេន",
            "reading" to "កំពុងស្កេន...",
            "parent_wait" to "សូមស្កេន QR កូដផលិតផលមេ",
            "part_wait" to "រង់ចាំ QR គ្រឿងបន្លាស់",
            "location_wait" to "រង់ចាំ QR ទីតាំង",
            "read_location" to "សូមស្កេន QR ទីតាំង",
            "success" to "ផ្គូផ្គងបានជោគជ័យ!",
            "success_status" to "ផ្គូផ្គងជោគជ័យ!",
            "next_part" to "សូមស្កេន QR គ្រឿងបន្លាស់បន្ទាប់",
            "mismatch" to "QR ទីតាំងមិនត្រូវគ្នាទេ។\nសូមស្កេន QR ត្រឹមត្រូវ។",
            "mismatch_toast" to "QR ទីតាំងមិនត្រូវគ្នា",
            "ok" to "ត្រឹមត្រូវ",
            "part_name" to "ឈ្មោះគ្រឿងបន្លាស់",
            "part_code" to "លេខកូដគ្រឿងបន្លាស់",
            "location" to "លេខទីតាំង",
            "Supply_number" to "លេខផ្គត់ផ្គង់",
            "parent" to "លេខផលិតផលមេ",
            "reset" to "កំណត់ឡើងវិញ",
            "parent_part" to "លេខផលិតផលមេ",
            "back" to "ម៉ឺនុយ",
            "cycle" to "វដ្ត",
            "standard" to "ស្តង់ដារ",
            "unknown" to "មិនស្គាល់ឈ្មោះ",
            "not_registered" to "មិនបានចុះបញ្ជី",
            "no_excel" to "មិនទាន់បានផ្ទុកទិន្នន័យ Excel",

            "kanban_check" to "ការត្រួតពិនិត្យកាន់បាន",
            "complete_count" to "បានបញ្ចប់",
            "next_target" to "គោលដៅបន្ទាប់",
            "required_count" to "ចំនួនត្រូវការ",
            "read_count" to "បានស្កេន",
            "sheets" to "សន្លឹក",
            "read_kanban" to "សូមស្កេន QR កូដកាន់បានរបស់គ្រឿងបន្លាស់",
            "check_in_progress" to "កំពុងត្រួតពិនិត្យកាន់បាន\nសូមស្កេន QR កូដតាមចំនួនដែលត្រូវការ",

            "check_excluded" to "កាន់បានគ្រឿងបន្លាស់នេះមិនស្ថិតក្នុងការត្រួតពិនិត្យប្តូរម៉ូដែលទេ",
            "not_check_target" to "ធាតុនេះមិនស្ថិតក្នុងគោលដៅត្រួតពិនិត្យសម្រាប់លេខផលិតផលមេនេះទេ",
            "match_reset" to "ផ្គូផ្គង\nឡើងវិញ",
            "reset_all" to "ទាំងអស់\nឡើងវិញ",
            "supply_cycle" to "ពេលវេលាគោលដៅសម្រាប់ផ្គត់ផ្គង់",
            "shopping_elapsed" to "ពេលវេលាដែលបានកន្លងផុត",
            "cycle_unset" to "មិនទាន់កំណត់",
            "time_minutes" to " នាទី ",
            "time_seconds" to " វិនាទី",
        )
    )

    private fun t(key: String): String {
        return translations[currentLanguage]?.get(key)
            ?: translations["ja"]?.get(key)
            ?: key
    }

    // =========================================================
// 言語設定画面への反映
// =========================================================

    private fun setupLanguageSpinner() {

        val spinner = findViewById<Spinner>(
            R.id.languageSpinner
        )

        val savedLanguage = currentLanguage

        val position = when (savedLanguage) {
            "km" -> 1
            "en" -> 2
            else -> 0
        }

        spinner.setSelection(position, false)

        spinner.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {

                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    val language = when (position) {
                        1 -> "km"
                        2 -> "en"
                        else -> "ja"
                    }

                    if (language != currentLanguage) {
                        saveLanguage(language)
                    }
                }

                override fun onNothingSelected(
                    parent: AdapterView<*>?
                ) {}
            }
    }

    // =========================================================
// 言語変更後の画面更新
// =========================================================

    private fun updateLanguage() {

        binding.modeText.text = t("standard")
        binding.readButton.text = t("read")
        binding.backButton.text = t("back")
        binding.resetParentButton.text = t("reset_all")
        binding.resetMatchButton.text = t("match_reset")
        binding.shelfMapButton.text = t("cycle")
        updateSupplyCycle()
        updateShoppingElapsed()

        binding.parentCodeText.text =
            "${t("parent")}：$parentCode"

        if (!isParentConfirmed) {

            binding.statusText.text = t("parent_wait")
            binding.topCodeText.text = t("parent_wait")

        } else if (isKanbanCheckMode) {

            showKanbanCheckProgress()

        } else if (selectedChildCode.isNotEmpty()) {

            binding.topCodeText.text =
                "${t("part_name")}：$selectedChildName\n" +
                        "${t("part_code")}：$selectedChildCode\n" +
                        "${t("location")}：$selectedLocationNumber"

            binding.bottomStatusText.text = t("location_wait")
            binding.statusText.text = t("read_location")

        } else {

            binding.topCodeText.text = t("part_wait")
            binding.statusText.text = t("read_next_part")
        }
    }

    companion object {

        private const val REQUEST_CAMERA = 100
        private const val PREFS_NAME = "PracticalActivityPrefs"
        private const val KEY_PLANNED_PER_HOUR = "planned_per_hour"
        private const val KEY_MINIMUM_PARTS = "minimum_parts"
        private const val KEY_EXCEL_URI = "selected_excel_uri"

        private const val MODE_NAME = "買物"
        private const val TAG = "Practical"

        // 1回目のQR種類
        private const val SCAN_TYPE_NORMAL = "NORMAL"
        private const val SCAN_TYPE_GS = "GS"
        private const val SCAN_TYPE_LOCATION = "LOCATION"

        // =========================================================
        // 音・バイブレーション機能 ON/OFF設定
        // =========================================================

        // 照合完了音
        private const val ENABLE_OK_SOUND = true

        // 照合不一致音
        private const val ENABLE_NG_SOUND = true

        // 照合不一致時のバイブレーション
        private const val ENABLE_NG_VIBRATION = true

    }

    // 照合成功後の表示リセット
    private val mainHandler = Handler(Looper.getMainLooper())

    // 端末の時刻変更に影響されない時計で計測する
    private var shoppingStartedAtMs: Long? = null
    private var stoppedElapsedMs: Long? = null

    private val elapsedRefresh = object : Runnable {
        override fun run() {
            updateShoppingElapsed()

            if (shoppingStartedAtMs != null && stoppedElapsedMs == null) {
                mainHandler.postDelayed(this, 20L)
            }
        }
    }

    private fun updateShoppingElapsed() {
        val elapsedMs = stoppedElapsedMs ?: shoppingStartedAtMs?.let {
            SystemClock.elapsedRealtime() - it
        } ?: 0L

        val centiseconds = elapsedMs / 10L
        val minutes = centiseconds / 6000L
        val seconds = centiseconds / 100L % 60L
        val fraction = centiseconds % 100L

        binding.shoppingElapsedText.text = if (minutes == 0L) {
            String.format(Locale.JAPAN, "経過秒数  %d.%02d 秒", seconds, fraction)
        } else {
            String.format(Locale.JAPAN, "経過秒数  %d分%02d.%02d秒", minutes, seconds, fraction)
        }
    }

    private fun toggleShoppingElapsed() {
        val startedAtMs = shoppingStartedAtMs ?: return
        val now = SystemClock.elapsedRealtime()
        val pausedMs = stoppedElapsedMs

        if (pausedMs == null) {
            stoppedElapsedMs = now - startedAtMs
            mainHandler.removeCallbacks(elapsedRefresh)
            updateShoppingElapsed()
        } else {
            shoppingStartedAtMs = now - pausedMs
            stoppedElapsedMs = null
            mainHandler.removeCallbacks(elapsedRefresh)
            elapsedRefresh.run()
        }
    }

    private fun formatShoppingTime(centiseconds: Long): String {
        val minutes = centiseconds / 6000L
        val seconds = centiseconds / 100L % 60L
        val fraction = centiseconds % 100L

        return if (minutes == 0L) {
            String.format(
                Locale.ROOT, "%d.%02d%s",
                seconds, fraction, t("time_seconds")
            )
        } else {
            String.format(
                Locale.ROOT, "%d%s%02d.%02d%s",
                minutes, t("time_minutes"), seconds, fraction, t("time_seconds")
            )
        }
    }

    private fun updateSupplyCycle() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val planned = prefs.getInt(KEY_PLANNED_PER_HOUR, 0)
        val minimum = prefs.getInt(KEY_MINIMUM_PARTS, 0)

        val value = if (planned > 0 && minimum > 0) {
            val centiseconds = (minimum * 360_000L + planned / 2L) / planned
            formatShoppingTime(centiseconds)
        } else {
            t("cycle_unset")
        }

        binding.supplyCycleText.text = "${t("supply_cycle")}  $value"
    }


    private fun showCycleSettings() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (24 * resources.displayMetrics.density).toInt()
            setPadding(padding, 0, padding, 0)
        }
        val plannedInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            val saved = prefs.getInt(KEY_PLANNED_PER_HOUR, 0)
            if (saved > 0) setText(saved.toString())
        }
        val minimumInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            val saved = prefs.getInt(KEY_MINIMUM_PARTS, 0)
            if (saved > 0) setText(saved.toString())
        }
        fields.addView(TextView(this).apply { text = "計画生産数（個／時間）" })
        fields.addView(plannedInput)
        fields.addView(TextView(this).apply { text = "最小部品数（個）" })
        fields.addView(minimumInput)

        val dialog = AlertDialog.Builder(this)
            .setTitle("サイクル設定")
            .setView(fields)
            .setNegativeButton("キャンセル", null)
            .setPositiveButton("保存", null)
            .create()
        dialog.show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val planned = plannedInput.text.toString().toIntOrNull()
            val minimum = minimumInput.text.toString().toIntOrNull()

            when {
                planned == null || planned <= 0 ->
                    plannedInput.error = "1以上の整数を入力してください"
                minimum == null || minimum <= 0 ->
                    minimumInput.error = "1以上の整数を入力してください"
                else -> {
                    prefs.edit()
                        .putInt(KEY_PLANNED_PER_HOUR, planned)
                        .putInt(KEY_MINIMUM_PARTS, minimum)
                        .apply()
                    updateSupplyCycle()
                    dialog.dismiss()
                }
            }
        }
    }

    private val clearCompletionRunnable = Runnable {
        if (
            !isFinishing &&
            !isDestroyed &&
            isParentConfirmed &&
            !isKanbanCheckMode &&
            selectedChildCode.isNotEmpty()
        ) {
            selectedChildCode = ""
            selectedChildName = ""
            selectedLocationNumber = ""
            selectedSupplyNumber = ""
            firstScanType = ""

            binding.topCodeText.text = t("part_wait")

            binding.statusText.text = t("read_next_part")

            topPanel.setBackgroundColor(Color.WHITE)
            binding.topCodeText.setTextColor(Color.BLACK)

            binding.bottomStatusText.setTextColor(Color.BLACK)

            binding.statusText.text =t("next_part")
        }
    }

    // =========================================================
    // onCreate
    // =========================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityPracticalBinding.inflate(layoutInflater)
        setContentView(binding.root)
        updateSupplyCycle()

        binding.shoppingElapsedText.setOnClickListener {
            toggleShoppingElapsed()
        }

        // ActivityResultLauncherはonCreate内で登録する
        excelFilePicker = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri: Uri? ->
            if (uri == null) {
                Log.d("Practical", "Excelファイル選択はキャンセルされました")
                binding.statusText.text = "parts.xlsx を選択してください。読み取りボタンから再選択できます。"
                binding.readButton.isEnabled = true
            } else {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (e: Exception) {
                    Log.w("Practical", "Excelファイルの永続アクセス権を取得できませんでした", e)
                }

                getSharedPreferences("PracticalActivityPrefs", MODE_PRIVATE)
                    .edit()
                    .putString("selected_excel_uri", uri.toString())
                    .apply()

                loadExcelData(uri)
            }
        }

        loadLanguage()
        setupLanguageSpinner()

        cameraExecutor = Executors.newSingleThreadExecutor()

        // 音声初期化
        try {
            toneGenerator = ToneGenerator(
                AudioManager.STREAM_NOTIFICATION,
                100
            )
        } catch (e: Exception) {
            Log.e(TAG, "音声初期化失敗", e)
        }

        topPanel = findViewById(R.id.topPanel)

// 画面の文字を翻訳辞書から取得
        binding.modeText.text = t("standard")
        binding.readButton.text = t("read")

        binding.statusText.text = t("parent_wait")

        binding.parentCodeText.text = t("parent") + "："

        binding.splitView.visibility = View.GONE

        binding.topCodeText.text = t("parent_wait")

        topPanel.setBackgroundColor(Color.WHITE)

        binding.bottomStatusText.text = ""

// 戻るボタンの動作
        binding.backButton.text = t("back")
        binding.backButton.setOnClickListener {
            finish()
        }

// 読み取りボタンの動作
        binding.readButton.setOnClickListener {
            if (isExcelLoaded) requestScan() else selectExcelFile()
        }

// =========================================================
// 照合リセットボタン
// =========================================================

        binding.resetMatchButton.text = t("match_reset")

        binding.resetMatchButton.setOnClickListener {

            mainHandler.removeCallbacks(clearCompletionRunnable)

            resetMatchState()

            Toast.makeText(
                this,
                "照合データをリセットしました",
                Toast.LENGTH_SHORT
            ).show()
        }

// =========================================================
// 全てリセットボタン
// 1秒長押しで実行
// =========================================================

        binding.resetParentButton.text = t("reset_all")

        var longPressTriggered = false

        val resetAllRunnable = Runnable {

            longPressTriggered = true

            mainHandler.removeCallbacks(clearCompletionRunnable)

            resetPracticalState()

            Toast.makeText(
                this,
                "全てのデータをリセットしました",
                Toast.LENGTH_SHORT
            ).show()

            Log.d(TAG, "全てリセット実行")
        }

        binding.resetParentButton.setOnTouchListener { view, event ->

            when (event.action) {

                MotionEvent.ACTION_DOWN -> {

                    longPressTriggered = false

                    // 1秒後に全てリセット
                    mainHandler.postDelayed(
                        resetAllRunnable,
                        1000L
                    )

                    true
                }

                MotionEvent.ACTION_MOVE -> {

                    // ボタンの外に指が移動したらキャンセル
                    if (
                        event.x < 0 ||
                        event.y < 0 ||
                        event.x > view.width ||
                        event.y > view.height
                    ) {
                        mainHandler.removeCallbacks(resetAllRunnable)
                    }

                    true
                }

                MotionEvent.ACTION_UP -> {

                    // 指を離したら長押し処理を解除
                    mainHandler.removeCallbacks(resetAllRunnable)

                    true
                }

                MotionEvent.ACTION_CANCEL -> {

                    mainHandler.removeCallbacks(resetAllRunnable)

                    true
                }

                else -> true
            }
        }

        binding.shelfMapButton.setOnClickListener {
            showCycleSettings()
        }
        updateLanguage()

        // Excel読み込みとカメラ権限確認は独立して実行する
        binding.readButton.isEnabled = true
        checkCameraPermission()
    }

    // =========================================================
    // Excelファイル選択（Android標準ファイルピッカー）
    // =========================================================

    private fun selectExcelFile() {
        excelFilePicker.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel",
                "application/octet-stream"
            )
        )
    }

    private fun loadSavedExcelOrSelect() {
        val savedUri = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getString(KEY_EXCEL_URI, null)

        if (savedUri.isNullOrBlank()) {
            binding.statusText.text = "parts.xlsx を選択してください。"
            selectExcelFile()
            return
        }

        loadExcelData(Uri.parse(savedUri))
    }

    // =========================================================
    // カメラ権限
    // =========================================================

    private fun checkCameraPermission() {
        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            initCamera()
            loadSavedExcelOrSelect()
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CAMERA),
                REQUEST_CAMERA
            )
        }
    }

    // =========================================================
    // 権限取得結果
    // =========================================================

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        when (requestCode) {
            REQUEST_CAMERA -> {
                if (
                    grantResults.isNotEmpty() &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED
                ) {
                    initCamera()
                } else {
                    binding.statusText.text =
                        "カメラの使用が許可されていません"

                    Toast.makeText(
                        this,
                        "QR読み取りにはカメラ権限が必要です",
                        Toast.LENGTH_LONG
                    ).show()
                }
                // カメラ権限の結果が確定してからExcel選択画面を開く
                loadSavedExcelOrSelect()
            }
        }
    }

    // =========================================================
    // Excel読み込み
    //
    // A列：親品番
    // B列：子品番
    // C列：部品名
    // D列：ロケNo.
    // E列：既存情報（保持）
    // F列：子かんばん枚数（0～2）
    // 1行目：見出し
    // =========================================================

    private fun loadExcelData(uri: Uri) {
        val loadedAllChildren = mutableSetOf<String>()
        val loadedSupplyNumbers = mutableMapOf<String, String>()

        Log.d(TAG, "Excel URI: $uri")

        try {
            val loadedChildren =
                mutableMapOf<String, MutableSet<String>>()

            val loadedKanbanCounts =
                mutableMapOf<String, MutableMap<String, Int>>()

            val loadedChildNames =
                mutableMapOf<String, String>()

            val loadedLocationNumbers =
                mutableMapOf<String, String>()

            val inputStream = contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("選択したExcelファイルを開けません")

            inputStream.use { stream ->
                XSSFWorkbook(stream).use { workbook ->

                    if (workbook.numberOfSheets == 0) {
                        throw IllegalStateException(
                            "Excelにシートがありません"
                        )
                    }

                    val sheet = workbook.getSheetAt(0)

                    for (i in 1..sheet.lastRowNum) {
                        val row = sheet.getRow(i) ?: continue

                        // A列：親品番
                        val parent =
                            getCellValue(row.getCell(0)).trim()

                        // B列：子品番
                        val child =
                            getCellValue(row.getCell(1)).trim()

                        // C列：部品名
                        val childName =
                            getCellValue(row.getCell(2)).trim()

                        // D列：ロケNo.
                        val locationNumber =
                            getCellValue(row.getCell(3)).trim()

                        // E列：供給番号
                        val supplyNumber =
                            getCellValue(row.getCell(4)).trim()

                        // F列：子かんばん枚数
                        val kanbanCountText =
                            getCellValue(row.getCell(5)).trim()

                        if (parent.isEmpty() || child.isEmpty()) {
                            continue
                        }

                        // F列：子かんばん枚数
                        // 0または1のみ許可
                        if (
                            kanbanCountText.isEmpty() ||
                            !kanbanCountText.matches(Regex("[01]"))
                        ) {
                            throw IllegalStateException(
                                "${i + 1}行目のF列が不正です。" +
                                        "子品番=$child、値='$kanbanCountText'。" +
                                        "F列には0または1を入力してください。"
                            )
                        }

                        val parentKey = normalizeCode(parent)
                        val childKey = normalizeCode(child)
                        val kanbanCount = kanbanCountText.toInt()

                        // Excel全体の子品番一覧に登録
                        loadedAllChildren.add(childKey)

                        // 親品番と子品番を紐づける
                        loadedChildren
                            .getOrPut(parentKey) {
                                mutableSetOf()
                            }
                            .add(child)

                        // 親品番ごとの子かんばん枚数を保存
                        val countsForParent =
                            loadedKanbanCounts.getOrPut(parentKey) {
                                mutableMapOf()
                            }

                        // 同じ親品番・子品番の枚数設定が
                        // Excel内で食い違っていないか確認
                        val previousCount =
                            countsForParent[childKey]

                        if (
                            previousCount != null &&
                            previousCount != kanbanCount
                        ) {
                            throw IllegalStateException(
                                "${i + 1}行目の子かんばん枚数が、" +
                                        "同じ親品番・子品番の設定と一致しません。" +
                                        "親品番=$parent、子品番=$child"
                            )
                        }

                        countsForParent[childKey] = kanbanCount

                        // 子品番と部品名を紐づける
                        if (childName.isNotEmpty()) {
                            loadedChildNames[childKey] = childName
                        }

                        // 子品番とロケNo.を紐づける
                        if (locationNumber.isNotEmpty()) {
                            loadedLocationNumbers[childKey] = locationNumber
                        }

                        // 子品番と供給番号を紐づける
                        if (supplyNumber.isNotEmpty()) {
                            loadedSupplyNumbers[childKey] = supplyNumber
                        }

                    }
                }
            }

            // 読み込んだデータを反映
            parentChildren.clear()
            parentChildren.putAll(loadedChildren)

            parentChildKanbanCounts.clear()
            parentChildKanbanCounts.putAll(loadedKanbanCounts)

            childNames.clear()
            childNames.putAll(loadedChildNames)

            childLocationNumbers.clear()
            childLocationNumbers.putAll(loadedLocationNumbers)

            childSupplyNumbers.clear()
            childSupplyNumbers.putAll(loadedSupplyNumbers)

            allChildren.clear()
            allChildren.addAll(loadedAllChildren)

            isExcelLoaded = true
            binding.readButton.isEnabled = true

            binding.statusText.text =t("parent_wait")

            Log.d(
                TAG,
                "Excel読み込み成功: ${parentChildren.size}種類の親品番"
            )

        } catch (e: Exception) {
            isExcelLoaded = false
            binding.readButton.isEnabled = true

            binding.statusText.text =
                "Excelの読み込みに失敗しました。読み取りボタンから再選択してください。\n${e.message ?: ""}"

            Log.e(TAG, "Excel読み込み失敗", e)

            Toast.makeText(
                this,
                "parts.xlsx の内容・形式を確認してください",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // =========================================================
    // Excelセルの値取得
    // =========================================================

    private fun getCellValue(cell: Cell?): String {
        if (cell == null) return ""

        return when (cell.cellType) {
            CellType.STRING -> cell.stringCellValue.trim()

            CellType.NUMERIC -> {
                val value = cell.numericCellValue

                if (value == value.toLong().toDouble()) {
                    value.toLong().toString()
                } else {
                    value.toString()
                }
            }

            CellType.BOOLEAN ->
                cell.booleanCellValue.toString()

            CellType.FORMULA -> {
                when (cell.cachedFormulaResultType) {
                    CellType.STRING ->
                        cell.stringCellValue.trim()

                    CellType.NUMERIC -> {
                        val value = cell.numericCellValue

                        if (value == value.toLong().toDouble()) {
                            value.toLong().toString()
                        } else {
                            value.toString()
                        }
                    }

                    else -> cell.toString().trim()
                }
            }

            else -> cell.toString().trim()
        }
    }

    // =========================================================
    // 品番比較用
    // =========================================================

    private fun normalizeCode(code: String): String {
        return code.trim().uppercase(Locale.ROOT)
    }

// =========================================================
// 読み取り要求
// =========================================================

    private fun requestScan() {
        if (!isExcelLoaded) {
            Toast.makeText(
                this,
                "Excelを読み込めていません",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (!isCameraRunning) {
            Toast.makeText(
                this,
                "カメラを起動しています。少しお待ちください",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (isNavigating) return
        if (isScanRequested || isProcessingScan) return

        isScanRequested = true
        binding.readButton.isEnabled = false
        binding.readButton.text = t("reading")
    }

// =========================================================
// 読み取りボタンを待機状態に戻す
// =========================================================

    private fun finishScanButton() {
        isScanRequested = false

        if (!isFinishing && !isDestroyed && !isNavigating) {
            binding.readButton.isEnabled = true
            binding.readButton.text = t("read")
        }
    }
// =========================================================
// 照合完了音
// =========================================================

    private fun playOkSound() {
        if (!ENABLE_OK_SOUND) return

        try {
            toneGenerator?.startTone(
                ToneGenerator.TONE_DTMF_5,
                100
            )

            mainHandler.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    toneGenerator?.startTone(
                        ToneGenerator.TONE_DTMF_9,
                        180
                    )
                }
            }, 120L)

        } catch (e: Exception) {
            Log.e(TAG, "GO音再生失敗", e)
        }
    }


// =========================================================
// 照合不一致音
// =========================================================

    private fun playNgSound() {
        if (!ENABLE_NG_SOUND) return

        try {
            toneGenerator?.startTone(
                ToneGenerator.TONE_CDMA_ABBR_ALERT,
                500
            )
        } catch (e: Exception) {
            Log.e(TAG, "NG音再生失敗", e)
        }
    }

// =========================================================
// 照合不一致時のバイブレーション
// =========================================================

    private fun vibrateNg() {
        if (!ENABLE_NG_VIBRATION) return

        try {
            val vibrator =
                getSystemService(Vibrator::class.java)

            if (vibrator?.hasVibrator() == true) {

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(
                        VibrationEffect.createOneShot(
                            300,
                            VibrationEffect.DEFAULT_AMPLITUDE
                        )
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(300)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "バイブレーション失敗", e)
        }
    }

// =========================================================
// カメラ初期化
// =========================================================

    private fun initCamera() {
        val future = ProcessCameraProvider.getInstance(this)

        future.addListener(
            {
                try {
                    cameraProvider = future.get()
                    startCamera()
                } catch (e: Exception) {
                    Log.e(TAG, "カメラ初期化失敗", e)
                    binding.statusText.text =
                        "カメラを初期化できませんでした"
                }
            },
            ContextCompat.getMainExecutor(this)
        )
    }

// =========================================================
// カメラ開始
// =========================================================

    private fun startCamera() {
        if (isCameraRunning) return

        val provider = cameraProvider ?: return

        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        try {
            provider.unbindAll()

            val preview = Preview.Builder()
                .build()
                .also {
                    it.setSurfaceProvider(
                        binding.previewView.surfaceProvider
                    )
                }

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(
                    ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                )
                .build()

            val scanner = BarcodeReader(
                BarcodeReader.Options(
                    formats = setOf(
                        BarcodeReader.Format.QR_CODE,
                        BarcodeReader.Format.MICRO_QR_CODE
                    ),
                    tryHarder = true,
                    tryRotate = true,
                    textMode = BarcodeReader.TextMode.PLAIN
                )
            )

            val currentSessionId = cameraSessionId

            analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                if (
                    currentSessionId != cameraSessionId ||
                    !isScanRequested ||
                    isProcessingScan
                ) {
                    imageProxy.close()
                    return@setAnalyzer
                }

                isProcessingScan = true

                val scanned = try {
                    scanner.read(imageProxy)
                        .asSequence()
                        .mapNotNull { result ->
                            val text = result.text?.trim().orEmpty()

                            if (text.isEmpty()) {
                                null
                            } else {
                                text to (result.format == BarcodeReader.Format.MICRO_QR_CODE)
                            }
                        }
                        .firstOrNull()
                } catch (e: Exception) {
                    Log.e(TAG, "QR解析失敗", e)
                    null
                } finally {
                    imageProxy.close()
                }

                if (scanned == null) {
                    if (currentSessionId == cameraSessionId) {
                        isProcessingScan = false
                    }
                    return@setAnalyzer
                }

                val (code, isMicroQr) = scanned

                runOnUiThread {
                    if (currentSessionId != cameraSessionId) {
                        return@runOnUiThread
                    }

                    try {
                        if (isScanRequested && !isFinishing && !isDestroyed) {
                            isScanRequested = false
                            try {
                                processScannedCode(code, isMicroQr)
                            } finally {
                                finishScanButton()
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "QRコード処理失敗", e)
                    } finally {
                        if (currentSessionId == cameraSessionId) {
                            isProcessingScan = false
                        }
                    }
                }
            }

            provider.bindToLifecycle(
                this,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                analysis
            )

            isCameraRunning = true
        } catch (e: Exception) {
            isCameraRunning = false
            Log.e(TAG, "カメラ起動失敗", e)

            binding.statusText.text =
                "カメラを起動できませんでした"
        }
    }

// =========================================================
// QRコード処理の振り分け
// =========================================================

    private fun processScannedCode(rawCode: String, isMicroQr: Boolean) {
        val code = rawCode.trim()

        if (code.isEmpty() || isNavigating) return

        when {
            !isParentConfirmed -> processParentCode(code)
            isKanbanCheckMode -> processKanbanCode(code)
            else -> processChildCode(code, isMicroQr)
        }
    }

// =========================================================
// 親品番処理
// =========================================================

    private fun processParentCode(qrCode: String) {
        val extractedCode = extractParentCode(qrCode)
        val parentKey = normalizeCode(extractedCode)

        val children = parentChildren[parentKey]

        if (children.isNullOrEmpty()) {
            parentCode = ""

            // 親かんばん読み取り不一致音
            playNgSound()

            // バイブレーション
            vibrateNg()

            selectedChildCode = ""
            isParentConfirmed = false

            binding.parentCodeText.text = t("parent")+"："
            binding.splitView.visibility = View.GONE

            binding.topCodeText.text =
                "親品番のQRコードを\n読み込んでください"

            topPanel.setBackgroundColor(Color.WHITE)

            binding.bottomStatusText.text = ""
            binding.statusText.text =
                "親品番が登録されていません"

            Toast.makeText(
                this,
                "親品番が parts.xlsx に登録されていません",
                Toast.LENGTH_LONG
            ).show()

            Log.w(TAG, "親品番なし: $extractedCode")
            return
        }

        parentCode = extractedCode
        stoppedElapsedMs = null
        shoppingStartedAtMs = SystemClock.elapsedRealtime()
        mainHandler.removeCallbacks(elapsedRefresh)
        elapsedRefresh.run()

        selectedChildCode = ""

        // 親かんばん読み取り成功音
        playOkSound()

        selectedChildName = ""
        selectedLocationNumber = ""
        selectedSupplyNumber = ""

        firstScanType = ""

        isParentConfirmed = true

        binding.parentCodeText.text = t("parent")+"：$parentCode"
        binding.splitView.visibility = View.VISIBLE

        prepareKanbanCheck(parentKey)

        HistoryManager.addHistory(
            this,
            mode = MODE_NAME,
            action = "親品番決定",
            parentCode = parentCode,
            method = "QR"
        )

        Log.d(TAG, "親品番確定: $parentCode")
    }

// =========================================================
// 子かんばんチェック対象の準備
// =========================================================

    private fun prepareKanbanCheck(parentKey: String) {
        requiredKanbanCounts.clear()
        scannedKanbanCounts.clear()

        val counts = parentChildKanbanCounts[parentKey]
            ?: emptyMap<String, Int>()

        for ((childKey, count) in counts) {
            if (count > 0) {
                requiredKanbanCounts[childKey] = count
                scannedKanbanCounts[childKey] = 0
            }
        }

        if (requiredKanbanCounts.isEmpty()) {
            isKanbanCheckMode = false

            binding.topCodeText.text = t("part_wait")
            topPanel.setBackgroundColor(Color.WHITE)
            binding.topCodeText.setTextColor(Color.BLACK)

            binding.bottomStatusText.text = ""

            binding.statusText.text =
                "子かんばんチェック対象なし\n部品QRを読み取ってください"

            Log.d(TAG, "子かんばんチェック対象なし")
            return
        }

        isKanbanCheckMode = true
        showKanbanCheckProgress()

        Log.d(
            TAG,
            "子かんばんチェック開始: ${requiredKanbanCounts.size}種類"
        )
    }

// =========================================================
// 子かんばんQR処理
//
// QR内容：B列の子品番そのもの
// 必要枚数2の場合、同じQRを2回読み取る
// =========================================================

    private fun processKanbanCode(code: String) {
        val childKey = normalizeCode(code)

        val requiredCount = requiredKanbanCounts[childKey]

        if (requiredCount == null) {

            binding.statusText.text = t("check_excluded")

            // NG音
            playNgSound()

            // バイブレーション
            vibrateNg()

            Toast.makeText(
                this,
                t("not_check_target"),
                Toast.LENGTH_SHORT
            ).show()

            HistoryManager.addHistory(
                this,
                mode = MODE_NAME,
                action = "対象外子かんばん",
                parentCode = parentCode,
                childCode = code,
                method = "QR"
            )
            Log.w(TAG, "対象外子かんばん: $code")

            return
        }


        val scannedCount = scannedKanbanCounts[childKey] ?: 0

        if (scannedCount >= requiredCount) {
            binding.statusText.text =
                "この子かんばんは必要枚数分チェック済みです"

            // NG音
            playNgSound()

            // バイブレーション
            vibrateNg()

            Toast.makeText(
                this,
                "この子かんばんはチェック済みです",
                Toast.LENGTH_SHORT
            ).show()

            return
        }

        scannedKanbanCounts[childKey] = scannedCount + 1

        // GO音
        playOkSound()

        HistoryManager.addHistory(
            this,
            mode = MODE_NAME,
            action = "子かんばん読取",
            parentCode = parentCode,
            childCode = code,
            method = "QR"
        )

        Log.d(
            TAG,
            "子かんばん読取: $code " +
                    "${scannedCount + 1}/$requiredCount"
        )

        if (isKanbanCheckComplete()) {
            finishKanbanCheck()
        } else {
            showKanbanCheckProgress()
        }
    }

// =========================================================
// 子かんばんの全件完了判定
// =========================================================

    private fun isKanbanCheckComplete(): Boolean {
        if (requiredKanbanCounts.isEmpty()) return true

        return requiredKanbanCounts.all { (childKey, required) ->
            (scannedKanbanCounts[childKey] ?: 0) >= required
        }
    }

// =========================================================
// 子かんばんチェックの進捗表示
// =========================================================

    private fun showKanbanCheckProgress() {
        isKanbanCheckMode = true

        val totalRequired = requiredKanbanCounts.values.sum()
        val totalScanned = scannedKanbanCounts.values.sum()

        val nextChild = requiredKanbanCounts.keys.firstOrNull { childKey ->
            (scannedKanbanCounts[childKey] ?: 0) <
                    (requiredKanbanCounts[childKey] ?: 0)
        }

        val nextRequired = nextChild?.let {
            requiredKanbanCounts[it] ?: 0
        } ?: 0

        val nextScanned = nextChild?.let {
            scannedKanbanCounts[it] ?: 0
        } ?: 0

        val nextChildName = nextChild?.let {
            childNames[it] ?: "名前未登録"
        } ?: ""

        topPanel.setBackgroundColor(Color.rgb(255, 244, 214))
        binding.topCodeText.setTextColor(Color.BLACK)
        binding.topCodeText.text =
            "${t("kanban_check")}\n" +
                    "${t("complete_count")}：$totalScanned / $totalRequired ${t("sheets")}\n" +
                    "${t("next_target")}：$nextChildName\n" +
                    "${t("part_code")}：${nextChild ?: ""}\n" +
                    "${t("required_count")}：$nextRequired ${t("sheets")}\n" +
                    "${t("read_count")}：$nextScanned ${t("sheets")}"

        binding.bottomStatusText.text = t("read_kanban")

        binding.bottomStatusText.setTextColor(Color.BLACK)

        binding.statusText.text = t("check_in_progress")
    }

// =========================================================
// 子かんばんチェック完了
// =========================================================

    private fun finishKanbanCheck() {
        isKanbanCheckMode = false

        val totalRequired = requiredKanbanCounts.values.sum()

        topPanel.setBackgroundColor(Color.rgb(20, 145, 75))

        binding.topCodeText.text =
            "✓\n段替えチェック完了！\n" +
                    "子かんばん：$totalRequired 枚"

        binding.topCodeText.setTextColor(Color.WHITE)

        binding.bottomStatusText.text = "OK"
        binding.bottomStatusText.setTextColor(Color.rgb(20, 145, 75))

        binding.statusText.text =
            "段替えチェック完了\n部品QRを読み取ってください"

        HistoryManager.addHistory(
            this,
            mode = MODE_NAME,
            action = "子かんばんチェック完了",
            parentCode = parentCode,
            method = "QR"
        )

        Toast.makeText(
            this,
            "子かんばんチェック完了",
            Toast.LENGTH_SHORT
        ).show()

        Log.d(TAG, "子かんばんチェック完了: 親品番=$parentCode")

        mainHandler.removeCallbacks(clearCompletionRunnable)

        mainHandler.postDelayed({
            if (
                !isFinishing &&
                !isDestroyed &&
                isParentConfirmed &&
                !isKanbanCheckMode
            ) {
                binding.topCodeText.text = t("part_wait")
                topPanel.setBackgroundColor(Color.WHITE)
                binding.topCodeText.setTextColor(Color.BLACK)

                binding.bottomStatusText.text = ""
                binding.bottomStatusText.setTextColor(Color.BLACK)

                binding.statusText.text =
                    "部品QRを読み取ってください"
            }
        }, 1200L)
    }

// =========================================================
// 通常の買物処理
//
// 1回目：通常QR・GS形式QR・ロケQR
// 2回目：1回目のQR種類に応じて照合
// =========================================================

    private fun processChildCode(code: String, isMicroQr: Boolean) {

        // =====================================================
        // 1回目の読み取り
        // =====================================================

        if (selectedChildCode.isEmpty()) {

            val isGsFormat = code.contains('\u001D')

            var matchedChild = ""
            var scanType = ""

            // -------------------------------------------------
            // ① GS形式QRの場合
            // -------------------------------------------------

            if (isGsFormat) {

                val extractedCode = extractGsChildCode(code)

                matchedChild = allChildren.firstOrNull {
                    normalizeCode(it) == normalizeCode(extractedCode)
                } ?: ""

                if (matchedChild.isNotEmpty()) {
                    scanType = SCAN_TYPE_GS
                }

            } else {

                // ---------------------------------------------
                // ② 通常の子品番QRの場合
                // ---------------------------------------------

                matchedChild = allChildren.firstOrNull {
                    normalizeCode(it) == normalizeCode(code)
                } ?: ""

                if (matchedChild.isNotEmpty()) {
                    scanType = SCAN_TYPE_NORMAL
                }

                // ---------------------------------------------
                // ③ ロケQRの場合
                // ---------------------------------------------

                if (matchedChild.isEmpty()) {

                    val locationEntry =
                        childLocationNumbers.entries.firstOrNull {
                            normalizeCode(it.value) == normalizeCode(code)
                        }

                    if (locationEntry != null) {

                        matchedChild = allChildren.firstOrNull {
                            normalizeCode(it) ==
                                    normalizeCode(locationEntry.key)
                        } ?: ""

                        if (matchedChild.isNotEmpty()) {
                            scanType = SCAN_TYPE_LOCATION
                        }
                    }
                }
            }

            // -------------------------------------------------
            // 対象QRが見つからない場合
            // -------------------------------------------------

            if (matchedChild.isEmpty()) {

                binding.statusText.text =
                    "登録されていないQRコードです"

                Toast.makeText(
                    this,
                    "対象外のQRコードです",
                    Toast.LENGTH_SHORT
                ).show()

                Log.w(TAG, "1回目QR不一致: $code")

                return
            }

            // -------------------------------------------------
            // 選択中の子品番を記憶
            // -------------------------------------------------

            selectedChildCode = matchedChild

            firstScanType = scanType

            firstScanPrefix = code.trim().take(6)

            val childKey = normalizeCode(selectedChildCode)

            selectedChildName =
                childNames[childKey] ?: "名前未登録"

            selectedLocationNumber =
                childLocationNumbers[childKey] ?: "未登録"

            selectedSupplyNumber =
                childSupplyNumbers[childKey] ?: ""

            // -------------------------------------------------
            // 画面表示
            // -------------------------------------------------

            binding.topCodeText.text =
                t("part_name") + "：$selectedChildName\n" +
                        t("part_code") + "：$selectedChildCode\n" +
                        t("location") + "：$selectedLocationNumber\n" +
                        t("Supply_number") + "：$selectedSupplyNumber"

            topPanel.setBackgroundColor(Color.GREEN)

            binding.topCodeText.setTextColor(Color.BLACK)

            binding.bottomStatusText.text = "2回目QR待ち"
            binding.bottomStatusText.setTextColor(Color.BLACK)

            binding.statusText.text =
                "2回目のQRを読み取ってください"

            HistoryManager.addHistory(
                this,
                mode = MODE_NAME,
                action = "子品番読取",
                parentCode = parentCode,
                childCode = code,
                method = "QR"
            )

            Log.d(TAG, "===== 1回目QR確定 =====")
            Log.d(TAG, "QR種類=$firstScanType")
            Log.d(TAG, "選択子品番=$selectedChildCode")
            Log.d(TAG, "ロケNo.=$selectedLocationNumber")
            Log.d(TAG, "供給番号=$selectedSupplyNumber")

            return
        }

        // =====================================================
        // 2回目の読み取り
        // =====================================================

        val expectedLocationCode =
            selectedLocationNumber.trim()

        val expectedSupplyCode =
            selectedSupplyNumber.trim()

        val scannedCode = code.trim()

        val isGsFormat =
            code.contains('\u001D')

        // -----------------------------------------------------
        // GS形式QRから品番抽出
        // -----------------------------------------------------

        val extractedGsCode =
            if (isGsFormat) {
                extractGsChildCode(code)
            } else {
                ""
            }

        // -----------------------------------------------------
        // 各QRの一致判定
        // -----------------------------------------------------

        // 通常の子品番QR
        val isNormalChildMatched =
            !isGsFormat &&
                    normalizeCode(scannedCode) ==
                    normalizeCode(selectedChildCode)

        // GS形式QR
        val isGsChildMatched =
            isGsFormat &&
                    extractedGsCode.isNotEmpty() &&
                    normalizeCode(extractedGsCode) ==
                    normalizeCode(selectedChildCode)

        // ロケNo.
        val isLocationMatched =
            expectedLocationCode.isNotEmpty() &&
                    expectedLocationCode != "未登録" &&
                    normalizeCode(scannedCode) ==
                    normalizeCode(expectedLocationCode)

        // 供給番号
        val isSupplyMatched =
            expectedSupplyCode.isNotEmpty() &&
                    normalizeCode(scannedCode) ==
                    normalizeCode(expectedSupplyCode)

        // -----------------------------------------------------
        // 1回目のQR種類によって2回目の判定を変更
        // -----------------------------------------------------

        val isMatched = if (isMicroQr) {
            firstScanPrefix.length == 6 && scannedCode == firstScanPrefix
        } else {
            when (firstScanType) {
                SCAN_TYPE_NORMAL ->
                    isGsChildMatched || isLocationMatched || isSupplyMatched

                SCAN_TYPE_GS ->
                    isNormalChildMatched || isLocationMatched

                SCAN_TYPE_LOCATION ->
                    isNormalChildMatched || isGsChildMatched

                else -> false
            }
        }

        // -----------------------------------------------------
        // 判定ログ
        // -----------------------------------------------------

        Log.d(TAG, "===== 2回目照合判定 =====")
        Log.d(TAG, "1回目QR種類=$firstScanType")
        Log.d(TAG, "GS形式=$isGsFormat")
        Log.d(TAG, "GS抽出品番=$extractedGsCode")
        Log.d(TAG, "選択中の子品番=$selectedChildCode")
        Log.d(TAG, "通常品番一致=$isNormalChildMatched")
        Log.d(TAG, "GS品番一致=$isGsChildMatched")
        Log.d(TAG, "ロケNo.一致=$isLocationMatched")
        Log.d(TAG, "供給番号一致=$isSupplyMatched")
        Log.d(TAG, "最終判定=$isMatched")

        // =====================================================
        // 照合成功
        // =====================================================

        if (isMatched) {

            Log.d(TAG, "★ 照合成功処理に入りました")

            mainHandler.removeCallbacks(clearCompletionRunnable)

            playOkSound()

            HistoryManager.addHistory(
                this,
                mode = MODE_NAME,
                action = "QR照合OK",
                parentCode = parentCode,
                childCode = code,
                method = "QR"
            )

            topPanel.setBackgroundColor(Color.rgb(20, 145, 75))

            binding.topCodeText.text =
                "✓\n照 合 完 了！\n部品品番：$selectedChildCode"

            binding.topCodeText.setTextColor(Color.WHITE)

            binding.bottomStatusText.text = "OK"
            binding.bottomStatusText.setTextColor(Color.rgb(20, 145, 75))

            binding.statusText.text = "照合成功！"

            Toast.makeText(
                this,
                "照合完了",
                Toast.LENGTH_SHORT
            ).show()

            Log.d(
                TAG,
                "照合完了: 親品番=$parentCode, 子品番=$selectedChildCode"
            )

            mainHandler.postDelayed(
                clearCompletionRunnable,
                1000L
            )

            return
        }

        // =====================================================
        // 照合不一致
        // =====================================================

        Log.w(TAG, "★ 照合NG処理に入りました")

        binding.statusText.text =
            "QRが一致しません。\n正しいQRを読んでください"

        playNgSound()

        vibrateNg()

        Toast.makeText(
            this,
            "QRが一致しません",
            Toast.LENGTH_SHORT
        ).show()

        HistoryManager.addHistory(
            this,
            mode = MODE_NAME,
            action = "QR照合不一致",
            parentCode = parentCode,
            childCode = code,
            method = "QR"
        )

        Log.w(
            TAG,
            "QR照合不一致: 1回目種類=$firstScanType, 読取値=$code"
        )
    }


    // =========================================================
// 照合リセット
// 親品番・子かんばんチェック状態は維持する
// =========================================================

    private fun resetMatchState() {

        // 読み取り状態解除
        isScanRequested = false

        // 1回目の読み取り情報を削除
        selectedChildCode = ""
        selectedChildName = ""
        selectedLocationNumber = ""
        selectedSupplyNumber = ""

        // 1回目のQR種類を削除
        firstScanType = ""

        // 完了表示タイマーを解除
        mainHandler.removeCallbacks(clearCompletionRunnable)

        // 親品番が確定している場合
        if (isParentConfirmed) {

            // 子かんばんチェック中の場合は維持
            if (isKanbanCheckMode) {

                showKanbanCheckProgress()

            } else {

                // 通常照合の待機状態に戻す
                binding.topCodeText.text = t("part_wait")

                topPanel.setBackgroundColor(Color.WHITE)

                binding.topCodeText.setTextColor(Color.BLACK)

                binding.bottomStatusText.text = ""

                binding.bottomStatusText.setTextColor(Color.BLACK)

                binding.statusText.text = t("next_part")
            }

        } else {

            // 親品番未確定の場合
            binding.topCodeText.text = t("parent_wait")

            binding.statusText.text = t("parent_wait")

            binding.bottomStatusText.text = ""

            topPanel.setBackgroundColor(Color.WHITE)

            binding.topCodeText.setTextColor(Color.BLACK)
        }

        // 読み取りボタンを有効化
        binding.readButton.isEnabled = true

        binding.readButton.text = t("read")

        Log.d(
            TAG,
            "照合リセット完了: 親品番=$parentCode, " +
                    "子かんばんチェック中=$isKanbanCheckMode"
        )
    }

// =========================================================
// 初期状態に戻す
// =========================================================

    private fun resetPracticalState() {
        shoppingStartedAtMs = null
        stoppedElapsedMs = null
        mainHandler.removeCallbacks(elapsedRefresh)
        updateShoppingElapsed()

        isScanRequested = false
        isNavigating = false

        parentCode = ""
        selectedChildCode = ""
        selectedChildName = ""
        selectedLocationNumber = ""
        selectedSupplyNumber = ""
        firstScanType = ""

        isParentConfirmed = false
        isKanbanCheckMode = false

        requiredKanbanCounts.clear()
        scannedKanbanCounts.clear()

        binding.modeText.text = t("standard")
        binding.readButton.text = t("read")

        binding.statusText.text = t("parent_wait")

        binding.parentCodeText.text = "${t("parent")}："

        binding.topCodeText.text = t("parent_wait")
        binding.readButton.isEnabled = true

        binding.splitView.visibility = View.GONE

        binding.topCodeText.setTextColor(Color.BLACK)
        topPanel.setBackgroundColor(Color.WHITE)

        binding.bottomStatusText.text = ""
        binding.bottomStatusText.setTextColor(Color.BLACK)
    }

// =========================================================
// QRコードから親品番を抽出
// 形式：英数字6文字-英数字3～4文字
// 11桁目が空白の場合は10桁として扱う
// =========================================================




    private fun extractParentCode(code: String): String {

        val text = code.trim()

        Log.d(TAG, "親品番抽出開始=[$text]")

        // -----------------------------------------------------
        // ① GS直後のP項目を最優先で検索
        // -----------------------------------------------------

        val matchP = Regex(
            "(?:^|\\u001D)P([^\\u001D]+)"
        ).find(text)

        if (matchP != null) {

            val partNumber = matchP.groupValues[1].trim()

            Log.d(TAG, "P項目取得=[$partNumber]")

            val hyphenIndex = partNumber.indexOf('-')

            if (hyphenIndex == 6 &&
                partNumber.length >= 10
            ) {

                val beforeHyphen =
                    partNumber.substring(0, 6)

                val afterHyphen =
                    partNumber.substring(7, 10)

                if (
                    beforeHyphen.all { it.isLetterOrDigit() } &&
                    afterHyphen.all { it.isLetterOrDigit() }
                ) {

                    val result = "$beforeHyphen-$afterHyphen"

                    Log.d(TAG, "P項目からの抽出結果=[$result]")

                    return result
                }
            }

            Log.w(TAG, "P項目から品番を抽出できません")
        } else {
            Log.d(TAG, "P項目が見つかりません")
        }

        // -----------------------------------------------------
        // ② 11桁形式を検索
        // -----------------------------------------------------

        val match11 = Regex(
            "[A-Za-z0-9]{6}-[A-Za-z0-9]{4}"
        ).find(text)

        if (match11 != null) {
            Log.d(TAG, "11桁抽出結果=[${match11.value}]")
            return match11.value
        }

        // -----------------------------------------------------
        // ③ 10桁形式を検索
        // -----------------------------------------------------

        val match10 = Regex(
            "[A-Za-z0-9]{6}-[A-Za-z0-9]{3}"
        ).find(text)

        if (match10 != null) {
            Log.d(TAG, "10桁抽出結果=[${match10.value}]")
            return match10.value
        }

        // -----------------------------------------------------
        // ④ 最初のハイフンから抽出
        // -----------------------------------------------------

        val hyphenIndex = text.indexOf("-")

        if (hyphenIndex >= 6 &&
            text.length >= hyphenIndex + 4
        ) {

            val before = text.substring(
                hyphenIndex - 6,
                hyphenIndex
            )

            val after = text.substring(
                hyphenIndex + 1,
                hyphenIndex + 4
            )

            if (
                before.all { it.isLetterOrDigit() } &&
                after.all { it.isLetterOrDigit() }
            ) {

                val result = "$before-$after"

                Log.d(TAG, "ハイフン抽出結果=[$result]")

                return result
            }
        }

        Log.w(TAG, "親品番を抽出できません")

        return text
    }


// =========================================================
// GS形式QRから子品番を抽出
// 例：... GS P173832-0231 GS Q80 ...
// 抽出結果：173832-023
// =========================================================

    private fun extractGsChildCode(code: String): String {

        Log.d(TAG, "GS抽出開始: $code")

        // GS区切り文字を確認
        val gs = '\u001D'

        if (!code.contains(gs)) {
            Log.w(TAG, "GS区切り文字がありません")
            return ""
        }

        // P項目を検索
        val match = Regex(
            """(?:^|\u001D)P([A-Za-z0-9-]+)"""
        ).find(code)

        if (match == null) {
            Log.w(TAG, "P項目が見つかりません")
            return ""
        }

        val partNumber = match.groupValues[1]

        Log.d(TAG, "P項目取得=$partNumber")

        // ハイフン位置確認
        val hyphenIndex = partNumber.indexOf('-')

        if (hyphenIndex != 6) {
            Log.w(TAG, "ハイフン位置不正=$hyphenIndex")
            return ""
        }

        if (partNumber.length < 10) {
            Log.w(TAG, "品番の文字数不足=$partNumber")
            return ""
        }

        val extracted =
            partNumber.substring(0, 10)

        Log.d(TAG, "GS抽出結果=$extracted")

        return extracted
    }


// =========================================================
// Resume：アプリ復帰時のカメラ再起動
// =========================================================

    override fun onResume() {
        super.onResume()
        mainHandler.removeCallbacks(elapsedRefresh)
        elapsedRefresh.run()

        Log.d(TAG, "onResume: アプリ復帰")

        // 読み取り状態を初期化
        isScanRequested = false
        isProcessingScan = false

        // ボタンを待機状態に戻す
        if (::binding.isInitialized) {

            binding.readButton.isEnabled = true
            binding.readButton.text = t("read")
        }

        // カメラ再起動
        if (::cameraExecutor.isInitialized) {

            if (cameraProvider != null) {

                startCamera()

            } else {

                // カメラプロバイダーが未取得の場合は再初期化
                if (
                    ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    initCamera()
                }
            }
        }
    }

// =========================================================
// Pause：ホーム・スリープ・画面遷移対策
// =========================================================

    override fun onPause() {
        super.onPause()
        mainHandler.removeCallbacks(elapsedRefresh)

        Log.d(TAG, "onPause: カメラ停止処理開始")

        // 古いカメラセッションを無効化
        cameraSessionId++

        // QR読み取り要求を解除
        isScanRequested = false

        // QR解析中フラグを解除
        isProcessingScan = false

        // 読み取りボタンを待機状態に戻す
        if (!isFinishing && !isDestroyed) {

            binding.readButton.isEnabled = true
            binding.readButton.text = t("read")
        }

        // カメラ停止
        try {
            cameraProvider?.unbindAll()

        } catch (e: Exception) {

            Log.e(TAG, "カメラ停止失敗", e)
        }

        isCameraRunning = false

        Log.d(TAG, "onPause: カメラ停止完了")
    }

// =========================================================
// Destroy
// =========================================================

    override fun onDestroy() {
        mainHandler.removeCallbacks(elapsedRefresh)

        cameraSessionId++

        isScanRequested = false
        isProcessingScan = false

        super.onDestroy()

        cameraProvider?.unbindAll()

        mainHandler.removeCallbacks(clearCompletionRunnable)

        if (::cameraExecutor.isInitialized) {
            cameraExecutor.shutdown()
        }

        // 完了音出し
        toneGenerator?.release()
        toneGenerator = null
    }

// PracticalActivityクラス終了
}
