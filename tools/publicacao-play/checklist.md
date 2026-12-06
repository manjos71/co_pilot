# Checklist de publicação (teste fechado)

1. [ ] Conta de desenvolvedor no Play Console (taxa única; é preciso verificar identidade). Contas pessoais novas precisam de teste fechado com 12 testadores por 14 dias antes de publicar em produção. Confirme no Console.
2. [ ] Criar o app com o nome da ficha e pacote `ai.gcodeflow.copilot`.
3. [ ] Publicar a política de privacidade em um endereço público (ex.: página simples ou GitHub Pages) e colar o link.
4. [ ] Preencher a declaração de Segurança dos Dados (use política-privacidade.md).
5. [ ] Enviar o formulário de acessibilidade com acessibilidade-declaracao.md. Gravar um vídeo curto mostrando a leitura da oferta e o aviso na tela.
6. [ ] Classificação de conteúdo e público-alvo (18+).
7. [ ] Criar uma faixa de **Teste fechado**, subir `app-release.aab` (versão 1.5.1 / código 121) e adicionar os e-mails dos testadores.
8. [ ] Capturas de tela da tela de Histórico, Tarja e Configurações (use as capturas dos aparelhos, com dados fictícios).
9. [ ] Antes de convidar testadores: guardar `android/key.properties` e `android/app/upload-keystore.jks` em local seguro (sem eles não dá para atualizar o app na loja).

**Atenção:** o app na loja é assinado com outra chave. Não instale a versão da loja por cima da versão de desenvolvimento nos seus aparelhos: o Android recusa a troca e a reinstalação apaga o histórico. Seus aparelhos continuam com `flutter build apk --profile`; os testadores usam a loja em aparelhos próprios.
