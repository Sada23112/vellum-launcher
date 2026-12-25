package app.vellum.launcher

import android.annotation.SuppressLint
import android.app.Dialog
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import app.vellum.launcher.data.AppEntry
import app.vellum.launcher.data.AppRepository
import app.vellum.launcher.data.LauncherPrefs
import app.vellum.launcher.databinding.ActivityMainBinding
import app.vellum.launcher.ui.DrawerAdapter
import app.vellum.launcher.util.SystemStats
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : android.app.Activity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: LauncherPrefs
    private lateinit var repository: AppRepository
    private lateinit var drawerAdapter: DrawerAdapter
    private lateinit var layoutManager: LinearLayoutManager
    private lateinit var gestureDetector: GestureDetector

    private val handler = Handler(Looper.getMainLooper())
    private val bgExecutor = Executors.newSingleThreadExecutor()
    private val panelInterpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

    private val monoFilter = ColorMatrixColorFilter(
        ColorMatrix().apply { setSaturation(0.18f) }
    )

    private var drawerOpen = false
    private var utilityLeftApp: AppEntry? = null
    private var allApps: List<AppEntry> = emptyList()
    private var backCallback: android.window.OnBackInvokedCallback? = null

    private val statsTicker = object : Runnable {
        override fun run() {
            updateSystemReadouts()
            handler.postDelayed(this, STATS_INTERVAL_MS)
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            loadAppsAsync()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        prefs = LauncherPrefs(this)
        repository = (application as VellumApp).repository
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyEdgeToEdgeInsets()
        applyWallpaperPreference()
        applyScrimAlpha()
        setupDrawer()
        setupGestures()
        setupClickActions()
        updateFocusUi()
        updateDefaultHomeBanner()
        updateSystemReadouts()
        registerPackageListener()
        loadAppsAsync()
    }

    override fun onResume() {
        super.onResume()
        updateDefaultHomeBanner()
        updateSystemReadouts()
        handler.removeCallbacks(statsTicker)
        handler.postDelayed(statsTicker, STATS_INTERVAL_MS)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(statsTicker)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try {
            unregisterReceiver(packageReceiver)
        } catch (_: Exception) {
        }
        bgExecutor.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (drawerOpen) {
            closeDrawer()
        }
        // Home launchers stay on home when back is pressed
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (drawerOpen) {
            closeDrawer()
        }
    }

    private fun applyEdgeToEdgeInsets() {
        val baseHomeTop = dp(14)
        val baseHomeBottom = dp(14)
        val baseSide = dp(16)

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottomSafe = bars.bottom.coerceAtLeast(ime.bottom)

            binding.homeContainer.setPadding(
                baseSide + bars.left,
                baseHomeTop + bars.top,
                baseSide + bars.right,
                baseHomeBottom + bars.bottom
            )
            binding.drawerOverlay.setPadding(
                baseSide + bars.left,
                dp(10) + bars.top,
                dp(10) + bars.right,
                dp(12) + bottomSafe
            )
            insets
        }
    }

    private fun applyScrimAlpha() {
        val color = Color.argb(prefs.scrimAlpha, 17, 20, 21)
        binding.wallpaperScrim.setBackgroundColor(color)
    }

    private fun applyWallpaperPreference() {
        binding.vellumWallpaperImage.visibility =
            if (prefs.useVellumWallpaper) View.VISIBLE else View.GONE
    }

    private fun isDefaultHome(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                return rm.isRoleHeld(RoleManager.ROLE_HOME)
            }
        }
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfo = packageManager.resolveActivity(homeIntent, 0)
        return resolveInfo?.activityInfo?.packageName == packageName
    }

    private fun updateDefaultHomeBanner() {
        val shouldShow = !isDefaultHome() && !prefs.dismissedDefaultPrompt
        binding.defaultHomeBanner.visibility = if (shouldShow) View.VISIBLE else View.GONE
    }

    private fun requestDefaultHome() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_ROLE_HOME)
                    return
                } catch (_: Exception) {
                }
            }
        }
        openIntentSafe(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_ROLE_HOME) {
            updateDefaultHomeBanner()
        }
    }

    private fun setupDrawer() {
        layoutManager = LinearLayoutManager(this)
        drawerAdapter = DrawerAdapter(
            repository = repository,
            onClick = { app ->
                launchApp(app)
                closeDrawer()
            },
            onLongClick = { app -> showAppActionsDialog(app) }
        )
        binding.drawerRecyclerView.apply {
            layoutManager = this@MainActivity.layoutManager
            adapter = drawerAdapter
            setHasFixedSize(true)
            setItemViewCacheSize(16)
        }

        binding.alphabetRail.onLetterSelected = { letter, dragging ->
            if (dragging) {
                binding.railPreviewBubble.text = letter.toString()
                binding.railPreviewBubble.visibility = View.VISIBLE
                val pos = drawerAdapter.findFirstPositionForLetter(letter)
                if (pos >= 0) {
                    layoutManager.scrollToPositionWithOffset(pos, 0)
                }
            } else {
                binding.railPreviewBubble.visibility = View.GONE
            }
        }

        binding.drawerSearchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty()
                binding.drawerSearchClear.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
                refreshDrawerList(query)
            }
        })

        binding.drawerSearchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEARCH) {
                val first = drawerAdapter.getItems().firstOrNull()
                if (first != null) {
                    launchApp(first)
                    closeDrawer()
                }
                true
            } else {
                false
            }
        }

        binding.drawerSearchClear.setOnClickListener {
            binding.drawerSearchInput.text?.clear()
        }
        binding.drawerCloseButton.setOnClickListener { closeDrawer() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestures() {
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null || drawerOpen) return false
                val dy = e2.y - e1.y
                val dx = e2.x - e1.x
                if (abs(dy) > abs(dx) && abs(dy) > dp(48) && abs(velocityY) > 450f) {
                    if (dy < 0) {
                        openDrawer(focusSearch = false)
                        return true
                    } else {
                        expandNotificationShade()
                        return true
                    }
                }
                return false
            }
        })

        binding.homeContainer.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            false
        }
    }

    private fun setupClickActions() {
        binding.memoryCard.setOnClickListener {
            val pulseLaunch = packageManager.getLaunchIntentForPackage("app.vellum.pulse")
            if (pulseLaunch != null) {
                openIntentSafe(pulseLaunch)
            } else {
                openIntentSafe(Intent(Settings.ACTION_MEMORY_CARD_SETTINGS).takeIf {
                    it.resolveActivity(packageManager) != null
                } ?: Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
            }
        }
        binding.memoryCard.setOnLongClickListener {
            openIntentSafe(Intent(Settings.ACTION_SETTINGS))
            true
        }

        binding.cleanButton.setOnClickListener { runSafeClean() }
        binding.cleanButton.setOnLongClickListener {
            openIntentSafe(Intent(Settings.ACTION_SETTINGS))
            true
        }

        binding.focusButton.setOnClickListener {
            prefs.focusModeEnabled = !prefs.focusModeEnabled
            updateFocusUi()
            renderFavorites()
            refreshDrawerList(binding.drawerSearchInput.text?.toString().orEmpty())
        }
        binding.focusButton.setOnLongClickListener {
            val focusLaunch = packageManager.getLaunchIntentForPackage("app.vellum.focus")
            if (focusLaunch != null) {
                openIntentSafe(focusLaunch)
            } else {
                openDrawer(focusSearch = true)
            }
            true
        }

        binding.searchDock.setOnClickListener { openDrawer(focusSearch = true) }
        binding.drawerOpenButton.setOnClickListener { openDrawer(focusSearch = false) }

        binding.utilityLeftButton.setOnClickListener {
            utilityLeftApp?.let { launchApp(it) } ?: openDrawer(focusSearch = true)
        }
        binding.utilitySettingsButton.setOnClickListener { showSettingsDialog() }

        binding.btnBannerSetDefault.setOnClickListener {
            requestDefaultHome()
        }
        binding.btnBannerLater.setOnClickListener {
            prefs.dismissedDefaultPrompt = true
            binding.defaultHomeBanner.visibility = View.GONE
        }
    }

    private fun registerPackageListener() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(packageReceiver, filter)
        }
    }

    private fun loadAppsAsync() {
        bgExecutor.execute {
            val loaded = repository.reloadApps()
            if (!prefs.hasSeededFavorites && loaded.isNotEmpty()) {
                val defaults = repository.findDefaultFavorites(loaded)
                prefs.setPinnedPackages(defaults)
                prefs.hasSeededFavorites = true
            }
            val calc = repository.findUtilityApp(loaded, "calc", listOf("app.vellum.calc"))
            handler.post {
                allApps = loaded
                utilityLeftApp = calc
                binding.utilityLeftLabel.text = calc?.label ?: getString(R.string.utility_calculator)
                renderFavorites()
                refreshDrawerList(binding.drawerSearchInput.text?.toString().orEmpty())
            }
        }
    }

    private fun renderFavorites() {
        val container = binding.favoritesListContainer
        container.removeAllViews()

        val pinnedPkgs = prefs.getPinnedPackages()
        val hiddenInFocus = if (prefs.focusModeEnabled) prefs.getFocusHiddenPackages() else emptySet()
        val appByPkg = allApps.associateBy { it.packageName }
        val favorites = pinnedPkgs.mapNotNull { appByPkg[it] }
            .filter { it.packageName !in hiddenInFocus }

        val inflater = LayoutInflater.from(this)
        val mono = prefs.monochromeIcons

        if (favorites.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Long-press any app in drawer to pin it"
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.vellum_text_muted))
                textSize = 13f
                setPadding(dp(12), dp(18), dp(12), dp(18))
            }
            container.addView(emptyTv)
            return
        }

        favorites.forEachIndexed { index, app ->
            val row = inflater.inflate(R.layout.item_favorite_app, container, false)
            val icon = row.findViewById<ImageView>(R.id.appIcon)
            val label = row.findViewById<TextView>(R.id.appLabel)
            val meta = row.findViewById<TextView>(R.id.appMeta)

            label.text = app.label
            icon.setImageDrawable(repository.getIcon(app))
            icon.colorFilter = if (mono) monoFilter else null
            icon.alpha = if (mono) 0.90f else 1.0f
            meta.visibility = View.GONE

            row.setOnClickListener { launchApp(app) }
            row.setOnLongClickListener {
                showAppActionsDialog(app)
                true
            }
            container.addView(row)

            if (index < favorites.lastIndex) {
                val divider = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(1)
                    ).apply {
                        marginStart = dp(12)
                        marginEnd = dp(12)
                    }
                    setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.glass_divider))
                }
                container.addView(divider)
            }
        }
    }

    private fun refreshDrawerList(query: String) {
        val hiddenInFocus = if (prefs.focusModeEnabled) prefs.getFocusHiddenPackages() else emptySet()
        val visibleSource = if (hiddenInFocus.isEmpty()) {
            allApps
        } else {
            allApps.filter { it.packageName !in hiddenInFocus }
        }
        val filtered = repository.search(query, visibleSource)
        val pinnedSet = prefs.getPinnedPackages().toSet()

        drawerAdapter.submit(filtered, pinnedSet, prefs.monochromeIcons)
        binding.drawerCountText.text = filtered.size.toString()
        binding.drawerEmptyText.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE

        val letters = filtered.map { it.initial }.distinct()
        binding.alphabetRail.setLetters(letters)
        binding.alphabetRail.visibility = if (query.isBlank() && letters.size > 2) View.VISIBLE else View.INVISIBLE
    }

    private fun openDrawer(focusSearch: Boolean) {
        if (drawerOpen) {
            if (focusSearch) showKeyboard()
            return
        }
        drawerOpen = true
        registerDrawerBackCallback()
        binding.drawerOverlay.visibility = View.VISIBLE
        if (prefs.instantMotion) {
            binding.drawerOverlay.alpha = 1f
            binding.drawerOverlay.translationY = 0f
            if (focusSearch) showKeyboard()
        } else {
            binding.drawerOverlay.alpha = 0f
            binding.drawerOverlay.translationY = dp(42).toFloat()
            binding.drawerOverlay.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180L)
                .setInterpolator(panelInterpolator)
                .withEndAction { if (focusSearch) showKeyboard() }
                .start()
        }
    }

    private fun closeDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        unregisterDrawerBackCallback()
        hideKeyboard()
        binding.drawerSearchInput.text?.clear()
        if (prefs.instantMotion) {
            binding.drawerOverlay.visibility = View.GONE
        } else {
            binding.drawerOverlay.animate()
                .alpha(0f)
                .translationY(dp(36).toFloat())
                .setDuration(140L)
                .setInterpolator(panelInterpolator)
                .withEndAction { binding.drawerOverlay.visibility = View.GONE }
                .start()
        }
    }

    private fun updateSystemReadouts() {
        val mem = SystemStats.readMemory(this)
        binding.ramReadoutText.text = "${mem.usedGbText} / ${mem.totalGbText} GB"
        binding.ramProgressBar.progress = mem.usedPercent

        val barColor = when {
            mem.usedPercent >= 84 -> R.color.vellum_warning
            else -> R.color.vellum_primary
        }
        binding.ramProgressBar.progressTintList =
            android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this, barColor))

        val refreshHz = SystemStats.readRefreshRateHz(this)
        binding.refreshRateText.text = "$refreshHz Hz"

        val bat = SystemStats.readBattery(this)
        val batText = if (bat.percent >= 0) "${bat.percent}%" else "--%"
        val tempText = if (bat.tempC > 0) "${bat.tempC}°C" else "--°C"
        binding.batteryTempText.text = "$batText · $tempText"

        val dotColor = if (bat.tempC >= 40) R.color.vellum_warning else R.color.vellum_success
        binding.healthDot.backgroundTintList =
            android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this, dotColor))
    }

    private fun updateFocusUi() {
        val active = prefs.focusModeEnabled
        binding.focusButton.setBackgroundResource(
            if (active) R.drawable.bg_glass_button_active else R.drawable.bg_glass_button
        )
        binding.focusButton.text = getString(if (active) R.string.action_focus_on else R.string.action_focus)
        binding.focusButton.setTextColor(
            ContextCompat.getColor(
                this,
                if (active) R.color.vellum_primary else R.color.vellum_on_surface_variant
            )
        )
        binding.focusStatusBanner.visibility = if (active) View.VISIBLE else View.GONE
    }

    private fun runSafeClean() {
        binding.cleanButton.isEnabled = false
        binding.cleanButton.text = "…"
        val pkgs = allApps.map { it.packageName }

        bgExecutor.execute {
            val freedMb = SystemStats.performSafeTrim(
                context = applicationContext,
                knownPackages = pkgs,
                onTrimSelf = { repository.trimIconCache(0.4f) }
            )
            handler.post {
                updateSystemReadouts()
                binding.ramProgressBar.progressTintList =
                    android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(this, R.color.vellum_success)
                    )
                binding.cleanButton.text = getString(R.string.action_cleaned)
                binding.trimFeedbackText.text = if (freedMb > 10) {
                    "Freed ~$freedMb MB"
                } else {
                    "Memory already lean"
                }
                binding.trimFeedbackText.visibility = View.VISIBLE

                handler.postDelayed({
                    binding.cleanButton.text = getString(R.string.action_clean)
                    binding.cleanButton.isEnabled = true
                    binding.trimFeedbackText.visibility = View.INVISIBLE
                    updateSystemReadouts()
                }, 2000L)
            }
        }
    }

    private fun showAppActionsDialog(app: AppEntry) {
        val dialog = Dialog(this, R.style.Theme_VellumDialog)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val view = layoutInflater.inflate(R.layout.dialog_app_actions, null)
        dialog.setContentView(view)

        val isPinned = app.packageName in prefs.getPinnedPackages()
        val isHidden = app.packageName in prefs.getFocusHiddenPackages()

        view.findViewById<TextView>(R.id.dialogTitle).text = app.label
        view.findViewById<TextView>(R.id.dialogSubtitle).text = app.packageName

        val pinAction = view.findViewById<TextView>(R.id.actionPin)
        pinAction.text = if (isPinned) "Unpin from home" else "Pin to home"
        pinAction.setOnClickListener {
            prefs.togglePinned(app.packageName)
            renderFavorites()
            refreshDrawerList(binding.drawerSearchInput.text?.toString().orEmpty())
            dialog.dismiss()
        }

        val focusAction = view.findViewById<TextView>(R.id.actionFocusHide)
        focusAction.text = if (isHidden) "Show in Focus mode" else "Hide in Focus mode"
        focusAction.setOnClickListener {
            prefs.toggleFocusHidden(app.packageName)
            renderFavorites()
            refreshDrawerList(binding.drawerSearchInput.text?.toString().orEmpty())
            dialog.dismiss()
        }

        view.findViewById<TextView>(R.id.actionAppInfo).setOnClickListener {
            openIntentSafe(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", app.packageName, null)
                }
            )
            dialog.dismiss()
        }

        view.findViewById<TextView>(R.id.actionUninstall).setOnClickListener {
            openIntentSafe(
                Intent(Intent.ACTION_DELETE).apply {
                    data = Uri.fromParts("package", app.packageName, null)
                }
            )
            dialog.dismiss()
        }

        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.86f).toInt(),
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        dialog.show()
    }

    private fun showSettingsDialog() {
        val dialog = Dialog(this, R.style.Theme_VellumDialog)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val view = layoutInflater.inflate(R.layout.dialog_settings, null)
        dialog.setContentView(view)

        val wallSwitch = view.findViewById<Switch>(R.id.switchVellumWallpaper)
        val monoSwitch = view.findViewById<Switch>(R.id.switchMonochrome)
        val instantSwitch = view.findViewById<Switch>(R.id.switchInstantMotion)
        val scrimSeek = view.findViewById<SeekBar>(R.id.seekScrim)

        wallSwitch.isChecked = prefs.useVellumWallpaper
        monoSwitch.isChecked = prefs.monochromeIcons
        instantSwitch.isChecked = prefs.instantMotion
        scrimSeek.progress = prefs.scrimAlpha

        wallSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.useVellumWallpaper = checked
            applyWallpaperPreference()
        }

        monoSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.monochromeIcons = checked
            renderFavorites()
            refreshDrawerList(binding.drawerSearchInput.text?.toString().orEmpty())
        }

        instantSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.instantMotion = checked
        }

        scrimSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    prefs.scrimAlpha = progress
                    applyScrimAlpha()
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        view.findViewById<TextView>(R.id.btnApplyWallpaper).setOnClickListener {
            bgExecutor.execute {
                val ok = try {
                    WallpaperManager.getInstance(applicationContext)
                        .setResource(R.drawable.vellum_wallpaper_mineral)
                    true
                } catch (_: Exception) {
                    false
                }
                handler.post {
                    Toast.makeText(
                        this,
                        if (ok) "Vellum mineral wallpaper applied" else "Couldn't set wallpaper",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            dialog.dismiss()
        }

        view.findViewById<TextView>(R.id.btnSetDefault).setOnClickListener {
            prefs.dismissedDefaultPrompt = false
            requestDefaultHome()
            dialog.dismiss()
        }

        view.findViewById<TextView>(R.id.btnDeviceSettings).setOnClickListener {
            openIntentSafe(Intent(Settings.ACTION_SETTINGS))
            dialog.dismiss()
        }

        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88f).toInt(),
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        dialog.show()
    }

    private fun launchApp(app: AppEntry) {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = app.componentName
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        openIntentSafe(intent)
    }

    private fun openIntentSafe(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
        }
    }

    @SuppressLint("WrongConstant")
    private fun expandNotificationShade() {
        try {
            val sb = getSystemService("statusbar")
            val method = sb.javaClass.getMethod("expandNotificationsPanel")
            method.invoke(sb)
        } catch (_: Exception) {
            openDrawer(focusSearch = true)
        }
    }

    private fun showKeyboard() {
        binding.drawerSearchInput.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(binding.drawerSearchInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.drawerSearchInput.windowToken, 0)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun registerDrawerBackCallback() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backCallback == null) {
            val cb = android.window.OnBackInvokedCallback { closeDrawer() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                cb
            )
            backCallback = cb
        }
    }

    private fun unregisterDrawerBackCallback() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
            backCallback = null
        }
    }

    companion object {
        private const val STATS_INTERVAL_MS = 2500L
        private const val REQ_ROLE_HOME = 1001
    }
}
