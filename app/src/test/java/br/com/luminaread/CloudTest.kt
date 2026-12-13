package br.com.luminaread.data

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class CloudTest {
    private val sample="""{"project_info":{"project_id":"lumina-test"},"client":[{
      "client_info":{"mobilesdk_app_id":"1:123:android:345","android_client_info":{"package_name":"br.com.luminaread"}},
      "api_key":[{"current_key":"test"}],"oauth_client":[{"client_type":3,"client_id":"example.apps.googleusercontent.com"}]}]}"""
    @Test fun config() {
        assertEquals("lumina-test",CloudConfig.parse(sample).project)
    }
    @Test(expected=IllegalStateException::class) fun wrongPackage() {
        CloudConfig.parse(sample.replace("br.com.luminaread","other.app"))
    }
    @Test(expected=IllegalStateException::class) fun noWebClient() {
        CloudConfig.parse(sample.replace("type\":3","type\":1"))
    }
    @Test(expected=IOException::class) fun loginPage() { listing("<html>Login</html>") }
    @Test fun publicFolder() {
        val page=listing("""
        <a href="https://drive.google.com/drive/folders/abc"><div class="flip-entry-title">Sub</div></a>
        <a href="https://drive.google.com/file/d/id1/view?usp=drive_web"><div class="flip-entry-title">Luz - José.mobi</div></a>
        <a href="https://drive.google.com/file/d/id2/view"><div class="flip-entry-title">A.doc</div></a>
        <a href="https://example.org/file/d/id3/view"><div class="flip-entry-title">Livro.pdf</div></a>""")
        assertEquals(listOf("abc"),page.folders)
        assertEquals("José",page.books.single().author)
        assertEquals("id1",page.books.single().id)
    }
}
