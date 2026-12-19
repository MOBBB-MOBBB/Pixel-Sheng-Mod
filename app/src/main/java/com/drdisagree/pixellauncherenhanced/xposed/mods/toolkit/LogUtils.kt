package com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit

import com.drdisagree.pixellauncherenhanced.xposed.utils.DebugRecorder
import android.util.Log
import com.drdisagree.pixellauncherenhanced.xposed.core.ModuleRuntime

fun log(message: String?) {
    writeLog(message)
}

fun log(message: Any?) {
    writeLog(message.toString())
}

fun log(tag: String, message: Any?) {
    writeLog(
        "[PLEnhanced] $tag => $message"
    )
}

fun <T : Any> log(clazz: T, message: Any?) {
    writeLog(
        "[PLEnhanced] ${clazz.javaClass.simpleName.replace("\$Companion", "")} => $message"
    )
}

fun <T : Any> log(clazz: T, throwable: Throwable?) {
    DebugRecorder.recordError(clazz.javaClass.simpleName.replace("\$Companion", ""), null, throwable)
    writeLog(
        "[PLEnhanced] ${clazz.javaClass.simpleName.replace("\$Companion", "")} => $throwable"
    )
}

fun <T : Any> log(clazz: T, exception: Exception?) {
    DebugRecorder.recordError(clazz.javaClass.simpleName.replace("\$Companion", ""), null, exception)
    writeLog(
        "[PLEnhanced] ${clazz.javaClass.simpleName.replace("\$Companion", "")} => $exception"
    )
}

private const val TAG = "PLEnhanced"

private fun writeLog(message: String?) {
    if (ModuleRuntime.isAttached) {
        ModuleRuntime.module.log(Log.INFO, TAG, message.toString())
    } else {
        Log.i(TAG, message.toString())
    }
}
