package com.todol.windows.adapter

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import com.todol.R
import com.todol.User
import com.todol.appearance.accentColor
import com.todol.createSheetIfNotExists
import com.todol.database.NoteAction
import com.todol.database.applyNoteAction
import com.todol.database.moveNoteBetweenLists
import com.todol.dropKeyBoard
import com.todol.mainPage.activity.INPUT_SIZE_INDEX
import com.todol.mainPage.activity.INPUT_SIZE_LIST
import com.todol.mainPage.activity.THEME_INDEX
import com.todol.queryDatabase
import com.todol.routine.RoutineBoard
import com.todol.startAnim
import com.todol.sync.DailyBackup
import com.todol.updateChild
import com.todol.updateDayCheck
import com.todol.updateInputData

internal class MyListAdapter(
    private val context: Context,
    private val db: SQLiteDatabase,
    private val table: String,
    private val rows: List<User>,
    private val routines: RoutineBoard,
    private val pinMode: Boolean,
    private val pinSelections: Set<String>,
    private val animateRows: Boolean,
    private val showStatus: (String) -> Unit,
    private val onNoteSelected: (User) -> Unit,
    private val onChange: (String, NoteAction?) -> Unit,
    private val onChild: (User) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private var showRoutines = routines.hasRows
    val headerCount: Int get() = if (showRoutines) 1 else 0

    fun setRoutinesVisible(visible: Boolean) {
        if (showRoutines == visible) return
        showRoutines = visible
        if (visible) notifyItemInserted(0) else notifyItemRemoved(0)
    }

    override fun getItemCount() = headerCount + rows.size

    override fun getItemViewType(position: Int) = if (position < headerCount) R.id.inputWindowsRV else R.layout.list_item

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        if (viewType == R.id.inputWindowsRV) routines.createHeader(parent) else
            MyViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.list_item, parent, false))

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is RoutineBoard.HeaderHolder -> routines.bindHeader(holder)
            is MyViewHolder -> {
                holder.bind(rows[position - headerCount])
                if (animateRows) startAnim(context, holder.itemView, 1)
            }
        }
    }

    inner class MyViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val editText: EditText = itemView.findViewById(R.id.ListItemET)
        private val checkBox: CheckBox = itemView.findViewById(R.id.listItemCB)
        private val details: TextView = itemView.findViewById(R.id.listItemTimeTV)
        private var watcher: android.text.TextWatcher? = null

        @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
        fun bind(note: User) {
            watcher?.let(editText::removeTextChangedListener)
            watcher = null
            editText.onFocusChangeListener = null
            editText.textSize = INPUT_SIZE_LIST[INPUT_SIZE_INDEX]
            editText.paintFlags = editText.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            val completed = note.state == 1
            if (completed) editText.paintFlags = editText.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            val hidden = table == "SHORT" && note.dayCheck == "1"
            val tint = ColorStateList.valueOf(ContextCompat.getColor(context, accentColor(THEME_INDEX)))
            editText.backgroundTintList = tint
            checkBox.buttonTintList = tint
            editText.setTextColor(if (pinMode || completed || hidden) Color.GRAY else Color.BLACK)
            editText.isEnabled = !pinMode
            editText.isFocusableInTouchMode = !pinMode && !completed
            editText.isFocusable = !pinMode && !completed
            checkBox.isChecked = if (pinMode) note.uid in pinSelections else completed
            checkBox.isEnabled = !pinMode || !completed
            checkBox.contentDescription = when {
                pinMode -> "置顶待办"
                completed -> "恢复待办"
                else -> "完成待办"
            }

            editText.setText(if (hidden) "点击查看" else note.data)
            fun active() = rows.getOrNull(adapterPosition - headerCount)?.uid == note.uid
            fun trackText() {
                watcher = editText.doAfterTextChanged { text ->
                    if (active()) {
                        DailyBackup.beforeChange(context, db)
                        updateInputData(db, table, note.id, text.toString())
                    }
                }
            }
            if (!hidden) trackText()
            editText.setOnFocusChangeListener { _, focused ->
                if (!focused || !active()) return@setOnFocusChangeListener
                if (watcher == null && hidden) {
                    updateDayCheck(db, table, note.id, "0")
                    startAnim(context, editText)
                    editText.setTextColor(Color.BLACK)
                    editText.setText(note.data)
                    trackText()
                    dropKeyBoard(context, editText)
                }
            }

            details.text = if (note.child == 1 && !pinMode) {
                val children = queryDatabase(db, note.uid)
                val pending = children.count { it.state == 0 }
                when {
                    children.isEmpty() -> "暂无\n笔记"
                    pending == 0 -> "已完成\n所有笔记"
                    else -> "$pending  条\n笔记"
                }
            } else ""
            details.isVisible = details.text.isNotEmpty()

            checkBox.setOnClickListener {
                if (!active()) return@setOnClickListener
                if (pinMode && note.uid in pinSelections) {
                    checkBox.isChecked = true
                    return@setOnClickListener
                }
                val action = when {
                    pinMode -> NoteAction.PIN
                    checkBox.isChecked -> NoteAction.COMPLETE
                    else -> NoteAction.REOPEN
                }
                DailyBackup.beforeChange(context, db)
                if (applyNoteAction(db, table, note.uid, action, deferCompletionMove = true)) {
                    onChange(note.uid, action)
                } else {
                    checkBox.isChecked = !pinMode && completed
                    showStatus("空数据不能完成!")
                }
            }

            editText.setOnLongClickListener {
                val data = if (hidden && watcher == null) note.data else editText.text.toString()
                if (!active() || pinMode || (completed && note.child != 1) || data.isEmpty()) {
                    return@setOnLongClickListener false
                }
                if (note.child != 1) {
                    DailyBackup.beforeChange(context, db)
                    createSheetIfNotExists(db, note.uid)
                    updateChild(db, table, note.id, 1)
                }
                onChild(note.copy(data = data))
                true
            }
            details.setOnClickListener { if (note.child == 1 && !pinMode) editText.performLongClick() }

            var clicks = 0
            var lastOffset = -1
            var sameOffset = false
            editText.setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_UP) {
                    val offset = editText.getOffsetForPosition(event.x, event.y)
                    sameOffset = lastOffset == offset
                    lastOffset = offset
                }
                false
            }
            editText.setOnClickListener {
                if (pinMode || !active()) return@setOnClickListener
                if (!hidden || watcher != null) onNoteSelected(note)
                if (completed) return@setOnClickListener
                if (++clicks != 1) return@setOnClickListener
                editText.postDelayed({
                    val taps = clicks
                    clicks = 0
                    if (!active() || !sameOffset) return@postDelayed
                    if (taps != 3) return@postDelayed
                    DailyBackup.beforeChange(context, db)
                    if (moveNoteBetweenLists(db, table, note.uid)) {
                        showStatus(if (table == "SHORT") "已移动到长期任务" else "已移动到短期任务")
                        onChange(note.uid, null)
                    }
                }, 500)
            }
        }
    }
}
