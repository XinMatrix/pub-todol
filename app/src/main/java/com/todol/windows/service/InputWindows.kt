package com.todol.windows.service

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.graphics.PixelFormat
import android.os.*
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.RelativeSizeSpan
import android.util.Log
import android.view.*
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.Animation
import android.view.animation.ScaleAnimation
import android.view.animation.TranslateAnimation
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.cardview.widget.CardView
import androidx.core.view.OneShotPreDrawListener
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.todol.*
import com.todol.appearance.InterfaceStyle
import com.todol.appearance.WindowArea
import com.todol.appearance.accentColor
import com.todol.database.MyDatabaseHelper
import com.todol.database.MidnightRollover
import com.todol.database.archiveCompletedNotes
import com.todol.database.NoteAction
import com.todol.database.moveCompletedNoteToBottom
import com.todol.sync.DailyBackup
import com.todol.sync.TodolSync
import com.todol.mainPage.activity.ANI_AVAILABLE_CHECK
import com.todol.mainPage.activity.BUTTON_HEIGHT_INDEX
import com.todol.mainPage.activity.BUTTON_HEIGHT_LIST
import com.todol.mainPage.activity.SHOW_STRING
import com.todol.mainPage.activity.THEME_INDEX
import com.todol.mainPage.activity.TOUCH_HEIGHT_INDEX
import com.todol.mainPage.activity.TOUCH_HEIGHT_LIST
import com.todol.mainPage.activity.WINDOWS_ALPHA
import com.todol.mainPage.activity.WINDOWS_HEIGHT_INDEX
import com.todol.mainPage.activity.WINDOWS_HEIGHT_LIST
import com.todol.mainPage.activity.WINDOWS_WIDTH_INDEX
import com.todol.mainPage.activity.WINDOWS_WIDTH_LIST
import com.todol.windows.adapter.MyListAdapter
import com.todol.routine.RoutineBoard
import com.todol.routine.RoutineTasks
import org.json.JSONArray
import java.time.LocalDate
import java.time.LocalTime
import java.util.*
import kotlin.math.abs

var INPUT_WINDOWS_POSITION_X = 0 //记录输入窗口位置
var INPUT_WINDOWS_POSITION_Y = 0 //记录输入窗口位置

var INPUT_WINDOWS_RUNNING_CHECK = false //输入悬浮窗默认是加载的

var addAniCheck = true //Only Use In InputWindows And MyListAdapter
var setPlaceAniCheck = true //Only Use In InputWindows And MyListAdapter

var itemList = listOf<User>() //Only Use In InputWindows And MyListAdapter And a little in FileChooser

private var longClickCheck = false
private const val ROUTINE_VIEWPORT_KEY = "routine-section"

class InputWindows : Service(), View.OnTouchListener {

    //悬浮窗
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

    //设置动画的全局视图
    private lateinit var linearLayout: LinearLayout

    //空页面
    private lateinit var topLL: LinearLayout
    private lateinit var emptyLL: LinearLayout

    //动态添加EditText
    private lateinit var recyclerView: RecyclerView

    private lateinit var listLayout: LinearLayoutManager
    private lateinit var routineBoard: RoutineBoard
    private var notesAdapter: MyListAdapter? = null
    private var closing = false
    private var displayedTable: String? = null
    private var pinMode = false
    private var style = InterfaceStyle.CLASSIC

    private lateinit var touchLL: LinearLayout


    //添加、关闭按钮
    private lateinit var addTV: TextView
    private lateinit var topTV: TextView
    private lateinit var copyTV: TextView
    private lateinit var pasteTV: TextView
    private lateinit var addAndTopLL: LinearLayout

    private lateinit var completionSweep: View
    private lateinit var showTextView: TextView
    private lateinit var clipboard: ClipboardManager
    private var toolbarEditor: EditText? = null
    private var copyUid: String? = null
    private var pendingCopy: Runnable? = null
    private var foregroundCopy: ClipboardCopyActivity.Request? = null
    private var restoreCopyWindow: (() -> Unit)? = null
    private var copyKeyboardEditor: EditText? = null
    private var pendingEditorRestore: EditorState? = null
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        updatePasteLabel()
    }
    private val windowFocusListener = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
        if (focused) {
            updatePasteLabel()
            copyKeyboardEditor?.let { editor ->
                copyKeyboardEditor = null
                editor.post {
                    if (!closing && foregroundCopy == null && editor.hasFocus() && editor.hasWindowFocus()) {
                        ViewCompat.getWindowInsetsController(editor)?.show(WindowInsetsCompat.Type.ime())
                    }
                }
            }
        }
    }
    private val editActionsUpdate = Runnable { updateEditActions() }
    private val focusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, focused ->
        (focused as? EditText)?.let(::editorUid)?.let { copyUid = it }
        scheduleEditActions()
    }
    private val actionHandler = Handler(Looper.getMainLooper())
    private val pendingCompletions = mutableMapOf<Pair<String, String>, Runnable>()
    private val pinSelections = mutableSetOf<String>()
    private val postponedMoves = mutableSetOf<String>()
    private val refreshAfterPin = Runnable { refreshList() }
    private val viewportPreferences by lazy { getSharedPreferences("todol_list_viewports", MODE_PRIVATE) }
    private val saveViewport = Runnable { storeViewport() }
    private val updateRoutines = object : Runnable {
        override fun run() {
            routineBoard.tick()
            actionHandler.postDelayed(this, 1000L)
        }
    }

    //数据库
    private lateinit var dbHelper: MyDatabaseHelper
    private lateinit var db: SQLiteDatabase
    private val rollover = MidnightRollover(this) { today ->
        archiveCompletedNotes(db, today)
        refreshAfterArchive()
    }

    //监听长按事件
    private val longClickDuration = 1000 // 长按时间的阈值，单位为毫秒
    private var longClickStartTime = 0L // 长按事件开始时间

    private var addCheck = false //控制添加获取焦点
    private var pendingEditorFocus: OneShotPreDrawListener? = null


    @SuppressLint("RtlHardcoded", "InflateParams", "SetTextI18n", "ResourceType")
    override fun onCreate() {
        super.onCreate()
        initViews()
        initListener()
        initList()

        dbHelper = MyDatabaseHelper(this)
        db = dbHelper.writableDatabase


    }

    @SuppressLint("InflateParams")
    private fun initViews() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        floatingView = LayoutInflater.from(this).inflate(R.layout.input_windows, null)
        layoutParams = WindowManager.LayoutParams(
            WINDOWS_WIDTH_LIST[WINDOWS_WIDTH_INDEX], //最小可用宽度
            WINDOWS_HEIGHT_LIST[WINDOWS_HEIGHT_INDEX],
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        layoutParams.gravity = Gravity.CENTER
        layoutParams.alpha = WINDOWS_ALPHA
        layoutParams.x = INPUT_WINDOWS_POSITION_X
        layoutParams.y = INPUT_WINDOWS_POSITION_Y

        linearLayout = floatingView.findViewById(R.id.inputWindowsLL)

        topLL = floatingView.findViewById(R.id.inputWindowsTopLL) //默认可见
        emptyLL = floatingView.findViewById(R.id.inputWindowsEmptyLL) //默认不可见

        //动态组件
        recyclerView = floatingView.findViewById(R.id.inputWindowsRV)
        val topPadding = recyclerView.paddingTop
        routineBoard = RoutineBoard(
            this,
            onVisibilityChanged = { visible ->
                recyclerView.updatePaddingRelative(top = if (visible) 0 else topPadding)
                notesAdapter?.setRoutinesVisible(visible)
                updateListVisibility()
            },
            onCompleted = ::playCompletionFeedback,
        )
        showTextView = floatingView.findViewById(R.id.showTextView)
        completionSweep = floatingView.findViewById(R.id.inputWindowsAniIV)


        addTV = floatingView.findViewById(R.id.addTV)
        topTV = floatingView.findViewById(R.id.topTV)
        copyTV = floatingView.findViewById(R.id.copyTV)
        pasteTV = floatingView.findViewById(R.id.pasteTV)
        addAndTopLL = floatingView.findViewById(R.id.inputWindowsAddAndTopLL)

        touchLL = floatingView.findViewById(R.id.inputWindowsTouchLL)


        windowManager.addView(floatingView, layoutParams)
        floatingView.setOnTouchListener(this) //悬浮窗监听

    }

    private fun initListener() {
        clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.addPrimaryClipChangedListener(clipboardListener)
        addTV.setOnClickListener {
            playActionFeedback(it)
            val table = myTableName.substringAfterLast('I')
            val notes = queryDatabase(db, table).asReversed()
            val draft = notes.indexOfFirst { it.data.isEmpty() }
            if (draft >= 0) {
                if (pinMode) {
                    pinMode = false
                    refreshList()
                }
                showTextView.text = "请先输入笔记再添加！"
                focusNote(draft)
                return@setOnClickListener
            }
            addAniCheck = false //暂停动画
            addCheck = true //获取焦点
            pinMode = false
            topLL.isVisible = true
            emptyLL.isVisible = false
            val nowTime = LocalTime.now()
            val nowDate = LocalDate.now()
            val fullTime = "${nowDate.year}_${nowDate.monthValue}_${nowDate.dayOfMonth}_${nowTime.hour}_${nowTime.minute}"
            DailyBackup.beforeChange(this, db)
            if (myTableName.isSon()) insertUser(db, myTableName.split('I').last(), getUUID(), "", 0, "", 0, fullTime, "", "", "", "0", "0")
            else insertUser(db, myTableName, getUUID(), "", 0, "", 0, fullTime, "", "", "", "0", "0")
            val intent = Intent(this, InputWindows::class.java)
            startService(intent)
        }

        topTV.setOnClickListener {
            playActionFeedback(it)
            pinMode = !pinMode
            showTextView.text = SHOW_STRING
            refreshList()
        }
        copyTV.setOnClickListener {
            playActionFeedback(it)
            copyNote()
        }
        pasteTV.setOnClickListener {
            playActionFeedback(it)
            val editor = editTarget() ?: return@setOnClickListener
            val text = clipboardText()
            setPasteLabel(text)
            if (text.isNullOrEmpty()) {
                Toast.makeText(this, R.string.todo_empty_clipboard, Toast.LENGTH_SHORT).show()
            } else {
                editor.append(text)
                showTextView.setText(R.string.todo_pasted)
            }
        }
        pasteTV.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) updatePasteLabel()
        }
        floatingView.viewTreeObserver.addOnGlobalFocusChangeListener(focusListener)
        floatingView.viewTreeObserver.addOnWindowFocusChangeListener(windowFocusListener)
        updateEditActions()
    }

    private fun playActionFeedback(button: View) {
        if (ANI_AVAILABLE_CHECK) return
        button.startAnimation(ScaleAnimation(
            1f, 0.96f, 1f, 0.96f,
            Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f,
        ).apply {
            duration = 75
            repeatCount = 1
            repeatMode = Animation.REVERSE
        })
    }

    private fun clipboardText(): String? = try {
        clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
    } catch (_: RuntimeException) {
        null
    }

    private fun copyNote() {
        if (closing || foregroundCopy != null) return
        cancelPendingCopy()
        val table = displayedTable
        val uid = copyUid ?: editTarget()?.let(::editorUid) ?: pendingEditorRestore?.uid
        if (pinMode || table == null || uid == null) {
            reportCopyError(R.string.todo_copy_select_note)
            return
        }

        val initialText = editTarget()?.takeIf { editorUid(it) == uid }?.text?.toString()
        // Keep the tapped note through list reordering and collect input already on its way.
        val readEditor = Runnable {
            pendingCopy = null
            if (displayedTable != table || pinMode) return@Runnable
            val editor = editTarget()?.takeIf { editorUid(it) == uid }
            val text = editor?.text?.toString() ?: savedCopyText(table, uid) ?: initialText
            if (text.isNullOrEmpty()) reportCopyError(R.string.todo_nothing_to_copy) else writeCopy(text, table, uid)
        }
        pendingCopy = readEditor
        actionHandler.postDelayed(readEditor, 64L)
    }

    private fun savedCopyText(table: String, uid: String): String? = db.query(
        table, arrayOf("data", "dayCheck"), "uid = ?", arrayOf(uid), null, null, null, "1"
    ).use { cursor ->
        if (cursor.moveToFirst() && (table != "SHORT" || cursor.getString(1) != "1")) cursor.getString(0) else null
    }

    @Suppress("DEPRECATION")
    private fun clipboardWriteMode(): Int? = try {
        getSystemService(AppOpsManager::class.java)
            ?.checkOpNoThrow("android:write_clipboard", Process.myUid(), packageName)
    } catch (_: RuntimeException) {
        null
    }

    private fun writeCopy(text: String, table: String, uid: String) {
        val clip = ClipData.newPlainText(getString(R.string.todo_copy), text)
        val write = {
            attemptClipboardWrite(
                write = { clipboard.setPrimaryClip(clip) },
                reportedMode = ::clipboardWriteMode,
                alreadyOnClipboard = { clipboardText() == text },
            )
        }
        val retryWrite = object : Runnable {
            private var attempts = 0

            override fun run() {
                pendingCopy = null
                if (closing || pinMode || displayedTable != table || (copyUid != null && copyUid != uid)) return
                attempts++
                val failure = write()
                if (failure == null) {
                    if (attempts > 1) Log.i("TodolClipboard", "write_recovered attempts=$attempts")
                    finishCopy()
                    return
                }
                val cause = (failure as? ClipboardWriteFailure.FailedCall)?.let {
                    generateSequence<Throwable>(it.error) { current -> current.cause }.take(8).last()
                }
                if (attempts < 3 && cause !is TransactionTooLargeException) {
                    showTextView.setText(R.string.todo_copy_retrying)
                    pendingCopy = this
                    actionHandler.postDelayed(this, 220L)
                } else if (failure is ClipboardWriteFailure.Restricted && failure.mode == AppOpsManager.MODE_IGNORED) {
                    retryCopyInForeground(uid, failure, attempts, write)
                } else {
                    reportClipboardFailure(failure, cause, attempts)
                }
            }
        }
        retryWrite.run()
    }

    private fun retryCopyInForeground(
        uid: String,
        originalFailure: ClipboardWriteFailure.Restricted,
        attempts: Int,
        write: () -> ClipboardWriteFailure?,
    ) {
        val originalFlags = layoutParams.flags
        val keyboardEditor = editTarget()?.takeIf { editor ->
            editorUid(editor) == uid &&
                ViewCompat.getRootWindowInsets(editor)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        restoreCopyWindow = {
            layoutParams.flags = originalFlags
            if (!closing && floatingView.isAttachedToWindow) {
                copyKeyboardEditor = keyboardEditor?.takeIf { editorUid(it) == uid }
                windowManager.updateViewLayout(floatingView, layoutParams)
            }
        }
        val request = ClipboardCopyActivity.Request(UUID.randomUUID().toString()) {
            val result = write()
            if (result == null) {
                Log.i("TodolClipboard", "write_recovered foreground=true attempts=${attempts + 1}")
                finishCopy()
            } else {
                cancelPendingCopy()
                reportClipboardFailure(result, null, attempts + 1, permissionHint = true)
            }
        }
        foregroundCopy = request
        ClipboardCopyActivity.pending = request
        val timeout = Runnable {
            cancelPendingCopy()
            reportClipboardFailure(originalFailure, null, attempts, permissionHint = true)
        }
        pendingCopy = timeout
        actionHandler.postDelayed(timeout, 1600L)
        layoutParams.flags = originalFlags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        windowManager.updateViewLayout(floatingView, layoutParams)
        try {
            startActivity(Intent(this, ClipboardCopyActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                .putExtra(ClipboardCopyActivity.EXTRA_REQUEST_ID, request.id))
        } catch (error: RuntimeException) {
            Log.w("TodolClipboard", "foreground_retry_start_failed type=${error.javaClass.simpleName}")
            timeout.run()
        }
    }

    private fun reportClipboardFailure(
        failure: ClipboardWriteFailure,
        cause: Throwable?,
        attempts: Int,
        permissionHint: Boolean = false,
    ) {
        val message = when (failure) {
            is ClipboardWriteFailure.Restricted -> {
                val ignored = failure.mode == AppOpsManager.MODE_IGNORED
                val code = if (ignored) "W1" else "W2"
                val mode = if (ignored) "MODE_IGNORED" else "MODE_ERRORED"
                Log.w("TodolClipboard", "$code $mode attempts=$attempts sdk=${Build.VERSION.SDK_INT}")
                getString(R.string.todo_copy_write_restricted, code, mode).let {
                    if (permissionHint) "$it\n${getString(R.string.todo_copy_permission_hint)}" else it
                }
            }
            is ClipboardWriteFailure.FailedCall -> {
                val root = cause ?: failure.error
                val type = root.javaClass.simpleName.ifEmpty { root.javaClass.name }
                Log.w("TodolClipboard", "W3 setPrimaryClip error=${failure.error.javaClass.name} " +
                    "cause=${root.javaClass.name} at=${root.stackTrace.firstOrNull()} " +
                    "attempts=$attempts sdk=${Build.VERSION.SDK_INT}")
                getString(R.string.todo_copy_write_exception, type)
            }
        }
        showTextView.text = message
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun reportCopyError(message: Int) {
        showTextView.setText(message)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun finishCopy() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, R.string.todo_copied, Toast.LENGTH_SHORT).show()
        }
        closeInputWindow()
    }

    private fun cancelPendingCopy() {
        pendingCopy?.let(actionHandler::removeCallbacks)
        pendingCopy = null
        if (ClipboardCopyActivity.pending === foregroundCopy) ClipboardCopyActivity.pending = null
        foregroundCopy = null
        val restoreWindow = restoreCopyWindow
        restoreCopyWindow = null
        restoreWindow?.invoke()
    }

    private fun activeEditor(): EditText? =
        (floatingView.findFocus() as? EditText)?.takeIf { editorUid(it) != null }

    private fun editorUid(editor: EditText): String? {
        if (pinMode || editor.id != R.id.ListItemET || !editor.isEnabled || !editor.isAttachedToWindow) {
            return null
        }
        val holder = recyclerView.findContainingViewHolder(editor) as? MyListAdapter.MyViewHolder ?: return null
        return itemList.getOrNull(holder.adapterPosition - (notesAdapter?.headerCount ?: 0))?.uid
    }

    private fun editTarget(): EditText? =
        activeEditor() ?: toolbarEditor?.takeIf { editorUid(it) != null }

    private data class EditorState(val uid: String, val start: Int, val end: Int)

    private fun editorState(editor: EditText): EditorState? = editorUid(editor)?.let { uid ->
        EditorState(uid, editor.selectionStart, editor.selectionEnd)
    }

    private fun updatePasteLabel() {
        if (pasteTV.isVisible && floatingView.hasWindowFocus()) setPasteLabel(clipboardText())
    }

    private fun setPasteLabel(text: String?) {
        val label = getString(R.string.todo_paste)
        val previewScale = 0.75f
        val previewPaint = TextPaint(pasteTV.paint).apply { textSize *= previewScale }
        val labelWidth = pasteTV.paint.measureText(label)
        val parenthesesWidth = previewPaint.measureText(getString(R.string.todo_paste_preview, ""))
        val availableWidth = pasteTV.width - pasteTV.paddingStart - pasteTV.paddingEnd - labelWidth - parenthesesWidth
        val visibleText = text?.trim()?.replace('\r', ' ')?.replace('\n', ' ').orEmpty()
        val preview = TextUtils.ellipsize(visibleText, previewPaint, availableWidth, TextUtils.TruncateAt.END)
        pasteTV.text = if (preview.isEmpty() || preview.toString() == "…") {
            label
        } else {
            SpannableStringBuilder(label).append(
                getString(R.string.todo_paste_preview, preview),
                RelativeSizeSpan(previewScale),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
    }

    private fun focusNote(position: Int) {
        val uid = itemList.getOrNull(position)?.uid ?: return
        val table = displayedTable
        pendingEditorFocus?.removeListener()
        val headerCount = notesAdapter?.headerCount ?: 0
        val adapterPosition = headerCount + position
        val tryFromTop = position == 0 && headerCount > 0
        fun focusAfterLayout(scrollIfNeeded: Boolean) {
            pendingEditorFocus = recyclerView.doOnPreDraw {
                pendingEditorFocus = null
                if (displayedTable != table || itemList.getOrNull(position)?.uid != uid) return@doOnPreDraw
                val holder = recyclerView.findViewHolderForAdapterPosition(adapterPosition) as? MyListAdapter.MyViewHolder
                if (holder != null) {
                    showKeyBoard(this@InputWindows, holder.editText)
                    scheduleEditActions()
                } else if (scrollIfNeeded) {
                    listLayout.scrollToPositionWithOffset(adapterPosition, 0)
                    focusAfterLayout(false)
                }
            }
        }
        listLayout.scrollToPositionWithOffset(if (tryFromTop) 0 else adapterPosition, 0)
        focusAfterLayout(tryFromTop)
    }

    private fun closeInputWindow() {
        storeViewport()
        closing = true
        actionHandler.removeCallbacks(saveViewport)
        dismissEditor()
        startService(Intent(this, FloatingBallService::class.java))
        stopSelf()
    }

    private fun dismissEditor() {
        cancelPendingCopy()
        copyKeyboardEditor = null
        addCheck = false
        pendingEditorFocus?.removeListener()
        pendingEditorFocus = null
        pendingEditorRestore = null
        val insetsController = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            floatingView.windowInsetsController
        } else {
            null
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && insetsController != null && floatingView.hasWindowFocus()) {
            insetsController.hide(WindowInsets.Type.ime())
        } else {
            getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(floatingView.windowToken, 0)
        }
        editTarget()?.clearFocus()
        toolbarEditor = null
        copyUid = null
    }

    private fun scheduleEditActions() {
        // An added row can take focus during layout. Reweight the toolbar after that pass.
        floatingView.removeCallbacks(editActionsUpdate)
        floatingView.post(editActionsUpdate)
    }

    private fun updateEditActions() {
        toolbarEditor = activeEditor()
        val editing = toolbarEditor != null || pendingEditorRestore != null
        topTV.isVisible = !editing
        topTV.text = if (pinMode) "完成" else "置顶"
        topTV.contentDescription = if (pinMode) "完成置顶" else "置顶"
        copyTV.isVisible = !pinMode && (editing || copyUid != null)
        pasteTV.isVisible = editing
        updatePasteLabel()
    }


    private fun initList() {
        listLayout = LinearLayoutManager(this)
        recyclerView.layoutManager = listLayout
        recyclerView.itemAnimator = null
        recyclerView.setPreserveFocusAfterLayout(false)
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            private var dragged = false

            override fun onScrolled(view: RecyclerView, dx: Int, dy: Int) {
                if (dy == 0) return
                actionHandler.removeCallbacks(saveViewport)
                actionHandler.postDelayed(saveViewport, 220L)
            }

            override fun onScrollStateChanged(view: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) dragged = true
                if (newState == RecyclerView.SCROLL_STATE_IDLE && dragged) {
                    dragged = false
                    val editor = view.findFocus() as? EditText
                    if (editor != null) {
                        editor.clearFocus()
                        dropKeyBoard(this@InputWindows, editor)
                    }
                    copyUid = null
                    scheduleEditActions()
                }
            }
        })
    }

    private data class VisibleNote(val uid: String, val offset: Int)
    private data class Viewport(val first: Int, val rows: List<VisibleNote>)

    private fun visibleViewport(): Viewport? {
        if (recyclerView.hasPendingAdapterUpdates()) return null
        val first = listLayout.findFirstVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION) return null
        val headerCount = notesAdapter?.headerCount ?: 0
        val rows = (first..listLayout.findLastVisibleItemPosition()).mapNotNull { index ->
            val uid = if (index < headerCount) ROUTINE_VIEWPORT_KEY else
                itemList.getOrNull(index - headerCount)?.uid ?: return@mapNotNull null
            val row = listLayout.findViewByPosition(index) ?: return@mapNotNull null
            VisibleNote(uid, listLayout.getDecoratedTop(row) - recyclerView.paddingTop)
        }
        return Viewport(first, rows).takeIf { rows.isNotEmpty() }
    }

    private fun storeViewport() {
        val table = displayedTable ?: return
        val viewport = visibleViewport() ?: return
        val saved = JSONArray().put(viewport.first)
        viewport.rows.take(4).forEach { saved.put(JSONArray().put(it.uid).put(it.offset)) }
        viewportPreferences.edit().putString(table, saved.toString()).apply()
    }

    private fun restoreViewport(table: String): Viewport? = runCatching {
        val saved = JSONArray(viewportPreferences.getString(table, "[]"))
        Viewport(saved.getInt(0), (1 until saved.length()).map { index ->
            val row = saved.getJSONArray(index)
            VisibleNote(row.getString(0), row.getInt(1))
        })
    }.getOrNull()

    private fun refreshAfterArchive() {
        val path = myTableName.split('I')
        var validPath = path.first()
        val breadcrumb = StringBuilder()
        var rows = queryDatabase(db, validPath)
        for (child in path.drop(1)) {
            val parent = rows.firstOrNull { it.uid == child && it.child == 1 } ?: break
            validPath += "I$child"
            breadcrumb.append(parent.data).append(" → ")
            rows = queryDatabase(db, child)
        }
        if (validPath != myTableName) {
            dismissEditor()
            myTableName = validPath
            SHOW_STRING = breadcrumb.toString()
            showTextView.text = SHOW_STRING
        } else if (rows.asReversed().map { it.uid } == itemList.map { it.uid }) {
            return
        }
        if (displayedTable != null) refreshList()
    }

    private fun updateListVisibility() {
        topLL.isVisible = itemList.isNotEmpty() || routineBoard.hasRows
        emptyLL.isVisible = !topLL.isVisible
    }

    private fun refreshList(changedUid: String? = null) {
        val table = myTableName.substringAfterLast('I')
        val sameTable = displayedTable == table
        if (sameTable && pinMode && pinSelections.isNotEmpty() && changedUid != null) {
            postponedMoves.add(changedUid)
            return
        }
        val movedUids = pinSelections + postponedMoves + listOfNotNull(changedUid)
        actionHandler.removeCallbacks(refreshAfterPin)
        pinSelections.clear()
        postponedMoves.clear()

        val viewport = if (sameTable) visibleViewport() ?: restoreViewport(table) else {
            storeViewport()
            restoreViewport(table)
        }
        val editorToRestore = if (sameTable && !pinMode && !addCheck) {
            activeEditor()?.let(::editorState) ?: pendingEditorRestore
        } else null
        pendingEditorRestore = null
        val visible = viewport?.rows.orEmpty()
        val first = viewport?.first ?: 0
        if (!sameTable) pinMode = false
        displayedTable = table
        itemList = queryDatabase(db, table).asReversed()
        if (!sameTable || pinMode || addCheck || itemList.none { it.uid == copyUid }) copyUid = null
        routineBoard.bind(table == "SHORT" || table == "LONG", getColor(accentColor(THEME_INDEX)))
        routineBoard.tick()
        updateListVisibility()
        toolbarEditor = null
        val adapter = MyListAdapter(
            this, db, table, itemList, routineBoard, pinMode, pinSelections,
            animateRows = !sameTable && !addCheck && first == 0,
            showStatus = { showTextView.text = it },
            onNoteSelected = { note ->
                if (note.state == 1) {
                    editTarget()?.let { editor ->
                        editor.clearFocus()
                        dropKeyBoard(this, editor)
                    }
                    toolbarEditor = null
                }
                copyUid = note.uid
                scheduleEditActions()
            },
            onChange = { uid, action ->
                if (action == NoteAction.COMPLETE) {
                    showCompletion(table, uid)
                } else {
                    if (action == NoteAction.REOPEN) {
                        pendingCompletions.remove(table to uid)?.let(actionHandler::removeCallbacks)
                    }
                    if (action == NoteAction.PIN || action == NoteAction.REOPEN) {
                        showTextView.text = SHOW_STRING
                    }
                    if (action == NoteAction.PIN) {
                        // The order is already saved. Keep the selected check visible before reloading.
                        pinSelections.add(uid)
                        actionHandler.removeCallbacks(refreshAfterPin)
                        actionHandler.postDelayed(refreshAfterPin, 500L)
                    } else {
                        refreshList(uid)
                    }
                }
            },
            onChild = { note ->
                myTableName += "I" + note.uid
                SHOW_STRING += note.data + " → "
                showTextView.text = SHOW_STRING
                refreshList()
            },
        )
        recyclerView.adapter = adapter
        notesAdapter = adapter

        scheduleEditActions()
        if (addCheck) {
            addCheck = false
            focusNote(0)
            return
        }

        // Row IDs and positions change after a move, but note UIDs do not.
        val headerCount = adapter.headerCount
        val positionByUid = buildMap {
            if (headerCount > 0) put(ROUTINE_VIEWPORT_KEY, 0)
            itemList.forEachIndexed { index, note -> put(note.uid, headerCount + index) }
        }
        val restoredPosition = editorToRestore?.takeIf { state ->
            itemList.any { it.uid == state.uid && it.state == 0 }
        }?.let { positionByUid[it.uid] }
        val editAnchor = visible.firstOrNull { it.uid == editorToRestore?.uid && restoredPosition != null }
        val anchor = editAnchor ?: visible.firstOrNull { it.uid !in movedUids && it.uid in positionByUid }
        if (editAnchor == null && (viewport == null || (first == 0 && visible.firstOrNull()?.offset == 0))) {
            listLayout.scrollToPositionWithOffset(0, 0)
        } else if (anchor != null) {
            listLayout.scrollToPositionWithOffset(positionByUid.getValue(anchor.uid), anchor.offset)
        } else if (adapter.itemCount > 0) {
            listLayout.scrollToPositionWithOffset(first.coerceIn(0, adapter.itemCount - 1), 0)
        }
        if (editorToRestore != null && restoredPosition != null) {
            pendingEditorRestore = editorToRestore
            pendingEditorFocus?.removeListener()
            pendingEditorFocus = recyclerView.doOnPreDraw {
                pendingEditorFocus = null
                pendingEditorRestore = null
                if (!closing && notesAdapter === adapter && activeEditor() == null &&
                    (copyUid == null || copyUid == editorToRestore.uid)) {
                    val holder = recyclerView.findViewHolderForAdapterPosition(restoredPosition) as? MyListAdapter.MyViewHolder
                    val editor = holder?.editText
                    if (editor != null && editor.requestFocus()) {
                        editor.setSelection(editorToRestore.start.coerceIn(0, editor.length()),
                            editorToRestore.end.coerceIn(0, editor.length()))
                    }
                }
                scheduleEditActions()
            }
        }
    }

    private fun showCompletion(table: String, uid: String) {
        playCompletionFeedback()
        refreshList()

        // Match 3.0: keep the struck-out row in place for one second.
        val key = table to uid
        val finish = Runnable {
            pendingCompletions.remove(key)
            if (moveCompletedNoteToBottom(db, table, uid) && displayedTable == table) {
                refreshList(uid)
            }
        }
        pendingCompletions[key] = finish
        actionHandler.postDelayed(finish, 1000L)
    }

    private fun playCompletionFeedback() {
        showTextView.text = SHOW_STRING
        myVibrate(this, 200)
        if (ANI_AVAILABLE_CHECK) return
        completionSweep.clearAnimation()
        completionSweep.isVisible = true
        val animation = TranslateAnimation(
            Animation.RELATIVE_TO_PARENT, -1f, Animation.RELATIVE_TO_PARENT, 1f,
            Animation.RELATIVE_TO_PARENT, 0f, Animation.RELATIVE_TO_PARENT, 0f,
        ).apply {
            duration = 1500
            interpolator = AccelerateDecelerateInterpolator()
            setAnimationListener(object : Animation.AnimationListener {
                override fun onAnimationStart(animation: Animation) = Unit
                override fun onAnimationRepeat(animation: Animation) = Unit
                override fun onAnimationEnd(animation: Animation) {
                    completionSweep.isVisible = false
                }
            })
        }
        completionSweep.startAnimation(animation)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        rollover.start()
        TodolSync.scheduleArchive(this)
        TodolSync.schedule(this)
        setLLHeight(this, TOUCH_HEIGHT_LIST[TOUCH_HEIGHT_INDEX], touchLL)
        val functionHeight = BUTTON_HEIGHT_LIST[BUTTON_HEIGHT_INDEX]
        setLLHeight(this, functionHeight, addAndTopLL)
        style = InterfaceStyle.current(this)

        run { //重定义主题
            val colorIdList = when (THEME_INDEX) {
                0 -> {
                    listOf(
                        R.color.redSecondColor,
                        R.color.redFirstColor,
                        R.color.redFirstColor,
                        R.color.redFirstColor,
                        R.color.redTextColor,
                        R.color.redFirstColor
                    )
                }

                1 -> {
                    listOf(
                        R.color.orangeSecondColor,
                        R.color.orangeFirstColor,
                        R.color.orangeFirstColor,
                        R.color.orangeFirstColor,
                        R.color.orangeTextColor,
                        R.color.orangeFirstColor
                    )
                }

                2 -> {
                    listOf(
                        R.color.yellowSecondColor,
                        R.color.yellowFirstColor,
                        R.color.yellowFirstColor,
                        R.color.yellowFirstColor,
                        R.color.yellowTextColor,
                        R.color.yellowFirstColor
                    )
                }

                3 -> {
                    listOf(
                        R.color.greenSecondColor,
                        R.color.greenFirstColor,
                        R.color.greenFirstColor,
                        R.color.greenFirstColor,
                        R.color.greenTextColor,
                        R.color.greenFirstColor
                    )
                }

                4 -> {
                    listOf(
                        R.color.cyanSecondColor,
                        R.color.cyanFirstColor,
                        R.color.cyanFirstColor,
                        R.color.cyanFirstColor,
                        R.color.cyanTextColor,
                        R.color.cyanFirstColor
                    )
                }

                5 -> {
                    listOf(
                        R.color.blueSecondColor,
                        R.color.blueFirstColor,
                        R.color.blueFirstColor,
                        R.color.blueFirstColor,
                        R.color.blueTextColor,
                        R.color.blueFirstColor
                    )
                }

                6 -> {
                    listOf(
                        R.color.purpleSecondColor,
                        R.color.purpleFirstColor,
                        R.color.purpleFirstColor,
                        R.color.purpleFirstColor,
                        R.color.purpleTextColor,
                        R.color.purpleFirstColor
                    )
                }

                else -> {
                    listOf(
                        R.color.darkSecondColor,
                        R.color.darkFirstColor,
                        R.color.darkFirstColor,
                        R.color.darkFirstColor,
                        R.color.darkTextColor,
                        R.color.darkFirstColor
                    )
                }
            }
            val secondary = resources.getColor(colorIdList[0], theme)
            addAndTopLL.setBackgroundColor(secondary)
            completionSweep.setBackgroundColor(secondary)
            addTV.setTextColor(resources.getColor(colorIdList[1], theme))
            for (action in listOf(topTV, copyTV, pasteTV)) {
                action.setTextColor(resources.getColor(colorIdList[2], theme))
            }
            showTextView.setTextColor(resources.getColor(colorIdList[4], theme))
            touchLL.setBackgroundColor(resources.getColor(colorIdList[5], theme))
        }

        val card = floatingView.findViewById<CardView>(R.id.inputWindowsCard)
        card.radius = 20f * resources.displayMetrics.density
        card.clipToOutline = true
        val controls = listOf(addTV, topTV, copyTV, pasteTV)
        for (action in controls) {
            action.textSize = 16f + (functionHeight - 30) * 0.4f
        }
        if (style == InterfaceStyle.CLASSIC) {
            topLL.background = null
            emptyLL.background = null
            card.setCardBackgroundColor(getColor(R.color.todo_surface))
            (emptyLL.getChildAt(0) as TextView).setTextColor(getColor(R.color.todo_muted))
        } else {
            val chosen = getColor(accentColor(THEME_INDEX))
            val content = style.background(this, WindowArea.CONTENT, chosen)
            topLL.background = content
            emptyLL.background = style.background(this, WindowArea.CONTENT, chosen)
            addAndTopLL.background = style.background(this, WindowArea.TOOLS, chosen)
            touchLL.background = style.background(this, WindowArea.TRAY, chosen)
            (emptyLL.getChildAt(0) as TextView).setTextColor(style.textColor)
            controls.forEach { it.setTextColor(style.textColor) }
            showTextView.setTextColor(style.textColor)
            card.setCardBackgroundColor(style.surfaceColor)
        }

        INPUT_WINDOWS_RUNNING_CHECK = true
        if (addAniCheck && setPlaceAniCheck) startAnim(this, linearLayout, 5)
        addAniCheck = true
        setPlaceAniCheck = true
        if (!myTableName.last().isDigit()) SHOW_STRING = ""
        showTextView.text = if (longClickCheck) "已切换(长按)" else SHOW_STRING
        longClickCheck = false
        RoutineTasks(this).sync()
        actionHandler.removeCallbacks(updateRoutines)
        actionHandler.postDelayed(updateRoutines, 1000L)
        refreshList()
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onDestroy() {
        actionHandler.removeCallbacks(saveViewport)
        actionHandler.removeCallbacks(updateRoutines)
        if (!closing && ::listLayout.isInitialized) storeViewport()
        rollover.stop()
        super.onDestroy()
        INPUT_WINDOWS_RUNNING_CHECK = false
        cancelPendingCopy()
        clipboard.removePrimaryClipChangedListener(clipboardListener)
        actionHandler.removeCallbacks(refreshAfterPin)
        for ((key, finish) in pendingCompletions) {
            actionHandler.removeCallbacks(finish)
            moveCompletedNoteToBottom(db, key.first, key.second)
        }
        pendingCompletions.clear()
        db.close()
        if (::floatingView.isInitialized) {
            pendingEditorFocus?.removeListener()
            floatingView.removeCallbacks(editActionsUpdate)
            floatingView.viewTreeObserver.removeOnGlobalFocusChangeListener(focusListener)
            floatingView.viewTreeObserver.removeOnWindowFocusChangeListener(windowFocusListener)
            windowManager.removeView(floatingView)
        }
    }

    override fun onBind(intent: Intent?) = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View?, event: MotionEvent?): Boolean {
        event?.let {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    longClickStartTime = System.currentTimeMillis() // 记录点击时间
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
                    INPUT_WINDOWS_POSITION_X = layoutParams.x
                    INPUT_WINDOWS_POSITION_Y = layoutParams.y
                    windowManager.updateViewLayout(floatingView, layoutParams)
                    xDown = xMove
                    yDown = yMove
                }

                MotionEvent.ACTION_UP -> {
                    val duration = System.currentTimeMillis() - longClickStartTime // 计算时间间隔
                    xUp = event.rawX.toInt()
                    yUp = event.rawY.toInt()
                    if (abs(xDownNew - xUp) <= 10 && abs(yDownNew - yUp) <= 10 && duration < longClickDuration) {
                        //点击返回上一层
                        if (myTableName[myTableName.length - 1].isDigit()) {
                            dismissEditor()
                            //SHORT_2024_1_10_19_13_50_542
                            //如果父级为空则取前几个字母，否则遍历查找父级
                            myTableName = myTableName.split('I').lastTwo()
                            val intent = Intent(this, InputWindows::class.java)
                            startService(intent)
                        } else { //close
                            closeInputWindow()
                        }
                    }
                    //50的误差 防止无法切换 长按返回顶层
                    if (abs(xDownNew - xUp) <= 10 && abs(yDownNew - yUp) <= 10 && duration >= longClickDuration) {
                        //这段代码的意思是检查是否为第一级
                        //再看是SHORT还是LONG 如果是SHORT就返回SHORT顶层
                        //如果是第一级就交换SHORT和LONG
                        myTableName = if (myTableName != "SHORT" && myTableName != "LONG")
                            if (myTableName.startsWith('S')) "SHORT" else "LONG"
                        else if (myTableName == "SHORT") "LONG" else "SHORT"
                        longClickCheck = true
                        val intent = Intent(this, InputWindows::class.java)
                        startService(intent)
                    }
                }
            }
        }
        return true
    }

}
