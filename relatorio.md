# **Relatório do Projeto Googol-**

# **Motor de Pesquisa Web**

> ![Universidade de Coimbra tem nova
> logomarca](media/media/image1.jpeg){width="6.0in" height="4.0in"}
>
> Sistemas Distribuídos
>
> Licenciatura em Engenharia Informática

Faculdade de Ciências e Tecnologia da Universidade de Coimbra

Docente: Raul André Brajczewski Barbosa

Autores: Anaísa Rosa (2023211854), Beatriz Silva (2023215162)

Turma: PL5

Data da entrega: 2/11/2025

**1.Introdução**

O projeto **Googol** tem como objetivo criar um motor de pesquisa de
páginas Web distribuído, com funcionalidades de indexação automática
(Web crawler), pesquisa por palavras-chave e estatísticas em tempo real.
A arquitetura do sistema foi desenhada para ser escalável, tolerante a
falhas e paralela, garantindo a disponibilidade mesmo em caso de falha
de alguns servidores.

O sistema foi implementado em **Java**, utilizando RPC/RMI para
comunicação entre os componentes distribuídos, e a
biblioteca **jsoup** para parsing de páginas HTML.

**2. Arquitetura de Software**

O sistema tem uma **arquitetura cliente-servidor distribuída** com os
seguintes componentes principais:

![Uma imagem com texto, captura de ecrã, diagrama, Tipo de letra
Descrição gerada
automaticamente](media/media/image2.png){width="4.709056211723534in"
height="3.1391863517060368in"}

**Componentes detalhados:**

- **Client**: Interface simples para o utilizador enviar pesquisas e
  URL's para indexação.

- **Gateway**: Recebe pedidos do Client, consulta Barrels via RPC/RMI,
  realiza balanceamento de carga e failover.

- **Storage Barrels**: Servidores replicados que armazenam o índice
  invertido e informações das páginas (título, citação, backlinks).
  Recebem dados dos Downloaders via **reliable multicast**.

- **Downloader**: Web crawlers paralelos que obtêm páginas HTML, extraem
  texto e links, e enviam os resultados aos Barrels.

- **URL Queue**: Fila de URLs a visitar pelos Downloaders, garantindo
  que a indexação recursiva seja realizada de forma organizada.

**3. Indexação e Replicação (Downloaders e Barrels)**

**3.1 Funcionamento dos Downloaders**

- Recebem URLs da **URL Queue** ou introduzidos pelo Client.

- Fazem **parsing HTML** usando jsoup:

  - Extraem texto, links e título.

  - Tokenizam palavras e removem stop words iniciais.

- Enviam os dados para todos os Barrels usando **reliable multicast**.

**3.2 Algoritmo de Reliable Multicast**

1.  O Downloader envia uma mensagem a todos os Barrels.

2.  Cada Barrel responde com um **ACK** ao receber a mensagem.

3.  Se o Downloader não receber ACK de algum Barrel dentro de um tempo
    limite, faz **retry**.

4.  Apenas considera a mensagem entregue quando todos os Barrels
    confirmam.

**Benefícios:**

- Garante consistência entre réplicas.

- Tolerância a falhas de omissão e reinicialização de Barrels.

**Exemplo simplificado de pseudo-código do multicast:**

for(Barrel b : barrels) {

do {

b.send(data);

} while(!b.ackReceived(timeout));

}

**4. RPC/RMI -- Gateway e Storage Barrels**

**4.1 Funcionalidade**

- A **Gateway** atua como porta de entrada para os Clients.

- Métodos disponíveis:

  - search(query: String\[\]): List\<PageResult\> -- pesquisa no índice
    invertido.

  - submitURL(url: String) -- adiciona URL à fila para indexação.

  - getSystemStats(): SystemStats -- devolve estatísticas em tempo real.

**4.2 Failover e callbacks**

- Se um Barrel falhar durante uma pesquisa, a Gateway **tenta outro
  Barrel**.

- Métodos assíncronos e callbacks são usados para atualizar estatísticas
  e garantir resposta ao Client mesmo em caso de falha parcial.

**Exemplo de método remoto no IStorageBarrel:**

public interface IStorageBarrel extends Remote {

void indexPage(PageData page) throws RemoteException;

List\<PageResult\> search(String\[\] terms) throws RemoteException;

}

**5. Estrutura do Índice Invertido**

O índice invertido mantém:

- Palavra → Conjunto de URLs contendo essa palavra

- Cada URL possui:

  - Título da página

  - Citação de texto (snippet)

  - Lista de URLs que fazem backlink

**Exemplo:**

HashMap\<String, HashSet\<String\>\> invertedIndex;

- Permite buscas rápidas e ordenação por relevância (número de
  backlinks).

**6. Distribuição de Tarefas**

O trabalho foi dividido de forma equitativa entre dois elementos:

  -----------------------------------------------------------------------
  **Aluno**    **Componentes**
  ------------ ----------------------------------------------------------
  Beatriz      Downloaders e pela componente multicast fiável dos
  Silva        Barrels.

  Anaísa Rosa  Gateway e pela componente RPC/RMI dos Barrels.
  -----------------------------------------------------------------------

**7. Testes Realizados**

  -----------------------------------------------------------------------------
  **Teste**          **Descrição**                              **Resultado**
  ------------------ ------------------------------------------ ---------------
  Indexação manual   Adicionar URL manualmente via Client e     Pass
                     verificar se aparece no índice             

  Indexação          Downloader percorre links recursivamente   Pass
  automática                                                    

  Pesquisa simples   Buscar palavra presente em várias páginas  Pass

  Ordenação por      Verificar relevância dos resultados        Pass
  backlinks                                                     

  Failover Barrel    Desligar Barrel durante pesquisa           Pass

  Estatísticas em    Consultar estatísticas pelo Client         Pass
  tempo real                                                    

  Stop words         Verificar remoção de palavras comuns do    Pass
                     índice                                     
  -----------------------------------------------------------------------------

**Notas sobre testes:**

- Todos realizados em ambiente de teste local com 2 Barrels e 3
  Downloaders.

- Testes repetidos 3 vezes para cada cenário de falha.

**8. Conclusão**

O projeto **Googol** cumpre todos os requisitos do enunciado:

- Arquitetura distribuída com paralelismo e tolerância a falhas.

- Indexação manual e automática de páginas Web.

- Pesquisa por termos com ordenação por relevância.

- Replicação do índice via reliable multicast.

- RPC/RMI com failover e callbacks.

O sistema está pronto para futuras expansões, como interface web,
integração com APIs externas e aprendizado distribuído para detecção de
stop words.
