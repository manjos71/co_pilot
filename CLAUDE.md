# Amigão (co_pilot)

App Flutter + serviço de Acessibilidade em Kotlin que lê ofertas do Uber, 99 e inDrive e mostra a tarja
(semáforo de corrida) por cima do app. Pacote `ai.gcodeflow.copilot`, preferências nativas `copilot`.

## Restrições do projeto (não negociáveis)

- **Nunca** usar `am force-stop` no app: desliga o serviço de Acessibilidade nos aparelhos.
- Não mudar o pacote `ai.gcodeflow.copilot` nem o nome das preferências `copilot`.
- A cada build instalado: subir `version` no `pubspec.yaml` e adicionar o item em "O Que Há de Novo"
  (`lib/screens/home_screen.dart`).
- Instalar sempre o `app-profile.apk` (`flutter build apk --profile`); release debuggable quebra o app.
- Usar o adb do SDK (`~/Android/Sdk/platform-tools/adb`); reconectar com `./adb-reconnect.sh`.
- Não alterar dados do histórico do usuário sem consentimento.
- Commit só quando pedido.
- Sincronização entre aparelhos é **automática e em tempo real**, sem botão. Todo histórico grava por
  `Store.saveHistory` (com carimbo), que dispara `HistoryPush` (só os cards alterados); o que vem do outro
  aparelho grava **sem** carimbo, para não voltar em eco. Não criar gravação de histórico por fora disso.

## Comandos

- Testes Flutter: `flutter test` · análise: `flutter analyze` (só avisos `info` são aceitos).
- Testes Kotlin: `cd android && ./gradlew -q :app:testDebugUnitTest`.
- Prévia das telas (golden): `flutter test --run-skipped -t preview test/design/` → `test/design/out/*.png`.

## Arquitetura de navegação

Barra de abas fixa no rodapé com **no máximo 5 destinos**, cada um um *hub* de um domínio:

| Aba | Domínio | Subfunções (segmentos no topo) |
|---|---|---|
| Início | Painel do dia em grade de cartões (Bento) | — |
| Corridas | Histórico | filtros em gaveta |
| Semáforo | Regras da tarja | Parâmetros \| Áreas de risco |
| Assistente | IA | Chat \| Relatório |
| Ajustes | Configurações agrupadas, com busca | subpáginas por grupo |

Função nova entra **dentro** de um hub existente (segmento, linha de Ajustes ou gaveta), nunca como aba nova.

## Regras estritas de UI mobile

### 1. Alvos de toque
- Todo elemento tocável tem **no mínimo 44 × 44 px lógicos** (48 no Android é o preferido). Ícones pequenos
  ganham área com `padding`/`constraints`, nunca encolhem o alvo.
- No mínimo **8 px** entre alvos vizinhos.
- Não reduzir `materialTapTargetSize` nem usar `VisualDensity.compact` em botões.

### 2. Profundidade máxima: 3 níveis
1. **Aba** (raiz do hub).
2. **Subpágina ou gaveta inferior** (ex.: Ajustes → Dados).
3. **Confirmação ou edição pontual** (ex.: "Restaurar histórico?").

- Proibido gaveta dentro de gaveta (`showAppSheet` acusa isso em modo debug) e pop-up aberto de dentro de gaveta.
- Toda função fica a **no máximo 3 toques** a partir da aba, ou é alcançável pela busca de Ajustes.
- A barra de abas só some no mapa em tela cheia.

### 3. Estados obrigatórios: carregando, vazio e erro
Toda tela, lista ou cartão que carrega dados trata os três estados com os widgets de
`lib/widgets/ui_states.dart`, nunca com `CircularProgressIndicator` ou `Text` soltos:

- **Carregando**: `LoadingState` (só aparece depois de 300 ms, para não piscar). Em botões em ação, o
  indicador fica dentro do próprio botão, que fica desabilitado.
- **Vazio**: `EmptyState` com ícone, título curto, frase explicando e, se existir, **a ação que resolve**
  ("Limpar filtros", "Adicionar corrida"). Em cartões e gavetas use `compact: true`.
- **Erro**: `ErrorState` com mensagem humana, "Tentar de novo" (`onRetry`) e o detalhe técnico recolhido.
  Atualização em segundo plano que falhar depois da primeira carga **mantém** os dados na tela.
- `StateView` escolhe o estado (erro > carregando > vazio > conteúdo) com transição suave.
- Falha de ação pontual (salvar, enviar) vai em `SnackBar`, não em tela de erro.

### 4. Progressive Disclosure
- **Gaveta inferior** (`showAppSheet` / `showActionSheet` de `lib/widgets/app_sheet.dart`) para: filtros,
  formulários curtos, menus de ação, seletores e confirmações. Ação principal no `footer` fixo da gaveta.
- `AlertDialog` centralizado só para alerta destrutivo de uma linha.
- **Filtros**: botão "Filtros" no cabeçalho abre a grade Bento (`FilterGrid`, com contador por categoria) na
  gaveta no celular e em painel suspenso (`MenuAnchor` + `FrostedGlass`) em tela com 600 px ou mais. Escolha
  exclusiva de aplicativo fica nas abas deslizantes com logo (`PlatformTabs`), na mesma fileira, à direita.
- **Segmentos no topo** (`SegmentedButton`) para subfunções da mesma aba e escolhas de 2 a 5 opções exclusivas.
- **Formulário longo** (mais de ~6 campos ou com seções) vira subpágina (nível 2), não cartão aberto na lista.
- **Ações contextuais**: ações por item (editar, excluir, marcar) aparecem no toque longo ou ao deslizar.
  Cada card mostra no máximo **1 ação principal** visível.
- Dicas e explicações aparecem uma vez (ou atrás de um ícone de ajuda), não como faixa fixa.
- Botão "Salvar" de tela só aparece (fixo no rodapé) quando há alteração pendente.

### 5. Visual e movimento (tokens de `lib/theme.dart`)
- Só usar os tokens: cores `Neon.*`, raios `Radii.*` (squircle via `Radii.shape`), superfícies `Glass.*`,
  movimento `Motion.*`, texto `AppText.*` (fonte Inter). Nada de cor, raio ou duração soltos.
- Raios concêntricos: elemento interno usa `Radii.inner(raioExterno, padding)`.
- Toda superfície tocável customizada usa `Pressable` (mola, escala 0,97, vibração leve).
- `Motion.curve` (mola com overshoot) só para posição e escala; decoração, cor e sombra usam `Motion.ease`
  (overshoot gera blur negativo e quebra o app).
- Desfoque real (`FrostedGlass`/`BackdropFilter`) só em camada única (barra de abas, barra de digitação, painel suspenso de filtros);
  cartões de lista usam `Glass.card()` simulado, por desempenho no tablet.
- Títulos e botões em frase normal, sem CAIXA ALTA. Título de tela com `LargeTitle`, seção com `SectionTitle`.
- Testar nos temas Escuro e Claro e em telas estreitas (320 × 640) sem overflow.
