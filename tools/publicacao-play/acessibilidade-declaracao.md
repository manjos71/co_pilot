# Justificativa do serviço de acessibilidade (formulário do Play Console)

**Uso principal:** o app lê o texto de ofertas de corrida exibidas na tela (valor, distância, tempo, endereços) para apresentar uma tarja de semáforo ao motorista e calcular custo e R$/h. Não executa cliques nem envia comandos ao aplicativo de corridas.

**Por que o serviço de acessibilidade é necessário:** as plataformas de corrida não oferecem API pública de ofertas. A leitura de texto da tela é o único meio para exibir a análise em tempo real.

**Controle do usuário:** a leitura só começa quando o motorista liga o serviço nas configurações de acessibilidade do Android e ativa a leitura no app. Há aviso na tela inicial e na tela de configuração.

**Dados:** o texto lido é processado no aparelho e não é enviado a servidores do Amigão.

**Risco reconhecido:** a política do Google Play limita o uso do serviço de acessibilidade a funções de acessibilidade. Esta justificativa pode ser rejeitada. Se for, a alternativa é uma versão da loja sem leitura de tela (análise por print da galeria e entrada manual), que mantém o restante do app.
