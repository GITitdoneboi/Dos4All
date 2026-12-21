package com.dos4all

import android.app.Activity
import android.content.ActivityNotFoundException
import android.app.AlertDialog
import android.content.Intent
import android.hardware.input.InputManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.ProgressBar
import android.text.InputType
import android.text.InputFilter
import android.text.TextUtils
import android.text.TextWatcher
import android.text.Editable
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.dos4all.providers.CatalogEntry
import com.dos4all.providers.ArchiveCompatibility
import com.dos4all.providers.ArchiveRelease
import com.dos4all.providers.ArchiveSort
import com.dos4all.providers.CatalogPage
import com.dos4all.providers.ClassicDosGame
import com.dos4all.providers.ClassicDosGamesCatalog
import com.dos4all.providers.ClassicDosGamesProvider
import com.dos4all.providers.InternetArchiveProvider
import com.dos4all.providers.ExoDosEntry
import com.dos4all.providers.ExoDosArtwork
import com.dos4all.providers.ExoDosIndex
import com.dos4all.providers.ExoDosProvider
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.io.IOException
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject

class MainActivity : Activity(), InputManager.InputDeviceListener {
    private lateinit var root: FrameLayout
    private lateinit var home: View
    private lateinit var homeScroll: ScrollView
    private lateinit var onlineSection: LinearLayout
    private lateinit var localSection: LinearLayout
    private lateinit var onlineTab: Button
    private lateinit var localTab: Button
    private lateinit var player: android.webkit.WebView
    private lateinit var library: LocalGameLibrary
    private lateinit var installedGames: InstalledGameLibrary
    private lateinit var installedDirectory: File
    private lateinit var sessionDirectory: File
    private lateinit var installedInstaller: InstalledGameInstaller
    private lateinit var providerInstallCoordinator: ProviderInstallCoordinator
    private lateinit var bundleDirectory: File
    private lateinit var soundFonts: SoundFontStore
    private var soundFontPickerGameId: String? = null
    private lateinit var mt32Roms: Mt32RomStore
    private var mt32PickerKind: Mt32RomStore.Kind? = null
    private var stagedLocalUrl: String? = null
    private lateinit var archiveQuery: EditText
    private lateinit var archiveMinYear: SeekBar
    private lateinit var archiveMaxYear: SeekBar
    private lateinit var archiveExactYear: EditText
    private lateinit var archiveCollection: EditText
    private lateinit var archiveResults: LinearLayout
    private var archiveGrid: GridLayout? = null
    private var archiveMore: Button? = null
    private var archivePageError: TextView? = null
    private lateinit var libraryQuery: EditText
    private lateinit var librarySortButton: Button
    private lateinit var libraryFilters: LinearLayout
    private lateinit var localGames: GridLayout
    private val archiveProvider = InternetArchiveProvider()
    private lateinit var exoProvider: ExoDosProvider
    private var exoIndex: ExoDosIndex? = null
    private val exoRequestGate = ProviderRequestGate()
    private val providerCatalogExecutor = Executors.newFixedThreadPool(3) { task ->
        Thread(task, "dos4all-provider-catalog").apply { isDaemon = true }
    }
    private lateinit var providerCatalogCoordinator: ProviderCatalogCoordinator
    private lateinit var providerCatalogCardFactory: ProviderCatalogCardFactory
    private lateinit var exoQuery: EditText
    private lateinit var exoResults: LinearLayout
    private var exoGrid: GridLayout? = null
    private var exoMatches: List<ExoDosEntry> = emptyList()
    private var exoShown = 0
    private var exoDetailPage: View? = null
    private lateinit var activityState: LibraryActivityStateStore
    private var libraryFilter = LibraryFilter.ALL
    private var alphabeticalSort = false
    private var visibleGames: List<LibraryItem> = emptyList()
    private var playerReady = false
    private var defaultGamepadSettingsOpen = false
    private var activeGame: LocalGame? = null
    private var pendingGame: LocalGame? = null
    private var pendingInstalled: InstalledGame? = null
    private var activeInstalled: InstalledGame? = null
    private val providerLaunchQueue = PlayerReadyLaunchQueue<ProviderSession>()
    private var activeProviderSession: ProviderSession? = null
    private var savingGameId: String? = null
    @Volatile private var installGeneration = 0
    private var pendingSaveFailure: String? = null
    private var pendingDownloadError: Pair<String, Exception>? = null
    @Volatile private var activityResumed = false
    @Volatile private var activityDestroyed = false
    private var activeHostedGame = false
    @Volatile private var hostedLoadGeneration = 0
    @Volatile private var sessionAdlibFallbackApproved = false
    @Volatile private var sessionCompatibilityFallbackApproved = false
    private lateinit var classicQuery: EditText
    private lateinit var classicStatus: TextView
    private lateinit var classicGrid: GridLayout
    private val classicCatalog = ClassicDosGamesCatalog(userAgent = "Dos4All/${BuildConfig.VERSION_NAME}")
    private var classicGames: List<ClassicDosGame> = emptyList()
    private var classicMatches: List<ClassicDosGame> = emptyList()
    private var classicShown = 0
    private val catalogSeed = System.nanoTime()
    private var classicOrder = CatalogOrder.RANDOM
    private var exoOrder = CatalogOrder.RANDOM
    private val gameCompatibilityPreferences by lazy(LazyThreadSafetyMode.NONE) {
        getSharedPreferences(GAME_COMPATIBILITY_PREFERENCES, MODE_PRIVATE)
    }
    private val exoCompatibilityBadges = HashMap<String, TextView>()
    private val classicCards = HashMap<String, View>()
    private var classicCardWidth = 0
    private lateinit var classicProgress: ProgressBar
    private val classicSearchHandler = Handler(Looper.getMainLooper())
    private val classicSearchRefresh = Runnable { showClassicGames() }
    private val classicCatalogRequestGate = ProviderRequestGate()
    private val thumbnailExecutor = Executors.newFixedThreadPool(4)
    // Submit in visual order, with limited parallelism so visible eXoDOS artwork loads promptly.
    private val exoArtworkExecutor = Executors.newFixedThreadPool(3)
    private lateinit var thumbnailDiskCache: ThumbnailDiskCache
    private lateinit var providerArtworkFetcher: ProviderArtworkFetcher
    private data class ThumbnailMemoryEntry(val bitmap: Bitmap, val expiresAt: Long)
    private val thumbnailCache = object : LruCache<String, ThumbnailMemoryEntry>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ThumbnailMemoryEntry) = value.bitmap.byteCount
    }
    private var importMessage: TextView? = null
    private var currentArchiveQuery = ""
    private var currentArchiveYear: Int? = null
    private var currentArchiveMaxYear: Int? = null
    private var currentArchiveCollection: String? = InternetArchiveProvider.DEFAULT_COLLECTION
    private var currentArchiveSort = ArchiveSort.RANDOM
    private val archiveSearchRequestGate = ProviderRequestGate()
    private var archiveCurrentPage = 0
    private var archiveTotal = 0
    private var archiveLoading = false
    private var archivePageFailed = false
    private val archiveSeen = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        providerCatalogCoordinator = ProviderCatalogCoordinator(
            workerExecutor = providerCatalogExecutor,
            callbackExecutor = Executor { command -> runOnUiThread(command) }
        )
        providerCatalogCardFactory = ProviderCatalogCardFactory(
            context = this,
            dp = ::dp,
            makeText = { value, size, color, bold -> text(value, size, color, bold) },
            margin = { top, bottom -> margin(top, bottom) },
            makeButton = { label -> button(label) },
            pendingThumbnail = { url -> PendingThumbnail(url) },
            bindGridRightNavigation = { grid, card, focusable, targetChildIndex ->
                bindGridRightNavigation(grid, card, focusable, targetChildIndex)
            }
        )
        library = LocalGameLibrary(this)
        soundFonts = SoundFontStore(File(filesDir, "soundfonts"),
            SoundFontStore.Bank("TimGM6mb · General MIDI (Sound Canvas-style)") { assets.open("soundfonts/TimGM6mb.sf2") })
        mt32Roms = Mt32RomStore(File(filesDir, "mt32-roms"))
        soundFontPickerGameId = savedInstanceState?.getString("soundFontPickerGameId")
        mt32PickerKind = savedInstanceState?.getString("mt32PickerKind")?.let { name ->
            Mt32RomStore.Kind.entries.firstOrNull { it.name == name }
        }
        installedGames = InstalledGameLibrary(this)
        exoProvider = ExoDosProvider(cacheDir)
        providerArtworkFetcher = ProviderArtworkFetcher(
            archiveScreenshot = archiveProvider::fetchScreenshot,
            exoArtwork = exoProvider::fetchArtwork,
            classicThumbnail = classicCatalog::fetchThumbnail
        )
        installedDirectory = File(filesDir, "installed-games").apply {
            if (!exists() && !mkdirs()) error("Could not create installed game storage")
        }

        sessionDirectory = File(cacheDir, "session-bundles").apply {
            if (!exists() && !mkdirs()) error("Could not create session storage")
        }
        installedInstaller = InstalledGameInstaller(installedDirectory, installedGames)
        providerInstallCoordinator = ProviderInstallCoordinator(installedInstaller)
        activityState = LibraryActivityStateStore(this)
        thumbnailDiskCache = ThumbnailDiskCache(File(cacheDir, "classic-thumbnails"))
        bundleDirectory = File(filesDir, "game-bundles").apply {
            if (!exists() && !mkdirs()) error("Could not create private game storage")
        }
        root = FrameLayout(this)
        root.setBackgroundColor(0xFF0B1220.toInt())
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        home = buildHome()
        player = buildPlayer()
        root.addView(home, FrameLayout.LayoutParams(-1, -1))
        player.visibility = View.GONE
        root.addView(player, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        getSystemService(InputManager::class.java).registerInputDeviceListener(this, null)
        applyImmersiveMode(false)
        refreshLibrary()
        loadClassicGames()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("soundFontPickerGameId", soundFontPickerGameId)
        outState.putString("mt32PickerKind", mt32PickerKind?.name)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        activityDestroyed = true
        getSystemService(InputManager::class.java).unregisterInputDeviceListener(this)
        archiveSearchRequestGate.invalidate()
        exoRequestGate.invalidate()
        classicCatalogRequestGate.invalidate()
        providerCatalogCoordinator.close()
        providerCatalogExecutor.shutdownNow()
        thumbnailExecutor.shutdownNow()
        exoArtworkExecutor.shutdownNow()
        hostedLoadGeneration++
        installGeneration++
        providerLaunchQueue.clear()
        if (::player.isInitialized) {
            player.evaluateJavascript("window.Dos4AllPlayer && window.Dos4AllPlayer.stop()", null)
            player.destroy()
        }
        super.onDestroy()
    }

    private fun buildHome(): View {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(0xFF0B1220.toInt())
        }
        homeScroll = scroll
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(24))
        }
        scroll.addView(column)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("Dos4All", 28f, 0xFFF4F6FA.toInt(), bold = true))
            addView(text("Your DOS library", 13f, 0xFF9CA8B7.toInt()))
        }
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(button("Settings").apply {
            contentDescription = "Gamepad and MIDI sound settings"
            setOnClickListener { showSettings(forPlayer = false) }
        }, LinearLayout.LayoutParams(dp(112), dp(48)))
        column.addView(header, margin(bottom = 16))

        onlineSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        localSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        onlineTab = button("Browse Online").apply {
            isSelected = true
            setOnClickListener { selectHomeTab(local = false) }
        }
        localTab = button("Local Installs").apply {
            setOnClickListener { selectHomeTab(local = true) }
        }
        tabs.addView(onlineTab, LinearLayout.LayoutParams(0, dp(52), 1f))
        tabs.addView(localTab, LinearLayout.LayoutParams(0, dp(52), 1f).apply {
            setMargins(dp(6), 0, 0, 0)
        })
        column.addView(tabs, margin(bottom = 12))
        column.addView(button("History").apply {
            contentDescription = "History: last 10 played games"
            setOnClickListener { showHistory() }
        }, margin(bottom = 8))
        column.addView(onlineSection)
        column.addView(localSection)

        val classicSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val archiveSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val exoSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val providerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val classicTab = button("RGB").apply { contentDescription = "RGB Classic Games" }
        val archiveTab = button("Archive").apply { contentDescription = "Internet Archive" }
        val exoTab = button("eXoDOS").apply { contentDescription = "eXoDOS on Internet Archive" }
        val yearFilterButton = button("Year filter · Archive").apply {
            contentDescription = "Minimum and maximum year filter"
        }
        fun updateYearFilterLabel() {
            val provider = if (exoTab.isSelected) "eXoDOS" else "Archive"
            yearFilterButton.text = if (::archiveMinYear.isInitialized && ::archiveMaxYear.isInitialized) {
                val min = if (archiveMinYear.progress == 0) "Any" else (1900 + archiveMinYear.progress).toString()
                val max = if (archiveMaxYear.progress == 200) "Any" else (1900 + archiveMaxYear.progress).toString()
                "Year filter · $provider: $min to $max"
            } else "Year filter · $provider"
        }
        classicTab.isSelected = true
        classicTab.setOnClickListener {
            classicSection.visibility = View.VISIBLE
            archiveSection.visibility = View.GONE
            exoSection.visibility = View.GONE
            classicTab.isSelected = true
            archiveTab.isSelected = false
            exoTab.isSelected = false
            updateYearFilterLabel()
            loadVisibleThumbnails()
        }
        archiveTab.setOnClickListener {
            classicSection.visibility = View.GONE
            archiveSection.visibility = View.VISIBLE
            exoSection.visibility = View.GONE
            classicTab.isSelected = false
            archiveTab.isSelected = true
            exoTab.isSelected = false
            updateYearFilterLabel()
            loadVisibleThumbnails()
        }
        exoTab.setOnClickListener {
            classicSection.visibility = View.GONE
            archiveSection.visibility = View.GONE
            exoSection.visibility = View.VISIBLE
            classicTab.isSelected = false
            archiveTab.isSelected = false
            exoTab.isSelected = true
            updateYearFilterLabel()
            if (exoIndex == null) searchExoDos() else showExoDosResults()
        }
        providerRow.addView(classicTab, LinearLayout.LayoutParams(0, dp(52), 1f))
        providerRow.addView(archiveTab, LinearLayout.LayoutParams(0, dp(52), 1f).apply {
            setMargins(dp(6), 0, 0, 0)
        })
        providerRow.addView(exoTab, LinearLayout.LayoutParams(0, dp(52), 1f).apply {
            setMargins(dp(6), 0, 0, 0)
        })
        onlineSection.addView(providerRow, margin(bottom = 12))
        onlineSection.addView(yearFilterButton, margin(bottom = 8))
        onlineSection.addView(classicSection)
        onlineSection.addView(archiveSection)
        onlineSection.addView(exoSection)

        classicSection.addView(text("PLAY ONLINE · RGB CLASSIC GAMES", 12f, 0xFF75D6C1.toInt(), bold = true))
        classicSection.addView(text(
            "Choose a game to play, or save it for offline use.",
            14f,
            0xFFAAB3C1.toInt()
        ), margin(top = 8, bottom = 8))
        val classicSearchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        classicQuery = EditText(this).apply {
            hint = "Search online games"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setTextColor(0xFFF4F6FA.toInt())
            setHintTextColor(0xFF8F9AAA.toInt())
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(0xFF1C232D.toInt())
            submitSearch {
                classicSearchHandler.removeCallbacks(classicSearchRefresh)
                showClassicGames()
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    classicSearchHandler.removeCallbacks(classicSearchRefresh)
                    classicSearchHandler.postDelayed(classicSearchRefresh, 200)
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        classicSearchRow.addView(classicQuery, LinearLayout.LayoutParams(0, dp(48), 1f))
        classicSearchRow.addView(clearSearchButton(classicQuery) {
            classicSearchHandler.removeCallbacks(classicSearchRefresh)
            showClassicGames()
        }, LinearLayout.LayoutParams(dp(68), dp(48)).apply { setMargins(dp(6), 0, 0, 0) })
        val classicRandom = button("Random")
        classicRandom.setOnClickListener {
            classicGames.randomOrNull()?.let(::confirmClassicLaunch)
        }
        val classicSite = button("Site")
        classicSite.setOnClickListener {
            openClassicDosGames(ClassicDosGamesProvider.onlineCatalogUrl)
        }
        classicSection.addView(classicSearchRow, margin(bottom = 6))
        val classicActionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        classicActionRow.addView(
            classicRandom,
            LinearLayout.LayoutParams(dp(96), dp(48)).apply { setMargins(0, 0, dp(6), 0) }
        )
        classicActionRow.addView(
            classicSite,
            LinearLayout.LayoutParams(dp(72), dp(48))
        )
        classicSection.addView(classicActionRow, margin(bottom = 8))
        classicSection.addView(button("Sort: Random").apply {
            setOnClickListener {
                classicOrder = if (classicOrder == CatalogOrder.RANDOM) CatalogOrder.TITLE else CatalogOrder.RANDOM
                text = if (classicOrder == CatalogOrder.RANDOM) "Sort: Random" else "Sort: Title"
                showClassicGames()
            }
        }, margin(bottom = 8))
        classicStatus = text("Loading online games…", 13f, 0xFF8F9AAA.toInt())
        classicSection.addView(classicStatus, margin(bottom = 4))
        classicProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
        }
        classicSection.addView(classicProgress, margin(bottom = 8))
        classicGrid = GridLayout(this)
        classicSection.addView(classicGrid, margin(bottom = 20))
        scroll.viewTreeObserver.addOnScrollChangedListener {
            loadVisibleThumbnails()
            if (scroll.getChildAt(0).bottom - (scroll.height + scroll.scrollY) < dp(600)) {
                if (classicGrid.isShown) appendClassicGames()
                if (exoGrid?.isShown == true) appendExoDosGames()
                if (archiveGrid?.isShown == true && !archiveLoading && !archivePageFailed &&
                    archiveCurrentPage.toLong() * ARCHIVE_PAGE_SIZE < archiveTotal) {
                    searchArchive(archiveCurrentPage + 1, reuseSearch = true)
                }
            }
        }
        scroll.viewTreeObserver.addOnGlobalLayoutListener { loadVisibleThumbnails() }

        archiveSection.addView(text("INTERNET ARCHIVE", 12f, 0xFF75D6C1.toInt(), bold = true))
        archiveSection.addView(text(
            "Browse public DOS games. Year filtering uses Internet Archive metadata; undated items are excluded when a range is selected.",
            14f,
            0xFFAAB3C1.toInt()
        ), margin(top = 8, bottom = 8))
        archiveCollection = EditText(this).apply {
            hint = "All collections, or a collection ID / URL"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            setText(InternetArchiveProvider.DEFAULT_COLLECTION)
            setTextColor(0xFFF4F6FA.toInt())
            setHintTextColor(0xFF8F9AAA.toInt())
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(0xFF1C232D.toInt())
            submitSearch { searchArchive() }
        }
        archiveSection.addView(archiveCollection, margin(bottom = 8))
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        archiveQuery = EditText(this).apply {
            hint = "Search game titles"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setTextColor(0xFFF4F6FA.toInt())
            setHintTextColor(0xFF8F9AAA.toInt())
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(0xFF1C232D.toInt())
            submitSearch { searchArchive() }
        }
        searchRow.addView(archiveQuery, LinearLayout.LayoutParams(0, dp(52), 1f))
        searchRow.addView(clearSearchButton(archiveQuery) { searchArchive() },
            LinearLayout.LayoutParams(dp(68), dp(52)).apply { setMargins(dp(6), 0, 0, 0) })
        val searchButton = button("Search")
        searchButton.setOnClickListener {
            dismissSearchKeyboard(archiveQuery)
            searchArchive()
        }
        searchRow.addView(searchButton, LinearLayout.LayoutParams(dp(88), dp(52)).apply {
            setMargins(dp(6), 0, 0, 0)
        })
        archiveSection.addView(searchRow, margin(bottom = 8))
        val yearControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val minimumLabel = text("Minimum year: Any", 14f, 0xFFF4F6FA.toInt())
        val maximumLabel = text("Maximum year: Any", 14f, 0xFFF4F6FA.toInt())
        archiveMinYear = SeekBar(this).apply { max = 200; contentDescription = "Minimum year" }
        archiveMaxYear = SeekBar(this).apply { max = 200; progress = 200; contentDescription = "Maximum year" }
        fun updateYears(changedMin: Boolean) {
            if (archiveMinYear.progress > archiveMaxYear.progress) {
                if (changedMin) archiveMaxYear.progress = archiveMinYear.progress
                else archiveMinYear.progress = archiveMaxYear.progress
            }
            val min = if (archiveMinYear.progress == 0) "Any" else (1900 + archiveMinYear.progress).toString()
            val max = if (archiveMaxYear.progress == 200) "Any" else (1900 + archiveMaxYear.progress).toString()
            minimumLabel.text = "Minimum year: $min"
            maximumLabel.text = "Maximum year: $max"
            updateYearFilterLabel()
        }
        archiveMinYear.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) = updateYears(true)
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        archiveMaxYear.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) = updateYears(false)
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        yearControls.addView(minimumLabel)
        yearControls.addView(archiveMinYear, LinearLayout.LayoutParams(-1, dp(48)))
        yearControls.addView(maximumLabel)
        yearControls.addView(archiveMaxYear, LinearLayout.LayoutParams(-1, dp(48)))
        val yearHelp = text("", 12f, 0xFFAAB3C1.toInt())
        yearControls.addView(yearHelp)
        yearFilterButton.setOnClickListener {
            val useExoDos = exoTab.isSelected
            val provider = if (useExoDos) "eXoDOS" else "Archive"
            yearHelp.text = if (useExoDos) {
                "Uses release years declared in eXoDOS archive names. Unknown or ambiguous years are excluded when a range is selected."
            } else {
                "Filters Internet Archive year metadata. Undated games are excluded when a range is selected. RGB does not supply release years."
            }
            fun applyYears() {
                archiveExactYear.text.clear()
                scroll.smoothScrollTo(0, 0)
                if (useExoDos) searchExoDos() else {
                    archiveTab.performClick()
                    searchArchive(browse = true)
                }
            }
            (yearControls.parent as? ViewGroup)?.removeView(yearControls)
            AlertDialog.Builder(this)
                .setTitle("$provider: minimum and maximum year")
                .setView(ScrollView(this).apply { addView(yearControls) })
                .setNeutralButton("Any year") { _, _ ->
                    archiveMinYear.progress = 0
                    archiveMaxYear.progress = 200
                    updateYears(true)
                    applyYears()
                }
                .setNegativeButton("Close", null)
                .setPositiveButton("Apply to $provider") { _, _ -> applyYears() }
                .show()
        }
        archiveExactYear = EditText(this).apply {
            hint = "Exact year (overrides sliders)"
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(InputFilter.LengthFilter(4))
            setSingleLine(true)
            setTextColor(0xFFF4F6FA.toInt())
            setHintTextColor(0xFF8F9AAA.toInt())
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(0xFF1C232D.toInt())
            submitSearch { searchArchive() }
        }
        archiveSection.addView(archiveExactYear, margin(bottom = 8))
        val browseHosted = button("Browse")
        browseHosted.setOnClickListener { searchArchive(browse = true) }
        archiveSection.addView(browseHosted, margin(bottom = 8))
        val sortRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        ArchiveSort.entries.forEachIndexed { index, sort ->
            val sortButton = button(sort.label)
            sortButton.isSelected = sort == currentArchiveSort
            sortButton.setOnClickListener {
                currentArchiveSort = sort
                for (buttonIndex in ArchiveSort.entries.indices) {
                    sortRow.getChildAt(buttonIndex).isSelected =
                        ArchiveSort.entries[buttonIndex] == sort
                }
                searchArchive(reuseSearch = archiveGrid != null)
            }
            sortRow.addView(sortButton, LinearLayout.LayoutParams(dp(112), dp(48)).apply {
                if (index > 0) setMargins(dp(6), 0, 0, 0)
            })
        }
        archiveSection.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(sortRow)
        }, margin(bottom = 8))
        archiveResults = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        archiveSection.addView(archiveResults, margin(bottom = 20))

        exoSection.addView(text("eXoDOS · INTERNET ARCHIVE", 12f, 0xFF75D6C1.toInt(), bold = true))
        exoSection.addView(text(
            "Search individual games in eXoDOS Full. Compatibility is checked when selected.",
            14f, 0xFFAAB3C1.toInt()
        ), margin(top = 8, bottom = 8))
        val exoSearchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        exoQuery = EditText(this).apply {
            hint = "Search eXoDOS titles"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setTextColor(0xFFF4F6FA.toInt())
            setHintTextColor(0xFF8F9AAA.toInt())
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(0xFF1C232D.toInt())
            submitSearch { searchExoDos() }
        }
        exoSearchRow.addView(exoQuery, LinearLayout.LayoutParams(0, dp(48), 1f))
        exoSearchRow.addView(clearSearchButton(exoQuery) { searchExoDos() },
            LinearLayout.LayoutParams(dp(68), dp(48)).apply { setMargins(dp(6), 0, 0, 0) })
        exoSearchRow.addView(button("Search").apply {
            setOnClickListener { dismissSearchKeyboard(exoQuery); searchExoDos() }
        }, LinearLayout.LayoutParams(dp(88), dp(48)).apply { setMargins(dp(6), 0, 0, 0) })
        exoSection.addView(exoSearchRow, margin(bottom = 8))
        exoSection.addView(button("Sort: Random").apply {
            setOnClickListener {
                exoOrder = if (exoOrder == CatalogOrder.RANDOM) CatalogOrder.TITLE else CatalogOrder.RANDOM
                text = if (exoOrder == CatalogOrder.RANDOM) "Sort: Random" else "Sort: Title"
                showExoDosResults()
            }
        }, margin(bottom = 8))
        exoSection.addView(button("Refresh index").apply {
            setOnClickListener { dismissSearchKeyboard(exoQuery); searchExoDos(forceRefresh = true) }
        }, margin(bottom = 8))
        exoResults = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        exoSection.addView(exoResults, margin(bottom = 20))

        val importButton = button("Import .jsdos / ZIP bundle", primary = true)
        importButton.setOnClickListener { openBundlePicker() }
        localSection.addView(importButton, margin(bottom = 12))
        localSection.addView(text("LOCAL INSTALLS", 12f, 0xFF75D6C1.toInt(), bold = true))
        importMessage = text(
            "Ready offline. Removing a game keeps its saves.",
            14f,
            0xFF8F9AAA.toInt()
        )
        localSection.addView(importMessage, margin(top = 4, bottom = 12))
        val librarySearchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        libraryQuery = EditText(this).apply {
            hint = "Search your library"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setTextColor(0xFFF4F6FA.toInt())
            setHintTextColor(0xFF8F9AAA.toInt())
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(0xFF1C232D.toInt())
            submitSearch { refreshLibrary() }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    refreshLibrary()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        librarySearchRow.addView(libraryQuery, LinearLayout.LayoutParams(0, dp(48), 1f))
        librarySearchRow.addView(clearSearchButton(libraryQuery),
            LinearLayout.LayoutParams(dp(68), dp(48)).apply { setMargins(dp(6), 0, 0, 0) })
        librarySortButton = button("Sort: Added")
        librarySortButton.setOnClickListener {
            alphabeticalSort = !alphabeticalSort
            librarySortButton.text = if (alphabeticalSort) "Sort: A-Z" else "Sort: Added"
            refreshLibrary()
        }
        val libraryActionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        libraryActionRow.addView(
            librarySortButton,
            LinearLayout.LayoutParams(dp(124), dp(48)).apply { setMargins(0, 0, dp(6), 0) }
        )
        val randomButton = button("Random")
        randomButton.setOnClickListener {
            if (visibleGames.isEmpty()) {
                AlertDialog.Builder(this)
                    .setMessage("No games match the current library filters.")
                    .setPositiveButton("OK", null)
                    .show()
            } else {
                when (val game = visibleGames.random()) {
                    is LibraryItem.Imported -> playGame(game.game)
                    is LibraryItem.Installed -> playInstalled(game.game)
                }
            }
        }
        libraryActionRow.addView(
            randomButton,
            LinearLayout.LayoutParams(dp(96), dp(48))
        )
        localSection.addView(librarySearchRow, margin(bottom = 6))
        localSection.addView(libraryActionRow, margin(bottom = 8))
        libraryFilters = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        LibraryFilter.entries.forEach { filter ->
            val filterButton = button(filter.label)
            filterButton.setOnClickListener {
                libraryFilter = filter
                refreshLibrary()
            }
            libraryFilters.addView(
                filterButton,
                LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    if (filter != LibraryFilter.ALL) setMargins(dp(6), 0, 0, 0)
                }
            )
        }
        localSection.addView(libraryFilters, margin(bottom = 8))
        localGames = GridLayout(this).apply {
            columnCount = libraryColumnCount()
        }
        localSection.addView(localGames)
        val container = FrameLayout(this)
        container.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        val topButton = button("↑ Top").apply {
            contentDescription = "Scroll to the top of the game catalogue"
            visibility = View.GONE
            setOnClickListener { scroll.smoothScrollTo(0, 0) }
        }
        container.addView(topButton, FrameLayout.LayoutParams(dp(88), dp(48), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(dp(12), dp(12), dp(18), dp(18))
        })
        scroll.setOnScrollChangeListener { _, _, y, _, _ ->
            topButton.visibility = if (y > dp(300)) View.VISIBLE else View.GONE
        }
        return container
    }

    private fun showHistory() {
        try {
            val titles = library.all().associate { it.id to it.title } +
                installedGames.all().associate { it.id to it.title }
            val games = activityState.history()
            AlertDialog.Builder(this)
                .setTitle("History · last 10 games")
                .apply {
                    if (games.isEmpty()) setMessage("Recently played games will appear here.")
                    else setItems(games.mapIndexed { index, game ->
                        "${index + 1}. ${titles[game.id] ?: game.title}"
                    }.toTypedArray(), null)
                }
                .setPositiveButton("Close", null)
                .show()
        } catch (error: Exception) {
            showError("Could not load play history", error)
        }
    }

    private fun selectHomeTab(local: Boolean) {
        onlineSection.visibility = if (local) View.GONE else View.VISIBLE
        localSection.visibility = if (local) View.VISIBLE else View.GONE
        onlineTab.isSelected = !local
        localTab.isSelected = local
        homeScroll.post {
            homeScroll.smoothScrollTo(0, 0)
            loadVisibleThumbnails()
        }
    }

    private fun dismissSearchKeyboard(field: TextView) {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(field.windowToken, 0)
    }

    private fun clearSearchButton(field: EditText, onClear: () -> Unit = {}): Button {
        val clear = button("Clear")
        fun updateEnabledState() {
            clear.isEnabled = field.text.isNotEmpty()
        }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateEnabledState()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        clear.setOnClickListener {
            if (field.text.isNotEmpty()) {
                field.text.clear()
                onClear()
            }
        }
        updateEnabledState()
        return clear
    }

    private fun EditText.submitSearch(search: () -> Unit) {
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        setOnEditorActionListener { field, actionId, event ->
            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER ||
                event?.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
            if (enter) {
                if (event.action == KeyEvent.ACTION_UP && event.repeatCount == 0 && !event.isCanceled) {
                    dismissSearchKeyboard(field)
                    search()
                }
                true
            } else if (event == null &&
                (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE)
            ) {
                dismissSearchKeyboard(field)
                search()
                true
            } else false
        }
    }

    private fun buildPlayer(): android.webkit.WebView =
        PlayerWebViewFactory(
            context = this,
            bundleDirectory = bundleDirectory,
            installedDirectory = installedDirectory,
            sessionDirectory = sessionDirectory,
            bridge = PlayerBridge(),
            onPlayerReady = ::handlePlayerPageReady
        ).create()

    private fun handlePlayerPageReady() {
        playerReady = true
        if (defaultGamepadSettingsOpen) openDefaultGamepadSettings()
        pendingGame?.let(::launchPendingGame)
        pendingInstalled?.let(::launchPendingInstalled)
        providerLaunchQueue.dispatchPending(::dispatchProviderSession)
    }

    private fun openDefaultGamepadSettings() {
        player.evaluateJavascript("window.Dos4AllPlayer?.openDefaultGamepadSettings()", null)
    }

    private fun showSettings(forPlayer: Boolean) {
        val gameId = if (forPlayer) activeLibraryGameId() else null
        val gameTitle = activeGame?.title ?: activeInstalled?.title ?: activeProviderSession?.title ?: "this game"
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options += (if (forPlayer) "Gamepad mappings" else "Default gamepad mappings") to {
            if (forPlayer) {
                player.evaluateJavascript("window.Dos4AllPlayer?.toggleGamepadSettings()", null)
            } else {
                defaultGamepadSettingsOpen = true
                home.visibility = View.GONE
                player.visibility = View.VISIBLE
                if (playerReady) openDefaultGamepadSettings()
            }
        }
        options += "Audio / MIDI settings" to { showAudioSettings(gameId, gameTitle) }
        options += "MT-32 ROM settings" to { mt32Settings() }
        options += "Export eXoDOS failure log (${ExoDosFailureLog.count(filesDir)})" to { exportExoDosFailureLog() }
        AlertDialog.Builder(this)
            .setTitle(if (forPlayer) "Game settings" else "Settings")
            .setItems(options.map { it.first }.toTypedArray()) { _, which -> options[which].second() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAudioSettings(gameId: String?, gameTitle: String) {
        val options = mutableListOf<Pair<String, () -> Unit>>()
        if (gameId != null) {
            options += "MIDI SoundFont for this game" to { soundFontSettings(gameId, gameTitle) }
        }
        options += "Default MIDI bank · Sound Canvas-style GM" to {
            soundFontSettings(SoundFontStore.DEFAULT_ID, "MIDI games")
        }
        options += "MT-32 ROMs" to { mt32Settings() }
        AlertDialog.Builder(this)
            .setTitle("Audio / MIDI settings")
            .setItems(options.map { it.first }.toTypedArray()) { _, which -> options[which].second() }
            .setNegativeButton("Back", null)
            .show()
    }

    private fun refreshLibrary() {
        for (index in LibraryFilter.entries.indices) {
            libraryFilters.getChildAt(index).isSelected = LibraryFilter.entries[index] == libraryFilter
        }
        localGames.removeAllViews()
        visibleGames = emptyList()
        val games = try {
            library.all()
        } catch (e: Exception) {
            showError("Could not read the library", e)
            return
        }
        val installed = try {
            installedGames.all()
        } catch (e: Exception) {
            showError("Could not read installed games", e)
            return
        }
        val state = try {
            activityState.snapshot()
        } catch (e: Exception) {
            showError("Could not read library activity", e)
            return
        }
        val orderedGames = selectLibraryItems(
            games, installed, state, libraryFilter, libraryQuery.text.toString(), alphabeticalSort
        )
        visibleGames = orderedGames
        localGames.columnCount = libraryColumnCount()
        if (games.isEmpty() && installed.isEmpty()) {
            localGames.addView(text(
                "No local games yet. Import a bundle or save a supported online game.",
                16f,
                0xFFD4DAE3.toInt()
            ), margin(top = 8))
            return
        }
        if (orderedGames.isEmpty()) {
            val emptyMessage = if (libraryQuery.text.isNotBlank()) {
                "No games match this search."
            } else {
                when (libraryFilter) {
                    LibraryFilter.ALL -> "No games yet."
                    LibraryFilter.FAVORITES -> "No favorites yet. Mark a game to keep it here."
                    LibraryFilter.RECENT -> "Recently played games will appear here."
                }
            }
            localGames.addView(text(emptyMessage, 15f, 0xFFD4DAE3.toInt()), margin(top = 8))
            return
        }
        val columns = libraryColumnCount()
        orderedGames.forEachIndexed { index, game ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                setBackgroundColor(0xFF1C232D.toInt())
            }
            val artwork = FrameLayout(this).apply { setBackgroundColor(0xFF27343E.toInt()) }
            val fallback = text("Artwork unavailable", 12f, 0xFF9CA8B7.toInt()).apply {
                gravity = Gravity.CENTER
                contentDescription = "Artwork unavailable"
            }
            artwork.addView(fallback, FrameLayout.LayoutParams(-1, -1))
            if (game is LibraryItem.Installed) {
                val image = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    contentDescription = "Artwork for ${game.title}"
                    tag = PendingInstalledArtwork(game.game)
                }
                artwork.addView(image, FrameLayout.LayoutParams(-1, -1))
            }
            card.addView(artwork, LinearLayout.LayoutParams(-1, dp(120)).apply {
                bottomMargin = dp(10)
            })
            val title = if (game.id in state.favoriteIds) "Favorite: ${game.title}" else game.title
            card.addView(text(title, 18f, 0xFFF4F6FA.toInt(), bold = true))
            val complete = game !is LibraryItem.Installed || installedInstaller.isComplete(game.game)
            val source = when (game) {
                is LibraryItem.Imported -> "Local bundle · ${game.game.fileName.take(12)}…"
                is LibraryItem.Installed -> if (complete) "Installed · ${game.game.sourceLabel}"
                    else "Incomplete install · ${game.game.sourceLabel}"
            }
            card.addView(text(source, 12f, if (complete) 0xFF9CA8B7.toInt() else 0xFFE7B341.toInt()),
                margin(top = 4, bottom = 10))
            fun confirmRemove() {
                AlertDialog.Builder(this)
                    .setTitle("Remove ${game.title}?")
                    .setMessage("The local copy will be removed. Saved game files will be kept.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Remove") { _, _ ->
                        when (game) {
                            is LibraryItem.Imported -> removeGame(game.game)
                            is LibraryItem.Installed -> removeInstalled(game.game)
                        }
                    }
                    .show()
            }
            val play = button(if (complete) "Play" else "Incomplete", primary = true)
            play.isEnabled = complete
            play.setOnClickListener {
                when (game) {
                    is LibraryItem.Imported -> playGame(game.game)
                    is LibraryItem.Installed -> playInstalled(game.game)
                }
            }
            card.addView(play)
            val manage = button("Manage").apply { contentDescription = "Manage ${game.title}" }
            manage.setOnClickListener {
                val favoriteLabel = if (game.id in state.favoriteIds) "Remove from favorites" else "Add to favorites"
                AlertDialog.Builder(this)
                    .setTitle(game.title)
                    .setItems(arrayOf(favoriteLabel, "SoundFont settings", "Remove from device")) { _, action ->
                        if (action == 2) confirmRemove() else if (action == 1) {
                            soundFontSettings(game.id, game.title)
                        } else {
                            try {
                                activityState.toggleFavorite(game.id)
                                refreshLibrary()
                            } catch (error: Exception) {
                                showError("Could not update favorite", error)
                            }
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            card.addView(manage, margin(top = 4))
            listOf(play, manage).forEach { control ->
                bindGridRightNavigation(localGames, card, control, card.indexOfChild(control))
            }
            val params = GridLayout.LayoutParams(
                GridLayout.spec(index / columns),
                GridLayout.spec(index % columns)
            ).apply {
                val contentWidthDp = (resources.configuration.screenWidthDp - 48).coerceAtLeast(1)
                width = dp(contentWidthDp / columns - 8)
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            localGames.addView(card, params)
        }
        localGames.post { loadVisibleThumbnails() }
    }

    private fun libraryColumnCount(): Int =
        ((resources.configuration.screenWidthDp - 56).coerceAtLeast(1) / 220)
            .coerceIn(1, 4)

    private fun searchExoDos(forceRefresh: Boolean = false) {
        val index = exoIndex
        if (index != null && !forceRefresh) {
            showExoDosResults()
            return
        }
        exoResults.removeAllViews()
        exoResults.addView(text("Loading the eXoDOS file index…", 14f, 0xFFAAB3C1.toInt()))
        providerCatalogCoordinator.submit(
            gate = exoRequestGate,
            load = { exoProvider.index(forceRefresh = forceRefresh) },
            onSuccess = { loaded ->
                if (isFinishing || isDestroyed) return@submit
                exoIndex = loaded
                showExoDosResults()
            },
            onFailure = { error ->
                if (isFinishing || isDestroyed) return@submit
                exoResults.removeAllViews()
                exoResults.addView(text(
                    "Could not load eXoDOS: ${error.message ?: error.javaClass.simpleName}",
                    14f, 0xFFFFB4A9.toInt()
                ))
            }
        )
    }

    private fun showExoDosResults() {
        val index = exoIndex ?: return
        val query = exoQuery.text.toString().trim()
        val minimumYear = archiveMinYear.progress.takeIf { it > 0 }?.plus(1900)
        val maximumYear = archiveMaxYear.progress.takeIf { it < 200 }?.plus(1900)
        exoMatches = orderCatalog(
            index.entries.filter {
                it.title.contains(query, ignoreCase = true) && it.matchesYearRange(minimumYear, maximumYear)
            },
            exoOrder, catalogSeed, { it.title }, { it.id }
        )
        exoShown = 0
        exoResults.removeAllViews()
        exoResults.addView(text(
            "${exoMatches.size} games · eXoDOS Full" +
                if (minimumYear != null || maximumYear != null) {
                    " · years ${minimumYear ?: "Any"}–${maximumYear ?: "Any"} · unknown years excluded"
                } else "",
            12f, 0xFF8F9AAA.toInt()
        ), margin(bottom = 8))
        if (exoMatches.isEmpty()) {
            exoGrid = null
            exoResults.addView(text("No matching eXoDOS games.", 14f, 0xFFD4DAE3.toInt()))
            return
        }
        exoGrid = GridLayout(this).apply { columnCount = launcherColumnCount() }
        exoResults.addView(exoGrid)
        appendExoDosGames()
    }

    private fun appendExoDosGames() {
        val index = exoIndex ?: return
        val grid = exoGrid ?: return
        if (exoShown >= exoMatches.size) return
        val columns = grid.columnCount
        val cardWidth = dp((resources.configuration.screenWidthDp - 48).coerceAtLeast(1) / columns - 8)
        val end = minOf(exoShown + 100, exoMatches.size)
        for (position in exoShown until end) {
            val entry = exoMatches[position]
            val row = providerCatalogCardFactory.exoDosCard(
                ProviderCatalogCardPresenter.exoDos(entry, ::formatBytes),
                grid,
                gameCompatibility(entry),
                onCompatibilityClick = { onSelected ->
                    showGameCompatibilityPicker(entry.id, entry.title, onSelected)
                }
            ) { showExoDosDetail(entry, index) }
            row.findViewWithTag<TextView>("game-compatibility-badge")?.let {
                exoCompatibilityBadges[entry.id] = it
            }
            grid.addView(row, GridLayout.LayoutParams(
                GridLayout.spec(position / columns), GridLayout.spec(position % columns)
            ).apply {
                width = cardWidth
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }
        exoShown = end
        grid.post { loadVisibleThumbnails() }
    }

    private fun gameCompatibility(entry: ExoDosEntry): GameCompatibility =
        GameCompatibility.fromStorage(
            gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(entry.id), null)
        )

    private fun showExoDosDetail(entry: ExoDosEntry, index: ExoDosIndex) {
        exoDetailPage?.let { root.removeView(it) }
        val scroll = ScrollView(this).apply { setBackgroundColor(0xFF0B1220.toInt()); isFillViewport = true }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(24))
            setBackgroundColor(0xFF0B1220.toInt())
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(button("‹ Catalogue").apply { setOnClickListener { closeExoDosDetail() } },
            LinearLayout.LayoutParams(dp(124), dp(46)))
        top.addView(text("eXoDOS // GAME FILE", 12f, 0xFFFFC857.toInt(), true).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(top, margin(bottom = 14))
        val hero = FrameLayout(this).apply {
            setBackgroundColor(0xFF172438.toInt())
            foreground = GradientDrawable().apply { setColor(android.graphics.Color.TRANSPARENT); setStroke(dp(1), 0xFFB9822D.toInt()) }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Cover artwork for ${entry.title}"
            tag = PendingThumbnail("exodos-art:${entry.id}")
        }
        val coverFallback = text("[ ARTWORK LOADING ]", 13f, 0xFF9FB0C4.toInt(), true).apply {
            gravity = Gravity.CENTER
        }
        hero.addView(coverFallback, FrameLayout.LayoutParams(-1, -1))
        hero.addView(cover, FrameLayout.LayoutParams(-1, -1))
        page.addView(hero, LinearLayout.LayoutParams(-1, dp(224)).apply { bottomMargin = dp(16) })
        page.addView(text("${entry.year?.toString() ?: "YEAR UNKNOWN"}  ·  MS-DOS  ·  eXoDOS", 12f,
            0xFFFFC857.toInt(), true), margin(bottom = 6))
        page.addView(text(entry.title.removeSuffix(entry.year?.let { " ($it)" } ?: ""), 26f,
            0xFFF4F6FA.toInt(), true), margin(bottom = 8))
        entry.unavailable?.let { reason ->
            page.addView(text("NOT AVAILABLE  //  $reason", 13f, 0xFFFFB4A9.toInt(), true), margin(bottom = 10))
        }
        page.addView(text("${entry.fileName.substringAfterLast('/')}  ·  ${if (entry.size > 0) formatBytes(entry.size) else "Size unknown"}",
            12f, 0xFF9FB0C4.toInt()), margin(bottom = 12))
        val status = gameCompatibility(entry)
        val statusLine = text("TEST STATUS  //  ${status.label.uppercase()}", 12f, status.foregroundColor, true)
        page.addView(statusLine, margin(bottom = 14))
        val descriptionTitle = text("ABOUT THIS GAME", 13f, 0xFFFFC857.toInt(), true)
        page.addView(descriptionTitle, margin(bottom = 6))
        val description = text("Loading the eXoDOS game description…", 14f, 0xFFD5DFEC.toInt()).apply {
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        page.addView(description, margin(bottom = 12))
        val metadata = text("DEVELOPER / PUBLISHER / GENRE", 12f, 0xFF8DA6C2.toInt(), true)
        page.addView(metadata, margin(bottom = 8))
        val videoPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                setColor(0xFF152338.toInt()); cornerRadius = dp(4).toFloat(); setStroke(dp(1), 0xFF354D68.toInt())
            }
        }
        videoPanel.addView(text("GAMEPLAY / TRAILER", 12f, 0xFFFFC857.toInt(), true))
        videoPanel.addView(text("No trailer is listed for this title.", 13f, 0xFF9FB0C4.toInt()), margin(top = 6))
        page.addView(videoPanel, margin(top = 8, bottom = 16))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val play = button(if (entry.unavailable == null) "▶  PLAY NOW" else "UNAVAILABLE", primary = true).apply {
            isEnabled = entry.unavailable == null
            setOnClickListener { closeExoDosDetail(); playExoDos(entry, index) }
        }
        actions.addView(play, margin(bottom = 8))
        actions.addView(button("SAVE TO DEVICE").apply {
            isEnabled = entry.unavailable == null
            setOnClickListener {
                closeExoDosDetail()
                installProviderGame(entry.id, entry.title, "eXoDOS · Internet Archive") { progress, cancelled, approve ->
                    val prepared = exoProvider.prepareToFile(index, entry, true, approve, progress, cancelled,
                        mt32Roms.pair() != null, { approveBuiltInAudio(entry.title, cancelled) },
                        { approveMcbCompatibility(entry.title, cancelled) })
                    ProviderInstallPackage(prepared.file, prepared.configuration)
                }
            }
        }, margin(bottom = 8))
        actions.addView(button("TEST RESULT  //  ${status.label.uppercase()}").apply {
            setOnClickListener { showGameCompatibilityPicker(entry.id, entry.title) { selected ->
                statusLine.text = "TEST STATUS  //  ${selected.label.uppercase()}"
                statusLine.setTextColor(selected.foregroundColor)
                text = "TEST RESULT  //  ${selected.label.uppercase()}"
            } }
        }, margin(bottom = 8))
        actions.addView(button("VIEW SOURCE ON INTERNET ARCHIVE").apply {
            setOnClickListener { openProviderPage(ExoDosProvider.SOURCE_URL, "Internet Archive") }
        })
        page.addView(actions)
        scroll.addView(page)
        exoDetailPage = scroll
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        scroll.post { loadThumbnail("exodos-art:${entry.id}", cover, coverFallback) }
        try {
            exoArtworkExecutor.execute {
                val details = try { exoProvider.fetchDetails(entry) } catch (error: Exception) {
                    Log.w("Dos4All", "Could not load eXoDOS description for ${entry.title}", error); null
                }
                runOnUiThread {
                    if (exoDetailPage !== scroll || isFinishing || isDestroyed) return@runOnUiThread
                    if (details == null) {
                        description.text = "The eXoDOS metadata does not contain a description for this title."
                        metadata.text = "DEVELOPER / PUBLISHER / GENRE  //  NOT LISTED"
                    } else {
                        description.text = details.notes ?: "No description supplied in the eXoDOS metadata."
                        metadata.text = buildList {
                            details.developer?.let { add("Developer: $it") }
                            details.publisher?.let { add("Publisher: $it") }
                            details.genre?.let { add("Genre: $it") }
                            details.playMode?.let { add("Play: $it") }
                        }.joinToString("   ·   ").ifBlank { "Additional metadata not listed." }
                        ExoDosArtwork.videoUrl(details.videoUrl)?.let { url ->
                            videoPanel.removeAllViews()
                            videoPanel.addView(text("GAMEPLAY / TRAILER", 12f, 0xFFFFC857.toInt(), true))
                            videoPanel.addView(text("A video is listed in the eXoDOS metadata.", 13f, 0xFF9FB0C4.toInt()), margin(top = 6, bottom = 8))
                            videoPanel.addView(button("▶  WATCH CLIP").apply {
                                setOnClickListener {
                                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                    catch (error: ActivityNotFoundException) { showError("Could not open game video", error) }
                                }
                            })
                        }
                    }
                }
            }
        } catch (error: java.util.concurrent.RejectedExecutionException) {
            description.text = "Game description could not be loaded right now."
        }
    }

    private fun closeExoDosDetail() {
        exoDetailPage?.let { root.removeView(it) }
        exoDetailPage = null
    }
    private fun showGameCompatibilityPicker(
        gameId: String,
        title: String,
        onSelected: (GameCompatibility) -> Unit
    ) {
        val choices = GameCompatibility.entries.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Test result · $title")
            .setMessage("Choose the result after testing this game on this device.")
            .setItems(choices.map { it.label }.toTypedArray()) { _, which ->
                val selected = choices[which]
                if (!saveGameCompatibility(gameId, selected)) return@setItems
                onSelected(selected)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveGameCompatibility(gameId: String, status: GameCompatibility): Boolean {
        val key = gameCompatibilityPreferenceKey(gameId)
        val editor = gameCompatibilityPreferences.edit()
        if (status == GameCompatibility.UNKNOWN) editor.remove(key)
        else editor.putString(key, status.storageValue)
        if (!editor.commit()) {
            showError("Could not save game compatibility result", IOException("Preferences could not be written."))
            return false
        }
        exoCompatibilityBadges[gameId]?.let {
            providerCatalogCardFactory.updateCompatibilityBadge(it, status)
        }
        if (::player.isInitialized) {
            player.evaluateJavascript(
                "window.Dos4AllPlayer?.updateGameCompatibility(${JSONObject.quote(status.storageValue ?: "unknown")})",
                null
            )
        }
        return true
    }

    private fun recordExoDosFailure(
        gameId: String,
        title: String,
        stage: String,
        error: Throwable,
        allowAutomaticCompatibilityFlag: Boolean
    ) {
        val unsupported = ExoDosFailureLog.isUnsupportedConfiguration(error)
        val autoMarked = allowAutomaticCompatibilityFlag && unsupported
        val classification = when {
            autoMarked -> "unsupported-configuration"
            unsupported -> "unsupported-configuration-not-auto-marked"
            else -> "launch-or-download-failure"
        }
        try {
            ExoDosFailureLog.record(
                filesDir, gameId, title, stage, error, autoMarked, classification
            )
        } catch (logError: Exception) {
            android.util.Log.e("Dos4AllDiagnostics", "Could not record eXoDOS failure for $gameId", logError)
        }
        if (autoMarked) saveGameCompatibility(gameId, GameCompatibility.NOT_WORKING)
    }

    private fun exportExoDosFailureLog() {
        val file = File(filesDir, ExoDosFailureLog.FILE_NAME)
        val records = ExoDosFailureLog.count(filesDir)
        if (records == 0 || !file.isFile) {
            AlertDialog.Builder(this)
                .setMessage("No eXoDOS launch failures have been recorded yet.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        try {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/x-ndjson"
                putExtra(Intent.EXTRA_TITLE, "dos4all-exodos-failures.jsonl")
            }, REQUEST_EXODOS_FAILURE_LOG)
        } catch (error: ActivityNotFoundException) {
            showError("Could not export eXoDOS failure log", error)
        }
    }

    private fun confirmExoDos(entry: ExoDosEntry, index: ExoDosIndex) {
        val reason = entry.unavailable
        if (reason != null) {
            recordExoDosFailure(
                entry.id, entry.title, "catalogue-availability", IOException(reason),
                allowAutomaticCompatibilityFlag = false
            )
            AlertDialog.Builder(this).setTitle(entry.title).setMessage(reason)
                .setPositiveButton("OK", null)
                .setNeutralButton("Source") { _, _ -> openProviderPage(ExoDosProvider.SOURCE_URL, "Internet Archive") }
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(entry.title)
            .setMessage(
                "Source: eXoDOS Full on Internet Archive\nArchive: ${entry.fileName.substringAfterLast('/')}\n\n" +
                    "Only this game archive and the shared configuration archive are downloaded. " +
                    "Some games use unsupported settings or emulators and cannot be started. " +
                    "Artwork may be unavailable. DOS saves remain separate."
            )
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Save to device") { _, _ ->
                installProviderGame(entry.id, entry.title, "eXoDOS · Internet Archive") { progress, cancelled, approve ->
                    val prepared = exoProvider.prepareToFile(
                        index, entry, true, approve, progress, cancelled,
                        mt32Roms.pair() != null,
                        { approveBuiltInAudio(entry.title, cancelled) },
                        { approveMcbCompatibility(entry.title, cancelled) }
                    )
                    ProviderInstallPackage(prepared.file, prepared.configuration)
                }
            }
            .setPositiveButton("Play") { _, _ -> playExoDos(entry, index) }
            .showGameLaunchDialog()
    }

    private fun playExoDos(entry: ExoDosEntry, index: ExoDosIndex) {
        if (soundFontImportBusy()) return
        providerLaunchQueue.clear()
        val generation = ++hostedLoadGeneration
        val title = "${entry.title} - eXoDOS"
        activeHostedGame = true
        home.visibility = View.GONE
        player.visibility = View.VISIBLE
        applyImmersiveMode(true)
        showPlayerLoading(title, "Checking eXoDOS configuration…")
        Thread({
            try {
                var lastUpdate = 0L
                val mt32 = mt32Roms.pair()
                val cancelled = { generation != hostedLoadGeneration || activityDestroyed }
                val prepared = exoProvider.prepareToFile(
                    index, entry, true,
                    { warning -> approveLargeDownload(entry.title, warning, cancelled) },
                    { loaded, total ->
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastUpdate >= 150 || loaded == total) {
                            lastUpdate = now
                            runOnUiThread {
                                if (generation == hostedLoadGeneration) {
                                    showPlayerLoading(title, "Downloading selected game…", loaded, total)
                                }
                            }
                        }
                    }, cancelled, mt32 != null, { approveBuiltInAudio(entry.title, cancelled) },
                    { approveMcbCompatibility(entry.title, cancelled) }
                )
                val bank = soundFonts.forConfiguration(entry.id, prepared.configuration)
                val sessionBank = bank.takeUnless {
                    prepared.configuration.startsWith(SoundFontConfiguration.ADLIB_FALLBACK_NOTICE)
                }
                val staged = SessionBundleStaging(sessionDirectory).stage(
                    prepared.file, prepared.configuration, "session-$generation.jsdos", sessionBank, cancelled, mt32
                )
                runOnUiThread {
                    if (isFinishing || isDestroyed || generation != hostedLoadGeneration) return@runOnUiThread
                    try {
                        launchStagedSession(ProviderSession(
                            entry.id, entry.title, "eXoDOS · Internet Archive", staged, prepared.configuration,
                            sessionBank != null || mt32 != null && Mt32Configuration.requests(prepared.configuration)
                        ))
                    } catch (error: Exception) {
                        recordExoDosFailure(
                            entry.id, entry.title, "session-dispatch", error,
                            allowAutomaticCompatibilityFlag = true
                        )
                        returnToLibrary()
                        showError("Could not start ${entry.title}", error)
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed || generation != hostedLoadGeneration) return@runOnUiThread
                    recordExoDosFailure(
                        entry.id, entry.title, "prepare-or-stage", error,
                        allowAutomaticCompatibilityFlag = true
                    )
                    returnToLibrary()
                    showOrDeferDownloadError("${entry.title} can't start in Dos4All", error)
                }
            }
        }, "dos4all-exodos-game").start()
    }

    private fun searchArchive(page: Int = 1, browse: Boolean = false, reuseSearch: Boolean = false) {
        if (browse && !reuseSearch) {
            archiveQuery.text.clear()
        }
        val collection = if (!reuseSearch) {
            try {
                archiveProvider.collectionScope(archiveCollection.text.toString())
            } catch (error: IllegalArgumentException) {
                archiveSearchRequestGate.invalidate()
                archiveLoading = false
                archiveGrid = null
                archiveResults.removeAllViews()
                archiveResults.addView(text(error.message ?: "Invalid collection.", 14f, 0xFFFFB4A9.toInt()))
                return
            }
        } else currentArchiveCollection
        val query = if (!reuseSearch) {
            if (browse) "" else archiveQuery.text.toString().trim()
        } else currentArchiveQuery
        val exactInput = if (reuseSearch) "" else archiveExactYear.text.toString().trim()
        val exactYear = if (exactInput.isEmpty()) null else (
            exactInput.toIntOrNull()?.takeIf { it in 1..9999 } ?: run {
                archiveSearchRequestGate.invalidate()
                archiveLoading = false
                archiveGrid = null
                archiveResults.removeAllViews()
                archiveResults.addView(text("Enter an exact year between 1 and 9999.", 14f, 0xFFFFB4A9.toInt()))
                return
            }
        )
        val year = if (reuseSearch) currentArchiveYear
            else if (exactYear != null) exactYear
            else if (archiveMinYear.progress == 0 && archiveMaxYear.progress == 200) null
            else if (archiveMinYear.progress == 0) 1 else 1900 + archiveMinYear.progress
        val maximumYear = if (reuseSearch) currentArchiveMaxYear
            else if (exactYear != null) exactYear
            else if (year == null) null
            else if (archiveMaxYear.progress == 200) 9999 else 1900 + archiveMaxYear.progress

        currentArchiveQuery = query
        currentArchiveYear = year
        currentArchiveMaxYear = maximumYear
        currentArchiveCollection = collection
        val sort = currentArchiveSort
        val randomTotal = if (sort == ArchiveSort.RANDOM && page > 1) archiveTotal else null
        archiveLoading = true
        archivePageFailed = false
        archivePageError?.let(archiveResults::removeView)
        archivePageError = null
        archiveMore?.isEnabled = false
        if (page == 1) {
            archiveCurrentPage = 0
            archiveTotal = 0
            archiveSeen.clear()
            archiveGrid = null
            archiveMore = null
            archiveResults.removeAllViews()
            archiveResults.addView(text("Searching Internet Archive…", 14f, 0xFFAAB3C1.toInt()))
        }
        providerCatalogCoordinator.submit(
            gate = archiveSearchRequestGate,
            load = {
                archiveProvider.browseCollection(
                    collection, query, page, ARCHIVE_PAGE_SIZE, year, sort, maximumYear,
                    randomSeed = catalogSeed, randomTotal = randomTotal
                )
            },
            onSuccess = { result ->
                if (!isFinishing && !isDestroyed) {
                    archiveLoading = false
                    if (page > 1 && (result.totalResults != archiveTotal ||
                            result.entries.any { it.id in archiveSeen })) {
                        archivePageFailed = true
                        archiveMore?.isEnabled = false
                        archiveResults.addView(button("Catalogue changed · restart search").apply {
                            setOnClickListener { searchArchive(reuseSearch = true) }
                        }, margin(top = 8))
                        return@submit
                    }
                    showArchiveResults(result)
                }
            },
            onFailure = { error ->
                if (!isFinishing && !isDestroyed) {
                    archiveLoading = false
                    archivePageFailed = true
                    archiveMore?.isEnabled = true
                    if (page == 1) archiveResults.removeAllViews()
                    val restart = page > 1 && error.message?.contains("changed during browsing") == true
                    val retry = text(
                        "Internet Archive search failed: ${error.message ?: error.javaClass.simpleName}. " +
                            if (restart) "Tap to restart." else "Tap to retry.",
                        14f, 0xFFFFB4A9.toInt()
                    )
                    retry.setOnClickListener {
                        searchArchive(if (restart) 1 else page, reuseSearch = true)
                    }
                    archivePageError = retry
                    archiveResults.addView(retry)
                }
            }
        )
    }

    private fun showArchiveResults(page: CatalogPage) {
        archiveCurrentPage = page.page
        archiveTotal = page.totalResults
        if (page.page == 1) {
            archiveResults.removeAllViews()
            archiveResults.addView(text(
                "${page.totalResults} records · ${currentArchiveCollection ?: "all collections"} · " +
                    currentArchiveSort.label +
                    (page.yearFilter?.let { " · years $it–$currentArchiveMaxYear" } ?: ""),
                12f, 0xFF8F9AAA.toInt()
            ), margin(bottom = 8))
            if (page.entries.isEmpty()) {
                archiveResults.addView(text("No matching DOS titles were found.", 14f, 0xFFD4DAE3.toInt()))
            }
            archiveGrid = GridLayout(this).apply { columnCount = launcherColumnCount() }
            archiveResults.addView(archiveGrid)
            archiveMore = button("Load more").apply {
                setOnClickListener {
                    if (!archiveLoading) searchArchive(archiveCurrentPage + 1, reuseSearch = true)
                }
            }
            archiveResults.addView(archiveMore, margin(top = 8))
        }
        val grid = archiveGrid ?: return
        val columns = grid.columnCount
        val cardWidth = dp((resources.configuration.screenWidthDp - 48).coerceAtLeast(1) / columns - 8)
        page.entries.filter { archiveSeen.add(it.id) }.forEach { entry ->
            val index = grid.childCount
            val card = providerCatalogCardFactory.internetArchiveCard(
                ProviderCatalogCardPresenter.internetArchive(entry, ::formatCount),
                grid,
                cardWidth
            ) { check -> inspectArchiveEntry(entry, check) }
            grid.addView(card, GridLayout.LayoutParams(
                GridLayout.spec(index / columns), GridLayout.spec(index % columns)
            ).apply {
                width = cardWidth
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }
        archiveMore?.apply {
            visibility = if (page.page.toLong() * page.pageSize < page.totalResults) View.VISIBLE else View.GONE
            isEnabled = true
        }
        grid.post { loadVisibleThumbnails() }
    }

    private fun openArchivePage(entry: CatalogEntry) {
        openProviderPage(entry.sourceUrl, "Internet Archive")
    }

    private fun approveLargeDownload(
        title: String,
        warning: HostedArchiveLoader.LargeDownloadWarning,
        isCancelled: () -> Boolean
    ): Boolean {
        val size = warning.expectedBytes?.let(::formatBytes) ?: "unknown"
        val message = "This game exceeds 512 MB. Do you want to continue?\n\n" +
            "Reported size: $size; copied so far: ${formatBytes(warning.downloadedBytes)}. " +
            "It may use significant storage, data and memory. Available storage, integrity and " +
            "archive safety checks still apply."
        return approveWorkerAction("Large game: $title", message, "Continue", isCancelled)
    }

    private fun approveBuiltInAudio(title: String, isCancelled: () -> Boolean): Boolean {
        if (sessionAdlibFallbackApproved) return true
        val approved = approveWorkerAction("Requested MIDI audio unavailable: $title",
            "The requested MIDI audio needs its required SoundFont or a matching MT-32 ROM pair. " +
                "No proprietary ROMs are included. " +
                "Continue with AdLib (OPL2) enabled and MIDI disabled? " +
                "Select AdLib in the game's setup where supported. Sound Blaster and speaker audio remain available. " +
                "MIDI-only music will be missing. This does not reproduce the requested SoundFont or emulate MT-32.",
            "Use AdLib", isCancelled)
        if (approved) sessionAdlibFallbackApproved = true
        return approved
    }

    private fun approveMcbCompatibility(title: String, isCancelled: () -> Boolean): Boolean {
        if (sessionCompatibilityFallbackApproved) return true
        val approved = approveWorkerAction("Emulator compatibility: $title",
            "This game requests DOSBox Staging memory settings such as mcb_fault_strategy=deny or vmemsize=auto. " +
                "It may also include Staging-only composite, Voodoo, mouse, shader, CPU, video, audio or serial settings. " +
                "Nuked OPL may be replaced by the current emulator's default OPL implementation. " +
                "A requested dynamic CPU core may use the slower normal interpreter. " +
                "The current emulator uses classic fixed checks and does not reproduce every Staging setting; " +
                "graphics, joystick behavior or sound may differ, and Voodoo hardware may be unavailable. " +
                "Behavior may differ and the game may crash. Continue with classic compatibility fallbacks for this app session? " +
                "If you save this game, this choice applies to the saved copy.",
            "Use compatibility mode", isCancelled)
        if (approved) sessionCompatibilityFallbackApproved = true
        return approved
    }

    private fun approveWorkerAction(
        title: String,
        message: String,
        positiveLabel: String,
        isCancelled: () -> Boolean
    ): Boolean {
        val abandoned = AtomicBoolean(false)
        val dialog = AtomicReference<AlertDialog?>()
        val cancelled = { isCancelled() || !activityResumed || activityDestroyed }
        return awaitLargeDownloadApproval(cancelled, { resolve ->
            runOnUiThread {
                if (abandoned.get() || cancelled()) {
                    resolve(false)
                    return@runOnUiThread
                }
                dialog.set(AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton(positiveLabel) { _, _ -> resolve(true) }
                    .setNegativeButton("Cancel") { _, _ -> resolve(false) }
                    .setOnDismissListener { resolve(false) }
                    .show())
            }
        }, {
            abandoned.set(true)
            runOnUiThread { dialog.get()?.dismiss() }
        })
    }

    private fun showOrDeferDownloadError(title: String, error: Exception) {
        if (activityResumed) showError(title, error) else pendingDownloadError = title to error
    }

    private fun inspectArchiveEntry(entry: CatalogEntry, check: View) {
        check.isEnabled = false
        check.alpha = 0.5f
        Thread({
            try {
                val result = archiveProvider.inspect(entry.id)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    check.isEnabled = true
                    check.alpha = 1f
                    when (result) {
                        is ArchiveCompatibility.ChooseZip -> showArchiveZipChoice(entry, result)
                        is ArchiveCompatibility.Unavailable -> AlertDialog.Builder(this)
                            .setTitle("${entry.title}: local play unavailable")
                            .setMessage(result.reason)
                            .setPositiveButton("OK", null)
                            .setNeutralButton("Source") { _, _ -> openArchivePage(entry) }
                            .show()
                        is ArchiveCompatibility.Playable -> confirmArchiveRelease(entry, result.release)
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    check.isEnabled = true
                    check.alpha = 1f
                    showError("Could not check Internet Archive release", error)
                }
            }
        }, "dos4all-archive-metadata").start()
    }

    private fun showArchiveZipChoice(entry: CatalogEntry, choice: ArchiveCompatibility.ChooseZip) {
        val omitted = if (choice.omitted == 0) "" else {
            val noun = if (choice.omitted == 1) "file was" else "files were"
            val pronoun = if (choice.omitted == 1) "it is" else "they are"
            " ${choice.omitted} other ZIP $noun omitted because $pronoun restricted or missing a checksum."
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        column.addView(text(
            "This item has more than one usable public ZIP. Choose the archive to play. Access restrictions and DOS compatibility checks still apply.$omitted",
            14f,
            0xFFD4DAE3.toInt()
        ))
        val dialog = AlertDialog.Builder(this)
            .setTitle("Choose a ZIP for ${entry.title}")
            .setView(ScrollView(this).apply { addView(column) })
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Source") { _, _ -> openArchivePage(entry) }
            .create()
        choice.choices.forEach { release ->
            val size = release.sizeBytes?.let { " · ${formatBytes(it)}" }.orEmpty()
            val pick = button(release.fileName.substringAfterLast('/') + size)
            pick.setOnClickListener {
                dialog.dismiss()
                confirmArchiveRelease(entry, release)
            }
            column.addView(pick, margin(top = 8))
        }
        dialog.show()
    }

    private fun confirmArchiveRelease(entry: CatalogEntry, release: ArchiveRelease) {
        val file = release.fileName.substringAfterLast('/')
        AlertDialog.Builder(this)
            .setTitle("Play ${entry.title}")
            .setMessage(
                "Source: Internet Archive\nArchive: $file\n\n" +
                    (release.additionalDrive?.let { "Additional drive D: ${it.identifier}/${it.fileName}\n\n" } ?: "") +
                    "Play uses the local player. DOS save files are stored on this device " +
                    "and kept if you remove the installed copy. Emulator save states are not provided. " +
                    "Save to device to launch later without fetching this release again."
            )
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Save to device") { _, _ ->
                installProviderGame(
                    "internet-archive:${release.identifier}",
                    entry.title,
                    "Internet Archive"
                ) { onProgress, cancelled, approve ->
                    ProviderInstallPackage(
                        ArchiveDriveBundle.prepare(release, cacheDir, approve, onProgress, cancelled),
                        release.dosboxConf, deleteAfterUse = release.additionalDrive != null
                    )
                }
            }
            .setPositiveButton("Play") { _, _ -> playArchiveRelease(entry, release) }
            .showGameLaunchDialog()
    }

    private fun playArchiveRelease(entry: CatalogEntry, release: ArchiveRelease) {
        if (soundFontImportBusy()) return
        providerLaunchQueue.clear()
        val generation = ++hostedLoadGeneration
        val title = "${entry.title} - Internet Archive"
        activeHostedGame = true
        home.visibility = View.GONE
        player.visibility = View.VISIBLE
        applyImmersiveMode(true)
        showPlayerLoading(title, "Loading game archive…")
        Thread({
            try {
                var lastUpdate = 0L
                val cancelled = { generation != hostedLoadGeneration || activityDestroyed }
                val file = ArchiveDriveBundle.prepare(
                    release, cacheDir, { warning -> approveLargeDownload(entry.title, warning, cancelled) },
                    { loaded, total ->
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastUpdate >= 150 || loaded == total) {
                            lastUpdate = now
                            runOnUiThread {
                                if (generation == hostedLoadGeneration) {
                                    showPlayerLoading(title, "Downloading the archive…", loaded, total)
                                }
                            }
                        }
                    }, cancelled
                )
                try {
                    val bank = soundFonts.forConfiguration("internet-archive:${release.identifier}", release.dosboxConf)
                    val mt32 = mt32Roms.pair()
                    val staged = SessionBundleStaging(sessionDirectory).stage(
                        file, release.dosboxConf, "session-$generation.jsdos", bank, cancelled, mt32
                    )
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && generation == hostedLoadGeneration) {
                            launchStagedSession(ProviderSession(
                                "internet-archive:${release.identifier}",
                                entry.title, "Internet Archive", staged, release.dosboxConf, bank != null || mt32 != null
                            ))
                        }
                    }
                } finally {
                    if (release.additionalDrive != null) java.nio.file.Files.deleteIfExists(file.toPath())
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && generation == hostedLoadGeneration) {
                        returnToLibrary()
                        showOrDeferDownloadError("${entry.title} can't start in Dos4All", error)
                    }
                }
            }
        }, "dos4all-archive-game").start()
    }

    private fun openClassicDosGames(url: String) {
        startActivity(Intent(this, ClassicDosGamesActivity::class.java).apply {
            putExtra(ClassicDosGamesActivity.EXTRA_URL, url)
        })
    }

    private fun openProviderPage(url: String, provider: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            showError("Could not open $provider", e)
        }
    }

    private fun playGame(game: LocalGame) {
        if (soundFontImportBusy()) return
        val file = File(bundleDirectory, game.fileName)
        if (!file.isFile) {
            showError("The bundle is missing", IllegalStateException(game.fileName))
            return
        }

        prepareLocalLaunch(game.id, game.title, file) { playGameReady(game) }
    }

    private fun prepareLocalLaunch(id: String, title: String, file: File, ready: () -> Unit) {
        providerLaunchQueue.clear()
        val generation = ++hostedLoadGeneration
        stagedLocalUrl = null
        home.visibility = View.GONE
        player.visibility = View.VISIBLE
        applyImmersiveMode(true)
        showPlayerLoading(title, "Preparing game…")
        Thread({
            try {
                val staging = SessionBundleStaging(sessionDirectory)
                val configuration = staging.readConfiguration(file)
                val explicitBank = soundFonts.get(id).takeIf { SoundFontConfiguration.requestsMidiBank(configuration) }
                val embeddedBank = explicitBank == null && staging.hasEmbeddedSoundFont(file, configuration)
                val bank = explicitBank ?: if (embeddedBank) null
                    else soundFonts.forConfiguration(id, configuration)
                val mt32 = mt32Roms.pair()
                val url = if (bank != null || mt32 != null) {
                    val staged = staging.stageExisting(file, "session-$generation.jsdos", bank, mt32)
                    "https://appassets.androidplatform.net/sessions/${Uri.encode(staged.name)}"
                } else {
                    if (Mt32Configuration.requests(configuration)) Mt32Configuration.apply(configuration, false)
                    else SoundFontConfiguration.apply(configuration, false, embeddedBank)
                    null
                }
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && generation == hostedLoadGeneration) {
                        stagedLocalUrl = url
                        ready()
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && generation == hostedLoadGeneration) {
                        returnToLibrary()
                        showError("Could not start $title", error)
                    }
                }
            }
        }, "dos4all-local-session").start()
    }

    private fun playGameReady(game: LocalGame) {
        providerLaunchQueue.clear()
        try {
            activityState.recordLaunch(game.id, game.title)
        } catch (e: Exception) {
            returnToLibrary()
            showError("Could not update recent games", e)
            return
        }
        activeGame = game
        activeProviderSession = null
        pendingGame = game
        activeInstalled = null
        pendingInstalled = null
        activeHostedGame = false
        home.visibility = View.GONE
        player.visibility = View.VISIBLE
        applyImmersiveMode(true)
        if (playerReady) launchPendingGame(game)
    }

    private fun loadClassicGames() {
        classicStatus.text = "Loading online games…"
        classicProgress.visibility = View.VISIBLE
        classicProgress.isIndeterminate = true
        providerCatalogCoordinator.submitWithProgress(
            gate = classicCatalogRequestGate,
            load = { reportProgress ->
                var lastUpdate = 0L
                classicCatalog.fetchGames { loaded, total ->
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastUpdate < 150 && loaded != total) return@fetchGames
                    lastUpdate = now
                    reportProgress(loaded to total)
                }
            },
            onProgress = { (loaded, total) ->
                if (!isFinishing && !isDestroyed) {
                    classicStatus.text = "Loading online game list… " + formatTransfer(loaded, total)
                    if (total > 0) {
                        classicProgress.isIndeterminate = false
                        classicProgress.max = 1000
                        classicProgress.progress = (loaded * 1000 / total).toInt()
                    }
                }
            },
            onSuccess = { games ->
                if (!isFinishing && !isDestroyed) {
                    classicProgress.visibility = View.GONE
                    classicGames = games
                    classicCards.clear()
                    showClassicGames()
                    for (i in 0 until localGames.childCount) {
                        val card = localGames.getChildAt(i) as? ViewGroup ?: continue
                        val art = card.getChildAt(0) as? FrameLayout ?: continue
                        val image = art.getChildAt(1) as? ImageView ?: continue
                        val game = image.tag as? InstalledGame ?: continue
                        if (game.id.startsWith("classicdosgames:")) image.tag = PendingInstalledArtwork(game)
                    }
                    loadVisibleThumbnails()
                }
            },
            onFailure = { error ->
                if (!isFinishing && !isDestroyed) {
                    classicProgress.visibility = View.GONE
                    classicStatus.text = "Could not load the online game list: " +
                        (error.message ?: error.javaClass.simpleName) + ". Tap to retry."
                    classicStatus.setOnClickListener { loadClassicGames() }
                }
            }
        )
    }

    private fun showClassicGames() {
        if (!::classicGrid.isInitialized) return
        classicGrid.removeAllViews()
        if (classicGames.isEmpty()) return
        classicStatus.setOnClickListener(null)
        val query = classicQuery.text.toString().trim()
        classicMatches = orderCatalog(
            classicGames.filter { it.title.contains(query, ignoreCase = true) },
            classicOrder, catalogSeed, { it.title }, { it.id }
        )
        classicShown = 0
        classicStatus.text = if (classicMatches.isEmpty()) {
            "No online games match this search."
        } else {
            "${classicMatches.size} online games · source: RGB Classic Games"
        }
        val columns = launcherColumnCount()
        val contentWidthDp = (resources.configuration.screenWidthDp - 48).coerceAtLeast(1)
        val cardWidth = dp(contentWidthDp / columns - 8)
        if (columns != classicGrid.columnCount || cardWidth != classicCardWidth) {
            classicCards.clear()
            classicCardWidth = cardWidth
        }
        classicGrid.columnCount = columns
        appendClassicGames()
    }

    private fun appendClassicGames() {
        if (classicShown >= classicMatches.size) return
        val columns = classicGrid.columnCount
        val cardWidth = classicCardWidth
        val end = minOf(classicShown + 100, classicMatches.size)
        for (index in classicShown until end) {
            val game = classicMatches[index]
            val card = classicCards.getOrPut(game.id) { classicCard(game, cardWidth) }
            classicGrid.addView(card, GridLayout.LayoutParams(
                GridLayout.spec(index / columns),
                GridLayout.spec(index % columns)
            ).apply {
                width = cardWidth
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }
        classicShown = end
        classicGrid.post { loadVisibleThumbnails() }
    }

    private fun classicCard(game: ClassicDosGame, cardWidth: Int): View =
        providerCatalogCardFactory.classicDosCard(
            presentation = ProviderCatalogCardPresenter.classicDos(game),
            grid = classicGrid,
            cardWidth = cardWidth,
            onPlay = { confirmClassicLaunch(game) },
            onInstall = { installClassicGame(game) }
        )

    private fun bindGridRightNavigation(
        grid: GridLayout,
        card: View,
        focusable: View,
        targetChildIndex: Int? = null
    ) {
        focusable.setOnKeyListener { _, keyCode, event ->
            if (keyCode != KeyEvent.KEYCODE_DPAD_RIGHT || event.action != KeyEvent.ACTION_DOWN) {
                return@setOnKeyListener false
            }
            val index = grid.indexOfChild(card)
            val target = rightEdgeTarget(index, grid.childCount, grid.columnCount)
                ?: return@setOnKeyListener false
            if (target != index) {
                val nextCard = grid.getChildAt(target)
                val nextFocus = if (targetChildIndex == null) nextCard
                    else (nextCard as? ViewGroup)?.getChildAt(targetChildIndex)
                if (nextFocus?.requestFocus() != true) {
                    nextCard.getFocusables(View.FOCUS_FORWARD).firstOrNull { it.isEnabled }?.requestFocus()
                }
            }
            true
        }
    }

    // Prefetch the first page; later artwork is retained only near the viewport.
    private fun loadVisibleThumbnails() {
        if (!::classicGrid.isInitialized || home.visibility != View.VISIBLE) return
        val viewport = android.graphics.Rect()
        if (!home.getGlobalVisibleRect(viewport)) return
        val margin = viewport.height() / 2
        val location = IntArray(2)
        for (grid in listOfNotNull(classicGrid, archiveGrid)) {
            if (!grid.isShown) continue
            for (i in 0 until grid.childCount) {
                val card = grid.getChildAt(i) as? ViewGroup ?: continue
                val image = card.getChildAt(0) as? ImageView ?: continue
                if (!card.isLaidOut || card.isLayoutRequested) continue
                card.getLocationOnScreen(location)
                val top = location[1]
                val fallback = if (grid === archiveGrid) card.getChildAt(1) else null
                val nearViewport = top + card.height >= viewport.top - margin && top <= viewport.bottom + margin
                if (!shouldLoadCatalogArtwork(i, nearViewport)) {
                    releaseOffscreenThumbnail(image, fallback)
                    continue
                }
                val pending = image.tag as? PendingThumbnail ?: continue
                loadThumbnail(pending.url, image, fallback, pending.retriesRemaining)
            }
        }
        exoGrid?.takeIf { it.isShown }?.let { grid ->
            for (i in 0 until grid.childCount) {
                val row = grid.getChildAt(i) as? ViewGroup ?: continue
                val artwork = row.getChildAt(0) as? FrameLayout ?: continue
                val image = artwork.getChildAt(1) as? ImageView ?: continue
                if (!row.isLaidOut || row.isLayoutRequested) continue
                row.getLocationOnScreen(location)
                val top = location[1]
                val fallback = artwork.getChildAt(0)
                val nearViewport = top + row.height >= viewport.top - margin && top <= viewport.bottom + margin
                if (!shouldLoadExoArtwork(nearViewport)) {
                    releaseOffscreenThumbnail(image, fallback)
                    continue
                }
                val pending = image.tag as? PendingThumbnail ?: continue
                loadThumbnail(pending.url, image, fallback, pending.retriesRemaining)
            }
        }
        if (::localGames.isInitialized && localGames.isShown) {
            for (i in 0 until localGames.childCount) {
                val card = localGames.getChildAt(i) as? ViewGroup ?: continue
                val artwork = card.getChildAt(0) as? FrameLayout ?: continue
                val image = artwork.getChildAt(1) as? ImageView ?: continue
                val pending = image.tag as? PendingInstalledArtwork ?: continue
                card.getLocationOnScreen(location)
                val top = location[1]
                if (top + card.height < viewport.top - margin || top > viewport.bottom + margin) continue
                loadInstalledArtwork(pending.game, image, artwork.getChildAt(0))
            }
        }
    }

    private fun releaseOffscreenThumbnail(image: ImageView, fallback: View?) {
        val url = image.tag as? String ?: return
        if (image.drawable == null) return
        image.setImageDrawable(null)
        image.tag = PendingThumbnail(url)
        fallback?.visibility = View.VISIBLE
    }

    private fun launcherColumnCount(): Int = catalogColumnCount(resources.configuration.screenWidthDp)

    private fun loadInstalledArtwork(game: InstalledGame, target: ImageView, fallback: View) {
        if ((target.tag as? PendingInstalledArtwork)?.game != game) return
        target.tag = game
        val source = when {
            game.id.startsWith("internet-archive:") ->
                "archive-screenshot:${game.id.removePrefix("internet-archive:")}"
            game.id.startsWith("classicdosgames:") ->
                classicGames.firstOrNull { "classicdosgames:${it.id}" == game.id }?.thumbnailUrl
            game.id.startsWith("exodos:") -> "exodos-art:${game.id}"
            else -> null
        }
        val targetWidth = target.width.takeIf { it > 0 } ?: dp(220)
        try {
            thumbnailExecutor.execute {
                val bitmap = try {
                    val persisted = try {
                        installedInstaller.readArtwork(game)
                    } catch (error: IOException) {
                        Log.w("Dos4All", "Could not read installed artwork for ${game.id}", error)
                        null
                    }
                    val localBitmap = persisted?.let { decodeThumbnail(it.bytes, targetWidth) }
                    if (localBitmap != null) {
                        localBitmap
                    } else if (source != null) {
                        val cached = try {
                            thumbnailDiskCache.get(source)
                        } catch (error: IOException) {
                            Log.w("Dos4All", "Could not read cached provider artwork", error)
                            null
                        }
                        val cachedBitmap = cached?.let { decodeThumbnail(it.bytes, targetWidth) }
                        val download = if (cached != null && cachedBitmap != null) {
                            CachedThumbnail(cached.bytes, cached.expiresAt)
                        } else {
                            val fetched = providerArtworkFetcher.fetch(source)
                            fetched?.expiresAt?.let { CachedThumbnail(fetched.bytes, it) }
                        }
                        if (download == null) {
                            null
                        } else {
                            val decoded = cachedBitmap ?: decodeThumbnail(download.bytes, targetWidth)
                                ?: throw IOException("Provider artwork is not a supported image")
                            installedInstaller.saveArtwork(game, download.bytes, download.expiresAt)
                            decoded
                        }
                    } else null
                } catch (error: IOException) {
                    Log.w("Dos4All", "Could not load installed artwork for ${game.id}", error)
                    null
                }
                if (bitmap != null) runOnUiThread {
                    if (target.tag == game && target.isAttachedToWindow) {
                        target.setImageBitmap(bitmap)
                        fallback.visibility = View.GONE
                    }
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            target.tag = PendingInstalledArtwork(game)
        }
    }

    private fun loadThumbnail(
        url: String,
        target: ImageView,
        fallback: View? = null,
        retriesRemaining: Int = 1
    ) {
        target.tag = url
        thumbnailCache.get(url)?.let { entry ->
            if (entry.expiresAt > System.currentTimeMillis()) {
                target.setImageBitmap(entry.bitmap)
                fallback?.visibility = View.GONE
                return
            }
            thumbnailCache.remove(url)
        }
        val targetWidth = target.width.takeIf { it > 0 } ?: classicCardWidth
        val artworkExecutor = if (url.startsWith("exodos-art:")) exoArtworkExecutor else thumbnailExecutor
        try {
            artworkExecutor.execute {
                val result = try {
                    val cached = try {
                        thumbnailDiskCache.get(url)
                    } catch (error: IOException) {
                        Log.w("Dos4All", "Could not read cached thumbnail", error)
                        null
                    }
                    val cachedBitmap = cached?.let { decodeThumbnail(it.bytes, targetWidth) }
                    if (cached != null && cachedBitmap == null) {
                        try {
                            thumbnailDiskCache.remove(url)
                        } catch (error: IOException) {
                            Log.w("Dos4All", "Could not remove invalid cached thumbnail", error)
                        }
                    }
                    if (cached != null && cachedBitmap != null) {
                        cachedBitmap to cached.expiresAt
                    } else {
                        val download = providerArtworkFetcher.fetch(url) ?: run {
                            Log.i("Dos4All", "No artwork returned for provider key: $url")
                            val unavailable = if (url.startsWith("archive-screenshot:")) {
                                "No screenshot in Archive metadata"
                            } else {
                                "Artwork unavailable"
                            }
                            runOnUiThread {
                                if (target.tag == url) (fallback as? TextView)?.text = unavailable
                            }
                            return@execute
                        }
                        val decoded = decodeThumbnail(download.bytes, targetWidth)
                            ?: throw IOException("Provider thumbnail is not a supported image")
                        val remaining = download.expiresAt?.minus(System.currentTimeMillis()) ?: 0
                        if (remaining > 0) {
                            try {
                                thumbnailDiskCache.put(url, download.bytes, remaining)
                            } catch (error: IOException) {
                                Log.w("Dos4All", "Could not cache thumbnail", error)
                            }
                        }
                        decoded to download.expiresAt
                    }
                } catch (error: IOException) {
                    Log.w("Dos4All", "Could not load provider thumbnail for $url", error)
                    runOnUiThread {
                        if (target.tag == url) (fallback as? TextView)?.text = "Artwork temporarily unavailable"
                    }
                    if (retriesRemaining > 0) target.postDelayed({
                        if (target.isAttachedToWindow && target.tag == url) {
                            target.tag = PendingThumbnail(url, retriesRemaining - 1)
                            loadVisibleThumbnails()
                        }
                    }, 2_000)
                    null
                } ?: return@execute
                val (bitmap, expiresAt) = result
                if (expiresAt != null && expiresAt > System.currentTimeMillis()) {
                    thumbnailCache.put(url, ThumbnailMemoryEntry(bitmap, expiresAt))
                }
                runOnUiThread {
                    if (target.tag == url) {
                        target.setImageBitmap(bitmap)
                        fallback?.visibility = View.GONE
                    }
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            target.tag = PendingThumbnail(url, retriesRemaining)
        }
    }

    private fun decodeThumbnail(bytes: ByteArray, targetWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
            bounds.outWidth.toLong() * bounds.outHeight > 40_000_000L
        ) return null
        var sample = 1
        while (targetWidth > 0 && bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        })
    }

    private fun confirmClassicLaunch(game: ClassicDosGame) {
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        AlertDialog.Builder(this)
            .setTitle("Online play")
            .setMessage(
                "Dos4All loads this game's archive and startup settings from RGB Classic Games into the local player. " +
                    "DOS save files stay on this device and are kept if you remove an installed copy. " +
                    "Emulator save states are not provided. Save to device to launch later without fetching the page again."
            )
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Save to device") { _, _ ->
                preferences.edit().putBoolean(ONLINE_NOTICE_ACCEPTED, true).apply()
                installClassicGame(game)
            }
            .setPositiveButton("Play") { _, _ ->
                preferences.edit().putBoolean(ONLINE_NOTICE_ACCEPTED, true).apply()
                playClassicGame(game)
            }
            .showGameLaunchDialog()
    }

    private fun AlertDialog.Builder.showGameLaunchDialog() {
        val dialog = create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
                isFocusableInTouchMode = true
                requestFocus()
            }
        }
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode != KeyEvent.KEYCODE_BUTTON_B) return@setOnKeyListener false
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val action = dialog.currentFocus as? Button
                    ?: dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                if (action.isEnabled) action.performClick()
            }
            true
        }
        dialog.show()
    }

    private fun playClassicGame(game: ClassicDosGame) {
        if (soundFontImportBusy()) return
        providerLaunchQueue.clear()
        val generation = ++hostedLoadGeneration
        val title = "${game.title} - RGB Classic Games"
        val started = SystemClock.elapsedRealtime()
        fun timing(phase: String) =
            Log.i(TIMING_TAG, "${game.id} $phase +${SystemClock.elapsedRealtime() - started}ms")
        activeHostedGame = true
        home.visibility = View.GONE
        player.visibility = View.VISIBLE
        applyImmersiveMode(true)
        showPlayerLoading(title, "Reading the game's player page…")
        Thread({
            try {
                val launch = classicCatalog.fetchLaunch(game)
                timing("player-page")
                var lastUpdate = 0L
                val cancelled = { generation != hostedLoadGeneration || activityDestroyed }
                val file = HostedArchiveLoader(cacheDir).loadToFile(
                    launch.archiveUrl,
                    allowedRedirect = { ClassicDosGamesProvider.isAllowedPageUrl(it.toString()) },
                    approveLargeDownload = { warning -> approveLargeDownload(game.title, warning, cancelled) },
                    onProgress = { loaded, total ->
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastUpdate >= 150 || loaded == total) {
                            lastUpdate = now
                            runOnUiThread {
                                if (generation == hostedLoadGeneration) {
                                    showPlayerLoading(title, "Downloading the game archive…", loaded, total)
                                }
                            }
                        }
                    }, isCancelled = cancelled
                )
                timing("archive-downloaded ${file.length()} bytes")
                try {
                    val bank = soundFonts.forConfiguration("classicdosgames:${game.id}", launch.dosboxConf)
                    val mt32 = mt32Roms.pair()
                    val staged = SessionBundleStaging(sessionDirectory).stage(
                        file, launch.dosboxConf, "session-$generation.jsdos", bank, cancelled, mt32
                    )
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && generation == hostedLoadGeneration) {
                            launchStagedSession(ProviderSession(
                                "classicdosgames:${game.id}", game.title, "RGB Classic Games",
                                staged, launch.dosboxConf, bank != null || mt32 != null
                            ))
                        }
                    }
                } finally {
                    java.nio.file.Files.deleteIfExists(file.toPath())
                }
            } catch (e: Exception) {
                timing("failed ${e.javaClass.simpleName}")
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && generation == hostedLoadGeneration) {
                        returnToLibrary()
                        if (!activityResumed) {
                            pendingDownloadError = "${game.title} can't start in Dos4All" to e
                            return@runOnUiThread
                        }
                        AlertDialog.Builder(this)
                            .setTitle("${game.title} can't start in Dos4All")
                            .setMessage(e.message ?: e.javaClass.simpleName)
                            .setNegativeButton("Close", null)
                            .setPositiveButton("Open on site") { _, _ -> openClassicDosGames(game.playerPageUrl) }
                            .show()
                    }
                }
            }
        }, "dos4all-hosted-game").start()
    }

    private fun showPlayerLoading(title: String, phase: String, loaded: Long? = null, total: Long? = null) {
        if (!playerReady) return
        val bytes = if (loaded == null) "null, null" else "$loaded, ${total?.takeIf { it > 0 } ?: "null"}"
        player.evaluateJavascript(
            "window.Dos4AllPlayer && window.Dos4AllPlayer.showLoading(" +
                "${JSONObject.quote(title)}, ${JSONObject.quote(phase)}, $bytes)",
            null
        )
    }

    private data class ProviderSession(
        val id: String,
        val title: String,
        val sourceLabel: String,
        val bundle: File,
        val dosboxConf: String,
        val hasSelectedBank: Boolean
    )

    private fun installClassicGame(game: ClassicDosGame) {
        installProviderGame(
            "classicdosgames:${game.id}",
            game.title,
            "RGB Classic Games"
        ) { onProgress, cancelled, approve ->
            val launch = classicCatalog.fetchLaunch(game)
            ProviderInstallPackage(
                HostedArchiveLoader(cacheDir).loadToFile(
                    launch.archiveUrl,
                    allowedRedirect = { ClassicDosGamesProvider.isAllowedPageUrl(it.toString()) },
                    approveLargeDownload = approve,
                    onProgress = onProgress,
                    isCancelled = cancelled
                ),
                launch.dosboxConf,
                deleteAfterUse = true
            )
        }
    }

    private fun installProviderGame(
        id: String,
        title: String,
        sourceLabel: String,
        load: ((Long, Long) -> Unit, () -> Boolean, (HostedArchiveLoader.LargeDownloadWarning) -> Boolean) -> ProviderInstallPackage
    ) {
        if (soundFontImportBusy()) return
        if (savingGameId != null) {
            AlertDialog.Builder(this).setMessage("A game is already being saved.")
                .setPositiveButton("OK", null).show()
            return
        }
        try {
            val existing = installedGames.find(id)
            if (existing != null && installedInstaller.isComplete(existing)) {
                updatePlayerLibraryState()
                AlertDialog.Builder(this).setMessage("$title is already in your library.")
                    .setPositiveButton("OK", null).show()
                return
            }
        } catch (error: Exception) {
            showError("Could not read installed games", error)
            return
        }
        val generation = ++installGeneration
        savingGameId = id
        updatePlayerLibraryState()
        val status = text("Preparing download…", 15f, 0xFFD4DAE3.toInt())
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
            addView(status)
            addView(progress, margin(top = 12))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Save $title")
            .setView(column)
            .setNegativeButton("Cancel") { _, _ ->
                installGeneration++
                savingGameId = null
                updatePlayerLibraryState()
            }
            .setCancelable(false)
            .create()
        dialog.show()
        Thread({
            try {
                var lastUpdate = 0L
                val cancelled = { generation != installGeneration || activityDestroyed }
                val installed = providerInstallCoordinator.install(
                    id = id,
                    title = title,
                    sourceLabel = sourceLabel,
                    load = load,
                    isCancelled = cancelled,
                    onProgress = { loaded, total ->
                        val now = SystemClock.elapsedRealtime()
                        if (generation == installGeneration &&
                            (now - lastUpdate >= 150 || loaded == total)
                        ) {
                            lastUpdate = now
                            runOnUiThread {
                                if (generation != installGeneration) return@runOnUiThread
                                status.text = "Downloading… " + formatTransfer(loaded, total)
                                if (total > 0) {
                                    progress.isIndeterminate = false
                                    progress.max = 1000
                                    progress.progress = (loaded * 1000 / total).toInt()
                                }
                            }
                        }
                    },
                    approveLargeDownload = { warning -> approveLargeDownload(title, warning, cancelled) },
                    onPackageReady = {
                        runOnUiThread {
                            if (generation == installGeneration) status.text = "Writing the installed copy…"
                        }
                    }
                ) ?: return@Thread
                runOnUiThread {
                    if (isFinishing || isDestroyed || generation != installGeneration) return@runOnUiThread
                    savingGameId = null
                    if (dialog.isShowing) dialog.dismiss()
                    libraryFilter = LibraryFilter.ALL
                    libraryQuery.text.clear()
                    refreshLibrary()
                    selectHomeTab(local = true)
                    if (!installedInstaller.isComplete(installed)) {
                        showError(
                            "Incomplete install",
                            IllegalStateException("$title was indexed but its files are missing.")
                        )
                    }
                    updatePlayerLibraryState()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (dialog.isShowing) dialog.dismiss()
                    if (generation == installGeneration) {
                        savingGameId = null
                        updatePlayerLibraryState()
                        showOrDeferDownloadError("Could not save $title to device", error)
                    }
                }
            }
        }, "dos4all-install").start()
    }

    private fun playInstalled(selected: InstalledGame) {
        if (soundFontImportBusy()) return
        val game = try {
            installedInstaller.prepareForLaunch(selected).also {
                if (it != selected) Log.i("Dos4All", "Updated generated Archive startup for ${it.id}")
            }
        } catch (error: IOException) {
            showError("Could not prepare ${selected.title}", error)
            return
        }
        if (!installedInstaller.isComplete(game)) {
            showError(
                "Incomplete install",
                IllegalStateException("${game.title} is missing its files. Remove it and save it again. Saved game files were not deleted.")
            )
            return
        }
        prepareLocalLaunch(game.id, game.title, File(installedDirectory, game.fileName)) { playInstalledReady(game) }
    }

    private fun playInstalledReady(game: InstalledGame) {
        providerLaunchQueue.clear()
        try {
            activityState.recordLaunch(game.id, game.title)
        } catch (e: Exception) {
            returnToLibrary()
            showError("Could not update recent games", e)
            return
        }
        activeHostedGame = false
        activeGame = null
        activeProviderSession = null
        pendingGame = null
        activeInstalled = game
        pendingInstalled = game
        home.visibility = View.GONE
        player.visibility = View.VISIBLE
        applyImmersiveMode(true)
        if (playerReady) launchPendingInstalled(game)
    }

    private fun launchPendingInstalled(game: InstalledGame) {
        pendingInstalled = null
        player.evaluateJavascript(
            "window.Dos4AllPlayer && window.Dos4AllPlayer.launch(" +
                "${JSONObject.quote(stagedLocalUrl ?: "https://appassets.androidplatform.net/installed/${Uri.encode(game.fileName)}")}," +
                "${JSONObject.quote(game.id)}," +
                "${JSONObject.quote(game.title)})",
            null
        )
    }

    private fun launchStagedSession(session: ProviderSession) {
        try {
            activityState.recordLaunch(session.id, session.title)
        } catch (error: Exception) {
            returnToLibrary()
            showError("Could not update recent games", error)
            return
        }
        activeProviderSession = session
        activeHostedGame = true
        activeGame = null
        pendingGame = null
        activeInstalled = null
        pendingInstalled = null
        providerLaunchQueue.submit(session, playerReady, ::dispatchProviderSession)
    }

    private fun dispatchProviderSession(session: ProviderSession) {
        if (activeProviderSession !== session) return
        player.evaluateJavascript(
            "window.Dos4AllPlayer && window.Dos4AllPlayer.launch(" +
                "${JSONObject.quote("https://appassets.androidplatform.net/sessions/${Uri.encode(session.bundle.name)}")}," +
                "${JSONObject.quote(session.id)}," +
                "${JSONObject.quote("${session.title} - ${session.sourceLabel}")})",
            null
        )
    }

    private fun removeInstalled(game: InstalledGame) {
        try {
            installedInstaller.remove(game.id)
            refreshLibrary()
        } catch (error: Exception) {
            showError("Could not remove the installed game", error)
        }
    }

    private fun removeGame(game: LocalGame) {
        val file = File(bundleDirectory, game.fileName)
        if (file.exists() && !file.delete()) {
            showError("Could not remove the local bundle", IllegalStateException(game.fileName))
            return
        }
        try {
            library.remove(game.id)
            refreshLibrary()
        } catch (e: Exception) {
            showError("The bundle was removed but the library could not be updated", e)
        }
    }

    private fun launchPendingGame(game: LocalGame) {
        pendingGame = null
        val encodedId = JSONObject.quote(game.id)
        val encodedUrl = JSONObject.quote(
            stagedLocalUrl ?: "https://appassets.androidplatform.net/bundles/${Uri.encode(game.fileName)}"
        )
        player.evaluateJavascript(
            "window.Dos4AllPlayer && window.Dos4AllPlayer.launch(" +
                "$encodedUrl, $encodedId, ${JSONObject.quote(game.title)})",
            null
        )
    }

    private fun returnToLibrary() {
        defaultGamepadSettingsOpen = false
        hostedLoadGeneration++
        providerLaunchQueue.clear()
        if (::player.isInitialized) {
            player.evaluateJavascript("window.Dos4AllPlayer && window.Dos4AllPlayer.stop()", null)
            player.visibility = View.GONE
        }
        activeGame = null
        stagedLocalUrl = null
        activeProviderSession = null
        pendingGame = null
        activeInstalled = null
        pendingInstalled = null
        activeHostedGame = false
        home.visibility = View.VISIBLE
        refreshLibrary()
        applyImmersiveMode(false)
    }

    private fun openBundlePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                "application/zip",
                "application/x-zip-compressed",
                "application/octet-stream"
            ))
        }
        startActivityForResult(intent, REQUEST_IMPORT)
    }

    private fun mt32Settings() {
        if (soundFontImportBusy()) return
        val hasControl = mt32Roms.has(Mt32RomStore.Kind.CONTROL)
        val hasPcm = mt32Roms.has(Mt32RomStore.Kind.PCM)
        val control = if (hasControl) mt32Roms.displayName(Mt32RomStore.Kind.CONTROL) else "not selected"
        val pcm = if (hasPcm) mt32Roms.displayName(Mt32RomStore.Kind.PCM) else "not selected"
        val options = mutableListOf("Control ROM: $control · Change…" to 0, "PCM ROM: $pcm · Change…" to 1)
        if (hasControl) options += "Remove control ROM" to 2
        if (hasPcm) options += "Remove PCM ROM" to 3
        AlertDialog.Builder(this).setTitle("MT-32 ROMs")
            .setItems(options.map { it.first }.toTypedArray()) { _, index ->
                val which = options[index].second
                val kind = if (which == 0 || which == 2) Mt32RomStore.Kind.CONTROL else Mt32RomStore.Kind.PCM
                if (which < 2) {
                    mt32PickerKind = kind
                    try {
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }, REQUEST_MT32_ROM)
                    } catch (error: ActivityNotFoundException) {
                        mt32PickerKind = null
                        showError("Could not open document picker", error)
                    }
                } else {
                    try { mt32Roms.remove(kind) } catch (error: IOException) {
                        showError("Could not remove MT-32 ROM", error)
                    }
                }
            }
            .setNeutralButton("Info") { _, _ ->
                AlertDialog.Builder(this).setMessage(
                    "Experimental: choose your own compatible full MT-32 or CM-32L control and PCM ROMs. " +
                        "Do not mix the two families: MT-32 needs its 512 KiB PCM ROM; CM-32L needs its 1 MiB PCM ROM. " +
                        "No ROMs are included. Changes apply on the next launch of a game requesting MT-32. If either ROM is missing, the game may fail during startup or report a kernel panic. " +
                        "Audio output and device performance have not yet been verified."
                ).setPositiveButton("OK", null).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun soundFontSettings(id: String, title: String) {
        if (soundFontImportBusy()) return
        val bank = try {
            soundFonts.get(id)
        } catch (error: IOException) {
            showError("Could not read SoundFont", error)
            return
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("SoundFont for $title")
            .setMessage(
                "Selected: ${bank?.name ?: if (id == SoundFontStore.DEFAULT_ID) "TimGM6mb · General MIDI (Sound Canvas-style)" else "Use default"}\n\n" +
                    "Choose a local SF2 for FluidSynth. Changes apply on the next game launch, " +
                    "without changing the game's configured MIDI device. Per-game selections take priority.\n\n" +
                    "SF2 is not MT-32 emulation or an exact SoundCanvas match. " +
                    "Banks are stored separately from games and saves."
            )
            .setPositiveButton("Choose local SF2") { _, _ ->
                soundFontPickerGameId = id
                try {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }, REQUEST_SOUNDFONT)
                } catch (error: ActivityNotFoundException) {
                    soundFontPickerGameId = null
                    showError("Could not open document picker", error)
                }
            }
        if (bank != null) {
            dialog.setNeutralButton(if (id == SoundFontStore.DEFAULT_ID) "Use built-in bank" else "Use default") { _, _ ->
                try { soundFonts.remove(id) } catch (error: IOException) {
                    showError("Could not remove SoundFont", error)
                }
            }
        }
        dialog.setNegativeButton("Cancel", null).show()
    }

    @Deprecated("Handled for the Android document picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_MT32_ROM) {
            val kind = mt32PickerKind
            mt32PickerKind = null
            val uri = data?.data
            if (resultCode == RESULT_OK && kind != null && uri != null) {
                soundFontImportInProgress = true
                Thread({
                    try {
                        val input = contentResolver.openInputStream(uri)
                            ?: throw IOException("Could not open the selected file.")
                        val originalName = contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        } ?: kind.fileName
                        mt32Roms.select(kind, input, originalName)
                        runOnUiThread {
                            soundFontImportInProgress = false
                            if (!isFinishing && !isDestroyed) {
                                AlertDialog.Builder(this).setMessage(
                                    "ROM selected and identified. " +
                                        if (mt32Roms.pair() == null) "Choose the matching other ROM under Settings > MT-32 ROM settings."
                                        else "The selected control and PCM ROMs are a matching pair."
                                ).setPositiveButton("OK", null).show()
                            }
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            soundFontImportInProgress = false
                            if (!isFinishing && !isDestroyed) showError("Could not select MT-32 ROM", error)
                        }
                    }
                }, "dos4all-mt32-rom").start()
            }
            return
        }
        if (requestCode == REQUEST_SOUNDFONT) {
            val id = soundFontPickerGameId
            soundFontPickerGameId = null
            val uri = data?.data
            if (resultCode == RESULT_OK && id != null && uri != null) {
                soundFontImportInProgress = true
                Thread({
                    try {
                        val name = displayName(uri)
                        val input = contentResolver.openInputStream(uri)
                            ?: throw IOException("Could not open the selected file.")
                        soundFonts.select(id, name, input)
                        runOnUiThread {
                            soundFontImportInProgress = false
                            if (!isFinishing && !isDestroyed) {
                                AlertDialog.Builder(this).setMessage("Selected SoundFont: $name")
                                    .setPositiveButton("OK", null).show()
                            }
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            soundFontImportInProgress = false
                            if (!isFinishing && !isDestroyed) showError("Could not select SoundFont", error)
                        }
                    }
                }, "dos4all-soundfont").start()
            }
            return
        }
        if (requestCode == REQUEST_EXODOS_FAILURE_LOG) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null) {
                try {
                    val source = File(filesDir, ExoDosFailureLog.FILE_NAME)
                    contentResolver.openOutputStream(uri)?.use { output ->
                        source.inputStream().use { input -> input.copyTo(output) }
                    } ?: throw IOException("Could not open the selected export destination.")
                    AlertDialog.Builder(this)
                        .setMessage("Exported ${ExoDosFailureLog.count(filesDir)} eXoDOS failure records.")
                        .setPositiveButton("OK", null)
                        .show()
                } catch (error: Exception) {
                    showError("Could not export eXoDOS failure log", error)
                }
            }
            return
        }
        if (requestCode != REQUEST_IMPORT || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        importBundle(uri)
    }

    private fun soundFontImportBusy(): Boolean {
        if (!soundFontImportInProgress) return false
        AlertDialog.Builder(this).setMessage("The selected MIDI file is still being copied. Please wait.")
            .setPositiveButton("OK", null).show()
        return true
    }

    private fun importBundle(uri: Uri) {
        importMessage?.text = "Importing bundle…"
        Thread({
            try {
                val title = displayName(uri)
                val input = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Could not open the selected file")
                BundleImporter(bundleDirectory, library).import(input, title) { warning ->
                    approveLargeDownload(title, warning) { activityDestroyed }
                }
                runOnUiThread {
                    importMessage?.text = "Bundle imported and ready to play."
                    refreshLibrary()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    importMessage?.text = "The bundle could not be imported."
                    showError("Import failed", e)
                }
            }
        }, "dos4all-import").start()
    }

    private fun displayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return cursor.getString(index)
            }
        }
        return "DOS game.jsdos"
    }

    private fun showError(title: String, error: Exception) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(error.message ?: error.javaClass.simpleName)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun applyImmersiveMode(enabled: Boolean) {
        window.setFlags(
            if (enabled) WindowManager.LayoutParams.FLAG_FULLSCREEN else 0,
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        )
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (enabled) {
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        } else {
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
        ViewCompat.requestApplyInsets(root)
    }

    override fun onBackPressed() {
        if (exoDetailPage != null) {
            closeExoDosDetail()
        } else if (defaultGamepadSettingsOpen) {
            returnToLibrary()
        } else if (isPlaying()) {
            player.evaluateJavascript("window.Dos4AllPlayer && window.Dos4AllPlayer.handleBack()", null)
        } else {
            super.onBackPressed()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val controller = event.isFromSource(InputDevice.SOURCE_GAMEPAD) ||
            event.isFromSource(InputDevice.SOURCE_DPAD) ||
            event.isFromSource(InputDevice.SOURCE_JOYSTICK)
        if ((isPlaying() || defaultGamepadSettingsOpen) && controller && event.keyCode in GAMEPAD_KEYS &&
            (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP)
        ) {
            if (event.repeatCount == 0) {
                player.evaluateJavascript(
                    "window.Dos4AllPlayer?.gamepadButton(${event.deviceId}," +
                        "${event.keyCode},${event.action == KeyEvent.ACTION_DOWN})",
                    null
                )
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if ((isPlaying() || defaultGamepadSettingsOpen) && event.isFromSource(InputDevice.SOURCE_JOYSTICK) &&
            event.actionMasked == MotionEvent.ACTION_MOVE
        ) {
            val axes = listOf(
                MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_HAT_X,
                MotionEvent.AXIS_HAT_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ
            ).map { axis -> event.getAxisValue(axis).takeIf(Float::isFinite) ?: 0f } +
                listOf(
                    maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)),
                    maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))
                ).map { it.takeIf(Float::isFinite) ?: 0f }
            player.evaluateJavascript(
                "window.Dos4AllPlayer?.gamepadAxes(${event.deviceId},${axes.joinToString(",")})",
                null
            )
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onInputDeviceAdded(deviceId: Int) = Unit

    override fun onInputDeviceRemoved(deviceId: Int) = releaseGamepad(deviceId)

    override fun onInputDeviceChanged(deviceId: Int) = releaseGamepad(deviceId)

    private fun releaseGamepad(deviceId: Int) {
        if (isPlaying() && ::player.isInitialized) {
            player.evaluateJavascript("window.Dos4AllPlayer?.releaseGamepad($deviceId)", null)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus && isPlaying() && ::player.isInitialized) {
            player.evaluateJavascript("window.Dos4AllPlayer?.releaseGamepad()", null)
        }
    }

    override fun onPause() {
        activityResumed = false
        if (isPlaying() && ::player.isInitialized) {
            player.evaluateJavascript("window.Dos4AllPlayer && window.Dos4AllPlayer.flushSaves()", null)
            player.evaluateJavascript("window.Dos4AllPlayer && window.Dos4AllPlayer.setPaused(true)", null)
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        activityResumed = true
        pendingDownloadError?.let { (title, error) ->
            pendingDownloadError = null
            showError(title, error)
        }
        pendingSaveFailure?.let { message ->
            pendingSaveFailure = null
            showError("Could not save game files", IllegalStateException(message))
        }
        if (isPlaying() && ::player.isInitialized) {
            player.evaluateJavascript("window.Dos4AllPlayer && window.Dos4AllPlayer.setPaused(false)", null)
        }
    }

    private fun isPlaying(): Boolean = activeGame != null || activeHostedGame || activeInstalled != null

    private fun activeLibraryGameId(): String? =
        activeGame?.id ?: activeInstalled?.id ?: activeProviderSession?.id

    private fun updatePlayerLibraryState() {
        val id = activeLibraryGameId() ?: return
        try {
            val favorite = id in activityState.snapshot().favoriteIds
            val installed = activeGame != null ||
                installedGames.find(id)?.let(installedInstaller::isComplete) == true
            player.evaluateJavascript(
                "window.Dos4AllPlayer?.setLibraryState(${JSONObject.quote(id)}," +
                    "$favorite,$installed,${savingGameId == id})", null
            )
        } catch (error: Exception) {
            player.evaluateJavascript(
                "window.Dos4AllPlayer?.libraryStateFailed(${JSONObject.quote(id)})", null
            )
            showError("Could not read game library state", error)
        }
    }

    private inner class PlayerBridge {
        @JavascriptInterface
        fun openSettings() {
            runOnUiThread { if (isPlaying()) showSettings(forPlayer = true) }
        }

        @JavascriptInterface
        fun getGameCompatibility(gameId: String): String {
            if (!gameId.startsWith("exodos:")) return "unknown"
            return gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(gameId), null)
                ?: "unknown"
        }

        @JavascriptInterface
        fun setGameCompatibility(gameId: String, value: String) {
            runOnUiThread {
                if (gameId != activeLibraryGameId() || !gameId.startsWith("exodos:")) return@runOnUiThread
                val selected = when (value) {
                    "unknown" -> GameCompatibility.UNKNOWN
                    "working" -> GameCompatibility.WORKING
                    "not-working" -> GameCompatibility.NOT_WORKING
                    else -> return@runOnUiThread
                }
                if (!saveGameCompatibility(gameId, selected)) {
                    val savedValue = gameCompatibilityPreferences
                        .getString(gameCompatibilityPreferenceKey(gameId), null) ?: "unknown"
                    player.evaluateJavascript(
                        "window.Dos4AllPlayer?.updateGameCompatibility(${JSONObject.quote(savedValue)})",
                        null
                    )
                }
            }
        }

        @JavascriptInterface
        fun reportExoDosFailure(gameId: String, title: String, stage: String, message: String) {
            runOnUiThread {
                if (!gameId.startsWith("exodos:") || gameId != activeLibraryGameId()) return@runOnUiThread
                val error = IllegalStateException(message.ifBlank { "The emulator could not start this game." })
                val confirmedStartupFailure = stage == "emulator-init" || stage == "bundle-init"
                val unsupported = ExoDosFailureLog.isUnsupportedConfiguration(error)
                try {
                    ExoDosFailureLog.record(
                        filesDir, gameId, title, stage, error,
                        autoMarkedNotWorking = confirmedStartupFailure || unsupported,
                        classification = if (confirmedStartupFailure) "emulator-start-failure"
                            else if (unsupported) "unsupported-configuration" else "player-launch-failure"
                    )
                } catch (logError: Exception) {
                    android.util.Log.e("Dos4AllDiagnostics", "Could not record player failure for $gameId", logError)
                }
                if (confirmedStartupFailure || unsupported) {
                    saveGameCompatibility(gameId, GameCompatibility.NOT_WORKING)
                }
            }
        }

        @JavascriptInterface
        fun requestLibraryState(gameId: String) {
            runOnUiThread {
                if (gameId == activeLibraryGameId()) updatePlayerLibraryState()
            }
        }

        @JavascriptInterface
        fun toggleFavorite(gameId: String) {
            runOnUiThread {
                if (gameId != activeLibraryGameId()) return@runOnUiThread
                try {
                    activityState.toggleFavorite(gameId)
                    refreshLibrary()
                    updatePlayerLibraryState()
                } catch (error: Exception) {
                    showError("Could not update favorite", error)
                    updatePlayerLibraryState()
                }
            }
        }

        @JavascriptInterface
        fun saveToLibrary(gameId: String) {
            runOnUiThread {
                if (gameId != activeLibraryGameId()) return@runOnUiThread
                val session = activeProviderSession ?: return@runOnUiThread
                installProviderGame(session.id, session.title, session.sourceLabel) { _, _, _ ->
                    ProviderInstallPackage(session.bundle, session.dosboxConf, session.hasSelectedBank)
                }
            }
        }

        @JavascriptInterface
        fun importBundle() {
            runOnUiThread { openBundlePicker() }
        }

        @JavascriptInterface
        fun returnToLibrary() {
            runOnUiThread { this@MainActivity.returnToLibrary() }
        }

        @JavascriptInterface
        fun reportSaveFailure(message: String) {
            val detail = message.ifBlank { "The game files could not be saved." }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (activityResumed) showError("Could not save game files", IllegalStateException(detail))
                else pendingSaveFailure = detail
            }
        }
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            setTypeface(android.graphics.Typeface.MONOSPACE, if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }

    private fun button(label: String, primary: Boolean = false) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        typeface = android.graphics.Typeface.MONOSPACE
        setPadding(dp(10), 0, dp(10), 0)
        setTextColor(android.content.res.ColorStateList(
            arrayOf(
                intArrayOf(-android.R.attr.state_enabled),
                intArrayOf(android.R.attr.state_focused),
                intArrayOf(android.R.attr.state_pressed),
                intArrayOf()
            ),
            intArrayOf(0xFF9CA8B7.toInt(), 0xFFF4F6FA.toInt(), 0xFFF4F6FA.toInt(),
                if (primary) 0xFF1A1A1A.toInt() else 0xFFF4F6FA.toInt())
        ))
        backgroundTintList = null
        fun surface(fill: Int, stroke: Int) = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(3).toFloat()
            setStroke(dp(2), stroke)
        }
        background = StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled),
                surface(0xFF27313E.toInt(), 0xFF35404D.toInt()))
            addState(intArrayOf(android.R.attr.state_focused),
                surface(0xFF253D54.toInt(), 0xFFFFC857.toInt()))
            addState(intArrayOf(android.R.attr.state_pressed),
                surface(0xFF3A5269.toInt(), 0xFFFFC857.toInt()))
            addState(intArrayOf(android.R.attr.state_selected),
                surface(0xFF254940.toInt(), 0xFF75D6C1.toInt()))
            addState(intArrayOf(),
                surface(if (primary) 0xFFFFC857.toInt() else 0xFF172438.toInt(),
                    if (primary) 0xFFFFC857.toInt() else 0xFF3A5269.toInt()))
        }
        minHeight = dp(48)
        minimumHeight = dp(48)
        minWidth = 0
        minimumWidth = 0
    }

    private fun margin(top: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, dp(top), 0, dp(bottom))
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private var soundFontImportInProgress = false
        private val GAMEPAD_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_C, KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_Z,
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L2,
            KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR,
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_MODE
        )
        private const val REQUEST_IMPORT = 41
        private const val REQUEST_SOUNDFONT = 42
        private const val REQUEST_MT32_ROM = 43
        private const val REQUEST_EXODOS_FAILURE_LOG = 44
        private const val ARCHIVE_PAGE_SIZE = 100
        private const val TIMING_TAG = "Dos4AllTiming"
        private const val PREFERENCES = "dos4all-online"
        private const val GAME_COMPATIBILITY_PREFERENCES = "dos4all-game-compatibility"
        private const val ONLINE_NOTICE_ACCEPTED = "classic-online-notice-accepted"
    }

    private data class PendingThumbnail(val url: String, val retriesRemaining: Int = 1)
    private data class PendingInstalledArtwork(val game: InstalledGame)

    private fun formatCount(value: Long): String =
        "%,d".format(java.util.Locale.US, value)

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KiB"
        else -> "${bytes / (1024 * 1024)} MiB"
    }

    private fun formatTransfer(loaded: Long, total: Long): String {
        fun size(bytes: Long) = when {
            bytes >= 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
            bytes >= 1024 -> "${bytes / 1024} KB"
            else -> "$bytes B"
        }
        return if (total > 0) "${size(loaded)} of ${size(total)}" else "${size(loaded)} received"
    }

}
