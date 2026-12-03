package app.wywoz

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val stamp = DateTimeFormatter.ofPattern("dd.MM HH:mm")
    private lateinit var store: Store
    private lateinit var dateView: TextView
    private lateinit var addressView: TextView
    private lateinit var clockView: TextView
    private lateinit var content: LinearLayout
    private lateinit var statusView: TextView
    private lateinit var updateButton: Button
    private lateinit var reminderButton: Button
    private var checkingUpdate = false
    private var downloading = false
    private var awaitingInstall = false
    private var offeredVersion = 0
    private var lastUpdateAttempt = 0L
    private var schedule: Schedule? = null
    private var shownNumberId: String? = null
    private var loading = false
    private var lastError: String? = null
    private var lastAttempt = 0L
    private var renderedDay: LocalDate? = null
    private var setupShown = false

    private val tick = object : Runnable {
        override fun run() {
            if (LocalDate.now() != renderedDay) render() else updateClock()
            val s = schedule
            if (s == null || System.currentTimeMillis() - s.fetchedAt > REFRESH_MS) refresh(false)
            maybeCheckUpdate()
            handler.postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000 + 200)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupShown = savedInstanceState != null
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        store = Store(this)
        updateUiScale()
        setContentView(buildLayout())
        if (Updates.downloadedVersion(this) <= Updates.current) Updates.apkFile(this).delete()
        runCatching { Updates.schedule(this) }
        runCatching { Reminder.schedule(this) }
    }

    override fun onResume() {
        super.onResume()
        val id = store.numberId
        if (id == null) {
            if (setupShown) finish() else {
                setupShown = true
                startActivity(Intent(this, SetupActivity::class.java))
            }
            return
        }
        if (id != shownNumberId) {
            shownNumberId = id
            lastError = null
            lastAttempt = 0L
        }
        addressView.text = store.address
        schedule = store.loadSchedule()
        hideSystemBars()
        render()
        updateUpdateButton()
        if (awaitingInstall && packageManager.canRequestPackageInstalls()) installUpdate()
        maybeCheckUpdate(true)
        askNotificationPermission()
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateUiScale()
        setContentView(buildLayout())
        if (store.numberId == null) return
        addressView.text = store.address
        hideSystemBars()
        render()
        updateUpdateButton()
    }

    private fun buildLayout(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
        }
        root.applySystemInsets(px(24))

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        dateView = label("", 30f, TEXT, bold = true)
        addressView = label("", 18f, MUTED)
        titles.addView(dateView)
        titles.addView(addressView)
        clockView = label("", 64f, TEXT, bold = true)
        header.addView(titles, LinearLayout.LayoutParams(0, WRAP, 1f))
        header.addView(clockView, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = px(16) })

        content = LinearLayout(this)

        val footer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        statusView = label("", 15f, MUTED).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        statusView.setOnLongClickListener {
            showRaw()
            true
        }
        footer.addView(statusView, LinearLayout.LayoutParams(MATCH, WRAP))
        val buttons = FlowLayout(this, dp(4))
        updateButton = flatButton("") { startUpdate() }.apply {
            setTextColor(ACCENT)
            typeface = Typeface.DEFAULT_BOLD
            visibility = View.GONE
        }
        buttons.addView(updateButton)
        reminderButton = flatButton(reminderLabel()) { pickReminder() }
        buttons.addView(reminderButton)
        buttons.addView(flatButton("Odśwież") {
            refresh(true)
            maybeCheckUpdate(true)
        })
        buttons.addView(flatButton("Zmień adres") { startActivity(Intent(this, SetupActivity::class.java)) })
        footer.addView(buttons, LinearLayout.LayoutParams(MATCH, WRAP))

        root.addView(header, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f).apply {
            topMargin = px(24)
            bottomMargin = px(12)
        })
        root.addView(footer, LinearLayout.LayoutParams(MATCH, WRAP))
        return root
    }

    private fun render() {
        val today = LocalDate.now()
        renderedDay = today
        updateClock()
        content.removeAllViews()
        content.orientation = LinearLayout.VERTICAL
        val upcoming = schedule?.pickups?.filter { !it.date.isBefore(today) }.orEmpty()
        when {
            upcoming.isNotEmpty() -> showSchedule(upcoming, today)
            loading -> showMessage("Pobieram harmonogram…")
            lastError != null -> showError()
            schedule == null -> {
                showMessage("Pobieram harmonogram…")
                refresh(true)
            }
            else -> showMessage("Brak zaplanowanych odbiorów w harmonogramie")
        }
        updateStatus()
    }

    private fun refresh(manual: Boolean) {
        val id = store.numberId ?: return
        if (loading) return
        if (!manual && System.currentTimeMillis() - lastAttempt < RETRY_MS) return
        loading = true
        lastAttempt = System.currentTimeMillis()
        updateStatus()
        Thread {
            var raw: String? = null
            val result = runCatching {
                val text = PdfText.extract(applicationContext, MpoApi.pdf(id))
                raw = text
                ScheduleParser.parse(text)
            }
            runOnUiThread {
                loading = false
                if (isDestroyed) return@runOnUiThread
                if (id != store.numberId) {
                    render()
                    return@runOnUiThread
                }
                raw?.let { store.rawText = it }
                result.onSuccess { pickups ->
                    if (pickups.isEmpty()) {
                        lastError = "Nie udało się odczytać dat z PDF"
                    } else {
                        val fresh = Schedule(System.currentTimeMillis(), pickups)
                        store.saveSchedule(fresh)
                        schedule = fresh
                        lastError = null
                    }
                }.onFailure { e ->
                    lastError = e.message ?: e.javaClass.simpleName
                }
                render()
            }
        }.start()
    }

    private fun showSchedule(upcoming: List<Pickup>, today: LocalDate) {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        content.orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL

        val hero = heroCard(upcoming.first(), today)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        list.addView(label("Kolejne odbiory", 18f, MUTED))
        val rest = upcoming.drop(1).take(12)
        rest.forEach { list.addView(row(it, today)) }
        if (rest.isEmpty()) list.addView(label("Brak kolejnych terminów w harmonogramie", 18f, MUTED))
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(list)
        }

        if (landscape) {
            val heroScroll = ScrollView(this).apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
                addView(hero)
            }
            content.addView(heroScroll, LinearLayout.LayoutParams(0, MATCH, 1f))
            content.addView(scroll, LinearLayout.LayoutParams(0, MATCH, 1.2f).apply { marginStart = px(24) })
        } else {
            content.addView(hero, LinearLayout.LayoutParams(MATCH, WRAP))
            content.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = px(24) })
        }
    }

    private fun heroCard(p: Pickup, today: LocalDate): View {
        val days = ChronoUnit.DAYS.between(today, p.date).toInt()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(32), px(28), px(32), px(28))
            background = rounded(CARD, px(24).toFloat())
        }
        card.addView(label("Najbliższy odbiór", 18f, MUTED))
        card.addView(label(Dates.relative(days), 64f, if (days <= 1) ACCENT else TEXT, bold = true))
        card.addView(label(Dates.full(p.date), 24f, TEXT))
        if (days == 1) {
            card.addView(label("Wystaw pojemniki dziś wieczorem", 18f, ACCENT).apply { setPadding(0, px(6), 0, 0) })
        }
        val chips = FlowLayout(this, px(12))
        p.types.forEach { chips.addView(chip(it, 26f, px(14))) }
        card.addView(chips, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(18) })
        return card
    }

    private fun row(p: Pickup, today: LocalDate): View {
        val days = ChronoUnit.DAYS.between(today, p.date).toInt()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(20), px(14), px(20), px(14))
            background = rounded(CARD, px(16).toFloat())
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(10) }
        }
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            minimumWidth = px(150)
        }
        left.addView(label(Dates.short(p.date), 22f, TEXT, bold = true))
        left.addView(label(Dates.relative(days), 15f, MUTED))
        row.addView(left, LinearLayout.LayoutParams(WRAP, WRAP))
        val chips = FlowLayout(this, px(8))
        p.types.forEach { chips.addView(chip(it, 18f, px(10))) }
        row.addView(chips, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = px(12) })
        return row
    }

    private fun chip(type: String, size: Float, pad: Int): TextView {
        val bg = WasteStyle.color(type)
        return TextView(this).apply {
            text = type
            textSize = scaledText(size)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(WasteStyle.textColor(bg))
            setPadding(pad + px(6), pad, pad + px(6), pad)
            background = rounded(bg, px(12).toFloat())
        }
    }

    private fun showMessage(text: String) {
        val view = label(text, 26f, MUTED).apply { gravity = Gravity.CENTER }
        content.addView(view, LinearLayout.LayoutParams(MATCH, MATCH))
    }

    private fun showError() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        box.addView(label("Nie udało się pobrać harmonogramu", 26f, TEXT, bold = true).apply { gravity = Gravity.CENTER })
        box.addView(label(lastError.orEmpty(), 18f, MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(16))
        })
        box.addView(flatButton("Spróbuj ponownie") { refresh(true) })
        if (store.rawText != null) box.addView(flatButton("Pokaż tekst z PDF") { showRaw() })
        content.addView(box, LinearLayout.LayoutParams(MATCH, MATCH))
    }

    private fun updateClock() {
        val now = LocalTime.now()
        clockView.text = String.format(Locale.ROOT, "%02d:%02d", now.hour, now.minute)
        dateView.text = Dates.full(LocalDate.now()).replaceFirstChar { it.uppercase() }
    }

    private fun updateStatus() {
        val time = schedule?.let { stamp.format(Instant.ofEpochMilli(it.fetchedAt).atZone(ZoneId.systemDefault())) }
        val main = when {
            loading -> "Pobieram harmonogram…"
            lastError != null -> listOfNotNull("Błąd: $lastError", time?.let { "dane z $it" }).joinToString(" · ")
            time != null -> "Zaktualizowano $time"
            else -> null
        }
        statusView.text = listOfNotNull(main, "wersja ${Updates.currentName}").joinToString(" · ")
    }

    private fun updateUpdateButton() {
        val latest = store.latestVersion
        updateButton.text = "Zaktualizuj do wersji ${store.latestName}"
        updateButton.visibility = if (latest > Updates.current) View.VISIBLE else View.GONE
    }

    private fun maybeCheckUpdate(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (checkingUpdate) return
        if (!force && (now - store.lastUpdateCheck < Updates.CHECK_MS || now - lastUpdateAttempt < RETRY_MS)) return
        checkingUpdate = true
        lastUpdateAttempt = now
        Thread {
            Updates.check(applicationContext)
            runOnUiThread {
                checkingUpdate = false
                if (!isDestroyed) {
                    updateUpdateButton()
                    offerUpdate()
                }
            }
        }.start()
    }

    private fun offerUpdate() {
        val latest = store.latestVersion
        if (latest <= Updates.current || latest <= offeredVersion || downloading || isFinishing) return
        offeredVersion = latest
        AlertDialog.Builder(this)
            .setTitle("Nowa wersja ${store.latestName}")
            .setMessage(listOfNotNull("Masz wersję ${Updates.currentName}.", store.latestNotes?.takeIf { it.isNotBlank() }).joinToString("\n\n"))
            .setPositiveButton("Aktualizuj") { _, _ -> startUpdate() }
            .setNegativeButton("Później", null)
            .show()
    }

    private fun startUpdate() {
        if (downloading) return
        val cached = Updates.downloadedVersion(this)
        if (cached > Updates.current && cached >= store.latestVersion) {
            installUpdate()
            return
        }
        downloading = true
        val progressText = TextView(this).apply { text = "Pobieranie… 0%" }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), 0)
            addView(progressText)
            addView(bar, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(12) })
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Aktualizacja do wersji ${store.latestName}")
            .setView(box)
            .setCancelable(false)
            .show()
        Thread {
            val result = runCatching {
                Updates.download(applicationContext) { p ->
                    runOnUiThread {
                        bar.progress = p
                        progressText.text = "Pobieranie… $p%"
                    }
                }
            }
            runOnUiThread {
                downloading = false
                if (isDestroyed) return@runOnUiThread
                dialog.dismiss()
                result.onSuccess { installUpdate() }.onFailure { e ->
                    AlertDialog.Builder(this)
                        .setTitle("Nie udało się pobrać aktualizacji")
                        .setMessage(e.message ?: e.javaClass.simpleName)
                        .setPositiveButton("Spróbuj ponownie") { _, _ -> startUpdate() }
                        .setNegativeButton("Zamknij", null)
                        .show()
                }
            }
        }.start()
    }

    private fun installUpdate() {
        if (!packageManager.canRequestPackageInstalls()) {
            awaitingInstall = true
            Toast.makeText(this, "Zezwól na instalowanie aplikacji, potem wróć do apki", Toast.LENGTH_LONG).show()
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) }
            return
        }
        awaitingInstall = false
        runCatching { startActivity(Updates.installIntent()) }
    }

    private fun reminderLabel(): String {
        val m = store.reminderMinutes
        return if (store.reminderEnabled) String.format(Locale.ROOT, "Przypomnienie %02d:%02d", m / 60, m % 60) else "Przypomnienie wył."
    }

    private fun pickReminder() {
        val m = store.reminderMinutes
        TimePickerDialog(this, { _, hour, minute ->
            store.reminderEnabled = true
            store.reminderMinutes = hour * 60 + minute
            Reminder.schedule(this)
            reminderButton.text = reminderLabel()
            showNextReminder()
        }, m / 60, m % 60, true).apply {
            setTitle("Przypomnienie dzień przed odbiorem")
            setButton(DialogInterface.BUTTON_NEUTRAL, "Wyłącz") { _, _ ->
                store.reminderEnabled = false
                Reminder.schedule(this@MainActivity)
                reminderButton.text = reminderLabel()
            }
        }.show()
    }

    private fun showNextReminder() {
        val next = Reminder.next(this)
        val text = if (next == null) "Brak odbiorów do przypomnienia w harmonogramie" else String.format(
            Locale.ROOT, "Najbliższe przypomnienie: %s o %02d:%02d (odbiór %s)",
            Dates.short(next.first.toLocalDate()), next.first.hour, next.first.minute, Dates.short(next.second.date)
        )
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 || store.askedNotifications) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        store.askedNotifications = true
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    private fun showRaw() {
        val raw = store.rawText ?: return
        AlertDialog.Builder(this)
            .setTitle("Tekst odczytany z PDF")
            .setMessage(raw.take(20_000))
            .setPositiveButton("Zamknij", null)
            .setNeutralButton("Kopiuj") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("pdf", raw))
            }
            .show()
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }
    }

    companion object {
        private const val REFRESH_MS = 12 * 60 * 60 * 1000L
        private const val RETRY_MS = 15 * 60 * 1000L
    }
}
