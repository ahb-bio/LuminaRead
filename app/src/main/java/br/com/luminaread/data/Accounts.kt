package br.com.luminaread.data

import android.app.Activity
import android.content.Context
import androidx.credentials.*
import com.google.android.libraries.identity.googleid.*
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.*
import com.google.firebase.firestore.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

class Accounts(private val context:Context,private val dao:Library) {
    private val manager by lazy { CredentialManager.create(context) }
    val enabled get()=FirebaseApp.getApps(context).isNotEmpty()
    private val auth get()=FirebaseAuth.getInstance()
    val uid get()=if(enabled) auth.currentUser?.uid ?: "guest" else "guest"
    private val lock=Mutex()
    val profile get()=if(enabled) auth.currentUser else null
    fun observe()=dao.watch(uid)
    suspend fun logout() {
        if(enabled) auth.signOut()
        manager.clearCredentialState(ClearCredentialStateRequest())
    }
    suspend fun login(activity:Activity) {
        check(enabled)
        val id=context.resources.getIdentifier("default_web_client_id","string",context.packageName)
        val web=if(id!=0) context.getString(id) else context.getSharedPreferences("cloud",0).getString("web",null)
        check(!web.isNullOrBlank()) { "Atualize o google-services.json após ativar o login Google." }
        val option=GetGoogleIdOption.Builder().setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false).setServerClientId(web).build()
        val result=manager.getCredential(activity,GetCredentialRequest.Builder()
            .addCredentialOption(option).build()).credential
        require(result.type==GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        val token=GoogleIdTokenCredential.createFrom(result.data).idToken
        auth.signInWithCredential(GoogleAuthProvider.getCredential(token,null)).await()
    }
    fun listen(owner:String,scope:CoroutineScope,error:()->Unit):ListenerRegistration {
        require(enabled && owner==uid && owner!="guest")
        return FirebaseFirestore.getInstance().collection("users").document(owner)
            .collection("progress").addSnapshotListener { snapshot,exception ->
                if(exception!=null) error()
                if(snapshot!=null && owner==uid) scope.launch {
                    for(change in snapshot.documentChanges) {
                        if(change.type==DocumentChange.Type.REMOVED || change.document.metadata.hasPendingWrites()) continue
                        if(owner!=uid) break
                        val p=runCatching { change.document.progress(owner) }.getOrNull() ?: continue
                        dao.merge(p)
                    }
                }
            }
    }
    suspend fun record(p:Progress) {
        require(p.uid==uid && p.percent in 0.0..100.0 && p.seconds>=0 &&
            p.status in listOf("Quero Ler","Lendo","Concluído") && p.position.length<=4096 &&
            p.bookId.matches(Regex("[A-Za-z0-9_-]+")) && p.accessed>=0)
        dao.reading(p.copy(pending=p.uid!="guest"))
    }
    suspend fun sync()=lock.withLock {
        val owner=uid
        if(owner=="guest") return@withLock
        val db=FirebaseFirestore.getInstance()
        val collection=db.collection("users").document(owner).collection("progress")
        for(p in dao.queue(owner)) {
            check(owner==uid)
            val ref=collection.document(p.bookId)
            val winner=db.runTransaction { tx ->
                val old=tx.get(ref)
                if((old.getLong("accessed") ?: -1L)>p.accessed) old.progress(owner)
                else {
                    tx.set(ref,mapOf("percent" to p.percent,"position" to p.position,
                        "seconds" to p.seconds,"status" to p.status,"accessed" to p.accessed))
                    p.copy(pending=false)
                }
            }.await()
            dao.merge(winner)
        }
        check(owner==uid)
        for(doc in collection.get(Source.SERVER).await()) dao.merge(doc.progress(owner))
    }
    private fun DocumentSnapshot.progress(owner:String)=Progress(owner,id,getDouble("percent")!!,
        getString("position")!!,getString("status")!!,getLong("seconds")!!,getLong("accessed")!!)
}


