# Achôu — documentação técnica v2.0

## 1. Objetivo
Vitrine pública de promoções curadas, sem checkout próprio. A aplicação informa o risco recebido do back-end e encaminha o consumidor à loja original quando existe link válido. Não coleta ofertas diretamente nem calcula reputação de vendedores. A versão inicial funciona com oito registros fictícios claramente identificados.

## 2. Executar no Windows (VS Code)
Requisitos: Node.js 20 ou superior (testado com 22.16.0), npm e navegador. Extraia o ZIP, abra a pasta `achou` no VS Code e execute no PowerShell:

```powershell
npm ci
npm run dev
```

Abra http://localhost:3000 no navegador. Para encerrar, pressione Ctrl+C. Para executar sem recarregamento do servidor, use `npm start`. Para trocar a porta: `$env:PORT = '3001'` antes de iniciar. Não é necessário instalar PostgreSQL, SQL Server ou Java para o modo demonstração.

## 3. Arquitetura e decisões
Navegador → servidor Node.js da vitrine → API Java de consultas → camada de gestão/banco SQL Server (arquitetura esperada, não verificada).

Foi escolhido HTML semântico, CSS e JavaScript modular com Node.js nativo para reduzir dependências e permitir execução imediata. Não é Next.js/React; a migração para essa stack pode ser feita posteriormente. O servidor funciona como intermediário de mesma origem e não expõe a URL do back-end ao navegador. Não existe acesso direto ao banco. A API é consultada uma vez por carregamento da página; filtragem e paginação visual são locais, adequadas a um catálogo inicial pequeno. Para produção com muitos registros, implementar busca e paginação no servidor.

| Arquivo | Responsabilidade |
|---|---|
| server.mjs | HTTP, arquivos estáticos, proxy de leitura, timeout e validação |
| public/index.html | Estrutura semântica da interface |
| public/style.css | Identidade visual e responsividade |
| public/app.js | Estado, eventos, cards, favoritos e detalhes |
| public/domain.js | Validação, descontos, filtros, ordenação e links |
| src/demo.mjs | Dados fictícios para execução independente |
| tests/domain.test.mjs | Testes unitários do domínio |
| package.json / package-lock.json | Comandos e versão reproduzível |

## 4. Identidade visual
Ameixa #5A0E5E, lima #B7FF3C, off-white #FFF8EE e coral #FF7A59. Logo SVG recriado a partir do conceito aprovado: lupa com etiqueta de desconto e percentual. Tipografia de sistema, banner vetorial e oito imagens ilustrativas geradas por IA, armazenadas em WebP. Não representam anúncios ou produtos reais de lojas. Imagens HTTPS reais podem ser fornecidas pela API.

## 5. Requisitos implementados
- RF01: listagem de ofertas e estados de carregamento, vazio e erro.
- RF02: pesquisa textual por produto, loja ou categoria, sem distinção de acentos.
- RF03: filtros combináveis por categoria, loja, tipo, risco e desconto mínimo.
- RF04: ordenação por calor, preço crescente, desconto ou atualização.
- RF05: ofertas quentes (heat >= 80, regra provisória).
- RF06: detalhes com justificativa de risco e horário de atualização.
- RF07: redirecionamento HTTPS para URL fornecida no modo integrado.
- RF08: ocultar ofertas expiradas quando expiresAt é informado.
- RF09: favoritos locais por navegador, sem cadastro.
- RF10: exibir mais resultados em lotes de 12.
- RNF01: layout responsivo, controles nativos, foco visível e rótulos acessíveis.
- RNF02: timeout de oito segundos, validação de registros e tratamento de erro sem fallback silencioso para dados falsos.

## 6. Integração com Java
O contrato abaixo é uma proposta, não o contrato confirmado do seu projeto. Configure o endereço completo do endpoint de consulta, por exemplo:

```powershell
$env:API_URL = 'http://localhost:8080/api/promocoes'
npm start
```

Para voltar ao modo demo, encerre o servidor e execute `Remove-Item Env:API_URL` antes de reiniciar. A variável é lida do ambiente do processo; não há carregamento automático de .env. O endpoint `/api/offers` da vitrine aceita GET e retorna `{ "mode": "live", "offers": [...] }`. A origem Java deve retornar um array ou objeto com `offers`. Caso o contrato real seja diferente, criar um adaptador no servidor (por exemplo, converter `precoAtual` em `price`). Autenticação da API e paginação de origem ainda não implementadas.

Exemplo de registro aceito (fictício):

```json
{
  "id": "123",
  "title": "Fone Bluetooth",
  "store": "Amazon",
  "category": "Eletrônicos",
  "type": "Desconto direto",
  "originalPrice": 399.90,
  "price": 259.90,
  "risk": "BAIXO",
  "riskReason": "Indicadores favoráveis informados pela curadoria",
  "heat": 90,
  "updatedAt": "2026-11-30T15:00:00Z",
  "expiresAt": null,
  "url": null,
  "imageUrl": null
}
```

Preços em reais (número positivo; preço original >= atual). ID estável e único; datas ISO 8601 com fuso; `expiresAt` opcional; `url` e `imageUrl` opcionais em HTTPS. `heat` recomendado entre 0 e 100. `risk` aceita BAIXO, MODERADO, ALTO ou INDETERMINADO. A justificativa deve vir da API. A vitrine não inventa reputação real nem transforma falta de informação automaticamente em fraude. O back-end deve definir critérios auditáveis de risco e validar preços originais, lojas, vendedores e URLs. O proxy rejeita respostas incompatíveis com erro 502. O filtro de HTTPS não comprova que o domínio pertence à loja: antes de produção, validar domínios permitidos no back-end e no proxy.

## 7. Testes e verificação
Execute `npm test` (10 testes de domínio) e `npm run build` (verificação sintática, sem compilador ou bundler). Na entrega: 10/10 testes passaram, verificação sintática passou, GET da página inicial e GET de /api/offers em modo demo responderam com sucesso, retornando oito ofertas. Não foi testado em navegador gráfico, dispositivos reais ou com o back-end Java/SQL Server. Validação manual recomendada: combinar filtros, salvar e recarregar favoritos, abrir detalhes, testar teclado, largura móvel, API fora do ar e ofertas expiradas.

## 8. Publicação e próximos passos
Não publicar dados fictícios como reais. Configurar API_URL em ambiente de produção, HTTPS, limites de requisições e resposta, cache, logs, monitoramento, política de privacidade e validação de domínios. Confirmar direitos de uso de imagens, preços e dados das lojas. Não versionar credenciais, .env ou node_modules. Comparação entre lojas, histórico de preços, alertas, login, afiliados e ranking de risco completo ficam para futuras versões, condicionados aos dados reais. O projeto ainda não é uma implantação de produção auditada.

## Atualização v2 — imagens e marca

- `public/images/logo.svg`: logotipo; `mark.svg`: ícone de aba; `hero.svg`: arte do banner.
- Oito arquivos WebP locais, associados pelo campo `imageUrl` em `src/demo.mjs`.
- Para trocar uma foto, substitua o WebP correspondente mantendo o nome, ou use uma URL HTTPS em `imageUrl`. Para novo arquivo local, use `/images/nome.webp` (letras minúsculas, números e hífen).
- O servidor entrega SVG e WebP locais; links de compra continuam restritos a HTTPS e indisponíveis em demo.
- O front-end retorna ao ícone vetorial se a imagem falhar.
- Não é necessário baixar imagens nem instalar dependências externas.
