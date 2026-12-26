package com.batteryscout.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection

internal class AnalysisFailure(message: String) : Exception(message)

internal class DeepSeek(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "analysis-key"))
    private val alias = "BatteryScout.DeepSeek"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
        }.generateKey()
    }

    fun configured() = file.baseFile.exists()
    fun clear() = file.delete()

    suspend fun save(value: String) = withContext(Dispatchers.IO) {
        require(value.isNotBlank() && value.all { it.code in 33..126 })
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.iv + cipher.doFinal(value.toByteArray())
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    suspend fun explain(summary: String): String = withContext(Dispatchers.IO) {
        val encrypted = file.readFully()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128,encrypted,0,12))
        val token = String(cipher.doFinal(encrypted,12,encrypted.size-12))
        val messages = JSONArray()
            .put(JSONObject().put("role","system").put("content",
                "用中文 Markdown 解释电池摘要，使用二级标题、简短列表和粗体重点。给一句话结论、最多三条有时间和数据依据的发现、一到三条建议、数据局限。部分覆盖不外推，不推测应用、故障、寿命或因果，样本不足不判断衰减。"))
            .put(JSONObject().put("role","user").put("content",summary))
        val payload = JSONObject().put("model","deepseek-v4-flash").put("messages",messages)
            .put("thinking",JSONObject().put("type","disabled")).put("max_tokens",1200)
        val connection = URL("https://api.deepseek.com/chat/completions").openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15000
            connection.readTimeout = 60000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type","application/json")
            connection.setRequestProperty("Authorization","Bearer $token")
            connection.outputStream.use { it.write(payload.toString().toByteArray()) }
            when (connection.responseCode) {
                200 -> JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    .getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
                401,403 -> throw AnalysisFailure("密钥无效或无权限，请重新设置。")
                402 -> throw AnalysisFailure("DeepSeek 余额不足。")
                429 -> throw AnalysisFailure("请求过于频繁，请稍后重试。")
                else -> throw AnalysisFailure("服务暂不可用，请稍后重试。")
            }
        } finally { connection.disconnect() }
    }
}
