# Órbita

Seu PC, por perto. Cliente Android pessoal para energia e acesso remoto por uma rede Tailscale.

## Atualizações

O botão **Verificar atualizações** consulta a versão pública mais recente deste repositório, mostra a versão disponível e baixa o APK por HTTPS. O aplicativo verifica o SHA-256, o identificador do pacote, uma versão superior e a mesma assinatura do aplicativo instalado antes de abrir o instalador do Android. A instalação exige sua confirmação; não é silenciosa.

Os lançamentos contêm apenas `Orbita.apk` e `update.json`. Nenhuma credencial GitHub é necessária no aplicativo.

## Conexão pessoal

Em **Configurar conexão**, informe os endereços Tailscale do computador e do notebook intermediário. São armazenados somente no aparelho. Pareamento e servidor Windows são configurados separadamente; instalar este APK não dá acesso a qualquer computador. A distribuição pública não inclui configurações de uma instalação pessoal.

Interface clara/escura, preenchimento e ajuste da tela, zoom, tela cheia, teclado nativo e reconexão limitada. A transmissão acelerada usa H.264 e WebCodecs dentro do próprio aplicativo. O modo compatível usa noVNC 1.7.0. Sem câmera ou microfone.

## Compilar

Requer Python 3.10+, JDK 21, Android SDK plataforma 36 e build-tools 36.1.0. Defina `JAVA_HOME`, `ANDROID_HOME`, `ORBITA_KEYSTORE` e `ORBITA_KEYSTORE_PASSWORD`; a chave deve ficar fora do repositório. Execute `python build.py`. Preserve a chave original para que futuras versões possam atualizar as anteriores. O build não gera nem envia chaves ao GitHub.

## Licenças

Os arquivos próprios deste cliente são distribuídos sob MPL-2.0. O noVNC e os componentes incluídos mantêm seus avisos e licenças em `android/assets/novnc/`.


## Versão 1.4

Conexões e Ajustes ficam em gavetas recolhíveis. A interface principal fica à esquerda no modo paisagem. A transmissão acompanha a rotação sem reconstruir a sessão; a saída restaura a orientação anterior. Tela cheia oculta as barras do Android e oferece um botão flutuante arrastável para sair com um toque.

A conexão inicial com o intermediário tem mais tempo para estabelecer o túnel; somente a consulta inicial pode ser repetida, nunca um pedido de energia com resultado incerto. Recusas de autorização aparecem de forma explícita. Reiniciar e os demais controles de energia só ficam disponíveis após a autenticação do próprio PC. O agente Windows atualizado fornece o resultado do pedido ao sistema.

## Versão 1.5

Transmissão acelerada dentro do Órbita, com perfis de 1080p/60 FPS, 720p/60 FPS e 1080p/30 FPS. A taxa exibida durante a sessão corresponde aos quadros apresentados pelo aparelho; a taxa efetiva depende da rede e da capacidade de decodificação. Requer o componente Windows compatível com vídeo acelerado. Instalações anteriores continuam usando o modo compatível.

A imagem começa em **Ajustar**, mostrando a área de trabalho inteira. **Esticar** ocupa a área disponível sem recortar, alterando a proporção. **Ampliar** permite zoom com recorte explícito. Entrar em tela cheia preserva a opção escolhida, e o botão móvel permite sair sem perder a orientação anterior.
