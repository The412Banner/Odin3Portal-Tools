package com.the412banner.odin3tools

import android.os.Bundle
import com.the412banner.odin3tools.ui.components.LocalAppDensity
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.the412banner.odin3tools.ui.AppRoot
import com.the412banner.odin3tools.ui.AppViewModel
import com.the412banner.odin3tools.ui.TEXT_SIZES
import com.the412banner.odin3tools.ui.theme.OdinTheme

/**
 * The app draws at one fixed size on every device setting: the short screen side is always [DESIGN_SHORT_DP]
 * (12 % more compact than the Odin 3 Portal at 345 dpi, which is 501 dp), whatever display size or font size the system uses.
 * Text size is the app's own setting (About), limited to sizes the layout was checked with.
 */
private const val DESIGN_SHORT_DP = 570f

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val theme by vm.theme.collectAsStateWithLifecycle()
            val textSize by vm.textSize.collectAsStateWithLifecycle()
            val config = LocalConfiguration.current
            val shortPx = remember(config) {
                val b = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
                minOf(b.width(), b.height())
            }
            val density = Density(shortPx / DESIGN_SHORT_DP, TEXT_SIZES[textSize]?.second ?: 1f)
            CompositionLocalProvider(LocalDensity provides density, LocalAppDensity provides density) {
                OdinTheme(theme) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { AppRoot(vm) }
                }
            }
        }
    }
}
