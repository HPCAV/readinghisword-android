package com.readinghisword.app.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.readinghisword.app.MainActivity
import com.readinghisword.app.R
import com.readinghisword.app.RhwApplication
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.robolectric.shadows.ShadowLooper

/**
 * Runs the real app (MainActivity → AppScaffold) under Robolectric and records screenshots
 * into app/src/test/screenshots/ with Roborazzi. Each test class runs in its own JVM (build.gradle.kts).
 */
abstract class UiTestBase {
    @get:Rule
    val compose = createEmptyComposeRule()

    protected val app: RhwApplication get() = ApplicationProvider.getApplicationContext()
    protected val context: Context get() = app

    protected var scenario: ActivityScenario<MainActivity>? = null

    protected fun str(@StringRes id: Int, vararg args: Any): String = context.getString(id, *args)

    /** Starts the app; unless [firstRun], the first-run screen is marked done beforehand. */
    protected fun launch(firstRun: Boolean = false, versions: List<String>? = null) {
        runBlocking {
            if (!firstRun) app.settings.setFirstRunDone()
            if (versions != null) app.settings.setBibleVersions(versions)
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForIdle()
    }

    @After
    fun closeScenario() {
        scenario?.close()
    }

    /** Waits (DataStore and file reads run off the main thread) until a node with [text] exists. */
    @OptIn(ExperimentalTestApi::class)
    protected fun waitForText(text: String, substring: Boolean = false, timeoutMs: Long = 10_000) {
        try {
            compose.waitUntil(timeoutMs) {
                ShadowLooper.idleMainLooper()
                compose.onAllNodes(hasText(text, substring = substring), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("No text '$text'\n" + screenTree(), e)
        }
    }

    /** Everything on screen (all windows), for failure messages. */
    protected fun screenTree(): String {
        val roots = compose.onAllNodes(isRoot())
        return (0 until roots.fetchSemanticsNodes().size).joinToString("\n") { roots[it].printToString(maxDepth = Int.MAX_VALUE) }
    }

    protected fun node(text: String, substring: Boolean = false): SemanticsNodeInteraction =
        compose.onAllNodes(button(text, substring)).onFirst()

    /** Something to tap showing [text] (not a text field that happens to contain it). */
    protected fun button(text: String, substring: Boolean = false) = hasText(text, substring = substring) and hasClickAction() and !hasSetTextAction()

    /** A top-level destination (bottom bar item or navigation rail item). */
    protected fun tab(@StringRes label: Int) {
        val l = str(label)
        waitForText(l)
        compose.onAllNodes(hasText(l) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).onFirst().performClick()
        compose.waitForIdle()
    }

    protected fun back() {
        compose.onAllNodes(hasContentDescription(str(R.string.back)) and hasClickAction()).onFirst().performClick()
        compose.waitForIdle()
    }

    /** Waits until some node matches [m], then returns the first. */
    @OptIn(ExperimentalTestApi::class)
    protected fun waitFor(m: SemanticsMatcher, timeoutMs: Long = 10_000): SemanticsNodeInteraction {
        try {
            compose.waitUntil(timeoutMs) {
                ShadowLooper.idleMainLooper()
                // A node can be detached mid-recomposition; treat that as "not yet".
                try {
                    compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
                } catch (e: IllegalArgumentException) {
                    false
                } catch (e: IllegalStateException) {
                    false
                }
            }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("No node: ${m.description}\n" + screenTree(), e)
        }
        return compose.onAllNodes(m).onFirst()
    }

    protected fun descStartsWith(prefix: String) = SemanticsMatcher("contentDescription starts with '$prefix'") { n ->
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith(prefix) } == true
    }

    /** Bible tab → passage box → open the first result. */
    protected fun openPassage(query: String, expectLabel: String) {
        tab(R.string.site_t_study)
        waitFor(hasSetTextAction()).performTextInput(query)
        waitFor(button(expectLabel)).performClick()
        compose.waitForIdle()
    }

    @OptIn(ExperimentalRoborazziApi::class)
    protected fun shot(name: String) {
        compose.waitForIdle()
        // Pixels need Robolectric's native graphics (see app/build.gradle.kts, -Prhw.screenshots=true).
        if (System.getProperty("rhw.screenshots") != "true") return
        captureScreenRoboImage(
            "src/test/screenshots/$name.png",
            RoborazziOptions(recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)),
        )
    }
}
