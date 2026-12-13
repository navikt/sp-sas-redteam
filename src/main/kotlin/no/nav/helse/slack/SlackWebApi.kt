package no.nav.helse.slack

import java.io.InputStream
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/** Kaller Slack direkte, så svaret kan strømmes rett til Jackson og typer som bare har feltene vi trenger. */
internal class SlackWebApi(
    private val token: String,
) {
    private val http = HttpClient.newHttpClient()

    fun <T> hent(
        metode: String,
        parametere: Map<String, String?>,
        tolk: (InputStream) -> T,
    ): T {
        val query =
            parametere
                .filterValues { it != null }
                .map { (navn, verdi) -> "$navn=${URLEncoder.encode(verdi, Charsets.UTF_8)}" }
                .joinToString("&")
        val request =
            HttpRequest
                .newBuilder(URI("https://slack.com/api/$metode?$query"))
                .header("Authorization", "Bearer $token")
                .GET()
                .build()
        val respons = http.send(request, HttpResponse.BodyHandlers.ofInputStream())
        return respons.body().use { body ->
            if (respons.statusCode() != 200) throw RuntimeException("Slack svarte ${respons.statusCode()} på $metode")
            tolk(body)
        }
    }
}
