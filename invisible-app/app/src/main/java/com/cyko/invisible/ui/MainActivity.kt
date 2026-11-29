package com.cyko.invisible.ui

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.cyko.invisible.profile.ProfileAdmin
import kotlinx.coroutines.CompletableDeferred

class MainActivity : ComponentActivity() {
    private val vm: VaultViewModel by viewModels()
    private var pending: CompletableDeferred<ActivityResult>? = null
    private val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        pending?.complete(it)
        pending = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots, no screen recording, blank thumbnail in Recents.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)

        if (ProfileAdmin(this).isProfileOwner) {
            // Someone opened the back-end copy that lives inside the space.
            setContent { InvisibleTheme { ProfileSideScreen { finish() } } }
            return
        }

        vm.runner = { intent ->
            val d = CompletableDeferred<ActivityResult>()
            pending?.cancel()
            pending = d
            launcher.launch(intent)
            d.await()
        }
        vm.starter = { startActivity(it) }
        setContent { InvisibleTheme { InvisibleRoot(vm) } }
    }

    override fun onResume() {
        super.onResume()
        vm.onResumed()
    }

    override fun onStop() {
        super.onStop()
        // Leaving the vault for anything but our own round-trips locks it.
        if (!vm.expectingReturn) vm.lockVault()
    }

    override fun onDestroy() {
        vm.runner = null
        vm.starter = null
        super.onDestroy()
    }
}
