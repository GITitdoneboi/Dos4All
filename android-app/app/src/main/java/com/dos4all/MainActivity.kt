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
import android.widget.Toast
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
    private var mt32PairSetupInProgress = false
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
    private lateinit var localDetails: LinearLayout
    private var dosCatalogueCount: TextView? = null
    private var dosCatalogueTitle: TextView? = null
    private var dosTableHeader: View? = null
    private var dosCatalogueArrows: View? = null
    private var dosGridView = false
    private var dosCatalogSource = "EXODOS"
    private enum class DosCatalogueSort(val label: String) {
        RANDOM("Random"),
        NAME("Name"),
        SIZE("Size"),
        YEAR("Year")
    }
    private var dosCatalogueSort = DosCatalogueSort.RANDOM
    private enum class DosCatalogueFilter(val label: String) { ALL("All games"), WORKING("Working"), NOT_WORKING("Not working"), UNKNOWN("Unknown status"), FAVOURITES("Favourites") }
    private data class ExoCataloguePreparationKey(
        val indexIdentity: Int,
        val query: String,
        val filter: DosCatalogueFilter,
        val minimumYear: Int?,
        val maximumYear: Int?,
        val genre: String?,
        val publisher: String?,
        val sort: DosCatalogueSort,
        val favoriteIds: Set<String>,
        val compatibilityValues: Map<String, String>,
        val genres: Map<String, String>,
        val publishers: Map<String, String>
    )
    private data class ClassicCataloguePreparationKey(
        val indexIdentity: Int,
        val query: String,
        val filter: DosCatalogueFilter,
        val minimumYear: Int?,
        val maximumYear: Int?,
        val sort: DosCatalogueSort,
        val favoriteIds: Set<String>,
        val compatibilityValues: Map<String, String>
    )
    private val exoCatalogueExecutor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "dos4all-exodos-filter").apply { isDaemon = true }
    }
    private var preparedExoCatalogueKey: ExoCataloguePreparationKey? = null
    private var preparedExoCatalogueEntries: List<ExoDosEntry> = emptyList()
    private var pendingExoCatalogueKey: ExoCataloguePreparationKey? = null
    private var exoCataloguePreparationGeneration = 0
    private var preparedClassicCatalogueKey: ClassicCataloguePreparationKey? = null
    private var preparedClassicCatalogueGames: List<ClassicDosGame> = emptyList()
    private var pendingClassicCatalogueKey: ClassicCataloguePreparationKey? = null
    private var classicCataloguePreparationGeneration = 0
    private var dosCatalogueFilter = DosCatalogueFilter.ALL
    private var dosCatalogueMinimumYear: Int? = null
    private var dosCatalogueMaximumYear: Int? = null
    private var dosCatalogueGenre: String? = null
    private var dosCataloguePublisher: String? = null
    private var exoGenreById: Map<String, String> = emptyMap()
    private var exoPublisherById: Map<String, String> = emptyMap()
    private var exoGenreIndexLoaded = false
    private var exoGenreIndexLoading = false
    private var dosLauncherDialogOpen = false
    private val dosRandomOrderIds = mutableMapOf<String, List<String>>()
    private var dosAllGameIds: List<String> = emptyList()
    private var dosVisibleGameIds: List<String> = emptyList()
    private lateinit var localViewToggle: Button
    private var localListView = false
    private var selectedLocalGameId: String? = null
    private var selectedClassicGameId: String? = null
    private var selectedExoDosId: String? = null
    @Volatile private var exoDetailsRequestGeneration = 0
    private var retroUserSelectedGame = false
    private var initialDosCatalogueSelectionPending = true;
    private var dosInitialGameFocusPending = true
    private var retroExoShown = 60
    private var retroClassicShown = 60
    private lateinit var retroShell: LinearLayout
    private lateinit var legacyHome: View
    private lateinit var localGamesScroll: ScrollView
    private val retroNavButtons = linkedMapOf<String, LinearLayout>()
    private var retroActiveNavigation = "Games"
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
    private val dosCatalogueNavigationHandler = Handler(Looper.getMainLooper())
    private var dosCatalogueNavigationDetailsRunnable: Runnable? = null
    private var dosCatalogueNavigationScrollRunnable: Runnable? = null
    private var dosCatalogueNavigationScrollTargetY: Int? = null
    private var dosCatalogueNavigationScrollLastFrameMs = 0L
    private val classicSearchRefresh = Runnable { showClassicGames() }
    private val librarySearchRefresh = Runnable { refreshLibrary() }
    private var thumbnailScanScheduled = false
    private val activeArtworkTargets = LinkedHashMap<ImageView, View?>()
    private val classicCatalogRequestGate = ProviderRequestGate()
    // Shared workers let every catalogue use spare capacity while preserving queue priority.
    private val artworkExecutor = PriorityArtworkExecutor(7)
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

    private enum class LauncherTheme(val label: String) {
        ORIGINAL("Original Dos4All"),
        CLASSIC_DOS_BLUE("Classic DOS Blue"),
        AMBER_CRT("Amber CRT"),
        DOS_GAME_LAUNCHER("DOS Game Launcher")
    }

    private enum class LauncherFont(val label: String) {
        SYSTEM("System UI"),
        MONOSPACE("Android Monospace"),
        DOS_BITMAP("DOS Bitmap · Spleen 8×16")
    }

    private data class LauncherPalette(
        val background: Int,
        val panel: Int,
        val card: Int,
        val field: Int,
        val button: Int,
        val border: Int,
        val accent: Int,
        val text: Int,
        val muted: Int,
        val selected: Int,
        val green: Int,
        val amber: Int,
        val red: Int
    )

    private data class OriginalLauncherStyle(
        val background: android.graphics.drawable.Drawable?,
        val textColors: android.content.res.ColorStateList?,
        val hintColors: android.content.res.ColorStateList?,
        val typeface: android.graphics.Typeface?,
        val textSizeSp: Float
    )

    private val launcherThemePreferences by lazy(LazyThreadSafetyMode.NONE) {
        getSharedPreferences("launcher_appearance", MODE_PRIVATE)
    }
    private val dosBitmapTypeface by lazy(LazyThreadSafetyMode.NONE) {
        android.graphics.Typeface.createFromAsset(assets, "fonts/spleen-8x16.otf")
    }
    private fun selectedLauncherFont(): LauncherFont =
        launcherThemePreferences.getString("font", LauncherFont.SYSTEM.name)
            ?.let { name -> LauncherFont.entries.firstOrNull { it.name == name } }
            ?: LauncherFont.SYSTEM

    private val originalLauncherStyles = java.util.WeakHashMap<View, OriginalLauncherStyle>()

    private fun selectedLauncherTheme(): LauncherTheme =
        launcherThemePreferences.getString("theme", LauncherTheme.CLASSIC_DOS_BLUE.name)
            ?.let { name -> LauncherTheme.entries.firstOrNull { it.name == name } }
            ?: LauncherTheme.CLASSIC_DOS_BLUE

    private fun launcherPalette(theme: LauncherTheme = selectedLauncherTheme()): LauncherPalette =
        when (theme) {
            LauncherTheme.ORIGINAL -> LauncherPalette(
                0xFF0B1220.toInt(), 0xFF14243A.toInt(), 0xFF1C232D.toInt(), 0xFF1C232D.toInt(),
                0xFF26364C.toInt(), 0xFF31435A.toInt(), 0xFF75D6C1.toInt(), 0xFFF4F6FA.toInt(),
                0xFFAAB3C1.toInt(), 0xFF1E4772.toInt(), 0xFF75D6C1.toInt(), 0xFFFFC857.toInt(),
                0xFFFF8A80.toInt()
            )
            LauncherTheme.CLASSIC_DOS_BLUE -> LauncherPalette(
                0xFF020719.toInt(), 0xFF06102B.toInt(), 0xFF030B20.toInt(), 0xFF030A1E.toInt(),
                0xFF0A1A48.toInt(), 0xFF244BFF.toInt(), 0xFF16DDEB.toInt(), 0xFFF5F7FF.toInt(),
                0xFFADBBD6.toInt(), 0xFF102FC2.toInt(), 0xFF3FEA35.toInt(), 0xFFFFD928.toInt(),
                0xFFFF514F.toInt()
            )
            LauncherTheme.AMBER_CRT -> LauncherPalette(
                0xFF100B04.toInt(), 0xFF1D1408.toInt(), 0xFF170F05.toInt(), 0xFF120C03.toInt(),
                0xFF30200A.toInt(), 0xFF98651A.toInt(), 0xFFFFBE45.toInt(), 0xFFFFE8C2.toInt(),
                0xFFC8A97B.toInt(), 0xFF50320A.toInt(), 0xFF80DB62.toInt(), 0xFFFFC044.toInt(),
                0xFFFF6B58.toInt()
            )
            LauncherTheme.DOS_GAME_LAUNCHER -> LauncherPalette(
                0xFF000012.toInt(), 0xFF000724.toInt(), 0xFF00051D.toInt(), 0xFF00051D.toInt(),
                0xFF000A32.toInt(), 0xFF304BFF.toInt(), 0xFF10DDE8.toInt(), 0xFFF6F6FF.toInt(),
                0xFFCBD3E8.toInt(), 0xFF142EDB.toInt(), 0xFF36EF19.toInt(), 0xFFFFE31B.toInt(),
                0xFFFF4542.toInt()
            )
        }

    private fun showLauncherThemePicker() {
        val themes = LauncherTheme.entries.toTypedArray()
        val selected = selectedLauncherTheme()
        dosAlertDialogBuilder()
            .setTitle("Launcher Theme")
            .setSingleChoiceItems(themes.map { it.label }.toTypedArray(), themes.indexOf(selected)) { dialog, which ->
                val chosen = themes[which]
                launcherThemePreferences.edit().putString("theme", chosen.name).apply()
                if (chosen == LauncherTheme.DOS_GAME_LAUNCHER &&
                    selectedLauncherFont() == LauncherFont.SYSTEM) {
                    launcherThemePreferences.edit().putString("font", LauncherFont.DOS_BITMAP.name).apply()
                }
                rebuildLauncherHome()
                if (playerReady) applyPlayerOverlayTheme()
                dialog.dismiss()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun usesDosGameLauncher(): Boolean =
        selectedLauncherTheme() == LauncherTheme.DOS_GAME_LAUNCHER

    /** All catalogue, settings and confirmation menus share one DOS dialog theme. */
    private fun dosDialogContext(): android.content.Context = if (usesDosGameLauncher()) {
        android.view.ContextThemeWrapper(this, R.style.DosDialogTheme)
    } else this

    private fun dosAlertDialogBuilder(): AlertDialog.Builder = if (usesDosGameLauncher()) {
        AlertDialog.Builder(this, R.style.DosDialogTheme)
    } else {
        AlertDialog.Builder(this)
    }

    /** Shared recessed, segmented download meter used by every native loading and install surface. */
    private fun dosLoadingProgressBar(): ProgressBar {
        if (!usesDosGameLauncher()) {
            return ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        }
        val track = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            setColor(0xFF080F1B.toInt())
            setStroke(dp(2), 0xFF3D586F.toInt())
            cornerRadius = 0f
        }
        val fill = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xFF1769B2.toInt(), 0xFF248ED0.toInt(), 0xFF36C9BD.toInt(), 0xFF9BE8A4.toInt())
        ).apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 0f
        }
        // Match player.css: repeating-linear-gradient(90deg, rgba(4,20,32,.22) 0 3px, transparent 3px 12px).
        val segmentWidth = dp(12).coerceAtLeast(12)
        val segmentHeight = dp(1).coerceAtLeast(1)
        val segmentBitmap = android.graphics.Bitmap.createBitmap(
            segmentWidth, segmentHeight, android.graphics.Bitmap.Config.ARGB_8888
        ).apply {
            android.graphics.Canvas(this).drawRect(
                0f, 0f, dp(3).toFloat(), segmentHeight.toFloat(),
                android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0x38041420 }
            )
        }
        fun segmented(drawable: android.graphics.drawable.Drawable): android.graphics.drawable.Drawable {
            val stripes = android.graphics.drawable.BitmapDrawable(resources, segmentBitmap).apply {
                tileModeX = android.graphics.Shader.TileMode.REPEAT
                tileModeY = android.graphics.Shader.TileMode.CLAMP
                gravity = android.view.Gravity.FILL
                setTargetDensity(resources.displayMetrics)
            }
            return android.graphics.drawable.LayerDrawable(arrayOf(drawable, stripes))
        }
        fun layers(level: Int? = null): android.graphics.drawable.LayerDrawable {
            val fillCopy = fill.constantState?.newDrawable(resources)?.mutate() ?: fill
            val clipped = android.graphics.drawable.ClipDrawable(
                segmented(fillCopy), android.view.Gravity.LEFT,
                android.graphics.drawable.ClipDrawable.HORIZONTAL
            ).apply { if (level != null) setLevel(level) }
            val trackCopy = track.constantState?.newDrawable(resources)?.mutate() ?: track
            return android.graphics.drawable.LayerDrawable(arrayOf(trackCopy, clipped)).apply {
                setId(0, android.R.id.background)
                setId(1, android.R.id.progress)
                setLayerInset(1, dp(4), dp(4), dp(4), dp(4))
            }
        }
        val indeterminate = android.graphics.drawable.AnimationDrawable().apply {
            isOneShot = false
            // Animate the exposed length while preserving the exact same gradient and segment texture.
            listOf(2200, 3600, 5200, 7000, 8800, 7000, 5200, 3600).forEach { level ->
                addFrame(layers(level), 90)
            }
        }
        return ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            tag = "dos-loading-progress"
            progressDrawable = layers()
            indeterminateDrawable = indeterminate
            indeterminateTintList = null
            progressTintList = null
            minimumHeight = dp(18)
        }
    }
    private fun rebuildLauncherHome() {
        if (!::root.isInitialized || !::player.isInitialized) return
        (home.parent as? ViewGroup)?.removeView(home)
        originalLauncherStyles.clear()
        home = if (usesDosGameLauncher()) buildHome() else buildLegacyHome()
        root.addView(home, 0, FrameLayout.LayoutParams(-1, -1))
        applyLauncherTheme(home)
        refreshLibrary()
        if (usesDosGameLauncher() && dosCatalogSource == "EXODOS" && exoIndex == null) searchExoDos()
    }

    private fun showDosSearchDialog() {
        val field = EditText(this).apply {
            setText(libraryQuery.text)
            hint = "Search games..."
            isSingleLine = true
            textSize = 16f
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
            setTextColor(0xFFF4F6FF.toInt())
            setHintTextColor(0xFF9BAAC7.toInt())
            background = retroSurface(0xFF020719.toInt(), 0xFF4258FF.toInt(), 2)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val dialog = dosAlertDialogBuilder()
            .setTitle("Search Game Catalogue")
            .setView(field)
            .setPositiveButton("Search") { _, _ ->
                libraryQuery.setText(field.text)
                refreshLibrary()
            }
            .setNeutralButton("Clear Search") { _, _ ->
                libraryQuery.text.clear()
                refreshLibrary()
            }
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnShowListener {
            field.requestFocus()
            dialog.window?.setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            )
        }
        dialog.show()
    }

    private fun showDosHelp() {
        dosAlertDialogBuilder()
            .setTitle("DOS Game Launcher")
            .setMessage(
                "Select a game from the catalogue to view its artwork and details. " +
                "Use Play, Install, Details, and Compatibility for the selected game, and Search to find a title. " +
                "Controller: D-pad browse; A Play; B Search; X Sort/Filter; Y Favourite; L1/R1 switch list and grid; " +
                "Select opens Catalogue and Start opens Settings. " +
                "The command bar and footer are also touch controls."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showDosSortPicker() {
        dosAlertDialogBuilder()
            .setTitle("Sort & Filter Catalogue")
            .setItems(arrayOf("Sort by: " + dosCatalogueSort.label, "Filter games" +
                filterSummary())) { _, action ->
                if (action == 0) {
                    val options = arrayOf("Random", "Name (A-Z)", "Size (Largest first)", "Year (Newest first)")
                    dosAlertDialogBuilder()
                        .setTitle("Sort games")
                        .setSingleChoiceItems(options, dosCatalogueSort.ordinal) { dialog, which ->
                            dosCatalogueSort = DosCatalogueSort.entries[which]
                            if (dosCatalogueSort == DosCatalogueSort.RANDOM) {
                                synchronized(dosRandomOrderIds) { dosRandomOrderIds.remove(dosCatalogSource) }
                                when (dosCatalogSource) {
                                    "EXODOS" -> {
                                        preparedExoCatalogueKey = null
                                        pendingExoCatalogueKey = null
                                        exoCataloguePreparationGeneration++
                                    }
                                    "RGB" -> {
                                        preparedClassicCatalogueKey = null
                                        pendingClassicCatalogueKey = null
                                        classicCataloguePreparationGeneration++
                                        retroClassicShown = 60
                                    }
                                }
                            }
                            refreshLibrary()
                            dialog.dismiss()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    showDosFilterPicker()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun filterSummary(): String {
        val parts = mutableListOf<String>()
        if (dosCatalogueFilter != DosCatalogueFilter.ALL) parts += dosCatalogueFilter.label
        dosCatalogueGenre?.let { parts += it }
        dosCataloguePublisher?.let { parts += it }
        if (dosCatalogueMinimumYear != null || dosCatalogueMaximumYear != null) {
            parts += (dosCatalogueMinimumYear?.toString() ?: "Any") + "-" +
                (dosCatalogueMaximumYear?.toString() ?: "Any")
        }
        return if (parts.isEmpty()) "(All games)" else "(" + parts.joinToString(", ") + ")"
    }

    private fun showDosFilterPicker() {
        if (dosCatalogSource == "EXODOS" && !exoGenreIndexLoaded) {
            if (exoGenreIndexLoading) {
                Toast.makeText(this, "Genre metadata is still loading.", Toast.LENGTH_SHORT).show()
                return
            }
            exoGenreIndexLoading = true
            val loadingStatus = text("Reading eXoDOS publisher and genre metadata...", 13f, 0xFFD4DAE3.toInt())
            val loadingBar = dosLoadingProgressBar().apply { isIndeterminate = true }
            val loadingContent = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(12), dp(20), dp(6))
                addView(loadingStatus)
                addView(loadingBar, margin(top = 12))
            }
            val progress = dosAlertDialogBuilder()
                .setTitle("Loading catalogue metadata")
                .setView(loadingContent)
                .setCancelable(false)
                .create()
            progress.show()
            styleDosAnsiDialogButtons(progress, null, null, null)
            exoCatalogueExecutor.execute {
                var loadedGenres: Map<String, String> = emptyMap()
                var loadedPublishers: Map<String, String> = emptyMap()
                var failure: String? = null
                try {
                    val entries = exoIndex?.entries.orEmpty()
                    val detailsByFile = exoProvider.fetchDetailsIndex()
                    val genres = mutableMapOf<String, String>()
                    val publishers = mutableMapOf<String, String>()
                    entries.forEach { entry ->
                        val key = entry.fileName.substringAfterLast('/').removeSuffix(".zip").lowercase()
                        val details = detailsByFile[key] ?: return@forEach
                        details.genre?.trim()?.takeIf { it.isNotEmpty() }?.let { genres[entry.id] = it }
                        details.publisher?.trim()?.takeIf { it.isNotEmpty() }?.let { publishers[entry.id] = it }
                    }
                    loadedGenres = genres.toMap()
                    loadedPublishers = publishers.toMap()
                    Log.i("Dos4AllPerf", "eXoDOS metadata index entries=${entries.size} genres=${loadedGenres.size} publishers=${loadedPublishers.size} off-main")
                } catch (error: Exception) {
                    failure = error.message ?: "Could not load eXoDOS publisher and genre metadata."
                }
                runOnUiThread {
                    exoGenreIndexLoading = false
                    if (isFinishing || isDestroyed) {
                        progress.dismiss()
                        return@runOnUiThread
                    }
                    progress.dismiss()
                    if (failure == null) {
                        exoGenreById = loadedGenres
                        exoPublisherById = loadedPublishers
                        exoGenreIndexLoaded = true
                        showDosFilterPicker()
                    } else {
                        Toast.makeText(this, failure, Toast.LENGTH_LONG).show()
                        showDosFilterPicker(showGenreUnavailable = true)
                    }
                }
            }
            return
        }
        showDosFilterPicker(showGenreUnavailable = false)
    }

    private fun showDosFilterPicker(showGenreUnavailable: Boolean) {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), dp(4))
        }
        fun addLabel(value: String) {
            content.addView(TextView(this).apply {
                text = value
                textSize = 13f
                setTextColor(launcherPalette().muted)
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
                setPadding(0, dp(7), 0, dp(4))
            })
        }
        fun makeSpinner(values: List<String>, selected: Int, enabled: Boolean = true): android.widget.Spinner {
            return android.widget.Spinner(this).apply {
                adapter = android.widget.ArrayAdapter(
                    dosDialogContext(), android.R.layout.simple_spinner_dropdown_item, values
                )
                setSelection(selected.coerceIn(0, values.lastIndex))
                isEnabled = enabled
            }
        }

        addLabel("GENRE")
        val genres = (listOf("Any genre") +
            DosGenreTags.options(exoGenreById.values))
        val genreSelection = dosCatalogueGenre?.let { value -> genres.indexOfFirst { it.equals(value, true) } }
            ?.takeIf { it >= 0 } ?: 0
        val genreSpinner = makeSpinner(
            if (dosCatalogSource == "EXODOS" && !showGenreUnavailable) genres
            else listOf(if (dosCatalogSource == "EXODOS") "Genre data unavailable" else "Genre filter: eXoDOS only"),
            genreSelection,
            dosCatalogSource == "EXODOS" && !showGenreUnavailable && genres.size > 1
        )
        content.addView(genreSpinner, LinearLayout.LayoutParams(-1, dp(44)))

        addLabel("PUBLISHER")
        val publishers = listOf("Any publisher") + DosPublisherTags.options(exoPublisherById.values)
        val publisherSelection = dosCataloguePublisher?.let { value ->
            publishers.indexOfFirst { it.equals(value, true) }
        }?.takeIf { it >= 0 } ?: 0
        val publisherSpinner = makeSpinner(
            if (dosCatalogSource == "EXODOS" && !showGenreUnavailable) publishers
            else listOf(if (dosCatalogSource == "EXODOS") "Publisher data unavailable" else "Publisher filter: eXoDOS only"),
            publisherSelection,
            dosCatalogSource == "EXODOS" && !showGenreUnavailable && publishers.size > 1
        )
        content.addView(publisherSpinner, LinearLayout.LayoutParams(-1, dp(44)))

        addLabel("YEAR RANGE")
        val years = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun yearInput(hintText: String, value: Int?): EditText = EditText(this).apply {
            hint = hintText
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            textSize = 15f
            setTextColor(launcherPalette().text)
            setHintTextColor(launcherPalette().muted)
            background = retroSurface(launcherPalette().field, launcherPalette().border, 0)
            setPadding(dp(10), 0, dp(10), 0)
            value?.let { setText(it.toString()) }
        }
        val minimumYear = yearInput("From", dosCatalogueMinimumYear)
        val maximumYear = yearInput("To", dosCatalogueMaximumYear)
        years.addView(minimumYear, LinearLayout.LayoutParams(0, dp(44), 1f))
        years.addView(View(this), LinearLayout.LayoutParams(dp(10), 1))
        years.addView(maximumYear, LinearLayout.LayoutParams(0, dp(44), 1f))
        content.addView(years)

        addLabel("COMPATIBILITY")
        val compatibilityOptions = listOf("All statuses", "Working", "Not working", "Unknown", "Favourites")
        val compatibilitySpinner = makeSpinner(compatibilityOptions, dosCatalogueFilter.ordinal)
        content.addView(compatibilitySpinner, LinearLayout.LayoutParams(-1, dp(44)))

        val scroll = ScrollView(this).apply { addView(content) }
        val dialog = dosAlertDialogBuilder()
            .setTitle("Filter Catalogue")
            .setView(scroll)
            .setPositiveButton("Apply", null)
            .setNeutralButton("Clear", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val minimum = minimumYear.text.toString().trim().toIntOrNull()
                val maximum = maximumYear.text.toString().trim().toIntOrNull()
                if (minimumYear.text.isNotBlank() && minimum == null) {
                    minimumYear.error = "Enter a valid year"
                    return@setOnClickListener
                }
                if (maximumYear.text.isNotBlank() && maximum == null) {
                    maximumYear.error = "Enter a valid year"
                    return@setOnClickListener
                }
                if (minimum != null && maximum != null && minimum > maximum) {
                    maximumYear.error = "Must be on or after the start year"
                    return@setOnClickListener
                }
                dosCatalogueMinimumYear = minimum
                dosCatalogueMaximumYear = maximum
                dosCatalogueFilter = DosCatalogueFilter.entries[compatibilitySpinner.selectedItemPosition]
                dosCatalogueGenre = if (dosCatalogSource == "EXODOS" &&
                    !showGenreUnavailable && genreSpinner.isEnabled &&
                    genreSpinner.selectedItemPosition > 0) {
                    genreSpinner.selectedItem.toString()
                } else null
                dosCataloguePublisher = if (dosCatalogSource == "EXODOS" &&
                    !showGenreUnavailable && publisherSpinner.isEnabled &&
                    publisherSpinner.selectedItemPosition > 0) {
                    publisherSpinner.selectedItem.toString()
                } else null
                refreshLibrary()
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                dosCatalogueFilter = DosCatalogueFilter.ALL
                dosCatalogueMinimumYear = null
                dosCatalogueMaximumYear = null
                dosCatalogueGenre = null
                dosCataloguePublisher = null
                refreshLibrary()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun matchesDosCatalogueFilter(
        gameId: String,
        favoriteIds: Set<String>,
        year: Int?,
        genre: String? = null
    ): Boolean {
        val compatibilityMatches = when (dosCatalogueFilter) {
            DosCatalogueFilter.ALL -> true
            DosCatalogueFilter.FAVOURITES -> gameId in favoriteIds
            DosCatalogueFilter.WORKING -> GameCompatibility.fromStorage(
                gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(gameId), null)
            ) == GameCompatibility.WORKING
            DosCatalogueFilter.NOT_WORKING -> GameCompatibility.fromStorage(
                gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(gameId), null)
            ) == GameCompatibility.NOT_WORKING
            DosCatalogueFilter.UNKNOWN -> GameCompatibility.fromStorage(
                gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(gameId), null)
            ) == GameCompatibility.UNKNOWN
        }
        if (!compatibilityMatches) return false
        if (dosCatalogueMinimumYear != null || dosCatalogueMaximumYear != null) {
            if (year == null) return false
            if (dosCatalogueMinimumYear != null && year < dosCatalogueMinimumYear!!) return false
            if (dosCatalogueMaximumYear != null && year > dosCatalogueMaximumYear!!) return false
        }
        if (dosCatalogSource == "EXODOS" && dosCatalogueGenre != null &&
            !DosGenreTags.contains(genre, dosCatalogueGenre!!)) return false
        return true
    }
    private fun <T> sortDosCatalogue(
        items: List<T>,
        id: (T) -> String,
        name: (T) -> String,
        size: (T) -> Long?,
        year: (T) -> Int?,
        sortOverride: DosCatalogueSort = dosCatalogueSort,
        sourceOverride: String = dosCatalogSource
    ): List<T> {
        if (items.size < 2) return items
        return when (sortOverride) {
            DosCatalogueSort.NAME -> items.sortedBy { name(it).trim().lowercase() }
            DosCatalogueSort.SIZE -> items.sortedWith(
                compareBy<T> { size(it) == null || size(it)!! <= 0L }
                    .thenByDescending { size(it) ?: Long.MIN_VALUE }
                    .thenBy { name(it).lowercase() }
            )
            DosCatalogueSort.YEAR -> items.sortedWith(
                compareBy<T> { year(it) == null }
                    .thenByDescending { year(it) ?: Int.MIN_VALUE }
                    .thenBy { name(it).lowercase() }
            )
            DosCatalogueSort.RANDOM -> {
                val ids = items.map(id)
                val previous = synchronized(dosRandomOrderIds) {
                    dosRandomOrderIds[sourceOverride].orEmpty()
                }
                val current = ids.toSet()
                val order = previous.filter { it in current } +
                    ids.filterNot { it in previous }.shuffled()
                synchronized(dosRandomOrderIds) { dosRandomOrderIds[sourceOverride] = order }
                val positions = order.withIndex().associate { it.value to it.index }
                items.sortedBy { positions[id(it)] ?: Int.MAX_VALUE }
            }
        }
    }

    private fun yearFromGameTitle(title: String): Int? =
        Regex("(?<!\\d)(?:19|20)\\d{2}(?!\\d)")
            .findAll(title).lastOrNull()?.value?.toIntOrNull()

    private fun showDosCataloguePicker() {
        val options = arrayOf(
            "eXoDOS" + if (dosCatalogSource == "EXODOS") "  ✓" else "",
            "RGB Classic Games" + if (dosCatalogSource == "RGB") "  ✓" else "",
            "Local Installs" + if (dosCatalogSource == "LOCAL") "  ✓" else ""
        )
        dosAlertDialogBuilder()
            .setTitle("Select Catalogue")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showDosCatalog("EXODOS")
                    1 -> showDosCatalog("RGB")
                    2 -> showDosCatalog("LOCAL")
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showDosCatalog(source: String) {
        dosCatalogSource = source
        retroExoShown = 60
        retroClassicShown = 60
        selectedLocalGameId = null
        selectedClassicGameId = null
        selectedExoDosId = null
        retroUserSelectedGame = false
        when (source) {
            "EXODOS" -> if (exoIndex == null) searchExoDos() else refreshLibrary()
            "RGB" -> if (classicGames.isEmpty()) loadClassicGames() else refreshLibrary()
            else -> refreshLibrary()
        }
    }

    private fun showLauncherFontPicker() {
        val fonts = LauncherFont.entries.toTypedArray()
        val selected = selectedLauncherFont()
        dosAlertDialogBuilder()
            .setTitle("Launcher Font")
            .setSingleChoiceItems(fonts.map { it.label }.toTypedArray(), fonts.indexOf(selected)) { dialog, which ->
                val chosen = fonts[which]
                launcherThemePreferences.edit().putString("font", chosen.name).apply()
                applyLauncherTheme(home)
                dialog.dismiss()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun dosAnsiPanelDrawable(
        fill: Int = 0xFF00051D.toInt(),
        border: Int = 0xFF304BFF.toInt(),
        insetBorder: Int = 0xFF1B2EAA.toInt()
    ): android.graphics.drawable.Drawable = object : android.graphics.drawable.Drawable() {
        private val paint = android.graphics.Paint().apply {
            isAntiAlias = false
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.SQUARE
            strokeJoin = android.graphics.Paint.Join.MITER
        }

        private fun steppedPath(
            bounds: android.graphics.Rect,
            inset: Int,
            step: Int
        ): android.graphics.Path {
            val left = bounds.left.toFloat() + inset
            val top = bounds.top.toFloat() + inset
            val right = bounds.right.toFloat() - inset
            val bottom = bounds.bottom.toFloat() - inset
            val s = step.toFloat()
            return android.graphics.Path().apply {
                moveTo(left + 3f * s, top)
                lineTo(right - 3f * s, top)
                lineTo(right - 3f * s, top + s)
                lineTo(right - 2f * s, top + s)
                lineTo(right - 2f * s, top + 2f * s)
                lineTo(right - s, top + 2f * s)
                lineTo(right - s, bottom - 2f * s)
                lineTo(right - 2f * s, bottom - 2f * s)
                lineTo(right - 2f * s, bottom - s)
                lineTo(right - 3f * s, bottom - s)
                lineTo(right - 3f * s, bottom)
                lineTo(left + 3f * s, bottom)
                lineTo(left + 3f * s, bottom - s)
                lineTo(left + 2f * s, bottom - s)
                lineTo(left + 2f * s, bottom - 2f * s)
                lineTo(left + s, bottom - 2f * s)
                lineTo(left + s, top + 2f * s)
                lineTo(left + 2f * s, top + 2f * s)
                lineTo(left + 2f * s, top + s)
                lineTo(left + 3f * s, top + s)
                close()
            }
        }

        private fun steppedTopRightPath(bounds: android.graphics.Rect, inset: Int, step: Int): android.graphics.Path {
            val left = bounds.left.toFloat() + inset
            val top = bounds.top.toFloat() + inset
            val right = bounds.right.toFloat() - inset
            val bottom = bounds.bottom.toFloat() - inset
            val s = step.toFloat()
            return android.graphics.Path().apply {
                moveTo(left + 3f * s, top)
                lineTo(right - 3f * s, top)
                lineTo(right - 3f * s, top + s)
                lineTo(right - 2f * s, top + s)
                lineTo(right - 2f * s, top + 2f * s)
                lineTo(right - s, top + 2f * s)
                lineTo(right - s, bottom - 2f * s)
            }
        }

        private fun steppedBottomLeftPath(bounds: android.graphics.Rect, inset: Int, step: Int): android.graphics.Path {
            val left = bounds.left.toFloat() + inset
            val top = bounds.top.toFloat() + inset
            val right = bounds.right.toFloat() - inset
            val bottom = bounds.bottom.toFloat() - inset
            val s = step.toFloat()
            return android.graphics.Path().apply {
                moveTo(right - s, bottom - 2f * s)
                lineTo(right - 2f * s, bottom - 2f * s)
                lineTo(right - 2f * s, bottom - s)
                lineTo(right - 3f * s, bottom - s)
                lineTo(right - 3f * s, bottom)
                lineTo(left + 3f * s, bottom)
                lineTo(left + 3f * s, bottom - s)
                lineTo(left + 2f * s, bottom - s)
                lineTo(left + 2f * s, bottom - 2f * s)
                lineTo(left + s, bottom - 2f * s)
                lineTo(left + s, top + 2f * s)
                lineTo(left + 2f * s, top + 2f * s)
                lineTo(left + 2f * s, top + s)
                lineTo(left + 3f * s, top + s)
            }
        }

        private fun lighter(color: Int): Int {
            fun channel(shift: Int): Int {
                val value = (color ushr shift) and 0xFF
                return (value + (255 - value) * 0.28f).toInt().coerceIn(0, 255)
            }
            return android.graphics.Color.rgb(channel(16), channel(8), channel(0))
        }

        override fun draw(canvas: android.graphics.Canvas) {
            val b = bounds
            if (b.width() <= dp(24) || b.height() <= dp(24)) return
            val save = canvas.save()
            canvas.clipRect(b)
            paint.style = android.graphics.Paint.Style.FILL
            paint.color = fill
            canvas.drawRect(b, paint)

            // A tiny offset shadow plus directional bevel: top/right catch light, bottom/left recede.
            paint.style = android.graphics.Paint.Style.STROKE
            paint.strokeWidth = dp(2).toFloat()
            val outer = steppedPath(b, dp(2), dp(3))
            canvas.save()
            canvas.translate(dp(1).toFloat(), dp(1).toFloat())
            paint.color = 0xA8000000.toInt()
            canvas.drawPath(outer, paint)
            canvas.restore()
            paint.color = darkerFrameStroke(border)
            canvas.drawPath(outer, paint)
            paint.color = lighter(border)
            canvas.drawPath(steppedTopRightPath(b, dp(2), dp(3)), paint)
            paint.color = darkerFrameStroke(border)
            canvas.drawPath(steppedBottomLeftPath(b, dp(2), dp(3)), paint)

            val inset = steppedPath(b, dp(6), dp(2))
            paint.strokeWidth = dp(1).toFloat()
            paint.color = darkerFrameStroke(insetBorder)
            canvas.drawPath(inset, paint)
            paint.color = lighter(insetBorder)
            canvas.drawPath(steppedTopRightPath(b, dp(6), dp(2)), paint)
            paint.color = darkerFrameStroke(insetBorder)
            canvas.drawPath(steppedBottomLeftPath(b, dp(6), dp(2)), paint)

            canvas.restoreToCount(save)
        }

        override fun setAlpha(alpha: Int) {
            // Panel frame is deliberately opaque and crisp.
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
            invalidateSelf()
        }

        @Deprecated("Deprecated by Android Drawable API")
        override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
    }

    private fun themedShape(fill: Int, stroke: Int, selected: Boolean = false): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = if (usesDosGameLauncher()) 0f else dp(8).toFloat()
            setStroke(dp(if (selected) 2 else 1), stroke)
        }

    private fun styleDosPanelShadow(view: View) {
        view.elevation = dp(5).toFloat()
        view.translationZ = dp(1).toFloat()
        view.outlineProvider = android.view.ViewOutlineProvider.BOUNDS
        view.clipToOutline = false
        (view.parent as? ViewGroup)?.let { parent ->
            parent.clipChildren = false
            parent.clipToPadding = false
        }
    }

    private fun applyLauncherTheme(target: View) {
        val themeStartedAt = SystemClock.elapsedRealtime()
        val theme = selectedLauncherTheme()
        val palette = launcherPalette(theme)
        fun visit(view: View) {
            val style = originalLauncherStyles.getOrPut(view) {
                OriginalLauncherStyle(
                    view.background,
                    (view as? TextView)?.textColors,
                    (view as? EditText)?.hintTextColors,
                    (view as? TextView)?.typeface,
                    (view as? TextView)?.textSize?.div(resources.displayMetrics.scaledDensity) ?: 0f
                )
            }
            if (theme == LauncherTheme.ORIGINAL) {
                view.background = style.background
                if (view is TextView && style.textColors != null) view.setTextColor(style.textColors)
                if (view is EditText && style.hintColors != null) view.setHintTextColor(style.hintColors)
            } else {
                when (view) {
                    is EditText -> {
                        view.setTextColor(palette.text)
                        view.setHintTextColor(palette.muted)
                        view.background = themedShape(palette.field, palette.border)
                    }
                    is Button -> {
                        val label = view.text?.toString().orEmpty()
                        val isDosCommand = usesDosGameLauncher() && view.tag == "dos-command"
                        val isDosFooter = usesDosGameLauncher() && view.tag == "dos-footer"
                        val isDosPlay = usesDosGameLauncher() && view.tag == "dos-play"
                        val isDosConfigure = usesDosGameLauncher() && view.tag == "dos-configure"
                        val dosActionTag = view.tag?.toString().orEmpty()
                        val isDosPanelAction = usesDosGameLauncher() &&
                            dosActionTag.startsWith("dos-action-")
                        val isDosAction = isDosPlay || isDosConfigure || isDosPanelAction
                        val isPlay = label.contains("Play", true) || label.contains("Launch", true)
                        val isConfigure = label.contains("Configure", true)
                        view.setTextColor(
                            if (isDosCommand) 0xFFFFE21A.toInt()
                            else if (isDosFooter) 0xFFFFFFFF.toInt()
                            else if (isDosPanelAction) 0xFFF4F6FF.toInt()
                            else if (isDosAction) palette.text
                            else if (isPlay) 0xFF001005.toInt() else palette.text
                        )
                        fun square(
                            fill: Int,
                            stroke: Int = android.graphics.Color.TRANSPARENT,
                            strokeWidth: Int = 1
                        ) = GradientDrawable().apply {
                            setColor(fill)
                            cornerRadius = 0f
                            if (stroke != android.graphics.Color.TRANSPARENT) {
                                setStroke(dp(strokeWidth), stroke)
                            }
                        }
                        val states = if (isDosPanelAction) dosAnsiActionDrawable(dosActionTag) else StateListDrawable().apply {
                            if (isDosCommand || isDosFooter) {
                                addState(intArrayOf(android.R.attr.state_pressed), square(palette.selected))
                                addState(intArrayOf(android.R.attr.state_focused), square(0xFF071A59.toInt()))
                                addState(intArrayOf(android.R.attr.state_selected), square(0xFF071A59.toInt()))
                                addState(intArrayOf(), android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                            } else if (isDosAction) {
                                val normal = if (isDosPlay) {
                                    square(0xFF000724.toInt(), 0xFF43F02B.toInt(), 2)
                                } else {
                                    square(0xFF071A55.toInt(), 0xFFF0F2FF.toInt(), 2)
                                }
                                addState(intArrayOf(android.R.attr.state_pressed),
                                    square(if (isDosPlay) 0xFF174A20.toInt() else 0xFF17265B.toInt(),
                                        if (isDosPlay) 0xFF43F02B.toInt() else 0xFFF0F2FF.toInt(), 2))
                                addState(intArrayOf(android.R.attr.state_focused), normal)
                                addState(intArrayOf(android.R.attr.state_selected), normal)
                                addState(intArrayOf(), normal)
                            } else {
                                val normal = when {
                                    isPlay -> square(palette.green)
                                    isConfigure -> square(palette.button, 0xFFE8ECFF.toInt())
                                    else -> square(palette.button, palette.border)
                                }
                                addState(intArrayOf(android.R.attr.state_pressed), square(palette.selected))
                                addState(intArrayOf(android.R.attr.state_focused), square(0xFF10245F.toInt(), palette.accent))
                                addState(intArrayOf(android.R.attr.state_selected), square(palette.selected, palette.accent))
                                addState(intArrayOf(), normal)
                            }
                        }
                        view.background = states
                        view.backgroundTintList = null
                    }
                    is ScrollView -> {
                        if (usesDosGameLauncher() && view.tag == "dos-ansi-game-panel") {
                            view.background = dosAnsiPanelDrawable(0xFF000724.toInt())
                            styleDosPanelShadow(view)
                        } else {
                            view.setBackgroundColor(palette.background)
                        }
                    }
                    is GridLayout -> view.setBackgroundColor(palette.panel)
                    is ProgressBar -> {
                        if (view.tag != "dos-loading-progress") {
                            view.progressTintList = android.content.res.ColorStateList.valueOf(palette.accent)
                            view.indeterminateTintList = android.content.res.ColorStateList.valueOf(palette.accent)
                        } else {
                            view.progressTintList = null
                            view.indeterminateTintList = null
                        }
                    }
                    is TextView -> {
                        val value = view.text?.toString().orEmpty()
                        val lower = value.lowercase()
                        val color = when {
                            view.tag == "compatibility-pixel-badge" -> 0xFF071326.toInt()
                            // Game titles are data, not labels: do not infer accent colour from uppercase spelling.
                            view.tag == "dos-game-title" -> palette.text
                            view.tag == "dos-status" -> when {
                                lower.contains("not working") -> palette.red
                                lower.contains("unknown") -> palette.muted
                                else -> palette.green
                            }
                            lower.contains("not working") -> palette.red
                            lower.contains("unknown") -> palette.amber
                            lower.contains("working") -> palette.green
                            value.trim().isNotEmpty() && value.trim() == value.trim().uppercase() &&
                                value.any { it.isLetter() } && value.none { it.isDigit() } -> palette.accent
                            else -> {
                                val original = style.textColors?.defaultColor ?: palette.text
                                when (original) {
                                    0xFF75D6C1.toInt() -> palette.accent
                                    0xFF9CA8B7.toInt(), 0xFFAAB3C1.toInt(), 0xFF8F9AAA.toInt(),
                                    0xFF9FB0C4.toInt() -> palette.muted
                                    else -> palette.text
                                }
                            }
                        }
                        view.setTextColor(color)
                    }
                    is LinearLayout -> {
                        if (usesDosGameLauncher() && view === localSection) {
                            view.background = dosAnsiPanelDrawable()
                            styleDosPanelShadow(view)
                        } else if (usesDosGameLauncher() && view.tag == "dos-ansi-footer-panel") {
                            view.background = dosAnsiPanelDrawable(0xFF000725.toInt())
                            styleDosPanelShadow(view)
                        } else if (view === localDetails) {
                            view.background = if (usesDosGameLauncher())
                                android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
                            else themedShape(palette.panel, palette.border)
                        } else if (view.parent is GridLayout && !(usesDosGameLauncher() && !dosGridView)) {
                            view.background = themedShape(
                                if (view.isSelected) palette.selected else palette.card,
                                if (view.isSelected) palette.accent else palette.border,
                                view.isSelected
                            )
                        }
                    }
                    is FrameLayout -> {
                        if (usesDosGameLauncher() && view.tag == "dos-ansi-command-panel") {
                            view.background = dosAnsiPanelDrawable(0xFF000725.toInt())
                            styleDosPanelShadow(view)
                        } else if (view.parent is GridLayout) {
                            view.background = themedShape(palette.card, palette.border)
                        }
                    }
                }
            }
            if (view is TextView) {
                if (style.textSizeSp > 0f) {
                    val scale = when {
                        theme != LauncherTheme.DOS_GAME_LAUNCHER -> 1f
                        view is Button -> 1f
                        else -> 1.32f
                    }
                    view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, style.textSizeSp * scale)
                }
                val originalStyle = style.typeface?.style ?: android.graphics.Typeface.NORMAL
                view.typeface = when (selectedLauncherFont()) {
                    LauncherFont.SYSTEM -> style.typeface ?: android.graphics.Typeface.DEFAULT
                    LauncherFont.MONOSPACE -> android.graphics.Typeface.create(
                        android.graphics.Typeface.MONOSPACE, originalStyle
                    )
                    LauncherFont.DOS_BITMAP -> android.graphics.Typeface.create(
                        dosBitmapTypeface, originalStyle
                    )
                }
                if (selectedLauncherFont() == LauncherFont.DOS_BITMAP) {
                    view.letterSpacing = 0f
                    view.includeFontPadding = false
                }
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) visit(view.getChildAt(i))
            }
        }
        visit(target)
        val themeElapsed = SystemClock.elapsedRealtime() - themeStartedAt
        if (themeElapsed >= 120L) {
            Log.w("Dos4AllPerf", "theme target=${target.javaClass.simpleName} elapsed=${themeElapsed}ms")
        }
    }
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
            },
            compatibilityColor = { status -> retroCompatibilityAccent(status) },
            compatibilityBackground = { launcherPalette().field }
        )
        library = LocalGameLibrary(this)
        soundFonts = SoundFontStore(File(filesDir, "soundfonts"),
            SoundFontStore.Bank("TimGM6mb · General MIDI (Sound Canvas-style)") { assets.open("soundfonts/TimGM6mb.sf2") })
        mt32Roms = Mt32RomStore(File(filesDir, "mt32-roms"))
        soundFontPickerGameId = savedInstanceState?.getString("soundFontPickerGameId")
        mt32PickerKind = savedInstanceState?.getString("mt32PickerKind")?.let { name ->
            Mt32RomStore.Kind.entries.firstOrNull { it.name == name }
        }
        mt32PairSetupInProgress = savedInstanceState?.getBoolean("mt32PairSetupInProgress") ?: false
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
            // The DOS shell is edge-to-edge and owns its full-height frame; keep
            // horizontal cutout protection but do not leave blank status/nav bands.
            val topInset = if (usesDosGameLauncher()) 0 else safe.top
            val bottomInset = if (usesDosGameLauncher()) 0 else safe.bottom
            view.setPadding(safe.left, topInset, safe.right, bottomInset)
            insets
        }
        home = if (usesDosGameLauncher()) buildHome() else buildLegacyHome()
        player = buildPlayer()
        root.addView(home, FrameLayout.LayoutParams(-1, -1))
        player.visibility = View.GONE
        root.addView(player, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        applyLauncherTheme(home)
        getSystemService(InputManager::class.java).registerInputDeviceListener(this, null)
        applyImmersiveMode(true)
        refreshLibrary()
        loadClassicGames()
        if (usesDosGameLauncher() && dosCatalogSource == "EXODOS" && exoIndex == null) searchExoDos()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("soundFontPickerGameId", soundFontPickerGameId)
        outState.putString("mt32PickerKind", mt32PickerKind?.name)
        outState.putBoolean("mt32PairSetupInProgress", mt32PairSetupInProgress)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        activityDestroyed = true
        exoCataloguePreparationGeneration++
        pendingExoCatalogueKey = null
        classicCataloguePreparationGeneration++
        pendingClassicCatalogueKey = null
        exoCatalogueExecutor.shutdownNow()
        classicSearchHandler.removeCallbacks(classicSearchRefresh)
        classicSearchHandler.removeCallbacks(librarySearchRefresh)
        getSystemService(InputManager::class.java).unregisterInputDeviceListener(this)
        archiveSearchRequestGate.invalidate()
        exoRequestGate.invalidate()
        classicCatalogRequestGate.invalidate()
        providerCatalogCoordinator.close()
        providerCatalogExecutor.shutdownNow()
        artworkExecutor.shutdownNow()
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
        legacyHome = buildLegacyHome()
        (localSection.parent as? ViewGroup)?.removeView(localSection)
        localSection.removeView(localDetails)
        localSection.removeAllViews()
        listOf<View>(libraryQuery, librarySortButton, localViewToggle).forEach { control ->
            (control.parent as? ViewGroup)?.removeView(control)
        }
        val pages = FrameLayout(this).apply { setBackgroundColor(0xFF050C19.toInt()) }
        pages.addView(legacyHome, FrameLayout.LayoutParams(-1, -1))
        retroShell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundColor(if (usesDosGameLauncher()) 0xFF000012.toInt() else 0xFF050C19.toInt())
        }
        pages.addView(retroShell, FrameLayout.LayoutParams(-1, -1))

        val header = FrameLayout(this).apply {
            setBackgroundColor(0xFF020719.toInt())
        }
        val headerContent = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), 0, dp(18), 0)
        }
        val logo = TextView(this).apply {
            text = "DOS4ALL"
            textSize = 29f
            typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD)
            setTextColor(0xFFFFDF35.toInt())
            includeFontPadding = false
            setShadowLayer(dp(2).toFloat(), 0f, 0f, 0xFFFFDF35.toInt())
        }
        headerContent.addView(logo)
        headerContent.addView(TextView(this).apply {
            text = "v1.1.2"
            textSize = 14f
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            setTextColor(0xFFE9EEFF.toInt())
            setPadding(dp(10), dp(7), 0, 0)
        })
        headerContent.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        headerContent.addView(TextView(this).apply {
            text = "[ DOS GAME LAUNCHER ]"
            textSize = 14f
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            setTextColor(0xFFF6F7FF.toInt())
            gravity = Gravity.CENTER
        })
        header.addView(headerContent, FrameLayout.LayoutParams(-1, -1))
        header.addView(View(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF1D38FF.toInt(), 0xFF3E8AFF.toInt(), 0xFF1D38FF.toInt())
            )
        }, FrameLayout.LayoutParams(-1, dp(2), Gravity.BOTTOM))
        retroShell.addView(header, LinearLayout.LayoutParams(-1, dp(42)))

        // These are real Android touch targets; the old F-key command strip is deliberately not used.
        val actionScroller = FrameLayout(this).apply {
            tag = "dos-ansi-command-panel"
            background = dosAnsiPanelDrawable(0xFF000725.toInt())
        }
        val actionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        fun topAction(label: String, action: () -> Unit) {
            actionBar.addView(Button(this).apply {
                text = label
                tag = "dos-command"
                isFocusable = false
                isFocusableInTouchMode = false
                contentDescription = label
                isAllCaps = false
                textSize = 14f
                minWidth = 0
                minimumWidth = 0
                minimumHeight = dp(36)
                setPadding(dp(3), 0, dp(3), 0)
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
                setTextColor(0xFFFFE21A.toInt())
                backgroundTintList = null
                background = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(0, -1, 1f))
        }
        topAction("Change Catalogue") { showDosCataloguePicker() }
        topAction("Settings") { showSettings(forPlayer = false) }
        actionScroller.addView(actionBar, FrameLayout.LayoutParams(-1, -1))


        val screenWidth = resources.configuration.screenWidthDp
        val wideLayout = screenWidth >= 680
        val workspace = LinearLayout(this).apply {
            orientation = if (wideLayout) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setBackgroundColor(0xFF02030D.toInt())
        }
        retroShell.addView(workspace, LinearLayout.LayoutParams(-1, 0, 1f))

        localSection.orientation = LinearLayout.VERTICAL
        localSection.setPadding(dp(8), dp(6), dp(4), dp(5))
        localSection.tag = "dos-ansi-catalogue-panel"
        localSection.background = dosAnsiPanelDrawable()
        libraryQuery.setSingleLine(true); libraryQuery.textSize = 15f
        libraryQuery.typeface = android.graphics.Typeface.create("sans-serif", 0)
        libraryQuery.setPadding(dp(12), 0, dp(10), 0)
        libraryQuery.background = retroSurface(0xFF111F35.toInt(), 0xFF314766.toInt(), 9)

        librarySortButton.text = "Title"; librarySortButton.textSize = 11f
        librarySortButton.typeface = android.graphics.Typeface.create("sans-serif", 1)
        librarySortButton.background = retroSurface(0xFF18283F.toInt(), 0xFF3B5272.toInt(), 8)
        librarySortButton.setOnClickListener {
            alphabeticalSort = !alphabeticalSort
            librarySortButton.text = if (alphabeticalSort) "Title" else "Added"
            refreshLibrary()
        }
        localViewToggle.text = "G"; localViewToggle.textSize = 14f
        localViewToggle.typeface = android.graphics.Typeface.create("sans-serif", 1)
        localViewToggle.background = retroSurface(0xFF102B54.toInt(), 0xFF268EFF.toInt(), 8)
        localViewToggle.setOnClickListener {
            localListView = !localListView
            localViewToggle.text = if (localListView) "L" else "G"
            refreshLibrary()
        }
        val search = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        search.addView(libraryQuery, LinearLayout.LayoutParams(0, dp(42), 1f))
        search.addView(Button(this).apply {
            text = "X"
            contentDescription = "Clear game search"
            isAllCaps = false
            textSize = 23f
            typeface = android.graphics.Typeface.create("sans-serif", 0)
            setTextColor(0xFFDCE8FA.toInt())
            background = retroSurface(0xFF18283F.toInt(), 0xFF3B5272.toInt(), 8)
            setOnClickListener { libraryQuery.text.clear() }
        }, LinearLayout.LayoutParams(dp(36), dp(42)).apply { leftMargin = dp(4) })

        librarySortButton.text = "Title"
        librarySortButton.textSize = 11f
        search.addView(librarySortButton, LinearLayout.LayoutParams(dp(72), dp(42)).apply {
            leftMargin = dp(4)
        })

        val filterButton = Button(this).apply {
            text = when (libraryFilter) {
                LibraryFilter.ALL -> "Filter: All"
                LibraryFilter.FAVORITES -> "Filter: ★"
                LibraryFilter.RECENT -> "Filter: Recent"
            }
            isAllCaps = false
            textSize = 10f
            typeface = android.graphics.Typeface.create("sans-serif", 1)
            setTextColor(0xFFEAF1FB.toInt())
            background = retroSurface(0xFF18283F.toInt(), 0xFF3B5272.toInt(), 8)
            setOnClickListener {
                dosAlertDialogBuilder()
                    .setTitle("Filter Games")
                    .setItems(arrayOf("All Games", "Favourites", "Recent")) { _, which ->
                        libraryFilter = when (which) {
                            1 -> LibraryFilter.FAVORITES
                            2 -> LibraryFilter.RECENT
                            else -> LibraryFilter.ALL
                        }
                        text = when (libraryFilter) {
                            LibraryFilter.ALL -> "Filter: All"
                            LibraryFilter.FAVORITES -> "Filter: ★"
                            LibraryFilter.RECENT -> "Filter: Recent"
                        }
                        retroActiveNavigation = when (libraryFilter) {
                            LibraryFilter.ALL -> "Games"
                            LibraryFilter.FAVORITES -> "Favourites"
                            LibraryFilter.RECENT -> "Recent"
                        }
                        retroNavButtons.forEach { (label, item) -> updateRetroNavAppearance(item, label) }
                        refreshLibrary()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
        search.addView(filterButton, LinearLayout.LayoutParams(dp(76), dp(42)).apply {
            leftMargin = dp(4)
        })

        localViewToggle.text = if (localListView) "L" else "G"
        localViewToggle.contentDescription = if (localListView) "List view" else "Grid view"
        localViewToggle.textSize = 17f
        search.addView(localViewToggle, LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            leftMargin = dp(4)
        })

        val importAction = Button(this).apply {
            text = "＋"
            contentDescription = "Import game bundle"
            isAllCaps = false
            textSize = 21f
            typeface = android.graphics.Typeface.create("sans-serif", 1)
            setTextColor(0xFFF6FAFF.toInt())
            background = retroSurface(0xFF123F7B.toInt(), 0xFF259CFF.toInt(), 8)
            setOnClickListener { openBundlePicker() }
        }
        search.addView(importAction, LinearLayout.LayoutParams(dp(38), dp(42)).apply {
            leftMargin = dp(4)
        })
        // Search remains available from the touch footer and is shown as a compact dialog.
        // The catalogue surface itself is reserved for the table, matching the DOS reference.
        val catalogueHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        dosCatalogueTitle = text("GAME CATALOGUE  ·  eXoDOS", 14f, 0xFF12DFE8.toInt(), bold = true)
        catalogueHeading.addView(dosCatalogueTitle!!, LinearLayout.LayoutParams(0, -2, 1f))
        dosCatalogueCount = text("(0)", 12f, 0xFF12DFE8.toInt(), bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(4), 0, dp(5), 0)
        }
        catalogueHeading.addView(dosCatalogueCount, LinearLayout.LayoutParams(-2, -2).apply {
            marginEnd = dp(9)
        })
        localSection.addView(catalogueHeading, margin(bottom = 3))
        val tableHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(3), dp(7), dp(3))
            // Status is centred over the right-aligned tile and extends into the scrollbar spacer.
            clipChildren = false
            clipToPadding = false
        }
        fun tableHeading(label: String, width: Int, weight: Float = 0f) {
            tableHeader.addView(TextView(this).apply {
                text = label
                textSize = 14f
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
                setTextColor(0xFFF4F5FF.toInt())
                gravity = when (label) {
                    "Year", "Status" -> Gravity.CENTER
                    "Size" -> Gravity.RIGHT or Gravity.CENTER_VERTICAL
                    else -> Gravity.CENTER_VERTICAL
                }
                if (label == "Size") setPadding(0, 0, dp(6), 0)
                if (label == "Status") translationX = dp((64 - 36) / 2).toFloat()
            }, LinearLayout.LayoutParams(if (weight > 0f) 0 else dp(width), dp(22), weight))
        }
        tableHeading("Title", 0, 1f)
        tableHeading("Year", 52)
        tableHeading("Size", 70)
        tableHeading("Status", 64)
        dosTableHeader = tableHeader
        val tableHeaderViewport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = retroSurface(0xFF000724.toInt(), 0xFF304BFF.toInt(), 0)
            clipChildren = false
            clipToPadding = false
        }
        tableHeaderViewport.addView(tableHeader, LinearLayout.LayoutParams(0, -2, 1f))
        tableHeaderViewport.addView(View(this), LinearLayout.LayoutParams(dp(33), 1))
        localSection.addView(tableHeaderViewport, margin(bottom = 1))

        localGames = GridLayout(this).apply {
            columnCount = 1
            setPadding(dp(2), dp(2), dp(2), dp(8))
            isFocusable = true
            setBackgroundColor(0xFF00051D.toInt())
        }
        localGamesScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setBackgroundColor(0xFF00051D.toInt())
            addView(localGames, ViewGroup.LayoutParams(-1, -2))
            setOnScrollChangeListener { _, _, _, _, _ -> loadVisibleThumbnails() }
        }
        val catalogueViewport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.FILL_VERTICAL
        }
        catalogueViewport.addView(localGamesScroll, LinearLayout.LayoutParams(0, -1, 1f))
        val arrowRail = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = retroSurface(0xFF000724.toInt(), 0xFF304BFF.toInt(), 0)
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        fun catalogueArrow(glyph: String, description: String, direction: Int) {
            arrowRail.addView(Button(this).apply {
                text = glyph
                contentDescription = description
                isAllCaps = false
                textSize = 16f
                minWidth = 0
                minimumWidth = 0
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
                setTextColor(0xFFF6F6FF.toInt())
                setPadding(0, 0, 0, 0)
                background = retroSurface(0xFF071A55.toInt(), 0xFF304BFF.toInt(), 0)
                setOnClickListener { moveDosCatalogueSelection(direction) }
            }, LinearLayout.LayoutParams(dp(27), dp(31)))
        }
        catalogueArrow("▲", "Previous game", -1)
        arrowRail.addView(View(this).apply {
            setBackgroundColor(0xFF142A83.toInt())
        }, LinearLayout.LayoutParams(dp(3), 0, 1f).apply {
            topMargin = dp(4)
            bottomMargin = dp(4)
        })
        catalogueArrow("▼", "Next game", 1)
        dosCatalogueArrows = arrowRail
        catalogueViewport.addView(arrowRail, LinearLayout.LayoutParams(dp(33), -1))
        localSection.addView(catalogueViewport, LinearLayout.LayoutParams(-1, 0, 1f))
        for (index in 0 until libraryFilters.childCount) {
            val filter = libraryFilters.getChildAt(index)
            (filter.layoutParams as? LinearLayout.LayoutParams)?.let { params ->
                params.height = dp(34)
                filter.layoutParams = params
            }
            (filter as? TextView)?.textSize = 11f
        }



        val centre = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Let the command panel and footer meet the workspace edges; retain side gutters only.
            setPadding(dp(7), 0, dp(4), 0)
            setBackgroundColor(0xFF000012.toInt())
        }
        workspace.addView(centre, if (wideLayout)
            LinearLayout.LayoutParams(0, -1, 0.60f)
        else LinearLayout.LayoutParams(-1, 0, 0.60f))
        centre.addView(actionScroller, LinearLayout.LayoutParams(-1, dp(34)))
        centre.addView(localSection, LinearLayout.LayoutParams(-1, 0, 1f))
        localDetails = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = retroSurface(0xFF000724.toInt(), 0xFF304BFF.toInt(), 0)
        }
        val detailsScroll = ScrollView(this).apply {
            tag = "dos-ansi-game-panel"
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            setPadding(dp(4), dp(5), dp(4), dp(5))
            setBackgroundColor(0xFF000012.toInt())
            addView(localDetails, ViewGroup.LayoutParams(-1, -2))
        }
        workspace.addView(detailsScroll, if (wideLayout)
            LinearLayout.LayoutParams(0, -1, 0.40f)
        else LinearLayout.LayoutParams(-1, 0, 0.40f))


        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
            tag = "dos-ansi-footer-panel"
            background = dosAnsiPanelDrawable(0xFF000725.toInt())
        }
        fun footerAction(label: String, keyColor: Int? = null, action: () -> Unit) {
            val footerLabel = android.text.SpannableString(label).apply {
                if (keyColor != null) {
                    val keyEnd = label.indexOf("  ").takeIf { it > 0 } ?: 1
                    setSpan(
                        android.text.style.ForegroundColorSpan(keyColor),
                        0, keyEnd,
                        android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
            footer.addView(Button(this).apply {
                text = footerLabel
                tag = "dos-footer"
                contentDescription = label
                isAllCaps = false
                minWidth = 0
                minimumWidth = 0
                textSize = 11f
                maxLines = 1
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
                setPadding(dp(2), 0, dp(2), 0)
                setTextColor(0xFFFFFFFF.toInt())
                backgroundTintList = null
                background = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(0, dp(30), 1f))
        }
        footerAction("A  PLAY", 0xFF39E822.toInt()) { playSelectedLocalGame() }
        footerAction("B  SEARCH", 0xFFFF5555.toInt()) { showDosSearchDialog() }
        footerAction("X  SORT/FILTER", 0xFF348CFF.toInt()) { showDosSortPicker() }
        footerAction("Y  FAVORITE", 0xFFFFD928.toInt()) { toggleSelectedFavourite() }
        footerAction("LB/RB  VIEW", null) { toggleDosCatalogueView() }
        centre.addView(footer, LinearLayout.LayoutParams(-1, dp(34)))
        localTab.setOnClickListener { showRetroLibrary(LibraryFilter.ALL) }
        localSection.visibility = View.VISIBLE
        legacyHome.visibility = View.GONE; retroShell.visibility = View.VISIBLE
        if (usesDosGameLauncher() && !dosGridView) {
            retroShell.post { if (retroShell.visibility == View.VISIBLE) retroShell.requestFocus() }
        }
        return pages
    }

    private fun dosCatalogueRow(item: LibraryItem, selected: Boolean, state: LibraryActivityState): View {
        val compatibility = GameCompatibility.fromStorage(
            gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(item.id), null)
        )
        val byteCount = when (item) {
            is LibraryItem.Imported -> File(bundleDirectory, item.game.fileName).length()
            is LibraryItem.Installed -> item.game.bytes
        }
        val statusDescription = compatibility.name.lowercase().replace("_", " ")
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(2), dp(5), dp(2))
            setBackgroundColor(if (selected) 0xFF142CC4.toInt() else android.graphics.Color.TRANSPARENT)
            isSelected = selected
            isClickable = true
            isFocusable = false
            isFocusableInTouchMode = false
            tag = "dos-game:${item.id}"
            contentDescription = item.title + ", " + statusDescription
            setOnClickListener {
                selectedClassicGameId = null
                selectedExoDosId = null
                selectedLocalGameId = item.id
                refreshLibrary()
            }
            val artworkTag = when (item) {
                is LibraryItem.Imported -> PendingImportedArtwork(item.game)
                is LibraryItem.Installed -> PendingInstalledArtwork(item.game)
            }
            val titleView = TextView(this@MainActivity).apply {
                text = item.title
                textSize = 15f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER_VERTICAL
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
                setTextColor(0xFFF3F5FF.toInt())
            }
            applyFavouriteStar(titleView, item.id in state.favoriteIds)
            addView(titleView, LinearLayout.LayoutParams(0, dp(22), 1f))
            addView(TextView(this@MainActivity).apply {
                text = yearFromGameTitle(item.title)?.toString() ?: "—"
                textSize = 12f
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
                setTextColor(0xFFC5CBE0.toInt())
            }, LinearLayout.LayoutParams(dp(52), dp(22)))
            addView(TextView(this@MainActivity).apply {
                text = if (byteCount > 0) formatBytes(byteCount) else "—"
                textSize = 11f
                gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
                setPadding(0, 0, dp(6), 0)
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
                setTextColor(0xFFE7EBFA.toInt())
            }, LinearLayout.LayoutParams(dp(70), dp(22)))
            addView(TextView(this@MainActivity).apply {
                tag = "compatibility-pixel-badge"
                text = when (compatibility) {
                    GameCompatibility.WORKING -> "OK"
                    GameCompatibility.NOT_WORKING -> "NO"
                    GameCompatibility.UNKNOWN -> "?"
                }
                textSize = 11f
                minWidth = 0
                minimumWidth = 0
                includeFontPadding = false
                setPadding(0, 0, 0, 0)
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(0xFF071326.toInt())
                background = retroSurface(retroCompatibilityAccent(compatibility), 0xFF071326.toInt(), 0)
                isClickable = true
                contentDescription = "Change compatibility for ${item.title}: $statusDescription"
                setOnClickListener { showGameCompatibilityPicker(item.id, item.title) { refreshLibrary() } }
            }, LinearLayout.LayoutParams(dp(36), dp(22)))
            addView(dosArtworkPrefetchView(artworkTag), LinearLayout.LayoutParams(1, 1))
        }
    }
    private fun dosClassicCatalogueRow(
        game: ClassicDosGame,
        selected: Boolean,
        index: Int,
        state: LibraryActivityState
    ): View {
        val id = "classicdosgames:" + game.id
        val status = GameCompatibility.fromStorage(
            gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(id), null)
        )
        return dosCatalogueMetadataRow(
            gameId = id,
            title = game.title,
            year = "—",
            size = "—",
            status = status,
            selected = selected,
            isFavorite = id in state.favoriteIds,
            artworkTag = game.thumbnailUrl?.let { PendingThumbnail(it) }
        ) {
            selectedLocalGameId = null
            selectedExoDosId = null
            selectedClassicGameId = id
            refreshLibrary()
        }.also { it.tag = "dos-game:$id" }
    }

    private fun dosExoCatalogueRow(
        entry: ExoDosEntry,
        selected: Boolean,
        index: Int,
        state: LibraryActivityState
    ): View =
        dosCatalogueMetadataRow(
            gameId = entry.id,
            title = entry.title.removeSuffix(entry.year?.let { " (" + it + ")" } ?: ""),
            year = entry.year?.toString() ?: "—",
            size = if (entry.size > 0) formatBytes(entry.size) else "—",
            status = gameCompatibility(entry),
            selected = selected,
            isFavorite = entry.id in state.favoriteIds,
            artworkTag = PendingThumbnail("exodos-art:" + entry.id)
        ) {
            selectedLocalGameId = null
            selectedClassicGameId = null
            selectedExoDosId = entry.id
            refreshLibrary()
        }.also { it.tag = "dos-game:${entry.id}" }

    private fun dosCatalogueMetadataRow(
        gameId: String,
        title: String,
        year: String,
        size: String,
        status: GameCompatibility,
        selected: Boolean,
        isFavorite: Boolean,
        artworkTag: Any? = null,
        onSelect: () -> Unit
    ): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(2), dp(5), dp(2))
        setBackgroundColor(
            if (selected) 0xFF142CC4.toInt() else android.graphics.Color.TRANSPARENT
        )
        isSelected = selected
        isClickable = true
        isFocusable = false
        isFocusableInTouchMode = false
        tag = "dos-game:$gameId"
        contentDescription = title + ", " + status.name.lowercase()
        setOnClickListener { onSelect() }
        val titleView = TextView(this@MainActivity).apply {
            tag = "dos-game-title"
            text = title
            textSize = 13f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
            setTextColor(0xFFF3F5FF.toInt())
        }
        applyFavouriteStar(titleView, isFavorite)
        addView(titleView, LinearLayout.LayoutParams(0, dp(36), 1f))
        addView(TextView(this@MainActivity).apply {
            text = year
            textSize = 12f
            maxLines = 1
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
            setTextColor(0xFFC5CBE0.toInt())
        }, LinearLayout.LayoutParams(dp(52), dp(36)))
        addView(TextView(this@MainActivity).apply {
            text = size
            textSize = 11f
            maxLines = 1
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            setPadding(0, 0, dp(6), 0)
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
            setTextColor(0xFFE7EBFA.toInt())
        }, LinearLayout.LayoutParams(dp(70), dp(36)))
        val statusCell = FrameLayout(this@MainActivity).apply {
            addView(TextView(this@MainActivity).apply {
                tag = "compatibility-pixel-badge"
                text = when (status) {
                    GameCompatibility.WORKING -> "OK"
                    GameCompatibility.NOT_WORKING -> "NO"
                    GameCompatibility.UNKNOWN -> "?"
                }
                textSize = 11f
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(0xFF071326.toInt())
                background = retroSurface(retroCompatibilityAccent(status), 0xFF071326.toInt(), 0)
                isClickable = true
                contentDescription = "Change compatibility for " + title + ": " + status.name.lowercase().replace("_", " ")
                setOnClickListener { showGameCompatibilityPicker(gameId, title) { refreshLibrary() } }
            }, FrameLayout.LayoutParams(dp(36), dp(24), Gravity.RIGHT or Gravity.CENTER_VERTICAL))
        }
        addView(statusCell, LinearLayout.LayoutParams(dp(64), dp(36)))
        addView(dosArtworkPrefetchView(artworkTag), LinearLayout.LayoutParams(1, 1))
    }

    private fun dosArtworkPrefetchView(artworkTag: Any?): ImageView =
        ImageView(this).apply {
            visibility = View.INVISIBLE
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            contentDescription = null
            tag = artworkTag
        }

    private fun updateArtworkStatus(target: ImageView, message: String?, loading: Boolean = false) {
        val frame = target.parent as? FrameLayout ?: return
        var indicator = frame.findViewWithTag<LinearLayout>("dos4all-artwork-status")
        if (message == null) {
            indicator?.visibility = View.GONE
            return
        }
        if (indicator == null) {
            val spinner = ProgressBar(this, null, android.R.attr.progressBarStyleSmall).apply {
                isIndeterminate = true
                indeterminateTintList = android.content.res.ColorStateList.valueOf(0xFF19DCE8.toInt())
            }
            val label = TextView(this).apply {
                textSize = 9f
                maxLines = 1
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
                setTextColor(0xFFF0F6FF.toInt())
                gravity = Gravity.CENTER_VERTICAL
            }
            indicator = LinearLayout(this).apply {
                tag = "dos4all-artwork-status"
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(3), dp(1), dp(3), dp(1))
                background = GradientDrawable().apply {
                    setColor(0xD9081426.toInt())
                    cornerRadius = dp(4).toFloat()
                    setStroke(dp(1), 0xFF2A526D.toInt())
                }
                addView(spinner, LinearLayout.LayoutParams(dp(12), dp(12)))
                addView(label, LinearLayout.LayoutParams(-2, -1).apply { leftMargin = dp(4) })
            }
            val compactFrame = (frame.width.takeIf { it > 0 } ?: frame.measuredWidth) <= dp(86)
            val indicatorLayout = if (compactFrame) {
                FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP or Gravity.END).apply {
                    topMargin = dp(2)
                    rightMargin = dp(2)
                }
            } else {
                FrameLayout.LayoutParams(-2, dp(20), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                    bottomMargin = dp(3)
                }
            }
            frame.addView(indicator, indicatorLayout)
        }
        val statusView = indicator ?: return
        val spinner = statusView.getChildAt(0)
        val label = statusView.getChildAt(1) as TextView
        val compact = (frame.width.takeIf { it > 0 } ?: frame.measuredWidth) <= dp(86)
        spinner.visibility = if (loading) View.VISIBLE else View.GONE
        label.text = if (compact && !loading) "!" else if (compact) "" else message
        label.visibility = if (compact && loading) View.GONE else View.VISIBLE
        statusView.contentDescription = message
        statusView.visibility = View.VISIBLE
    }

    private fun styleDosArtworkFrame(frame: FrameLayout) {
        if (!usesDosGameLauncher()) return
        frame.clipChildren = true
        frame.clipToPadding = true
        frame.clipToOutline = true
        frame.setBackgroundColor(0xFF000006.toInt())
        frame.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
    }

    private fun addDosArtworkBorder(frame: FrameLayout) {
        if (!usesDosGameLauncher()) return
        // Draw the border as the last child so artwork can never paint over it.
        frame.addView(View(this).apply {
            isClickable = false
            isFocusable = false
            background = GradientDrawable().apply {
                setColor(android.graphics.Color.TRANSPARENT)
                cornerRadius = 0f
                setStroke(dp(1), 0xFFE8ECFF.toInt())
            }
        }, FrameLayout.LayoutParams(-1, -1))
    }

    private fun styleDosArtworkImage(image: ImageView) {
        if (!usesDosGameLauncher()) return
        image.scaleType = ImageView.ScaleType.FIT_CENTER
        image.adjustViewBounds = false
        image.cropToPadding = true
        image.setPadding(dp(8), dp(8), dp(8), dp(8))
        image.setBackgroundColor(0xFF000006.toInt())
        image.clipToOutline = true
    }

    private fun refreshDosExoGameDetails(exo: ExoDosEntry, state: LibraryActivityState) {
        localDetails.removeAllViews()
        localDetails.visibility = View.VISIBLE
        localDetails.orientation = LinearLayout.VERTICAL
        localDetails.gravity = Gravity.TOP
        localDetails.setPadding(dp(8), dp(5), dp(8), dp(5))

        // The game name is the header of the detail pane, as in the DOS reference.
        val gameTitle = TextView(this).apply {
            text = exo.title.removeSuffix(exo.year?.let { " (" + it + ")" } ?: "")
            textSize = 19f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            setTextColor(0xFF10DDE8.toInt())
        }
        applyFavouriteStar(gameTitle, exo.id in state.favoriteIds)
        localDetails.addView(gameTitle, LinearLayout.LayoutParams(-1, dp(30)).apply {
            bottomMargin = dp(3)
        })

        // Artwork spans the full width below the title.
        val artwork = FrameLayout(this).apply {
            styleDosArtworkFrame(this)
        }
        val fallback = TextView(this).apply {
            text = exo.title.uppercase()
            textSize = 15f
            maxLines = 2
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            setTextColor(0xFFFFE21A.toInt())
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        artwork.addView(fallback, FrameLayout.LayoutParams(-1, -1))
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = false
            cropToPadding = true
            setPadding(dp(5), dp(5), dp(5), dp(5))
            setBackgroundColor(0xFF000006.toInt())
            contentDescription = "Artwork for " + exo.title
            tag = PendingThumbnail("exodos-art:" + exo.id)
        }
        artwork.addView(image, FrameLayout.LayoutParams(-1, -1))
        addDosArtworkBorder(artwork)
        localDetails.addView(artwork, LinearLayout.LayoutParams(-1, dp(145)).apply {
            bottomMargin = dp(5)
        })
        artwork.post {
            loadThumbnail(
                "exodos-art:" + exo.id,
                image,
                fallback,
                priority = PriorityArtworkExecutor.VISIBLE_PRIORITY
            )
        }

        fun metadataLine(label: String, value: String, valueColor: Int = 0xFFF4F6FF.toInt()): TextView {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = "$label :"
                textSize = 13f
                maxLines = 1
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
                setTextColor(0xFF10DDE8.toInt())
            }, LinearLayout.LayoutParams(dp(100), dp(22)))
            val valueView = TextView(this).apply {
                text = value
                textSize = 13f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
                setTextColor(valueColor)
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(valueView, LinearLayout.LayoutParams(0, dp(22), 1f))
            localDetails.addView(row, LinearLayout.LayoutParams(-1, dp(22)))
            return valueView
        }

        metadataLine("Year", exo.year?.toString() ?: "Unknown")
        val genreLine = metadataLine("Genre", "Loading…")
        val publisherLine = metadataLine("Publisher", "Loading…")
        metadataLine("Size", if (exo.size > 0) formatBytes(exo.size) else "Unknown")


        val status = gameCompatibility(exo)
        val statusLabel = status.label
        val statusLine = metadataLine("Status", statusLabel, status.foregroundColor)
        statusLine.setOnClickListener {
            showGameCompatibilityPicker(exo.id, exo.title) { refreshLibrary() }
        }
        statusLine.isClickable = true
        statusLine.contentDescription = "Change compatibility: " + statusLabel

        val index = exoIndex
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        fun detailAction(
            label: String,
            tagName: String,
            fill: Int,
            stroke: Int,
            enabled: Boolean = true,
            action: () -> Unit
        ): Button = Button(this).apply {
            text = label
            tag = tagName
            isAllCaps = false
            isEnabled = enabled
            minWidth = 0
            minimumWidth = 0
            textSize = 12f
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            setTextColor(0xFFF4F6FF.toInt())
            backgroundTintList = null
            background = retroSurface(fill, stroke, 0)
            setPadding(dp(3), 0, dp(3), 0)
            elevation = dp(3).toFloat()
            translationZ = dp(1).toFloat()
            setOnClickListener { action() }
        }
        fun actionRow(vararg buttons: Button): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            buttons.forEachIndexed { buttonIndex, button ->
                addView(button, LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                    if (buttonIndex > 0) leftMargin = dp(6)
                })
            }
        }
        actions.addView(actionRow(
            detailAction(
                "▶  PLAY", "dos-action-play", 0xFF001008.toInt(), 0xFF43F02B.toInt(),
                exo.unavailable == null && index != null
            ) { index?.let { playExoDos(exo, it) } },
            detailAction(
                "↓  INSTALL", "dos-action-install", 0xFF071A55.toInt(), 0xFF4C83FF.toInt(),
                exo.unavailable == null && index != null
            ) {
                index?.let { loaded ->
                    installProviderGame(exo.id, exo.title, "eXoDOS - Internet Archive") { progress, cancelled, approve ->
                        val prepared = exoProvider.prepareToFile(
                            loaded, exo, true, approve, progress, cancelled,
                            mt32Roms.pair() != null,
                            { approveBuiltInAudio(exo.title, cancelled) },
                            { approveMcbCompatibility(exo.title, cancelled) }
                        )
                        ProviderInstallPackage(prepared.file, prepared.configuration)
                    }
                }
            }
        ))
        actions.addView(actionRow(
            detailAction(
                "▤  DETAILS", "dos-action-details", 0xFF071A55.toInt(), 0xFFB9C7F4.toInt(),
                index != null
            ) { index?.let { showExoDosDetail(exo, it) } },
            detailAction(
                "✓  COMPATIBILITY", "dos-action-compatibility",
                0xFF211B05.toInt(), 0xFFFFD21F.toInt()
            ) { showGameCompatibilityPicker(exo.id, exo.title) { refreshLibrary() } }
        ), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        localDetails.addView(actions, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(4)
        })

        // Publisher and genre are retrieved from the shared eXoDOS metadata archive.
        val detailRequestGeneration = exoDetailsRequestGeneration
        try {
            artworkExecutor.execute {
                if (isFinishing || isDestroyed || selectedExoDosId != exo.id ||
                    detailRequestGeneration != exoDetailsRequestGeneration) return@execute
                val metadata = try { exoProvider.fetchDetails(exo) } catch (error: Exception) {
                    Log.w("Dos4All", "Could not load DOS panel metadata for " + exo.title, error)
                    null
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed || selectedExoDosId != exo.id ||
                        detailRequestGeneration != exoDetailsRequestGeneration) return@runOnUiThread
                    genreLine.text = metadata?.genre ?: "Unknown"
                    publisherLine.text = metadata?.publisher ?: "Unknown"
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            genreLine.text = "Unknown"
            publisherLine.text = "Unknown"
        }
    }

    private fun refreshDosGameDetails(selected: LibraryItem?, state: LibraryActivityState) {
        localDetails.removeAllViews()
        localDetails.orientation = LinearLayout.VERTICAL
        localDetails.setPadding(dp(11), dp(10), dp(11), dp(10))
        val item = selected
        if (item == null) {
            localDetails.addView(TextView(this).apply {
                text = "GAME DETAILS"
                textSize = 14f
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
                setTextColor(0xFF12DFE8.toInt())
            })
            localDetails.addView(TextView(this).apply {
                text = "Select a title from the catalogue."
                textSize = 13f
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
                setTextColor(0xFFE6EBFA.toInt())
            }, margin(top = 10))
            return
        }
        val title = item.title
        val source = when (item) {
            is LibraryItem.Imported -> "Imported bundle"
            is LibraryItem.Installed -> item.game.sourceLabel
        }
        val archive = when (item) {
            is LibraryItem.Imported -> File(bundleDirectory, item.game.fileName)
            is LibraryItem.Installed -> File(installedDirectory, item.game.fileName)
        }
        val bytes = when (item) {
            is LibraryItem.Imported -> archive.length()
            is LibraryItem.Installed -> item.game.bytes
        }
        val gameTitle = TextView(this).apply {
            text = title
            textSize = 20f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            setTextColor(0xFF12DFE8.toInt())
        }
        applyFavouriteStar(gameTitle, item.id in state.favoriteIds)
        localDetails.addView(gameTitle, margin(bottom = 8))
        val artwork = FrameLayout(this).apply {
            styleDosArtworkFrame(this)
        }
        val fallback = TextView(this).apply {
            text = title.uppercase()
            textSize = 13f
            maxLines = 3
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            setTextColor(0xFFFFDF35.toInt())
            setPadding(dp(6), dp(5), dp(6), dp(5))
        }
        artwork.addView(fallback, FrameLayout.LayoutParams(-1, -1))
        val image = ImageView(this).apply {
            styleDosArtworkImage(this)
            contentDescription = "Artwork for " + title
        }
        artwork.addView(image, FrameLayout.LayoutParams(-1, -1))
        addDosArtworkBorder(artwork)
        localDetails.addView(artwork, LinearLayout.LayoutParams(-1, dp(160)).apply {
            bottomMargin = dp(9)
        })
        when (item) {
            is LibraryItem.Imported -> {
                image.tag = PendingImportedArtwork(item.game)
                artwork.post { loadImportedArtwork(item.game, image, fallback) }
            }
            is LibraryItem.Installed -> {
                image.tag = PendingInstalledArtwork(item.game)
                artwork.post { loadInstalledArtwork(item.game, image, fallback) }
            }
        }
        fun detailLine(label: String, value: String, color: Int = 0xFFF4F5FF.toInt()) {
            localDetails.addView(TextView(this).apply {
                text = "$label :  $value"
                textSize = 12f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
                setTextColor(color)
            }, LinearLayout.LayoutParams(-1, dp(23)))
        }
        detailLine("Year", "—")
        detailLine("Source", source)
        detailLine("Size", if (bytes > 0) formatBytes(bytes) else "Unknown")
        val status = GameCompatibility.fromStorage(
            gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(item.id), null)
        )
        val badge = TextView(this).apply {
            text = status.label
            textSize = 12f
            gravity = Gravity.CENTER_VERTICAL
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            setTextColor(0xFF071326.toInt())
            setOnClickListener { showGameCompatibilityPicker(item.id, title) { refreshLibrary() } }
        }
        localDetails.addView(badge, LinearLayout.LayoutParams(-1, dp(32)).apply { bottomMargin = dp(5) })
        val play = Button(this).apply {
            tag = "dos-action-play"
            text = "▶  PLAY"
            isAllCaps = false
            textSize = 12f
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            setTextColor(0xFFF4F6FF.toInt())
            background = retroSurface(0xFF55EB27.toInt(), 0xFFB5FF9A.toInt(), 2)
            setOnClickListener { playSelectedLocalGame() }
        }
        val configure = Button(this).apply {
            tag = "dos-action-details"
            text = "⚙  CONFIGURE"
            isAllCaps = false
            textSize = 12f
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            setTextColor(0xFFF4F6FF.toInt())
            background = retroSurface(0xFF061846.toInt(), 0xFF637DFF.toInt(), 2)
            setOnClickListener { showSelectedGameOptions() }
        }
        localDetails.addView(play, LinearLayout.LayoutParams(-1, dp(36)).apply { topMargin = dp(7) })
        localDetails.addView(configure, LinearLayout.LayoutParams(-1, dp(36)).apply { topMargin = dp(6) })
    }

    private fun retroCompatibilityAccent(status: GameCompatibility): Int = if (usesDosGameLauncher()) {
        val palette = launcherPalette()
        when (status) {
            GameCompatibility.WORKING -> palette.green
            GameCompatibility.NOT_WORKING -> palette.red
            GameCompatibility.UNKNOWN -> palette.muted
        }
    } else when (status) {
        GameCompatibility.WORKING -> 0xFF35E875.toInt()
        GameCompatibility.NOT_WORKING -> 0xFFFF554D.toInt()
        GameCompatibility.UNKNOWN -> 0xFF9CA8B7.toInt()
    }

    private fun retroSurface(fill: Int, stroke: Int, radius: Int): android.graphics.drawable.Drawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = if (usesDosGameLauncher()) 0f else dp(radius).toFloat()
            setStroke(dp(1), stroke)
        }

    private fun retroNavItem(label: String, glyph: String, action: () -> Unit): LinearLayout {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(5), 0); isClickable = true; isFocusable = true
            contentDescription = label; setOnClickListener { action() }
        }
        item.addView(TextView(this).apply {
            text = glyph; textSize = 25f; gravity = Gravity.CENTER; setTextColor(0xFFDCE8FA.toInt())
        }, LinearLayout.LayoutParams(dp(30), -1))
        item.addView(TextView(this).apply {
            text = label; textSize = 14f; typeface = android.graphics.Typeface.create("sans-serif", 1)
            setTextColor(0xFFF1F5FC.toInt()); gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, -1, 1f))
        retroNavButtons[label] = item; updateRetroNavAppearance(item, label)
        return item
    }

    private fun updateRetroNavAppearance(item: LinearLayout, label: String) {
        item.background = if (label == retroActiveNavigation) retroSurface(0xFF0B4E9A.toInt(), 0xFF42B8FF.toInt(), 9)
            else retroSurface(0x00000000, 0x00000000, 9)
        item.elevation = if (label == retroActiveNavigation) dp(5).toFloat() else 0f
    }

    private fun showRetroLibrary(filter: LibraryFilter) {
        retroActiveNavigation = when (filter) {
            LibraryFilter.ALL -> "Games"
            LibraryFilter.FAVORITES -> "Favourites"
            LibraryFilter.RECENT -> "Recent"
        }
        retroNavButtons.forEach { (label, item) -> updateRetroNavAppearance(item, label) }
        legacyHome.visibility = View.GONE; retroShell.visibility = View.VISIBLE
        localSection.visibility = View.VISIBLE
        libraryFilter = filter; refreshLibrary()
    }

    private fun showOnlineHome() {
        retroShell.visibility = View.GONE; legacyHome.visibility = View.VISIBLE
        selectHomeTab(local = false)
    }

    private fun localGridColumnCount(): Int {
        if ((usesDosGameLauncher() && !dosGridView) || localListView) return 1
        val w = resources.configuration.screenWidthDp
        val side = if (usesDosGameLauncher()) 0 else if (w < 760) 92 else 140
        val detail = if (usesDosGameLauncher()) (w * 0.35f).toInt()
            else if (w < 760) 184 else (w / 4).coerceIn(218, 268)
        return ((w - side - detail - 36).coerceAtLeast(220) / 108).coerceIn(1, 4)
    }

    private fun playSelectedLocalGame() {
        selectedExoDosId?.let { id ->
            val entry = exoIndex?.entries?.firstOrNull { it.id == id }
            val index = exoIndex
            if (entry != null && index != null && entry.unavailable == null) playExoDos(entry, index)
            return
        }
        selectedClassicGameId?.let { id ->
            val classic = classicGames.firstOrNull { "classicdosgames:" + it.id == id }
            if (classic != null) confirmClassicLaunch(classic)
            return
        }
        val item = visibleGames.firstOrNull { it.id == selectedLocalGameId } ?: return
        when (item) {
            is LibraryItem.Imported -> playGame(item.game)
            is LibraryItem.Installed -> playInstalled(item.game)
        }
    }

    private fun editInstalledConfiguration(game: InstalledGame) {
        val archive = File(installedDirectory, game.fileName)
        Thread({
            val configuration = try {
                SessionBundleStaging(sessionDirectory).readConfiguration(archive)
            } catch (error: Exception) {
                runOnUiThread { showError("Could not read game configuration", error) }
                return@Thread
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val editor = EditText(this).apply {
                    setText(configuration)
                    setTextColor(0xFFEAF1FC.toInt())
                    setHintTextColor(0xFF9FB1C8.toInt())
                    textSize = 12f
                    typeface = android.graphics.Typeface.MONOSPACE
                    gravity = Gravity.TOP or Gravity.START
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                        android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    minLines = 12
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = retroSurface(0xFF071326.toInt(), 0xFF2B4668.toInt(), 8)
                }
                val scroll = ScrollView(this).apply {
                    addView(editor, ViewGroup.LayoutParams(-1, -2))
                }
                dosAlertDialogBuilder()
                    .setTitle("Edit Configuration · " + game.title)
                    .setView(scroll)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Save") { _, _ ->
                        val revised = editor.text.toString()
                        if (revised.isBlank() || revised.length > 65536) {
                            showError("Invalid configuration",
                                IllegalArgumentException("The DOSBox configuration must contain 1–65,536 characters."))
                            return@setPositiveButton
                        }
                        importMessage?.text = "Saving configuration…"
                        Thread({
                            try {
                                installedInstaller.install(
                                    game.id, game.title, game.sourceLabel, archive, revised
                                )
                                runOnUiThread {
                                    if (isFinishing || isDestroyed) return@runOnUiThread
                                    importMessage?.text = "Configuration saved."
                                    refreshLibrary()
                                    android.widget.Toast.makeText(this, "Configuration saved", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            } catch (error: Exception) {
                                runOnUiThread {
                                    if (isFinishing || isDestroyed) return@runOnUiThread
                                    importMessage?.text = "Could not save configuration."
                                    showError("Could not save game configuration", error)
                                }
                            }
                        }, "dos4all-config-save").start()
                    }
                    .show()
            }
        }, "dos4all-config-read").start()
    }

    private fun favouriteStarDrawable(): android.graphics.drawable.Drawable =
        object : android.graphics.drawable.Drawable() {
            private val fillPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            private val edgePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                color = 0xFF70400A.toInt()
                strokeWidth = dp(1).toFloat()
                strokeJoin = android.graphics.Paint.Join.ROUND
            }
            private val shinePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xAAFFFFFF.toInt()
                style = android.graphics.Paint.Style.FILL
            }

            override fun draw(canvas: android.graphics.Canvas) {
                val b = bounds
                if (b.width() <= 0 || b.height() <= 0) return
                val cx = b.exactCenterX()
                val cy = b.exactCenterY()
                val outer = minOf(b.width(), b.height()) * 0.47f
                val inner = outer * 0.44f
                val path = android.graphics.Path()
                for (point in 0 until 10) {
                    val angle = (-90.0 + point * 36.0) * Math.PI / 180.0
                    val radius = if (point % 2 == 0) outer else inner
                    val x = cx + kotlin.math.cos(angle).toFloat() * radius
                    val y = cy + kotlin.math.sin(angle).toFloat() * radius
                    if (point == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()

                fillPaint.shader = android.graphics.LinearGradient(
                    b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
                    intArrayOf(0xFFFFF8C9.toInt(), 0xFFFFD64A.toInt(), 0xFFCC8116.toInt()),
                    null,
                    android.graphics.Shader.TileMode.CLAMP
                )
                canvas.save()
                canvas.translate(0f, 0.7f)
                canvas.drawPath(path, edgePaint.apply { color = 0xFF38280B.toInt() })
                canvas.restore()
                canvas.drawPath(path, fillPaint)
                edgePaint.color = 0xFF70400A.toInt()
                canvas.drawPath(path, edgePaint)

                // Small upper-left facet gives the star a raised, shaded finish.
                val facet = android.graphics.Path().apply {
                    moveTo(cx - outer * 0.42f, cy - outer * 0.12f)
                    lineTo(cx - outer * 0.08f, cy - outer * 0.78f)
                    lineTo(cx + outer * 0.04f, cy - outer * 0.24f)
                    lineTo(cx - outer * 0.16f, cy + outer * 0.02f)
                    close()
                }
                canvas.drawPath(facet, shinePaint)
                fillPaint.shader = null
            }

            override fun setAlpha(alpha: Int) {
                fillPaint.alpha = alpha
                edgePaint.alpha = alpha
                shinePaint.alpha = alpha
                invalidateSelf()
            }

            override fun setColorFilter(filter: android.graphics.ColorFilter?) {
                fillPaint.colorFilter = filter
                edgePaint.colorFilter = filter
                shinePaint.colorFilter = filter
                invalidateSelf()
            }

            @Deprecated("Deprecated in Android graphics API")
            override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT

            override fun getIntrinsicWidth(): Int = dp(15)
            override fun getIntrinsicHeight(): Int = dp(15)
        }

    private fun applyFavouriteStar(view: TextView, isFavorite: Boolean) {
        if (!isFavorite) {
            view.setCompoundDrawablesRelative(null, null, null, null)
            view.contentDescription = view.text.toString()
            return
        }
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(
            null, null, favouriteStarDrawable(), null
        )
        view.compoundDrawablePadding = dp(4)
        view.contentDescription = "Favourite. " + view.text.toString()
    }

    private fun toggleSelectedFavourite() {
        val id = selectedExoDosId ?: selectedClassicGameId ?: selectedLocalGameId ?: return
        try {
            val added = activityState.toggleFavorite(id)
            Toast.makeText(
                this,
                if (added) "Added to Favourites" else "Removed from Favourites",
                Toast.LENGTH_SHORT
            ).show()
            refreshLibrary()
        } catch (error: Exception) {
            showError("Could not update favourite", error)
        }
    }

    private fun showSelectedGameOptions() {
        selectedExoDosId?.let { id ->
            val entry = exoIndex?.entries?.firstOrNull { it.id == id } ?: return
            val index = exoIndex
            dosAlertDialogBuilder().setTitle(entry.title)
                .setItems(arrayOf("Play", "Install to device", "Game information", "Compatibility result")) { _, which ->
                    when (which) {
                        0 -> if (index != null && entry.unavailable == null) playExoDos(entry, index)
                        1 -> refreshRetroDetails(null, activityState.snapshot(), exo = entry)
                        2 -> index?.let { showExoDosDetail(entry, it) }
                        3 -> showGameCompatibilityPicker(entry.id, entry.title) { refreshLibrary() }
                    }
                }.setNegativeButton("Close", null).show()
            return
        }
        selectedClassicGameId?.let { id ->
            val classic = classicGames.firstOrNull { "classicdosgames:" + it.id == id } ?: return
            dosAlertDialogBuilder().setTitle(classic.title)
                .setItems(arrayOf("Play", "Install to device", "Game settings", "Compatibility result")) { _, which ->
                    when (which) {
                        0 -> confirmClassicLaunch(classic)
                        1 -> installClassicGame(classic)
                        2 -> soundFontSettings(id, classic.title)
                        3 -> showGameCompatibilityPicker(id, classic.title) { refreshLibrary() }
                    }
                }.setNegativeButton("Close", null).show()
            return
        }
        val item = visibleGames.firstOrNull { it.id == selectedLocalGameId } ?: return
        dosAlertDialogBuilder().setTitle(item.title)
            .setItems(arrayOf("Play", "Game settings", "Compatibility result", "Remove from device")) { _, which ->
                when (which) {
                    0 -> playSelectedLocalGame()
                    1 -> soundFontSettings(item.id, item.title)
                    2 -> showGameCompatibilityPicker(item.id, item.title) { refreshLibrary() }
                    3 -> dosAlertDialogBuilder().setTitle("Remove " + item.title + "?")
                        .setMessage("The local copy will be removed. Saved game files will be kept.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Remove") { _, _ ->
                            when (item) {
                                is LibraryItem.Imported -> removeGame(item.game)
                                is LibraryItem.Installed -> removeInstalled(item.game)
                            }
                        }.show()
                }
            }.setNegativeButton("Close", null).show()
    }

    private fun refreshRetroDetails(
        selected: LibraryItem?,
        state: LibraryActivityState,
        classic: ClassicDosGame? = null,
        exo: ExoDosEntry? = null
    ) {
        val detailRequestGeneration = ++exoDetailsRequestGeneration
        if (usesDosGameLauncher() && classic == null && exo == null) {
            refreshDosGameDetails(selected, state)
            return
        }
        localDetails.removeAllViews()
        localDetails.visibility = View.VISIBLE
        if (usesDosGameLauncher() && exo != null) {
            refreshDosExoGameDetails(exo, state)
            return
        }
        if (classic != null) {
            val artwork = FrameLayout(this).apply {
                styleDosArtworkFrame(this)
            }
            val fallback = TextView(this).apply {
                text = classic.title.uppercase()
                textSize = 14f
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.create("sans-serif-black", 1)
                setTextColor(0xFF9AB7DA.toInt())
            }
            artwork.addView(fallback, FrameLayout.LayoutParams(-1, -1))
            val image = ImageView(this).apply {
                styleDosArtworkImage(this)
                contentDescription = "Artwork for " + classic.title
                tag = classic.thumbnailUrl?.let { PendingThumbnail(it) }
            }
            artwork.addView(image, FrameLayout.LayoutParams(-1, -1))
            addDosArtworkBorder(artwork)
            localDetails.addView(artwork, LinearLayout.LayoutParams(-1, dp(150)).apply {
                bottomMargin = dp(10)
            })
            classic.thumbnailUrl?.let { url -> artwork.post { loadThumbnail(url, image, fallback) } }
            val classicTitle = TextView(this).apply {
                text = classic.title
                textSize = 21f
                maxLines = 2
                typeface = android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFFF4F7FD.toInt())
            }
            applyFavouriteStar(classicTitle, ("classicdosgames:" + classic.id) in state.favoriteIds)
            localDetails.addView(classicTitle, margin(bottom = 6))
            localDetails.addView(text("RGB Classic Games · " + classic.licenseClass, 11f, 0xFF9FB1C8.toInt()),
                margin(bottom = 10))
            val classicId = "classicdosgames:" + classic.id
            val status = GameCompatibility.fromStorage(
                gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(classicId), null))
            localDetails.addView(TextView(this).apply {
                text = status.label
                textSize = 14f
                gravity = Gravity.CENTER_VERTICAL
                typeface = android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(status.foregroundColor)
                setPadding(dp(12), 0, dp(8), 0)
                background = retroSurface(status.backgroundColor, status.foregroundColor, 8)
                setOnClickListener {
                    showGameCompatibilityPicker(classicId, classic.title) { refreshLibrary() }
                }
            }, LinearLayout.LayoutParams(-1, dp(42)).apply { bottomMargin = dp(8) })
            localDetails.addView(Button(this).apply {
                text = "\u25b6  PLAY"
                if (usesDosGameLauncher()) tag = "dos-action-play"
                isAllCaps = false
                textSize = if (usesDosGameLauncher()) 12f else 17f
                typeface = if (usesDosGameLauncher()) android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD) else android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFFFFFFFF.toInt())
                background = retroSurface(0xFF0879E9.toInt(), 0xFF54BCFF.toInt(), 9)
                setOnClickListener { confirmClassicLaunch(classic) }
            }, LinearLayout.LayoutParams(-1, dp(if (usesDosGameLauncher()) 36 else 48)).apply { bottomMargin = dp(6) })
            localDetails.addView(Button(this).apply {
                text = "\uff0b  INSTALL"
                if (usesDosGameLauncher()) tag = "dos-action-install"
                isAllCaps = false
                textSize = if (usesDosGameLauncher()) 12f else 13f
                typeface = if (usesDosGameLauncher()) android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD) else android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFFEAF1FB.toInt())
                background = retroSurface(0xFF1B2B43.toInt(), 0xFF425B7B.toInt(), 8)
                setOnClickListener { installClassicGame(classic) }
            }, LinearLayout.LayoutParams(-1, dp(if (usesDosGameLauncher()) 36 else 44)).apply { bottomMargin = dp(6) })
            localDetails.addView(Button(this).apply {
                text = "⚙  Game Settings"
                if (usesDosGameLauncher()) tag = "dos-action-details"
                isAllCaps = false
                textSize = if (usesDosGameLauncher()) 12f else 13f
                typeface = if (usesDosGameLauncher()) android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD) else android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFFEAF1FB.toInt())
                background = retroSurface(0xFF1B2B43.toInt(), 0xFF425B7B.toInt(), 8)
                setOnClickListener { soundFontSettings(classicId, classic.title) }
            }, LinearLayout.LayoutParams(-1, dp(if (usesDosGameLauncher()) 36 else 44)))
            return
        }
        if (exo != null) {
            val artworkMetaRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
            }
            val art = FrameLayout(this).apply {
                background = retroSurface(0xFF02060D.toInt(), 0xFF314E73.toInt(), 0)
            }
            val fallback = TextView(this).apply {
                text = exo.title.uppercase()
                textSize = 14f
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.create("sans-serif-black", 1)
                setTextColor(0xFF9AB7DA.toInt())
            }
            art.addView(fallback, FrameLayout.LayoutParams(-1, -1))
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "Cover art for " + exo.title
                tag = PendingThumbnail("exodos-art:" + exo.id)
            }
            art.addView(image, FrameLayout.LayoutParams(-1, -1))
            artworkMetaRow.addView(
                art,
                LinearLayout.LayoutParams(dp(if (usesDosGameLauncher()) 148 else 156), dp(116))
            )
            val metadataColumn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.TOP
                setPadding(dp(10), 0, 0, 0)
            }
            fun metadataLine(label: String, value: String, color: Int = 0xFFF4F6FF.toInt()): TextView =
                TextView(this).apply {
                    text = "$label  $value"
                    textSize = 12f
                    maxLines = 3
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
                    setTextColor(color)
                    setPadding(0, 0, 0, dp(7))
                }
            metadataColumn.addView(metadataLine("YEAR", exo.year?.toString() ?: "Unknown"))
            metadataColumn.addView(metadataLine(
                "SIZE",
                if (exo.size > 0) formatBytes(exo.size) else "Unknown",
                0xFFCBD5F0.toInt()
            ))
            val genreValue = metadataLine("GENRE", "Loading…", 0xFF10DDE8.toInt()).apply {
                tag = "dos-genre:" + exo.id
            }
            metadataColumn.addView(genreValue)
            artworkMetaRow.addView(metadataColumn, LinearLayout.LayoutParams(0, -2, 1f))
            localDetails.addView(artworkMetaRow, LinearLayout.LayoutParams(-1, dp(116)).apply {
                bottomMargin = dp(8)
            })
            art.post { loadThumbnail("exodos-art:" + exo.id, image, fallback,
                priority = PriorityArtworkExecutor.VISIBLE_PRIORITY) }
            localDetails.addView(TextView(this).apply {
                text = exo.title.removeSuffix(exo.year?.let { " (" + it + ")" } ?: "")
                textSize = 19f
                maxLines = 2
                typeface = android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFFF4F7FD.toInt())
            }, margin(bottom = 5))
            val description = text("Loading game description…", 11f, 0xFFD5DFEC.toInt())
            description.tag = exo.id
            description.setLineSpacing(dp(1).toFloat(), 1f)
            description.maxLines = if (usesDosGameLauncher()) 2 else 8
            description.ellipsize = android.text.TextUtils.TruncateAt.END
            localDetails.addView(description, margin(bottom = 5))
            try {
                artworkExecutor.execute {
                    if (isFinishing || isDestroyed || selectedExoDosId != exo.id ||
                        detailRequestGeneration != exoDetailsRequestGeneration) return@execute
                    val metadata = try { exoProvider.fetchDetails(exo) } catch (error: Exception) {
                        Log.w("Dos4All", "Could not load dashboard details for " + exo.title, error)
                        null
                    }
                    runOnUiThread {
                        if (isFinishing || isDestroyed || selectedExoDosId != exo.id ||
                            detailRequestGeneration != exoDetailsRequestGeneration ||
                            description.tag != exo.id) return@runOnUiThread
                        genreValue.text = "GENRE  " + (metadata?.genre ?: "Unknown")
                        description.text = metadata?.notes
                            ?.takeIf { it.isNotBlank() }
                            ?.take(320)
                            ?: "No game description supplied."
                    }
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                genreValue.text = "GENRE  Unknown"
                description.text = "Game notes are not available right now."
            }
            val status = gameCompatibility(exo)
            localDetails.addView(TextView(this).apply {
                val glyph = when (status) { GameCompatibility.WORKING -> "OK"; GameCompatibility.NOT_WORKING -> "NO"; GameCompatibility.UNKNOWN -> "?" }
        val statusLabel = when (status) {
                    GameCompatibility.WORKING -> "■  Working   ▾"
                    GameCompatibility.NOT_WORKING -> "■  Not Working   ▾"
                    GameCompatibility.UNKNOWN -> "■  Unknown   ▾"
                }
                text = android.text.SpannableString(statusLabel).apply {
                    setSpan(
                        android.text.style.ForegroundColorSpan(status.foregroundColor),
                        0, 1,
                        android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                tag = "dos-status"
                textSize = if (usesDosGameLauncher()) 14f else 13f
                gravity = Gravity.CENTER_VERTICAL
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
                setTextColor(0xFF071326.toInt())
                setPadding(dp(10), 0, dp(6), 0)
                background = retroSurface(
                    if (usesDosGameLauncher()) launcherPalette().field else status.backgroundColor,
                    retroCompatibilityAccent(status),
                    if (usesDosGameLauncher()) 0 else 8
                )
                setOnClickListener {
                    showGameCompatibilityPicker(exo.id, exo.title) { refreshLibrary() }
                }
            }, LinearLayout.LayoutParams(-1, dp(if (usesDosGameLauncher()) 28 else 38)).apply { bottomMargin = dp(5) })
            val index = exoIndex
            localDetails.addView(Button(this).apply {
                text = if (exo.unavailable == null) "▶  Play" else "Unavailable"
                isAllCaps = false
                isEnabled = exo.unavailable == null && index != null
                textSize = 15f
                typeface = android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFFFFFFFF.toInt())
                background = retroSurface(0xFF0879E9.toInt(), 0xFF54BCFF.toInt(), 9)
                setOnClickListener { index?.let { playExoDos(exo, it) } }
            }, LinearLayout.LayoutParams(-1, dp(if (usesDosGameLauncher()) 34 else 42)).apply { bottomMargin = dp(4) })
            if (usesDosGameLauncher()) {
                localDetails.addView(Button(this).apply {
                    text = "⚙  Configure"
                    isAllCaps = false
                    textSize = 13f
                    typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
                    setTextColor(0xFFEAF1FB.toInt())
                    background = retroSurface(0xFF061846.toInt(), 0xFF637DFF.toInt(), 2)
                    setOnClickListener { showSelectedGameOptions() }
                }, LinearLayout.LayoutParams(-1, dp(34)).apply { topMargin = dp(4) })
            } else {
            localDetails.addView(Button(this).apply {
                text = "＋  Install to Device"
                isAllCaps = false
                isEnabled = exo.unavailable == null && index != null
                textSize = 12f
                typeface = android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFFEAF1FB.toInt())
                background = retroSurface(0xFF1B2B43.toInt(), 0xFF425B7B.toInt(), 8)
                setOnClickListener {
                    index?.let { loaded ->
                        installProviderGame(exo.id, exo.title, "eXoDOS · Internet Archive") { progress, cancelled, approve ->
                            val prepared = exoProvider.prepareToFile(
                                loaded, exo, true, approve, progress, cancelled,
                                mt32Roms.pair() != null,
                                { approveBuiltInAudio(exo.title, cancelled) },
                                { approveMcbCompatibility(exo.title, cancelled) }
                            )
                            ProviderInstallPackage(prepared.file, prepared.configuration)
                        }
                    }
                }
            }, LinearLayout.LayoutParams(-1, dp(40)).apply { bottomMargin = dp(5) })
            localDetails.addView(Button(this).apply {
                text = "⚙  Game Settings"
                isAllCaps = false
                textSize = 12f
                typeface = android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFFEAF1FB.toInt())
                background = retroSurface(0xFF1B2B43.toInt(), 0xFF425B7B.toInt(), 8)
                setOnClickListener { soundFontSettings(exo.id, exo.title) }
            }, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(5) })
            localDetails.addView(Button(this).apply {
                text = "Game Information"
                isAllCaps = false
                textSize = 12f
                typeface = android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFFEAF1FB.toInt())
                background = retroSurface(0xFF1B2B43.toInt(), 0xFF425B7B.toInt(), 8)
                setOnClickListener { index?.let { showExoDosDetail(exo, it) } }
            }, LinearLayout.LayoutParams(-1, dp(40)))
            localDetails.addView(TextView(this).apply {
                text = if (exo.id in state.favoriteIds) "★  Remove from Favourites" else "☆  Add to Favourites"
                textSize = 11f
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFFE4C55B.toInt())
                setPadding(0, dp(7), 0, 0)
                setOnClickListener { toggleSelectedFavourite() }
            })
            }
            exo.unavailable?.let { reason ->
                localDetails.addView(text("Unavailable: " + reason, 10f, 0xFFFFA59C.toInt()), margin(top = 5))
            }
            return
        }
        if (selected == null) {
            localDetails.visibility = View.GONE
            return
        }

        localDetails.visibility = View.VISIBLE
        localDetails.orientation = LinearLayout.HORIZONTAL
        localDetails.gravity = Gravity.CENTER_VERTICAL
        localDetails.setPadding(dp(9), dp(8), dp(9), dp(8))

        val art = FrameLayout(this).apply {
            background = retroSurface(0xFF02060D.toInt(), 0xFF314E73.toInt(), 8)
        }
        val fallback = TextView(this).apply {
            text = selected.title.take(18).uppercase()
            textSize = 12f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD)
            setTextColor(0xFF9AB7DA.toInt())
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        art.addView(fallback, FrameLayout.LayoutParams(-1, -1))
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Artwork for " + selected.title
        }
        art.addView(image, FrameLayout.LayoutParams(-1, -1))
        localDetails.addView(art, LinearLayout.LayoutParams(dp(132), dp(92)).apply {
            rightMargin = dp(10)
        })
        when (selected) {
            is LibraryItem.Installed -> {
                image.tag = PendingInstalledArtwork(selected.game)
                art.post { loadInstalledArtwork(selected.game, image, fallback) }
            }
            is LibraryItem.Imported -> {
                image.tag = PendingImportedArtwork(selected.game)
                art.post { loadImportedArtwork(selected.game, image, fallback) }
            }
        }

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        info.addView(TextView(this).apply {
            text = selected.title
            textSize = 16f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            setTextColor(0xFFF4F7FD.toInt())
        })
        val source = when (selected) {
            is LibraryItem.Imported -> "Imported bundle · " + selected.game.fileName
            is LibraryItem.Installed -> selected.game.sourceLabel + " · " + formatBytes(selected.game.bytes)
        }
        info.addView(TextView(this).apply {
            text = source
            textSize = 10f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            setTextColor(0xFF9FB1C8.toInt())
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })

        val compatibility = GameCompatibility.fromStorage(
            gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(selected.id), null)
        )
        val badge = TextView(this).apply {
            text = when (compatibility) {
                GameCompatibility.WORKING -> "● Working  ▾"
                GameCompatibility.NOT_WORKING -> "● Not Working  ▾"
                GameCompatibility.UNKNOWN -> "● Unknown  ▾"
            }
            textSize = 11f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            setTextColor(0xFF071326.toInt())
            setPadding(dp(9), 0, dp(9), 0)
            background = retroSurface(if (usesDosGameLauncher()) launcherPalette().field else 0xFF071326.toInt(), retroCompatibilityAccent(compatibility), 7)
            setOnClickListener {
                showGameCompatibilityPicker(selected.id, selected.title) { refreshLibrary() }
            }
        }
        info.addView(badge, LinearLayout.LayoutParams(-2, dp(28)).apply { topMargin = dp(4) })
        localDetails.addView(info, LinearLayout.LayoutParams(0, -1, 1f).apply {
            rightMargin = dp(8)
        })

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun addAction(
            label: String,
            description: String,
            width: Int,
            primary: Boolean = false,
            action: () -> Unit
        ) {
            actions.addView(Button(this).apply {
                text = label
                contentDescription = description
                val actionTag = when {
                    primary -> "dos-action-play"
                    description.contains("favourite", ignoreCase = true) -> "dos-action-compatibility"
                    else -> "dos-action-details"
                }
                if (usesDosGameLauncher()) tag = actionTag
                isAllCaps = false
                textSize = 12f
                minWidth = 0
                minimumWidth = 0
                setPadding(dp(3), 0, dp(3), 0)
                typeface = if (usesDosGameLauncher())
                    android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
                else android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
                setTextColor(if (usesDosGameLauncher()) 0xFFF4F6FF.toInt() else if (primary) 0xFF04130B.toInt() else 0xFFEAF1FB.toInt())
                background = if (primary) {
                    retroSurface(0xFF55DE49.toInt(), 0xFF9AFF86.toInt(), 8)
                } else {
                    retroSurface(0xFF1B2B43.toInt(), 0xFF425B7B.toInt(), 8)
                }
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(dp(width), dp(if (usesDosGameLauncher()) 36 else 42)).apply {
                if (actions.childCount > 0) leftMargin = dp(4)
            })
        }
        val complete = selected !is LibraryItem.Installed || installedInstaller.isComplete(selected.game)
        addAction("▶", "Play " + selected.title, 48, primary = true) { playSelectedLocalGame() }
        addAction("⚙", "Game settings", 48) { soundFontSettings(selected.id, selected.title) }
        if (selected is LibraryItem.Installed) {
            addAction("CFG", "Edit game configuration", 52) { editInstalledConfiguration(selected.game) }
        }
        addAction("⋯", "More game options", 48) { showSelectedGameOptions() }
        addAction(
            if (selected.id in state.favoriteIds) "★" else "☆",
            if (selected.id in state.favoriteIds) "Remove favourite" else "Add favourite",
            42
        ) { toggleSelectedFavourite() }
        actions.getChildAt(0)?.isEnabled = complete
        localDetails.addView(actions, LinearLayout.LayoutParams(-2, -1))

    }


    private fun buildLegacyHome(): View {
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
        header.addView(button("Theme").apply {
            contentDescription = "Choose launcher theme"
            setOnClickListener { showLauncherThemePicker() }
        }, LinearLayout.LayoutParams(dp(88), dp(48)).apply {
            marginEnd = dp(6)
        })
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
        classicProgress = dosLoadingProgressBar().apply {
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
            dosAlertDialogBuilder()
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
            11f,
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
            submitSearch {
                classicSearchHandler.removeCallbacks(librarySearchRefresh)
                refreshLibrary()
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    classicSearchHandler.removeCallbacks(librarySearchRefresh)
                    classicSearchHandler.postDelayed(librarySearchRefresh, 150)
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        librarySearchRow.addView(libraryQuery, LinearLayout.LayoutParams(dp(330), dp(42)))
        librarySearchRow.addView(Button(this).apply {
            text = "×"
            contentDescription = "Clear library search"
            isAllCaps = false
            textSize = 21f
            setTextColor(0xFFEAF1FB.toInt())
            background = retroSurface(0xFF1B2B43.toInt(), 0xFF425B7B.toInt(), 8)
            setOnClickListener { libraryQuery.text.clear() }
        }, LinearLayout.LayoutParams(dp(38), dp(42)).apply { leftMargin = dp(5) })

        librarySortButton = button("Added")
        librarySortButton.contentDescription = "Change library sort order"
        librarySortButton.setOnClickListener {
            alphabeticalSort = !alphabeticalSort
            librarySortButton.text = if (alphabeticalSort) "A–Z" else "Added"
            refreshLibrary()
        }
        librarySearchRow.addView(librarySortButton, LinearLayout.LayoutParams(dp(82), dp(42)).apply {
            leftMargin = dp(5)
        })

        val randomButton = button("Random")
        randomButton.setOnClickListener {
            if (visibleGames.isEmpty()) {
                dosAlertDialogBuilder()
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
        librarySearchRow.addView(randomButton, LinearLayout.LayoutParams(dp(78), dp(42)).apply {
            leftMargin = dp(5)
        })

        localViewToggle = button("G")
        localViewToggle.contentDescription = "Switch between grid and list view"
        localViewToggle.setOnClickListener {
            localListView = !localListView
            localViewToggle.text = if (localListView) "L" else "G"
            refreshLibrary()
        }
        librarySearchRow.addView(localViewToggle, LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            leftMargin = dp(5)
        })
        localSection.addView(librarySearchRow, margin(bottom = 6))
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
        localDetails = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(8), dp(9), dp(8))
            minimumHeight = dp(112)
            background = GradientDrawable().apply {
                setColor(0xFF14243A.toInt())
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0xFF2678C8.toInt())
            }
            visibility = View.GONE
        }
        localSection.addView(localDetails, margin(bottom = 10))
        localGames = GridLayout(this).apply {
            columnCount = libraryColumnCount()
            isFocusable = true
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
            dosAlertDialogBuilder()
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
        applyPlayerOverlayTheme()
        if (defaultGamepadSettingsOpen) openDefaultGamepadSettings()
        pendingGame?.let(::launchPendingGame)
        pendingInstalled?.let(::launchPendingInstalled)
        providerLaunchQueue.dispatchPending(::dispatchProviderSession)
    }

    /**
     * Transparent WebView frame asset generated from the native dosAnsiPanelDrawable path.
     * The two strokes and corner steps are identical to the Android launcher drawable.
     */
    private fun playerOverlayFrameBorderDataUri(borderColor: Int, innerBorderColor: Int = 0xFF1B2EAA.toInt()): String {
        val size = 64
        val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint().apply {
            isAntiAlias = false
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.SQUARE
            strokeJoin = android.graphics.Paint.Join.MITER
        }
        fun steppedPath(inset: Int, step: Int): android.graphics.Path {
            val left = inset.toFloat()
            val top = inset.toFloat()
            val right = size.toFloat() - inset
            val bottom = size.toFloat() - inset
            val unit = step.toFloat()
            return android.graphics.Path().apply {
                moveTo(left + 3f * unit, top)
                lineTo(right - 3f * unit, top)
                lineTo(right - 3f * unit, top + unit)
                lineTo(right - 2f * unit, top + unit)
                lineTo(right - 2f * unit, top + 2f * unit)
                lineTo(right - unit, top + 2f * unit)
                lineTo(right - unit, bottom - 2f * unit)
                lineTo(right - 2f * unit, bottom - 2f * unit)
                lineTo(right - 2f * unit, bottom - unit)
                lineTo(right - 3f * unit, bottom - unit)
                lineTo(right - 3f * unit, bottom)
                lineTo(left + 3f * unit, bottom)
                lineTo(left + 3f * unit, bottom - unit)
                lineTo(left + 2f * unit, bottom - unit)
                lineTo(left + 2f * unit, bottom - 2f * unit)
                lineTo(left + unit, bottom - 2f * unit)
                lineTo(left + unit, top + 2f * unit)
                lineTo(left + 2f * unit, top + 2f * unit)
                lineTo(left + 2f * unit, top + unit)
                lineTo(left + 3f * unit, top + unit)
                close()
            }
        }
        paint.color = borderColor
        paint.strokeWidth = 2f
        canvas.drawPath(steppedPath(inset = 2, step = 3), paint)
        paint.color = innerBorderColor
        paint.strokeWidth = 1f
        canvas.drawPath(steppedPath(inset = 6, step = 2), paint)
        val output = java.io.ByteArrayOutputStream()
        check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)) {
            "Could not encode overlay frame border."
        }
        bitmap.recycle()
        val encoded = android.util.Base64.encodeToString(output.toByteArray(), android.util.Base64.NO_WRAP)
        return "data:image/png;base64,$encoded"
    }
    private fun darkerFrameStroke(color: Int): Int {
        fun channel(shift: Int): Int = (((color ushr shift) and 0xFF) * 0.48f).toInt().coerceIn(0, 255)
        return android.graphics.Color.rgb(channel(16), channel(8), channel(0))
    }
    /** Shared pixel-stepped button treatment used by eXoDOS, Local Installs, RGB and dialogs. */
    private fun dosAnsiActionDrawable(actionTag: String): android.graphics.drawable.StateListDrawable {
        val (fill, stroke, pressedFill) = when (actionTag) {
            "dos-action-play" -> Triple(0xFF000B05.toInt(), 0xFF43F02B.toInt(), 0xFF123A17.toInt())
            "dos-action-install" -> Triple(0xFF06143B.toInt(), 0xFF4C83FF.toInt(), 0xFF17265B.toInt())
            "dos-action-details" -> Triple(0xFF07112D.toInt(), 0xFFB9C7F4.toInt(), 0xFF17265B.toInt())
            else -> Triple(0xFF171303.toInt(), 0xFFFFD21F.toInt(), 0xFF17265B.toInt())
        }
        fun panel(color: Int) = dosAnsiPanelDrawable(color, stroke, darkerFrameStroke(stroke))
        val normal = panel(fill)
        return android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), panel(pressedFill))
            addState(intArrayOf(android.R.attr.state_focused), normal)
            addState(intArrayOf(android.R.attr.state_selected), normal)
            addState(intArrayOf(), normal)
        }
    }

    private fun styleDosAnsiActionButton(button: Button, actionTag: String) {
        button.tag = actionTag
        val label = button.text?.toString()?.uppercase().orEmpty()
        button.text = when (actionTag) {
            "dos-action-play" -> "\u25b6  " + label
            "dos-action-install" -> "\uff0b  " + label
            else -> label
        }
        button.isAllCaps = false
        button.textSize = 12f
        button.typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
        button.setTextColor(0xFFF4F6FF.toInt())
        button.backgroundTintList = null
        button.background = dosAnsiActionDrawable(actionTag)
        button.minWidth = 0
        button.minimumWidth = 0
        button.minimumHeight = dp(40)
        button.setPadding(dp(6), 0, dp(6), 0)
    }

    /** Apply eXoDOS ANSI action frames to modal controls, including Save to device. */
    private fun styleDosAnsiDialogButtons(
        dialog: AlertDialog,
        positiveAction: String? = "dos-action-play",
        neutralAction: String? = "dos-action-install",
        negativeAction: String? = "dos-action-details"
    ) {
        if (!usesDosGameLauncher()) return
        val border = 0xFF304BFF.toInt()
        dialog.window?.setBackgroundDrawable(
            android.graphics.drawable.InsetDrawable(
                dosAnsiPanelDrawable(0xFF000724.toInt(), border, darkerFrameStroke(border)), dp(3)
            )
        )
        val titleViewId = resources.getIdentifier("alertTitle", "id", "android")
        if (titleViewId != 0) dialog.findViewById<TextView>(titleViewId)?.apply {
            setTextColor(0xFF10DDE8.toInt())
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
        }
        dialog.findViewById<TextView>(android.R.id.message)?.apply {
            setTextColor(0xFFF4F6FF.toInt())
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
        }
        positiveAction?.let { styleDosAnsiActionButton(dialog.getButton(AlertDialog.BUTTON_POSITIVE), it) }
        neutralAction?.let { styleDosAnsiActionButton(dialog.getButton(AlertDialog.BUTTON_NEUTRAL), it) }
        negativeAction?.let { styleDosAnsiActionButton(dialog.getButton(AlertDialog.BUTTON_NEGATIVE), it) }
    }

    private fun applyPlayerOverlayTheme() {
        val fontFamily = when (selectedLauncherFont()) {
            LauncherFont.SYSTEM -> "sans-serif"
            LauncherFont.MONOSPACE -> "monospace"
            LauncherFont.DOS_BITMAP -> "'Dos4AllSpleen', monospace"
        }
        val fontFace = if (selectedLauncherFont() == LauncherFont.DOS_BITMAP) {
            """
                @font-face {
                    font-family: 'Dos4AllSpleen';
                    src: url('https://appassets.androidplatform.net/assets/fonts/spleen-8x16.otf') format('opentype');
                    font-display: swap;
                }
            """.trimIndent()
        } else ""
        val palette = launcherPalette()
        fun cssColor(color: Int): String = String.format(java.util.Locale.ROOT, "#%06X", color and 0xFFFFFF)
        val themeName = selectedLauncherTheme().name.lowercase(java.util.Locale.ROOT).replace('_', '-')
        val frameBorder = playerOverlayFrameBorderDataUri(palette.border)
        val accentFrameBorder = playerOverlayFrameBorderDataUri(palette.accent, darkerFrameStroke(palette.accent))
        val warningFrameBorder = playerOverlayFrameBorderDataUri(palette.amber, darkerFrameStroke(palette.amber))
        val dangerFrameBorder = playerOverlayFrameBorderDataUri(palette.red, darkerFrameStroke(palette.red))
        val goodFrameBorder = playerOverlayFrameBorderDataUri(palette.green, darkerFrameStroke(palette.green))
        val paletteCss = """
            :root {
                --dos-background: ${cssColor(palette.background)};
                --dos-panel: ${cssColor(palette.panel)};
                --dos-card: ${cssColor(palette.card)};
                --dos-field: ${cssColor(palette.field)};
                --dos-button: ${cssColor(palette.button)};
                --dos-border: ${cssColor(palette.border)};
                --dos-accent: ${cssColor(palette.accent)};
                --dos-text: ${cssColor(palette.text)};
                --dos-muted: ${cssColor(palette.muted)};
                --dos-selected: ${cssColor(palette.selected)};
                --dos-good: ${cssColor(palette.green)};
                --dos-warning: ${cssColor(palette.amber)};
                --dos-danger: ${cssColor(palette.red)};
                --dos-frame-border-image: url("$frameBorder");
                --dos-accent-frame-image: url("$accentFrameBorder");
                --dos-warning-frame-image: url("$warningFrameBorder");
                --dos-danger-frame-image: url("$dangerFrameBorder");
                --dos-good-frame-image: url("$goodFrameBorder");
            }
            body { --dos-theme-name: '$themeName'; }
        """.trimIndent()
        val css = """
            $fontFace
            #player-toolbar, #player-toolbar *,
            #pause-menu, #pause-menu *,
            #gamepad-menu, #gamepad-menu * {
                font-family: $fontFamily !important;
            }
        """.trimIndent()
        player.evaluateJavascript(
            "(() => { let s = document.getElementById('dos4all-overlay-font'); " +
                "if (!s) { s = document.createElement('style'); s.id = 'dos4all-overlay-font'; document.head.appendChild(s); } " +
                "document.body.dataset.dosTheme = ${JSONObject.quote(themeName)}; " +
                "s.textContent = ${JSONObject.quote(paletteCss + "\n" + css)}; })()",
            null
        )
    }

    private fun openDefaultGamepadSettings() {
        player.evaluateJavascript("window.Dos4AllPlayer?.openDefaultGamepadSettings()", null)
    }

    private fun showSettings(forPlayer: Boolean) {
        val gameId = if (forPlayer) activeLibraryGameId() else null
        val gameTitle = activeGame?.title ?: activeInstalled?.title ?: activeProviderSession?.title ?: "this game"
        val options = mutableListOf<Pair<String, () -> Unit>>()
        if (!forPlayer) {
            options += "Launcher theme · " + selectedLauncherTheme().label to { showLauncherThemePicker() }
            options += "Launcher font · " + selectedLauncherFont().label to { showLauncherFontPicker() }
        }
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
        if (!forPlayer) {
            options += "Refresh current catalogue" to { showDosCatalog(dosCatalogSource) }
            options += "Browse Online" to { showOnlineHome() }
            options += "Play History" to { showHistory() }
            options += "Import Game Bundle" to { openBundlePicker() }
        }
        options += "Export eXoDOS failure log (${ExoDosFailureLog.count(filesDir)})" to { exportExoDosFailureLog() }
        dosAlertDialogBuilder()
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
        dosAlertDialogBuilder()
            .setTitle("Audio / MIDI settings")
            .setItems(options.map { it.first }.toTypedArray()) { _, which -> options[which].second() }
            .setNegativeButton("Back", null)
            .show()
    }

    private fun ensureExoCataloguePrepared(): Boolean {
        if (!usesDosGameLauncher() || dosCatalogSource != "EXODOS" || exoIndex == null) return false
        val index = exoIndex ?: return false
        val state = try {
            activityState.snapshot()
        } catch (_: Exception) {
            return false
        }
        val compatibilityValues = gameCompatibilityPreferences.all.mapNotNull { (key, value) ->
            (value as? String)?.let { key to it }
        }.toMap()
        val genres = exoGenreById.toMap()
        val key = ExoCataloguePreparationKey(
            indexIdentity = System.identityHashCode(index),
            query = libraryQuery.text.toString().trim(),
            filter = dosCatalogueFilter,
            minimumYear = dosCatalogueMinimumYear,
            maximumYear = dosCatalogueMaximumYear,
            genre = dosCatalogueGenre,
            publisher = dosCataloguePublisher,
            sort = dosCatalogueSort,
            favoriteIds = state.favoriteIds.toSet(),
            compatibilityValues = compatibilityValues,
            genres = genres,
            publishers = exoPublisherById.toMap()
        )
        if (preparedExoCatalogueKey == key) return false
        if (pendingExoCatalogueKey == key) return true

        val generation = ++exoCataloguePreparationGeneration
        pendingExoCatalogueKey = key
        val entries = index.entries.toList()
        exoCatalogueExecutor.execute {
            val startedAt = SystemClock.elapsedRealtime()
            try {
                val filtered = entries.filter { entry ->
                    if (!entry.title.contains(key.query, ignoreCase = true)) return@filter false
                    val compatibility = GameCompatibility.fromStorage(
                        key.compatibilityValues[gameCompatibilityPreferenceKey(entry.id)]
                    )
                    val compatibilityMatches = when (key.filter) {
                        DosCatalogueFilter.ALL -> true
                        DosCatalogueFilter.FAVOURITES -> entry.id in key.favoriteIds
                        DosCatalogueFilter.WORKING -> compatibility == GameCompatibility.WORKING
                        DosCatalogueFilter.NOT_WORKING -> compatibility == GameCompatibility.NOT_WORKING
                        DosCatalogueFilter.UNKNOWN -> compatibility == GameCompatibility.UNKNOWN
                    }
                    if (!compatibilityMatches) return@filter false
                    if (key.minimumYear != null || key.maximumYear != null) {
                        val year = entry.year ?: return@filter false
                        if (key.minimumYear != null && year < key.minimumYear) return@filter false
                        if (key.maximumYear != null && year > key.maximumYear) return@filter false
                    }
                    if (key.genre != null && !DosGenreTags.contains(key.genres[entry.id], key.genre)) {
                        return@filter false
                    }
                    if (key.publisher != null && !DosPublisherTags.contains(key.publishers[entry.id], key.publisher)) {
                        return@filter false
                    }
                    true
                }
                val sorted = sortDosCatalogue(
                    filtered,
                    id = { it.id },
                    name = { it.title },
                    size = { it.size.takeIf { value -> value > 0L } },
                    year = { it.year },
                    sortOverride = key.sort,
                    sourceOverride = "EXODOS"
                )
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                Log.i("Dos4AllPerf", "eXoDOS preparation entries=${entries.size} matched=${sorted.size} elapsed=${elapsed}ms off-main")
                runOnUiThread {
                    if (isFinishing || isDestroyed || !usesDosGameLauncher() || dosCatalogSource != "EXODOS" ||
                        generation != exoCataloguePreparationGeneration || pendingExoCatalogueKey != key) {
                        if (pendingExoCatalogueKey == key) pendingExoCatalogueKey = null
                        return@runOnUiThread
                    }
                    preparedExoCatalogueKey = key
                    preparedExoCatalogueEntries = sorted
                    pendingExoCatalogueKey = null
                    refreshLibrary()
                }
            } catch (error: Exception) {
                Log.e("Dos4AllPerf", "eXoDOS background preparation failed", error)
                runOnUiThread {
                    if (generation == exoCataloguePreparationGeneration && pendingExoCatalogueKey == key) {
                        pendingExoCatalogueKey = null
                        showError("Could not prepare eXoDOS catalogue", error)
                    }
                }
            }
        }
        return true
    }

    private fun ensureClassicCataloguePrepared(): Boolean {
        if (!usesDosGameLauncher() || dosCatalogSource != "RGB") return false
        val entries = classicGames.toList()
        if (entries.isEmpty()) return false
        val state = try {
            activityState.snapshot()
        } catch (_: Exception) {
            return false
        }
        val compatibilityValues = gameCompatibilityPreferences.all.mapNotNull { (key, value) ->
            (value as? String)?.let { key to it }
        }.toMap()
        val key = ClassicCataloguePreparationKey(
            indexIdentity = System.identityHashCode(classicGames),
            query = libraryQuery.text.toString().trim(),
            filter = dosCatalogueFilter,
            minimumYear = dosCatalogueMinimumYear,
            maximumYear = dosCatalogueMaximumYear,
            sort = dosCatalogueSort,
            favoriteIds = state.favoriteIds.toSet(),
            compatibilityValues = compatibilityValues
        )
        if (preparedClassicCatalogueKey == key) return false
        if (pendingClassicCatalogueKey == key) return true
        retroClassicShown = 60

        val generation = ++classicCataloguePreparationGeneration
        pendingClassicCatalogueKey = key
        exoCatalogueExecutor.execute {
            val startedAt = SystemClock.elapsedRealtime()
            try {
                val filtered = entries.filter { entry ->
                    if (!entry.title.contains(key.query, ignoreCase = true)) return@filter false
                    val gameId = "classicdosgames:" + entry.id
                    val compatibility = GameCompatibility.fromStorage(
                        key.compatibilityValues[gameCompatibilityPreferenceKey(gameId)]
                    )
                    val compatibilityMatches = when (key.filter) {
                        DosCatalogueFilter.ALL -> true
                        DosCatalogueFilter.FAVOURITES -> gameId in key.favoriteIds
                        DosCatalogueFilter.WORKING -> compatibility == GameCompatibility.WORKING
                        DosCatalogueFilter.NOT_WORKING -> compatibility == GameCompatibility.NOT_WORKING
                        DosCatalogueFilter.UNKNOWN -> compatibility == GameCompatibility.UNKNOWN
                    }
                    if (!compatibilityMatches) return@filter false
                    val year = yearFromGameTitle(entry.title)
                    if (key.minimumYear != null || key.maximumYear != null) {
                        if (year == null) return@filter false
                        if (key.minimumYear != null && year < key.minimumYear) return@filter false
                        if (key.maximumYear != null && year > key.maximumYear) return@filter false
                    }
                    true
                }
                val sorted = sortDosCatalogue(
                    filtered,
                    id = { "classicdosgames:" + it.id },
                    name = { it.title },
                    size = { null },
                    year = { yearFromGameTitle(it.title) },
                    sortOverride = key.sort,
                    sourceOverride = "RGB"
                )
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                Log.i("Dos4AllPerf", "RGB preparation entries=${entries.size} matched=${sorted.size} elapsed=${elapsed}ms off-main")
                runOnUiThread {
                    if (isFinishing || isDestroyed || !usesDosGameLauncher() || dosCatalogSource != "RGB" ||
                        generation != classicCataloguePreparationGeneration || pendingClassicCatalogueKey != key) {
                        if (pendingClassicCatalogueKey == key) pendingClassicCatalogueKey = null
                        return@runOnUiThread
                    }
                    preparedClassicCatalogueKey = key
                    preparedClassicCatalogueGames = sorted
                    pendingClassicCatalogueKey = null
                    refreshLibrary()
                }
            } catch (error: Exception) {
                Log.e("Dos4AllPerf", "RGB background preparation failed", error)
                runOnUiThread {
                    if (generation == classicCataloguePreparationGeneration && pendingClassicCatalogueKey == key) {
                        pendingClassicCatalogueKey = null
                        showError("Could not prepare RGB catalogue", error)
                    }
                }
            }
        }
        return true
    }

    private fun refreshLibrary() {
        val refreshStartedAt = SystemClock.elapsedRealtime()
        try {
            if (ensureExoCataloguePrepared()) return
            if (ensureClassicCataloguePrepared()) return
            refreshLibraryContent()
        } finally {
            val elapsed = SystemClock.elapsedRealtime() - refreshStartedAt
            if (elapsed >= 250L) Log.w("Dos4AllPerf", "refreshLibrary elapsed=${elapsed}ms source=$dosCatalogSource")
        }
    }

    private fun refreshLibraryContent() {
        val renderStartedAt = SystemClock.elapsedRealtime()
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
        val query = libraryQuery.text.toString().trim()
        val orderedGames = if (usesDosGameLauncher() && dosCatalogSource != "LOCAL") {
            emptyList()
        } else {
            val localItems = selectLibraryItems(
                games, installed, state, libraryFilter, query,
                if (usesDosGameLauncher()) false else alphabeticalSort
            )
            if (usesDosGameLauncher()) sortDosCatalogue(
                localItems.filter { matchesDosCatalogueFilter(it.id, state.favoriteIds, yearFromGameTitle(it.title)) },
                id = { it.id },
                name = { it.title },
                size = {
                    when (it) {
                        is LibraryItem.Imported -> File(bundleDirectory, it.game.fileName).length()
                        is LibraryItem.Installed -> it.game.bytes
                    }
                },
                year = { yearFromGameTitle(it.title) }
            ) else localItems
        }
        val retroClassicGames = if (usesDosGameLauncher() && dosCatalogSource == "RGB") {
            preparedClassicCatalogueGames
        } else emptyList()
        val selectedClassicPosition = retroClassicGames.indexOfFirst {
            "classicdosgames:" + it.id == selectedClassicGameId
        }
        if (selectedClassicPosition >= retroClassicShown) {
            retroClassicShown = minOf(((selectedClassicPosition / 60) + 1) * 60, retroClassicGames.size)
        }
        val retroClassicVisibleGames = retroClassicGames.take(retroClassicShown)
        val allRetroExoGames = if (usesDosGameLauncher() && dosCatalogSource == "EXODOS") {
            preparedExoCatalogueEntries
        } else emptyList()
        val retroExoGames = allRetroExoGames.take(retroExoShown)
        dosAllGameIds = when {
            usesDosGameLauncher() && dosCatalogSource == "EXODOS" -> allRetroExoGames.map { it.id }
            usesDosGameLauncher() && dosCatalogSource == "RGB" ->
                retroClassicGames.map { "classicdosgames:" + it.id }
            usesDosGameLauncher() -> orderedGames.map { it.id }
            else -> emptyList()
        }
        dosVisibleGameIds = when {
            usesDosGameLauncher() && dosCatalogSource == "EXODOS" -> retroExoGames.map { it.id }
            usesDosGameLauncher() && dosCatalogSource == "RGB" ->
                retroClassicVisibleGames.map { "classicdosgames:" + it.id }
            else -> dosAllGameIds
        }
        visibleGames = orderedGames
        val catalogueCount = when {
            usesDosGameLauncher() && dosCatalogSource == "EXODOS" -> allRetroExoGames.size
            usesDosGameLauncher() && dosCatalogSource == "RGB" -> retroClassicGames.size
            else -> orderedGames.size
        }
        dosCatalogueCount?.text = "(" + catalogueCount + ")"
        dosCatalogueTitle?.text = when (dosCatalogSource) {
            "EXODOS" -> "GAME CATALOGUE  ·  eXoDOS"
            "RGB" -> "GAME CATALOGUE  ·  RGB CLASSIC"
            else -> "GAME CATALOGUE  ·  LOCAL"
        }
        localGames.columnCount = localGridColumnCount()
        dosTableHeader?.visibility = if (usesDosGameLauncher() && !dosGridView) View.VISIBLE else View.GONE
        dosCatalogueArrows?.visibility = if (usesDosGameLauncher() && !dosGridView) View.VISIBLE else View.GONE
        localViewToggle.text = if (localListView) "L" else "G"
        localViewToggle.contentDescription = if (localListView) "List view" else "Grid view"
        if (initialDosCatalogueSelectionPending && usesDosGameLauncher()) {
            val firstInitialId = when (dosCatalogSource) {
                "EXODOS" -> allRetroExoGames.firstOrNull()?.id
                "RGB" -> retroClassicGames.firstOrNull()?.let { "classicdosgames:" + it.id }
                else -> orderedGames.firstOrNull()?.id
            }
            if (firstInitialId != null) {
                selectedLocalGameId = null
                selectedClassicGameId = null
                selectedExoDosId = null
                when (dosCatalogSource) {
                    "EXODOS" -> selectedExoDosId = firstInitialId
                    "RGB" -> selectedClassicGameId = firstInitialId
                    else -> selectedLocalGameId = firstInitialId
                }
                initialDosCatalogueSelectionPending = false
            }
        }
        if (selectedExoDosId != null && allRetroExoGames.none { it.id == selectedExoDosId }) {
            selectedExoDosId = null
        }
        if (selectedClassicGameId != null && retroClassicGames.none {
            "classicdosgames:" + it.id == selectedClassicGameId
        }) selectedClassicGameId = null
        if (selectedExoDosId == null && selectedClassicGameId == null &&
            (selectedLocalGameId == null || orderedGames.none { it.id == selectedLocalGameId })) {
            if (retroExoGames.isNotEmpty()) {
                selectedExoDosId = retroExoGames.first().id
                selectedLocalGameId = null
            } else {
                selectedLocalGameId = orderedGames.firstOrNull()?.id
            }
        }
        if (selectedLocalGameId == null && selectedClassicGameId == null &&
            selectedExoDosId == null && orderedGames.isEmpty()) {
            retroClassicGames.firstOrNull()?.let {
                selectedClassicGameId = "classicdosgames:" + it.id
            } ?: retroExoGames.firstOrNull()?.let { selectedExoDosId = it.id }
        }
        val selected = if (selectedClassicGameId == null && selectedExoDosId == null) {
            orderedGames.firstOrNull { it.id == selectedLocalGameId }
        } else null

        val chosenClassic = retroClassicGames.firstOrNull {
            "classicdosgames:" + it.id == selectedClassicGameId
        }
        val chosenExo = allRetroExoGames.firstOrNull { it.id == selectedExoDosId }
        refreshRetroDetails(selected, state, chosenClassic, chosenExo)

        if (orderedGames.isEmpty() && retroClassicGames.isEmpty() && allRetroExoGames.isEmpty() &&
            games.isEmpty() && installed.isEmpty()) {
            localGames.addView(text(
                "No local games yet. Import a bundle or save a supported online game.",
                16f,
                0xFFD4DAE3.toInt()
            ), margin(top = 8))
            return
        }
        if (orderedGames.isEmpty() && retroClassicGames.isEmpty() && allRetroExoGames.isEmpty()) {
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
        val columns = localGridColumnCount()
        orderedGames.forEachIndexed { index, game ->
            val position = retroExoGames.size + index
            val selectedCard = game.id == selectedLocalGameId
            if (usesDosGameLauncher() && !dosGridView) {
                localGames.addView(dosCatalogueRow(game, selectedCard, state),
                    GridLayout.LayoutParams(
                        GridLayout.spec(position),
                        GridLayout.spec(0, GridLayout.FILL, 1f)
                    ).apply {
                        width = -1
                        height = dp(22)
                        setMargins(0, 0, 0, 0)
                    })
                return@forEachIndexed
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(5), dp(5), dp(5), dp(5))
                background = GradientDrawable().apply {
                    setColor(if (selectedCard) 0xFF102D50.toInt() else 0xFF111E32.toInt())
                    cornerRadius = dp(11).toFloat()
                    setStroke(dp(if (selectedCard) 2 else 1),
                        if (selectedCard) 0xFF27B4FF.toInt() else 0xFF2B405F.toInt())
                }
                elevation = dp(if (selectedCard) 6 else 1).toFloat()
                isFocusable = true
                isClickable = true
                contentDescription = game.title + ". Select for details."
                setOnClickListener {
                    retroUserSelectedGame = true
                    selectedClassicGameId = null
                    selectedExoDosId = null
                    selectedLocalGameId = game.id
                    refreshLibrary()
                }
            }
            val artwork = FrameLayout(this).apply {
                background = retroSurface(0xFF020711.toInt(), 0xFF243B5A.toInt(), 6)
            }
            val fallback = TextView(this).apply {
                text = game.title.take(22).uppercase()
                textSize = 13f
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.create("sans-serif-black", 1)
                setTextColor(0xFFD0DDF0.toInt())
                contentDescription = "Artwork unavailable"
            }
            artwork.addView(fallback, FrameLayout.LayoutParams(-1, -1))
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "Artwork for " + game.title
                tag = when (game) {
                    is LibraryItem.Imported -> PendingImportedArtwork(game.game)
                    is LibraryItem.Installed -> PendingInstalledArtwork(game.game)
                }
            }
            artwork.addView(image, FrameLayout.LayoutParams(-1, -1))
            card.addView(artwork, LinearLayout.LayoutParams(-1, dp(if (localListView) 84 else 104)).apply {
                bottomMargin = dp(5)
            })

            val compatibility = GameCompatibility.fromStorage(
                gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(game.id), null))
            val badgeLabel = when (compatibility) {
                GameCompatibility.WORKING -> "Working"
                GameCompatibility.NOT_WORKING -> "Not Working"
                GameCompatibility.UNKNOWN -> "Unknown"
            }
            val badgeColor = retroCompatibilityAccent(compatibility)
            val badge = TextView(this).apply {
                tag = "compatibility-pixel-badge"
                text = when (compatibility) { GameCompatibility.WORKING -> "OK"; GameCompatibility.NOT_WORKING -> "NO"; GameCompatibility.UNKNOWN -> "?" }
                textSize = 11f
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFF071326.toInt())
                background = retroSurface(badgeColor, 0xFF071326.toInt(), 0)
                setOnClickListener {
                    showGameCompatibilityPicker(game.id, game.title) { refreshLibrary() }
                }
            }
            card.addView(badge, LinearLayout.LayoutParams(dp(38), dp(22)).apply { gravity = Gravity.CENTER; bottomMargin = dp(4) })
            val titleView = TextView(this).apply {
                text = game.title
                textSize = 12f
                maxLines = 2
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFFF1F5FC.toInt())
            }
            applyFavouriteStar(titleView, game.id in state.favoriteIds)
            card.addView(titleView, LinearLayout.LayoutParams(-1, -2))
            val source = when (game) {
                is LibraryItem.Imported -> "Imported · " + game.game.fileName.take(12)
                is LibraryItem.Installed -> if (installedInstaller.isComplete(game.game))
                    "Installed · " + game.game.sourceLabel else "Incomplete install"
            }
            card.addView(TextView(this).apply {
                text = source
                textSize = 10f
                maxLines = 1
                gravity = Gravity.CENTER
                setTextColor(0xFF9BAFC9.toInt())
            }, margin(top = 2, bottom = 2))

            val params = retroGridParams(position, columns)
            localGames.addView(card, params)
        }
        retroClassicVisibleGames.forEachIndexed { classicIndex, classic ->
            val gameId = "classicdosgames:" + classic.id
            val position = retroExoGames.size + orderedGames.size + classicIndex
            val selectedCard = gameId == selectedClassicGameId
            if (usesDosGameLauncher() && !dosGridView) {
                localGames.addView(dosClassicCatalogueRow(classic, selectedCard, position, state),
                    GridLayout.LayoutParams(
                        GridLayout.spec(position),
                        GridLayout.spec(0, GridLayout.FILL, 1f)
                    ).apply {
                        width = -1
                        height = dp(22)
                        setMargins(0, 0, 0, 0)
                    })
                return@forEachIndexed
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(5), dp(5), dp(5), dp(5))
                background = GradientDrawable().apply {
                    setColor(if (selectedCard) 0xFF102D50.toInt() else 0xFF111E32.toInt())
                    cornerRadius = dp(11).toFloat()
                    setStroke(dp(if (selectedCard) 2 else 1),
                        if (selectedCard) 0xFF27B4FF.toInt() else 0xFF2B405F.toInt())
                }
                elevation = dp(if (selectedCard) 6 else 1).toFloat()
                isFocusable = true
                isClickable = true
                contentDescription = classic.title + ". Select for details."
                setOnClickListener {
                    retroUserSelectedGame = true
                    selectedLocalGameId = null
                    selectedExoDosId = null
                    selectedClassicGameId = gameId
                    refreshLibrary()
                }
            }
            val artwork = FrameLayout(this).apply {
                background = retroSurface(0xFF020711.toInt(), 0xFF243B5A.toInt(), 6)
            }
            val fallback = TextView(this).apply {
                text = classic.title.take(22).uppercase()
                textSize = 13f
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.create("sans-serif-black", 1)
                setTextColor(0xFFD0DDF0.toInt())
                contentDescription = "Artwork unavailable"
            }
            artwork.addView(fallback, FrameLayout.LayoutParams(-1, -1))
            classic.thumbnailUrl?.let { url ->
                val image = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    contentDescription = "Artwork for " + classic.title
                    tag = PendingThumbnail(url)
                }
                artwork.addView(image, FrameLayout.LayoutParams(-1, -1))
            }
            card.addView(artwork, LinearLayout.LayoutParams(-1, dp(if (localListView) 84 else 104)).apply {
                bottomMargin = dp(5)
            })

            val compatibility = GameCompatibility.fromStorage(
                gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(gameId), null))
            val badgeLabel = when (compatibility) {
                GameCompatibility.WORKING -> "Working"
                GameCompatibility.NOT_WORKING -> "Not Working"
                GameCompatibility.UNKNOWN -> "Unknown"
            }
            val badgeColor = retroCompatibilityAccent(compatibility)
            card.addView(TextView(this).apply {
                tag = "compatibility-pixel-badge"
                text = when (compatibility) { GameCompatibility.WORKING -> "OK"; GameCompatibility.NOT_WORKING -> "NO"; GameCompatibility.UNKNOWN -> "?" }
                textSize = 11f
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFF071326.toInt())
                background = retroSurface(badgeColor, 0xFF071326.toInt(), 0)
                setOnClickListener {
                    showGameCompatibilityPicker(gameId, classic.title) { refreshLibrary() }
                }
            }, LinearLayout.LayoutParams(dp(38), dp(22)).apply { gravity = Gravity.CENTER; bottomMargin = dp(4) })
            val titleView = TextView(this).apply {
                text = classic.title
                textSize = 12f
                maxLines = 2
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.create("sans-serif", 1)
                setTextColor(0xFFF1F5FC.toInt())
            }
            applyFavouriteStar(titleView, gameId in state.favoriteIds)
            card.addView(titleView, LinearLayout.LayoutParams(-1, -2))
            card.addView(TextView(this).apply {
                text = "RGB Classic Games · " + classic.licenseClass
                textSize = 10f
                maxLines = 1
                gravity = Gravity.CENTER
                setTextColor(0xFF9BAFC9.toInt())
            }, margin(top = 2, bottom = 2))

            val params = retroGridParams(position, columns)
            localGames.addView(card, params)
        }
        retroExoGames.forEachIndexed { index, entry ->
            if (usesDosGameLauncher() && !dosGridView) {
                localGames.addView(dosExoCatalogueRow(entry, entry.id == selectedExoDosId, index, state),
                    GridLayout.LayoutParams(
                        GridLayout.spec(index),
                        GridLayout.spec(0, GridLayout.FILL, 1f)
                    ).apply {
                        width = -1
                        height = dp(22)
                        setMargins(0, 0, 0, 0)
                    })
            } else {
                localGames.addView(dosExoCatalogueCard(entry, state), retroGridParams(index, columns))
            }
        }
        if (retroExoGames.size < allRetroExoGames.size) {
            addExoLoadMoreButton(retroExoGames.size + orderedGames.size + retroClassicGames.size, columns)
        }
        if (retroClassicVisibleGames.size < retroClassicGames.size) {
            addClassicLoadMoreButton(retroExoGames.size + orderedGames.size + retroClassicVisibleGames.size, columns)
        }
        localGames.post { loadVisibleThumbnails() }
        if (usesDosGameLauncher() && !dosGridView) applyDosCatalogueSelectionHighlight()
        if (usesDosGameLauncher() && dosInitialGameFocusPending &&
            (retroExoGames.isNotEmpty() || retroClassicGames.isNotEmpty() || orderedGames.isNotEmpty())) {
            dosInitialGameFocusPending = false
            localGames.post {
                localGames.getChildAt(0)?.let { firstGame ->
                    if (dosGridView) firstGame.requestFocus()
                    localGamesScroll.scrollTo(0, 0)
                }
            }
        }
        if (::home.isInitialized) {
            applyLauncherTheme(localGames)
            applyLauncherTheme(localDetails)
        }
        val renderElapsed = SystemClock.elapsedRealtime() - renderStartedAt
        if (renderElapsed >= 120L) Log.w("Dos4AllPerf", "refresh render=${renderElapsed}ms source=$dosCatalogSource")
    }

    private fun dosExoCatalogueCard(entry: ExoDosEntry, state: LibraryActivityState): View {
        val selectedCard = entry.id == selectedExoDosId
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), dp(5), dp(5), dp(5))
            background = GradientDrawable().apply {
                setColor(if (selectedCard) 0xFF102D50.toInt() else 0xFF111E32.toInt())
                cornerRadius = dp(11).toFloat()
                setStroke(dp(if (selectedCard) 2 else 1),
                    if (selectedCard) 0xFF27B4FF.toInt() else 0xFF2B405F.toInt())
            }
            elevation = dp(if (selectedCard) 6 else 1).toFloat()
            isFocusable = true
            isClickable = true
            contentDescription = entry.title + ". Select for details."
            setOnClickListener {
                retroUserSelectedGame = true
                selectedLocalGameId = null
                selectedClassicGameId = null
                selectedExoDosId = entry.id
                refreshLibrary()
            }
        }
        val artwork = FrameLayout(this).apply {
            background = retroSurface(0xFF020711.toInt(), 0xFF243B5A.toInt(), 6)
        }
        val fallback = TextView(this).apply {
            text = entry.title.take(22).uppercase()
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-black", 1)
            setTextColor(0xFFD0DDF0.toInt())
        }
        artwork.addView(fallback, FrameLayout.LayoutParams(-1, -1))
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Cover art for " + entry.title
            tag = PendingThumbnail("exodos-art:" + entry.id)
        }
        artwork.addView(image, FrameLayout.LayoutParams(-1, -1))
        card.addView(artwork, LinearLayout.LayoutParams(-1, dp(if (localListView) 84 else 104)).apply {
            bottomMargin = dp(5)
        })
        val compatibility = gameCompatibility(entry)
        val badgeColor = retroCompatibilityAccent(compatibility)
        card.addView(TextView(this).apply {
            tag = "compatibility-pixel-badge"
            text = when (compatibility) {
                GameCompatibility.WORKING -> "OK"
                GameCompatibility.NOT_WORKING -> "NO"
                GameCompatibility.UNKNOWN -> "?"
            }
            textSize = 11f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("sans-serif", 1)
            setTextColor(0xFF071326.toInt())
            background = retroSurface(badgeColor, 0xFF071326.toInt(), 0)
            setOnClickListener { showGameCompatibilityPicker(entry.id, entry.title) { refreshLibrary() } }
        }, LinearLayout.LayoutParams(dp(38), dp(22)).apply {
            gravity = Gravity.CENTER
            bottomMargin = dp(4)
        })
        val titleView = TextView(this).apply {
            text = entry.title.removeSuffix(entry.year?.let { " (" + it + ")" } ?: "")
            textSize = 12f
            maxLines = 2
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("sans-serif", 1)
            setTextColor(0xFFF1F5FC.toInt())
        }
        applyFavouriteStar(titleView, entry.id in state.favoriteIds)
        card.addView(titleView, LinearLayout.LayoutParams(-1, -2))
        card.addView(TextView(this).apply {
            text = (entry.year?.toString() ?: "Year unknown") + " ? " +
                if (entry.size > 0) formatBytes(entry.size) else "Size unknown"
            textSize = 10f
            maxLines = 1
            gravity = Gravity.CENTER
            setTextColor(0xFF9BAFC9.toInt())
        }, margin(top = 2, bottom = 2))
        if (entry.unavailable != null) {
            card.addView(TextView(this).apply {
                text = "Unavailable"
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(0xFFFFA59C.toInt())
            })
        }
        return card
    }

    private fun addExoLoadMoreButton(position: Int, columns: Int) {
        val more = Button(this).apply {
            tag = "dos-exo-load-more"
            text = "Load More eXoDOS Games"
            isAllCaps = false
            textSize = 12f
            typeface = android.graphics.Typeface.create("sans-serif", 1)
            setTextColor(0xFFEAF1FB.toInt())
            background = retroSurface(0xFF132D4D.toInt(), 0xFF327DBD.toInt(), 8)
            setOnClickListener {
                if (usesDosGameLauncher() && dosCatalogSource == "EXODOS") {
                    appendMoreExoDosGames()
                } else {
                    val count = if (dosCatalogSource == "EXODOS") preparedExoCatalogueEntries.size
                        else exoIndex?.entries?.size ?: retroExoShown
                    retroExoShown = (retroExoShown + 60).coerceAtMost(count)
                    refreshLibrary()
                }
            }
        }
        localGames.addView(more, retroGridParams(position, columns).apply {
            height = dp(48)
        })
    }

    private fun appendMoreExoDosGames() {
        if (!usesDosGameLauncher() || dosCatalogSource != "EXODOS" ||
            !::localGames.isInitialized || localGames.childCount == 0) return
        val entries = preparedExoCatalogueEntries
        val first = retroExoShown.coerceIn(0, entries.size)
        val end = minOf(first + 60, entries.size)
        if (first >= end) return

        val startedAt = SystemClock.elapsedRealtime()
        val oldMoreIndex = localGames.childCount - 1
        val oldMore = localGames.getChildAt(oldMoreIndex)
        if (oldMore.tag != "dos-exo-load-more") {
            Log.w("Dos4AllPerf", "incremental eXoDOS append could not find trailing Load More control; using safe refresh")
            retroExoShown = end
            refreshLibrary()
            return
        }
        localGames.removeViewAt(oldMoreIndex)
        val state = try {
            activityState.snapshot()
        } catch (error: Exception) {
            localGames.addView(oldMore, retroGridParams(first, localGridColumnCount()))
            showError("Could not read library activity", error)
            return
        }
        val columns = localGridColumnCount().coerceAtLeast(1)
        localGames.columnCount = columns
        for (index in first until end) {
            val entry = entries[index]
            val item: View
            val params: GridLayout.LayoutParams
            if (!dosGridView) {
                item = dosExoCatalogueRow(entry, entry.id == selectedExoDosId, index, state)
                params = GridLayout.LayoutParams(
                    GridLayout.spec(index), GridLayout.spec(0, GridLayout.FILL, 1f)
                ).apply {
                    width = -1
                    height = dp(22)
                    setMargins(0, 0, 0, 0)
                }
            } else {
                item = dosExoCatalogueCard(entry, state)
                params = retroGridParams(index, columns)
            }
            localGames.addView(item, params)
            applyLauncherTheme(item)
        }
        retroExoShown = end
        dosVisibleGameIds = entries.take(end).map { it.id }
        if (end < entries.size) addExoLoadMoreButton(end, columns)
        localGames.post { loadVisibleThumbnails() }
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        Log.i("Dos4AllPerf", "eXoDOS incremental append added=${end - first} loaded=$end total=${entries.size} grid=$dosGridView elapsed=${elapsed}ms children=${localGames.childCount}")
    }

    private fun dosClassicCatalogueCard(game: ClassicDosGame, state: LibraryActivityState): View {
        val gameId = "classicdosgames:" + game.id
        val selectedCard = gameId == selectedClassicGameId
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), dp(5), dp(5), dp(5))
            background = GradientDrawable().apply {
                setColor(if (selectedCard) 0xFF102D50.toInt() else 0xFF111E32.toInt())
                cornerRadius = dp(11).toFloat()
                setStroke(dp(if (selectedCard) 2 else 1),
                    if (selectedCard) 0xFF27B4FF.toInt() else 0xFF2B405F.toInt())
            }
            elevation = dp(if (selectedCard) 6 else 1).toFloat()
            isFocusable = true
            isClickable = true
            contentDescription = game.title + ". Select for details."
            setOnClickListener {
                retroUserSelectedGame = true
                selectedLocalGameId = null
                selectedExoDosId = null
                selectedClassicGameId = gameId
                refreshLibrary()
            }
        }
        val artwork = FrameLayout(this).apply {
            background = retroSurface(0xFF020711.toInt(), 0xFF243B5A.toInt(), 6)
        }
        val fallback = TextView(this).apply {
            text = game.title.take(22).uppercase()
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-black", 1)
            setTextColor(0xFFD0DDF0.toInt())
            contentDescription = "Artwork unavailable"
        }
        artwork.addView(fallback, FrameLayout.LayoutParams(-1, -1))
        game.thumbnailUrl?.let { url ->
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "Artwork for " + game.title
                tag = PendingThumbnail(url)
            }
            artwork.addView(image, FrameLayout.LayoutParams(-1, -1))
        }
        card.addView(artwork, LinearLayout.LayoutParams(-1, dp(if (localListView) 84 else 104)).apply {
            bottomMargin = dp(5)
        })
        val compatibility = GameCompatibility.fromStorage(
            gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(gameId), null)
        )
        card.addView(TextView(this).apply {
            tag = "compatibility-pixel-badge"
            text = when (compatibility) {
                GameCompatibility.WORKING -> "OK"
                GameCompatibility.NOT_WORKING -> "NO"
                GameCompatibility.UNKNOWN -> "?"
            }
            textSize = 11f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("sans-serif", 1)
            setTextColor(0xFF071326.toInt())
            background = retroSurface(retroCompatibilityAccent(compatibility), 0xFF071326.toInt(), 0)
            setOnClickListener {
                showGameCompatibilityPicker(gameId, game.title) { refreshLibrary() }
            }
        }, LinearLayout.LayoutParams(dp(38), dp(22)).apply {
            gravity = Gravity.CENTER
            bottomMargin = dp(4)
        })
        val title = TextView(this).apply {
            text = game.title
            textSize = 12f
            maxLines = 2
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("sans-serif", 1)
            setTextColor(0xFFF1F5FC.toInt())
        }
        applyFavouriteStar(title, gameId in state.favoriteIds)
        card.addView(title, LinearLayout.LayoutParams(-1, -2))
        card.addView(TextView(this).apply {
            text = "RGB Classic Games ? " + game.licenseClass
            textSize = 10f
            maxLines = 1
            gravity = Gravity.CENTER
            setTextColor(0xFF9BAFC9.toInt())
        }, margin(top = 2, bottom = 2))
        return card
    }

    private fun addClassicLoadMoreButton(position: Int, columns: Int) {
        val more = Button(this).apply {
            tag = "dos-rgb-load-more"
            text = "Load More RGB Classic Games"
            isAllCaps = false
            textSize = 12f
            typeface = android.graphics.Typeface.create("sans-serif", 1)
            setTextColor(0xFFEAF1FB.toInt())
            background = retroSurface(0xFF132D4D.toInt(), 0xFF327DBD.toInt(), 8)
            setOnClickListener { appendMoreClassicGames() }
        }
        localGames.addView(more, retroGridParams(position, columns).apply { height = dp(48) })
    }

    private fun appendMoreClassicGames() {
        if (!usesDosGameLauncher() || dosCatalogSource != "RGB" ||
            !::localGames.isInitialized || localGames.childCount == 0) return
        val entries = preparedClassicCatalogueGames
        val first = retroClassicShown.coerceIn(0, entries.size)
        val end = minOf(first + 60, entries.size)
        if (first >= end) return
        val startedAt = SystemClock.elapsedRealtime()
        val oldMoreIndex = localGames.childCount - 1
        val oldMore = localGames.getChildAt(oldMoreIndex)
        if (oldMore.tag != "dos-rgb-load-more") {
            Log.w("Dos4AllPerf", "incremental RGB append could not find trailing Load More control; using safe refresh")
            retroClassicShown = end
            refreshLibrary()
            return
        }
        localGames.removeViewAt(oldMoreIndex)
        val state = try {
            activityState.snapshot()
        } catch (error: Exception) {
            localGames.addView(oldMore, retroGridParams(first, localGridColumnCount()))
            showError("Could not read library activity", error)
            return
        }
        val columns = localGridColumnCount().coerceAtLeast(1)
        localGames.columnCount = columns
        for (index in first until end) {
            val game = entries[index]
            val gameId = "classicdosgames:" + game.id
            val item: View
            val params: GridLayout.LayoutParams
            if (!dosGridView) {
                item = dosClassicCatalogueRow(game, gameId == selectedClassicGameId, index, state)
                params = GridLayout.LayoutParams(
                    GridLayout.spec(index), GridLayout.spec(0, GridLayout.FILL, 1f)
                ).apply {
                    width = -1
                    height = dp(22)
                    setMargins(0, 0, 0, 0)
                }
            } else {
                item = dosClassicCatalogueCard(game, state)
                params = retroGridParams(index, columns)
            }
            localGames.addView(item, params)
            applyLauncherTheme(item)
        }
        retroClassicShown = end
        dosVisibleGameIds = entries.take(end).map { "classicdosgames:" + it.id }
        if (end < entries.size) addClassicLoadMoreButton(end, columns)
        localGames.post { loadVisibleThumbnails() }
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        Log.i("Dos4AllPerf", "RGB incremental append added=${end - first} loaded=$end total=${entries.size} grid=$dosGridView elapsed=${elapsed}ms children=${localGames.childCount}")
    }

    private fun retroGridParams(position: Int, columns: Int): GridLayout.LayoutParams =
        GridLayout.LayoutParams(
            GridLayout.spec(position / columns),
            GridLayout.spec(position % columns, GridLayout.FILL, 1f)
        ).apply {
            width = 0
            height = ViewGroup.LayoutParams.WRAP_CONTENT
            setMargins(dp(4), dp(4), dp(4), dp(4))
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
                Log.i("Dos4All", "eXoDOS dashboard index contains " + loaded.entries.size + " entries")
                if (!retroUserSelectedGame && loaded.entries.isNotEmpty()) {
                    selectedLocalGameId = null
                    selectedClassicGameId = null
                    // Let refreshLibrary select the first entry in the active sorted/filtered view.
                    // The raw provider index order can differ from the visible catalogue order.
                    selectedExoDosId = null
                }
                if (::localGames.isInitialized && ::retroShell.isInitialized && retroShell.visibility == View.VISIBLE) {
                    refreshLibrary()
                }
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
        if (::home.isInitialized) applyLauncherTheme(exoResults)
        appendExoDosGames()
    }

    private fun appendExoDosGames() {
        val index = exoIndex ?: return
        val grid = exoGrid ?: return
        if (exoShown >= exoMatches.size) return
        val columns = grid.columnCount
        val cardWidth = dp((resources.configuration.screenWidthDp - 48).coerceAtLeast(1) / columns - 8)
        val firstNewChild = grid.childCount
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
        for (childIndex in firstNewChild until grid.childCount) {
            applyLauncherTheme(grid.getChildAt(childIndex))
        }
        grid.post { loadVisibleThumbnails() }
    }

    private fun gameCompatibility(entry: ExoDosEntry): GameCompatibility =
        GameCompatibility.fromStorage(
            gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(entry.id), null)
        )

    private fun showExoDosDetail(entry: ExoDosEntry, index: ExoDosIndex) {
        exoDetailPage?.let { root.removeView(it) }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            background = if (usesDosGameLauncher()) dosAnsiPanelDrawable(0xFF000724.toInt())
                else android.graphics.drawable.ColorDrawable(0xFF0B1220.toInt())
        }.also { if (usesDosGameLauncher()) styleDosPanelShadow(it) }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(24))
            background = if (usesDosGameLauncher()) android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
                else android.graphics.drawable.ColorDrawable(0xFF0B1220.toInt())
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
            foreground = if (usesDosGameLauncher()) {
                dosAnsiPanelDrawable(android.graphics.Color.TRANSPARENT, 0xFFB9822D.toInt(), darkerFrameStroke(0xFFB9822D.toInt()))
            } else GradientDrawable().apply {
                setColor(android.graphics.Color.TRANSPARENT); setStroke(dp(1), 0xFFB9822D.toInt())
            }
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
        val statusLine = text("COMPATIBILITY  //  ${status.label.uppercase()}", 12f, status.foregroundColor, true)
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
            background = if (usesDosGameLauncher()) {
                dosAnsiPanelDrawable(0xFF152338.toInt(), 0xFF354D68.toInt(), darkerFrameStroke(0xFF354D68.toInt()))
            } else GradientDrawable().apply {
                setColor(0xFF152338.toInt()); cornerRadius = dp(4).toFloat(); setStroke(dp(1), 0xFF354D68.toInt())
            }
        }.also { if (usesDosGameLauncher()) styleDosPanelShadow(it) }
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
        actions.addView(button("SET COMPATIBILITY  //  ${status.label.uppercase()}").apply {
            setOnClickListener { showGameCompatibilityPicker(entry.id, entry.title) { selected ->
                statusLine.text = "COMPATIBILITY  //  ${selected.label.uppercase()}"
                statusLine.setTextColor(selected.foregroundColor)
                text = "SET COMPATIBILITY  //  ${selected.label.uppercase()}"
            } }
        }, margin(bottom = 8))
        actions.addView(button("VIEW SOURCE ON INTERNET ARCHIVE").apply {
            setOnClickListener { openProviderPage(ExoDosProvider.SOURCE_URL, "Internet Archive") }
        })
        page.addView(actions)
        scroll.addView(page)
        exoDetailPage = scroll
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        scroll.post { loadThumbnail("exodos-art:${entry.id}", cover, coverFallback,
            priority = PriorityArtworkExecutor.VISIBLE_PRIORITY) }
        try {
            artworkExecutor.execute {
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
        dosAlertDialogBuilder()
            .setTitle("Set compatibility · $title")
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
            showError("Could not save game compatibility status", IOException("Preferences could not be written."))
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
        // A translator rejection is not evidence that the DOS game itself is incompatible.
        // Keep the diagnostic, but never downgrade the catalogue rating for this class of failure.
        val autoMarked = false
        if (allowAutomaticCompatibilityFlag && unsupported) {
            android.util.Log.i("Dos4AllDiagnostics", "Leaving compatibility unchanged after a translator limitation for $gameId")
        }
        val classification = when {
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
            dosAlertDialogBuilder()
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
            dosAlertDialogBuilder().setTitle(entry.title).setMessage(reason)
                .setPositiveButton("OK", null)
                .setNeutralButton("Source") { _, _ -> openProviderPage(ExoDosProvider.SOURCE_URL, "Internet Archive") }
                .show()
            return
        }
        dosAlertDialogBuilder()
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
                    (page.yearFilter?.let { " (years $it-" + (currentArchiveMaxYear ?: "Any") + ")" } ?: ""),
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
                val approvalDialog = dosAlertDialogBuilder()
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton(positiveLabel) { _, _ -> resolve(true) }
                    .setNegativeButton("Cancel") { _, _ -> resolve(false) }
                    .setOnDismissListener { resolve(false) }
                    .show()
                styleDosAnsiDialogButtons(approvalDialog, positiveAction = "dos-action-install", neutralAction = null, negativeAction = "dos-action-details")
                dialog.set(approvalDialog)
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
                        is ArchiveCompatibility.Unavailable -> dosAlertDialogBuilder()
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
        val dialog = dosAlertDialogBuilder()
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
        dosAlertDialogBuilder()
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

    private fun prepareLocalLaunch(id: String, title: String, file: File, prepare: () -> Unit = {}, ready: () -> Unit) {
        providerLaunchQueue.clear()
        val generation = ++hostedLoadGeneration
        stagedLocalUrl = null
        home.visibility = View.GONE
        player.visibility = View.VISIBLE
        applyImmersiveMode(true)
        showPlayerLoading(title, "Preparing game…")
        Thread({
            try {
                prepare()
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
                    if (::localGames.isInitialized && ::retroShell.isInitialized && retroShell.visibility == View.VISIBLE) {
                        refreshLibrary()
                    }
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
        if (::home.isInitialized) applyLauncherTheme(classicStatus)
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
        val firstNewChild = classicGrid.childCount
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
        for (childIndex in firstNewChild until classicGrid.childCount) {
            applyLauncherTheme(classicGrid.getChildAt(childIndex))
        }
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

    // Coalesce layout/scroll callbacks to one bounded visible-range scan per display frame.
    private fun loadVisibleThumbnails() {
        if (thumbnailScanScheduled || activityDestroyed || !::root.isInitialized) return
        thumbnailScanScheduled = true
        root.postOnAnimation {
            thumbnailScanScheduled = false
            if (activityDestroyed || isFinishing || isDestroyed) return@postOnAnimation
            loadVisibleThumbnailsNow()
        }
    }

    /** Binary-search row-major GridLayout children using their screen-space top bounds. */
    private fun visibleGridChildRange(
        grid: GridLayout,
        viewport: android.graphics.Rect,
        margin: Int
    ): IntRange {
        val count = grid.childCount
        if (count == 0) return IntRange.EMPTY
        if (!grid.isLaidOut || !grid.getChildAt(count / 2).isLaidOut) return 0 until count
        val location = IntArray(2)
        grid.getLocationOnScreen(location)
        val firstTop = viewport.top - location[1] - margin
        val lastTop = viewport.bottom - location[1] + margin
        var low = 0
        var high = count
        while (low < high) {
            val middle = (low + high) ushr 1
            if (grid.getChildAt(middle).top < firstTop) low = middle + 1 else high = middle
        }
        val first = low
        high = count
        while (low < high) {
            val middle = (low + high) ushr 1
            if (grid.getChildAt(middle).top <= lastTop) low = middle + 1 else high = middle
        }
        return first until low
    }

    // Prefetch only the viewport and its margin. Previously visible provider images are
    // released as they leave that range, keeping memory use bounded while scrolling.
    private fun loadVisibleThumbnailsNow() {
        if (!::home.isInitialized || !::classicGrid.isInitialized || home.visibility != View.VISIBLE) return
        val scanStartedAt = SystemClock.elapsedRealtime()
        var localRowsVisited = 0
        val viewport = android.graphics.Rect()
        if (!home.getGlobalVisibleRect(viewport)) return
        val margin = viewport.height() / 2
        val location = IntArray(2)
        val prioritizedLoads = mutableListOf<Pair<Int, () -> Unit>>()
        val nearbyArtwork = LinkedHashMap<ImageView, View?>()

        for (grid in listOfNotNull(classicGrid, archiveGrid)) {
            if (!grid.isShown) continue
            for (i in visibleGridChildRange(grid, viewport, margin)) {
                val card = grid.getChildAt(i) as? ViewGroup ?: continue
                val image = card.getChildAt(0) as? ImageView ?: continue
                if (!card.isLaidOut || card.isLayoutRequested) continue
                card.getLocationOnScreen(location)
                val top = location[1]
                val fallback = if (grid === archiveGrid) card.getChildAt(1) else null
                val visible = top + card.height > viewport.top && top < viewport.bottom
                val nearViewport = top + card.height >= viewport.top - margin && top <= viewport.bottom + margin
                if (nearViewport) nearbyArtwork[image] = fallback
                if (!shouldLoadCatalogArtwork(i, nearViewport)) {
                    releaseOffscreenThumbnail(image, fallback)
                    continue
                }
                val pending = image.tag as? PendingThumbnail ?: continue
                val distance = if (visible) 0 else 1
                val verticalDistance = when {
                    top > viewport.bottom -> top - viewport.bottom
                    top + card.height < viewport.top -> viewport.top - (top + card.height)
                    else -> 0
                }
                val priority = distance * 1_000_000 + verticalDistance
                prioritizedLoads += priority to {
                    loadThumbnail(pending.url, image, fallback, pending.retriesRemaining, priority)
                }
            }
        }

        exoGrid?.takeIf { it.isShown }?.let { grid ->
            for (i in visibleGridChildRange(grid, viewport, margin)) {
                val row = grid.getChildAt(i) as? ViewGroup ?: continue
                val artwork = row.getChildAt(0) as? FrameLayout ?: continue
                val image = artwork.getChildAt(1) as? ImageView ?: continue
                if (!row.isLaidOut || row.isLayoutRequested) continue
                row.getLocationOnScreen(location)
                val top = location[1]
                val fallback = artwork.getChildAt(0)
                val visible = top + row.height > viewport.top && top < viewport.bottom
                val nearViewport = top + row.height >= viewport.top - margin && top <= viewport.bottom + margin
                if (nearViewport) nearbyArtwork[image] = fallback
                if (!shouldLoadExoArtwork(nearViewport)) {
                    releaseOffscreenThumbnail(image, fallback)
                    continue
                }
                val pending = image.tag as? PendingThumbnail ?: continue
                val distance = if (visible) 0 else 1
                val verticalDistance = when {
                    top > viewport.bottom -> top - viewport.bottom
                    top + row.height < viewport.top -> viewport.top - (top + row.height)
                    else -> 0
                }
                val priority = distance * 1_000_000 + verticalDistance
                prioritizedLoads += priority to {
                    loadThumbnail(pending.url, image, fallback, pending.retriesRemaining, priority)
                }
            }
        }

        if (::localGames.isInitialized && ::localGamesScroll.isInitialized && localGames.isShown) {
            val range = visibleGridChildRange(localGames, viewport, margin + dp(240))
            for (i in range) {
                val child = localGames.getChildAt(i) as? ViewGroup ?: continue
                localRowsVisited++
                if (!child.isLaidOut || child.isLayoutRequested || child.childCount == 0) continue
                val image: ImageView?
                val fallback: View?
                if (usesDosGameLauncher() && !dosGridView) {
                    image = child.getChildAt(child.childCount - 1) as? ImageView
                    fallback = null
                } else {
                    val artwork = child.getChildAt(0) as? FrameLayout
                    image = artwork?.getChildAt(1) as? ImageView
                    fallback = artwork?.getChildAt(0)
                }
                if (image == null) continue
                child.getLocationOnScreen(location)
                val top = location[1]
                val nearViewport = top + child.height >= viewport.top - margin && top <= viewport.bottom + margin
                if (nearViewport) nearbyArtwork[image] = fallback
                if (!nearViewport) {
                    releaseOffscreenThumbnail(image, fallback)
                    continue
                }
                val visible = top + child.height > viewport.top && top < viewport.bottom
                val distance = if (visible) 0 else 1
                val verticalDistance = when {
                    top > viewport.bottom -> top - viewport.bottom
                    top + child.height < viewport.top -> viewport.top - (top + child.height)
                    else -> 0
                }
                val priority = distance * 1_000_000 + verticalDistance
                when (val pending = image.tag) {
                    is PendingThumbnail -> prioritizedLoads += priority to {
                        loadThumbnail(pending.url, image, fallback, pending.retriesRemaining, priority)
                    }
                    is PendingImportedArtwork -> prioritizedLoads += priority to {
                        loadImportedArtwork(pending.game, image, fallback)
                    }
                    is PendingInstalledArtwork -> prioritizedLoads += priority to {
                        loadInstalledArtwork(pending.game, image, fallback)
                    }
                }
            }
        }

        // Release only the small set of images that was active on the previous frame;
        // off-screen catalogue children are not traversed just to clear their bitmaps.
        val staleImages = activeArtworkTargets.keys.filter { it !in nearbyArtwork || !it.isAttachedToWindow }
        staleImages.forEach { image ->
            releaseOffscreenThumbnail(image, activeArtworkTargets.remove(image))
        }
        activeArtworkTargets.putAll(nearbyArtwork)

        prioritizedLoads.sortBy { it.first }
        prioritizedLoads.forEach { it.second() }
        val scanElapsed = SystemClock.elapsedRealtime() - scanStartedAt
        if (scanElapsed >= 32L) {
            Log.w("Dos4AllPerf", "thumbnail scan elapsed=${scanElapsed}ms localChildrenVisited=$localRowsVisited queued=${prioritizedLoads.size} localChildren=${if (::localGames.isInitialized) localGames.childCount else 0}")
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

    private fun loadImportedArtwork(game: LocalGame, target: ImageView, fallback: View?) {
        if ((target.tag as? PendingImportedArtwork)?.game != game) return
        target.tag = game
        updateArtworkStatus(target, "Loading artwork…", loading = true)
        val cacheKey = "local-bundle-art:" + game.id
        thumbnailCache.get(cacheKey)?.let { cached ->
            if (cached.expiresAt > System.currentTimeMillis()) {
                target.setImageBitmap(cached.bitmap)
                fallback?.visibility = View.GONE
                updateArtworkStatus(target, null)
                return
            }
            thumbnailCache.remove(cacheKey)
        }
        val archive = File(bundleDirectory, game.fileName)
        if (!archive.isFile) {
            updateArtworkStatus(target, "Artwork unavailable")
            return
        }
        val targetWidth = target.width.takeIf { it > dp(8) } ?: dp(220)
        try {
            artworkExecutor.execute {
                val bitmap = try {
                    java.util.zip.ZipFile(archive).use { zip ->
                        val candidates = zip.entries().asSequence()
                            .filter { entry ->
                                !entry.isDirectory &&
                                    entry.size in 16L..(2L * 1024 * 1024) &&
                                    entry.name.substringAfterLast('.', "").lowercase() in
                                        setOf("png", "jpg", "jpeg", "webp")
                            }
                            .sortedBy { entry ->
                                val name = entry.name.lowercase()
                                when {
                                    "cover" in name || "boxart" in name -> 0
                                    "screenshot" in name || "title" in name -> 1
                                    "preview" in name || "artwork" in name || "poster" in name -> 2
                                    else -> 3
                                }
                            }
                            .take(20)
                            .toList()
                        candidates.firstNotNullOfOrNull { entry ->
                            val bytes = zip.getInputStream(entry).use { input ->
                                val output = java.io.ByteArrayOutputStream()
                                val buffer = ByteArray(8192)
                                var total = 0
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    if (total > 2 * 1024 * 1024) break
                                    output.write(buffer, 0, count)
                                }
                                if (total in 16..(2 * 1024 * 1024)) output.toByteArray() else null
                            }
                            bytes?.let { decodeThumbnail(it, targetWidth) }
                        }
                    }
                } catch (error: Exception) {
                    Log.w("Dos4All", "Could not extract artwork from imported bundle " + game.fileName, error)
                    null
                }
                if (bitmap != null) {
                    thumbnailCache.put(cacheKey,
                        ThumbnailMemoryEntry(bitmap, System.currentTimeMillis() + 24L * 60L * 60L * 1000L))
                }
                runOnUiThread {
                    if (target.tag == game && target.isAttachedToWindow) {
                        if (bitmap != null) {
                            target.setImageBitmap(bitmap)
                            fallback?.visibility = View.GONE
                            updateArtworkStatus(target, null)
                        } else {
                            updateArtworkStatus(target, "Artwork unavailable")
                        }
                    }
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            target.tag = PendingImportedArtwork(game)
            updateArtworkStatus(target, "Queued…", loading = true)
        }
    }

    private fun loadInstalledArtwork(game: InstalledGame, target: ImageView, fallback: View?) {
        if ((target.tag as? PendingInstalledArtwork)?.game != game) return
        target.tag = game
        updateArtworkStatus(target, "Loading artwork…", loading = true)
        val source = when {
            game.id.startsWith("internet-archive:") ->
                "archive-screenshot:${game.id.removePrefix("internet-archive:")}"
            game.id.startsWith("classicdosgames:") ->
                classicGames.firstOrNull { "classicdosgames:${it.id}" == game.id }?.thumbnailUrl
            game.id.startsWith("exodos:") -> "exodos-art:${game.id}"
            else -> null
        }
        val targetWidth = target.width.takeIf { it > dp(8) } ?: dp(220)
        try {
            artworkExecutor.execute {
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
                runOnUiThread {
                    if (target.tag == game && target.isAttachedToWindow) {
                        if (bitmap != null) {
                            target.setImageBitmap(bitmap)
                            fallback?.visibility = View.GONE
                            updateArtworkStatus(target, null)
                        } else {
                            updateArtworkStatus(target, "Artwork unavailable")
                        }
                    }
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            target.tag = PendingInstalledArtwork(game)
            updateArtworkStatus(target, "Queued…", loading = true)
        }
    }

    private fun loadThumbnail(
        url: String,
        target: ImageView,
        fallback: View? = null,
        retriesRemaining: Int = 1,
        priority: Int = PriorityArtworkExecutor.DEFAULT_PRIORITY
    ) {
        target.tag = url
        updateArtworkStatus(target, "Loading artwork…", loading = true)
        thumbnailCache.get(url)?.let { entry ->
            if (entry.expiresAt > System.currentTimeMillis()) {
                target.setImageBitmap(entry.bitmap)
                fallback?.visibility = View.GONE
                updateArtworkStatus(target, null)
                return
            }
            thumbnailCache.remove(url)
        }
        val targetWidth = target.width.takeIf { it > dp(8) } ?: classicCardWidth
        try {
            artworkExecutor.execute(Runnable {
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
                                if (target.tag == url && target.isAttachedToWindow && !isFinishing && !isDestroyed) { (fallback as? TextView)?.text = unavailable; updateArtworkStatus(target, unavailable) }
                            }
                            return@Runnable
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
                        if (target.tag == url) { (fallback as? TextView)?.text = "Artwork temporarily unavailable"; updateArtworkStatus(target, if (retriesRemaining > 0) "Retrying artwork…" else "Artwork unavailable", loading = retriesRemaining > 0) }
                    }
                    if (retriesRemaining > 0) target.postDelayed({
                        if (target.isAttachedToWindow && target.tag == url) {
                            target.tag = PendingThumbnail(url, retriesRemaining - 1)
                            loadVisibleThumbnails()
                        }
                    }, 2_000)
                    null
                } ?: return@Runnable
                val (bitmap, expiresAt) = result
                if (expiresAt != null && expiresAt > System.currentTimeMillis()) {
                    thumbnailCache.put(url, ThumbnailMemoryEntry(bitmap, expiresAt))
                }
                runOnUiThread {
                    if (target.tag == url && target.isAttachedToWindow && !isFinishing && !isDestroyed) {
                        target.setImageBitmap(bitmap)
                        fallback?.visibility = View.GONE
                        updateArtworkStatus(target, null)
                    }
                }
            }, priority)
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            target.tag = PendingThumbnail(url, retriesRemaining)
            updateArtworkStatus(target, "Queued…", loading = true)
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
        dosAlertDialogBuilder()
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
            styleDosAnsiDialogButtons(dialog)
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
                        dosAlertDialogBuilder()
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
            dosAlertDialogBuilder().setMessage("A game is already being saved.")
                .setPositiveButton("OK", null).show().also { styleDosAnsiDialogButtons(it, "dos-action-details", null, null) }
            return
        }
        try {
            val existing = installedGames.find(id)
            if (existing != null && installedInstaller.isComplete(existing)) {
                updatePlayerLibraryState()
                dosAlertDialogBuilder().setMessage("$title is already in your library.")
                    .setPositiveButton("OK", null).show().also { styleDosAnsiDialogButtons(it, "dos-action-details", null, null) }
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
        val progress = dosLoadingProgressBar().apply {
            isIndeterminate = true
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
            addView(status)
            addView(progress, margin(top = 12))
        }
        val dialog = dosAlertDialogBuilder()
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
        styleDosAnsiDialogButtons(dialog, positiveAction = null, neutralAction = null, negativeAction = "dos-action-details")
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
        if (!installedInstaller.isComplete(selected)) {
            showError("Incomplete install", IllegalStateException(selected.title + " is missing its files."))
            return
        }
        prepareLocalLaunch(selected.id, selected.title, File(installedDirectory, selected.fileName), prepare = {
            installedInstaller.prepareForLaunch(selected).also {
                if (it != selected) Log.i("Dos4All", "Updated generated Archive startup for " + it.id)
            }
        }) { playInstalledReady(selected) }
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
        applyPlayerOverlayTheme()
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
        applyPlayerOverlayTheme()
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
        applyPlayerOverlayTheme()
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
        applyImmersiveMode(usesDosGameLauncher())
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
        val options = mutableListOf(
            "Control ROM: $control · Change…" to 0,
            "PCM ROM: $pcm · Change…" to 1
        )
        if (hasControl) options += "Remove control ROM" to 2
        if (hasPcm) options += "Remove PCM ROM" to 3
        dosAlertDialogBuilder()
            .setTitle("MT-32 ROMs")
            .setItems(options.map { it.first }.toTypedArray()) { _, index ->
                when (options[index].second) {
                    0 -> {
                        if (mt32Roms.pair() == null) startMt32PairSetup()
                        else launchMt32RomPicker(Mt32RomStore.Kind.CONTROL)
                    }
                    1 -> {
                        if (mt32Roms.pair() == null) startMt32PairSetup()
                        else launchMt32RomPicker(Mt32RomStore.Kind.PCM)
                    }
                    2 -> confirmRemoveMt32Rom(Mt32RomStore.Kind.CONTROL)
                    3 -> confirmRemoveMt32Rom(Mt32RomStore.Kind.PCM)
                }
            }
            .setPositiveButton("Choose both ROMs") { _, _ -> startMt32PairSetup() }
            .setNeutralButton("Info") { _, _ ->
                dosAlertDialogBuilder().setMessage(
                    "Experimental: choose your own compatible full MT-32 or CM-32L control and PCM ROMs. " +
                        "Do not mix the two families: MT-32 needs its 512 KiB PCM ROM; CM-32L needs its 1 MiB PCM ROM. " +
                        "No ROMs are included. Changes apply on the next launch of a game requesting MT-32. If either ROM is missing, the game may fail during startup or report a kernel panic. " +
                        "Audio output and device performance have not yet been verified."
                ).setPositiveButton("OK", null).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun startMt32PairSetup() {
        if (soundFontImportBusy()) return
        mt32PairSetupInProgress = true
        launchMt32RomPicker(Mt32RomStore.Kind.CONTROL)
    }

    private fun launchMt32RomPicker(kind: Mt32RomStore.Kind) {
        mt32PickerKind = kind
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }, REQUEST_MT32_ROM)
        } catch (error: ActivityNotFoundException) {
            mt32PickerKind = null
            mt32PairSetupInProgress = false
            showError("Could not open document picker", error)
        }
    }

    private fun confirmRemoveMt32Rom(kind: Mt32RomStore.Kind) {
        dosAlertDialogBuilder()
            .setTitle("Remove " + kind.name + " ROM?")
            .setMessage("The saved " + kind.name.lowercase() + " ROM will be removed from this device.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove") { _, _ ->
                try {
                    mt32Roms.remove(kind)
                    Toast.makeText(this, kind.name + " ROM removed", Toast.LENGTH_SHORT).show()
                } catch (error: IOException) {
                    showError("Could not remove MT-32 ROM", error)
                }
            }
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
        val dialog = dosAlertDialogBuilder()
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
            if (resultCode != RESULT_OK || kind == null || uri == null) {
                if (mt32PairSetupInProgress) {
                    mt32PairSetupInProgress = false
                    Toast.makeText(
                        this,
                        "MT-32 setup cancelled. ROMs already accepted remain saved, but the pair may be incomplete.",
                        Toast.LENGTH_LONG
                    ).show()
                }
                return
            }

            soundFontImportInProgress = true
            Thread({
                try {
                    val input = contentResolver.openInputStream(uri)
                        ?: throw IOException("Could not open the selected file.")
                    val originalName = contentResolver.query(
                        uri,
                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: kind.fileName

                    mt32Roms.select(kind, input, originalName)
                    val pairSetup = mt32PairSetupInProgress
                    runOnUiThread {
                        soundFontImportInProgress = false
                        if (isFinishing || isDestroyed) return@runOnUiThread

                        if (pairSetup && kind == Mt32RomStore.Kind.CONTROL) {
                            Toast.makeText(
                                this,
                                "Control ROM accepted. Now choose the matching PCM ROM.",
                                Toast.LENGTH_LONG
                            ).show()
                            launchMt32RomPicker(Mt32RomStore.Kind.PCM)
                            return@runOnUiThread
                        }

                        if (pairSetup && kind == Mt32RomStore.Kind.PCM) {
                            try {
                                val pair = mt32Roms.pair()
                                    ?: throw IOException("Both MT-32 ROMs must be selected.")
                                pair.validate()
                                mt32PairSetupInProgress = false
                                dosAlertDialogBuilder()
                                    .setTitle("MT-32 setup complete")
                                    .setMessage(
                                        "Both ROMs are selected and identified as a matching pair.\n\n" +
                                            "Control: " + mt32Roms.displayName(Mt32RomStore.Kind.CONTROL) + "\n" +
                                            "PCM: " + mt32Roms.displayName(Mt32RomStore.Kind.PCM) + "\n\n" +
                                            "They will be used the next time you launch a game configured for MT-32."
                                    )
                                    .setPositiveButton("Done", null)
                                    .show()
                            } catch (error: Exception) {
                                mt32PairSetupInProgress = false
                                showError("The selected MT-32 ROMs do not form a matching pair", error)
                            }
                            return@runOnUiThread
                        }

                        val pair = mt32Roms.pair()
                        val message = if (pair == null) {
                            "ROM selected and identified.\n\nThe other ROM is still missing. Open MT-32 ROM settings and choose both ROMs."
                        } else {
                            pair.validate()
                            "The selected control and PCM ROMs are a matching pair."
                        }
                        dosAlertDialogBuilder().setMessage(message)
                            .setPositiveButton("OK", null).show()
                    }
                } catch (error: Exception) {
                    runOnUiThread {
                        soundFontImportInProgress = false
                        mt32PairSetupInProgress = false
                        if (!isFinishing && !isDestroyed) showError("Could not select MT-32 ROM", error)
                    }
                }
            }, "dos4all-mt32-rom").start()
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
                                dosAlertDialogBuilder().setMessage("Selected SoundFont: $name")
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
                    dosAlertDialogBuilder()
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
        dosAlertDialogBuilder().setMessage("The selected MIDI file is still being copied. Please wait.")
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
        dosAlertDialogBuilder()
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
            val dosEdgeToEdge = usesDosGameLauncher()
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                (if (dosEdgeToEdge) View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION else 0)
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

    private fun toggleDosCatalogueView() {
        if (!usesDosGameLauncher() || isPlaying() || defaultGamepadSettingsOpen) return
        dosGridView = !dosGridView
        dosTableHeader?.visibility = if (dosGridView) View.GONE else View.VISIBLE
        refreshLibrary()
        if (!dosGridView) {
            val selectedId = when (dosCatalogSource) {
                "EXODOS" -> selectedExoDosId
                "RGB" -> selectedClassicGameId
                else -> selectedLocalGameId
            }
            val selectedIndex = dosAllGameIds.indexOf(selectedId)
            if (selectedIndex >= 0) {
                localGames.post {
                    val row = localGames.getChildAt(selectedIndex)
                    row?.let {
                        it.requestFocus()
                        val centred = it.top + it.height / 2 - localGamesScroll.height / 2
                        val maxScroll = (localGames.height - localGamesScroll.height).coerceAtLeast(0)
                        localGamesScroll.smoothScrollTo(0, centred.coerceIn(0, maxScroll))
                    }
                }
            }
        }
    }

    private fun applyDosCatalogueSelectionHighlight() {
        if (dosGridView || !::localGames.isInitialized) return
        val selectedId = when (dosCatalogSource) {
            "EXODOS" -> selectedExoDosId
            "RGB" -> selectedClassicGameId
            else -> selectedLocalGameId
        }
        var highlightedRows = 0
        for (index in 0 until localGames.childCount) {
            val row = localGames.getChildAt(index) ?: continue
            val rowTag = row.tag as? String ?: continue
            if (!rowTag.startsWith("dos-game:")) continue
            val selected = rowTag.removePrefix("dos-game:") == selectedId
            if (row.isSelected != selected) {
                row.isSelected = selected
                row.setBackgroundColor(
                    if (selected) 0xFF142CC4.toInt() else android.graphics.Color.TRANSPARENT
                )
            }
            if (selected) highlightedRows++
        }
        check(highlightedRows <= 1) { "DOS catalogue must have at most one selected table row" }
    }

    private fun updateDosCatalogueRowSelection(index: Int, selected: Boolean) {
        val row = localGames.getChildAt(index) ?: return
        if (dosGridView) {
            row.background = GradientDrawable().apply {
                setColor(if (selected) 0xFF102D50.toInt() else 0xFF111E32.toInt())
                cornerRadius = dp(11).toFloat()
                setStroke(
                    dp(if (selected) 2 else 1),
                    if (selected) 0xFF27B4FF.toInt() else 0xFF2B405F.toInt()
                )
            }
            row.elevation = dp(if (selected) 6 else 1).toFloat()
        } else {
            row.setBackgroundColor(
                if (selected) 0xFF142CC4.toInt() else android.graphics.Color.TRANSPARENT
            )
        }
    }

    private fun refreshDosSelectionDetails() {
        val state = try {
            activityState.snapshot()
        } catch (error: Exception) {
            showError("Could not read library activity", error)
            return
        }
        val selected = visibleGames.firstOrNull { it.id == selectedLocalGameId }
        val chosenClassic = classicGames.firstOrNull {
            "classicdosgames:" + it.id == selectedClassicGameId
        }
        val chosenExo = exoIndex?.entries?.firstOrNull { it.id == selectedExoDosId }
        refreshRetroDetails(selected, state, chosenClassic, chosenExo)
        // Recreated details buttons are added after the catalogue refresh; reapply the DOS action-frame theme.
        if (::home.isInitialized) applyLauncherTheme(localDetails)
    }

    private fun scheduleDosCatalogueNavigationDetailsRefresh() {
        dosCatalogueNavigationDetailsRunnable?.let(dosCatalogueNavigationHandler::removeCallbacks)
        val refresh = Runnable {
            dosCatalogueNavigationDetailsRunnable = null
            if (usesDosGameLauncher() && !isFinishing && !isDestroyed) refreshDosSelectionDetails()
        }
        dosCatalogueNavigationDetailsRunnable = refresh
        dosCatalogueNavigationHandler.postDelayed(refresh, 180L)
    }

    private fun flushDosCatalogueNavigationDetailsRefresh() {
        val refresh = dosCatalogueNavigationDetailsRunnable ?: return
        dosCatalogueNavigationHandler.removeCallbacks(refresh)
        dosCatalogueNavigationDetailsRunnable = null
        if (usesDosGameLauncher() && !isFinishing && !isDestroyed) refreshDosSelectionDetails()
    }

    private fun scheduleDosCatalogueNavigationScroll() {
        val selectedId = when (dosCatalogSource) {
            "EXODOS" -> selectedExoDosId
            "RGB" -> selectedClassicGameId
            else -> selectedLocalGameId
        }
        val selectedIndex = dosAllGameIds.indexOf(selectedId).takeIf { it >= 0 } ?: return
        val row = localGames.getChildAt(selectedIndex) ?: return
        if (dosGridView) row.requestFocus()
        val viewportHeight = localGamesScroll.height
        if (viewportHeight <= 0) return
        val maxScroll = (localGames.height - viewportHeight).coerceAtLeast(0)
        val centredScroll = row.top + row.height / 2 - viewportHeight / 2
        dosCatalogueNavigationScrollTargetY = centredScroll.coerceIn(0, maxScroll)
        if (dosCatalogueNavigationScrollRunnable != null) return
        val scroll = object : Runnable {
            override fun run() {
                val target = dosCatalogueNavigationScrollTargetY
                if (target == null || !usesDosGameLauncher() || isFinishing || isDestroyed) {
                    dosCatalogueNavigationScrollRunnable = null
                    dosCatalogueNavigationScrollTargetY = null
                    dosCatalogueNavigationScrollLastFrameMs = 0L
                    return
                }
                val now = SystemClock.uptimeMillis()
                val elapsed = if (dosCatalogueNavigationScrollLastFrameMs == 0L) 16L
                    else (now - dosCatalogueNavigationScrollLastFrameMs).coerceIn(8L, 32L)
                dosCatalogueNavigationScrollLastFrameMs = now
                val distance = target - localGamesScroll.scrollY
                if (distance == 0) {
                    dosCatalogueNavigationScrollRunnable = null
                    dosCatalogueNavigationScrollTargetY = null
                    dosCatalogueNavigationScrollLastFrameMs = 0L
                    return
                }
                val maxStep = ((dp(300).toFloat() * elapsed) / 1000f).toInt().coerceAtLeast(1)
                localGamesScroll.scrollBy(0, distance.coerceIn(-maxStep, maxStep))
                if (localGamesScroll.scrollY != target) {
                    localGamesScroll.postOnAnimation(this)
                } else {
                    dosCatalogueNavigationScrollRunnable = null
                    dosCatalogueNavigationScrollTargetY = null
                    dosCatalogueNavigationScrollLastFrameMs = 0L
                }
            }
        }
        dosCatalogueNavigationScrollRunnable = scroll
        localGamesScroll.postOnAnimation(scroll)
    }

    private fun moveDosCatalogueSelection(delta: Int) {
        if (!usesDosGameLauncher() || dosAllGameIds.isEmpty()) return
        val currentId = when (dosCatalogSource) {
            "EXODOS" -> selectedExoDosId
            "RGB" -> selectedClassicGameId
            else -> selectedLocalGameId
        }
        val currentIndex = dosAllGameIds.indexOf(currentId).takeIf { it >= 0 } ?: 0
        val targetIndex = (currentIndex + delta).coerceIn(0, dosAllGameIds.lastIndex)
        if (targetIndex == currentIndex) return

        val needsMoreGames = when (dosCatalogSource) {
            "EXODOS" -> targetIndex >= retroExoShown
            "RGB" -> targetIndex >= retroClassicShown
            else -> false
        }
        if (needsMoreGames) {
            val loaded = minOf(((targetIndex / 60) + 1) * 60, dosAllGameIds.size)
            when (dosCatalogSource) {
                "EXODOS" -> retroExoShown = loaded
                "RGB" -> retroClassicShown = loaded
            }
        }
        val targetId = dosAllGameIds[targetIndex]
        selectedLocalGameId = null
        selectedClassicGameId = null
        selectedExoDosId = null
        when (dosCatalogSource) {
            "EXODOS" -> selectedExoDosId = targetId
            "RGB" -> selectedClassicGameId = targetId
            else -> selectedLocalGameId = targetId
        }
        if (needsMoreGames) {
            if (dosCatalogSource == "RGB") {
                appendMoreClassicGames()
                scheduleDosCatalogueNavigationDetailsRefresh()
            } else {
                refreshLibrary()
            }
        } else {
            if (dosGridView) {
                updateDosCatalogueRowSelection(currentIndex, selected = false)
                updateDosCatalogueRowSelection(targetIndex, selected = true)
            } else {
                applyDosCatalogueSelectionHighlight()
            }
            scheduleDosCatalogueNavigationDetailsRefresh()
        }
        scheduleDosCatalogueNavigationScroll()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val dosLauncherActive = usesDosGameLauncher() && !isPlaying() &&
            !defaultGamepadSettingsOpen && !dosLauncherDialogOpen &&
            ::retroShell.isInitialized && retroShell.visibility == View.VISIBLE

        if (dosLauncherActive && event.action == KeyEvent.ACTION_UP && event.keyCode in setOf(
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN
            )) {
            flushDosCatalogueNavigationDetailsRefresh()
            return true
        }

        if (dosLauncherActive && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_BUTTON_A -> {
                    playSelectedLocalGame()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_B -> {
                    showDosSearchDialog()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_X -> {
                    showDosSortPicker()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_Y -> {
                    toggleSelectedFavourite()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_L1,
                KeyEvent.KEYCODE_BUTTON_R1 -> {
                    toggleDosCatalogueView()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_SELECT -> {
                    showDosCataloguePicker()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_START -> {
                    showSettings(forPlayer = false)
                    return true
                }
            }
        }

        if (dosLauncherActive && event.action == KeyEvent.ACTION_DOWN) {
            val columns = localGames.columnCount.coerceAtLeast(1)
            val pageStep = if (dosGridView) columns * 3 else 10
            val delta = when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> if (dosGridView) -columns else -1
                KeyEvent.KEYCODE_DPAD_DOWN -> if (dosGridView) columns else 1
                KeyEvent.KEYCODE_DPAD_LEFT -> if (dosGridView) -1 else null
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (dosGridView) 1 else null
                KeyEvent.KEYCODE_PAGE_UP -> -pageStep
                KeyEvent.KEYCODE_PAGE_DOWN -> pageStep
                else -> null
            }
            if (delta != null) {
                // Initial press plus a modest repeat rate while held.
                if (event.repeatCount == 0 || event.repeatCount % 2 == 0) {
                    if (delta != 0) moveDosCatalogueSelection(delta)
                }
                return true
            }
        }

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
        if (hasFocus && usesDosGameLauncher() && !isPlaying() &&
            !defaultGamepadSettingsOpen && !dosLauncherDialogOpen && !dosGridView &&
            ::retroShell.isInitialized && retroShell.visibility == View.VISIBLE) {
            retroShell.post { if (retroShell.visibility == View.VISIBLE) retroShell.requestFocus() }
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
            if (gameId != activeLibraryGameId()) return "unknown"
            return gameCompatibilityPreferences.getString(gameCompatibilityPreferenceKey(gameId), null)
                ?: "unknown"
        }

        @JavascriptInterface
        fun setGameCompatibility(gameId: String, value: String) {
            runOnUiThread {
                if (gameId.isBlank() || gameId != activeLibraryGameId()) return@runOnUiThread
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
                        autoMarkedNotWorking = confirmedStartupFailure,
                        classification = if (confirmedStartupFailure) "emulator-start-failure"
                            else if (unsupported) "unsupported-configuration-not-auto-marked" else "player-launch-failure"
                    )
                } catch (logError: Exception) {
                    android.util.Log.e("Dos4AllDiagnostics", "Could not record player failure for $gameId", logError)
                }
                if (confirmedStartupFailure) {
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
    private data class PendingImportedArtwork(val game: LocalGame)

    private fun formatCount(value: Long): String =
        "%,d".format(java.util.Locale.US, value)

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024} KB"
        bytes < 1024L * 1024L * 1024L -> "${bytes / (1024L * 1024L)} MB"
        else -> "${bytes / (1024L * 1024L * 1024L)} GB"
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
