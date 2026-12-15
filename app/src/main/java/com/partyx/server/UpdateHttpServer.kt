package com.partyx.server

import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.io.File

class UpdateHttpServer(private val updateDirectory: File) : NanoHTTPD("0.0.0.0", 8787) {
    private val backend = PartyXBackend(updateDirectory)
    fun adminKey(): String = backend.adminKeyFile.readText().trim()
    fun createReward(coins: Int, code: String = ""): JSONObject = backend.createReward(coins, code)
    fun resetLeaderboard(): JSONObject = backend.resetLeaderboard()

    private fun json(data: JSONObject, status: Response.IStatus = Response.Status.OK): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", data.toString())

    private fun body(session: IHTTPSession): JSONObject {
        val files = HashMap<String, String>()
        return try {
            session.parseBody(files)
            JSONObject(files["postData"] ?: "{}")
        } catch (_: Exception) { JSONObject() }
    }

    override fun serve(session: IHTTPSession): Response {
        if (session.method == Method.OPTIONS) {
            return newFixedLengthResponse(Response.Status.OK, "text/plain", "").apply {
                addHeader("Access-Control-Allow-Origin", "*")
                addHeader("Access-Control-Allow-Headers", "Content-Type, X-PartyX-Admin")
                addHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
            }
        }
        val response = try {
            when (session.uri) {
                "/health" -> newFixedLengthResponse(Response.Status.OK, "text/plain; charset=utf-8", "PARTY X game API online")
                "/api/profile" -> json(backend.profile(session.parms["username"] ?: "Player"))
                "/api/leaderboard" -> json(backend.leaderboard())
                "/api/shop" -> json(backend.shop())
                "/api/rooms/create" -> {
                    val b = body(session)
                    json(backend.createRoom(b.optString("username", "Player"), b.optString("game", "مافیا")))
                }
                "/api/rooms/join" -> {
                    val b = body(session)
                    val result = backend.joinRoom(b.optString("code"), b.optString("username", "Player"))
                    json(result, if (result.has("error")) Response.Status.NOT_FOUND else Response.Status.OK)
                }
                "/api/match/result" -> {
                    val b = body(session)
                    json(backend.matchResult(b.optString("username", "Player"), b.optBoolean("won"), b.optBoolean("privateMatch")))
                }
                "/api/redeem" -> {
                    val b = body(session)
                    val result = backend.redeem(b.optString("username", "Player"), b.optString("code"))
                    json(result, if (result.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK)
                }
                "/api/admin/reward/create" -> {
                    if (!backend.isAdmin(session.headers["x-partyx-admin"] ?: "")) {
                        json(JSONObject().put("error", "unauthorized"), Response.Status.FORBIDDEN)
                    } else {
                        val b = body(session)
                        val result = backend.createReward(b.optInt("coins", 100), b.optString("code"))
                        json(result, if (result.has("error")) Response.Status.CONFLICT else Response.Status.OK)
                    }
                }
                "/api/admin/leaderboard/reset" -> {
                    if (!backend.isAdmin(session.headers["x-partyx-admin"] ?: "")) {
                        json(JSONObject().put("error", "unauthorized"), Response.Status.FORBIDDEN)
                    } else json(backend.resetLeaderboard())
                }
                "/api/admin/key" -> {
                    // The key is only returned to the local server manager UI via an explicit request.
                    if (session.remoteIpAddress != "127.0.0.1" && session.remoteIpAddress != "0:0:0:0:0:0:0:1") {
                        json(JSONObject().put("error", "local_only"), Response.Status.FORBIDDEN)
                    } else json(JSONObject().put("adminKey", backend.adminKeyFile.readText().trim()))
                }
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
        } catch (e: Exception) {
            json(JSONObject().put("error", "server_error").put("message", e.message ?: "unknown"), Response.Status.INTERNAL_ERROR)
        }
        response.addHeader("Access-Control-Allow-Origin", "*")
        response.addHeader("Cache-Control", "no-store")
        return response
    }
}
