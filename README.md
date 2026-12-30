# notificarias-mobile

App Android pessoal, em Kotlin e Compose, que guarda as notificações do próprio aparelho. Agrupa as mensagens por conversa e mantém o texto do que saiu da barra, com horário e motivo.

O código é em inglês; os textos da tela, em português (`res/values/strings.xml`).

## Compilar

Precisa do JDK 17 ou mais novo e do SDK Android 37.2.

    ./gradlew testDebugUnitTest assembleDebug
    adb install -r app/build/outputs/apk/debug/app-debug.apk

Os testes rodam na JVM, sem emulador, e deixam uma imagem de cada tela em `app/build/screenshots`.

## Dois registros independentes

Cada evento é gravado duas vezes, e a falha de um não afeta o outro:

1. **Diário bruto** (`journal`): só acréscimo, um arquivo por app e por mês em `files/journal/<pacote>/<ano-mês>.jsonl`. Cada linha é um JSON com os campos como o Android entregou, gravado antes de qualquer interpretação.
2. **Histórico** (`data`): SQLite com as mensagens interpretadas, que alimenta as telas.

Se o formato de um app mudar ou for lido errado, o original continua no diário. O app ainda não reconstrói o histórico a partir dele.

## Organização

| Pacote | Papel |
|---|---|
| `capture` | Recebe as notificações (`NotificationCaptureService`) e as interpreta (`NotificationParser`) |
| `journal` | Diário bruto e exportação em `.zip` |
| `data` | Banco, motivos de saída, retenção e apps ignorados |
| `export` | CSV com `;` e BOM, para o Excel em português |
| `ui` | Telas e `HistoryViewModel` |

A conversa é identificada, nesta ordem, pelo atalho do Android, pelo contato e pelo nome.

## O que cada marca quer dizer

- **Apagada pelo remetente:** o app trocou a mensagem por um texto como "Mensagem apagada".
- **Sumiu da notificação:** o app republicou a conversa sem a mensagem. É um indício, não uma prova.

## Limites

- Só guarda o que virou notificação. Conversa silenciada ou aberta na tela pode não gerar aviso.
- Imagens e áudios não são salvos.
- Música, VPN e barras de progresso ficam fora dos dois registros. Resumos de grupo ficam só no diário.
- O Android pode esconder o conteúdo de avisos com código de verificação.

## Privacidade

O app não pede permissão de internet e fica fora do backup. O banco e o diário não têm criptografia própria nem senha: contam com a proteção do aparelho. As exportações são texto puro.
