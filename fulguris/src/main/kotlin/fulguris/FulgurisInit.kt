// Win11 code (not upstream): start-up and small helpers of the built-in Fulguris module, see fulguris/README.md.
package fulguris

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceFragmentCompat

/** Called from the launcher's App.onCreate, only in the processes Fulguris runs in. */
object FulgurisInit {
    private var initialized = false

    /** true for ":fulguris" and ":fulguris_incognito" (the processes named in this module's manifest). */
    @JvmStatic
    fun isFulgurisProcess(packageName: String, processName: String?): Boolean =
        processName == "$packageName:fulguris" || processName == "$packageName:fulguris_incognito"

    @JvmStatic
    @Synchronized
    fun init(application: Application) {
        if (initialized) return
        initialized = true
        App().apply {
            attach(application)
            onCreate()
        }
    }
}

/** Fulguris' main settings file, so that no key collides with the launcher's or Amaze's default preferences. */
fun fulgurisPrefsName(context: Context): String = "${context.packageName}_fulguris"

fun fulgurisPrefs(context: Context): SharedPreferences =
    context.getSharedPreferences(fulgurisPrefsName(context), Context.MODE_PRIVATE)

/** A preference screen that has not named a file of its own uses Fulguris' file. */
fun useFulgurisPrefs(fragment: PreferenceFragmentCompat) {
    val context = fragment.requireContext()
    val manager = fragment.preferenceManager
    if (manager.sharedPreferencesName == "${context.packageName}_preferences") {
        manager.sharedPreferencesName = fulgurisPrefsName(context)
    }
}

/** One of the html / js files that upstream embeds with Mezzanine (prepare-upstream.py puts them on the Java classpath). */
internal fun bundledFile(name: String): String =
    checkNotNull(FulgurisInit::class.java.getResourceAsStream("/fulguris_files/$name")) { "missing bundled file $name" }
        .bufferedReader().use { it.readText() }
