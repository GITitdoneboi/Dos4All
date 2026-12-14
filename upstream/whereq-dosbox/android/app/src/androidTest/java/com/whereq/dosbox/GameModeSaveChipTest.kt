package com.whereq.dosbox

import android.content.Intent
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The gamepad's SAVE chip, on a device.
 *
 * The chip does one thing now, and *when* it may do it is the point of the
 * test:
 *
 *  - with a game running, a tap opens the **Save states** sheet over the
 *    gamepad, where a slot can be saved into or loaded from;
 *  - at a plain DOS prompt there is no machine to snapshot, so the chip is
 *    greyed out and does not answer at all.
 *
 * The JVM tests cannot cover this. Whether a tap reaches the chip is the
 * framework's business - a disabled view is never handed the touch - and the
 * only honest way to see that is to put the gamepad in a real window and
 * inject real pointer events. So the gamepad is added to the activity, the
 * chips are found by what they say to a screen reader, and the taps go
 * through [Instrumentation.sendPointerSync], which is what a finger does.
 */
@RunWith(AndroidJUnit4::class)
class GameModeSaveChipTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private lateinit var activity: WhereqDosboxActivity
    private lateinit var gamepad: GameModeView
    private lateinit var recorder: Recorder

    /** Counts what the gamepad asks the activity to do. */
    private class Recorder : GameModeView.Listener {
        var statesRequested = 0
        override fun onExitToKeyboard() = Unit
        override fun onFilesRequested() = Unit
        override fun onProfileChanged(profile: GameModeView.Profile) = Unit
        override fun onDpadChanged(dpad: GameModeView.Dpad) = Unit
        override fun onRemapsChanged(remaps: Map<String, String>) = Unit
        override fun onStatesRequested() {
            statesRequested++
        }
    }

    @Before
    fun launchTheApp() {
        val intent = Intent(
            InstrumentationRegistry.getInstrumentation().targetContext,
            WhereqDosboxActivity::class.java
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activity = instrumentation.startActivitySync(intent) as WhereqDosboxActivity

        recorder = Recorder()
        gamepad = GameModeView(activity)
        gamepad.setListener(recorder)
        // The gamepad goes into the activity's window, so the taps that follow
        // travel the same way a finger's would.
        onMain {
            activity.addContentView(
                gamepad,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
        instrumentation.waitForIdleSync()

        // The pads are built by a rebuild, and a rebuild needs a size, so wait
        // for the window to lay the gamepad out and then rebuild it.
        waitForSize()
        onMain {
            gamepad.restoreState(
                GameModeView.Profile.HYBRID, GameModeView.Dpad.ARROWS, emptyMap()
            )
        }
        instrumentation.waitForIdleSync()
    }

    /* ------------------------------------------------------------------ */

    /**
     * At a plain DOS prompt there is no machine to snapshot: the chip is
     * greyed out, it says so when it is read out, and a tap does nothing.
     */
    @Test
    fun theChipIsDeadWithoutAGame() {
        val chip = theSaveChip()

        assertFalse("the SAVE chip should be disabled without a game", chip.isEnabled)
        assertEquals("the SAVE chip should be dimmed without a game", 0.4f, chip.alpha, 0.01f)
        assertEquals(
            "a screen reader should be told why the chip is dead",
            "Save states: start a game first",
            chip.contentDescription
        )

        tapTheChip(chip)
        assertEquals(
            "a tap on a dead chip should not open the Save states sheet",
            0,
            recorder.statesRequested
        )
    }

    /**
     * With a game running, the chip comes alive and a tap opens the Save
     * states sheet.
     */
    @Test
    fun theChipOpensTheStatesSheetWhileAGameRuns() {
        onMain { gamepad.setGameLive(true) }
        instrumentation.waitForIdleSync()

        val chip = theSaveChip()
        assertTrue("the SAVE chip should be enabled while a game runs", chip.isEnabled)
        assertEquals("the SAVE chip should be at full opacity", 1f, chip.alpha, 0.01f)
        assertEquals(
            "the chip should describe what it does",
            "Save states: save the running game, or load a slot",
            chip.contentDescription
        )

        tapTheChip(chip)
        assertEquals(
            "a tap should open the Save states sheet",
            1,
            recorder.statesRequested
        )
    }

    /**
     * One button, one behaviour: the chip answers a tap and nothing else. The
     * old long press is gone, so there is no second, hidden way into the
     * sheet.
     */
    @Test
    fun theChipHasOnlyOneBehaviour() {
        val chip = theSaveChip()
        assertTrue("the SAVE chip should have a click listener", chip.hasOnClickListeners())
        assertFalse(
            "the SAVE chip should have no long-press listener",
            chip.hasOnLongClickListeners()
        )
    }

    /**
     * The gamepad is rebuilt on every remap and every layout change, and the
     * chip is built with it - so the live state has to survive the rebuild,
     * or a chip would come back greyed out in the middle of a game.
     */
    @Test
    fun theChipKeepsItsStateAcrossARebuild() {
        onMain { gamepad.setGameLive(true) }
        instrumentation.waitForIdleSync()

        // A rebuild is what a profile change does.
        onMain { gamepad.setProfile(GameModeView.Profile.ACTION, notify = false) }
        instrumentation.waitForIdleSync()

        val chip = theSaveChip()
        assertTrue(
            "the SAVE chip should still be enabled after a rebuild",
            chip.isEnabled
        )
        tapTheChip(chip)
        assertEquals(
            "the rebuilt chip should still open the Save states sheet",
            1,
            recorder.statesRequested
        )
    }

    /* ------------------------------------------------------------------ */

    /**
     * The SAVE chip: the only view on the gamepad that says what it is for
     * with a content description.
     */
    private fun theSaveChip(): View {
        var found: View? = null
        onMain {
            found = collect(gamepad).firstOrNull {
                it.contentDescription?.startsWith("Save states:") == true
            }
        }
        assertNotNull("the gamepad should carry a SAVE chip", found)
        return found!!
    }

    /**
     * A real tap: a press and a release, injected into the window the way a
     * finger's would be.
     */
    private fun tapTheChip(chip: View) {
        val where = IntArray(2)
        onMain { chip.getLocationOnScreen(where) }
        val x = where[0] + chip.width / 2f
        val y = where[1] + chip.height / 2f

        val downTime = SystemClock.uptimeMillis()
        val press = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val release = MotionEvent.obtain(
            downTime, SystemClock.uptimeMillis() + 50, MotionEvent.ACTION_UP, x, y, 0
        )
        try {
            instrumentation.sendPointerSync(press)
            instrumentation.sendPointerSync(release)
        } finally {
            press.recycle()
            release.recycle()
        }
        instrumentation.waitForIdleSync()
    }

    /** Waits for the window to give the gamepad a size. */
    private fun waitForSize() {
        for (i in 0 until 100) {
            var sized = false
            onMain { sized = gamepad.width > 0 && gamepad.height > 0 }
            if (sized) return
            instrumentation.waitForIdleSync()
            SystemClock.sleep(50)
        }
        throw AssertionError("the gamepad was never laid out")
    }

    /** Every view below [view], [view] itself included. */
    private fun collect(view: View): List<View> {
        val views = mutableListOf<View>()
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                views.addAll(collect(view.getChildAt(i)))
            }
        }
        views.add(view)
        return views
    }

    /** Runs [block] on the UI thread and returns its result. */
    private fun <T> onMain(block: () -> T): T {
        var result: Any? = null
        instrumentation.runOnMainSync { result = block() }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }
}
