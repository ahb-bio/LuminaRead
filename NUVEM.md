# Lumina Read 0.5 • configuração da nuvem

## APK 0.6 entregue

O APK vem vinculado ao projeto [Lumina Read no Firebase](https://console.firebase.google.com/project/lumina-read-730e7/overview), no plano Spark, com Firestore Standard em São Paulo e login Google ativado. A chave do catálogo permite apenas Drive API e Books API com a assinatura Android indicada abaixo. Não é preciso importar configurações nem adicionar uma chave no aparelho.

Abra a Biblioteca com internet e aguarde a primeira indexação. Se a tela ficar temporariamente vazia, espere a barra superior terminar. A consulta pela API inclui todas as subpastas e salva o índice em uma transação. O catálogo tem mais de 11 mil livros. As próximas consultas preservam a lista anterior até terminar e só gravam os registros alterados. Para a transferência do livro, o app usa o link público de download autorizado do Drive. Toque na capa para ler ou baixar. Use Perfil → Entrar com Google antes de iniciar uma leitura que queira sincronizar. Ao sair do leitor o app salva a posição e tenta enviá-la ao Firestore. Se faltar conexão, abra o aplicativo novamente com internet ou escolha Sincronizar progresso. As leituras como convidado não migram automaticamente para a conta.

As regras restringem os documentos de progresso ao UID autenticado. Cada pessoa precisa usar sua própria conta. Não compartilhe o arquivo APK com pessoas que não sejam de confiança. É uma compilação de teste e a chave Android usa controles de aplicativo e de API, sem garantia contra abuso. Acompanhe o uso das cotas gratuitas no console. O endereço de suporte OAuth corresponde à conta responsável pelo projeto.

## Funcionamento alternativo para compilações sem credenciais

O APK consulta a [pasta do Drive](https://drive.google.com/drive/folders/1_hOJCK5g08T98cSPbQDyM4e6w9d_S-q2) ao iniciar, ao puxar a grade e pelo trabalho periódico. Na primeira carga os livros aparecem em lotes. Os downloads só começam ao escolher Ler ou Baixar. O índice público depende da estrutura HTML do Drive, pode omitir arquivos, não contém tamanhos confiáveis nem miniaturas oficiais e pode mudar. Um download que exija login, confirmação do Drive ou esteja acima da cota pode falhar. A atualização incompleta mantém o catálogo anterior.

Ao exibir um livro da nuvem, o app prioriza uma imagem local e a miniatura da API. Para MOBI e AZW3 visíveis sem miniatura, consulta apenas intervalos de bytes do cabeçalho e de imagens candidatas no Drive. O cache de imagens é limitado a aproximadamente 96 MiB e não marca o livro como baixado. Quando a capa não está indicada, a primeira imagem vertical pode ser uma ilustração. Se não houver imagem, o título e o autor são enviados ao Google Books e, se necessário, à Open Library. Pode haver resultados ausentes ou incorretos. Arquivos importados pelo seletor local não geram essas buscas. Após erro de cota, a pesquisa no Google Books faz pausa de 15 minutos. A capa tipográfica é usada se nenhuma fonte encontrar imagem.

## Somente para novas instalações de desenvolvimento sem configuração

1. Entre no [console do Firebase](https://console.firebase.google.com/). Conclua a verificação em duas etapas exigida pelo Google. Crie ou use um projeto exclusivo do Lumina Read no plano gratuito Spark. Registre o aplicativo Android com pacote **br.com.luminaread** e as impressões deste APK indicadas abaixo.
2. Em Authentication, habilite Google, selecione o e-mail de suporte e salve. Baixe a configuração Android atualizada nas configurações do projeto. Ela deve conter o cliente OAuth da Web. Use o arquivo **google-services.json**, nunca uma chave privada de conta de serviço.
3. Crie o Cloud Firestore padrão em modo produção e selecione a região adequada. Publique [firestore.rules](firestore.rules) no banco dedicado. Evite substituir regras em um projeto já usado por outros sistemas.
4. Em cada aparelho, abra Perfil → Importar google-services.json, escolha o arquivo do mesmo projeto, confira o identificador, vincule e toque em Entrar com Google. Use a mesma conta nos dois dispositivos para retomar a leitura. A vinculação é persistente nesta instalação. O modo convidado permanece separado. Não compartilhe senha nem código de verificação.
5. Para usar as APIs oficiais com as cotas do seu projeto, ative Google Drive API e Books API no [Google Cloud](https://console.cloud.google.com/apis/library). Em [Credenciais](https://console.cloud.google.com/apis/credentials), crie uma chave restrita às duas APIs, ao pacote e ao SHA-1. No Perfil, toque em Adicionar chave de API, salve e atualize a biblioteca. Se uma chave inválida impedir a listagem, salve o campo vazio para voltar à configuração original. A chave do Firebase tem outra finalidade.

### Certificado de depuração do APK entregue

- SHA-1 — 21:C8:5A:CA:94:7A:E7:6C:23:65:0E:78:07:82:39:15:73:68:BC:44
- SHA-256 — DB:AE:C6:C8:D3:2C:CC:30:C2:34:D5:09:3E:20:33:EC:1B:80:EB:6F:7D:60:4D:DC:A1:5D:46:73:4E:12:39:22

Se compilar o projeto em outro computador, execute ./gradlew.bat signingReport e registre os certificados correspondentes. Para distribuição pública, use uma chave de lançamento própria. A chave privada de assinatura não faz parte do ZIP.

## Teste de sincronização

Leia um livro no primeiro aparelho, feche o leitor e aguarde a conexão. No segundo aparelho, verifique Continuar lendo e abra o mesmo livro. A biblioteca recebe alterações automaticamente enquanto conectada. Um leitor já aberto não muda de posição sozinho. Para arquivos locais, é necessário importar a mesma cópia em cada aparelho. O progresso, posição, status, tempo acumulado e acesso são vinculados à conta. Cada aparelho mantém seus próprios downloads e histórico diário. Conflitos são resolvidos pela data mais recente do aparelho, portanto mantenha os relógios automáticos.

Referências de [login Google no Android](https://firebase.google.com/docs/auth/android/google-signin) e [consulta ao Google Books](https://developers.google.com/books/docs/v1/using).



