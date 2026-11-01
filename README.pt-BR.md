# Webhook Ledger — visão geral

MVP de portfólio em Java e mensageria: recebe eventos assinados de uma assinatura fictícia, persiste uma inbox, aplica revisões em uma transação com a outbox, publica no RabbitMQ e registra o efeito do consumidor antes do ACK.

O repositório deve permanecer **privado até a revisão e autorização do proprietário**. Não há cobrança, cartão, saldo, gateway real ou material de projeto comercial nesta demonstração.

## Revisão rápida

```sh
docker compose up --build -d --wait
```

Abra <http://localhost:3002> com **operator / DemoEvents2026!**. São dados públicos de demonstração. O navegador apresenta a autenticação HTTP Basic.

- **Healthy delivery:** acompanha recebimento, decisão, publicação e efeito registrado.
- **Duplicate replay:** mesmo corpo e identificador; respostas 202 e 200, um único efeito.
- **Delayed older event:** a revisão antiga fica OBSOLETE e não substitui o estado mais novo.
- **Revision conflict:** a mesma revisão com estado diferente exige análise e fica CONFLICT.
- **Unroutable delivery:** rota realmente ausente no broker; após quatro tentativas aparece DEAD. Restaure a rota e reenvie pelo botão, mantendo o mesmo identificador.

A confirmação do broker e o efeito no consumidor são evidências diferentes. Se uma publicação estiver confirmada sem efeito visível, o painel permite solicitar um reenvio auditado; o servidor rejeita a ação se o efeito já existir. Redelivery pode ocorrer. A combinação de identificador estável, unicidade e transação evita efeitos duplicados neste consumidor.

Ao terminar:

```sh
docker compose down
```

Os volumes são preservados. A porta só é exposta no próprio computador. Para outra porta, ajuste também PUBLIC_ORIGIN conforme o [guia de operação](docs/OPERATIONS.md).

## O que foi preservado para evolução

O [escopo completo](docs/PROJECT_SCOPE.md) e o [roadmap](docs/ROADMAP.md) mantêm administração, ciclos, exemplos financeiros sintéticos, gateway FakePay separado, reconciliação e processamento por cliente com concorrência. A primeira entrega usa uma instância e um worker serial; não representa todo esse produto.

A documentação em inglês cobre [API](docs/API.md), [arquitetura/modelo](docs/ARCHITECTURE.md), [decisões](docs/DECISIONS.md), [segurança](docs/SECURITY.md), [operação](docs/OPERATIONS.md), [testes](docs/TESTING.md) e [revisão](docs/REVIEW.md). O [catálogo de imagens](docs/screenshots/README.md) contém 14 PNGs reais, desktop e celular, reutilizáveis no portfólio. O [HANDOFF](HANDOFF.md) registra o estado para retomada.

Antes de tornar público, revise código, textos, imagens e licença. A demonstração expõe padrões gerais de engenharia; regras comerciais, métricas, dados e diferenciais de projetos profissionais devem continuar fora deste repositório.
