package com.partyx.server

import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.io.File

class UpdateHttpServer(private val updateDirectory: File) : NanoHTTPD("0.0.0.0",8787) {
    private val backend=PartyXBackend(updateDirectory)
    fun adminKey(): String=backend.adminKeyFile.readText().trim()
    fun createReward(coins:Int,code:String="",maxPeople:Int=0,usesPerPerson:Int=1):JSONObject=backend.createReward(coins,code,maxPeople,usesPerPerson)
    fun listRewards():JSONObject=backend.listRewards()
    fun deactivateReward(code:String):JSONObject=backend.deactivateReward(code)
    fun temporarilyBlockReward(code:String,durationMinutes:Int):JSONObject=backend.temporarilyBlockReward(code,durationMinutes)
    fun resetLeaderboard():JSONObject=backend.resetLeaderboard()
    fun grantCoins(username:String,amount:Int):JSONObject=backend.adminGrantCoins(username,amount)
    fun grantGems(username:String,amount:Int):JSONObject=backend.adminGrantGems(username,amount)
    fun grantItem(username:String,itemId:String):JSONObject=backend.adminGrantItem(username,itemId)
    fun shopCatalog():JSONObject=backend.shop()
    fun updateShopPrice(key:String,itemId:String,originalPrice:Int,salePrice:Int,saleEnabled:Boolean):JSONObject=backend.adminUpdateShopPrice(key,itemId,originalPrice,salePrice,saleEnabled)
    fun setDailyFreeItem(key:String,itemId:String,stock:Int,hours:Int)=backend.adminSetDailyFreeItem(key,itemId,stock,hours)
    fun removeDailyFreeItem(key:String,itemId:String)=backend.adminRemoveDailyFreeItem(key,itemId)
    fun adminDailyOffers(key:String)=backend.adminDailyShopOffers(key)
    fun dashboardStats():JSONObject=backend.dashboardStats()
    fun adminPlayers():JSONObject=backend.adminPlayers()
    fun adminLiveGames(key:String):JSONObject=backend.adminLiveGames(key)
    fun regeneratePlayerRecoveryCode(key:String,username:String):JSONObject=backend.adminRegenerateRecoveryCode(key,username)
    fun banPlayer(key:String,username:String,banned:Boolean,reason:String):JSONObject=backend.adminBanPlayer(key,username,banned,reason)
    fun deletePlayer(key:String,username:String):JSONObject=backend.adminDeletePlayer(key,username)
    fun warnPlayer(key:String,username:String,message:String):JSONObject=backend.adminWarnPlayer(key,username,message)
    fun reports(key:String):JSONObject=backend.adminReports(key)
    fun resolveReport(key:String,id:String,decision:String="reviewed"):JSONObject=backend.adminResolveReport(key,id,decision)
    fun resolveDrawingReport(key:String,id:String,action:String,coins:Int,banHours:Int):JSONObject=backend.adminResolveDrawingReport(key,id,action,coins,banHours)
    fun resolveNameFamilyReport(key:String,id:String,winner:String,reward:Int,counts:JSONObject=JSONObject()):JSONObject=backend.adminResolveNameFamilyReport(key,id,winner,reward,counts)
    fun resolveNameFamilyRoundReport(key:String,id:String,decisions:JSONObject):JSONObject=backend.adminResolveNameFamilyRoundReport(key,id,decisions)
    fun reviewNameFamilyAnswer(key:String,id:String,approve:Boolean,reason:String=""):JSONObject=backend.adminReviewNameFamilyAnswer(key,id,approve,reason)
    fun rejectNameFamilyRoundReport(key:String,id:String,reason:String):JSONObject=backend.adminRejectNameFamilyRoundReport(key,id,reason)
    fun nameFamilyAdminConfig(key:String):JSONObject=backend.nameFamilyAdminConfig(key)
    fun updateNameFamilyCategory(key:String,id:String,title:String,enabled:Boolean,builtInEnabled:Boolean?=null):JSONObject=backend.updateNameFamilyCategory(key,id,title,enabled,builtInEnabled)
    fun updateNameFamilyBuiltInWord(key:String,field:String,word:String,enabled:Boolean):JSONObject=backend.updateNameFamilyBuiltInWord(key,field,word,enabled)
    fun resetNameFamilyBuiltInWords(key:String,field:String):JSONObject=backend.resetNameFamilyBuiltInWords(key,field)
    fun removeNameFamilyCategory(key:String,id:String):JSONObject=backend.removeNameFamilyCategory(key,id)
    fun updateNameFamilyWord(key:String,field:String,word:String,remove:Boolean=false):JSONObject=backend.updateNameFamilyWord(key,field,word,remove)
    fun updateNameFamilyTurnSeconds(key:String,seconds:Int):JSONObject=backend.updateNameFamilyTurnSeconds(key,seconds)

    fun resetPurchases(key:String):JSONObject=backend.adminResetPurchases(key)
    fun resetWholeGame(key:String):JSONObject=backend.adminResetWholeGame(key)
    fun resetAllData(key:String,deleteAccounts:Boolean):JSONObject=backend.adminResetAllData(key,deleteAccounts)
    fun allClans():JSONObject=backend.allClans()
    fun gameConfig():JSONObject=backend.gameConfig()
    fun publicAnnouncements():JSONObject=backend.publicAnnouncements()
    fun updateAnnouncements(key:String,data:JSONObject):JSONObject=backend.adminUpdateAnnouncements(key,data)
    fun officialEndpoints():JSONObject=backend.officialEndpoints()
    fun addOfficialEndpoint(key:String,value:String):JSONObject=backend.adminAddOfficialEndpoint(key,value)
    fun removeOfficialEndpoint(key:String,value:String):JSONObject=backend.adminRemoveOfficialEndpoint(key,value)
    fun updateGameConfig(data:JSONObject):JSONObject=backend.updateGameConfig(data)
    fun creatureEventConfig():JSONObject=backend.creatureEventConfig()
    fun updateCreatureEvent(data:JSONObject):JSONObject=backend.updateCreatureEvent(data)
    fun resetCreatureEvent(key:String):JSONObject=backend.resetCreatureEvent(key)
    fun sendOfficialSupportMessage(key:String,recipient:String,message:String):JSONObject=backend.adminSendOfficialSupportMessage(key,recipient,message)
    fun supportInbox(key:String):JSONObject=backend.adminSupportInbox(key)
    private fun json(data:JSONObject,status:Response.IStatus=Response.Status.OK):Response=newFixedLengthResponse(status,"application/json; charset=utf-8",data.toString())
    private fun body(session:IHTTPSession):JSONObject { val files=HashMap<String,String>(); return try { session.parseBody(files); JSONObject(files["postData"]?: "{}") } catch(_:Exception){JSONObject()} }
    override fun serve(session:IHTTPSession):Response {
        if(session.method==Method.OPTIONS) return newFixedLengthResponse(Response.Status.OK,"text/plain","").apply {
            addHeader("Access-Control-Allow-Origin","*"); addHeader("Access-Control-Allow-Headers","Content-Type, X-PartyX-Admin, Authorization"); addHeader("Access-Control-Allow-Methods","GET, POST, OPTIONS")
        }
        val response=try {
            val b=if(session.method==Method.POST) body(session) else JSONObject()
            when(session.uri) {
                "/health" -> newFixedLengthResponse(Response.Status.OK,"text/plain; charset=utf-8","PARTY X game API online")
                "/api/config" -> json(backend.gameConfig())
                "/api/announcements" -> json(backend.publicAnnouncements())
                "/api/endpoints" -> json(backend.officialEndpoints())
                "/update/latest.json" -> { val f=File(updateDirectory,"latest.json"); if(!f.isFile) newFixedLengthResponse(Response.Status.NOT_FOUND,"application/json","{\"error\":\"no_release\"}") else newFixedLengthResponse(Response.Status.OK,"application/json; charset=utf-8",f.readText(Charsets.UTF_8)) }
                "/update/latest.apk" -> { val f=File(updateDirectory,"latest.apk"); if(!f.isFile) newFixedLengthResponse(Response.Status.NOT_FOUND,"text/plain","No APK published") else newFixedLengthResponse(Response.Status.OK,"application/vnd.android.package-archive",f.inputStream(),f.length()) }
                "/api/admin/key" -> if(session.remoteIpAddress!="127.0.0.1" && session.remoteIpAddress!="0:0:0:0:0:0:0:1") json(JSONObject().put("error","local_only"),Response.Status.FORBIDDEN) else json(JSONObject().put("adminKey",backend.adminKeyFile.readText().trim()))
                "/api/auth/register" -> { val r=backend.register(b.optString("displayName"),b.optString("username"),b.optString("password")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                "/api/auth/login" -> { val r=backend.login(b.optString("username"),b.optString("recoveryCode"),b.optString("password")); json(r,if(r.has("error")) Response.Status.UNAUTHORIZED else Response.Status.OK) }
                else -> {
                    val token=(session.headers["authorization"]?: "").removePrefix("Bearer ").trim()
                    val username=backend.usernameForToken(token)
                    if(username==null) json(JSONObject().put("error","unauthorized"),Response.Status.UNAUTHORIZED)
                    else if(backend.gameConfig().optBoolean("maintenanceMode",false) && session.uri !in setOf("/api/profile","/api/auth/logout","/api/config")) json(JSONObject().put("error","maintenance_mode"),Response.Status.SERVICE_UNAVAILABLE)
                    else when(session.uri) {
                        "/api/auth/password" -> { val r=backend.setPassword(token,b.optString("currentPassword"),b.optString("newPassword")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        // Account security: recovery code, two-factor and session management.
                        "/api/auth/security" -> json(backend.security(token))
                        "/api/auth/recovery/change" -> json(backend.changeRecoveryCode(token))
                        "/api/auth/sessions/revoke-all" -> json(backend.revokeAllSessions(token))
                        "/api/auth/two-factor" -> { val r=backend.setTwoFactor(token,b.optBoolean("enabled"),b.optString("password")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/auth/logout" -> json(backend.logout(token))
                        "/api/profile" -> json(backend.profile(username))
                        "/api/profile/update" -> { val r=backend.updateProfile(token,b.optString("displayName"),b.optString("username")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/users/search" -> { val r=backend.searchUser(b.optString("username")); json(r,if(r.has("error")) Response.Status.NOT_FOUND else Response.Status.OK) }
                        "/api/presence/heartbeat" -> json(backend.heartbeat(username))
                        "/api/leaderboard" -> json(backend.leaderboard())
                        "/api/admin/config" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.updateGameConfig(b))
                        "/api/admin/announcements" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.adminUpdateAnnouncements(session.headers["x-partyx-admin"]?: "",b))
                        "/api/admin/shop/price" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else { val r=backend.adminUpdateShopPrice(session.headers["x-partyx-admin"]?: "",b.optString("itemId"),b.optInt("originalPrice"),b.optInt("salePrice"),b.optBoolean("saleEnabled")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/admin/shop/daily" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else { val r=backend.adminSetDailyFreeItem(session.headers["x-partyx-admin"]?: "",b.optString("itemId"),b.optInt("stock"),b.optInt("durationHours",24)); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/admin/shop/daily/remove" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.adminRemoveDailyFreeItem(session.headers["x-partyx-admin"]?: "",b.optString("itemId")))
                        "/api/admin/shop/daily/list" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.adminDailyShopOffers(session.headers["x-partyx-admin"]?: ""))
                        "/api/admin/drawing-report/resolve" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else { val r=backend.adminResolveDrawingReport(session.headers["x-partyx-admin"]?: "",b.optString("id"),b.optString("action"),b.optInt("coins",0),b.optInt("banHours",24)); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/admin/name-family/round-report/reject" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else { val r=backend.adminRejectNameFamilyRoundReport(session.headers["x-partyx-admin"]?: "",b.optString("id"),b.optString("reason")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/admin/name-family/round-report/resolve" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else { val r=backend.adminResolveNameFamilyRoundReport(session.headers["x-partyx-admin"]?: "",b.optString("id"),b.optJSONObject("decisions")?:JSONObject()); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                         "/api/admin/name-family/answer-report/review" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else { val r=backend.adminReviewNameFamilyAnswer(session.headers["x-partyx-admin"]?: "",b.optString("id"),b.optBoolean("approve"),b.optString("reason")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/admin/name-family" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.nameFamilyAdminConfig(session.headers["x-partyx-admin"]?: ""))
                        "/api/admin/name-family/category" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.updateNameFamilyCategory(session.headers["x-partyx-admin"]?: "",b.optString("id"),b.optString("title"),b.optBoolean("enabled"),if(b.has("builtInEnabled")) b.optBoolean("builtInEnabled") else null))
                        "/api/admin/name-family/category/remove" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.removeNameFamilyCategory(session.headers["x-partyx-admin"]?: "",b.optString("id")))
                        "/api/admin/name-family/word" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.updateNameFamilyWord(session.headers["x-partyx-admin"]?: "",b.optString("field"),b.optString("word"),b.optBoolean("remove")))
                        "/api/admin/name-family/turn-time" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.updateNameFamilyTurnSeconds(session.headers["x-partyx-admin"]?: "",b.optInt("seconds",35)))

                        "/api/events/status" -> json(backend.creatureEventStatus(username))
                        "/api/events/upgrade" -> { val r=backend.upgradeCreature(username,b.optString("unit")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/admin/events/config" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.updateCreatureEvent(b))
                        "/api/admin/events/reset" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.resetCreatureEvent(session.headers["x-partyx-admin"]?: ""))
                        "/api/admin/dashboard" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.dashboardStats())
                        "/api/admin/live-games" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.adminLiveGames(session.headers["x-partyx-admin"]?: ""))
                        "/api/admin/clans" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.allClans())
                        "/api/shop" -> json(backend.shop())
                        "/api/shop/daily" -> json(backend.dailyShopOffers(username))
                        "/api/shop/daily/claim" -> { val r=backend.claimDailyFreeItem(username,b.optString("itemId")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/chests" -> json(backend.chestStatus(username))
                        "/api/chests/claim" -> { val r=backend.claimChest(username,b.optString("chestId")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/chests/buy" -> { val r=backend.buyChest(username,b.optString("chestId")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/missions" -> json(backend.missionStatus(username))
                        "/api/battlepass" -> json(backend.battlePassStatus(username))
                        "/api/battlepass/claim" -> { val r=backend.claimBattlePassReward(username,b.optInt("tier")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/missions/claim" -> { val r=backend.claimMissionReward(username,b.optString("missionId")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/shop/buy" -> { val r=backend.purchaseShopItem(username,b.optString("itemId")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/economy/exchange" -> { val r=backend.exchangeGems(username,b.optInt("gems")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/profile/equip" -> { val r=backend.equipShopItem(username,b.optString("itemId")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/profile/frame/reset" -> { val r=backend.resetProfileFrame(username); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/clans/create" -> { val r=backend.createClan(b.optString("name"),username); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/clans/list" -> json(backend.listClans(username))
                        "/api/clans/join" -> { val r=backend.joinClan(b.optString("code"),username); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/clans/messages" -> {
                            val id=b.optString("clanId")
                            val r=if(session.method==Method.POST && b.has("text")) backend.sendClanMessage(id,username,b.optString("text")) else backend.clanMessages(id,username)
                            json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK)
                        }
                        "/api/groups/create" -> { val r=backend.createGroup(username,b.optString("name"),b.optBoolean("public",true)); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/groups/list" -> json(backend.listGroups(username))
                        "/api/groups/info" -> { val r=backend.groupInfo(b.optString("code")); json(r,if(r.has("error")) Response.Status.NOT_FOUND else Response.Status.OK) }
                        "/api/groups/join" -> { val r=backend.joinGroup(b.optString("code"),username); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/groups/requests" -> { val r=backend.groupRequests(b.optString("code"),username); json(r,if(r.has("error")) Response.Status.FORBIDDEN else Response.Status.OK) }
                        "/api/groups/request/decide" -> { val r=backend.decideGroupRequest(b.optString("code"),username,b.optString("username"),b.optBoolean("accept")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/groups/messages" -> { val code=b.optString("code"); val r=if(b.has("text")) backend.sendGroupMessage(code,username,b.optString("text")) else backend.groupMessages(code,username); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/chat/threads" -> json(backend.directThreads(username))
                        "/api/chat/messages" -> {
                            val other=b.optString("username")
                            val r=if(b.has("text")) backend.sendDirectMessage(username,other,b.optString("text")) else backend.directMessages(username,other)
                            json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK)
                        }
                        "/api/rooms/create" -> json(backend.createRoom(username,b.optString("game","مافیا")))
                        "/api/matchmaking/join" -> json(backend.joinPublicQueue(username,b.optString("game","مافیا"),b.optInt("requiredPlayers",2),b.optInt("maxPlayers",b.optInt("requiredPlayers",2)),b.optInt("countdownSeconds",2)))
                        "/api/game/debug-report" -> { val r=backend.submitGameDebugReport(username,b); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/game/state" -> { val r=backend.gameState(b.optString("matchId"),username); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/game/chat" -> { val r=backend.gameChat(b.optString("matchId"),username,if(b.has("text")) b.optString("text") else null); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/game/action" -> { val r=backend.gameAction(b.optString("matchId"),username,b.optJSONObject("action") ?: JSONObject()); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/game/finish" -> { val r=backend.finishGame(b.optString("matchId"),username); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/rooms/public/join" -> json(backend.joinPublicQueue(username,b.optString("game","مافیا"),b.optInt("requiredPlayers",2),b.optInt("maxPlayers",b.optInt("requiredPlayers",2)),b.optInt("countdownSeconds",2)))
                        "/api/rooms/join" -> { val r=backend.joinRoom(b.optString("code"),username); json(r,if(r.has("error")) Response.Status.NOT_FOUND else Response.Status.OK) }
                        "/api/rooms/info" -> { val r=backend.roomInfo(b.optString("code")); json(r,if(r.has("error")) Response.Status.NOT_FOUND else Response.Status.OK) }
                        "/api/rooms/start" -> { val r=backend.startRoom(b.optString("code"),username); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/rooms/ready" -> { val r=backend.setRoomReady(b.optString("code"),username,b.optBoolean("ready")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/rooms/leave" -> json(backend.leaveRoom(b.optString("code"),username))
                        "/api/match/result" -> json(backend.matchResult(username,b.optBoolean("won"),b.optBoolean("privateMatch")))
                        "/api/redeem" -> { val r=backend.redeem(username,b.optString("code")); json(r,if(r.has("error")) Response.Status.BAD_REQUEST else Response.Status.OK) }
                        "/api/admin/reward/create" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else { val r=backend.createReward(b.optInt("coins",100),b.optString("code")); json(r,if(r.has("error")) Response.Status.CONFLICT else Response.Status.OK) }
                        "/api/admin/leaderboard/reset" -> if(!backend.isAdmin(session.headers["x-partyx-admin"]?: "")) json(JSONObject().put("error","unauthorized"),Response.Status.FORBIDDEN) else json(backend.resetLeaderboard())
                        "/api/admin/key" -> if(session.remoteIpAddress!="127.0.0.1" && session.remoteIpAddress!="0:0:0:0:0:0:0:1") json(JSONObject().put("error","local_only"),Response.Status.FORBIDDEN) else json(JSONObject().put("adminKey",backend.adminKeyFile.readText().trim()))
                        "/update/latest.json" -> { val f=File(updateDirectory,"latest.json"); if(!f.isFile) newFixedLengthResponse(Response.Status.NOT_FOUND,"application/json","{\"error\":\"no_release\"}") else newFixedLengthResponse(Response.Status.OK,"application/json; charset=utf-8",f.readText(Charsets.UTF_8)) }
                        "/update/latest.apk" -> { val f=File(updateDirectory,"latest.apk"); if(!f.isFile) newFixedLengthResponse(Response.Status.NOT_FOUND,"text/plain","No APK published") else newFixedLengthResponse(Response.Status.OK,"application/vnd.android.package-archive",f.inputStream(),f.length()) }
                        else -> newFixedLengthResponse(Response.Status.NOT_FOUND,"text/plain","Not found")
                    }
                }
            }
        } catch(e:Exception) { json(JSONObject().put("error","server_error").put("message",e.message?:"unknown"),Response.Status.INTERNAL_ERROR) }
        response.addHeader("Access-Control-Allow-Origin","*"); response.addHeader("Cache-Control","no-store"); return response
    }
}