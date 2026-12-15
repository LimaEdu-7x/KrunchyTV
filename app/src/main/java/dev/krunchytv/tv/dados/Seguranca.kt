package dev.krunchytv.tv.dados

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Armazenamento de pares nome/valor (SharedPreferences no Android). */
interface ArmazenamentoSeguro {
    fun ler(nome: String): String?
    fun gravar(nome: String, valor: String)
    /** Só volta com o valor em disco, para o que precisa sobreviver a um app morto. Fora da main thread. */
    fun gravarJa(nome: String, valor: String) = gravar(nome, valor)
    fun apagar(nome: String)
}

/** Cifra de valores sensíveis. A chave nunca é exposta nem serializada. */
interface Criptografia {
    fun cifrar(texto: String): String
    fun decifrar(texto: String): String
}

/**
 * AES-GCM com a chave guardada no Android Keystore, o mesmo esquema do token da conta:
 * o valor sensível vai cifrado para o armazenamento e a chave não sai do Keystore.
 * O IV é aleatório a cada cifragem e vai junto do texto cifrado.
 *
 * No Android, a chave vem de `KeyGenerator.getInstance("AES", "AndroidKeyStore")`
 * com `KeyGenParameterSpec` (alias do esquema do token). Em teste, use uma
 * `SecretKeySpec` fixa: nenhum segredo real entra nos arquivos.
 */
class AesGcmCriptografia(private val chave: SecretKey) : Criptografia {

    override fun cifrar(texto: String): String {
        val cipher = Cipher.getInstance(TRANSFORMACAO)
        cipher.init(Cipher.ENCRYPT_MODE, chave)
        val cifrado = cipher.doFinal(texto.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(cipher.iv + cifrado)
    }

    override fun decifrar(texto: String): String {
        val bruto = Base64.getDecoder().decode(texto)
        val iv = bruto.copyOfRange(0, TAMANHO_IV)
        val cifrado = bruto.copyOfRange(TAMANHO_IV, bruto.size)
        val cipher = Cipher.getInstance(TRANSFORMACAO)
        cipher.init(Cipher.DECRYPT_MODE, chave, GCMParameterSpec(TAMANHO_TAG_BITS, iv))
        return String(cipher.doFinal(cifrado), Charsets.UTF_8)
    }

    private companion object {
        const val TRANSFORMACAO = "AES/GCM/NoPadding"
        const val TAMANHO_IV = 12
        const val TAMANHO_TAG_BITS = 128
    }
}

/**
 * Cofre das chaves opcionais (AniDB, Trakt). O valor gravado é sempre cifrado;
 * [ler] só devolve a chave para quem vai usá-la na chamada. Nada é logado.
 */
class CofreDeChaves(
    private val armazenamento: ArmazenamentoSeguro,
    private val criptografia: Criptografia,
) {
    fun guardar(fonte: FonteComChave, chave: String) {
        require(chave.isNotBlank()) { "chave vazia" }
        armazenamento.gravar(PREFIXO + fonte.id, criptografia.cifrar(chave))
    }

    fun ler(fonte: FonteComChave): String? {
        val guardado = armazenamento.ler(PREFIXO + fonte.id) ?: return null
        return runCatching { criptografia.decifrar(guardado) }.getOrElse {
            // valor corrompido ou cifrado com outra chave: apaga para não parecer ativo
            armazenamento.apagar(PREFIXO + fonte.id)
            null
        }
    }

    fun remover(fonte: FonteComChave) {
        armazenamento.apagar(PREFIXO + fonte.id)
    }

    fun fontesComChave(): Set<FonteComChave> =
        FonteComChave.entries.filter { armazenamento.ler(PREFIXO + it.id) != null }.toSet()

    private companion object {
        const val PREFIXO = "chave."
    }
}

/**
 * Token da conta no mesmo esquema cifrado das chaves (AES-GCM + Android Keystore).
 * Nunca é escrito em claro nem logado; se não decifrar, a entrada é apagada.
 */
class SessaoSegura(
    private val armazenamento: ArmazenamentoSeguro,
    private val criptografia: Criptografia,
) {
    fun guardar(token: String) = gravar(ATIVO, token)

    fun token(): String? = ler(ATIVO)

    /** Refresh token da conta: não é sobrescrito pela troca de perfil. */
    fun guardarConta(token: String) = gravar(CONTA, token)

    fun tokenConta(): String? = ler(CONTA)

    fun encerrar() {
        armazenamento.apagar(ATIVO)
        armazenamento.apagar(CONTA)
    }

    private fun gravar(nome: String, token: String) {
        require(token.isNotBlank()) { "token vazio" }
        armazenamento.gravar(nome, criptografia.cifrar(token))
    }

    private fun ler(nome: String): String? {
        val guardado = armazenamento.ler(nome) ?: return null
        return runCatching { criptografia.decifrar(guardado) }.getOrElse {
            armazenamento.apagar(nome)
            null
        }
    }

    private companion object {
        const val ATIVO = "sessao.token"
        const val CONTA = "sessao.conta"
    }
}

/** Sessão de stream aberta na Crunchyroll, para o DELETE se o app morrer antes de encerrar. */
data class SessaoAberta(val contentId: String, val token: String, val vistaEmMs: Long) {
    override fun toString() = "SessaoAberta(***)"
}

/**
 * Sessões de stream abertas por este app, no mesmo esquema cifrado do token da conta.
 * Entradas paradas há mais de [VALIDADE_MS] são descartadas: o servidor já as expirou.
 * Falha de cifra ou de gravação nunca derruba a reprodução.
 */
class SessoesAbertas(
    private val armazenamento: ArmazenamentoSeguro,
    private val criptografia: Criptografia,
    private val relogio: () -> Long = System::currentTimeMillis,
) {
    /** Grava ou renova a hora da sessão. */
    fun guardar(contentId: String, token: String) = alterar { lista ->
        lista.filterNot { it.token == token } + SessaoAberta(contentId, token, relogio())
    }

    fun apagar(token: String) = alterar { lista -> lista.filterNot { it.token == token } }

    fun listar(): List<SessaoAberta> {
        alterar { it } // grava a lista já sem as vencidas
        return synchronized(this) { ler() }
    }

    private fun alterar(mudanca: (List<SessaoAberta>) -> List<SessaoAberta>) {
        synchronized(this) {
            runCatching {
                val lista = mudanca(ler())
                if (lista.isEmpty()) {
                    armazenamento.apagar(NOME)
                } else {
                    val json = org.json.JSONArray()
                    lista.forEach {
                        json.put(org.json.JSONArray().put(it.contentId).put(it.token).put(it.vistaEmMs))
                    }
                    armazenamento.gravarJa(NOME, criptografia.cifrar(json.toString()))
                }
            }
        }
    }

    /** Valor ilegível conta como vazio: a próxima gravação o substitui. */
    private fun ler(): List<SessaoAberta> = runCatching {
        val json = org.json.JSONArray(criptografia.decifrar(armazenamento.ler(NOME)!!))
        (0 until json.length()).map { json.getJSONArray(it) }
            .map { SessaoAberta(it.getString(0), it.getString(1), it.getLong(2)) }
            .filter { relogio() - it.vistaEmMs < VALIDADE_MS }
    }.getOrDefault(emptyList())

    private companion object {
        const val NOME = "stream.sessoes"
        const val VALIDADE_MS = 60 * 60 * 1000L
    }
}
