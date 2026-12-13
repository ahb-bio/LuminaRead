# Leitor imersivo • versão 0.6

## Como ler

1. Toque em **Perfil → Abrir arquivo** para escolher um livro sem DRM ou em **Ler** num cartão da biblioteca. O leitor baixa uma cópia se necessário. No modo local, o original permanece no lugar.
2. Deslize para os lados ou toque nas laterais para virar páginas. Volume − avança uma página e volume + volta uma página quando o leitor está em primeiro plano sem o menu de ajustes. O centro alterna os controles. No PDF, toque nas bordas para trocar de página, use pinça ou toque duplo para ampliar e arraste para explorar.
3. Toque no centro para mostrar ou ocultar os controles. Arraste a barra para navegar. Nos livros de texto, use **Capítulos** para ir direto a uma seção.
4. Em **Aa**, selecione o tema e, para texto, justificação do texto, família tipográfica, corpo de 12 a 32 sp, entrelinhas de 1,2 a 2,0 e margens. Os ajustes ficam no aparelho. As fontes Inter, JetBrains Mono e Merriweather estão incorporadas com as respectivas licenças em app/src/main/res/raw.
5. Volte à biblioteca. A posição é salva a cada 30 segundos de uso, ao pausar e ao sair. O tempo soma os períodos com o leitor em primeiro plano, inclusive se a pessoa ficar sem interagir. A sincronização tenta enviar as alterações ao pausar e sair. Pendências ficam no Room para a próxima sincronização.

## Como funciona

O módulo reader pagina o texto com StaticLayout e HorizontalPager. A posição registra o bloco e o caractere no início da página. Ao alterar a fonte ou a tela, o leitor recalcula as páginas e procura o trecho salvo. Posições antigas em pixels são convertidas por aproximação. Livros importados usam um identificador SHA-256 e os do Drive usam o ID do arquivo. As duas origens possuem históricos separados. A sincronização envia os dados de progresso. Para ler um arquivo local em outro dispositivo, importe a mesma cópia nele.

| Formato | Tratamento |
| --- | --- |
| EPUB | container.xml, manifesto OPF e ordem do spine. Lê XHTML, títulos e imagens locais. |
| MOBI | Índice de registros PalmDB, texto simples, PalmDOC ou HUFF/CDIC, títulos, quebras de página e imagens por referência. |
| AZW3 | Leitura básica dos fluxos HTML KF8 e imagens kindle:embed. A reconstrução dos índices de fragmentos e esqueletos KF8 não está implementada. Pode haver trechos fora de ordem ou repetidos. |
| FB2 e TXT | Seções e imagens Base64 no FB2. Reconhecimento de títulos comuns e texto UTF-8, UTF-16 com BOM ou Windows-1252 no TXT. |
| PDF | PdfRenderer por página com ampliação e inversão nos temas escuros. A resolução do bitmap é limitada a 2400 pixels no maior lado. |

A apresentação prioriza texto fluido. A lista de capítulos é inferida pelos títulos, quebras e documentos, podendo diferir do sumário original. O leitor não reproduz CSS editorial, links, notas interativas, tabelas complexas, formatação inline completa ou layout fixo de EPUB. Imagens dependem dos formatos aceitos pelo decodificador. Arquivos com criptografia ou DRM não são suportados. Limites do parser incluem 24 MiB de texto descompactado, 8 MiB por documento do EPUB e 12 MiB por imagem em EPUB/MOBI. O texto é analisado em memória. Os arquivos importados ficam acessíveis às contas do aparelho, com progresso separado. Uma conta Google pode sincronizar também o progresso dos arquivos importados.

## Verificação

Execute os testes com ./gradlew.bat :app:testDebugUnitTest :app:assembleDebug. Os testes em ReaderTest.kt criam amostras locais sem baixar livros. Para verificar a interface em Android, abra um livro longo, altere os quatro temas, teste fonte e margens, vá a outro capítulo, bloqueie e desbloqueie o aparelho, saia e reabra. Confira também a navegação e o zoom em PDF e a sincronização em dois aparelhos com a mesma conta.



