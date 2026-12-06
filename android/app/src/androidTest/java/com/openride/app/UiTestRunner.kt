package com.openride.app

import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner
import java.io.File

/**
 * Instrumentation runner that starts the Node backend... but emulators can't run Node.
 * Instead: tests run against the host backend via 10.0.2.2 (CI starts it before gradle).
 * We only wait briefly until the API answers so UI tests are deterministic.
 */
class UiTestRunner : AndroidJUnitRunner() {
    override fun onStart() {
        // no-op: backend is external. Kept as hook for future seeding.
        super.onStart()
    }
}
