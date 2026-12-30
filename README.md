# Órbita

Cliente Android para comandos de energia e acesso remoto por uma rede Tailscale.

## Atualizações

O botão **Verificar atualizações** consulta a versão pública mais recente deste repositório, mostra a versão disponível e baixa o APK por HTTPS. O aplicativo verifica o SHA-256, o identificador do pacote, uma versão superior e a mesma assinatura do aplicativo instalado antes de abrir o instalador do Android. A instalação exige sua confirmação; não é silenciosa.

Desde a versão 1.9, a consulta usa o arquivo público `releases/latest/download/update.json`, sem a API do GitHub. O APK é buscado pelo endereço fixo da versão indicada nos metadados, para que uma nova publicação durante o download não misture arquivos de versões diferentes.

Os lançamentos contêm apenas `Orbita.apk` e `update.json`. Nenhuma credencial GitHub é necessária no aplicativo.

## Conexão pessoal

Em **Configurar conexão**, informe os endereços Tailscale do computador e do notebook intermediário. São armazenados somente no aparelho. Pareamento e servidor Windows são configurados separadamente; instalar este APK não dá acesso a qualquer computador. A distribuição pública não inclui configurações de uma instalação pessoal.

Interface clara/escura, preenchimento e ajuste da tela, zoom, tela cheia, teclado nativo e reconexão limitada. A transmissão acelerada usa H.264 e WebCodecs dentro do próprio aplicativo. O modo compatível usa noVNC 1.7.0. Sem câmera ou microfone.

## Compilar

Requer Python 3.10+, JDK 21, Android SDK plataforma 36 e build-tools 36.1.0. Defina `JAVA_HOME`, `ANDROID_HOME`, `ORBITA_KEYSTORE` e `ORBITA_KEYSTORE_PASSWORD`; a chave deve ficar fora do repositório. Execute `python build.py`. Preserve a chave original para que futuras versões possam atualizar as anteriores. O build não gera nem envia chaves ao GitHub.

As dependências Java versionadas em `android/libs` são incluídas pelo compilador e pelo D8. Suas origens e SHA-256 estão em `provenance.json`; as licenças estão em `android/assets/licenses`. As telas e ferramentas de teste locais não fazem parte do APK público.

## Licenças

Os arquivos próprios deste cliente são distribuídos sob MPL-2.0. O noVNC e os componentes incluídos mantêm seus avisos e licenças em `android/assets/novnc/`.

Java-WebSocket e SLF4J mantêm suas licenças MIT e avisos em `android/assets/licenses/`.


## Versão 1.4

Conexões e Ajustes ficam em gavetas recolhíveis. A interface principal fica à esquerda no modo paisagem. A transmissão acompanha a rotação sem reconstruir a sessão; a saída restaura a orientação anterior. Tela cheia oculta as barras do Android e oferece um botão flutuante arrastável para sair com um toque.

A conexão inicial com o intermediário tem mais tempo para estabelecer o túnel; somente a consulta inicial pode ser repetida, nunca um pedido de energia com resultado incerto. Recusas de autorização aparecem de forma explícita. Reiniciar e os demais controles de energia só ficam disponíveis após a autenticação do próprio PC. O agente Windows atualizado fornece o resultado do pedido ao sistema.

## Versão 1.5

Transmissão acelerada dentro do Órbita, com perfis de 1080p/60 FPS, 720p/60 FPS e 1080p/30 FPS. A taxa exibida durante a sessão corresponde aos quadros apresentados pelo aparelho; a taxa efetiva depende da rede e da capacidade de decodificação. Requer o componente Windows compatível com vídeo acelerado. Instalações anteriores continuam usando o modo compatível.

A imagem começa em **Ajustar**, mostrando a área de trabalho inteira. **Esticar** ocupa a área disponível sem recortar, alterando a proporção. **Ampliar** permite zoom com recorte explícito. Entrar em tela cheia preserva a opção escolhida, e o botão móvel permite sair sem perder a orientação anterior.

## Versão 1.6

A navegação foi dividida em **Computador**, **Atividade** e **Ajustes**. A tela principal mostra o estado do computador, acesso à transmissão e os botões Ligar PC e Energia. Preferências e pareamento ficam nos ajustes; as opções de exibição da transmissão ficam agrupadas em um painel.

O histórico local registra horário, etapa e resultado dos pedidos. No comando de ligar, a confirmação de envio pelo notebook aparece separada da resposta do PC. Até que o agente do PC responda, o estado continua aguardando confirmação; após 90 segundos sem resposta, o aplicativo informa que não foi possível confirmar a inicialização. O envio não é repetido automaticamente. A espera continua ao navegar pelas abas ou reabrir o aplicativo.

O histórico guarda no máximo 100 registros no armazenamento privado do Android, pode ser limpo na aba Atividade e não inclui credenciais nem endereços. Não é enviado ao GitHub. Esta versão não exige atualização do componente Windows.

## Versão 1.7

No vídeo acelerado, o cursor passa a ser apresentado localmente quando o componente Windows de captura compatível está instalado. A imagem de vídeo não contém uma segunda cópia atrasada do cursor. Em componentes anteriores, o cliente esconde o cursor local para evitar a sobreposição. Os movimentos do mouse são limitados e agrupados pela posição mais recente, sem depender do próximo desenho da imagem; pressionar e soltar botões têm envio imediato.

O cliente limita o acúmulo de trabalho de decodificação e retoma a imagem em um quadro de referência após sobrecarga. O componente de captura compatível usa saída de baixa latência e quadros de referência mais frequentes. As taxas dos perfis são metas; FPS e latência reais dependem do dispositivo e da rede.

Tablets largos usam navegação lateral, controles à esquerda e atividade recente à direita. Celulares preservam a interface compacta. **Exibição → Preencher** ocupa toda a área disponível, adaptando a proporção, e a escolha fica salva no próprio aparelho. **Ajustar** preserva a proporção do desktop. Identificar a resolução do Android não muda a resolução do Windows; resolução nativa exige um modo de desktop compatível.

## Versão 1.8

O caminho de vídeo padrão usa MediaCodec e SurfaceView. O decodificador recebe H.264 diretamente e libera os quadros imediatamente na superfície Android; o WebView apresenta os controles e trata a entrada, sem copiar cada quadro para um canvas. A seleção dá preferência ao decodificador de hardware que suporta o tamanho e a taxa solicitados, e habilita baixa latência quando o codec oferece esse recurso. O renderizador por WebView e o modo compatível permanecem disponíveis.

O perfil inicial é 1080p/60. Os perfis são escolhidos explicitamente em Ajustes ou Exibição. Os diagnósticos distinguem FPS recebidos, decodificados e renderizados na superfície, tempo de processamento e taxa de dados. As notificações de renderização do Android podem ser agrupadas ou atrasadas; esses números são aproximados e não medem a latência completa do toque à tela. O modo de decodificação identifica hardware ou software e o histórico guarda amostras periódicas, sem imagens ou dados digitados.

O capturador compatível utiliza NVENC, B-frames desativados, buffers pequenos e 10 Mbps no perfil 1080p/60. A taxa de quadros final continua dependente do Android e da rede. A validação usa padrões sintéticos: os testes do codificador alcançaram 60 FPS; o emulador não representa o desempenho dos aparelhos físicos.

Referências consultadas: [superfícies Android](https://developer.android.com/media/media3/ui/surface), [MediaCodec](https://developer.android.com/reference/android/media/MediaCodec) e [guia NVIDIA/FFmpeg](https://docs.nvidia.com/video-technologies/video-codec-sdk/13.0/ffmpeg-with-nvidia-gpu/index.html).

## Versão 1.9

Corrige o bloqueio das consultas de atualização pelo limite da API do GitHub. A consulta e o download utilizam os arquivos públicos da versão estável. Destinos HTTPS restritos, integridade, pacote, versão e assinatura continuam sendo verificados. Nenhum token do GitHub é usado ou incluído no aplicativo.

Quem já estiver com o verificador antigo bloqueado pode instalar o APK 1.9 diretamente, sobre a instalação existente, preservando o pareamento. As consultas seguintes passam a usar o novo caminho. As melhorias de transmissão da 1.8 estão incluídas.

## Versão 1.10

Corrige a deformação da imagem ao usar o painel de exibição. O painel flutua sobre o vídeo e não reduz sua área. **Ajustar** mantém toda a imagem visível com sua proporção original; **Preencher** cobre a área disponível mantendo a proporção, com possível recorte nas bordas. O esticamento não proporcional foi removido, e preferências antigas desse modo são migradas para Ajustar.

Escolher um enquadramento ou entrar em tela cheia fecha os painéis abertos. A transmissão, a decodificação nativa e as verificações de atualização permanecem iguais. Nenhuma mudança no componente Windows é necessária.


## Versão 1.11

Implementa o mockup revisado: navegação **Dispositivos**, **Ferramentas**, **Log de eventos** e **Ajustes**, com barra lateral no tablet e navegação inferior no celular. Estado, ações e conexão ficam no cartão do computador; o resumo de eventos fica logo abaixo. A ferramenta Segunda tela é apenas uma indicação de recurso futuro, marcada como Em breve.

A transmissão começa em tela cheia. O botão Órbita pode ser arrastado e abre um menu compacto com Exibição, Atalhos e Sair. Os painéis flutuam sobre a imagem. Teclado, perfis, rotação e enquadramento continuam disponíveis em Exibição; as barras do Android podem ser restauradas por esse painel.

No vídeo acelerado, **Resolução da sessão** permite ajustar temporariamente o PC à proporção do aparelho, usando somente modos enumerados de 60 Hz. Tablets usam essa opção inicialmente; celulares mantêm a resolução do PC. Exige o componente Windows compatível. O componente restaura a resolução anterior ao encerrar ou perder a sessão e recupera uma alteração pendente ao reiniciar após falha. Se o usuário mudar a resolução manualmente durante a sessão, essa escolha é preservada. A tela completa depende de um modo compatível do monitor; a resolução física do tablet pode ser superior à resolução transmitida.

Os perfis de 60 FPS usam o decodificador nativo e informam a cadência do vídeo à superfície Android. As medições continuam refletindo os quadros recebidos, decodificados e renderizados; a taxa no aparelho depende de hardware e rede. O teste com padrão gerado em 1680×1050 sustentou 60,0 FPS no codificador, sem representar uma medição no tablet físico.

O aviso após o envio do comando de ligar passa a ser: “Por favor, aguarde enquanto o computador está iniciando”. A confirmação da resposta real do PC continua separada no log.


## Versão 1.12

A transmissão pode usar uma área de trabalho real de **1920×1200 a 60 Hz** para preencher tablets 16:10 sem faixas, cortes ou deformação. O componente Windows utiliza um monitor virtual compatível quando o monitor físico não oferece essa resolução. Durante a sessão, o Windows usa a tela virtual; ao encerrar ou detectar a desconexão, a disposição anterior é restaurada. O monitor físico pode ficar sem imagem nesse período. A instalação do componente e do driver assinado exige confirmação de administrador no PC.

O aplicativo negocia explicitamente a compatibilidade com o componente Windows e informa quando ele precisa ser atualizado. O perfil Full HD não usa mais silenciosamente um modo inferior como 1680×1050 para completar a tela. Os controles mostram a resolução efetiva do vídeo. O nível H.264 acompanha o tamanho e a taxa transmitidos, permitindo 1920×1200 a 60 FPS no decodificador nativo.

O capturador compilado foi testado no PC em 1920×1200: uma amostra de 240 quadros mediu aproximadamente 59,7 FPS e confirmou a restauração do monitor físico. Essa medição local não representa a taxa efetiva no tablet ou em outra rede. O layout das demais páginas foi preservado.

## Versão 1.13

Com o componente Windows atualizado, o vídeo nativo confirma o recebimento dos quadros para limitar a fila na rede. Quando há congestionamento, os quadros antigos são descartados e a transmissão retoma no próximo quadro-chave. O decodificador também descarta sua fila ao detectar uma interrupção na sequência. O painel de exibição informa o tempo de confirmação pela rede e a fila de decodificação.

## Versão 1.14

O cursor do mouse é desenhado localmente no Android quando o capturador informa que o cursor não está incorporado ao vídeo. O ponteiro acompanha a entrada imediatamente, enquanto os comandos continuam sendo enviados ao computador. A atualização do capturador também melhora a recuperação da tela e o controle direto na resolução original do PC.

## Versão 1.15

Quando um mouse físico está conectado ao Android, o vídeo usa o ponteiro do próprio sistema. A indicação local de toque continua disponível para entradas por toque. A entrada remota e o controle de fluxo continuam funcionando com o capturador da versão 1.14.

## Versão 1.16

Resolução e FPS durante a transmissão aparecem no painel Exibição, junto às estatísticas de processamento e rede. Os avisos de conexão e erro continuam visíveis quando necessários.

## Versão 1.17

O decodificador nativo prioriza codecs de hardware que oferecem baixa latência, solicita capacidade adicional de processamento dentro dos limites anunciados pelo aparelho e reduz a espera por quadros decodificados. O painel Exibição informa o decoder utilizado e a disponibilidade do modo de baixa latência. A melhora depende do suporte do hardware.

## Versão 1.18

O aplicativo oferece H.264 e H.265 no ajuste Codec de vídeo. H.265 exige o componente Windows atualizado e um decodificador de hardware compatível com a resolução e a cadência solicitadas. A transmissão nativa indica o codec e as estatísticas para comparar a latência. H.264 permanece como padrão; H.265 é opcional.

## Versão 1.19

No vídeo acelerado, o menu Exibição oferece Toque direto e Touchpad em celulares e tablets. Os dois modos aceitam clique direito ao segurar e rolagem com dois dedos. O aplicativo tenta recuperar conexões interrompidas e oferece o botão Tentar novamente na própria tela. O capturador Windows atualizado recupera a disposição do monitor ao voltar à sessão interativa e repete a abertura da captura se o primeiro início falhar.

## Versão 1.20

O modo compatível agora oferece Toque direto, Touchpad e o atalho Enter. Se o vídeo acelerado for interrompido, o botão **Abrir tela de entrada** abre uma sessão compatível para fazer login pelo Windows. Depois de entrar, use **Exibição → Voltar ao vídeo acelerado**.

A atualização é instalada pelo próprio Órbita no Android.
