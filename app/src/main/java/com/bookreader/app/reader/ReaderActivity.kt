package com.bookreader.app.reader

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color.TRANSPARENT
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.ActionMode
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.FragmentFactory
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bookreader.app.R
import com.bookreader.app.data.BookFormat
import com.bookreader.app.data.ReaderPaper
import com.bookreader.app.ui.components.Space
import com.bookreader.app.ui.theme.BookReaderTheme
import com.bookreader.app.ui.theme.isDark
import com.github.barteksc.pdfviewer.PDFView
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.readium.adapter.pdfium.navigator.PdfiumEngineProvider
import org.readium.adapter.pdfium.navigator.PdfiumNavigatorFragment
import org.readium.r2.navigator.DecorableNavigator
import org.readium.r2.navigator.HyperlinkNavigator
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.OverflowableNavigator
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.pdf.PdfNavigatorFactory
import org.readium.r2.navigator.pdf.PdfNavigatorFragment
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.ReadingProgression
import org.readium.r2.navigator.util.DirectionalNavigationAdapter
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.AbsoluteUrl

/**
 * Reader screen: hosts Readium's navigator for the book's format (EPUB, PDF via PDFium, or [ComicNavigatorFragment] for CBZ);
 * it only displays the book and reports progress to the ViewModel
 * Text selection, highlights, search and text style exist only for EPUB; PDF and comics turn pages in a direction chosen per book
 * The Publication must be opened first with [ReaderRepository.open]
 */
@OptIn(ExperimentalReadiumApi::class)
class ReaderActivity : AppCompatActivity(), EpubNavigatorFragment.Listener {

    private val viewModel: ReaderViewModel by viewModels { ReaderViewModel.factory(bookId) }
    private val bookId by lazy { intent.getStringExtra(EXTRA_BOOK_ID).orEmpty() }

    /** Where the last touch went down (screen pixels): Readium doesn't say where a tapped footnote link is, so the bubble aims here */
    private var lastTouch = Offset.Zero

    /**
     * Footnote popped up over the page. Kept here rather than in the ViewModel: it's aimed at a screen position,
     * and the page reports its location again after a rotation, which closes it anyway
     */
    private var footnote by mutableStateOf<Footnote?>(null)

    // Views built in [buildLayout]
    private lateinit var content: FrameLayout
    private lateinit var controls: ComposeView
    private lateinit var bottomControls: ComposeView
    private lateinit var footer: ComposeView
    private lateinit var marks: ComposeView
    private lateinit var overlay: ComposeView

    /** Full-window black veil on the DecorView for brightness below the lowest backlight */
    private lateinit var veil: View

    /** Floating brightness pill shown briefly while dragging along the left edge */
    private var brightnessHudVisible by mutableStateOf(false)
    private var hudHideJob: Job? = null

    /** With the status bar hidden the text reaches the top edge, so the menu's top bar must leave room for the status bar itself (px) */
    private val headerInset = mutableIntStateOf(0)

    private var selectionWatch: Job? = null

    /** Text is being selected: drags then extend the selection rather than turn the page */
    private var selecting = false

    /** Holds the navigator and plays its page turns */
    private var pageTurns: PageTurnLayout? = null

    /** Highlight taps, registered with Readium's navigator ViewModel, which outlives this activity, so removed in [onDestroy] */
    private var highlightListener: DecorableNavigator.Listener? = null

    /** The open book; only read after [onCreate] made sure there is one */
    private val session get() = checkNotNull(viewModel.session)

    private val navigator get() = supportFragmentManager.findFragmentByTag(NAVIGATOR_TAG) as OverflowableNavigator

    /** The navigator when the book is an EPUB, which alone has text selection, highlights and page scripts */
    private val epubNavigator get() = supportFragmentManager.findFragmentByTag(NAVIGATOR_TAG) as? EpubNavigatorFragment

    /** The navigator when the book is a PDF, created with the PDFium engine */
    @Suppress("UNCHECKED_CAST")
    private val pdfNavigator get() = supportFragmentManager.findFragmentByTag(NAVIGATOR_TAG) as? PdfiumNavigatorFragment

    /** The navigator when the book is a comic */
    private val comicNavigator get() = supportFragmentManager.findFragmentByTag(NAVIGATOR_TAG) as? ComicNavigatorFragment

    /** Page turn direction picked for this PDF / comic */
    private val rightToLeft get() = viewModel.book.value?.rightToLeft ?: false

    /**
     * Replaces the system text selection toolbar: an empty action mode keeps the selection handles,
     * while [MarkMenu] shows next to the selection instead
     */
    private val selectionCallback = object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            menu.clear()
            selecting = true
            watchSelection()
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
            menu.clear()
            return true
        }

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem) = false

        override fun onDestroyActionMode(mode: ActionMode) {
            selecting = false
            selectionWatch?.cancel()
            viewModel.onSelectionEnded()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val session = viewModel.session
        if (session == null) {
            // After process death the Publication is no longer in memory; go back to the shelf and reopen it
            super.onCreate(null)
            finish()
            return
        }
        viewModel.setSystemDark(
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES,
        )
        // Page colors and text style are passed up front so the first page never flashes in the wrong style
        val paper = viewModel.effectivePaper.value
        // Must be set before super.onCreate; fragment restoration needs it
        supportFragmentManager.fragmentFactory = navigatorFactory(session, paper)
        super.onCreate(savedInstanceState)
        title = session.book.title
        applyEdgeToEdge(paper.isDark)
        // Keep OEM Force Dark from inverting WebView or outer padding unevenly into bright edges
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.decorView.isForceDarkAllowed = false
        // A recreated page has lost its text selection, so a menu still open for one goes too
        if (savedInstanceState != null) viewModel.onSelectionEnded()

        buildLayout(paper)
        if (savedInstanceState == null) {
            val navigatorClass = when (session.format) {
                BookFormat.EPUB -> EpubNavigatorFragment::class.java
                BookFormat.PDF -> PdfNavigatorFragment::class.java
                BookFormat.CBZ -> ComicNavigatorFragment::class.java
            }
            supportFragmentManager.commitNow {
                add(R.id.reader_container, navigatorClass, Bundle(), NAVIGATOR_TAG)
            }
        }
        listenToPage()
        setMarksContent()
        setOverlayContent()
        setBarsContent(session)
        collectState(session)
    }

    /** The navigator fragment for the book's format, opening where the book was left */
    private fun navigatorFactory(session: ReaderRepository.Session, paper: ReaderPaper): FragmentFactory {
        // A PDF or comic recreated with the activity starts from its last saved page rather than where the book was opened
        val lastLocator = viewModel.book.value?.locator?.let { runCatching { Locator.fromJSON(JSONObject(it)) }.getOrNull() }
            ?: session.initialLocator
        return when (session.format) {
            BookFormat.EPUB -> EpubNavigatorFactory(session.publication).createFragmentFactory(
                initialLocator = session.initialLocator,
                initialPreferences = readerPreferences(paper, viewModel.readingStyle.value),
                listener = this,
                paginationListener = object : EpubNavigatorFragment.PaginationListener {
                    override fun onPageLoaded() {
                        lifecycleScope.launch { epubNavigator?.evaluateJavascript(IMAGE_LONG_PRESS_SCRIPT) }
                    }
                },
                configuration = EpubNavigatorFragment.Configuration {
                    decorationTemplates = highlightTemplates()
                    selectionActionModeCallback = selectionCallback
                    registerJavascriptInterface(IMAGE_BRIDGE) { ImageLongPressBridge { src -> runOnUiThread { openImage(src) } } }
                    // Imported fonts, each served as a resource of the publication (see ReaderRepository)
                    session.fonts.forEach { served ->
                        addFontFamilyDeclaration(FontFamily(served.font.family)) {
                            addFontFace { addSource(served.url) }
                        }
                    }
                },
            )
            BookFormat.PDF -> PdfNavigatorFactory(session.publication, PdfiumEngineProvider()).createFragmentFactory(
                initialLocator = lastLocator,
                initialPreferences = pdfPreferences(rightToLeft),
            )
            BookFormat.CBZ -> ComicNavigatorFragment.createFactory(session.publication, lastLocator, rightToLeft)
        }
    }

    /** The page, its status line, the menus and in-window overlays, with the brightness veil over the whole DecorView */
    private fun buildLayout(paper: ReaderPaper) {
        window.setBackgroundDrawable(ColorDrawable(pageBackground(paper)))
        fun composeView(viewId: Int) = ComposeView(this).apply {
            id = viewId
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        }
        // Visibility animated inside Compose so hiding collapses the WRAP_CONTENT views cleanly
        controls = composeView(R.id.reader_controls)
        bottomControls = composeView(R.id.reader_bottom_controls)
        footer = composeView(R.id.reader_footer)
        // Selection / highlight menu & footnotes, positioned in page coordinates
        marks = composeView(R.id.reader_marks)
        // Full-screen edge-to-edge overlays (panels, contents drawer, search, illustration viewer, note modal, brightness HUD)
        overlay = composeView(R.id.reader_overlay)
        val readerContainer = FragmentContainerView(this).apply { id = R.id.reader_container }
        val pageTurns = PageTurnLayout(this, window).apply {
            addView(readerContainer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            animation = viewModel.pageAnimation.value
            pageColor = pageBackground(paper)
        }
        this.pageTurns = pageTurns
        val gestureContainer = BrightnessGestureLayout(this).apply {
            addView(pageTurns, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            gestureEnabled = {
                viewModel.brightnessGesture.value &&
                    !viewModel.controlsVisible.value &&
                    viewModel.panel.value == null &&
                    viewModel.viewingImage.value == null &&
                    viewModel.editingNote.value == null &&
                    !selecting &&
                    viewModel.markMenu.value == null &&
                    footnote == null &&
                    pdfView()?.isZooming != true &&
                    comicNavigator?.zoomed != true
            }
            currentLevel = { viewModel.brightness.value }
            onDrag = { level ->
                viewModel.setBrightness(level)
                showBrightnessHud()
            }
            onDragEnd = {
                viewModel.persistBrightness()
                scheduleHideBrightnessHud()
            }
        }
        // The page stops above the status line; the menus still overlay both
        val footerHeight = (FOOTER_HEIGHT.value * resources.displayMetrics.density).roundToInt()
        // Blank strip between the page and the status bar above / the status line below, so text never touches either
        val pageGap = (PAGE_GAP.value * resources.displayMetrics.density).roundToInt()
        content = FrameLayout(this).apply {
            // The page color fills the whole screen, including the strips under the status bar / cutout and the navigation bar,
            // which would otherwise show the theme's gray window background
            setBackgroundColor(pageBackground(paper))
            addView(gestureContainer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { bottomMargin = footerHeight + pageGap })
            addView(footer, FrameLayout.LayoutParams(MATCH_PARENT, footerHeight, Gravity.BOTTOM))
            addView(controls, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP))
            addView(bottomControls, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
            // On top so the menu is never hidden under the reader's bars
            addView(marks, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { bottomMargin = footerHeight + pageGap })
        }
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            // System bar insets are taken as when visible, so showing/hiding the status bar doesn't resize the text area, re-layout or jump pages
            val bars = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars())
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val statusTop = maxOf(bars.top, cutout.top)
            // The status bar's height stays reserved even while it is hidden, so the text never sits under it when the menu opens
            val top = statusTop + pageGap
            // Only the page layers are pushed down; the header is not, so its background always extends under the status bar (edge-to-edge on Android 15+)
            view.setPadding(maxOf(bars.left, cutout.left), 0, maxOf(bars.right, cutout.right), maxOf(bars.bottom, cutout.bottom))
            for (page in listOf(gestureContainer, marks)) {
                val params = page.layoutParams as FrameLayout.LayoutParams
                if (params.topMargin != top) {
                    params.topMargin = top
                    page.layoutParams = params
                }
            }
            headerInset.intValue = statusTop
            WindowInsetsCompat.CONSUMED
        }
        // Each direct child gets its own copy of insets so [content] consuming them never starves [overlay] on API < 30
        val root = object : FrameLayout(this) {
            override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets {
                for (i in 0 until childCount) getChildAt(i).dispatchApplyWindowInsets(WindowInsets(insets))
                return insets
            }
        }
        root.addView(content, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(overlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)
        // Full-window dim view on DecorView so every screen edge, cutout strip, and in-window panel/image shares one uniform veil
        veil = View(this).apply {
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            outlineProvider = null
            translationZ = 1000f
            visibility = View.GONE
        }
        (window.decorView as ViewGroup).addView(veil, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    /** Page turns, taps, keys and highlight taps on the navigator */
    private fun listenToPage() {
        val pageTurns = checkNotNull(pageTurns)
        val navigator = navigator
        pageTurns.rightToLeft = { navigator.overflow.value.readingProgression == ReadingProgression.RTL }
        // A screenshot of the page would carry the menu or brightness HUD along
        pageTurns.effectsEnabled = { !viewModel.controlsVisible.value && !brightnessHudVisible }
        pageTurns.dragTurnsEnabled = {
            !selecting && viewModel.markMenu.value == null && pdfView()?.isZooming != true && comicNavigator?.zoomed != true
        }
        pageTurns.navigate = { forward, animated -> if (forward) navigator.goForward(animated) else navigator.goBackward(animated) }
        navigator.addInputListener(object : InputListener {
            override fun onTap(event: TapEvent): Boolean {
                // A tap anywhere on the page first closes an open footnote or highlight menu
                if (footnote != null) {
                    footnote = null
                    return true
                }
                if (viewModel.dismissMarkMenu()) return true
                val width = navigator.publicationView.width
                val edge = maxOf(TAP_EDGE_MIN, width * TAP_EDGE_RATIO)
                val left = event.point.x <= edge
                val right = event.point.x >= width - edge
                if (left || right) {
                    // Tapping the left or right 30% turns the page, following the reading direction
                    pageTurns.turn(forward = right != pageTurns.rightToLeft())
                    return true
                }
                viewModel.toggleControls()
                return true
            }
        })
        // Keyboard arrow keys turn pages too; taps are handled above
        navigator.addInputListener(DirectionalNavigationAdapter(navigator, tapEdges = emptySet(), animatedTransition = true))

        highlightListener = object : DecorableNavigator.Listener {
            override fun onDecorationActivated(event: DecorableNavigator.OnActivatedEvent): Boolean {
                val rect = event.rect ?: event.point?.let { RectF(it.x, it.y, it.x, it.y) } ?: return false
                if (!viewModel.openHighlightMenu(event.decoration.id, rect)) return false
                selectionWatch?.cancel()
                return true
            }
        }.also { epubNavigator?.addDecorationListener(HIGHLIGHT_GROUP, it) }
    }

    /** Footnote bubbles and selection / highlight menus anchored to the page's coordinates */
    private fun setMarksContent() {
        marks.setContent {
            val menu by viewModel.markMenu.collectAsStateWithLifecycle()
            val last by viewModel.lastHighlight.collectAsStateWithLifecycle()
            ReaderTheme {
                footnote?.let {
                    BackHandler { footnote = null }
                    FootnoteBubble(it)
                }
                menu?.let { (target, current, text) ->
                    BackHandler(onBack = viewModel::closeMarkMenu)
                    // Actions that hand the text to other apps close the menu once they've started
                    fun handOff(action: (Context, String) -> Unit) {
                        action(this, text)
                        viewModel.closeMarkMenu()
                    }
                    MarkMenu(
                        target = target,
                        current = current,
                        lastKind = last.first,
                        lastColor = last.second,
                        onStyle = viewModel::applyMarkStyle,
                        onHighlight = viewModel::highlightSelection,
                        onCopy = { handOff(TextActions::copy) },
                        onNote = viewModel::editMarkNote,
                        onDelete = viewModel::deleteMarked,
                        onDictionary = { handOff(TextActions::lookUp) },
                        onSearch = viewModel::searchMarked,
                        onShare = { handOff(TextActions::share) },
                        onWebSearch = { handOff(TextActions::webSearch) },
                    )
                }
            }
        }
    }

    /** Full-screen in-window overlays (panels, contents drawer, search, illustration viewer, note modal, brightness HUD), all under [veil] */
    private fun setOverlayContent() {
        overlay.setContent {
            val note by viewModel.editingNote.collectAsStateWithLifecycle()
            val image by viewModel.viewingImage.collectAsStateWithLifecycle()
            val panel by viewModel.panel.collectAsStateWithLifecycle()
            val brightness by viewModel.brightness.collectAsStateWithLifecycle()
            val paper = currentReaderPaper()
            ReaderTheme {
                when (panel) {
                    ReaderPanel.Contents -> {
                        val book by viewModel.book.collectAsStateWithLifecycle()
                        val locator by viewModel.locator.collectAsStateWithLifecycle()
                        val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
                        val chapterPages by viewModel.chapterPages.collectAsStateWithLifecycle()
                        val currentChapter by viewModel.currentChapter.collectAsStateWithLifecycle()
                        val illustrations by viewModel.illustrations.collectAsStateWithLifecycle()
                        ReaderNavigation(
                            bookTitle = book?.title ?: session.book.title,
                            bookAuthor = book?.author ?: session.book.author,
                            coverPath = viewModel.coverPath,
                            progress = (locator?.locations?.totalProgression ?: book?.progress ?: 0.0).toFloat(),
                            chapters = viewModel.chapters,
                            chapterPages = chapterPages,
                            currentChapter = currentChapter,
                            onOpenChapter = ::openChapter,
                            bookmarks = bookmarks,
                            onOpenBookmark = { goTo(it.locator, getString(R.string.bookmark_jump_failed)) },
                            onRemoveBookmark = { viewModel.removeBookmark(it.id) },
                            // Notes come from selecting text, which only EPUB has
                            highlights = book?.highlights?.takeIf { viewModel.format == BookFormat.EPUB },
                            onOpenHighlight = { goTo(it.locator, getString(R.string.note_jump_failed)) },
                            onRemoveHighlight = { viewModel.removeHighlight(it.id) },
                            illustrations = illustrations.orEmpty(),
                            illustrationThumbnail = viewModel::illustrationThumbnail,
                            onOpenIllustration = viewModel::openGallery,
                            onDismiss = viewModel::closePanel,
                        )
                        // Over the drawer; jumping closes both
                        val gallery by viewModel.galleryIndex.collectAsStateWithLifecycle()
                        val shown = illustrations.orEmpty()
                        gallery?.takeIf { it in shown.indices }?.let { start ->
                            val screen = resources.displayMetrics
                            IllustrationGallery(
                                illustrations = shown,
                                start = start,
                                load = { viewModel.loadIllustration(it, screen.widthPixels, screen.heightPixels) },
                                onJump = ::openIllustration,
                                onDismiss = viewModel::closeGallery,
                            )
                        }
                    }
                    ReaderPanel.Typography -> {
                        val settings by viewModel.settingsState.collectAsStateWithLifecycle()
                        ReaderTypographyDialog(
                            format = viewModel.format,
                            settings = settings,
                            fonts = viewModel.fonts,
                            palette = paperPalette(paper),
                            onStyleChange = viewModel::setReadingStyle,
                            onRightToLeftChange = viewModel::setRightToLeft,
                            onDismiss = viewModel::closePanel,
                        )
                    }
                    ReaderPanel.Settings -> {
                        val settings by viewModel.settingsState.collectAsStateWithLifecycle()
                        ReaderSettingsDialog(
                            settings = settings,
                            palette = paperPalette(paper),
                            onPageAnimationChange = viewModel::setPageAnimation,
                            onVolumeKeyPagingChange = viewModel::setVolumeKeyPaging,
                            onHideStatusBarChange = viewModel::setHideStatusBar,
                            onOpenLastOnLaunchChange = viewModel::setOpenLastOnLaunch,
                            onBrightnessGestureChange = viewModel::setBrightnessGesture,
                            onDismiss = viewModel::closePanel,
                        )
                    }
                    ReaderPanel.Brightness -> {
                        val brightnessSystem by viewModel.brightnessSystem.collectAsStateWithLifecycle()
                        val mode by viewModel.themeMode.collectAsStateWithLifecycle()
                        val appDark = mode.isDark()
                        val followTheme by viewModel.readerPaperFollowTheme.collectAsStateWithLifecycle()
                        ReaderBrightnessDialog(
                            level = brightness,
                            system = brightnessSystem,
                            paper = paper,
                            followTheme = followTheme,
                            onLevel = { viewModel.setBrightness(it) },
                            onLevelFinished = viewModel::persistBrightness,
                            onSystem = viewModel::setBrightnessSystem,
                            onPaper = { viewModel.setReaderPaper(it, appDark) },
                            onFollowTheme = viewModel::setReaderPaperFollowTheme,
                            onDismiss = viewModel::closePanel,
                        )
                    }
                    ReaderPanel.Search -> {
                        val search by viewModel.searchState.collectAsStateWithLifecycle()
                        ReaderSearchDialog(
                            state = search,
                            onQueryChange = viewModel::setSearchQuery,
                            onSearch = viewModel::search,
                            onOpen = ::openSearchHit,
                            onDismiss = viewModel::closePanel,
                        )
                    }
                    null -> Unit
                }
                image?.let { ImageViewer(it, onDismiss = viewModel::closeImage) }
                note?.let { NoteDialog(it, onSave = viewModel::saveNote, onDismiss = viewModel::closeNote) }
                Box(Modifier.fillMaxSize()) {
                    BrightnessHud(
                        visible = brightnessHudVisible,
                        level = brightness,
                        palette = paperPalette(paper),
                        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = Space.M),
                    )
                }
            }
        }
    }

    /** The status line under the page and the menu's top bar and bottom controls */
    private fun setBarsContent(session: ReaderRepository.Session) {
        footer.setContent {
            val locator by viewModel.locator.collectAsStateWithLifecycle()
            val total by viewModel.totalPages.collectAsStateWithLifecycle()
            val paper = currentReaderPaper()
            locator?.let {
                ReaderFooter(
                    locator = it,
                    total = total,
                    chapterProgress = viewModel.format == BookFormat.EPUB,
                    background = Color(pageBackground(paper)),
                    contentColor = Color(pageText(paper)).copy(alpha = 0.72f),
                )
            }
        }
        controls.setContent {
            val topInset = with(LocalDensity.current) { headerInset.intValue.toDp() }
            val visible by viewModel.controlsVisible.collectAsStateWithLifecycle()
            val bookmarked by viewModel.bookmarked.collectAsStateWithLifecycle()
            val paper = currentReaderPaper()
            ReaderTheme {
                ReaderHeader(
                    visible = visible,
                    title = session.book.title,
                    topInset = topInset,
                    bookmarked = bookmarked,
                    palette = paperPalette(paper),
                    onBack = ::finish,
                    // Only EPUB text can be searched
                    onSearch = if (viewModel.format == BookFormat.EPUB) ({ viewModel.showPanel(ReaderPanel.Search) }) else null,
                    onToggleBookmark = viewModel::toggleBookmark,
                )
            }
        }
        bottomControls.setContent {
            val visible by viewModel.controlsVisible.collectAsStateWithLifecycle()
            val locator by viewModel.locator.collectAsStateWithLifecycle()
            val totalPages by viewModel.totalPages.collectAsStateWithLifecycle()
            val chapterPages by viewModel.chapterPages.collectAsStateWithLifecycle()
            val returnPoint by viewModel.returnPoint.collectAsStateWithLifecycle()
            val paper = currentReaderPaper()
            ReaderTheme {
                ReaderControls(
                    visible = visible,
                    progress = (locator?.locations?.totalProgression ?: 0.0).toFloat(),
                    hasChapters = viewModel.chapters.isNotEmpty(),
                    isEpub = viewModel.format == BookFormat.EPUB,
                    palette = paperPalette(paper),
                    chapterPreview = { pct -> chapterTitleAt(viewModel.chapters, chapterPages, totalPages, pct) },
                    returnPoint = returnPoint,
                    onReturnPrevious = ::returnToPrevious,
                    onDismissReturn = viewModel::clearReturnPoint,
                    onPreviousChapter = { goChapter(-1) },
                    onNextChapter = { goChapter(1) },
                    onSeek = ::seekTo,
                    onOpenContents = ::openContents,
                    onOpenBrightness = { viewModel.showPanel(ReaderPanel.Brightness) },
                    onOpenTypography = { viewModel.showPanel(ReaderPanel.Typography) },
                    onOpenSettings = { viewModel.showPanel(ReaderPanel.Settings) },
                )
            }
        }
    }

    /** Applies the ViewModel's state and the settings to the page, window and navigator while the screen is shown */
    private fun collectState(session: ReaderRepository.Session) {
        val pageTurns = checkNotNull(pageTurns)
        val navigator = navigator
        val epub = epubNavigator
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.messages.collect(::showMessage) }
                launch {
                    navigator.currentLocator.collect {
                        viewModel.onLocationChanged(it)
                        pageTurns.pageChanged()
                        // The note's marker has left the screen
                        footnote = null
                    }
                }
                launch { viewModel.pageAnimation.collect { pageTurns.animation = it } }
                launch { viewModel.screenBrightness.collect { applyScreenBrightness(window, veil, pageTurns, it) } }
                launch { combine(viewModel.statusBarVisible, viewModel.fullScreenMedia, ::Pair).collect { updateStatusBar() } }
                if (epub != null) {
                    // The page's text selection lives only as long as its menu: closing the menu,
                    // or turning the selection into a highlight, clears it
                    launch {
                        viewModel.markMenu.map { it?.target is MarkTarget.Selection }.distinctUntilChanged().collect { selecting ->
                            if (!selecting) epub.clearSelection()
                        }
                    }
                    // Long press on illustrations: the script goes into whichever document is showing (it skips documents that already have it)
                    launch { epub.currentLocator.collectLatest { epub.evaluateJavascript(IMAGE_LONG_PRESS_SCRIPT) } }
                    // Saved highlights drawn on the page; Readium only redraws what changed
                    launch {
                        viewModel.book
                            .map { it?.highlights.orEmpty() }
                            .distinctUntilChanged()
                            .collect { highlights ->
                                epub.applyDecorations(highlights.mapNotNull { it.toDecoration() }, HIGHLIGHT_GROUP)
                            }
                    }
                    // The search hit last opened, marked so it's easy to spot after the jump; a new search clears it
                    launch {
                        viewModel.searchHit.collect { hit ->
                            val marked = hit?.let { listOf(Decoration("search", it, Decoration.Style.Highlight(tint = SEARCH_HIGHLIGHT.toArgb()))) }
                            epub.applyDecorations(marked.orEmpty(), SEARCH_GROUP)
                        }
                    }
                }
                // Window / container colors and edge-to-edge bar icons only update when the effective paper changes
                launch {
                    viewModel.effectivePaper.collect { paper ->
                        val bg = pageBackground(paper)
                        window.setBackgroundDrawable(ColorDrawable(bg))
                        content.setBackgroundColor(bg)
                        pageTurns.pageColor = bg
                        applyEdgeToEdge(paper.isDark)
                    }
                }
                // Paper colors and text style apply to EPUB pages right away
                launch {
                    combine(viewModel.effectivePaper, viewModel.readingStyle, ::Pair)
                        .collect { (paper, style) ->
                            epub?.submitPreferences(readerPreferences(paper, style))
                        }
                }
                // Page turn direction picked in the settings (the first value is already in place): a PDF re-lays out its pages,
                // a comic's pager reverses its order
                launch {
                    viewModel.book.map { it?.rightToLeft ?: false }.distinctUntilChanged().drop(1).collect { rtl ->
                        if (session.format == BookFormat.PDF) pdfNavigator?.submitPreferences(pdfPreferences(rtl))
                        comicNavigator?.rightToLeft = rtl
                    }
                }
            }
        }
    }

    /** Hides all system bars during full-screen illustrations; otherwise hides only the status bar when configured */
    private fun updateStatusBar() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (viewModel.fullScreenMedia.value) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.navigationBars())
            if (!viewModel.statusBarVisible.value) {
                controller.hide(WindowInsetsCompat.Type.statusBars())
            } else {
                controller.show(WindowInsetsCompat.Type.statusBars())
            }
        }
    }

    private fun applyEdgeToEdge(dark: Boolean) {
        val style = if (dark) SystemBarStyle.dark(TRANSPARENT) else SystemBarStyle.light(TRANSPARENT, TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
    }

    private fun showBrightnessHud() {
        hudHideJob?.cancel()
        brightnessHudVisible = true
    }

    private fun scheduleHideBrightnessHud() {
        hudHideJob?.cancel()
        hudHideJob = lifecycleScope.launch {
            delay(BRIGHTNESS_HUD_HIDE_MS)
            brightnessHudVisible = false
        }
    }

    /** Keeps the menu next to the selection while its handles are dragged, and closes it once the selection is gone */
    private fun watchSelection() {
        selectionWatch?.cancel()
        selectionWatch = lifecycleScope.launch {
            while (true) {
                val selection = epubNavigator?.currentSelection()
                viewModel.onSelectionChanged(
                    selection?.let {
                        MarkTarget.Selection(it.locator, it.rect ?: RectF(0f, 0f, navigator.publicationView.width.toFloat(), 0f))
                    },
                )
                delay(SELECTION_WATCH_MS)
            }
        }
    }

    /** The PDF's page view, to tell whether it's zoomed in: a drag then pans the page instead of turning it */
    private fun pdfView(): PDFView? = pdfNavigator?.view?.let(::findPdfView)

    private fun findPdfView(view: View): PDFView? =
        view as? PDFView ?: (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { findPdfView(group.getChildAt(it)) } }

    /** A long-pressed illustration, shown full screen at about the screen's size */
    private fun openImage(src: String) {
        window.decorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        viewModel.closeMarkMenu()
        val screen = resources.displayMetrics
        viewModel.openImage(src, screen.widthPixels, screen.heightPixels)
    }

    // Page jumps the controls and panels ask for; the ViewModel knows where things are, the navigator goes there

    /** Contents panel, marking the chapter being read once it's found */
    private fun openContents() {
        viewModel.showPanel(ReaderPanel.Contents)
        lifecycleScope.launch { viewModel.setCurrentChapter(currentChapter()) }
    }

    /** In an EPUB this looks at the rendered page, so it's only worked out on demand rather than on every page turn */
    private suspend fun currentChapter(): Int {
        val locator = viewModel.locator.value ?: return -1
        return currentChapterIndex(session.publication, navigator, viewModel.chapterLinks, locator)
    }

    private fun goChapter(step: Int) {
        lifecycleScope.launch {
            val origin = viewModel.locator.value
            val target = adjacentChapter(viewModel.chapterLinks, currentChapter(), step)
            when {
                target == null -> showMessage(if (step < 0) getString(R.string.first_chapter) else getString(R.string.last_chapter))
                navigator.go(target) -> viewModel.rememberReturnPoint(origin)
                else -> showMessage(getString(R.string.chapter_jump_failed))
            }
        }
    }

    private fun openChapter(index: Int): Boolean {
        val origin = viewModel.locator.value
        val opened = viewModel.chapterLinks.getOrNull(index)?.let { (link, _) -> navigator.go(link) } == true
        if (opened) viewModel.rememberReturnPoint(origin) else showMessage(getString(R.string.chapter_jump_failed))
        return opened
    }

    /** Goes to the part of the book [illustration] is in, closing the gallery and the drawer */
    private fun openIllustration(illustration: Illustration) {
        val origin = viewModel.locator.value
        if (navigator.go(illustration.chapter)) {
            viewModel.rememberReturnPoint(origin)
            viewModel.closeGallery()
            viewModel.closePanel()
        } else {
            showMessage(getString(R.string.illustration_jump_failed))
        }
    }

    /** The progress slider was released at [progression] of the whole book */
    private suspend fun seekTo(progression: Float): Boolean {
        val origin = viewModel.locator.value
        val destination = viewModel.locate(progression.toDouble())
        val opened = destination != null && navigator.go(destination)
        if (opened) viewModel.rememberReturnPoint(origin) else showMessage(getString(R.string.position_jump_failed))
        return opened
    }

    /** Jumps back to the spot saved before the most recent seek / chapter / search jump */
    private fun returnToPrevious() {
        val target = viewModel.returnPoint.value?.locator ?: return
        if (navigator.go(target)) viewModel.clearReturnPoint() else showMessage(getString(R.string.position_jump_failed))
    }

    /** Jumps to a saved location (a bookmark or note), with [failure] shown when it can't */
    private fun goTo(locatorJson: String, failure: String): Boolean {
        val origin = viewModel.locator.value
        val target = runCatching { Locator.fromJSON(JSONObject(locatorJson)) }.getOrNull()
        val opened = target != null && navigator.go(target)
        if (opened) viewModel.rememberReturnPoint(origin) else showMessage(failure)
        return opened
    }

    private fun openSearchHit(hit: Locator) {
        val origin = viewModel.locator.value
        if (navigator.go(hit)) {
            viewModel.rememberReturnPoint(origin)
            viewModel.onSearchHitOpened(hit)
        } else {
            showMessage(getString(R.string.position_jump_failed))
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val forward = volumePageDirection(keyCode) ?: return super.onKeyDown(keyCode, event)
        // Holding the key doesn't keep turning pages; one press turns one page
        if (event.repeatCount == 0) pageTurns?.turn(forward)
        return true
    }

    // Consume the key up too, otherwise the system still changes the volume
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        volumePageDirection(keyCode) != null || super.onKeyUp(keyCode, event)

    /** With volume key paging on: volume down = next page (true), volume up = previous page (false); null for other keys, overlays, or when off */
    private fun volumePageDirection(keyCode: Int): Boolean? {
        if (!viewModel.volumeKeyPaging.value) return null
        if (viewModel.panel.value != null || viewModel.viewingImage.value != null || viewModel.editingNote.value != null) return null
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> true
            KeyEvent.KEYCODE_VOLUME_UP -> false
            else -> null
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        viewModel.setSystemDark((newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)
    }

    @Composable
    private fun currentReaderPaper(): ReaderPaper = viewModel.effectivePaper.collectAsStateWithLifecycle().value

    @Composable
    private fun ReaderTheme(content: @Composable () -> Unit) {
        BookReaderTheme(currentReaderPaper().isDark, content)
    }

    // Reading timer: time the screen is in the foreground counts as reading time
    private var resumedAt = 0L

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onResume() {
        super.onResume()
        resumedAt = SystemClock.elapsedRealtime()
        // The system may have brought the status bar back while we were in another app
        updateStatusBar()
    }

    override fun onPause() {
        super.onPause()
        viewModel.persistBrightness()
        if (resumedAt > 0) {
            viewModel.addReadingTime((SystemClock.elapsedRealtime() - resumedAt) / 1000)
            resumedAt = 0
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) lastTouch = Offset(event.rawX, event.rawY)
        return super.dispatchTouchEvent(event)
    }

    /** A footnote pops up above its marker instead of moving to the note, which is often on the same page anyway */
    override fun shouldFollowInternalLink(link: Link, context: HyperlinkNavigator.LinkContext?): Boolean {
        if (context !is HyperlinkNavigator.FootnoteContext) return true
        val html = footnoteHtml(context.noteContent) ?: return true
        footnote = Footnote(html, lastTouch)
        return false
    }

    override fun onExternalLinkActivated(url: AbsoluteUrl) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.toString()))) }
    }

    override fun onDestroy() {
        // Readium keeps highlight listeners in its navigator ViewModel, which a recreated activity reuses; without this
        // the destroyed activity would stay referenced and keep taking the taps meant for the new one
        highlightListener?.let { epubNavigator?.removeDecorationListener(it) }
        super.onDestroy()
        if (isFinishing) viewModel.close()
    }

    companion object {
        private const val EXTRA_BOOK_ID = "book_id"
        private const val NAVIGATOR_TAG = "navigator"

        fun intent(context: Context, bookId: String) =
            Intent(context, ReaderActivity::class.java).putExtra(EXTRA_BOOK_ID, bookId)
    }
}


/** Taps within this share of the page width from either edge (at least [TAP_EDGE_MIN] px) turn the page */
private const val TAP_EDGE_RATIO = 0.3f
private const val TAP_EDGE_MIN = 80f

/** How often the selection menu follows the selection while its handles are dragged */
private const val SELECTION_WATCH_MS = 300L

/** How long the floating brightness HUD stays visible after lifting the finger */
private const val BRIGHTNESS_HUD_HIDE_MS = 850L

/** Decoration group for the in-page highlight of the last opened search hit */
private const val SEARCH_GROUP = "search"
