package com.todol.windows.service

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.sqlite.SQLiteDatabase
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import com.todol.R
import com.todol.appearance.InterfaceStyle
import com.todol.appearance.WindowArea
import com.todol.appearance.accentColor
import com.todol.database.MyDatabaseHelper
import com.todol.mainPage.activity.FLOATING_MOVE_X
import com.todol.mainPage.activity.FLOATING_MOVE_Y
import com.todol.mainPage.activity.FLOAT_SIZE_INDEX
import com.todol.mainPage.activity.FLOAT_SIZE_LIST
import com.todol.mainPage.activity.THEME_INDEX
import com.todol.mainPage.activity.WINDOWS_ALPHA
import com.todol.myTableName
import com.todol.myToast
import com.todol.queryDatabase
import com.todol.startAnim

var SERVICE_RUNNING_CHECK = true //悬浮窗默认是加载的

class ScreenOrientationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_CONFIGURATION_CHANGED) {
            // 屏幕方向发生变化
            val orientation = context.resources.configuration.orientation
            if (orientation == 2) {
                val stop = Intent(context, FloatingBallService::class.java)
                context.stopService(stop)
                myToast(context, "TODOL: 横屏模式已自动关闭")
            } else {
                val start = Intent(context, FloatingBallService::class.java)
                context.startService(start)
            }
        }
    }
}

class FloatingBallService : Service(), View.OnTouchListener {

    companion object {
        const val CHANNEL_ID = "MyForegroundServiceChannel"
        const val NOTIFICATION_ID = 1
    }

    private lateinit var windowManager: WindowManager
    private lateinit var layoutParams: WindowManager.LayoutParams
    private lateinit var floatingView: View
    private var xDown = 0
    private var yDown = 0
    private var xDownNew = 0
    private var yDownNew = 0
    private var xUp = 0
    private var yUp = 0
    private var xMove = 0
    private var yMove = 0

    //数据库
    private lateinit var dbHelper: MyDatabaseHelper
    private lateinit var db: SQLiteDatabase

    private lateinit var imageView: ImageView

    @SuppressLint("RtlHardcoded", "InflateParams", "UnspecifiedImmutableFlag", "SetTextI18n")
    override fun onCreate() {
        super.onCreate()

        dbHelper = MyDatabaseHelper(this)
        db = dbHelper.writableDatabase

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        floatingView = LayoutInflater.from(this).inflate(R.layout.circle_window, null)
        layoutParams = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels

        layoutParams.x = FLOATING_MOVE_X - screenWidth / 2
        layoutParams.y = FLOATING_MOVE_Y - screenHeight / 2

        layoutParams.alpha = WINDOWS_ALPHA

        windowManager.addView(floatingView, layoutParams)
        floatingView.setOnTouchListener(this)

        imageView = floatingView.findViewById(R.id.circleImageView)
        startAnim(this, imageView, 5)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        //设置悬浮球大小
        run {
            val size = FLOAT_SIZE_LIST[FLOAT_SIZE_INDEX]
            val density = resources.displayMetrics.density
            val sizeDp = (size * density).toInt()
            val layoutParams = LinearLayout.LayoutParams(
                sizeDp,
                sizeDp
            )
            imageView.layoutParams = layoutParams
        }

        when (THEME_INDEX) {
            0 -> imageView.setImageResource(R.drawable.shape_red)
            1 -> imageView.setImageResource(R.drawable.shape_orange)
            2 -> imageView.setImageResource(R.drawable.shape_yellow)
            3 -> imageView.setImageResource(R.drawable.shape_green)
            4 -> imageView.setImageResource(R.drawable.shape_cyan)
            5 -> imageView.setImageResource(R.drawable.shape_blue)
            6 -> imageView.setImageResource(R.drawable.shape_purple)
            else -> imageView.setImageResource(R.drawable.shape_dark)
        }

        val style = InterfaceStyle.current(this)
        if (style == InterfaceStyle.CLASSIC) {
            imageView.clipToOutline = false
            imageView.background = null
        } else {
            val chosen = getColor(accentColor(THEME_INDEX))
            imageView.background = GradientDrawable().apply {
                setColor(style.surfaceColor)
                cornerRadius = style.corner * resources.displayMetrics.density
                setStroke(2, style.accent(chosen))
            }
            imageView.clipToOutline = true
            imageView.setImageDrawable(style.background(this, WindowArea.CONTENT, chosen))
        }

        SERVICE_RUNNING_CHECK = true
        val myCount = queryDatabase(db, myTableName).count { it.state == 0 && it.data.isNotEmpty() }
        val channel = NotificationChannel(
            CHANNEL_ID,
            "默认前台通知",
            NotificationManager.IMPORTANCE_MIN //设置为低优先级，即没有提示音
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val showText = if (myCount == 0) "暂无待办" else "目前共有${myCount}条待办"
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("TODOL")
            .setContentText(showText)
            .setSmallIcon(R.drawable.todo)
            .build()
        startForeground(NOTIFICATION_ID, notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        db.close()
        SERVICE_RUNNING_CHECK = false
        if (::floatingView.isInitialized) windowManager.removeView(floatingView)
    }

    override fun onBind(intent: Intent?) = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View?, event: MotionEvent?): Boolean {
        event?.let {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    xDown = event.rawX.toInt()
                    yDown = event.rawY.toInt()
                    xDownNew = xDown
                    yDownNew = yDown
                }

                MotionEvent.ACTION_MOVE -> {
                    xMove = event.rawX.toInt()
                    yMove = event.rawY.toInt()
                    layoutParams.x += xMove - xDown
                    layoutParams.y += yMove - yDown
                    windowManager.updateViewLayout(floatingView, layoutParams)
                    xDown = xMove
                    yDown = yMove
                    //一针见血 只记录移动后的值
                    FLOATING_MOVE_X = xMove
                    FLOATING_MOVE_Y = yMove
                }

                //UP表示用户离开屏幕
                MotionEvent.ACTION_UP -> {
                    xUp = event.rawX.toInt()
                    yUp = event.rawY.toInt()
                    if (xDownNew == xUp && yDownNew == yUp) {
                        val intent = Intent(this, InputWindows::class.java)
                        startService(intent)
                        stopSelf()
                    }
                }
            }
        }
        return true
    }
}
