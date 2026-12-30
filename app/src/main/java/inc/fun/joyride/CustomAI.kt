package inc.`fun`.joyride

import android.content.Context
import android.security.keystore.*
import android.util.Base64
import java.net.URI
import java.security.KeyStore
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection
import org.json.*

enum class AiMode(val label:String,val base:String="",val model:String=""){
    CHAT("ChatGPT"),
    GLM("智谱 AutoGLM","https://open.bigmodel.cn/api/paas/v4","autoglm-phone"),
    QWEN("通义千问","https://dashscope.aliyuncs.com/compatible-mode/v1","qwen3-vl-plus")
}

fun endpoint(raw:String):String {
    val url=raw.trim().trimEnd('/')
    val uri=URI(url)
    require(uri.scheme=="https" && !uri.host.isNullOrBlank() && uri.rawUserInfo==null &&
        uri.rawQuery==null && uri.rawFragment==null && (uri.port==-1 || uri.port in 1..65535))
    return if(url.endsWith("/chat/completions")) url else "$url/chat/completions"
}

class Profile(val mode:AiMode,val address:String,val model:String,val secret:String){
    val url=endpoint(address)
    init {
        require(mode!=AiMode.CHAT && model.isNotBlank() && model.length<=200 && model.none{it.isWhitespace()})
        require(secret.isNotEmpty() && secret.all{it.code in 33..126})
    }
    fun body(task:String,jpeg:String):JSONObject {
        val hint=if(mode==AiMode.GLM) "请给出下一步操作。" else
            """请用中文说明下一步。若需点击，仅输出 do(action="Tap", element=[x,y])，坐标按全屏宽高分别归一化为 0 到 1000。"""
        val content=JSONArray().put(JSONObject().put("type","image_url").put("image_url",
            JSONObject().put("url","data:image/jpeg;base64,$jpeg")))
            .put(JSONObject().put("type","text").put("text","$task\n$hint"))
        return JSONObject().put("model",model).put("stream",false).put("max_tokens",1024)
            .put("messages",JSONArray().put(JSONObject().put("role","user").put("content",content)))
    }
    fun ask(task:String,jpeg:String):String {
        val conn=URI(url).toURL().openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects=false
            conn.connectTimeout=12000
            conn.readTimeout=35000
            conn.useCaches=false
            conn.requestMethod="POST"
            conn.doOutput=true
            conn.setRequestProperty("Authorization","Bearer $secret")
            conn.setRequestProperty("Content-Type","application/json")
            val bytes=body(task,jpeg).toString().toByteArray()
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use{it.write(bytes)}
            if(conn.responseCode !in 200..299) throw ApiFailure(conn.responseCode)
            val raw=conn.inputStream.bufferedReader().use{reader->
                val chars=CharArray(262144)
                var n=0
                while(n<chars.size){
                    val count=reader.read(chars,n,chars.size-n)
                    if(count<0)break
                    n+=count
                }
                require(n<chars.size)
                String(chars,0,n)
            }
            return answer(raw).replace(secret,"•••")
        } finally {conn.disconnect()}
    }
}
class ApiFailure(val status:Int):Exception()
fun answer(raw:String):String {
    val choice=JSONObject(raw).getJSONArray("choices").getJSONObject(0)
    require(choice.optString("finish_reason") in listOf("","stop"))
    val content=choice.getJSONObject("message").get("content") as String
    return content.substringAfterLast("</think>").substringAfterLast("<answer>")
        .substringBefore("</answer>").trim().also{require(it.isNotBlank())}
}

fun suggestedTap(s:String):Pair<Int,Int>? {
    val m=Regex("""do\(action="Tap",\s*element=\[(\d{1,3}),\s*(\d{1,3})\]\)""").matchEntire(s)?:return null
    return m.groupValues[1].toInt() to m.groupValues[2].toInt()
}

class AiPrefs(context:Context){
    private val prefs=context.getSharedPreferences("ai_modes",Context.MODE_PRIVATE)
    val mode get()=AiMode.entries.firstOrNull{it.name==prefs.getString("mode",null)}?:AiMode.CHAT
    fun chat(){prefs.edit().putString("mode",AiMode.CHAT.name).apply()}
    private fun key(mode:AiMode):SecretKey {
        val alias="penny.ai."+mode.name
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        return ks.getKey(alias,null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
            generateKey()
        }
    }
    fun save(p:Profile){
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key(p.mode))
        require(cipher.iv.size==12)
        val bytes=JSONArray().put(p.address).put(p.model).put(p.secret).toString().toByteArray()
        prefs.edit().putString(p.mode.name,Base64.encodeToString(cipher.iv+cipher.doFinal(bytes),Base64.NO_WRAP))
            .putString("mode",p.mode.name).apply()
    }
    fun read(m:AiMode):Profile?=runCatching {
        val bytes=Base64.decode(prefs.getString(m.name,null)?:return null,Base64.NO_WRAP)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(m),GCMParameterSpec(128,bytes,0,12))
        val a=JSONArray(String(cipher.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8))
        Profile(m,a.getString(0),a.getString(1),a.getString(2))
    }.getOrNull()
    fun clear(m:AiMode){
        if(mode==m)chat()
        prefs.edit().remove(m.name).apply()
        KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("penny.ai."+m.name)}
    }
}
