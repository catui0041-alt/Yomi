package app.yomi.test

import android.app.LocaleManager
import android.content.ContentValues
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.LocaleList
import android.provider.MediaStore
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.core.view.WindowCompat
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.yomi.Graph
import app.yomi.MainActivity
import app.yomi.R
import app.yomi.data.AppAppearance
import app.yomi.data.AppearanceSettingsStore
import app.yomi.data.ChapterEntity
import app.yomi.data.MIGRATION_1_2
import app.yomi.data.MIGRATION_2_3
import app.yomi.data.MangaEntity
import app.yomi.data.ReaderSettings
import app.yomi.data.ReadingDirection
import app.yomi.data.YomiDatabase
import app.yomi.data.selectDirection
import java.io.File
import java.util.Locale
import java.util.regex.Pattern
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith

/** Runs twice on GitHub's API 35 emulator: English/LTR and Arabic/RTL. */
@RunWith(AndroidJUnit4::class)
class M1UserJourneyTest {

    @get:Rule val compose = createEmptyComposeRule()
    @get:Rule val testName = TestName()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val locale = InstrumentationRegistry.getArguments().getString("locale", "en")
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun prepareFreshLibrary() {
        check(InstrumentationRegistry.getArguments().getString("ciDevice") == "true") {
            "These destructive fixture resets are for the disposable GitHub emulator only"
        }
        device.executeShellCommand("cmd uimode night no")
        context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(locale)
        Locale.setDefault(Locale.forLanguageTag(locale))
        Graph.appearanceSettings.select(AppAppearance.Dark)
        Graph.readerSettings.update { ReaderSettings() }
        Graph.shelfLocation.clear()
        val database = Room.databaseBuilder(context, YomiDatabase::class.java, "yomi.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
        database.clearAllTables()
        database.close()
        File(context.getExternalFilesDir(null) ?: context.filesDir, "shelf").deleteRecursively()
    }

    @After
    fun finish() {
        try {
            if (scenario != null) screenshot("${testName.methodName}-end")
        } finally {
            scenario?.close()
        }
    }

    private fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor("library")
    }

    private fun text(id: Int, vararg args: Any): String {
        val config = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(this@M1UserJourneyTest.locale))
        }
        return context.createConfigurationContext(config).getString(id, *args)
    }

    private fun waitFor(tag: String) {
        compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tab(id: Int) = compose.onNode(
        hasText(text(id)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab),
    )

    private fun assertTab(id: Int) {
        tab(id).assertIsSelected()
        compose.waitForIdle()
        val selected = tab(id).fetchSemanticsNode().boundsInRoot
        val indicator = compose.onNodeWithTag("navigation-indicator").fetchSemanticsNode().boundsInRoot
        assertEquals("Indicator must sit under the selected tab in $locale", selected.center.x, indicator.center.x, 2f)
    }

    private fun libraryAction(id: Int) {
        compose.onNodeWithTag("library").performScrollToNode(hasText(text(id)))
        compose.onNodeWithText(text(id)).performClick()
    }

    @Test
    fun freshInstallOpensLibraryAndBrowseWorksOffline() {
        launch()
        compose.onNodeWithText(text(R.string.library_empty_title)).assertIsDisplayed()
        assertTab(R.string.tab_library)
        screenshot("empty-library")

        libraryAction(R.string.library_browse_sources)
        waitFor("browse")
        assertTab(R.string.tab_browse)
        compose.onNodeWithTag("browse").performScrollToNode(hasText(text(R.string.browse_no_files)))
        compose.onNodeWithText(text(R.string.browse_no_files)).assertIsDisplayed()
        tab(R.string.tab_library).performClick()
        assertTab(R.string.tab_library)
        compose.onNodeWithText(text(R.string.library_empty_title)).assertIsDisplayed()
    }

    @Test
    fun gridListAndSearchKeepRealSourceAndProgress() {
        runBlocking {
            Graph.library.saveManga(MangaEntity(1, "local", "alpha", "M1 Alpha", null, "Author", null, true))
            Graph.library.saveManga(MangaEntity(2, "local", "beta", "M1 Beta", null, null, null, true))
            Graph.library.saveChapters(listOf(
                ChapterEntity(1, "2", "الفصل ٢", 2f, read = true),
                ChapterEntity(1, "10", "Chapter 10", 10f),
            ))
        }
        launch()
        compose.onNodeWithTag("library").performScrollToNode(hasText("M1 Alpha"))
        val alpha = compose.onNodeWithText("M1 Alpha").fetchSemanticsNode().boundsInRoot
        val beta = compose.onNodeWithText("M1 Beta").fetchSemanticsNode().boundsInRoot
        assertEquals(alpha.top, beta.top, 2f)
        compose.onNodeWithText(text(R.string.library_progress, 1, 2)).assertIsDisplayed()
        compose.onAllNodes(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0.5f, 0f..1f)),
            useUnmergedTree = true,
        ).assertCountEquals(1)
        screenshot("library-grid")

        compose.onNodeWithContentDescription(text(R.string.library_switch_to_list)).performClick()
        compose.onNodeWithText(text(R.string.library_progress, 1, 2)).assertIsDisplayed()
        val rowA = compose.onNodeWithText("M1 Alpha").fetchSemanticsNode().boundsInRoot
        val rowB = compose.onNodeWithText("M1 Beta").fetchSemanticsNode().boundsInRoot
        assertTrue(rowB.top > rowA.top)
        screenshot("library-list")

        compose.onNodeWithContentDescription(text(R.string.library_search_open)).performClick()
        compose.onNodeWithText(text(R.string.library_search_hint)).performTextInput("Author")
        compose.onNodeWithText("M1 Alpha").assertIsDisplayed()
        compose.onNodeWithText("M1 Beta").assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.library_search_close)).performClick()
        compose.onNodeWithText("M1 Beta").assertIsDisplayed()
    }

    @Test
    fun favoritesFiltersAndManualCompletionAreReal() {
        runBlocking {
            Graph.library.saveManga(
                MangaEntity(11, "local", "fav", "Filtered Alpha", null, null, null, true, favorite = true),
            )
            Graph.library.saveManga(
                MangaEntity(12, "local", "plain", "Filtered Beta", null, null, null, true),
            )
            Graph.library.saveChapters(
                listOf(ChapterEntity(11, "1", "Alpha 1", 1f, totalPages = 5)),
            )
            Graph.library.saveChapters(
                listOf(
                    ChapterEntity(
                        12,
                        "1",
                        "Beta 1",
                        1f,
                        read = true,
                        lastPageRead = 4,
                        totalPages = 5,
                    ),
                ),
            )
        }
        launch()
        waitFor("library-filter-unread")

        compose.onNodeWithTag("library-filter-unread").performClick()
        compose.onNodeWithText("Filtered Alpha").assertIsDisplayed()
        compose.onNodeWithText("Filtered Beta").assertDoesNotExist()

        compose.onNodeWithTag("library-filter-favorites").performClick()
        compose.onNodeWithText("Filtered Alpha").assertIsDisplayed()
        compose.onNodeWithText("Filtered Beta").assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.library_favorite_desc)).assertExists()

        compose.onNodeWithTag("library-filter-all").performClick()
        compose.onNodeWithText("Filtered Beta").assertIsDisplayed()

        compose.onNodeWithText("Filtered Alpha").performClick()
        waitFor("manga-chapters")
        compose.onNodeWithContentDescription(text(R.string.manga_chapter_actions)).performClick()
        compose.onNodeWithText(text(R.string.manga_mark_read)).performClick()
        compose.waitUntil(5_000) {
            runBlocking { Graph.library.chapters(11).single().read }
        }
        compose.onNodeWithText(text(R.string.manga_read_summary, 1, 1)).assertIsDisplayed()

        compose.onNodeWithContentDescription(text(R.string.manga_favorite_remove)).performClick()
        compose.waitUntil(5_000) { runBlocking { !requireNotNull(Graph.library.manga(11)).favorite } }
        compose.onNodeWithContentDescription(text(R.string.manga_back)).performClick()
        waitFor("library")
        compose.onNodeWithTag("library-filter-favorites").performClick()
        compose.onNodeWithText(text(R.string.library_filter_favorites_empty_title)).assertIsDisplayed()
    }

    @Test
    fun appearancePersistsAndFollowsSystemWithoutChangingTab() {
        launch()
        tab(R.string.tab_more).performClick()
        waitFor("more")
        assertTab(R.string.tab_more)
        compose.onNodeWithText(text(R.string.appearance_dark)).assertIsSelected()
        assertSurface(light = false)

        compose.onNodeWithText(text(R.string.appearance_light)).performClick()
        assertSurface(light = true)
        assertSystemBars(light = true)
        assertTab(R.string.tab_more)
        screenshot("appearance-light")
        scenario!!.recreate()
        waitFor("more")
        compose.onNodeWithText(text(R.string.appearance_light)).assertIsSelected()
        assertEquals(AppAppearance.Light, AppearanceSettingsStore(context).appearance.value)
        assertSurface(light = true)
        assertTab(R.string.tab_more)

        compose.onNodeWithText(text(R.string.appearance_system)).performClick()
        assertSurface(light = true)
        device.executeShellCommand("cmd uimode night yes")
        assertSurface(light = false)
        assertSystemBars(light = false)
        assertTab(R.string.tab_more)
        compose.onNodeWithText(text(R.string.appearance_light)).performClick()
        assertSurface(light = true)
        assertEquals(ReaderSettings().background, Graph.readerSettings.settings.value.background)
    }

    @Test
    fun safFolderAndCbzReadWithIndependentDirectionsAndResume() {
        Graph.appearanceSettings.select(AppAppearance.Light)
        Graph.readerSettings.update { it.selectDirection(ReadingDirection.RightToLeft) }
        launch()
        libraryAction(R.string.library_choose_my_folder)
        openTestDocumentsRoot()
        device.wait(Until.findObject(By.text("M1 shelf")), 10_000).click()
        device.wait(Until.findObject(By.text(Pattern.compile("(?i)use this folder"))), 10_000).click()
        device.wait(Until.findObject(By.res("android:id/button1")), 10_000).click()
        waitFor("library")
        compose.waitUntil(15_000) { runBlocking { Graph.library.snapshot().titles.isNotEmpty() } }
        assertNotNull(Graph.shelfLocation.tree.value)
        assertTrue(context.contentResolver.persistedUriPermissions.any {
            it.uri.toString() == Graph.shelfLocation.tree.value && it.isReadPermission
        })
        compose.onNodeWithTag("library").performScrollToNode(hasText("M1 title ١٢"))
        compose.onNodeWithText("M1 title ١٢").performClick()
        waitFor("manga-chapters")
        val id = runBlocking { Graph.library.snapshot().titles.single().manga.id }
        assertEquals(listOf("الفصل ٢", "الفصل 10"), runBlocking { Graph.library.chapters(id).map { it.name } })
        openChapter("الفصل ٢")
        assertPage(1, Color(45, 140, 85))
        assertSystemBars(light = false)
        compose.onNodeWithTag("reader-pages").performTouchInput { swipeRight() }
        assertPage(2, Color(45, 90, 180))
        compose.waitUntil(5_000) { runBlocking { Graph.library.chapters(id).first().lastPageRead == 1 } }
        scenario!!.recreate()
        waitFor("reader-pages")
        assertPage(2, Color(45, 90, 180))
        screenshot("reader-rtl-resumed")
        compose.onNodeWithContentDescription(text(R.string.action_close)).performClick()
        waitFor("manga-chapters")
        assertSystemBars(light = true)

        openChapter("الفصل 10")
        assertPage(1, Color(45, 140, 85))
        compose.onNodeWithContentDescription(text(R.string.reader_display_settings)).performClick()
        compose.onNodeWithText(text(R.string.reader_ltr)).performClick()
        screenshot("reader-settings")
        device.pressBack()
        compose.waitForIdle()
        assertEquals(ReadingDirection.LeftToRight, Graph.readerSettings.settings.value.direction)
        compose.onNodeWithTag("reader-pages").performTouchInput { swipeLeft() }
        assertPage(2, Color(45, 90, 180))
        screenshot("reader-cbz-ltr")
    }

    @Test
    fun restoreActionUsesSystemPickerAndKeepsChapterProgress() {
        launch()
        libraryAction(R.string.library_restore_backup)
        openTestDocumentsRoot()
        device.wait(Until.findObject(By.text("M1 backup.json")), 10_000).click()
        waitFor("library")
        compose.waitUntil(15_000) { runBlocking { Graph.library.snapshot().titles.isNotEmpty() } }
        val restored = runBlocking { Graph.library.snapshot().titles.single() }
        assertEquals("M1 restored ١٢", restored.manga.title)
        assertTrue(restored.chapters.first().read)
        assertEquals(2, restored.chapters.first().lastPageRead)
        assertEquals(3, restored.chapters.first().totalPages)
        scenario!!.close()
        launch()
        compose.onNodeWithTag("library").performScrollToNode(hasText(text(R.string.library_progress, 1, 2)))
        compose.onNodeWithText(text(R.string.library_progress, 1, 2)).assertIsDisplayed()
    }

    private fun openChapter(name: String) {
        compose.onNodeWithTag("manga-chapters").performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        waitFor("reader-pages")
    }

    private fun openTestDocumentsRoot() {
        val root = By.text("Yomi test files")
        if (!device.wait(Until.hasObject(root), 1_000)) {
            val drawer = device.wait(
                Until.findObject(By.desc(Pattern.compile("(?i)show roots|show navigation drawer|open navigation drawer"))),
                10_000,
            )
            assertNotNull("DocumentsUI navigation drawer", drawer)
            drawer.click()
        }
        val item = device.wait(Until.findObject(root), 10_000)
        assertNotNull("Test DocumentsProvider must appear in the real picker", item)
        item.click()
    }

    private fun assertSurface(light: Boolean) {
        compose.waitUntil(10_000) {
            val pixels = compose.onNodeWithTag("app-surface").captureToImage().toPixelMap()
            val luminance = pixels[1, pixels.height / 2].luminance()
            if (light) luminance > 0.8f else luminance < 0.05f
        }
    }

    private fun assertSystemBars(light: Boolean) {
        compose.waitForIdle()
        scenario!!.onActivity {
            val bars = WindowCompat.getInsetsController(it.window, it.window.decorView)
            assertEquals(light, bars.isAppearanceLightStatusBars)
            assertEquals(light, bars.isAppearanceLightNavigationBars)
        }
    }

    private fun assertPage(page: Int, color: Color) {
        compose.waitUntil(15_000) {
            val pixels = compose.onNodeWithTag("reader-pages").captureToImage().toPixelMap()
            val actual = pixels[pixels.width / 2, pixels.height / 2]
            abs(actual.red - color.red) < 0.03f && abs(actual.green - color.green) < 0.03f &&
                abs(actual.blue - color.blue) < 0.03f
        }
        compose.onNodeWithText(text(R.string.reader_page_counter, page, 3)).assertIsDisplayed()
    }

    private fun screenshot(label: String) {
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$locale-$label.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Yomi-UI")
        }
        val uri = requireNotNull(context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        requireNotNull(context.contentResolver.openOutputStream(uri)).use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }
}
