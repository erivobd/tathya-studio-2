package com.erivobd.tathyastudio

import android.content.Context
import android.net.Uri
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class GitHubStudioClient(private val context:Context) {
    companion object {
        const val OWNER="erivobd"
        const val REPO="tathya-studio-2"
        const val API="https://api.github.com"
        const val CHUNK_BYTES=20L*1024L*1024L
    }
    private val prefs=EncryptedSharedPreferences.create(context,"tathya_secure_settings",MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)

    fun accessToken():String?=prefs.getString("pat_access_token",null)

    fun installBundledTokenIfAvailable(): Boolean {
        if (!accessToken().isNullOrBlank()) return true
        val encrypted = BuildConfig.STUDIO_TOKEN_CIPHER
        val nonceText = BuildConfig.STUDIO_TOKEN_NONCE
        if (encrypted.isBlank() || nonceText.isBlank()) return false
        return try {
            val key = MessageDigest.getInstance("SHA-256")
                .digest("com.erivobd.tathyastudio|studio-token-v1".toByteArray(Charsets.UTF_8))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, Base64.getDecoder().decode(nonceText)))
            val token = String(cipher.doFinal(Base64.getDecoder().decode(encrypted)), Charsets.UTF_8).trim()
            require(token.startsWith("github_pat_") || token.startsWith("ghp_")) { "বিল্ডে দেওয়া GitHub Token সঠিক নয়।" }
            prefs.edit().putString("pat_access_token", token).apply()
            true
        } catch (_: Exception) { false }
    }
    fun saveAccessToken(token:String) { prefs.edit().putString("pat_access_token",token.trim()).remove("access_token").remove("access_expires_at").remove("refresh_token").remove("refresh_token_expires_at").apply() }
    fun clearToken(){prefs.edit().remove("pat_access_token").remove("access_token").remove("access_expires_at").remove("refresh_token").remove("refresh_token_expires_at").apply()}
    suspend fun getAuthorizedToken():String=withContext(Dispatchers.IO) { accessToken() ?: error("Settings থেকে GitHub Access Token যোগ করো") }

    suspend fun validateAndSaveToken(token:String)=withContext(Dispatchers.IO) {
        val clean=token.trim()
        require(clean.startsWith("github_pat_") || clean.startsWith("ghp_")) { "GitHub PAT সঠিক ফরম্যাটে নেই। Fine-grained বা classic PAT দাও।" }
        val (code,body)=request("$API/repos/$OWNER/$REPO","GET",clean)
        if(code !in 200..299) error("Token যাচাই হয়নি (HTTP $code)। Token-এর Repository access ও permissions পরীক্ষা করো।")
        val repo=JSONObject(body)
        if(repo.optString("full_name").lowercase()!="$OWNER/$REPO") error("Token সঠিক রিপোজিটরিতে অ্যাক্সেস পাচ্ছে না।")
        saveAccessToken(clean)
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

    suspend fun createRenderJob(chunks:List<ZipChunker.Chunk>,speed:TransferSpeed,onChunk:(Int,Int)->Unit):String=withContext(Dispatchers.IO){
        val token=accessToken()?:error("Settings থেকে GitHub Access Token যোগ করো")
        val id=UUID.randomUUID().toString()
        val tag="src-$id"
        val create=JSONObject().put("tag_name",tag).put("name","Tathya Studio Source $id")
            .put("body",JSONObject().put("progress",JSONObject().put("percent",2).put("stage","আপলোড সম্পন্ন").put("detail","রেন্ডার কিউতে পাঠানো হচ্ছে").put("status","queued")).toString())
            .put("draft",false).put("prerelease",true)
        val (rc,rb)=request("$API/repos/$OWNER/$REPO/releases","POST",token,create.toString())
        if(rc !in 200..299)error("GitHub Release তৈরি হয়নি: HTTP $rc $rb")
        val release=JSONObject(rb);val uploadUrl=release.getString("upload_url").substringBefore("{")
        val completed = java.util.concurrent.atomic.AtomicInteger(0)
        coroutineScope {
            chunks.mapIndexed { index, chunk ->
                async(Dispatchers.IO) {
                    val task = suspend {
                        val assetName = "chunk-%04d.bin".format(index)
                        val url = uploadUrl + "?name=" + Uri.encode(assetName)
                        val (uc, ub) = uploadFile(url, token, chunk.file, speed.bufferBytes)
                        if (uc !in 200..299) error("Chunk ${index+1} আপলোড হয়নি: HTTP $uc $ub")
                        onChunk(completed.incrementAndGet(), chunks.size)
                    }
                    task()
                }.also { if (speed == TransferSpeed.LOW) it.await() }
            }.awaitAll()
        }
        val dispatch=JSONObject().put("ref","main").put("inputs",JSONObject().put("render_id",id).put("source_tag",tag).put("composition_id","Main").put("crf","20"))
        val (dc,db)=request("$API/repos/$OWNER/$REPO/actions/workflows/render.yml/dispatches","POST",token,dispatch.toString())
        if(dc !in 200..299)error("GitHub Actions চালু হয়নি: HTTP $dc $db")
        id
    }
    private fun uploadFile(url:String,token:String,file:File,bufferBytes:Int):Pair<Int,String>{
        val c=(URL(url).openConnection() as HttpURLConnection)
        try{
            c.requestMethod="POST";c.doOutput=true;c.connectTimeout=30000;c.readTimeout=180000
            c.setRequestProperty("Authorization","Bearer $token");c.setRequestProperty("Accept","application/vnd.github+json")
            c.setRequestProperty("Content-Type","application/octet-stream");c.setFixedLengthStreamingMode(file.length())
            file.inputStream().use{input->c.outputStream.use{out->input.copyTo(out,bufferBytes)}}
            val code=c.responseCode;val s=if(code in 200..299)c.inputStream else c.errorStream
            return code to (s?.bufferedReader()?.use{it.readText()}.orEmpty())
        }finally{c.disconnect()}
    }
    suspend fun jobStatus(id:String):JSONObject=withContext(Dispatchers.IO){
        val token=accessToken()?:error("GitHub Token নেই")
        val (code,body)=request("$API/repos/$OWNER/$REPO/releases/tags/src-$id","GET",token)
        if(code !in 200..299)error("Render status পাওয়া যায়নি: HTTP $code")
        val release=JSONObject(body);val notes=runCatching{JSONObject(release.optString("body","{}"))}.getOrDefault(JSONObject())
        notes.optJSONObject("progress")?:JSONObject().put("status","queued").put("percent",0).put("stage","কিউতে আছে").put("detail","")
    }
    suspend fun downloadRenderedVideo(id:String,destination:File,speed:TransferSpeed)=withContext(Dispatchers.IO){
        val token=accessToken()?:error("GitHub Token নেই")
        val (code,body)=request("$API/repos/$OWNER/$REPO/releases/tags/render-$id","GET",token)
        if(code !in 200..299)error("MP4 Release পাওয়া যায়নি: HTTP $code")
        val assets=JSONObject(body).getJSONArray("assets")
        val asset=(0 until assets.length()).map{assets.getJSONObject(it)}.firstOrNull{it.optString("name").endsWith(".mp4")}?:error("MP4 পাওয়া যায়নি")
        val conn=(URL(asset.getString("url")).openConnection() as HttpURLConnection)
        try{
            conn.setRequestProperty("Authorization","Bearer $token");conn.setRequestProperty("Accept","application/octet-stream")
            conn.setRequestProperty("X-GitHub-Api-Version","2022-11-28")
            if(conn.responseCode !in 200..299)error("MP4 ডাউনলোড ব্যর্থ: HTTP ${conn.responseCode}")
            conn.inputStream.use{input->destination.outputStream().buffered().use{output->input.copyTo(output,speed.bufferBytes)}}
        }finally{conn.disconnect()}
    }
}
