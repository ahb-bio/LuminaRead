# Lumina Read

Leitor Android em português com biblioteca do Google Drive, leitura offline e sincronização de progresso pelo Firebase.

**[Baixar o APK para Android](https://github.com/ahb-bio/LuminaRead/releases/latest/download/LuminaRead-0.6.apk)** · [Todas as versões](https://github.com/ahb-bio/LuminaRead/releases) · [Guia do leitor](LEITOR.md) · [Configuração da nuvem](NUVEM.md)

Entre no GitHub com uma conta que tenha acesso a este repositório privado. No Android 8 ou superior, abra o APK e instale a atualização sobre a versão anterior para manter os dados. A versão 0.6 é uma compilação de teste assinada, com os serviços Google configurados. Para sincronizar a leitura, use **Perfil → Entrar com Google** em cada dispositivo.

Para compilar no Android Studio, abra a raiz deste repositório. O código-fonte não inclui chaves privadas, local.properties ou google-services.json.

## Atualização 0.6

O APK pode atualizar a versão 0.5 por cima da instalação atual. Ao tocar em Biblioteca, a grade volta ao início sem apagar a busca nem os filtros. O botão de diminuir volume vira a página para frente e o de aumentar volta uma página, inclusive no PDF. Fora da leitura as teclas continuam ajustando o volume.

O app baixa o livro pelo link público do Drive, verifica o tamanho conhecido e o formato antes de marcar o livro como offline. Em caso de erro, atualize o catálogo e confira a permissão de download. A listagem e a sincronização continuam usando as configurações do projeto.

Cada item tem uma capa tipográfica local. Miniaturas disponíveis, imagens internas e resultados dos catálogos podem substituí-la conforme a grade fica visível. A disponibilidade das imagens originais depende da conexão, das permissões, das cotas e da edição.

## Navegação

- **Biblioteca** oferece pesquisa por título, autor e formato sem diferenciar acentos. O carrossel abre o livro no último ponto salvo. Toque em uma capa para ver detalhes e escolher Ler, Baixar ou Remover do aparelho. A grade tem no mínimo quatro colunas. Use Filtros para escolher a inicial do título ou pesquisar e selecionar um autor. # agrupa títulos iniciados por números. Pressione uma capa e segure para adicionar ou remover um favorito em Para ler. A lista é local, separada por conta e independente do progresso.
- **Métricas** mostra o tempo acumulado da conta e a distribuição dos livros do catálogo atual por status. A média considera sete dias, inclusive dias sem leitura. As barras, a sequência e os totais mensal e anual usam a tabela local Daily da versão 0.3. Cada fechamento de intervalo atribui o tempo ao dia local em que ele termina. A sequência conta dias seguidos com tempo positivo até hoje ou ontem. Cada livro concluído conta uma vez em cada período. Alterar o status para Concluído também registra a conclusão. O histórico diário não é enviado ao Firebase.
- **Perfil** mostra a identidade Google quando configurada e permite entrar, trocar de conta, sair, sincronizar e escolher o tema. O Perfil reúne Abrir arquivo e os temas Sistema, Claro e Escuro. O leitor utiliza sua própria paleta. O cache de downloads é compartilhado no aparelho. A limpeza pede confirmação e preserva as importações locais.
- **Convidado** permite usar as três abas sem conexão e sem login. O login Google aparece após importar o arquivo de configuração do Firebase no Perfil ou incluí-lo na compilação. Com a chave, o catálogo usa a API v3. Sem chave, usa a página pública do Drive.

## Configuração opcional para compilar com as credenciais em cinco passos

1. **Prepare o Android Studio.** Instale SDK Platform 36, Build Tools 35.0.0 e selecione JDK 17 para o Gradle. Na raiz, execute `./gradlew.bat signingReport` no PowerShell. Copie SHA-1 e SHA-256 da variante debug. Para distribuição, cadastre também os certificados da versão assinada.
2. **Crie a chave.** No [Google Cloud](https://console.cloud.google.com/apis/library), selecione um projeto, ative Google Drive API e Books API. Em [Credenciais](https://console.cloud.google.com/apis/credentials), crie uma chave restrita a essas duas APIs e a aplicativos Android com pacote `br.com.luminaread` e SHA-1. Acrescente `LUMINA_API_KEY=` seguido da chave sem aspas ao local.properties da raiz, preservando sdk.dir. A chave fica no APK e pode ser extraída. Restrinja as cotas e não publique os arquivos de configuração.
3. **Confira o acervo.** Abra a [pasta fixa](https://drive.google.com/drive/folders/1_hOJCK5g08T98cSPbQDyM4e6w9d_S-q2) em janela anônima. Somente arquivos públicos e baixáveis, acessíveis por chave, funcionam nesta versão. A conta Firebase não concede OAuth do Drive. Pastas privadas, compartilhamento individual ou links que exigem resourceKey precisam de integração adicional. Não torne conteúdo privado público para testar.
4. **Habilite o Firebase.** No [console](https://console.firebase.google.com/), adicione Firebase ao projeto, mantenha o plano Spark e registre um app Android com o mesmo pacote e as impressões digitais. Em Authentication → Método de login, habilite Google e defina o e-mail de suporte. Baixe a configuração atualizada com o cliente OAuth Web e salve em `app/google-services.json`. Sincronize o Gradle novamente.
5. **Proteja e teste.** Crie o banco Cloud Firestore padrão em modo produção, escolha a região e publique o conteúdo de [firestore.rules](firestore.rules) na aba Regras de um banco dedicado. Se já houver outros dados, integre as regras sem sobrescrever as existentes. Execute `./gradlew.bat testDebugUnitTest assembleDebug` e use Run em Android 8 ou superior com Google Play Services. Atualize a lista, baixe um livro, reabra sem rede e remova a cópia. Teste o login e a troca de conta.

## Organização

Em app/src/main/java/br/com/luminaread ficam **domain** (nomes e formatos), **data** (Drive, Room, capas e contas), **di** (instâncias e WorkManager), **ui** (Biblioteca, Métricas, Perfil e navegação) e **reader** (parsers, renderização, controles e progresso). As versões estão em gradle/libs.versions.toml.

- O catálogo pressupõe nomes como “Título - Autor.epub”. Sem separador, o autor fica vazio. A consulta percorre pastas reais, sem seguir atalhos. As cópias em filesDir/books são compartilhadas pelas contas do aparelho. Uma cópia já baixada não é atualizada automaticamente.
- Capas usam página inicial do PDF ou imagem com “cover” no nome em EPUB, depois thumbnail do Drive quando disponível, Google Books, Open Library e gradiente. A busca envia título e autor ao Google Books e à Open Library, guarda o resultado por sete dias e usa Coil para as imagens. Resolução e correspondência dependem do catálogo. Outras extrações internas ficam para o leitor.
- Para salvar programaticamente, chame `accounts.record(Progress(accounts.uid, book.id, 25.0, "pagina:12", "Lendo", 180L, System.currentTimeMillis()))` e depois `accounts.sync()` em uma corrotina. Capture o UID ao abrir o livro. O tempo é cumulativo em segundos. Vence o registro com acesso mais recente em milissegundos, portanto mantenha os relógios alinhados. O convidado permanece local. O carrossel exibe livros em andamento, e o painel de detalhes mostra o progresso recebido.
- Para testar isolamento, crie pelo console um documento em users/UID/progress/ID_DO_ARQUIVO com os campos percent (25), position ("pagina:12"), status ("Lendo"), seconds (180) e accessed (inteiro em ms). Atualize na conta correspondente e depois em outra. Só a primeira deve mostrar o percentual.
- Cada atualização autenticada lê a coleção de progresso do usuário. O trabalho periódico é solicitado a cada 12 horas com rede. Acompanhe cotas gratuitas. Não há obrigação de habilitar faturamento no código.

Referências oficiais de [listagem no Drive](https://developers.google.com/workspace/drive/api/reference/rest/v3/files/list), [Books](https://developers.google.com/books/docs/v1/using) e [login Google com Firebase](https://firebase.google.com/docs/auth/android/google-signin).







