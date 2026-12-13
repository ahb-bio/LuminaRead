package br.com.luminaread.data

import android.content.Context
import android.net.Uri
import br.com.luminaread.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.json.JSONObject

internal data class CloudConfig(val project:String,val appId:String,val apiKey:String,val web:String) {
    fun start(context:Context) {
        val options=FirebaseOptions.Builder().setApplicationId(appId)
            .setProjectId(project).setApiKey(apiKey).build()
        FirebaseApp.initializeApp(context.applicationContext,options)
    }
    companion object {
        fun parse(json:String):CloudConfig {
            val root=JSONObject(json)
            val project=root.getJSONObject("project_info").getString("project_id")
            val clients=root.getJSONArray("client")
            val client=(0 until clients.length()).map { clients.getJSONObject(it) }.firstOrNull {
                it.getJSONObject("client_info").optJSONObject("android_client_info")
                    ?.optString("package_name")==BuildConfig.APPLICATION_ID
            } ?: error("Pacote diferente de br.com.luminaread.")
            val appId=client.getJSONObject("client_info").getString("mobilesdk_app_id")
            val key=client.getJSONArray("api_key").getJSONObject(0).getString("current_key")
            val oauth=client.optJSONArray("oauth_client")
            val web=(0 until (oauth?.length() ?: 0)).map { oauth!!.getJSONObject(it) }
                .firstOrNull { it.optInt("client_type")==3 }?.getString("client_id")
                ?: error("Ative o login Google no Firebase e baixe a configuração atualizada.")
            require(project.isNotBlank() && appId.contains(":android:") && key.isNotBlank()
                && web.endsWith(".apps.googleusercontent.com"))
            return CloudConfig(project,appId,key,web)
        }
    }
}

internal fun readConfig(context:Context,uri:Uri):CloudConfig {
    val bytes=ByteArray(262145)
    val count=requireNotNull(context.contentResolver.openInputStream(uri)).use { stream ->
        var n=0
        while(n<bytes.size) {
            val read=stream.read(bytes,n,bytes.size-n)
            if(read<=0) break
            n+=read
        }
        n
    }
    require(count<bytes.size)
    return CloudConfig.parse(String(bytes,0,count,Charsets.UTF_8))
}

internal fun activate(context:Context,c:CloudConfig) {
    check(FirebaseApp.getApps(context).isEmpty())
    c.start(context)
    context.getSharedPreferences("cloud",0).edit().putString("project",c.project)
        .putString("appId",c.appId).putString("apiKey",c.apiKey).putString("web",c.web).apply()
}

internal fun restoreCloud(context:Context) {
    if(FirebaseApp.getApps(context).isNotEmpty()) return
    val prefs=context.getSharedPreferences("cloud",0)
    val project=prefs.getString("project",null) ?: return
    CloudConfig(project,prefs.getString("appId",null) ?: return,
        prefs.getString("apiKey",null) ?: return,prefs.getString("web",null) ?: return).start(context)
}
