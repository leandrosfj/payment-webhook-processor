# Estado — Payment Webhook Processor

**Fechamento verificado em 01/11/2026. Primeira fatia entregue para revisão do proprietário.** O projeto permanece privado: https://github.com/leandrosfj/payment-webhook-processor, branch `feat/first-delivery`.

## O que está pronto

Java 21/Quarkus 3.39.5, PostgreSQL 16/Flyway, RabbitMQ 4.1, JDBC/JTA e SmallRye. Recorte independente e sintético: HMAC sobre bytes, inbox durável/idempotente, revisões de assinatura, estado/inbox/outbox em uma transação, publicação com confirmação e roteamento, consumidor com unicidade e ACK após commit, DLQ e reenvio auditado com o mesmo ID. Não há dinheiro, cartão ou provedor real.

Painel autenticado desktop/celular, simulador assinado no servidor, cenários normal/duplicado/obsoleto/conflito/rota ausente e recuperação real. A confirmação de publicação e o efeito registrado são mostrados separadamente. Há ação de replay também para SENT sem efeito visível; o servidor confere novamente se a ação continua elegível.

## Evidências concluídas

- 20 testes Java passam (3 contratos,17 integração com PostgreSQL/RabbitMQ reais), zero falhas/erros.
- 4 testes de navegador passam em desktop/celular;14 PNGs originais recapturados e inspecionados. Catálogo em docs/screenshots/README.md.
- Smoke HTTP com banco e broker realmente desligados passou e restaurou ambos. O banco indisponível não gera falso202; broker indisponível conserva a pendência.
- Node audit: zero alertas para a árvore de ferramentas Node; não representa scan Maven/OS.
- Revisão independente final sem bloqueadores após correções de JSON/UTF-8/null, headers HTML e replay no painel, com regressões reais.
- CI hospedado completo aprovado: https://github.com/leandrosfj/payment-webhook-processor/actions/runs/41269671710, snapshot de código `f508d39`. Commits posteriores de fechamento alteram apenas documentação.
- Histórico completo, todos os arquivos/blobs e14 PNGs comparados com o GitHub. Visibilidade privada confirmada. Verificação detalhada e nota privada de procedência/exposição ficam fora do Git, na pasta de planejamento do portfólio.

README EN/PT, API, arquitetura/modelo, operação/recuperação, decisões, testes, segurança, revisão, escopo e roadmap estão documentados. docs/TESTING.md registra condições e limites; não há alegação de carga, exactly-once, produção ou certificação.

## Serviços e retomada

Todos os serviços deste projeto foram encerrados. Não há processo local nem listener na3002. Os volumes PostgreSQL/RabbitMQ foram preservados. Link Tracker e Funnel também foram conferidos privados e parados, com volumes preservados. O audit do Funnel foi corrigido antes desta implementação e seu CI passou.

Para revisar a interface deliberadamente: `docker compose up --build -d --wait`; abrir http://localhost:3002 com `operator / DemoEvents2026!` (fixtures públicas fictícias). Ao terminar, `docker compose down` preserva os volumes. Consulte docs/OPERATIONS.md para configuração, recuperação e backup.

## Próximo passo

Revisão manual do proprietário. Manter privado até autorização explícita de publicação. Preservar escopo completo, imagens reais e documentação. A fatia usa uma instância/worker serial; FIFO concorrente por cliente, reconciliação, administração completa e gateway separado permanecem no roadmap. Não ampliar automaticamente para essas fases nem alterar perfil/pins/visibilidade.
