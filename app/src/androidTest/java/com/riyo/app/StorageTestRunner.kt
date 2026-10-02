package com.riyo.app

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner

/**
 * On-device tests run inside the app's own package. This runner starts a bare [Application] instead of
 * [RiyoApplication], so the app's real storage is never opened, converted or migrated by a test run.
 */
class StorageTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader?, className: String?, context: Context?): Application =
        super.newApplication(cl, Application::class.java.name, context)
}
