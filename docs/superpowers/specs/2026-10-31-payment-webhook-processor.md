# Payment Webhook Processor — proposta para o terceiro projeto

31/10/2026. Prioridade Java e mensageria escolhida pelo proprietário. Implementação autorizada pelo proprietário após a correção do audit do Funnel. O recorte abaixo foi aceito como base; escolhas técnicas e diferenças de implementação estão no plano e no registro de execução.

## Decisões finais da primeira implementação

A proposta abaixo preserva o desenho original. A entrega usa JDBC/Agroal/JTA explícito no lugar do ORM/Panache, em Quarkus3.39.5. Provider é fixo demo-pay na rota/schema; o corpo não aceita campo provider e eventId é chave global dentro desse único provedor. Listagens foram consolidadas em GET /api/snapshot (um snapshot SQL coerente com janelas limitadas), health em /health/live. Tentativas são inicial+três retries, quatro no total. O contrato efetivo, diferenças, garantias e limites estão em API.md, ARCHITECTURE.md e DECISIONS.md. O alvo amplo segue preservado em PROJECT_SCOPE.md/ROADMAP.md.

## Resultado pretendido

Demonstrar, em Java 21 + Quarkus, como receber eventos duplicados/atrasados sem duplicar efeitos e como preservar eventos quando o broker cai. Provedor totalmente fictício, sem dinheiro, cartões, cobranças reais, contas externas ou código de trabalho. O valor está em consistência verificável, contratos explícitos e demonstração das falhas.

## Escopo completo preservado do guia

| Grupo         | Visão completa                                                              | Primeira entrega proposta                                                                                        |
| ------------- | --------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------- |
| Assinaturas   | Clientes, planos/ciclos, criar/cancelar/trocar, descontos/juros/multa       | Clientes/planos sintéticos e uma assinatura com estados verificáveis; administração completa depois              |
| Provedor      | Gateway fictício; tokenização, cobrança e split; adaptador sandbox opcional | Simulador de eventos com contrato próprio; nenhuma captura de cartão ou chamada financeira                       |
| Entrada       | HMAC, idempotência e armazenamento bruto                                    | Completo para o contrato fictício descrito abaixo                                                                |
| Ordenação     | FIFO/partição por cliente, máquina de estados e atrasos                     | Worker único da inbox e revisão autoritativa por assinatura; não alegar paralelismo/FIFO por cliente nesta etapa |
| Saída         | Outbox, publicação, retries/backoff e DLQ                                   | Outbox real + RabbitMQ + consumidor de demonstração idempotente; falhas limitadas/reprocessamento auditado       |
| Reconciliação | Agendada, compara o provedor e corrige divergências                         | Adiada, com contrato e critérios registrados no roadmap                                                          |
| Simulação     | Duplicados, fora de ordem, indisponibilidade                                | CLI e painel mínimo para acompanhar inbox, estado, outbox e entrega                                              |

Essa é uma primeira fatia demonstrável, não a declaração de que todo o MVP amplo do guia foi concluído.

## Stack e fronteiras

Quarkus REST, Hibernate ORM/Panache, PostgreSQL/Flyway, RabbitMQ/SmallRye Reactive Messaging, JUnit/Testcontainers e Compose. Usar uma versão Quarkus suportada e extensões compatíveis, verificadas quando a implementação começar; nenhuma versão é presumida neste desenho. PostgreSQL e RabbitMQ reais nos testes. Um processo Quarkus contém API, worker da inbox, publisher e consumidor de demonstração, com serviços Java separados por responsabilidade; não criar microserviços artificiais.

Painel pequeno servido pela própria aplicação, HTML/CSS/JavaScript sem outro framework. APIs de operação e painel protegidos por HTTP Basic de demonstração, credenciais fictícias por ambiente. Rotas mutantes exigem Origin exata e JSON; webhook exige HMAC em vez da credencial de operador. Loopback por padrão. Não é autenticação pronta para produção. Simulador assina no servidor/CLI; segredo nunca aparece no navegador e não existe URL de destino arbitrária fornecida pelo usuário.

## Fluxo e consistência

1. Ingress verifica limite de corpo (64 KiB, inclusive transferência sem Content-Length), JSON e HMAC-SHA256 sobre timestamp + bytes exatos do corpo, com comparação constante e janela de cinco minutos. Relógio injetável nos testes. Segredo fictício somente no servidor.
2. Evento contém provider, eventId, customerId, subscriptionId, revision positiva, estado desejado e occurredAt. A revisão é parte do contrato do provedor fictício: snapshot autoritativo, não inferência baseada no horário de chegada. IDs desconhecidos não geram assinaturas automaticamente.
3. Inbox tem UNIQUE(provider,eventId) e SHA-256 do corpo. Mesmo evento/mesmo hash é reconhecido sem novo trabalho; mesmo ID com corpo diferente retorna conflito. Resposta 202 ocorre após commit durável; replay já persistido pode retornar 200. Se PostgreSQL falhar, responder erro recuperável, nunca confirmar algo não salvo. RabbitMQ não participa dessa transação HTTP.
4. Worker lê inbox pendente, trava a assinatura e processa estado + inbox + novo evento outbox na mesma transação. Uma revisão menor é obsoleta e não altera estado. Mesma revisão/mesmo estado é redundante, sem novo efeito. Mesma revisão com estado diferente é conflito e requer revisão; não escolher arbitrariamente. Revisão maior pode avançar o snapshot; CANCELED é terminal para aquele ID de assinatura. Exceção de negócio não é marcada como sucesso.
5. Outbox tem ID estável. Publisher só marca entrega após confirmação do broker e roteamento válido; confirmação ausente ou resultado incerto conserva o evento para repetição. Queda entre confirmação e marcação pode duplicar mensagens. Não prometer exactly-once nem transação única PostgreSQL/RabbitMQ.
6. Consumidor de demonstração grava UNIQUE(consumer,eventId) e efeito fictício na mesma transação PostgreSQL; ACK só após commit. Queda após commit/antes de ACK provoca redelivery segura. Não usar confirmação automática ao receber.
7. Tentativas recuperáveis têm contagem persistida e backoff limitado (proposta: 1, 5 e 30 segundos; depois falha terminal). Erros de consumo vão para DLQ configurada/testada. Publicação que nunca alcança o broker mantém falha terminal na outbox local — não chamar isso de DLQ RabbitMQ. Replay manual é autenticado/auditado, preserva ID e não duplica efeito. Não fazer requeue infinito.

A primeira entrega serializa processamento da inbox. Publicação entre agregados não tem garantia de ordem; eventos carregam revisão e consumidores devem ignorar versões obsoletas. Particionamento/FIFO por cliente com progresso isolado, concorrência e reordenação é uma etapa posterior que exigirá desenho e provas próprias.

## Contratos e armazenamento

Rotas propostas: POST /webhooks/demo-pay; GET /api/subscriptions; GET /api/inbox; GET /api/outbox; GET /api/deliveries; POST /api/demo/scenarios/{scenario}; POST /api/outbox/{id}/retry; GET /health. Listagens paginadas/limitadas, sem devolver segredo ou payload bruto sem necessidade. Endpoints do simulador só disponíveis com demo habilitada e autenticação de operador.

Tabelas iniciais: customers, plans, subscriptions(revision/status), webhook_events(hash/raw/status/attempts), outbox(payload/attempts/nextAttemptAt/status), processed_messages e delivery_audit. Usar valores monetários inteiros/currency se aparecerem no exemplo; não fazer cálculo de saldo/cobrança real. Payload bruto apenas fictício, limitado e com política de retenção documentada. Datas UTC e IDs estáveis em logs estruturados; nenhum segredo nos logs.

## Aceite demonstrável

- Instalação limpa com um comando Compose e seed idempotente.
- HMAC alterado, timestamp vencido, corpo grande e ID reutilizado com conteúdo diferente rejeitados.
- Duas entradas concorrentes iguais produzem uma inbox lógica, uma transição e uma outbox por efeito.
- Evento antigo após cancelamento não reativa assinatura; conflito de mesma revisão é visível.
- Broker parado: HTTP persiste, worker pode atualizar estado/outbox e nada é perdido por confirmação antecipada. Se o broker voltar antes do limite de tentativas, a entrega é retomada automaticamente; após falha terminal, um replay manual autenticado/auditado agenda novas tentativas com o mesmo ID. O teste prova ambos os caminhos e um único efeito.
- Falha após publish e falha após commit do consumidor demonstram redelivery com somente um efeito.
- Falha permanente encerra tentativas; reprocessamento auditado preserva a idempotência.
- PostgreSQL/RabbitMQ reais, APIs HTTP e browser desktop/mobile verificados; nenhuma carga ou disponibilidade numérica inventada.
- Painel mostra estado, inbox, tentativas, pendências e entrega; prints reais normal/duplicado/obsoleto/falha/recuperação, com catálogo.
- README EN com resumo PT, arquitetura, modelo/migrations, API, garantias e limites, operação, testes/CI, revisão e matriz de evolução. Histórico/artefatos revisados para exposição; backup GitHub privado.
- Ao terminar: encerrar todos os processos/serviços iniciados, preservar volumes e registrar status no HANDOFF.

## Etapas seguintes, sem perder o escopo

2. FIFO/partições por cliente com concorrência entre clientes, reconciliação agendada contra um FakePay separado e teste de reinício/atrasos.
3. CRUD de assinaturas completo, ciclos e cálculos sintéticos, contrato de tokenização/split sem dados de cartão, observabilidade e testes de carga medidos.
4. Somente após autorização específica: sandbox oficial de provedor, revisão de segurança/privacidade e eventual vitrine pública. Nenhuma mudança no perfil ou visibilidade automática.

## Continuidade

O proprietário autorizou a implementação deste recorte após corrigir o audit do Funnel. Plano e evidências estão nos documentos do projeto. Revisar a primeira entrega e o escopo futuro antes de escolher uma expansão; manter privado até autorização explícita de publicação.

Referências públicas de implementação a consultar: https://quarkus.io/guides/rabbitmq-reference, https://quarkus.io/guides/transaction, https://www.rabbitmq.com/docs/confirms. O desenho não deriva de código comercial.

## Revisão de construção

Um revisor independente leu o desenho e apontou a ambiguidade entre tentativas limitadas e promessa de recuperação automática após qualquer duração de indisponibilidade. Foi resolvida como escolha técnica deste recorte: recuperação automática somente enquanto houver tentativas; após esgotar, estado terminal visível e replay manual autenticado/auditado, preservando identidade. Não prometer entrega automática infinita. Nenhuma outra pergunta importante foi apontada nessa revisão.
