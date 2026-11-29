package com.cyko.invisible

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import com.cyko.invisible.ui.Gate
import com.cyko.invisible.ui.MainActivity
import com.cyko.invisible.ui.VaultViewModel
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Boots the real vault activity and renders its screens to PNG (build/ui-shots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class UiRenderTest {
    private fun shot(view: View, name: String) {
        ShadowLooper.idleMainLooper()
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File("build/ui-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun firstLaunchAsksForACodeThenOpensTheVault() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val vm = ViewModelProvider(activity)[VaultViewModel::class.java]
        assertEquals(Gate.SETUP, vm.gate)
        shot(activity.window.decorView, "1-setup")

        vm.createPin("2468", "2468")
        // PBKDF2 runs on a background dispatcher.
        val deadline = System.currentTimeMillis() + 20_000
        while (vm.gate != Gate.OPEN && System.currentTimeMillis() < deadline) {
            Thread.sleep(50); ShadowLooper.idleMainLooper()
        }
        assertEquals(Gate.OPEN, vm.gate)
        shot(activity.window.decorView, "2-vault-no-space")

        vm.page = com.cyko.invisible.ui.Page.LIMITS
        shot(activity.window.decorView, "3-limits")

        // Leaving the app locks the vault.
        controller.pause().stop()
        assertEquals(Gate.LOCKED, vm.gate)
        controller.start().resume()
        shot(activity.window.decorView, "4-unlock")
    }
}
