package com.coderGtm.yantra.ui.todo

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.data.db.TodoEntity
import com.coderGtm.yantra.databinding.DialogTodoManagerBinding
import com.coderGtm.yantra.databinding.ItemTodoRowBinding
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.DialogThemeStyler
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Dual-mode Interactive Todo Manager Dialog (`todo` / `todo ui`).
 * Backed live by Room `todos` table seamlessly synced with CLI `todo add/done/rm/clear`.
 */
class TodoManagerDialogFragment : DialogFragment() {

    enum class FilterMode { ALL, ACTIVE, DONE }

    private var _binding: DialogTodoManagerBinding? = null
    private val binding get() = _binding!!

    private var allItems: List<TodoEntity> = emptyList()
    private var filterMode: FilterMode = FilterMode.ALL
    private var draftPriority: Int = 0
    private lateinit var adapter: TodoAdapter
    private var accentColor: Int = DialogThemeStyler.ACCENT_COLOR

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        setStyle(STYLE_NO_TITLE, R.style.Theme_Yantra_Dialog)
        return super.onCreateDialog(savedInstanceState)
    }

    override fun onStart() {
        super.onStart()
        val prefs = (requireActivity().application as YantraApplication).prefs
        val maxHeight = (resources.displayMetrics.heightPixels * 0.85f).toInt().coerceAtLeast(480)
        dialog?.window?.apply {
            if (prefs.privacyShieldEnabled) {
                addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, maxHeight)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogTodoManagerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireActivity().application as YantraApplication
        val resolved = ThemeRegistry.resolveActivePalette(app.prefs)
        accentColor = DialogThemeStyler.pickContrastAccent(resolved.promptAccent)
        DialogThemeStyler.applyDarkDialogContainer(binding.todoManagerShell, accentColor)
        DialogThemeStyler.stylePrimaryCta(binding.todoAddBtn, accentColor)

        adapter = TodoAdapter(
            onToggle = { item, checked -> toggleItem(item, checked) },
            onDelete = { item -> deleteItem(item) },
            onEdit = { item -> openEditTaskModal(item) },
        )
        binding.todoRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.todoRecyclerView.adapter = adapter

        fun submitNewTask() {
            val title = binding.todoNewInput.text?.toString().orEmpty().trim()
            if (title.isEmpty()) return
            binding.todoNewInput.setText("")
            val prio = draftPriority
            draftPriority = 0
            updatePriorityBtnUi()
            viewLifecycleOwner.lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    app.database.todoDao().insert(
                        TodoEntity(
                            title = title,
                            priority = prio,
                            createdAt = System.currentTimeMillis(),
                        ),
                    )
                }
                reloadTodos()
            }
        }

        binding.todoAddBtn.setOnClickListener { submitNewTask() }
        binding.todoNewInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitNewTask()
                true
            } else {
                false
            }
        }

        binding.todoPriorityBtn.setOnClickListener {
            draftPriority = (draftPriority + 1) % 3
            updatePriorityBtnUi()
        }

        binding.todoFilterAllBtn.setOnClickListener { setFilter(FilterMode.ALL) }
        binding.todoFilterActiveBtn.setOnClickListener { setFilter(FilterMode.ACTIVE) }
        binding.todoFilterDoneBtn.setOnClickListener { setFilter(FilterMode.DONE) }

        binding.todoClearDoneBtn.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    app.database.todoDao().clearCompleted()
                }
                reloadTodos()
            }
        }

        binding.todoCloseBtn.setOnClickListener { dismiss() }

        updatePriorityBtnUi()
        updateFilterButtons()
        reloadTodos()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun updatePriorityBtnUi() {
        val (label, color) = priorityMeta(draftPriority)
        binding.todoPriorityBtn.text = label
        binding.todoPriorityBtn.setTextColor(color)
    }

    private fun setFilter(mode: FilterMode) {
        filterMode = mode
        updateFilterButtons()
        renderFilteredList()
    }

    private fun updateFilterButtons() {
        val mapping = mapOf(
            FilterMode.ALL to binding.todoFilterAllBtn,
            FilterMode.ACTIVE to binding.todoFilterActiveBtn,
            FilterMode.DONE to binding.todoFilterDoneBtn,
        )
        mapping.forEach { (mode, btn) ->
            if (mode == filterMode) {
                btn.backgroundTintList = ColorStateList.valueOf(accentColor)
                btn.setTextColor(DialogThemeStyler.computeOnAccentColor(accentColor))
                btn.strokeWidth = 0
            } else {
                btn.backgroundTintList = ColorStateList.valueOf(DialogThemeStyler.ELEVATED_COLOR)
                btn.setTextColor(DialogThemeStyler.ROW_TITLE_COLOR)
                btn.strokeColor = ColorStateList.valueOf(DialogThemeStyler.DIVIDER_COLOR)
                btn.strokeWidth = 2
            }
        }
    }

    private fun reloadTodos() {
        val app = requireActivity().application as YantraApplication
        viewLifecycleOwner.lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) { app.database.todoDao().getAll() }
            if (_binding == null) return@launch
            allItems = loaded
            val openCount = loaded.count { !it.isCompleted }
            binding.todoCountBadge.text = "$openCount open"
            renderFilteredList()
        }
    }

    private fun renderFilteredList() {
        val filtered = when (filterMode) {
            FilterMode.ALL -> allItems
            FilterMode.ACTIVE -> allItems.filter { !it.isCompleted }
            FilterMode.DONE -> allItems.filter { it.isCompleted }
        }
        binding.todoEmptyText.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        adapter.submitList(filtered)
    }

    private fun toggleItem(item: TodoEntity, checked: Boolean) {
        val app = requireActivity().application as YantraApplication
        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                app.database.todoDao().update(
                    item.copy(
                        isCompleted = checked,
                        completedAt = if (checked) System.currentTimeMillis() else null,
                    ),
                )
            }
            reloadTodos()
        }
    }

    private fun deleteItem(item: TodoEntity) {
        val app = requireActivity().application as YantraApplication
        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                app.database.todoDao().deleteById(item.id)
            }
            reloadTodos()
        }
    }

    private fun openEditTaskModal(item: TodoEntity) {
        val ctx = requireContext()
        val dp = resources.displayMetrics.density
        val dialog = Dialog(ctx, R.style.Theme_Yantra_Dialog)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * dp).toInt(), (20 * dp).toInt(), (20 * dp).toInt(), (20 * dp).toInt())
        }
        DialogThemeStyler.applyDarkDialogContainer(container, accentColor)

        val titleTv = TextView(ctx).apply {
            text = "Edit Task #${item.id}"
            textSize = 18f
            setTextColor(DialogThemeStyler.PRIMARY_TEXT_COLOR)
            typeface = DialogThemeStyler.interSemiBold(ctx)
        }
        container.addView(titleTv)

        val editInput = EditText(ctx).apply {
            setText(item.title)
            setSelection(item.title.length)
            typeface = DialogThemeStyler.interRegular(ctx)
        }
        DialogThemeStyler.styleElevatedInput(editInput)
        container.addView(
            editInput,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (14 * dp).toInt()
            },
        )

        var chosenPrio = item.priority.coerceIn(0, 2)
        val prioBtn = MaterialButton(ctx).apply {
            val (lbl, col) = priorityMeta(chosenPrio)
            text = "Priority: $lbl"
            setTextColor(col)
        }
        DialogThemeStyler.styleSecondaryPill(prioBtn)
        prioBtn.setOnClickListener {
            chosenPrio = (chosenPrio + 1) % 3
            val (lbl, col) = priorityMeta(chosenPrio)
            prioBtn.text = "Priority: $lbl"
            prioBtn.setTextColor(col)
        }
        container.addView(
            prioBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (12 * dp).toInt()
            },
        )

        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val cancelBtn = MaterialButton(ctx).apply { text = getString(R.string.cancel) }
        DialogThemeStyler.styleSecondaryPill(cancelBtn)
        val saveBtn = MaterialButton(ctx).apply { text = getString(R.string.save) }
        DialogThemeStyler.stylePrimaryCta(saveBtn, accentColor)

        row.addView(cancelBtn, LinearLayout.LayoutParams(0, (46 * dp).toInt(), 1f).apply { marginEnd = (8 * dp).toInt() })
        row.addView(saveBtn, LinearLayout.LayoutParams(0, (46 * dp).toInt(), 1f))
        container.addView(
            row,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (16 * dp).toInt()
            },
        )

        val wrap = LinearLayout(ctx).apply {
            setPadding((20 * dp).toInt(), 0, (20 * dp).toInt(), 0)
            addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        dialog.setContentView(wrap)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        cancelBtn.setOnClickListener { dialog.dismiss() }
        saveBtn.setOnClickListener {
            val nextTitle = editInput.text?.toString().orEmpty().trim()
            if (nextTitle.isEmpty()) return@setOnClickListener
            dialog.dismiss()
            val app = requireActivity().application as YantraApplication
            viewLifecycleOwner.lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    app.database.todoDao().update(item.copy(title = nextTitle, priority = chosenPrio))
                }
                reloadTodos()
            }
        }
        dialog.show()
    }

    private fun priorityMeta(priority: Int): Pair<String, Int> = when (priority) {
        2 -> "Urgent" to 0xFFFF5252.toInt()
        1 -> "High" to 0xFFFFD54F.toInt()
        else -> "Norm" to DialogThemeStyler.ACCENT_COLOR
    }

    private inner class TodoAdapter(
        private val onToggle: (TodoEntity, Boolean) -> Unit,
        private val onDelete: (TodoEntity) -> Unit,
        private val onEdit: (TodoEntity) -> Unit,
    ) : ListAdapter<TodoEntity, TodoAdapter.TodoVH>(DIFF) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TodoVH {
            val b = ItemTodoRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return TodoVH(b)
        }

        override fun onBindViewHolder(holder: TodoVH, position: Int) {
            holder.bind(getItem(position))
        }

        inner class TodoVH(private val b: ItemTodoRowBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(item: TodoEntity) {
                val (prioLabel, prioColor) = priorityMeta(item.priority)
                b.todoRowPrioDot.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (item.isCompleted) DialogThemeStyler.DIVIDER_COLOR else prioColor)
                }

                b.todoRowTitle.text = item.title
                if (item.isCompleted) {
                    b.todoRowTitle.paintFlags = b.todoRowTitle.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    b.todoRowTitle.setTextColor(DialogThemeStyler.SECONDARY_TEXT_COLOR)
                } else {
                    b.todoRowTitle.paintFlags = b.todoRowTitle.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                    b.todoRowTitle.setTextColor(DialogThemeStyler.PRIMARY_TEXT_COLOR)
                }

                b.todoRowMeta.text = "#${item.id} • $prioLabel${if (item.isCompleted) " • Done" else ""}"

                b.todoRowCheck.setOnCheckedChangeListener(null)
                b.todoRowCheck.isChecked = item.isCompleted
                b.todoRowCheck.setOnCheckedChangeListener { _, isChecked ->
                    onToggle(item, isChecked)
                }

                b.todoRowContent.setOnClickListener { onEdit(item) }
                b.todoRowDeleteBtn.setOnClickListener { onDelete(item) }
            }
        }
    }

    companion object {
        const val TAG = "TodoManagerDialog"
        private val DIFF = object : DiffUtil.ItemCallback<TodoEntity>() {
            override fun areItemsTheSame(oldItem: TodoEntity, newItem: TodoEntity): Boolean = oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: TodoEntity, newItem: TodoEntity): Boolean = oldItem == newItem
        }
    }
}
