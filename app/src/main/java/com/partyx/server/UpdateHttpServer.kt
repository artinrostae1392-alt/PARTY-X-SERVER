package com.partyx.server

import fi.iki.elonen.NanoHTTPD
import java.io.File

class UpdateHttpServer(private val updateDirectory: File) : NanoHTTPD("0.0.0.0", 8787) {
    override fun serve(session: IHTTPSession): Response {
        return when (session.uri) {
            "/health" -> newFixedLengthResponse(Response.Status.OK, "text/plain; charset=utf-8", "PARTY X update service online")
            "/update/latest.json" -> {
                val manifest = File(updateDirectory, "latest.json")
                if (!manifest.isFile) newFixedLengthResponse(Response.Status.NOT_FOUND, "application/json", "{\"error\":\"no_release\"}")
                else newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", manifest.readText(Charsets.UTF_8))
            }
            "/update/latest.apk" -> {
                val apk = File(updateDirectory, "latest.apk")
                if (!apk.isFile) newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "No APK published")
                else newChunkedResponse(Response.Status.OK, "application/vnd.android.package-archive", apk.inputStream())
            }
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found")
        }
    }
}
