package com.coderGtm.yantra.ui.suggestions

import android.annotation.SuppressLint
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.data.db.PrimarySuggestionEntity
import com.coderGtm.yantra.databinding.DialogPrimarySuggestionsBinding
import com.coderGtm.yantra.databinding.ItemPrimarySuggestionBinding
import com.coderGtm.yantra.ui.DialogThemeStyler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections

/**
 * SCR-05: Primary Suggestions Manager with drag-to-reorder and visibility toggles.
 */
class PrimarySuggestionsDialogFragment : DialogFragment() {

    private var _binding: DialogPrimarySuggestionsBinding? = null
    private val binding get() = _binding!!

    private val items = mutableListOf<PrimarySuggestionEntity>()
    private lateinit var adapter: ReorderAdapter
    private lateinit var touchHelper: ItemTouchHelper

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        setStyle(STYLE_NO_TITLE, R.style.Theme_Yantra_Dialog)
        return super.onCreateDialog(savedInstanceState)
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogPrimarySuggestionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        DialogThemeStyler.applyDarkDialogContainer(binding.primarySuggestionsShell)
        val db = (requireActivity().application as YantraApplication).database
        val dao = db.primarySuggestionDao()

        val callback = object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0,
        ) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder,
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false
                Collections.swap(items, from, to)
                adapter.notifyItemMoved(from, to)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
        }

        touchHelper = ItemTouchHelper(callback)
        adapter = ReorderAdapter(
            items = items,
            onStartDrag = { vh -> touchHelper.startDrag(vh) },
            onToggleVisible = { position, checked ->
                items[position] = items[position].copy(isVisible = checked)
            },
        )

        binding.primarySuggestionsList.layoutManager = LinearLayoutManager(requireContext())
        binding.primarySuggestionsList.adapter = adapter
        touchHelper.attachToRecyclerView(binding.primarySuggestionsList)

        viewLifecycleOwner.lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) { dao.getAll() }
            items.clear()
            items.addAll(loaded.sortedBy { it.sortOrder })
            adapter.notifyDataSetChanged()
        }

        binding.addTokenBtn.setOnClickListener {
            val raw = binding.addTokenInput.text?.toString().orEmpty().trim()
            if (raw.isEmpty()) return@setOnClickListener
            if (items.any { it.token.equals(raw, ignoreCase = true) }) {
                binding.addTokenInput.error = getString(R.string.duplicate_suggestion_error)
                return@setOnClickListener
            }
            binding.addTokenInput.error = null
            val added = PrimarySuggestionEntity(
                token = raw,
                tokenType = "COMMAND",
                sortOrder = items.size,
                isVisible = true,
            )
            items.add(added)
            adapter.notifyItemInserted(items.lastIndex)
            binding.addTokenInput.setText("")
        }

        binding.cancelSuggestionsBtn.setOnClickListener { dismiss() }

        binding.saveSuggestionsBtn.setOnClickListener {
            val reindexed = items.mapIndexed { idx, entry ->
                entry.copy(sortOrder = idx)
            }
            viewLifecycleOwner.lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    dao.upsertAll(reindexed)
                }
                setFragmentResult(RESULT_KEY, bundleOf(RESULT_UPDATED to true))
                dismiss()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private class ReorderAdapter(
        private val items: List<PrimarySuggestionEntity>,
        private val onStartDrag: (RecyclerView.ViewHolder) -> Unit,
        private val onToggleVisible: (Int, Boolean) -> Unit,
    ) : RecyclerView.Adapter<ReorderAdapter.ViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val binding = ItemPrimarySuggestionBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false,
            )
            return ViewHolder(binding)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        inner class ViewHolder(
            private val itemBinding: ItemPrimarySuggestionBinding,
        ) : RecyclerView.ViewHolder(itemBinding.root) {

            @SuppressLint("ClickableViewAccessibility")
            fun bind(item: PrimarySuggestionEntity) {
                itemBinding.tokenNameText.text = item.token
                itemBinding.tokenTypeText.text = item.tokenType
                DialogThemeStyler.styleSwitch(itemBinding.visibleSwitch)
                itemBinding.visibleSwitch.setOnCheckedChangeListener(null)
                itemBinding.visibleSwitch.isChecked = item.isVisible
                itemBinding.visibleSwitch.setOnCheckedChangeListener { _, isChecked ->
                    val pos = bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        onToggleVisible(pos, isChecked)
                    }
                }
                itemBinding.dragHandle.setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        onStartDrag(this)
                    }
                    false
                }
            }
        }
    }

    companion object {
        const val TAG = "PrimarySuggestionsDialog"
        const val RESULT_KEY = "primary_suggestions_result"
        const val RESULT_UPDATED = "suggestions_updated"
    }
}
