// Upstream's MainActivity.kt (v0.0.2), with: data in files/ananbox, the ROM installed from the APK's assets (no file picker),
// the handshake files rewritten on every start, and this module's own resource and library names.
package com.github.ananbox

import android.Manifest
import android.app.ProgressDialog
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.system.Os
import android.util.DisplayMetrics
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.github.ananbox.databinding.AnActivityMainBinding
import com.hzy.libp7zip.P7ZipApi
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private val TAG = "MainActivity"
    private val anDir by lazy { AnanboxInit.dataDir(applicationContext) }
    private lateinit var binding: AnActivityMainBinding
    private lateinit var mSurfaceView: SurfaceView

    private val mSurfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {
            val metrics = DisplayMetrics()
            windowManager.defaultDisplay.getRealMetrics(metrics)
            if (Anbox.initRuntime(mSurfaceView.width, mSurfaceView.height, metrics.densityDpi)) {
                Anbox.createSurface(holder.surface)
                Anbox.startRuntime()
                startGuest()
            } else {
                Anbox.createSurface(holder.surface)
            }
        }

        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

        override fun surfaceDestroyed(holder: SurfaceHolder) {
            Anbox.destroySurface()
        }
    }

    private fun startGuest() {
        // rewritten each start: the package name and the host's transaction code may have changed with an update
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ParcelConstructor.writeBroadcastIntent(applicationContext, "local")
            ParcelConstructor.writeBroadcastIntent(applicationContext, "binder")
        }
        File(anDir, "rootfs/trans_code").writeText(Anbox.getBroadcastIntentTransactionCode().toString())

        // the ROM's run.sh starts proot with "-v 255" (logs every system call), which makes the boot extremely slow and proot.log huge
        val runScript = File(anDir, "rootfs/run.sh")
        val script = runScript.readText()
        if ("-v 255" in script) runScript.writeText(script.replace("-v 255", "-v 0"))

        val libDir = applicationContext.applicationInfo.nativeLibraryDir
        // proot must not exec its loader from app data (blocked for targetSdk 29+)
        Os.setenv("PROOT_LOADER", "$libDir/libanprootloader.so", true)
        if (File(libDir, "libanprootloader32.so").exists()) {
            Os.setenv("PROOT_LOADER_32", "$libDir/libanprootloader32.so", true)
        }
        Anbox.startContainer("$libDir/libanproot.so")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val insets = WindowCompat.getInsetsController(window, window.decorView)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets.hide(WindowInsetsCompat.Type.systemBars())

        binding = AnActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (!File(anDir, "rootfs").exists()) {
            installRom()
            return
        }

        Anbox.setPath(anDir.path)
        mSurfaceView = SurfaceView(this)
        mSurfaceView.holder.addCallback(mSurfaceCallback)
        binding.root.addView(mSurfaceView, 0)
        mSurfaceView.setOnTouchListener(Anbox)
        binding.anFab.setOnClickListener {
            startActivity(Intent(applicationContext, SettingsActivity::class.java))
        }
        binding.anFab.setOnLongClickListener {
            saveLogs()
            true
        }
    }

    /** Long press on the wrench button: writes the container's logs to Download/ananbox-log-<time>.txt. */
    private fun saveLogs() {
        thread {
            val message = try {
                val name = "ananbox-log-${System.currentTimeMillis()}.txt"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
                contentResolver.openOutputStream(uri)!!.bufferedWriter().use { out ->
                    out.write("Android ${Build.VERSION.SDK_INT}, ${Build.MODEL}, targetSdk ${applicationInfo.targetSdkVersion}\n")
                    for (path in listOf("proot.log", "rootfs/data/system.log")) {
                        out.write("\n===== $path =====\n")
                        out.write(headAndTail(File(anDir, path)))
                    }
                    out.write("\n===== logcat =====\n")
                    val logcat = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "3000"))
                    logcat.inputStream.bufferedReader().use { out.write(it.readText()) }
                }
                "Saved: Download/$name"
            } catch (e: Exception) {
                Log.e(TAG, "saving logs failed", e)
                "Log not saved: ${e.message}"
            }
            runOnUiThread { Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show() }
        }
    }

    /** proot.log can be huge (verbose mode), so only its start and end are kept. */
    private fun headAndTail(file: File, part: Int = 200_000): String {
        if (!file.isFile) return "(missing)\n"
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val length = raf.length()
                fun read(from: Long, size: Int): String {
                    val bytes = ByteArray(size)
                    raf.seek(from)
                    raf.readFully(bytes)
                    return String(bytes)
                }
                if (length <= part * 2) read(0, length.toInt())
                else read(0, part) + "\n..... (cut) .....\n" + read(length - part, part)
            }
        } catch (e: Exception) {
            "(cannot read: ${e.message})\n"
        }
    }

    /** Unpacks assets/ananbox/rootfs.7z into a staging folder and moves it into place only when complete. */
    private fun installRom() {
        val dialog = ProgressDialog(this).apply {
            setTitle(getString(R.string.an_rom_installer_extracting_title))
            setMessage(getString(R.string.an_rom_installer_extracting_msg))
            setProgressStyle(ProgressDialog.STYLE_SPINNER)
            setCancelable(false)
            show()
        }
        thread {
            val archive = File(anDir, "rootfs.7z")
            val staging = File(anDir, "staging")
            val ok = try {
                // "rm" does not follow the ROM's symlinks, unlike File.deleteRecursively()
                Runtime.getRuntime().exec(arrayOf("rm", "-rf", staging.path)).waitFor()
                assets.open("ananbox/rootfs.7z").use { input -> archive.outputStream().use { input.copyTo(it) } }
                val code = P7ZipApi.executeCommand(
                    String.format(
                        Locale.US, "7z x -mmt=%d -aoa '%s' '-o%s'",
                        Runtime.getRuntime().availableProcessors(), archive.absolutePath, staging.absolutePath
                    )
                )
                // 0 = fine, 1 = warnings only
                (code == 0 || code == 1) && File(staging, "rootfs/run.sh").isFile &&
                    File(staging, "rootfs").renameTo(File(anDir, "rootfs"))
            } catch (e: Exception) {
                Log.e(TAG, "ROM install failed", e)
                false
            }
            archive.delete()
            File(anDir, "tmp").mkdirs()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                dialog.dismiss()
                if (ok) {
                    recreate()
                } else {
                    Toast.makeText(this, R.string.an_rom_failed, Toast.LENGTH_LONG).show()
                    finish()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 1)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Anbox.stopRuntime()
    }
}
