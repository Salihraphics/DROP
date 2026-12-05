package app.drop

/**
 * The application most tests run in: someone who has already been through onboarding and seen
 * this version's What's new, so tests start on Home. Onboarding tests use [DropApplication] itself to start as a new installation.
 */
class TestDropApplication : DropApplication() {
    override fun onCreate() {
        getSharedPreferences("drop_settings", MODE_PRIVATE).edit()
            .putInt("launch_state", 1)
            .putBoolean("onboarding_done", true)
            .putString("release_notes_seen", packageManager.getPackageInfo(packageName, 0).versionName)
            .commit()
        super.onCreate()
    }
}
