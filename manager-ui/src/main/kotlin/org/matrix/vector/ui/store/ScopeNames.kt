package org.matrix.vector.ui.store

import org.matrix.vector.ui.module.ModuleDetection

/**
 * A legacy module's declared scope, spelled the way everything else here spells it.
 *
 * Delegates to [ModuleDetection.swapLegacyFrameworkNames] so the store and APK detector stay in sync.
 */
fun swapLegacyFrameworkNames(scope: List<String>): List<String> =
    ModuleDetection.swapLegacyFrameworkNames(scope)
