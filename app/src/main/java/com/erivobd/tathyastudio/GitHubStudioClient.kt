package com.erivobd.tathyastudio

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.net.URLEncoder

data class GitHubDeviceCode(val deviceCode:String,val userCode:String,val verificationUri:String,val intervalSeconds:Int,val expiresIn:Int)

class GitHubStudioClient(private val context:Context) {
    companion object {
        const val OWNER="erivobd"
        const val REPO="tathya-studio-2"
        const val CLIENT_ID="Iv23libTM2YGHQbZSFMo"
        const val API="https://api.github.com"
        const val CHUNK_BYTES=20L*1024L*1024L
    }
    private val prefs=EncryptedSharedPreferences.create(context,"tathya_secure_settings",MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    fun accessToken():String?=prefs.getString("access_token",null)
    private fun saveToken(token:String,expiresIn:Int,refreshToken:String?,refreshExpiresIn:Int?) {
        prefs.edit().putString("access_token",token)
            .putLong("access_expires_at",System.currentTimeMillis()+expiresIn*1000L)
            .apply {
                if(!refreshToken.isNullOrBlank()) putString("refresh_token",refreshToken)
                if(refreshExpiresIn!=null) putLong("refresh_expires_at",System.currentTimeMillis()+refreshExpiresIn*1000L)
            }.apply()
    }
    fun clearToken(){prefs.edit().remove("access_token").remove("access_expires_at").remove("refresh_token").remove("refresh_expires_at").apply()}
    suspend fun getAuthorizedToken():String=authorizedToken()
    private suspend fun authorizedToken():String=withContext(Dispatchers.IO) {
        val current=accessToken()?:error("আগে GitHub Connect করো")
        val expires=prefs.getLong("access_expires_at",Long.MAX_VALUE)
        if(expires>System.currentTimeMillis()+60_000L) return@withContext current
        val refresh=prefs.getString("refresh_token",null)?:error("GitHub session-এর মেয়াদ শেষ। আবার Connect করো।")
        val payload=form("client_id" to CLIENT_ID,"grant_type" to "refresh_token","refresh_token" to refresh)
        val (code,text)=request("https://github.com/login/oauth/access_token","POST",null,payload,"application/x-www-form-urlencoded","application/json")
        val j=JSONObject(text);val next=j.optString("access_token")
        if(code !in 200..299 || next.isBlank()) error("GitHub session refresh ব্যর্থ। আবার Connect করো।")
        saveToken(next,j.optInt("expires_in",28800),j.optString("refresh_token",refresh),j.optInt("refresh_token_expires_in",0).takeIf{it>0})
        next
    }

    private fun form(vararg fields:Pair<String,String>):String = fields.joinToString("&") { (key,value) ->
        URLEncoder.encode(key,"UTF-8")+"="+URLEncoder.encode(value,"UTF-8")
    }
    private fun request(url:String,method:String="GET",token:String?=accessToken(),body:String?=null,contentType:String="application/json",accept:String="application/vnd.github+json"):Pair<Int,String>{
        val c=(URL(url).openConnection() as HttpURLConnection)
        try {
            c.requestMethod=method;c.connectTimeout=30000;c.readTimeout=180000
            c.setRequestProperty("Accept",accept);c.setRequestProperty("X-GitHub-Api-Version","2022-11-28")
            c.setRequestProperty("User-Agent","Tathya-Studio-Android")
            if(token!=null)c.setRequestProperty("Authorization","Bearer $token")
            if(body!=null){c.doOutput=true;c.setRequestProperty("Content-Type",contentType);c.outputStream.use{it.write(body.toByteArray(Charsets.UTF_8))}}
            val code=c.responseCode
            val stream=if(code in 200..299)c.inputStream else c.errorStream
            return code to (stream?.bufferedReader()?.use{it.readText()}.orEmpty())
        } finally { c.disconnect() }
    }
    suspend fun beginDeviceFlow():GitHubDeviceCode=withContext(Dispatchers.IO){
        val (code,text)=request("https://github.com/login/device/code","POST",null,
            form("client_id" to CLIENT_ID,"scope" to "offline_access"),"application/x-www-form-urlencoded","application/json")
        if(code !in 200..299)error("GitHub Device Flow শুরু হয়নি (HTTP $code)")
        val j=JSONObject(text)
        GitHubDeviceCode(j.getString("device_code"),j.getString("user_code"),j.getString("verification_uri"),j.optInt("interval",5),j.optInt("expires_in",900))
    }
    suspend fun pollDeviceToken(device:GitHubDeviceCode,onWaiting:()->Unit):String=withContext(Dispatchers.IO){
        val end=System.currentTimeMillis()+device.expiresIn*1000L
        var interval=device.intervalSeconds.coerceAtLeast(5)
        while(System.currentTimeMillis()<end){
            delay(interval*1000L)
            val payload=form("client_id" to CLIENT_ID,"device_code" to device.deviceCode,"repository_id" to "1480468612",
                "grant_type" to "urn:ietf:params:oauth:grant-type:device_code")
            val (code,text)=request("https://github.com/login/oauth/access_token","POST",null,payload,"application/x-www-form-urlencoded","application/json")
            val j=JSONObject(text)
            val token=j.optString("access_token")
            if(token.isNotBlank()){
                saveToken(token,j.optInt("expires_in",28800),j.optString("refresh_token",null),j.optInt("refresh_token_expires_in",0).takeIf{it>0})
                return@withContext token
            }
            when(j.optString("error")){
                "authorization_pending"->onWaiting()
                "slow_down"->{interval+=5;onWaiting()}
                "expired_token"->error("Device code-এর মেয়াদ শেষ। আবার Connect চাপো।")
                "access_denied"->error("GitHub অনুমতি বাতিল করেছে।")
                else->error(j.optString("error_description",j.optString("error","GitHub login failed")))
            }
        }
        error("সময় শেষ হয়েছে। আবার GitHub Connect চাপো।")
    }
    suspend fun createRenderJob(chunks:List<ZipChunker.Chunk>,onChunk:(Int,Int)->Unit):String=withContext(Dispatchers.IO){
        val token=authorizedToken()
        val id=UUID.randomUUID().toString()
        val tag="src-$id"
        val create=JSONObject().put("tag_name",tag).put("name","Tathya Studio Source $id")
            .put("body",JSONObject().put("progress",JSONObject().put("percent",2).put("stage","আপলোড সম্পন্ন").put("detail","রেন্ডার কিউতে পাঠানো হচ্ছে").put("status","queued")).toString())
            .put("draft",false).put("prerelease",true)
        val (rc,rb)=request("$API/repos/$OWNER/$REPO/releases","POST",token,create.toString())
        if(rc !in 200..299)error("GitHub release তৈরি হয়নি: HTTP $rc $rb")
        val release=JSONObject(rb);val uploadUrl=release.getString("upload_url").substringBefore("{")
        chunks.forEachIndexed{index,chunk->
            val assetName="chunk-%04d.bin".format(index)
            val url=uploadUrl+"?name="+Uri.encode(assetName)
            val (uc,ub)=uploadFile(url,token,chunk.file)
            if(uc !in 200..299)error("Chunk ${index+1} আপলোড হয়নি: HTTP $uc $ub")
            onChunk(index+1,chunks.size)
        }
        val dispatch=JSONObject().put("ref","main").put("inputs",JSONObject().put("render_id",id).put("source_tag",tag).put("composition_id","Main").put("crf","20"))
        val (dc,db)=request("$API/repos/$OWNER/$REPO/actions/workflows/render.yml/dispatches","POST",token,dispatch.toString())
        if(dc !in 200..299)error("GitHub Actions চালু হয়নি: HTTP $dc $db")
        id
    }
    private fun uploadFile(url:String,token:String,file:File):Pair<Int,String>{
        val c=(URL(url).openConnection() as HttpURLConnection)
        try{
            c.requestMethod="POST";c.doOutput=true;c.connectTimeout=30000;c.readTimeout=180000
            c.setRequestProperty("Authorization","Bearer $token");c.setRequestProperty("Accept","application/vnd.github+json")
            c.setRequestProperty("Content-Type","application/octet-stream");c.setFixedLengthStreamingMode(file.length())
            file.inputStream().use{input->c.outputStream.use{out->input.copyTo(out,256*1024)}}
            val code=c.responseCode;val s=if(code in 200..299)c.inputStream else c.errorStream
            return code to (s?.bufferedReader()?.use{it.readText()}.orEmpty())
        }finally{c.disconnect()}
    }
    suspend fun jobStatus(id:String):JSONObject=withContext(Dispatchers.IO){
        val token=authorizedToken()
        val (code,body)=request("$API/repos/$OWNER/$REPO/releases/tags/src-$id","GET",token)
        if(code !in 200..299)error("Render status পাওয়া যায়নি: HTTP $code")
        val release=JSONObject(body);val notes=runCatching{JSONObject(release.optString("body","{}"))}.getOrDefault(JSONObject())
        notes.optJSONObject("progress")?:JSONObject().put("status","queued").put("percent",0).put("stage","কিউতে আছে").put("detail","")
    }
    suspend fun downloadRenderedVideo(id:String,destination:File)=withContext(Dispatchers.IO){
        val token=accessToken()?:error("GitHub login নেই")
        val (code,body)=request("$API/repos/$OWNER/$REPO/releases/tags/render-$id","GET",token)
        if(code !in 200..299)error("MP4 Release পাওয়া যায়নি: HTTP $code")
        val assets=JSONObject(body).getJSONArray("assets")
        val asset=(0 until assets.length()).map{assets.getJSONObject(it)}.firstOrNull{it.optString("name").endsWith(".mp4")}?:error("MP4 পাওয়া যায়নি")
        val conn=(URL(asset.getString("url")).openConnection() as HttpURLConnection)
        try{
            conn.setRequestProperty("Authorization","Bearer $token");conn.setRequestProperty("Accept","application/octet-stream")
            conn.setRequestProperty("X-GitHub-Api-Version","2022-11-28")
            if(conn.responseCode !in 200..299)error("MP4 ডাউনলোড ব্যর্থ: HTTP ${conn.responseCode}")
            conn.inputStream.use{input->destination.outputStream().buffered().use{output->input.copyTo(output,256*1024)}}
        }finally{conn.disconnect()}
    }
}
