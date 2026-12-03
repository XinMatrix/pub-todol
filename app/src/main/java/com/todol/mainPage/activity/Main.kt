package com.todol.mainPage.activity

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.cardview.widget.CardView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.core.view.isVisible
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.todol.BaseActivity
import com.todol.appearance.InterfaceStyle
import com.todol.appearance.ThemePickerActivity
import com.todol.R
import com.todol.ShowInfo
import com.todol.User
import com.todol.createFileInDownloadsOnText
import com.todol.database.DatabaseBackup
import com.todol.database.DatabaseRestore
import com.todol.database.MidnightRollover
import com.todol.database.archiveCompletedNotes
import com.todol.database.archiveDate
import com.todol.sync.GiteeSettingsActivity
import com.todol.routine.RoutineSettingsActivity
import com.todol.routine.RoutineTasks
import com.todol.sync.DailyBackup
import com.todol.sync.TodolSync
import com.todol.database.MyDatabaseHelper
import com.todol.markNotesForDailyReview
import com.todol.getGlobalData
import com.todol.getTableNames
import com.todol.knowledge.KnowledgeAppearance
import com.todol.knowledge.KnowledgeChatActivity
import com.todol.importDataFromFile
import com.todol.insertUser
import com.todol.mainPage.adapter.MyFirstAdapter
import com.todol.myToast
import com.todol.myToastLong
import com.todol.putGlobalData
import com.todol.queryDatabase
import com.todol.queryUserStar
import com.todol.setViewVisible
import com.todol.startAnim
import com.todol.startMyDialog
import com.todol.windows.service.FloatingBallService
import com.todol.windows.service.INPUT_WINDOWS_POSITION_X
import com.todol.windows.service.INPUT_WINDOWS_POSITION_Y
import com.todol.windows.service.INPUT_WINDOWS_RUNNING_CHECK
import com.todol.windows.service.InputWindows
import com.todol.windows.service.SERVICE_RUNNING_CHECK
import com.todol.windows.service.ScreenOrientationReceiver
import com.todol.windows.service.addAniCheck
import com.todol.windows.service.itemList
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate

private var drawerLayoutCheck = false

var ANI_AVAILABLE_CHECK = false //默认加载动画——这个不要改了，用于控制全局设置
var HINT_CHECK = true //默认每日隐藏数据

var CHOOSE_POSITION = 0 //用于标记选择位置

var SHOW_STRING = "" //用于展示提示文本

var FLOATING_MOVE_X = 0 //用于记录移动位置
var FLOATING_MOVE_Y = 0 //用于记录移动位置

val WINDOWS_WIDTH_LIST = listOf(600, 650, 700, 750, 800, 850, 900, 950, 1000, 1050)
var WINDOWS_WIDTH_INDEX = -1 //默认900
val WINDOWS_HEIGHT_LIST = listOf(800, 900, 1000, 1100, 1200, 1300, 1400, 1500, 1600, 1700)
var WINDOWS_HEIGHT_INDEX = -1 //默认45
val TOUCH_HEIGHT_LIST = listOf(40, 45, 50, 55, 60)
var TOUCH_HEIGHT_INDEX = -1
val INPUT_SIZE_LIST = listOf(10F, 12F, 14F, 16F, 18F, 20F, 22F, 24F, 26F, 28F, 30F)
var INPUT_SIZE_INDEX = -1 //默认18F
val BUTTON_HEIGHT_LIST = listOf(25, 30, 35, 40, 45)
var BUTTON_HEIGHT_INDEX = -1

val FLOAT_SIZE_LIST = listOf(35, 40, 45, 50, 55)
//var FLOAT_SIZE_INDEX = -1
var FLOAT_SIZE_INDEX = 1  //部分机型不兼容，故固定为 1

var THEME_INDEX = -1 //定义主题
val THEME_LIST = listOf("红色", "橙色", "黄色", "绿色", "青色", "蓝色", "紫色", "深色")

var WINDOWS_ALPHA = -1F

private var scrollY = 0

class Main : BaseActivity() {

    companion object {
        private const val REQUEST_STORAGE_CODE = 1001
    }

    private lateinit var floatingBallService: Intent

    private var overlayErrorShown = false //记录上一次是不是因为没权限挡在提示页，用于开好后给一次提示

    //数据库
    private lateinit var dbHelper: MyDatabaseHelper
    private lateinit var db: SQLiteDatabase

    private lateinit var errorTV: TextView

    private lateinit var topLL: LinearLayout
    private lateinit var listLL: LinearLayout

    private lateinit var recyclerView: RecyclerView
    private val rollover = MidnightRollover(this) { today ->
        archiveCompletedNotes(db, today)
        loadHistory()
    }

    private lateinit var searchET: EditText

    //抽屉
    private lateinit var infoIV: ImageView
    private lateinit var settingsIV: ImageView
    private lateinit var drawerLayout: DrawerLayout

    //动画开启、关闭
    private lateinit var aniCB: CheckBox

    //服务开启、关闭
    private lateinit var serviceCB: CheckBox

    //每日隐藏笔记开启、关闭
    private lateinit var hintCB: CheckBox

    //宽度设置
    private lateinit var widthLastIV: ImageView
    private lateinit var widthTV: TextView
    private lateinit var widthNextIV: ImageView

    //高度设置
    private lateinit var heightLastIV: ImageView
    private lateinit var heightTV: TextView
    private lateinit var heightNextIV: ImageView

    //透明度设置
    private lateinit var alphaLastIV: ImageView
    private lateinit var alphaTV: TextView
    private lateinit var alphaNextIV: ImageView

    //按钮区高度
    private lateinit var buttonHeightLastIV: ImageView
    private lateinit var buttonHeightTV: TextView
    private lateinit var buttonHeightNextIV: ImageView

    //触控板高度
    private lateinit var touchHeightLastIV: ImageView
    private lateinit var touchHeightTV: TextView
    private lateinit var touchHeightNextIV: ImageView

    //输入框大小
    private lateinit var inputSizeLastIV: ImageView
    private lateinit var inputSizeTV: TextView
    private lateinit var inputSizeNextIV: ImageView

    //悬浮球大小
    private lateinit var floatSizeLastIV: ImageView
    private lateinit var floatSizeTV: TextView
    private lateinit var floatSizeNextIV: ImageView

    //主题配色设置
    private lateinit var themeLastIV: ImageView
    private lateinit var themeTV: TextView
    private lateinit var themeNextIV: ImageView

    //输入悬浮窗位置复原
    private lateinit var resetPositionCV: CardView

    //右侧滑动位置
    private lateinit var scrollView: ScrollView

    private lateinit var importDataTV: TextView
    private lateinit var exportDataTV: TextView
    private lateinit var backupDatabaseTV: TextView
    private lateinit var restoreDatabaseTV: TextView
    private lateinit var giteeBackupTV: TextView
    private val openDatabaseDocument = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) importDatabaseBackup(uri) }
    private val createBackupDocument = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> if (uri != null) exportDatabaseBackup(uri) }
    private lateinit var starTV: TextView
    private lateinit var statisticTV: TextView

    private lateinit var contactMeTV: TextView

    private val routineNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) RoutineTasks(this).sync()
    }

    private val themePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) {
            showAppearance()
            if (Settings.canDrawOverlays(this)) {
                when {
                    INPUT_WINDOWS_RUNNING_CHECK -> startService(Intent(this, InputWindows::class.java))
                    SERVICE_RUNNING_CHECK -> startService(Intent(this, FloatingBallService::class.java))
                }
            }
        }
    }

    private fun showAppearance() {
        val style = InterfaceStyle.current(this)
        val label = findViewById<TextView>(R.id.mainStyleTV)
        label.text = "界面主题 · ${style.label}"
        label.setOnClickListener { themePicker.launch(Intent(this, ThemePickerActivity::class.java)) }
        val appearance = KnowledgeAppearance(this)
        findViewById<Button>(R.id.mainAskAi).apply {
            background = appearance.press(appearance.primary, 26)
            backgroundTintList = null
            setTextColor(appearance.onPrimary)
            letterSpacing = 0f
            stateListAnimator = null
            elevation = appearance.dp(5).toFloat()
            setOnClickListener { startActivity(Intent(this@Main, KnowledgeChatActivity::class.java)) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        initViews()
        initListeners()
        initGlobalData()
        showAppearance()

        //YYDS 原来可以直接在这里启动
        //监听屏幕方向变化
        run {
            val receiver = ScreenOrientationReceiver()
            registerReceiver(receiver, IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED))
        }

        dbHelper = MyDatabaseHelper(this)
        db = dbHelper.writableDatabase

        //初始化赋值
        ANI_AVAILABLE_CHECK = getGlobalData(this, "AniCheck", Boolean) as Boolean

        HINT_CHECK = !(getGlobalData(this, "HINT_CHECK", Boolean) as Boolean) //默认拿true

        //数据每天归档
        DailyBackup.beforeChange(this, db)
        markNotesForDailyReview(this, db)
        TodolSync.schedule(this)

        recyclerView.layoutManager = LinearLayoutManager(this)
        scrollView.post {
            scrollView.scrollTo(0, scrollY)
        }

    }

    private fun loadHistory() {
        val history = ArrayList<ShowInfo>()
        val dates = getTableNames(dbHelper).mapNotNull { table ->
            archiveDate(table)?.let { table to it }
        }.sortedByDescending { it.second }
        for ((table, date) in dates) {
            val notes = queryDatabase(db, table)
            val last = notes.lastOrNull() ?: continue
            val label = String.format(java.util.Locale.ROOT, "%d年%d月%d日", date.year, date.monthValue, date.dayOfMonth)
            history.add(ShowInfo(label, notes.size, last.data, last.startTime, 0L, "", last.filePath, last.uid))
        }
        if (history.isEmpty()) history.add(ShowInfo("时间", 0, "内容", "", 0L, "", "", ""))
        val animate = intent.getBooleanExtra("AniCheck", true)
        recyclerView.adapter = MyFirstAdapter(this, history, animate)
        recyclerView.scrollToPosition(CHOOSE_POSITION.coerceIn(0, history.lastIndex))
    }

    private fun initGlobalData() {

        fun initSettings(
            name: String,
            lastIV: ImageView,
            nextIV: ImageView,
            textView: TextView,
            defaultValue: Int,
            list: List<Any>
        ): Int {
            val getValue = getGlobalData(this@Main, name, Int) as Int
            val temp = if (getValue < 0) defaultValue else getValue
            if (temp == 0) lastIV.visibility = View.INVISIBLE
            if (temp == list.size - 1) nextIV.visibility = View.INVISIBLE
            textView.text = list[temp].toString().substringBefore('.')
            return temp
        }

        WINDOWS_WIDTH_INDEX =
            initSettings("WINDOWS_WIDTH_INDEX", widthLastIV, widthNextIV, widthTV, 5, WINDOWS_WIDTH_LIST)

        WINDOWS_HEIGHT_INDEX =
            initSettings("WINDOWS_HEIGHT_INDEX", heightLastIV, heightNextIV, heightTV, 2, WINDOWS_HEIGHT_LIST)

        TOUCH_HEIGHT_INDEX =
            initSettings("TOUCH_HEIGHT_INDEX", touchHeightLastIV, touchHeightNextIV, touchHeightTV, 1, TOUCH_HEIGHT_LIST)

        INPUT_SIZE_INDEX =
            initSettings("INPUT_SIZE_INDEX", inputSizeLastIV, inputSizeNextIV, inputSizeTV, 4, INPUT_SIZE_LIST)

        BUTTON_HEIGHT_INDEX =
            initSettings("BUTTON_HEIGHT_INDEX", buttonHeightLastIV, buttonHeightNextIV, buttonHeightTV, 1, BUTTON_HEIGHT_LIST)

        FLOAT_SIZE_INDEX =
            initSettings("FLOAT_SIZE_INDEX", floatSizeLastIV, floatSizeNextIV, floatSizeTV, 1, FLOAT_SIZE_LIST)

        val getAlpha = getGlobalData(this@Main, "WINDOWS_ALPHA", Float) as Float
        WINDOWS_ALPHA = if (getAlpha == 0F) 0.9F else getAlpha //好像只能用Double，Float转化失败
        themeTV.text = THEME_LIST[THEME_INDEX]
        if (THEME_INDEX == 0) themeLastIV.visibility = View.INVISIBLE
        if (THEME_INDEX == THEME_LIST.size - 1) themeNextIV.visibility = View.INVISIBLE
        alphaTV.text = WINDOWS_ALPHA.toString()

        val nowDate = LocalDate.now()
        val today = "${nowDate.year}_${nowDate.monthValue}_${nowDate.dayOfMonth}"

        if ((getGlobalData(this, "FirstUse", String) as String).isEmpty()) //记录第一次安装的日期
            putGlobalData(this, "FirstUse", today)

        val recordToday = getGlobalData(this, "RecordToday", String) as String
        if (today !in recordToday) putGlobalData(this, "RecordToday", "$today $recordToday")
        //[2023_12_30, 2023_12_29, ]
        //存入每天的日期，如果存在就不存了 2023_12_24 2023_12_25
    }

    private fun initViews() {
        errorTV = findViewById(R.id.textViewError)
        topLL = findViewById(R.id.mainTopLL)
        listLL = findViewById(R.id.mainListLL)
        recyclerView = findViewById(R.id.mainRecycleView)
        searchET = findViewById(R.id.mainSearchET)
        errorTV.isVisible = false

        infoIV = findViewById(R.id.mainInfoIV)
        settingsIV = findViewById(R.id.mainSettingsIV)
        drawerLayout = findViewById(R.id.mainDrawerLayout)

        aniCB = findViewById(R.id.mainAniCB)
        serviceCB = findViewById(R.id.mainServiceCB)
        hintCB = findViewById(R.id.mainHintCB)

        widthLastIV = findViewById(R.id.mainWidthLastIV)
        widthTV = findViewById(R.id.mainWidthTV)
        widthNextIV = findViewById(R.id.mainWidthNextIV)

        heightLastIV = findViewById(R.id.mainHeightLastIV)
        heightTV = findViewById(R.id.mainHeightTV)
        heightNextIV = findViewById(R.id.mainHeightNextIV)

        alphaLastIV = findViewById(R.id.mainAlphaLastIV)
        alphaTV = findViewById(R.id.mainAlphaTV)
        alphaNextIV = findViewById(R.id.mainAlphaNextIV)

        buttonHeightLastIV = findViewById(R.id.mainButtonHeightLastIV)
        buttonHeightTV = findViewById(R.id.mainButtonHeightTV)
        buttonHeightNextIV = findViewById(R.id.mainButtonHeightNextIV)

        touchHeightLastIV = findViewById(R.id.mainTouchHeightLastIV)
        touchHeightTV = findViewById(R.id.mainTouchHeightTV)
        touchHeightNextIV = findViewById(R.id.mainTouchHeightNextIV)

        inputSizeLastIV = findViewById(R.id.mainInputSizeLastIV)
        inputSizeTV = findViewById(R.id.mainInputSizeTV)
        inputSizeNextIV = findViewById(R.id.mainInputSizeNextIV)

        floatSizeLastIV = findViewById(R.id.mainFloatSizeLastIV)
        floatSizeTV = findViewById(R.id.mainFloatSizeTV)
        floatSizeNextIV = findViewById(R.id.mainFloatSizeNextIV)

        themeLastIV = findViewById(R.id.mainThemeLastIV)
        themeTV = findViewById(R.id.mainThemeTV)
        themeNextIV = findViewById(R.id.mainThemeNextIV)

        resetPositionCV = findViewById(R.id.mainResetInputWindowsPositionCV)

        scrollView = findViewById(R.id.mainEndSV)

        importDataTV = findViewById(R.id.mainImportDataCV)
        exportDataTV = findViewById(R.id.mainExportDataTV)
        backupDatabaseTV = findViewById(R.id.mainBackupDatabaseTV)
        restoreDatabaseTV = findViewById(R.id.mainRestoreDatabaseTV)
        giteeBackupTV = findViewById(R.id.mainGiteeBackupTV)
        starTV = findViewById(R.id.mainStarTV)
        statisticTV = findViewById(R.id.mainStatisticTV)

        contactMeTV = findViewById(R.id.mainContactMeTV)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    private fun initListeners() {
        errorTV.setOnClickListener {
            //直接跳「显示在其他应用上层」开关页，开启后返回本页会自动重新检测
            openOverlaySettings()
        }

        scrollView.viewTreeObserver.addOnScrollChangedListener {
            if (scrollView.scrollY == 0) return@addOnScrollChangedListener //不能记录0
            scrollY = scrollView.scrollY //记录垂直滑动位置
        }

        if (drawerLayoutCheck) {
            drawerLayout.openDrawer(GravityCompat.END)
            drawerLayoutCheck = false
        }

        searchET.setOnFocusChangeListener { _, _ ->
            searchET.onFocusChangeListener = null
            searchET.clearFocus()
            val intent = Intent(this, Search::class.java)
            startActivity(intent)
            overridePendingTransition(0, 0)
        }

        infoIV.setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }

        settingsIV.setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.END)
        }

        aniCB.isChecked = !ANI_AVAILABLE_CHECK
        aniCB.setOnCheckedChangeListener { _, isChecked -> //这里逻辑有点绕，别动就好
            putGlobalData(this, "AniCheck", !isChecked)
            ANI_AVAILABLE_CHECK = !isChecked //忘记实时修改了
        }

        serviceCB.isChecked = SERVICE_RUNNING_CHECK //你看，没那么难吧
        serviceCB.setOnCheckedChangeListener { _, isChecked ->
            if (INPUT_WINDOWS_RUNNING_CHECK) { //防止运行中关闭
                myToast(this@Main, "悬浮窗运行中无法关闭")
                serviceCB.isChecked = true
                return@setOnCheckedChangeListener
            }
            val intent = Intent(this, FloatingBallService::class.java)
            if (isChecked) startService(intent) else stopService(intent)
        }

        hintCB.isChecked = HINT_CHECK
        hintCB.setOnCheckedChangeListener { _, isChecked ->
            putGlobalData(this, "HINT_CHECK", !isChecked)
            HINT_CHECK = isChecked //忘记实时修改了
        }

        //控制悬浮窗宽度
        fun restartInputWindows() { //重启服务 如果悬浮窗打开则加载悬浮窗，否则重启悬浮球
            if (INPUT_WINDOWS_RUNNING_CHECK) {
                val intent = Intent(this, InputWindows::class.java)
                stopService(intent)
                startService(intent)
                addAniCheck = false
            } else {
                val intent = Intent(this, FloatingBallService::class.java)
                stopService(intent)
                startService(intent)
            }
        }

        //修改 InputWindows And FloatWindows's Alpha
        alphaLastIV.setOnClickListener { //这种不应该设置动画，会导致 INVISIBLE 失效
            alphaNextIV.isVisible = true
            val currentValue = BigDecimal(alphaTV.text.toString())
            val newValue = currentValue.subtract(BigDecimal("0.1")).setScale(1, BigDecimal.ROUND_HALF_UP)
            alphaTV.text = newValue.toString()
            WINDOWS_ALPHA = alphaTV.text.toString().toFloat()
            putGlobalData(this@Main, "WINDOWS_ALPHA", WINDOWS_ALPHA)
            restartInputWindows()
            if (alphaTV.text.toString() == "0.1") it.visibility = View.INVISIBLE
        }

        alphaNextIV.setOnClickListener { //这种不应该设置动画，会导致 INVISIBLE 失效
            alphaLastIV.isVisible = true
            val currentValue = BigDecimal(alphaTV.text.toString())
            val newValue = currentValue.add(BigDecimal("0.1")).setScale(1, BigDecimal.ROUND_HALF_UP)
            alphaTV.text = newValue.toString()
            WINDOWS_ALPHA = alphaTV.text.toString().toFloat()
            putGlobalData(this@Main, "WINDOWS_ALPHA", WINDOWS_ALPHA)
            restartInputWindows()
            if (alphaTV.text.toString() == "1.0") it.visibility = View.INVISIBLE
        }

        fun initSettingListeners(lastIV: ImageView, nextIV: ImageView, name: String, textView: TextView) {
            lastIV.setOnClickListener { //这种不应该设置动画，会导致 INVISIBLE 失效
                nextIV.isVisible = true
                when (name) {
                    "WINDOWS_WIDTH_INDEX" -> {
                        val tempIndex = --WINDOWS_WIDTH_INDEX
                        textView.text = WINDOWS_WIDTH_LIST[tempIndex].toString()
                        putGlobalData(this@Main, name, tempIndex)
                        if (tempIndex == 0) it.visibility = View.INVISIBLE
                    }

                    "WINDOWS_HEIGHT_INDEX" -> {
                        val tempIndex = --WINDOWS_HEIGHT_INDEX
                        textView.text = WINDOWS_HEIGHT_LIST[tempIndex].toString()
                        putGlobalData(this@Main, name, tempIndex)
                        if (tempIndex == 0) it.visibility = View.INVISIBLE
                    }

                    "BUTTON_HEIGHT_INDEX" -> {
                        val tempIndex = --BUTTON_HEIGHT_INDEX
                        textView.text = BUTTON_HEIGHT_LIST[tempIndex].toString()
                        putGlobalData(this@Main, name, tempIndex)
                        if (tempIndex == 0) it.visibility = View.INVISIBLE
                    }

                    "TOUCH_HEIGHT_INDEX" -> {
                        val tempIndex = --TOUCH_HEIGHT_INDEX
                        textView.text = TOUCH_HEIGHT_LIST[tempIndex].toString()
                        putGlobalData(this@Main, name, tempIndex)
                        if (tempIndex == 0) it.visibility = View.INVISIBLE
                    }

                    "INPUT_SIZE_INDEX" -> {
                        val tempIndex = --INPUT_SIZE_INDEX
                        textView.text = INPUT_SIZE_LIST[tempIndex].toString().substringBefore('.')
                        putGlobalData(this@Main, name, tempIndex)
                        if (tempIndex == 0) it.visibility = View.INVISIBLE
                    }

                    "FLOAT_SIZE_INDEX" -> {
                        val tempIndex = --FLOAT_SIZE_INDEX
                        textView.text = FLOAT_SIZE_LIST[tempIndex].toString()
                        putGlobalData(this@Main, name, tempIndex)
                        if (tempIndex == 0) it.visibility = View.INVISIBLE
                    }
                }
                restartInputWindows()
            }
            nextIV.setOnClickListener { //这种不应该设置动画，会导致 INVISIBLE 失效
                lastIV.isVisible = true
                when (name) {
                    "WINDOWS_WIDTH_INDEX" -> {
                        val tempIndex = ++WINDOWS_WIDTH_INDEX
                        val list = WINDOWS_WIDTH_LIST
                        textView.text = list[tempIndex].toString()
                        putGlobalData(this@Main, name, tempIndex)
                        if (tempIndex == list.size - 1) it.visibility = View.INVISIBLE
                    }

                    "WINDOWS_HEIGHT_INDEX" -> {
                        val tempIndex = ++WINDOWS_HEIGHT_INDEX
                        val list = WINDOWS_HEIGHT_LIST
                        textView.text = list[tempIndex].toString()
                        putGlobalData(this@Main, name, tempIndex)
                        if (tempIndex == list.size - 1) it.visibility = View.INVISIBLE
                    }

                    "BUTTON_HEIGHT_INDEX" -> {
                        val tempIndex = ++BUTTON_HEIGHT_INDEX
                        val list = BUTTON_HEIGHT_LIST
                        textView.text = list[tempIndex].toString()
                        putGlobalData(this@Main, name, tempIndex)
                        if (tempIndex == list.size - 1) it.visibility = View.INVISIBLE
                    }

                    "TOUCH_HEIGHT_INDEX" -> {
                        val tempIndex = ++TOUCH_HEIGHT_INDEX
                        val list = TOUCH_HEIGHT_LIST
                        textView.text = list[tempIndex].toString()
                        putGlobalData(this@Main, name, tempIndex)
                        if (tempIndex == list.size - 1) it.visibility = View.INVISIBLE
                    }

                    "INPUT_SIZE_INDEX" -> {
                        val tempIndex = ++INPUT_SIZE_INDEX
                        val list = INPUT_SIZE_LIST
                        textView.text = list[tempIndex].toString().substringBefore('.')
                        putGlobalData(this@Main, name, tempIndex)
                        if (tempIndex == list.size - 1) it.visibility = View.INVISIBLE
                    }

                    "FLOAT_SIZE_INDEX" -> {
                        val tempIndex = ++FLOAT_SIZE_INDEX
                        val list = FLOAT_SIZE_LIST
                        textView.text = list[tempIndex].toString()
                        putGlobalData(this@Main, name, tempIndex)
                        if (tempIndex == list.size - 1) it.visibility = View.INVISIBLE
                    }
                }
                restartInputWindows()
            }
        }

        initSettingListeners(widthLastIV, widthNextIV, "WINDOWS_WIDTH_INDEX", widthTV)

        initSettingListeners(heightLastIV, heightNextIV, "WINDOWS_HEIGHT_INDEX", heightTV)

        initSettingListeners(buttonHeightLastIV, buttonHeightNextIV, "BUTTON_HEIGHT_INDEX", buttonHeightTV)

        initSettingListeners(touchHeightLastIV, touchHeightNextIV, "TOUCH_HEIGHT_INDEX", touchHeightTV)

        initSettingListeners(inputSizeLastIV, inputSizeNextIV, "INPUT_SIZE_INDEX", inputSizeTV)

        initSettingListeners(floatSizeLastIV, floatSizeNextIV, "FLOAT_SIZE_INDEX", floatSizeTV)

        //绿色 橙色 深色
        themeLastIV.setOnClickListener {
            themeNextIV.isVisible = true
            themeTV.text = THEME_LIST[--THEME_INDEX]
            putGlobalData(this, "THEME_INDEX", THEME_INDEX)
            val intent = Intent(this, Main::class.java)
            startActivity(intent)
            overridePendingTransition(0, 0)
            restartInputWindows()
            drawerLayoutCheck = true //自动弹开右侧
            if (THEME_INDEX == 0) themeLastIV.visibility = View.INVISIBLE
            finish()
        }

        themeNextIV.setOnClickListener {
            themeLastIV.isVisible = true
            themeTV.text = THEME_LIST[++THEME_INDEX]
            putGlobalData(this, "THEME_INDEX", THEME_INDEX)
            val intent = Intent(this, Main::class.java)
            startActivity(intent)
            overridePendingTransition(0, 0)
            restartInputWindows()
            drawerLayoutCheck = true //自动弹开右侧
            if (THEME_INDEX == THEME_LIST.size - 1) themeNextIV.visibility = View.INVISIBLE
            finish()
        }

        //重置悬浮窗位置
        resetPositionCV.setOnClickListener { view ->
            startAnim(this, view) //resetInputWindowsPositionCV
            INPUT_WINDOWS_POSITION_X = 0
            INPUT_WINDOWS_POSITION_Y = 0
            myToast(this, "已重置")
        }

        importDataTV.setOnClickListener { view ->  //导入数据 更新表
            startAnim(this, view) //importCV
            val title = "导入笔记 ?"
            val content =
                "导入会新增数据且无法撤销\n将旧设备 下载/TODOL_SP_DATA 文件夹中的所有内容复制到新设备 下载/TODOL_SP_DATA 中\n导入操作可重复进行，请确保正确使用"
            startMyDialog(this, title, content) {
                val filePath = run {
                    val downloadDirectory = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    downloadDirectory.absolutePath + "/TODOL_SP_DATA/EXPORT.txt"
                }
                val importData = importDataFromFile(filePath)
                val userDataMap = mutableMapOf<String, MutableList<User>>()
                if (importData != null) {
                    DailyBackup.beforeChange(this, db)
                    userDataMap.putAll(importData)
                    val userDataKeys = userDataMap.map { it.key } // [SHORT, LONG]
                    for (tableName in userDataKeys) for (user in userDataMap[tableName]!!)
                        insertUser(
                            //导入旧表
                            db,
                            tableName,
                            user.uid,
                            user.data,
                            user.state,
                            user.remindTime,
                            user.child,
                            user.startTime,
                            user.endTime,
                            user.place,
                            user.filePath,
                            user.dayCheck,
                            user.starCheck,
                        ).also { itemList = queryDatabase(db, tableName) }
                    myToastLong(this, "导入成功\n更改文件名以备份")
                    //手动改名算了
                } else myToastLong(this, "导入失败，请检查导入文件是否正确")
            }
        }

        exportDataTV.setOnClickListener { view -> //导出数据
            startAnim(this, view) //exportCV
            startMyDialog(this, "导出笔记 ?", "导出路径\n下载/TODOL_SP_DATA/EXPORT.txt") {
                val tableNames = getTableNames(dbHelper).filter { it.startsWith('S') || it.startsWith('L') } //过滤系统表
                val userDataMap = mutableMapOf<String, MutableList<User>>()
                for (i in tableNames) userDataMap[i] = queryDatabase(db, i)
                createFileInDownloadsOnText(this, userDataMap) { isSuccess, _ ->
                    if (isSuccess) myToastLong(this, "导出成功！")
                    else myToastLong(this, "导出失败！")
                }
            }
        }

        backupDatabaseTV.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                exportDatabaseBackup(null)
            } else {
                createBackupDocument.launch(DatabaseBackup.fileName())
            }
        }

        restoreDatabaseTV.setOnClickListener {
            startMyDialog(this, "导入完整数据库", "选择 TODOL 导出的 .db 文件。已有待办按标识去重，保留本机版本。") {
                openDatabaseDocument.launch(arrayOf("*/*"))
            }
        }
        giteeBackupTV.setOnClickListener {
            startActivity(Intent(this, GiteeSettingsActivity::class.java))
        }
        findViewById<TextView>(R.id.mainRoutineTasksTV).setOnClickListener {
            startActivity(Intent(this, RoutineSettingsActivity::class.java))
        }

        starTV.setOnClickListener {
            startAnim(this, it)
            val showInfoList = queryUserStar(db)
            if (showInfoList.isEmpty()) {
                myToastLong(this, "暂无收藏笔记")
                return@setOnClickListener
            }
            val tempTitle = showInfoList.first().endTime.split("_").toTypedArray()
            val title = "${tempTitle[0]}年${tempTitle[1]}月${tempTitle[2]}日"
            val intent = Intent(this, Second::class.java)
            intent.putExtra("title", title)
            intent.putExtra("number", showInfoList.size.toString())
            intent.putExtra("starCheck", true)
            startActivity(intent)
            overridePendingTransition(0, 0)
        }

        statisticTV.setOnClickListener {  //查看统计数据
            startAnim(this, it)
            val intent = Intent(this, Statistic::class.java)
            startActivity(intent)
            overridePendingTransition(0, 0)
        }

        contactMeTV.setOnClickListener {
            val intent = Intent(Intent.ACTION_DIAL)
            intent.data = Uri.parse("tel:15229220972")
            startActivity(intent)
        }
    }

    //这里控制悬浮窗
    override fun onStart() {
        super.onStart()
        rollover.start()
        TodolSync.scheduleArchive(this)
        RoutineTasks(this).sync()
        requestRoutineNotifications()

//        throw Exception("自定义测试崩溃信息")

        //如果用户本来就打开了怎么办?
        refreshPermissionView()
    }

    private fun requestRoutineNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences("todol_routine_tasks", MODE_PRIVATE)
        if (prefs.getBoolean("askedForNotifications", false) || RoutineTasks(this).tasks().none { it.canRemind }) return
        prefs.edit().putBoolean("askedForNotifications", true).apply()
        routineNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /**
     * 每次回到前台都重新判定一次权限，判定结果就是界面的唯一依据。
     *
     * 原来这里用 PermissionX 把「悬浮窗 + 读写存储」一次性打包申请，并且只认它的
     * allGranted 回调，于是出现两个坑：
     * 1. PermissionX 在没注册 onExplainRequestReason 时会直接跳过 SYSTEM_ALERT_WINDOW
     *    的申请（它不敢替你弹系统页），悬浮窗权限永远拿不到；
     * 2. Android 13（API 33）起 READ/WRITE_EXTERNAL_STORAGE 已废弃，targetSdk 33+ 的
     *    App 申请它们会被系统静默拒绝、不弹任何对话框，allGranted 永远为 false。
     * 两条叠加的结果就是：用户明明在系统设置里把开关打开了，App 还是显示「权限被拒绝」，
     * 清后台重进也没用。
     *
     * 现在改成：悬浮窗权限单独判定（Settings.canDrawOverlays + 实建窗口实测），
     * 存储权限只影响导出/导入/附件，单独申请、失败也不拦人。
     */
    private fun refreshPermissionView() {
        if (hasOverlayPermission()) {
            setViewVisible(listOf(topLL, listLL), true)
            setViewVisible(listOf(errorTV), false)
            if (overlayErrorShown) {
                overlayErrorShown = false
                myToast(this, "悬浮窗权限已开启")
            }
            ensureNoteFolder()
            requestStoragePermissionQuietly()
            if (SERVICE_RUNNING_CHECK) { //控制悬浮窗存在时不要出现球形悬浮窗
                floatingBallService = Intent(this, FloatingBallService::class.java)
                startService(floatingBallService)
            }
        } else {
            overlayErrorShown = true
            setViewVisible(listOf(errorTV), true)
            setViewVisible(listOf(topLL, listLL), false)
            errorTV.text = "${getString(R.string.tryAgain)}\n\n${debugInfo()}"
        }
    }

    /**
     * 悬浮窗权限判定。
     * 主判据是系统的 Settings.canDrawOverlays(context)，也就是你说的系统 API，不再靠
     * 「窗口有没有创建成功」去反推。
     * 额外补一次实测：部分 ROM（荣耀 MagicOS、MIUI）下 canDrawOverlays() 会漏报 false，
     * 如果真的能往屏幕上加一个 1px 的窗口，那说明权限其实可用，就按可用处理。
     */
    private fun hasOverlayPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        if (Settings.canDrawOverlays(this)) return true
        return canReallyAddOverlay()
    }

    private fun canReallyAddOverlay(): Boolean {
        val wm = getSystemService(WINDOW_SERVICE) as? WindowManager ?: return false
        val probe = View(this)
        val params = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.START or Gravity.TOP
            x = 0
            y = 0
        }
        return try {
            wm.addView(probe, params)
            wm.removeView(probe)
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * 直接跳「显示在其他应用上层」这个开关页，不再先跳应用详情页让用户自己找。
     * 各家 ROM 对这个 Action 的支持不一致，所以准备了三级降级。
     */
    private fun openOverlaySettings() {
        val candidates = listOf(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        )
        for (candidate in candidates) {
            try {
                startActivity(candidate)
                return
            } catch (e: Exception) {
                //换下一个
            }
        }
        myToast(this, "打不开设置页，请手动到 设置 → 应用 → TODOL → 显示在其他应用上层 开启")
    }

    /**
     * 存储权限只服务导出/导入/附件，和悬浮窗无关，所以单独申请、被拒也不影响进入主页。
     * Android 13（API 33）起这两个权限已被系统废弃，申请只会被静默拒绝，干脆不再申请。
     */
    private fun requestStoragePermissionQuietly() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            == PackageManager.PERMISSION_GRANTED
        ) return
        ActivityCompat.requestPermissions(
            this,
            arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ),
            REQUEST_STORAGE_CODE
        )
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_STORAGE_CODE) ensureNoteFolder() //没给也继续，不拦人
    }

    //初始化文件夹（Android 11+ 可能因为没有存储权限失败，不能让它把主界面带崩）
    private fun ensureNoteFolder() {
        try {
            val downloadDirectory =
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            File(downloadDirectory, "TODOL_SP_DATA").mkdirs()
        } catch (e: Exception) {
            //拿不到存储就不建目录，笔记本身存在 SQLite 里，不受影响
        }
    }

    //出问题时的现场信息，让用户截个图就能定位，不用来回猜
    private fun debugInfo(): String {
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) {
            "?"
        }
        return "机型：${Build.MANUFACTURER} ${Build.MODEL}\n" +
                "系统：Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）\n" +
                "canDrawOverlays=${Settings.canDrawOverlays(this)}\n" +
                "版本：$version"
    }

    //为什么onRestart需要重启服务
    override fun onRestart() {
        super.onRestart()
        //重置监听
        searchET.setOnFocusChangeListener { _, _ ->
            searchET.onFocusChangeListener = null
            searchET.clearFocus()
            val intent = Intent(this, Search::class.java)
            startActivity(intent)
            overridePendingTransition(0, 0)
        }
        recyclerView.scrollToPosition(CHOOSE_POSITION)
    }

    override fun onBackPressed() {
        val isDrawerOpenStart = drawerLayout.isDrawerOpen(GravityCompat.START)
        val isDrawerOpenEnd = drawerLayout.isDrawerOpen(GravityCompat.END)
        if (isDrawerOpenStart) {
            drawerLayout.closeDrawer(GravityCompat.START)
            return
        }
        if (isDrawerOpenEnd) {
            drawerLayout.closeDrawer(GravityCompat.END)
            return
        }
        super.onBackPressed()
        finish()
        overridePendingTransition(0, 0)
    }

    private fun importDatabaseBackup(document: Uri) {
        val target = db
        val context = applicationContext
        restoreDatabaseTV.isEnabled = false
        restoreDatabaseTV.text = "正在导入数据库…"
        target.acquireReference()
        Thread {
            val result = runCatching {
                DailyBackup.beforeChange(context, target)
                DatabaseRestore.importFile(context, target, document)
            }
            target.releaseReference()
            runOnUiThread {
                if (!isDestroyed) {
                    restoreDatabaseTV.isEnabled = true
                    restoreDatabaseTV.text = "导入完整数据库"
                }
                result.onSuccess { outcome ->
                    if (!isDestroyed) {
                        loadHistory()
                        if (INPUT_WINDOWS_RUNNING_CHECK) startService(Intent(this, InputWindows::class.java))
                    }
                    val report = String.format(
                        "导入 %d 条，已有 %d 条，新增 %d 条收藏",
                        outcome.added, outcome.existing, outcome.favorites
                    )
                    myToastLong(context, report)
                }.onFailure {
                    Log.e("TODOL", "SQLite import rejected", it)
                    myToastLong(context, "导入失败，请选择可读取的 TODOL 完整数据库")
                }
            }
        }.start()
    }

    private fun exportDatabaseBackup(document: Uri?) {
        val source = db
        val context = applicationContext
        backupDatabaseTV.isEnabled = false
        backupDatabaseTV.setText(R.string.backup_database_running)
        source.acquireReference()
        Thread {
            val message = try {
                DatabaseBackup.export(context, source, document)
            } catch (exception: Exception) {
                Log.e("TODOL", "SQLite backup failed", exception)
                context.getString(R.string.backup_database_failed)
            } finally {
                source.releaseReference()
            }
            runOnUiThread {
                if (!isDestroyed) {
                    backupDatabaseTV.isEnabled = true
                    backupDatabaseTV.setText(R.string.backup_database)
                }
                myToastLong(context, message)
            }
        }.start()
    }

    override fun onStop() {
        rollover.stop()
        super.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        db.close()
    }

}
