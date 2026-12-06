package ai.gcodeflow

import android.content.Context
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Backup na conta Google do motorista, na pasta oculta do Drive do próprio app (appDataFolder): o app só vê os
 * arquivos dele, nenhum outro arquivo do Drive é lido ou alterado. Chamadas de rede: sempre fora da thread principal.
 */
object DriveBackup {
    const val RC_SIGN_IN = 1011
    private const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    private const val API = "https://www.googleapis.com/drive/v3/files"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"

    fun client(c: Context): GoogleSignInClient = GoogleSignIn.getClient(
        c,
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(SCOPE))
            .build(),
    )

    fun email(c: Context): String? = GoogleSignIn.getLastSignedInAccount(c)?.email

    /** Nome do arquivo no Drive para cada tipo: "geral" (sem histórico) ou "historico". */
    fun fileName(kind: String) = "amigao_backup_$kind.json"

    private fun token(c: Context): String {
        val acc = GoogleSignIn.getLastSignedInAccount(c)?.account
            ?: throw IllegalStateException("Entre na sua conta Google primeiro.")
        return GoogleAuthUtil.getToken(c, acc, "oauth2:$SCOPE")
    }

    private fun call(method: String, url: String, token: String, body: ByteArray? = null, contentType: String? = null): String {
        val con = URL(url).openConnection() as HttpURLConnection
        con.requestMethod = method
        con.setRequestProperty("Authorization", "Bearer $token")
        con.connectTimeout = 20_000
        con.readTimeout = 60_000
        if (body != null) {
            con.doOutput = true
            contentType?.let { con.setRequestProperty("Content-Type", it) }
            con.outputStream.use { it.write(body) }
        }
        val code = con.responseCode
        val stream = if (code in 200..299) con.inputStream else con.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) throw IllegalStateException("Google Drive respondeu $code: ${text.take(160)}")
        return text
    }

    private fun findIds(tok: String, name: String): List<String> {
        val q = URLEncoder.encode("name = '$name' and trashed = false", "UTF-8")
        val r = JSONObject(call("GET", "$API?spaces=appDataFolder&q=$q&fields=files(id)", tok))
        val files = r.optJSONArray("files") ?: return emptyList()
        return (0 until files.length()).map { files.getJSONObject(it).getString("id") }
    }

    /** Envia o backup do tipo [kind] (substitui o anterior). Retorna o nome do arquivo. */
    fun backup(c: Context, store: Store, kind: String): String {
        val tok = token(c)
        val bytes = store.exportBackupJson(kind).toByteArray(Charsets.UTF_8)
        val name = fileName(kind)
        // Versão anterior sai antes: o Drive não aceita PATCH por HttpURLConnection, e assim sempre fica um só
        findIds(tok, name).forEach { call("DELETE", "$API/$it", tok) }
        val boundary = "amigao${System.currentTimeMillis()}"
        val meta = JSONObject().put("name", name).put("parents", JSONArray().put("appDataFolder")).toString()
        val body = (
            "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
                "--$boundary\r\nContent-Type: application/json\r\n\r\n"
            ).toByteArray(Charsets.UTF_8) + bytes + "\r\n--$boundary--".toByteArray(Charsets.UTF_8)
        call("POST", "$UPLOAD?uploadType=multipart", tok, body, "multipart/related; boundary=$boundary")
        return name
    }

    /** Lê o backup do tipo [kind] da conta e restaura (histórico soma; configurações/prompts seguem as regras do app). */
    fun restore(c: Context, store: Store, kind: String): Map<String, Any> {
        val tok = token(c)
        val id = findIds(tok, fileName(kind)).firstOrNull()
            ?: throw IllegalStateException("Não há backup '$kind' nesta conta Google.")
        val json = call("GET", "$API/$id?alt=media", tok)
        return store.restoreBackupJson(json)
    }

    fun signOut(c: Context) {
        client(c).signOut()
    }
}
