[English](README.md) · [Português (Brasil)](README.pt-BR.md)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/banner-dark.pt-BR.svg">
  <img alt="KrunchyTV v0.9.14. Um cliente da Crunchyroll para Google TV e Android TV." src="assets/banner-light.pt-BR.svg" width="100%">
</picture>

# <img src="assets/logo.svg" width="36" height="36" alt=""> KrunchyTV

![Versão 0.9.14](assets/badge-version.svg) ![Licença Apache-2.0](assets/badge-license.svg) ![Projeto Brasileiro Open-Source](assets/badge-brasil.svg)

Um cliente da Crunchyroll para Google TV e Android TV: navegue pelo catálogo, gerencie perfis e assista aos episódios no player integrado. Sua sessão fica guardada no aparelho, cifrada. A interface está em português do Brasil por enquanto.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/screens-dark.svg">
  <img alt="Telas de TV simplificadas: uma fileira de conteúdo com o foco andando, a página de um anime e o player." src="assets/screens-light.svg" width="100%">
</picture>

<sub>Uma fileira de conteúdo, a página de um anime e o player, desenhados como formas simples. Não são telas reais.</sub>

## O que faz

- **Início:** fileiras de recomendações e Continuar assistindo, além de gêneros e busca por animes, personagens e estúdios.
- **Páginas de anime:** temporadas, episódios, rótulos de dublado ou legendado, elenco e títulos relacionados. Marque episódios ou temporadas como assistidos.
- **Sua área:** Minha lista, Histórico e suas próprias listas: crie, renomeie, ordene e apague, ou adicione um anime pela página dele.
- **Perfis:** escolha, adicione e edite perfis da Crunchyroll (nome, avatar, fundo).
- **Entrada:** e-mail e senha, ou QR code e código de ativação pelo celular.
- **Player:** abas de legendas, áudio e qualidade, pular abertura e créditos (botão ou automático), próximo episódio com reprodução automática opcional e passo de avanço configurável.
- **Legendas:** estilo, tamanho, cores, fundo, contorno e posição, com prévia. Dá para usar também o editor de legendas da própria TV.
- **Avaliações:** Crunchyroll ou AniList como fonte.
- **Reduzir movimento:** uma opção que desliga a escala do foco e as transições longas.

## Onde roda

Google TV e outros aparelhos Android TV com Android 9 (API 28) ou mais novo, com controle remoto. Usa o launcher de TV (Leanback) e o layout em paisagem. Precisa de uma conta da Crunchyroll e de conexão com a Internet.

## Como instalar (APK)

1. Quando houver uma versão publicada, baixe o APK na página de [Releases](../../releases). Até lá, compile você mesmo (veja abaixo).
2. Na TV, ative as Opções do desenvolvedor e habilite a depuração por rede ou por USB.
3. Em um computador na mesma rede, rode:

   ```bash
   adb connect <endereço-da-tv>
   adb install krunchytv.apk
   ```

   Sem computador? Copie o APK para um pendrive, abra com um app gerenciador de arquivos na TV e permita instalar por esse app quando ela pedir.

## Como compilar

Requisitos: Android SDK com compileSdk 37 e um JDK compatível com o Android Gradle Plugin. O Gradle wrapper vem junto.

1. Crie `local.properties` com `sdk.dir` e `CLIENT_AUTH`, a credencial de cliente da Crunchyroll que o app usa para entrar. Ela não faz parte deste repositório. O arquivo fica fora do Git.
2. Gere o app para a TV:

   ```bash
   ./gradlew assembleRelease
   ```

   O APK sai em `app/build/outputs/apk/release/`. Ele é assinado com a chave de depuração local, então serve para instalar nos seus próprios aparelhos.
3. Rode os testes unitários:

   ```bash
   ./gradlew test
   ```

`./gradlew assembleDebug` gera um app de depuração que usa dados de exemplo embutidos e não fala com a Crunchyroll.

## Controles do controle remoto

| Tecla | O que faz |
| --- | --- |
| Setas | Movem o foco |
| OK | Abre ou seleciona |
| OK (segurar) | Em uma capa, episódio ou temporada: abre um menu, por exemplo marcar como assistido. Na tela de entrada: mostra a senha enquanto segura |
| Voltar | Volta ou fecha um painel |

No player:

| Tecla | O que faz |
| --- | --- |
| Qualquer seta ou OK | Mostra os controles. Com um aviso de pular na tela, o OK pula |
| Esquerda e Direita, na barra de progresso | Retrocedem ou avançam pelo passo definido em Ajustes |
| OK, na barra de progresso | Reproduz ou pausa |
| Cima | Abre as abas: Info, Legendas, Áudio, Qualidade, Configurações |
| OK (segurar), em Info | Abre a página do anime |
| Voltar | Fecha o painel ou sai do player |

## Privacidade

Sua sessão da Crunchyroll fica no aparelho, cifrada com uma chave do Android Keystore. A senha nunca é guardada. O app fala com servidores da Crunchyroll. Ele só fala com o AniList se você escolher essa fonte de notas ou apertar o botão do AniList no Buscar. Não há coleta de estatísticas de uso, anúncios nem relatório de falhas, e o app usa só permissões básicas: Internet, estado da rede e manter o aparelho ativo. Leia [PRIVACY.md](PRIVACY.md) (em inglês).

## Limites conhecidos

- A interface está só em português do Brasil.
- Catálogo, idiomas, qualidade de vídeo e número de transmissões simultâneas seguem a sua conta e a sua região na Crunchyroll.
- A reprodução usa o Widevine padrão do aparelho. Não há contorno.
- A nota do AniList é por série, tirada da primeira temporada. Não é por episódio.
- Feito para controle remoto. Não há suporte a toque.
- A versão 0.9.14 ainda é anterior à 1.0.

## Estrutura do código

```text
app/src/main/java/dev/krunchytv/tv/
  MainActivity.kt, App.kt   ponto de entrada e navegação
  dados/                    cliente da Crunchyroll, login, armazenamento seguro, fontes de reprodução
  ui/                       telas de TV, player e ajustes (Jetpack Compose)
app/src/test/               testes unitários e de tela
licencas/                   licenças das fontes
```

## Licença

Distribuído sob a [licença Apache 2.0](LICENSE). Avisos de terceiros em [NOTICE](NOTICE) e em `licencas/`.

## Aviso

Projeto independente, sem vínculo com a Crunchyroll. "Crunchyroll" e as artes que ela exibe pertencem aos seus respectivos donos. As imagens deste README são formas simplificadas, não capturas de tela.
