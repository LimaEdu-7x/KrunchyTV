package dev.krunchytv.tv.dados

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.UnrecoverableKeyException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Armazenamento em SharedPreferences para o que ja chega cifrado (token da conta, sessoes de stream).
 * O valor em claro nunca e escrito aqui: quem grava cifra antes (SessaoSegura, SessoesAbertas).
 */
class ArmazenamentoPreferencias(contexto: Context) : ArmazenamentoSeguro {
    private val preferencias = contexto.getSharedPreferences("krunchytv.seguro", Context.MODE_PRIVATE)

    init {
        // O log durável de erros de rede mora no cacheDir; instala uma vez por processo.
        DiagnosticoRede.instalar(java.io.File(contexto.cacheDir, "erros_rede.log"))
    }

    override fun ler(nome: String): String? = preferencias.getString(nome, null)

    override fun gravar(nome: String, valor: String) {
        preferencias.edit().putString(nome, valor).apply()
    }

    override fun gravarJa(nome: String, valor: String) {
        preferencias.edit().putString(nome, valor).commit()
    }

    override fun apagar(nome: String) {
        preferencias.edit().remove(nome).apply()
    }
}

/**
 * Chave AES-256 do Android Keystore (GCM, sem exigir desbloqueio: TV nao tem tela de bloqueio).
 * Nunca sai do Keystore nem e serializada.
 */
fun chaveDoKeystore(alias: String = "krunchytv.sessao"): SecretKey {
    val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    try {
        (keystore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
    } catch (erro: UnrecoverableKeyException) {
        // Entrada corrompida após atualização do sistema: apaga e gera outra.
        runCatching { keystore.deleteEntry(alias) }
    } catch (erro: KeyStoreException) {
        runCatching { keystore.deleteEntry(alias) }
    }
    val gerador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    gerador.init(
        KeyGenParameterSpec
            .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build(),
    )
    return gerador.generateKey()
}
