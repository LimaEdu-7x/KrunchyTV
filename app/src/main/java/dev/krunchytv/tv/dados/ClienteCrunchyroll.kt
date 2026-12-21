package dev.krunchytv.tv.dados

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.UUID

/**
 * Requisição HTTP da Crunchyroll. Nenhum token vai para log: o cliente não registra URL,
 * cabeçalho nem corpo.
 */
data class RequisicaoHttp(
    val metodo: String,
    val url: String,
    val cabecalhos: Map<String, String> = emptyMap(),
    val corpo: ByteArray? = null,
    /** Teto do corpo lido; null = sem teto. */
    val tamanhoMaximo: Int? = null,
)

data class RespostaHttpCrua(val codigo: Int, val corpo: ByteArray, val retryAfterSeg: Long? = null)

/** Transporte injetável: os testes usam respostas gravadas. */
fun interface TransporteHttp {
    suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua
}

/** HTTP real com HttpURLConnection, tempo limite e só hosts da Crunchyroll. */
class TransporteHttpUrlConnection(
    private val conectarMs: Int = 15_000,
    private val lerMs: Int = 20_000,
    private val tentativas: Int = 3,
    private val esperaBaseMs: Long = 300,
) : TransporteHttp {

    override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua = withContext(Dispatchers.IO) {
        var ultimoErro: ErroDados? = null
        repeat(tentativas) { tentativa ->
            currentCoroutineContext().ensureActive()
            try {
                val resposta = executarUmaVez(requisicao)
                if (resposta.codigo == 429 || resposta.codigo in 500..599) {
                    if (podeRepetir(requisicao.metodo, requisicao.url, null, resposta.codigo, tentativa, tentativas)) {
                        delay(esperaDeRetry(tentativa, resposta.retryAfterSeg, esperaBaseMs))
                        return@repeat
                    }
                    DiagnosticoRede.registrar(requisicao.metodo, requisicao.url, resposta.codigo, null, tentativa + 1)
                }
                return@withContext resposta
            } catch (erro: ErroDados) {
                if (!podeRepetir(requisicao.metodo, requisicao.url, erro.codigo, null, tentativa, tentativas)) {
                    DiagnosticoRede.registrar(requisicao.metodo, requisicao.url, null, erro, tentativa + 1)
                    throw erro
                }
                ultimoErro = erro
                delay(esperaDeRetry(tentativa, null, esperaBaseMs))
            }
        }
        throw ultimoErro ?: ErroDados(CodigoErro.FALHA_REDE)
    }

    private suspend fun executarUmaVez(requisicao: RequisicaoHttp): RespostaHttpCrua {
        val conexao: HttpURLConnection
        try {
            val alvo = URL(requisicao.url)
            if (alvo.protocol != "https" || !hostPermitido(alvo.host)) {
                throw ErroDados(CodigoErro.SEM_CONEXAO)
            }
            conexao = alvo.openConnection() as HttpURLConnection
        } catch (erro: MalformedURLException) {
            throw ErroDados(CodigoErro.SEM_CONEXAO, erro)
        }
        // Cancela o socket se a coroutine for cancelada (voltar da tela, por exemplo).
        val cancelamento = currentCoroutineContext()[Job]?.invokeOnCompletion { causa ->
            if (causa != null) conexao.disconnect()
        }
        try {
            conexao.requestMethod = requisicao.metodo
            conexao.connectTimeout = conectarMs
            conexao.readTimeout = lerMs
            conexao.instanceFollowRedirects = false
            conexao.setRequestProperty("Accept", "*/*")
            requisicao.cabecalhos.forEach(conexao::setRequestProperty)
            requisicao.corpo?.let { corpo ->
                conexao.doOutput = true
                conexao.outputStream.use { it.write(corpo) }
            }
            val codigo = conexao.responseCode
            val fluxo = if (codigo in 200..299) conexao.inputStream else conexao.errorStream
            val limite = requisicao.tamanhoMaximo
            if (limite != null && conexao.contentLengthLong > limite) {
                throw ErroDados(CodigoErro.RESPOSTA_INVALIDA)
            }
            val corpo = fluxo?.use {
                if (limite != null) lerComLimite(it, limite) else it.readBytes()
            } ?: ByteArray(0)
            return RespostaHttpCrua(codigo, corpo, segundosDeRetryAfter(conexao.getHeaderField("Retry-After")))
        } catch (erro: SocketTimeoutException) {
            throw ErroDados(CodigoErro.TEMPO_ESGOTADO, erro)
        } catch (erro: UnknownHostException) {
            throw ErroDados(CodigoErro.SEM_CONEXAO, erro)
        } catch (erro: IOException) {
            currentCoroutineContext().ensureActive()
            throw ErroDados(classificar(erro), erro)
        } finally {
            cancelamento?.dispose()
            conexao.disconnect()
        }
    }

    private fun lerComLimite(fluxo: java.io.InputStream, limite: Int): ByteArray {
        val saida = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val lidos = fluxo.read(buffer)
            if (lidos < 0) break
            if (saida.size().toLong() + lidos > limite) throw ErroDados(CodigoErro.RESPOSTA_INVALIDA)
            saida.write(buffer, 0, lidos)
        }
        return saida.toByteArray()
    }

    companion object {
        private val HOSTS = listOf("crunchyroll.com", "crunchyrollsvc.com")

        fun hostPermitido(host: String?): Boolean {
            val normalizado = host?.lowercase() ?: return false
            return HOSTS.any { normalizado == it || normalizado.endsWith(".$it") }
        }
    }
}

/** Falhas que valem uma nova tentativa (rede/DNS/tempo), nunca sessão ou conteúdo. */
private val TRANSITORIOS = setOf(
    CodigoErro.SEM_CONEXAO,
    CodigoErro.FALHA_REDE,
    CodigoErro.TEMPO_ESGOTADO,
)

/**
 * Se vale repetir a requisição: só leitura (GET/HEAD), só endereço https da Crunchyroll,
 * nunca o play v3 (abriria um token de stream órfão) e só em falha transitória.
 */
internal fun podeRepetir(
    metodo: String,
    url: String,
    codigoErro: CodigoErro?,
    status: Int?,
    tentativa: Int,
    tentativas: Int,
): Boolean {
    if (tentativa >= tentativas - 1) return false
    if (metodo != "GET" && metodo != "HEAD") return false
    val alvo = runCatching { URL(url) }.getOrNull() ?: return false
    if (alvo.protocol != "https" || !TransporteHttpUrlConnection.hostPermitido(alvo.host)) return false
    if (alvo.path.endsWith("/play")) return false
    if (codigoErro != null) return codigoErro in TRANSITORIOS
    return status == 429 || (status != null && status in 500..599)
}

/** Espera do retry: Retry-After (teto de 5 s) ou backoff exponencial (teto de 4 s). */
internal fun esperaDeRetry(tentativa: Int, retryAfterSeg: Long?, baseMs: Long = 300): Long =
    retryAfterSeg?.let { (it * 1000).coerceIn(0, 5_000) }
        ?: (baseMs * (1L shl tentativa)).coerceAtMost(4_000)

/** Retry-After em segundos: número ou data HTTP (RFC 1123); null quando não dá para ler. */
internal fun segundosDeRetryAfter(valor: String?, agoraMs: Long = System.currentTimeMillis()): Long? {
    val texto = valor?.trim().orEmpty()
    if (texto.isEmpty()) return null
    texto.toLongOrNull()?.let { return it.coerceAtLeast(0) }
    return runCatching {
        val data = java.time.ZonedDateTime.parse(texto, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
        ((data.toInstant().toEpochMilli() - agoraMs) / 1000).coerceAtLeast(0)
    }.getOrNull()
}

/** Lê ou cria um id de dispositivo estável (não é segredo, mas não deve mudar a cada abertura). */
fun identificadorDoDispositivo(armazenamento: ArmazenamentoSeguro): String {
    armazenamento.ler(CHAVE_DISPOSITIVO)?.let { return it }
    return UUID.randomUUID().toString().also { armazenamento.gravar(CHAVE_DISPOSITIVO, it) }
}

private const val CHAVE_DISPOSITIVO = "dispositivo.id"

/**
 * Expiração do código de TV em epoch ms.
 *
 * A resposta real do device/code traz `expires_in` em segundos (300), como manda o
 * RFC 8628. Também aceita `expires_at`/`expires` absolutos (segundos ou ms) por segurança.
 */
internal fun expiracaoEmMs(json: JSONObject, agoraMs: Long): Long {
    val absoluto = json.optLong("expires_at", json.optLong("expires", -1))
    if (absoluto > 0) return if (absoluto > 1_000_000_000_000L) absoluto else absoluto * 1000
    val segundos = json.optLong("expires_in", 300).coerceIn(30, 3600)
    return agoraMs + segundos * 1000
}

/** `interval` em segundos (padrão OAuth) ou em ms, como a Crunchyroll manda (500). */
internal fun intervaloDe(json: JSONObject): Long {
    val bruto = json.optLong("interval", 5)
    return if (bruto <= 60) bruto * 1000 else bruto
}

private val DESATIVAR_APARELHO = Regex("/accounts/v1/[^/]+/devices/[^/]+/deactivate$")

/**
 * Sessão da conta Crunchyroll.
 *
 * - O refresh token fica cifrado em [SessaoSegura] (AES-GCM + Keystore), nunca em claro.
 * - O access token fica só em memória e é renovado sozinho quando expira.
 * - O CLIENT_AUTH chega pelo BuildConfig (local.properties, fora do git); não é logado
 *   nem devolvido por nenhum método.
 *
 * Fluxo de token confirmado nas etapas 1-3 do protótipo: POST /auth/v1/token com
 * grant_type password ou refresh_token.
 */
class SessaoCrunchyroll(
    private val transporte: TransporteHttp,
    private val sessaoSegura: SessaoSegura,
    private val clientAuth: String,
    val deviceId: String = UUID.randomUUID().toString(),
    private val relogio: () -> Long = System::currentTimeMillis,
    private val base: String = "https://www.crunchyroll.com",
    val userAgent: String = userAgentPadrao(),
    /** Só em build de teste: id do único perfil em que se pode gravar. */
    private val travaPerfil: String? = null,
) {
    @Volatile private var acesso: String? = null
    @Volatile private var expiraEm: Long = 0
    @Volatile private var intervaloMs: Long = 5_000
    @Volatile var contaId: String? = null
        private set

    /** Episódios cujo progresso não foi lido: antes de gravar neles, confere o que está salvo. */
    internal val progressoNaoLido: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    internal val duracaoConhecida = java.util.concurrent.ConcurrentHashMap<String, Int>()
    internal val serieDoEpisodio = java.util.concurrent.ConcurrentHashMap<String, String>()
    internal val seriesAlteradas = java.util.concurrent.ConcurrentHashMap<String, MutableSet<String>>()
    internal val versaoSelo = java.util.concurrent.atomic.AtomicInteger(0)

    internal fun chaveDoProgresso(episodioId: String) = "$contaId/$perfilDoToken/$episodioId"

    /** Perfil a que o access token atual pertence, segundo a resposta do token. */
    @Volatile var perfilDoToken: String? = null
        private set

    /**
     * Antes de gravar em `/accounts/v1/me/`: com a trava ligada (build de teste), só passa
     * `multiprofile/{id do teste}` com o token do teste. Todo o resto é recusado, inclusive
     * `me/profile`, que grava no perfil principal da conta, e desativar aparelho (é da conta).
     */
    fun conferirTrava(metodo: String, url: String) {
        val teste = travaPerfil ?: return
        if (metodo == "GET") return
        val caminho = url.substringBefore('?').trimEnd('/')
        if (DESATIVAR_APARELHO.containsMatchIn(caminho)) throw ErroDados(CodigoErro.PERFIL_TRAVADO)
        if ("/accounts/v1/me/" !in "$caminho/") return
        val partes = caminho.substringAfter("/accounts/v1/me/", "").split('/')
        val noTeste = partes.size >= 2 && partes[0] == "multiprofile" && partes[1] == teste
        if (!noTeste || perfilDoToken != teste) {
            throw ErroDados(CodigoErro.PERFIL_TRAVADO)
        }
    }

    /** Perfil ativo; muda em [trocarPerfil] e some em [sair]. O cache do repositório usa isso. */
    @Volatile var perfilAtual: String? = null
        private set

    private val contadorGeracao = java.util.concurrent.atomic.AtomicLong(0)

    /**
     * Conta só as TROCAS reais de identidade (troca de perfil, saída, outra conta); a 1ª renovação do
     * processo (conta nula -> id) e as renovações normais não contam. Muda sempre junto com o token,
     * sob [travaDoToken], para um pedido ler token e troca como um par.
     */
    private var trocas = 0L
    private val travaDoToken = Any()

    /** Número da troca de identidade agora; capture ANTES de esperar o token. */
    fun trocasAgora(): Long = synchronized(travaDoToken) { trocas }

    /**
     * Token válido da troca [trocas] (a capturada antes de pedir). Se uma troca de perfil ou conta
     * aconteceu enquanto esperava (a renovação fica atrás dela), aborta com SESSAO: o token que
     * viria é do perfil novo, e o pedido nasceu no antigo.
     */
    suspend fun accessTokenDaTroca(trocas: Long): String {
        val token = accessToken()
        // Token novo de perfil novo só existe depois do incremento (mesmo bloco sincronizado): se vier, a troca difere.
        synchronized(travaDoToken) { if (this.trocas != trocas) throw ErroDados(CodigoErro.SESSAO) }
        return token
    }

    /** Muda quando a identidade da sessão muda (login, troca de perfil, saída). */
    val geracao: Long get() = contadorGeracao.get()
    private val renovacao = Mutex()

    /** Intervalo sugerido entre consultas do código; cresce se o servidor pedir slow_down. */
    val intervaloConsultaMs: Long get() = intervaloMs

    fun temSessao(): Boolean = sessaoSegura.token() != null

    internal fun lerCachePublico(chave: String): String? = sessaoSegura.lerDadoLocal(chave)

    internal fun guardarCachePublico(chave: String, valor: String) = sessaoSegura.guardarDadoLocal(chave, valor)

    internal fun apagarCachePublico(chave: String) = sessaoSegura.apagarDadoLocal(chave)

    /** Access token válido; renova com o refresh token quando preciso (uma renovação por vez). */
    suspend fun accessToken(): String {
        acesso?.let { if (relogio() < expiraEm - 60_000) return it }
        return renovacao.withLock {
            // Outra coroutine pode ter renovado enquanto esperávamos o lock.
            acesso?.let { if (relogio() < expiraEm - 60_000) return@withLock it }
            val refresh = sessaoSegura.token() ?: throw ErroDados(CodigoErro.SESSAO)
            val json = pedirToken(
                "$base/auth/v1/token",
                mapOf(
                    "grant_type" to "refresh_token", "refresh_token" to refresh,
                    "scope" to "offline_access",
                ) + camposDispositivo(),
            )
            aplicarToken(json)
            acesso ?: throw ErroDados(CodigoErro.SESSAO)
        }
    }

    /** Access token em memória, sem renovar: para quem não pode suspender (cabeçalhos). */
    fun accessTokenEmMemoria(): String? = acesso

    /** Força a próxima chamada a renovar (usado depois de um 401). */
    fun invalidarAccessToken() {
        acesso = null
        expiraEm = 0
    }

    /** Login por e-mail e senha. A senha só existe nesta chamada: não é guardada. */
    suspend fun entrarComSenha(email: String, senha: String) {
        val json = pedirToken(
            "$base/auth/v1/token",
            mapOf(
                "grant_type" to "password", "username" to email, "password" to senha,
                "scope" to "offline_access",
            ) + camposDispositivo(),
            erroDeLogin = true,
            userAgent = USER_AGENT_LOGIN,
        )
        aplicarToken(json, guardarConta = true)
    }

    /** Pede o código de ativação da TV (fluxo preferido). */
    suspend fun pedirCodigoDispositivo(): JSONObject {
        val resposta = transporte.executar(
            RequisicaoHttp(
                "POST", "$base/auth/v1/device/code",
                cabecalhosAutenticacao() + ("Content-Type" to "application/x-www-form-urlencoded"),
                ByteArray(0),
            ),
        )
        if (resposta.codigo !in 200..299) {
            val codigo = when (resposta.codigo) {
                401, 403 -> CodigoErro.CLIENTE
                429 -> CodigoErro.LIMITE
                in 500..599 -> CodigoErro.SERVIDOR
                else -> CodigoErro.RESPOSTA_INVALIDA
            }
            throw ErroDados(codigo, null, resposta.codigo)
        }
        val json = try {
            JSONObject(String(resposta.corpo, Charsets.UTF_8))
        } catch (erro: Exception) {
            throw ErroDados(CodigoErro.RESPOSTA_INVALIDA, erro, resposta.codigo)
        }
        intervaloMs = intervaloDe(json).coerceIn(5_000, 30_000)
        return json
    }

    /**
     * Consulta uma vez se a TV já foi autorizada. `null` = ainda pendente.
     *
     * A consulta pendente responde HTTP 204 sem corpo (conferido em 2026-12-10).
     * Corpo vazio também pode vir em 400/401/403/404: continua pendente, exceto 5xx.
     * `slow_down` aumenta o [intervaloConsultaMs]. Só expiração/recusa derrubam o estado.
     */
    suspend fun consultarCodigoDispositivo(deviceCode: String): JSONObject? {
        val corpo = JSONObject().put("device_code", deviceCode).toString()
        val resposta = transporte.executar(
            RequisicaoHttp(
                "POST", "$base/auth/v1/device/token", cabecalhosAutenticacao() +
                    ("Content-Type" to "application/json"),
                corpo.toByteArray(Charsets.UTF_8),
            ),
        )
        val texto = String(resposta.corpo, Charsets.UTF_8).trim()
        if (texto.isEmpty()) {
            return when {
                resposta.codigo in 500..599 -> throw ErroDados(CodigoErro.SERVIDOR, null, resposta.codigo)
                resposta.codigo == 401 || resposta.codigo == 403 ->
                    throw ErroDados(CodigoErro.CLIENTE, null, resposta.codigo)
                else -> null // 204 é o "ainda não" real; 400 sem corpo também é pendente
            }
        }
        val json = runCatching { JSONObject(texto) }.getOrNull()
            ?: throw ErroDados(CodigoErro.RESPOSTA_INVALIDA, null, resposta.codigo)
        if (resposta.codigo in 200..299) {
            if (!json.has("access_token")) return null
            aplicarToken(json, guardarConta = true)
            return json
        }
        val motivo = json.optString("error")
        when {
            motivo == "authorization_pending" -> return null
            motivo == "slow_down" -> {
                intervaloMs = (intervaloMs + 5_000).coerceAtMost(30_000)
                return null
            }
            motivo == "expired_token" -> throw ErroDados(CodigoErro.CODIGO_EXPIRADO, null, resposta.codigo)
            motivo == "access_denied" -> throw ErroDados(CodigoErro.LOGIN_INVALIDO, null, resposta.codigo)
            motivo == "invalid_client" -> throw ErroDados(CodigoErro.CLIENTE, null, resposta.codigo)
            resposta.codigo == 429 -> {
                intervaloMs = (intervaloMs + 5_000).coerceAtMost(30_000)
                return null
            }
            else -> throw ErroDados(classificar(ErroHttp(resposta.codigo)), null, resposta.codigo)
        }
    }

    /**
     * Troca de perfil: o mesmo endpoint de token com `grant_type=refresh_token_profile_id`,
     * `profile_id` e o refresh token da CONTA (o `/passtoken` é só para perfil com PIN).
     * Roda sob o mesmo Mutex da renovação para não competir com [accessToken].
     * O refresh devolvido pelo perfil vai para o slot ativo; o da conta fica intacto.
     */
    suspend fun trocarPerfil(perfilId: String) = renovacao.withLock {
        val refresh = sessaoSegura.tokenConta() ?: sessaoSegura.token()
            ?: throw ErroDados(CodigoErro.SESSAO)
        val json = pedirToken(
            "$base/auth/v1/token",
            mapOf(
                "grant_type" to "refresh_token_profile_id",
                "profile_id" to perfilId,
                "refresh_token" to refresh,
            ) + camposDispositivo(),
        )
        aplicarToken(json, trocaDePerfil = true)
        perfilAtual = perfilId
        contadorGeracao.incrementAndGet()
    }

    /** Sai da conta: apaga o token guardado e o access em memória. */
    fun sair() {
        sessaoSegura.encerrar()
        synchronized(travaDoToken) {
            acesso = null
            trocas++
        }
        expiraEm = 0
        contaId = null
        perfilAtual = null
        perfilDoToken = null
        progressoNaoLido.clear()
        seriesAlteradas.clear()
        contadorGeracao.incrementAndGet()
    }

    private suspend fun pedirToken(
        url: String,
        form: Map<String, String>,
        erroDeLogin: Boolean = false,
        userAgent: String = this.userAgent,
    ): JSONObject {
        val corpo = form.entries.joinToString("&") { (chave, valor) ->
            "$chave=" + URLEncoder.encode(valor, "UTF-8")
        }
        val resposta = transporte.executar(
            RequisicaoHttp(
                "POST", url,
                cabecalhosAutenticacao(userAgent) + ("Content-Type" to "application/x-www-form-urlencoded"),
                corpo.toByteArray(Charsets.UTF_8),
            ),
        )
        if (resposta.codigo !in 200..299) {
            val motivo = runCatching {
                JSONObject(String(resposta.corpo)).optString("error")
            }.getOrDefault("")
            val codigo = when {
                motivo == "invalid_client" -> CodigoErro.CLIENTE
                erroDeLogin && resposta.codigo in listOf(400, 401, 403) -> CodigoErro.LOGIN_INVALIDO
                else -> classificar(ErroHttp(resposta.codigo))
            }
            throw ErroDados(codigo, null, resposta.codigo)
        }
        return try {
            JSONObject(String(resposta.corpo, Charsets.UTF_8))
        } catch (erro: Exception) {
            throw ErroDados(CodigoErro.RESPOSTA_INVALIDA, erro, resposta.codigo)
        }
    }

    private fun aplicarToken(json: JSONObject, guardarConta: Boolean = false, trocaDePerfil: Boolean = false) {
        val novoAcesso = json.optString("access_token")
        // Token e contagem de trocas mudam juntos: quem lê o par nunca vê token novo com a troca velha.
        synchronized(travaDoToken) {
            if (novoAcesso.isNotBlank()) {
                acesso = novoAcesso
                perfilDoToken = json.optString("profile_id").takeIf { it.isNotBlank() }
                expiraEm = relogio() + json.optLong("expires_in", 300) * 1000
            }
            val novaConta = json.optString("account_id").takeIf { it.isNotBlank() }
            val outraConta = novaConta != null && contaId != null && novaConta != contaId
            if (trocaDePerfil || outraConta) trocas++
        }
        json.optString("account_id").takeIf { it.isNotBlank() }?.let { novo ->
            if (novo != contaId) {
                contaId = novo
                progressoNaoLido.clear()
        seriesAlteradas.clear()
                contadorGeracao.incrementAndGet()
            }
        }
        json.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
            if (guardarConta) sessaoSegura.guardarConta(it)
            sessaoSegura.guardar(it)
        }
    }

    private fun camposDispositivo(): Map<String, String> = mapOf(
        "device_id" to deviceId,
        "device_type" to "android",
        "device_name" to "KrunchyTV",
    )

    private fun cabecalhosAutenticacao(agente: String = userAgent): Map<String, String> {
        if (clientAuth.isBlank()) throw ErroDados(CodigoErro.CLIENTE)
        return mapOf(
            "Authorization" to "Basic $clientAuth",
            "ETP-Anonymous-ID" to deviceId,
            "User-Agent" to agente,
        )
    }

    companion object {
        // Mesmo User-Agent do login por senha no protótipo (etapas 1-3 validadas na TV):
        // o do app oficial é recusado para o grant password.
        const val USER_AGENT_LOGIN = "KrunchyTV/0.1 (Android TV)"

        fun userAgentPadrao(): String =
            "Crunchyroll/ANDROIDTV/3.83.0_22378 (Android ${Build.VERSION.RELEASE}; en-US; ${Build.MODEL})"
    }
}

/**
 * Cliente autenticado da API da Crunchyroll.
 *
 * - Usa a [SessaoCrunchyroll] para o bearer e renova uma vez em caso de 401.
 * - Mapeia HTTP/rede/parse para os códigos KTV-* de [CodigoErro].
 * - Não registra URL, token nem corpo de resposta.
 */
class ClienteCrunchyroll(
    private val transporte: TransporteHttp,
    private val sessao: SessaoCrunchyroll,
    private val base: String = "https://www.crunchyroll.com",
    private val baseBeta: String = "https://beta-api.crunchyroll.com",
    private val basePlay: String = "https://cr-play-service.prd.crunchyrollsvc.com",
) {
    /** Conta da sessão atual (renova o token se preciso para saber); null sem sessão ou sem poder saber. */
    suspend fun contaDaSessao(): String? = try {
        sessao.accessToken()
        sessao.contaId
    } catch (erro: kotlinx.coroutines.CancellationException) {
        throw erro
    } catch (erro: Exception) {
        null
    }

    suspend fun get(url: String): String = requisitar("GET", url)

    suspend fun post(url: String, corpo: String = "{}", tipo: String = "application/json"): String =
        requisitar("POST", url, corpo.toByteArray(Charsets.UTF_8), tipo)

    suspend fun patch(url: String, corpo: String, tipo: String = "application/json"): String =
        requisitar("PATCH", url, corpo.toByteArray(Charsets.UTF_8), tipo)

    suspend fun delete(url: String): String = requisitar("DELETE", url)

    /** Caminho da API principal, ex.: "/content/v2/{conta}/playheads". */
    suspend fun getPrincipal(caminho: String): String = get(base + caminho)

    /** Caminho da API beta, ex.: "/accounts/v1/me/multiprofile". */
    suspend fun getBeta(caminho: String): String = get(baseBeta + caminho)

    /**
     * POST com corpo e resposta binários (licença Widevine): nada é convertido para texto.
     * [extras] entra nos cabeçalhos (ex.: X-Cr-Content-Id, X-Cr-Video-Token).
     */
    suspend fun postBruto(
        url: String,
        corpo: ByteArray,
        tipo: String = "application/octet-stream",
        extras: Map<String, String> = emptyMap(),
    ): ByteArray = requisitarBruto("POST", url, corpo, tipo, extras)

    /** GET com corpo e resposta binários (BIF do trickplay): nada vira texto. */
    suspend fun getBruto(url: String, tamanhoMaximo: Int? = null): ByteArray =
        requisitarBruto("GET", url, null, null, emptyMap(), tamanhoMaximo = tamanhoMaximo)

    /** PATCH em caminho da API principal, com corpo JSON. */
    suspend fun patchPrincipal(caminho: String, corpo: String): String = patch(base + caminho, corpo)

    /**
     * PATCH que não renova o token: no multiprofile, 401/403 é senha errada,
     * não sessão vencida. Não repete a chamada.
     */
    suspend fun patchPrincipalSemRenovar(caminho: String, corpo: String): String =
        String(
            requisitarBruto(
                "PATCH", base + caminho, corpo.toByteArray(Charsets.UTF_8),
                "application/json", emptyMap(), semRenovar = true,
            ),
            Charsets.UTF_8,
        )

    /** POST em caminho da API principal (corpo vazio por padrão). */
    suspend fun postPrincipal(caminho: String, corpo: String = "{}"): String = post(base + caminho, corpo)

    internal fun conferirTravaPost(url: String) = sessao.conferirTrava("POST", url)

    private suspend fun requisitar(
        metodo: String,
        url: String,
        corpo: ByteArray? = null,
        tipo: String? = null,
    ): String = String(requisitarBruto(metodo, url, corpo, tipo, emptyMap()), Charsets.UTF_8)

    private suspend fun requisitarBruto(
        metodo: String,
        url: String,
        corpo: ByteArray?,
        tipo: String?,
        extras: Map<String, String>,
        semRenovar: Boolean = false,
        tamanhoMaximo: Int? = null,
    ): ByteArray {
        // A troca de identidade é lida ANTES de esperar o token: se perfil ou conta mudar no meio
        // (na espera inicial ou na renovação do retry), o pedido aborta em vez de ir ao perfil novo.
        val trocas = sessao.trocasAgora()
        var token = sessao.accessTokenDaTroca(trocas)
        repeat(2) { tentativa ->
            val cabecalhos = mutableMapOf(
                "Authorization" to "Bearer $token",
                "User-Agent" to sessao.userAgent,
                "ETP-Anonymous-ID" to sessao.deviceId,
                "Accept" to "application/json",
            )
            cabecalhos.putAll(extras)
            tipo?.let { cabecalhos["Content-Type"] = it }
            sessao.conferirTrava(metodo, url)
            val resposta = try {
                transporte.executar(RequisicaoHttp(metodo, url, cabecalhos, corpo, tamanhoMaximo))
            } catch (erro: IOException) {
                throw ErroDados(classificar(erro), erro)
            }
            if (resposta.codigo == 401 && tentativa == 0 && !semRenovar) {
                sessao.invalidarAccessToken()
                token = sessao.accessTokenDaTroca(trocas)
                return@repeat
            }
            if (resposta.codigo !in 200..299) {
                // O limite de telas também vem no corpo, às vezes com outro status.
                val texto = String(resposta.corpo, Charsets.UTF_8)
                val codigo = when {
                    semRenovar && resposta.codigo in listOf(401, 403) -> CodigoErro.LOGIN_INVALIDO
                    texto.contains("TOO_MANY_ACTIVE_STREAMS", ignoreCase = true) -> CodigoErro.LIMITE_TELAS
                    else -> classificar(ErroHttp(resposta.codigo))
                }
                throw ErroDados(
                    codigo,
                    null,
                    resposta.codigo,
                    respostaDaRequisicao = true,
                    retryAfterSeg = resposta.retryAfterSeg,
                )
            }
            return resposta.corpo
        }
        throw ErroDados(CodigoErro.SESSAO)
    }
}
