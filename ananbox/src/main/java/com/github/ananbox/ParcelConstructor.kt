// Upstream's ParcelConstructor.kt (v0.0.2), with the host package and data folder taken from the Context instead of "com.github.ananbox".
// The ROM holds no package name: it replays the parcel written here.
package com.github.ananbox

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Parcel
import androidx.annotation.RequiresApi
import java.io.File

object ParcelConstructor {
    @RequiresApi(Build.VERSION_CODES.Q)
    fun writeBroadcastIntent(context: Context, binderName: String) {
        val intent = Intent()
        // package = the installed app (also after the CI rename); class = the receiver's Kotlin name
        intent.setComponent(ComponentName(context.packageName, BinderReceiver::class.java.name))
        intent.putExtras(Bundle().apply { putBinder(binderName, Binder()) })

        val file = File(AnanboxInit.dataDir(context), "rootfs/${binderName}BroadcastIntent")
        file.delete() // dumpParcel does not truncate

        val data = Parcel.obtain()
        // argument list as upstream
        data.writeInterfaceToken("android.app.IActivityManager")
        data.writeStrongInterface(null)
        data.writeTypedObject(intent, 0)
        data.writeString(null)
        data.writeStrongInterface(null)
        data.writeInt(0)
        data.writeString(null)
        data.writeTypedObject(null, 0)
        data.writeStringArray(null)
        data.writeInt(0)
        data.writeTypedObject(Bundle(), 0)
        data.writeBoolean(true)
        data.writeBoolean(false)
        data.writeInt(0)
        Anbox.dumpParcel(data, file.absolutePath)
        data.recycle()
    }
}
