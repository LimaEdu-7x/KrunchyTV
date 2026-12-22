[Português (Brasil)](README.md) · [English](README.en.md)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/banner-dark.pt-BR.svg">
  <img alt="KrunchyTV v0.9.15. Cliente da Crunchyroll para Google TV e Android TV." src="assets/banner-light.pt-BR.svg" width="100%">
</picture>

# <img src="assets/logo.svg" width="36" height="36" alt=""> KrunchyTV

![Versão 0.9.15](assets/badge-version.svg) ![Licença Apache-2.0](assets/badge-license.svg) ![Projeto Brasileiro Open-Source](assets/badge-brasil.svg)

Cliente da Crunchyroll para Google TV e Android TV. Navegue pelo catálogo, gerencie perfis e assista a episódios no player integrado. A sessão fica cifrada no aparelho. A interface está em português do Brasil.

## KrunchyTV na TV

Os prints abaixo são da TV, na v0.9.14 com perfil de teste. A imagem do Player é uma renderização do app com dados de exemplo.

<p align="center"><img src="docs/telas/01-inicio.jpg" alt="Tela inicial do KrunchyTV" width="70%"></p>

<p align="center"><img src="docs/telas/04-anime-episodios.jpg" alt="Página de anime e episódios" width="48%"> <img src="docs/telas/15-player-controles.jpg" alt="Player com controles, renderizado com dados de exemplo" width="48%"></p>

<p align="center"><img src="docs/telas/06-buscar.jpg" alt="Busca de animes" width="48%"></p>

<p align="center"><a href="docs/telas/README.md"><picture><source media="(prefers-color-scheme: dark)" srcset="assets/botao-galeria-dark.svg"><img src="assets/botao-galeria-light.svg" alt="Ver as 17 telas: prints reais da TV e renderizações com dados de exemplo em Perfis e Player" width="100%"></picture></a></p>

## O que faz

- **Início:** destaques, fileiras de recomendações, Continuar assistindo, gêneros e busca de animes, personagens e estúdios.
- **Página do anime:** temporadas, episódios, elenco, relacionados e opções para marcar episódios ou temporadas como assistidos.
- **Minha área:** Minha lista, histórico e Crunchylistas; crie, renomeie ou apague listas e adicione animes.
- **Perfis:** selecione, adicione e edite perfis da Crunchyroll.
- **Entrada:** e-mail e senha ou ativação com QR code e código pelo celular.
- **Player:** abas de informações, legendas, áudio, qualidade e ajustes; pular abertura e créditos; próximo episódio com reprodução automática opcional; avanço configurável e botões de mídia do controle remoto.
- **Legendas:** personalize estilo, tamanho, cor, fundo, contorno e posição, ou use o editor de legendas da TV.
- **Avaliações:** notas da Crunchyroll ou AniList opcional.
- **Reduzir movimento:** desativa a escala de foco e as transições longas.

## Onde roda

Google TV e aparelhos Android TV com Android 9 (API 28) ou mais recente e controle remoto. Requer conta da Crunchyroll e conexão com a Internet.

## Como instalar (APK)

1. Baixe o APK mais recente em [Releases](../../releases/latest).
2. Na TV, ative as Opções do desenvolvedor e a depuração por rede ou USB.
3. Em um computador na mesma rede, rode:

   ```bash
   adb connect <endereco-da-tv>
   adb install krunchytv.apk
   ```

   Também é possível copiar o APK para um pendrive e abri-lo com um gerenciador de arquivos da TV.

## Como compilar

Requisitos: Android SDK com compileSdk 37 e JDK compatível com o Android Gradle Plugin.

1. Crie `local.properties` com `sdk.dir` e `CLIENT_AUTH`, credencial de cliente usada no login. O arquivo não faz parte do repositório.
2. Gere o app:

   ```bash
   ./gradlew assembleRelease
   ```

   O APK sai em `app/build/outputs/apk/release/` e usa a chave de depuração local, adequada para instalação nos próprios aparelhos.
3. Rode os testes unitários:

   ```bash
   ./gradlew test
   ```

`./gradlew assembleDebug` gera uma versão de depuração com dados de exemplo, sem conexão com a Crunchyroll.

## Controle remoto

| Tecla | Ação |
| --- | --- |
| Setas | Movem o foco |
| OK | Abre ou seleciona |
| OK (segurar) | Abre o menu contextual em capas, episódios e temporadas; mostra a senha na tela de entrada |
| Voltar | Volta ou fecha um painel |

No player, as teclas de mídia do controle remoto também atuam na reprodução. As setas e OK mostram os controles; OK no aviso pula o trecho. Esquerda e Direita na barra avançam ou retrocedem pelo intervalo definido em Ajustes; OK pausa ou retoma. Cima abre as abas Info, Legendas, Áudio, Qualidade e Configurações.

## Privacidade

A sessão da Crunchyroll fica cifrada no aparelho com uma chave do Android Keystore. A senha não é guardada. O app se conecta à Crunchyroll e só acessa o AniList quando essa fonte é escolhida ou o botão é acionado na busca. Não há anúncios, análise de uso nem relatório de falhas. Consulte [PRIVACY.md](PRIVACY.md) (em inglês).

## Limites conhecidos

- A interface está disponível em português do Brasil.
- Catálogo, idiomas, qualidade e transmissões simultâneas dependem da conta e da região da Crunchyroll.
- A reprodução usa o Widevine padrão do aparelho.
- A avaliação do AniList é por série e usa a primeira temporada, não por episódio.
- O app foi feito para controle remoto, sem suporte a toque.
- A versão 0.9.15 ainda é anterior à 1.0.

## Estrutura do código

```text
app/src/main/java/dev/krunchytv/tv/
  MainActivity.kt, App.kt   entrada e navegação
  dados/                    cliente Crunchyroll, login, armazenamento seguro, reprodução
  ui/                       telas de TV, player e ajustes (Jetpack Compose)
app/src/test/               testes unitários e de tela
licencas/                   licenças das fontes
```

## Licença

Distribuído sob a [Apache License 2.0](LICENSE). Consulte [NOTICE](NOTICE) e `licencas/` para avisos de terceiros.

## Aviso

Projeto independente, sem vínculo com a Crunchyroll. “Crunchyroll” e as artes exibidas no app pertencem aos seus respectivos titulares. Os prints deste README são da TV, exceto a imagem do Player, renderizada com dados de exemplo. As artes pertencem aos seus respectivos titulares.
