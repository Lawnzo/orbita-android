# Privacidade

- Endereços pessoais, nome do computador e credenciais de pareamento são salvos apenas no Android; o token usa Android Keystore e o backup do app é desativado.
- O cliente não envia configurações, tela, tokens ou registros ao GitHub. Somente a consulta e o download de atualizações acessam GitHub e sua CDN. Esses serviços recebem informações normais de uma conexão, como IP público e agente do cliente; nenhum identificador próprio de telemetria é adicionado.
- Não há analytics, anúncios, gravação de tela, câmera ou microfone. O acesso remoto ocorre pela rede privada configurada pelo usuário.
- O repositório não contém instaladores personalizados do servidor, configurações Tailscale, chaves privadas de assinatura, senhas, capturas ou registros de testes. A chave pública de assinatura incluída no APK é necessária para que o Android valide atualizações; não é uma credencial privada.
