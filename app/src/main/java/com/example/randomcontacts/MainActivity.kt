package com.tongxunlu.shengsheng

import android.Manifest
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import android.telecom.TelecomManager
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.ProgressBar
import android.view.WindowManager
import android.view.Gravity
import android.graphics.Typeface
import android.app.DatePickerDialog
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private lateinit var contactCountInput: EditText
    private lateinit var callCountInput: EditText
    private lateinit var smsCountInput: EditText
    private lateinit var startDateInput: EditText
    private lateinit var endDateInput: EditText
    private lateinit var smsStyleInput: EditText
    private lateinit var totals: List<TextView>
    private lateinit var progressBar: ProgressBar
    private lateinit var pages: List<LinearLayout>
    private lateinit var tabs: List<Button>
    private lateinit var scroll: ScrollView
    private var tab = 0
    private val styles = arrayOf("混合", "家人", "同事", "客户", "情侣")
    private lateinit var summaryView: TextView
    private lateinit var contactsView: TextView
    private lateinit var smsView: TextView
    private lateinit var callsView: TextView
    private lateinit var debugView: TextView

    private val model by viewModels<BatchViewModel>()
    private val buttons = mutableListOf<Button>()
    private lateinit var fields: List<EditText>
    private lateinit var roleWarning: Button
    private var dialog: AlertDialog? = null
    private var shown: Preview? = null
    private var wasBusy = false
    private var restoreCount = true
    private var roleAttempted = false

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val action = model.pending ?: return@registerForActivityResult
        model.pending = null
        if (missing(action).isEmpty()) {
            authorize(action)
        } else if (action.kind == Kind.CALL && !roleAttempted && !hasRole(Kind.CALL) &&
            missing(action).none { it == Manifest.permission.READ_CONTACTS }) {
            offerRole(action)
        } else {
            feedback("未获得所需读写权限，操作已取消。请到应用设置检查权限。")
        }
    }

    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val action = model.pending ?: return@registerForActivityResult
        model.pending = null
        if (hasRole(action.kind)) {
            roleAttempted = true
            authorize(action)
        } else feedback("默认应用未变更，操作已取消。")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoreCount = savedInstanceState == null
        roleAttempted = savedInstanceState?.getBoolean("roleAttempted") == true
        tab = savedInstanceState?.getInt("tab") ?: 0
        setContentView(buildUi())
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.screen.collect { render(it) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("tab", tab)
        outState.putBoolean("roleAttempted", roleAttempted)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        roleWarning.visibility = if (hasRole(Kind.SMS) || hasRole(Kind.CALL)) View.VISIBLE else View.GONE
    }

    private fun render(state: Screen) {
        if (restoreCount && state.preview.contacts.isNotEmpty() && !state.busy) {
            contactCountInput.setText(getString(R.string.count_value, state.preview.contacts.size))
            restoreCount = false
        }
        progressBar.visibility = if (state.busy) View.VISIBLE else View.GONE
        val progress = state.progress
        progressBar.isIndeterminate = progress == null
        if (progress != null) {
            progressBar.max = progress.second.coerceAtLeast(1)
            progressBar.progress = progress.first
        }
        for (control in buttons + fields) {
            control.isEnabled = !state.busy
            control.alpha = if (state.busy) .55f else 1f
        }
        summaryView.text = if (progress == null) state.message
            else "${state.message}  ${progress.first} / ${progress.second}"
        if (wasBusy && !state.busy && state.picker == null) {
            Toast.makeText(this, state.message, Toast.LENGTH_LONG).show()
        }
        if (state.busy && !wasBusy) scroll.scrollTo(0, 0)
        wasBusy = state.busy
        debugView.text = state.history
        val data = state.preview
        if (data !== shown) {
            shown = data
            contactsView.text = data.contacts.take(15).joinToString("\n\n") {
                val meta = listOf(it.group, it.company, it.title, it.city).filter(String::isNotBlank).joinToString(" / ")
                "${it.name}  ${it.phone}\n$meta\n${it.note}${if (it.starred) "  ★" else ""}"
            }
            callsView.text = data.calls.take(24).joinToString("\n\n") {
                val label = when (it.type) { "incoming" -> "呼入"; "outgoing" -> "呼出"; else -> "未接" }
                "[$label] ${formatTimestamp(it.epochMs)}\n${it.name} ${it.phone}\n时长 ${it.durationSeconds} 秒"
            }
            smsView.text = data.sms.take(28).joinToString("\n\n") {
                val label = if (it.direction == "inbox") "收件" else "发件"
                "[$label] ${formatTimestamp(it.epochMs)}\n${it.name} ${it.phone}\n${it.body}"
            }
            Kind.entries.forEachIndexed { index, kind -> totals[index].text = getString(R.string.count_value, data.size(kind)) }
            listOf(contactsView, callsView, smsView).forEach {
                if (it.text.isEmpty()) it.text = "尚未生成，请到「生成」页准备数据。"
            }
        }
        state.picker?.let { (action, page) ->
            model.dismissPicker()
            showPicker(action, page)
        }
    }

    private fun feedback(message: String) {
        model.screen.value = model.screen.value.copy(message = message)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun confirm(title: String, message: String, yes: String, proceed: () -> Unit) {
        dialog = AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setNegativeButton("取消", null)
            .setPositiveButton(yes) { _, _ -> proceed() }.show()
    }

    private fun currentBatch(): Boolean {
        val count = contactCountInput.text.toString().toIntOrNull()
        if (count == null || count == 0 || count != model.screen.value.preview.contacts.size) {
            feedback("联系人数量已变化，请先重新生成联系人或恢复原数量。")
            return false
        }
        return true
    }

    private fun spec(kind: Kind): GenerationSpec? {
        val input = if (kind == Kind.CALL) callCountInput else smsCountInput
        val count = input.text.toString().toIntOrNull()
        if (count == null || count !in 1..5000) {
            feedback("请在生成页填写 1 到 5000 之间的整数。")
            return null
        }
        val range = try {
            TimeRange.parse(startDateInput.text.toString(), endDateInput.text.toString())
        } catch (_: java.time.DateTimeException) {
            feedback("日期格式应为 yyyy-MM-dd，请检查日期是否存在。")
            return null
        } catch (_: IllegalArgumentException) {
            feedback("日期须在 1970 至 9999 年内，开始日期应早于或等于结束日期。")
            return null
        }
        return GenerationSpec(count, range, if (kind == Kind.SMS) smsStyleInput.text.toString() else "")
    }

    private fun generate(kind: Kind) {
        if (kind == Kind.CONTACT) {
            val count = contactCountInput.text.toString().toIntOrNull()
            if (count == null || count !in 1..5000) {
                contactCountInput.error = "请输入 1 到 5000 之间的整数"
                contactCountInput.requestFocus()
                return
            }
            confirm("更换本批联系人？", "通话和短信预览将清空。手机上的记录保持不变。", "重新生成") {
                model.generateContacts(count)
            }
        } else if (currentBatch()) {
            spec(kind)?.let { model.generate(kind, it) }
        }
    }

    private fun chooseBatch() {
        val history = model.batches
        if (history.isEmpty()) return feedback("暂无历史批次。")
        val labels = history.mapIndexed { i, item ->
            val time = if (item.created == 0L) "旧版批次" else formatTimestamp(item.created)
            "${if (i == 0) "当前 · " else ""}${item.count} 人  $time"
        }
        dialog = AlertDialog.Builder(this).setTitle("最近使用的联系人批次")
            .setItems(labels.toTypedArray()) { _, index ->
                confirm("恢复联系人？", "恢复所选联系人，清空通话和短信预览。手机上的记录保持不变。", "恢复") {
                    contactCountInput.setText(getString(R.string.count_value, history[index].count))
                    model.generateContacts(restore = history[index])
                }
            }.setNegativeButton("取消", null).show()
    }

    private fun start(action: Action) {
        if (model.pending != null || model.screen.value.busy) return
        roleAttempted = false
        if (action.deleting) return authorize(action)
        if (!currentBatch()) return
        val preview = model.screen.value.preview
        val count = preview.size(action.kind)
        val label = action.kind.label
        if (count == 0) return feedback("请先生成并预览$label。")
        if (action.kind != Kind.CONTACT) {
            val generated = if (action.kind == Kind.CALL) preview.callSpec else preview.smsSpec
            val current = spec(action.kind) ?: return
            if (generated != current) return feedback("参数已变化，请重新生成$label 后再导入。")
        }
        val note = when (action.kind) {
            Kind.CONTACT -> "已存在的相同号码将跳过。"
            Kind.CALL -> "仅在全部通话号码都能匹配系统通讯录时写入。会跳过匹配的重复记录。"
            Kind.SMS -> "仅写入本地短信库，不发送短信。会跳过匹配的重复记录。"
        }
        confirm("导入$label", "将当前预览批次的 $count 条$label 写入系统，可能同步至云端。$note", "导入") { authorize(action) }
    }

    private fun missing(action: Action): Array<String> {
        val required = when (action.kind) {
            Kind.CONTACT -> listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
            Kind.CALL -> listOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG) +
                if (action.deleting) emptyList() else listOf(Manifest.permission.READ_CONTACTS)
            Kind.SMS -> listOf(Manifest.permission.READ_SMS)
        }
        return required.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }.toTypedArray()
    }

    private fun hasRole(kind: Kind): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            val role = if (kind == Kind.SMS) RoleManager.ROLE_SMS else RoleManager.ROLE_DIALER
            return getSystemService(RoleManager::class.java)?.isRoleHeld(role) == true
        }
        return if (kind == Kind.SMS) Telephony.Sms.getDefaultSmsPackage(this) == packageName
            else getSystemService(TelecomManager::class.java)?.defaultDialerPackage == packageName
    }

    private fun authorize(action: Action) {
        if (action.kind == Kind.SMS && !hasRole(Kind.SMS)) return offerRole(action)
        val missing = missing(action)
        if (missing.isEmpty()) {
            model.run(action)
        } else {
            model.pending = action
            try {
                permissions.launch(missing)
            } catch (_: RuntimeException) {
                model.pending = null
                feedback("系统未能启动权限申请，请检查应用设置。")
            }
        }
    }

    private fun offerRole(action: Action) {
        val sms = action.kind == Kind.SMS
        val role = if (sms) "短信" else "电话"
        val warning = if (sms) "本应用没有完整的短信和彩信接收功能，切换后可能漏收消息。"
            else "本应用没有完整的拨号和接听界面，切换后可能影响通话。"
        confirm("临时切换默认$role 应用？",
            "${warning}仅建议在测试设备操作，完成后请立即恢复原默认应用。", "打开系统选择") {
            try {
                val request = if (Build.VERSION.SDK_INT >= 29) {
                    val manager = getSystemService(RoleManager::class.java)
                    val name = if (sms) RoleManager.ROLE_SMS else RoleManager.ROLE_DIALER
                    if (manager == null || !manager.isRoleAvailable(name)) return@confirm feedback("设备不支持此默认应用。")
                    manager.createRequestRoleIntent(name)
                } else if (sms) {
                    Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
                        .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName)
                } else {
                    Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                        .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, packageName)
                }
                model.pending = action
                roleRequest.launch(request)
            } catch (_: RuntimeException) {
                model.pending = null
                feedback("系统未能打开默认应用选择页，操作已取消。")
            }
        }
    }

    private fun showPicker(action: Action, page: Page) {
        val kind = action.kind
        val items = page.rows
        val checked = BooleanArray(items.size)
        val search = input("筛选当前类别的展示文字", action.search).apply {
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val list = ListView(this).apply {
            choiceMode = ListView.CHOICE_MODE_MULTIPLE
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_list_item_multiple_choice, items.map { it.label })
        }
        val picker = AlertDialog.Builder(this)
            .setTitle("${kind.label} · 第 ${action.page + 1} 页")
            .setNegativeButton("取消", null)
            .setNeutralButton("全选本页", null)
            .setPositiveButton("下一步", null).create()
        fun loadPage(next: Action) {
            picker.dismiss()
            start(next)
        }
        val content = column().apply {
            setPadding(dp(16), dp(6), dp(16), 0)
            addView(caption("含手机原有数据。翻页或筛选后清空勾选。"))
            addView(search)
            addView(row().apply {
                addView(button("上一页") { loadPage(action.copy(page = action.page - 1)) }.apply {
                    isEnabled = action.page > 0
                    alpha = if (isEnabled) 1f else .4f
                })
                addView(button("筛选", true) { loadPage(action.copy(search = search.text.toString().trim(), page = 0)) })
                addView(button("下一页") { loadPage(action.copy(page = action.page + 1)) }.apply {
                    isEnabled = page.more
                    alpha = if (isEnabled) 1f else .4f
                })
            })
            if (items.isEmpty()) addView(caption("这里没有记录，请清空筛选词或返回上一页。"))
            else addView(list, LinearLayout.LayoutParams(-1, -2, 1f))
        }
        dialog = picker
        picker.setView(content)
        picker.window?.apply {
            addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        picker.show()
        picker.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val toggle = picker.getButton(AlertDialog.BUTTON_NEUTRAL)
        toggle.isEnabled = items.isNotEmpty()
        list.setOnItemClickListener { _, _, pos, _ ->
            checked[pos] = list.isItemChecked(pos)
            toggle.setText(if (checked.all { it }) R.string.clear_selection else R.string.select_all)
        }
        toggle.setOnClickListener {
            val select = checked.any { !it }
            checked.indices.forEach { i ->
                checked[i] = select
                list.setItemChecked(i, select)
            }
            toggle.setText(if (select) R.string.clear_selection else R.string.select_all)
        }
        picker.getButton(AlertDialog.BUTTON_POSITIVE).apply {
            isEnabled = items.isNotEmpty()
            setOnClickListener {
                val selected = items.filterIndexed { i, _ -> checked[i] }
                if (selected.isEmpty()) return@setOnClickListener feedback("请先勾选记录。")
                picker.dismiss()
                val note = if (kind == Kind.CONTACT) "所选条目下的全部号码及资料都会删除，可能同步到云端。" else ""
                confirm("删除 ${selected.size} 条${kind.label}？",
                    "所选项可能包含手机原有数据。$note 本应用不备份，删除后不可撤销。", "确认删除") {
                    model.delete(kind, selected)
                }
            }
        }
    }

    private val ink = Color.rgb(23, 62, 56)
    private val accent = Color.rgb(15, 103, 86)
    private val muted = Color.rgb(79, 99, 93)
    private val mint = Color.rgb(222, 239, 229)
    private val paper = Color.rgb(247, 247, 240)
    private val danger = Color.rgb(153, 49, 31)

    private fun selectPage(index: Int) {
        tab = index
        pages.forEachIndexed { i, page -> page.visibility = if (i == tab) View.VISIBLE else View.GONE }
        tabs.forEachIndexed { i, button ->
            button.isSelected = i == tab
            button.background = rounded(if (i == tab) ink else mint)
            button.setTextColor(if (i == tab) Color.WHITE else ink)
        }
        scroll.scrollTo(0, 0)
    }

    private fun chooseDate(field: EditText) {
        val date = runCatching { LocalDate.parse(field.text) }.getOrDefault(LocalDate.now())
        dialog = DatePickerDialog(this, { _, year, month, day ->
            field.setText(LocalDate.of(year, month + 1, day).toString())
        }, date.year, date.monthValue - 1, date.dayOfMonth).apply {
            datePicker.minDate = LocalDate.of(1970, 1, 1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            datePicker.maxDate = System.currentTimeMillis()
            show()
        }
    }

    private fun buildUi(): View {
        val root = column().apply {
            setBackgroundColor(paper)
            if (Build.VERSION.SDK_INT >= 35) androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.ime())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        roleWarning = button("已设为默认电话或短信应用 · 点此恢复原应用", full = true) {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            } catch (_: RuntimeException) {
                feedback("请在系统设置中搜索默认应用。")
            }
        }.apply {
            visibility = View.GONE
            setTextColor(Color.WHITE)
            background = rounded(danger)
        }
        root.addView(roleWarning)
        tabs = listOf("生成", "预览与导入", "管理").mapIndexed { i, title ->
            button(title) { selectPage(i) }
        }
        root.addView(row().apply {
            setPadding(dp(12), dp(10), dp(12), 0)
            tabs.forEach { addView(it) }
        })
        scroll = ScrollView(this).apply { id = R.id.main_scroll }
        val content = column().apply { setPadding(dp(14), dp(4), dp(14), dp(24)) }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        totals = Kind.entries.map { label("0", 23f, Color.WHITE, true).apply { gravity = Gravity.CENTER } }
        content.addView(card(ink).apply {
            addView(label("通讯录生生", 24f, Color.WHITE, true))
            addView(label("本地模拟数据    /    当前批次", 13f, mint))
            addView(row().apply {
                setPadding(0, dp(12), 0, 0)
                Kind.entries.forEachIndexed { i, kind ->
                    addView(column().apply {
                        addView(totals[i], -1, -2)
                        addView(label(kind.label, 13f, mint).apply { gravity = Gravity.CENTER }, -1, -2)
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                }
            })
        })
        summaryView = label("正在初始化…", 14f, ink).apply {
            setPadding(dp(10), 0, dp(10), dp(10))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        content.addView(summaryView)
        content.addView(progressBar)
        pages = List(3) { column().also { content.addView(it) } }
        val today = LocalDate.now()
        contactCountInput = input("人数", "50", true)
        callCountInput = input("通话条数", "500", true)
        smsCountInput = input("短信条数", "500", true)
        startDateInput = input("开始日期", today.minusDays(90).toString())
        endDateInput = input("结束日期", today.toString())
        smsStyleInput = input("短信风格", styles.first())
        fields = listOf(contactCountInput, callCountInput, smsCountInput, startDateInput, endDateInput, smsStyleInput)
        val ids = listOf(R.id.contact_count, R.id.call_count, R.id.sms_count, R.id.date_start, R.id.date_end, R.id.sms_style)
        fields.forEachIndexed { i, field -> field.id = ids[i] }
        listOf(startDateInput, endDateInput, smsStyleInput).forEach { field ->
            field.isFocusable = false
            field.setOnClickListener {
                if (field !== smsStyleInput) chooseDate(field)
                else dialog = AlertDialog.Builder(this).setTitle("短信风格")
                    .setItems(styles) { _, i -> field.setText(styles[i]) }.show()
            }
        }
        fun LinearLayout.addField(title: String, field: EditText) {
            addView(caption(title).apply { labelFor = field.id })
            addView(field)
        }
        fun action(text: String, primary: Boolean = true, click: () -> Unit) =
            button(text, primary, true, click).also { buttons.add(it) }
        pages[0].apply {
            addView(card().apply {
                addView(heading("01    联系人"))
                addView(caption("启动时自动准备一批。通话和个人短信会使用这批号码。"))
                addField("联系人数量 · 1–5000", contactCountInput)
                addView(action("重新生成联系人") { generate(Kind.CONTACT) })
                addView(action("恢复历史批次", false) { chooseBatch() })
            })
            addView(card().apply {
                addView(heading("02    日期范围"))
                addView(caption("通话和短信共用，点击日期选择。"))
                addView(row().apply {
                    addView(column().apply { addField("开始", startDateInput) }, weighted())
                    addView(column().apply { addField("结束", endDateInput) }, weighted())
                })
            })
            addView(card().apply {
                addView(heading("03    通话与短信"))
                addField("通话数量 · 1–5000", callCountInput)
                addView(action("生成通话记录") { generate(Kind.CALL) })
                addField("短信数量 · 1–5000", smsCountInput)
                addField("短信风格", smsStyleInput)
                addView(action("生成短信") { generate(Kind.SMS) })
            })
            addView(action("查看预览与导入选项", false) { selectPage(1) })
        }
        contactsView = label("", 14f, muted)
        callsView = label("", 14f, muted)
        smsView = label("", 14f, muted)
        pages[1].apply {
            addView(caption("仅显示部分样本，导入整批数据。随机号码可能属于真人，请勿拨打或发送消息。"))
            val samples = listOf(contactsView, callsView, smsView)
            Kind.entries.forEachIndexed { i, kind ->
                addView(card().apply {
                    addView(heading(kind.label))
                    val sample = samples[i].apply { visibility = View.GONE }
                    val title = "展开样本 · 最多 ${listOf(15, 24, 28)[i]} 条"
                    val toggle = button(title, full = true).also { buttons.add(it) }
                    toggle.setOnClickListener {
                        val show = sample.visibility != View.VISIBLE
                        sample.visibility = if (show) View.VISIBLE else View.GONE
                        toggle.text = if (show) "收起样本" else title
                    }
                    addView(toggle)
                    addView(sample)
                    addView(action("导入本批${kind.label}") { start(Action(kind, false)) })
                })
            }
        }
        debugView = label("", 14f, muted)
        pages[2].apply {
            addView(card().apply {
                addView(label("手动删除系统数据", 18f, danger, true))
                addView(caption("列表包含手机原有数据。请逐项核对，确认后直接删除，不备份。"))
                Kind.entries.forEach { kind ->
                    addView(action("选择要删除的${kind.label}", false) { start(Action(kind, true)) }.apply {
                        setTextColor(danger)
                        background = rounded(Color.rgb(255, 235, 226))
                    })
                }
            })
            addView(card().apply {
                addView(heading("本次操作记录"))
                addView(debugView)
            })
        }
        selectPage(tab)
        return root
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    private fun weighted() = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(2), 0, dp(2), dp(6)) }
    private fun fullWidth() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }

    private fun input(hintText: String, value: String, number: Boolean = false) = EditText(this).apply {
        hint = hintText
        inputType = if (number) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
        setSingleLine()
        setText(value)
        textSize = 15f
        setTextColor(ink)
        setHintTextColor(muted)
        background = rounded(paper)
        minHeight = dp(48)
        setPadding(dp(10), dp(8), dp(10), dp(8))
        layoutParams = fullWidth()
    }

    private fun button(title: String, primary: Boolean = false, full: Boolean = false, click: () -> Unit = {}) =
        Button(this).apply {
            text = title
            isAllCaps = false
            textSize = 15f
            setTextColor(if (primary) Color.WHITE else ink)
            background = rounded(if (primary) accent else mint)
            setPadding(dp(5), dp(8), dp(5), dp(8))
            minHeight = dp(48)
            minWidth = 0
            layoutParams = if (full) fullWidth() else weighted()
            setOnClickListener { click() }
        }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(dp(3).toFloat(), 1f)
    }
    private fun heading(title: String) = label(title, 18f, ink, true).apply { setPadding(0, 0, 0, dp(6)) }
    private fun caption(title: String) = label(title, 14f, muted).apply { setPadding(0, dp(3), 0, dp(7)) }

    private fun card(color: Int = Color.WHITE) = column().apply {
        background = rounded(color, 18)
        setPadding(dp(16), dp(14), dp(16), dp(12))
        layoutParams = fullWidth()
    }

    private fun rounded(fill: Int, radius: Int = 12) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(fill)
    }
}
