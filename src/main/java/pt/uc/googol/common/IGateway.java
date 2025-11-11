// java
package pt.uc.googol.common;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;
import java.util.Set;
/**
 * Interface remota {@code IGateway} que define as operações disponíveis no sistema Googol.
 * <p>
 * A Gateway atua como ponto central de comunicação entre os componentes do sistema,
 * incluindo Downloaders, Barrels e o Cliente.
 * As funcionalidades incluem:
 * <ul>
 *     <li>Gestão da fila de URLs a indexar</li>
 *     <li>Pesquisa e obtenção de dados de páginas</li>
 *     <li>Consulta de estatísticas globais</li>
 *     <li>Registo e listagem de Barrels</li>
 * </ul>
 * <p>
 * Todos os métodos lançam {@link RemoteException}, pois a comunicação é feita via RMI.
 */

public interface IGateway extends Remote {
    /**
     * Submete uma nova URL para indexação.
     *
     * @param url endereço da página a ser indexada
     * @return {@code true} se a URL foi aceite para indexação,
     *         {@code false} se já foi processada ou é inválida
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    // Fila de URLs
    boolean indexURL(String url) throws RemoteException;
    /**
     * Obtém a próxima URL a ser processada na fila de indexação.
     *
     * @return URL pendente, ou {@code null} se a fila estiver vazia
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    String getNextURL() throws RemoteException;
    /**
     * Submete um conjunto de novos links encontrados durante o processamento de uma página.
     *
     * @param newUrls conjunto de URLs descobertas
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    void submitFoundLinks(Set<String> newUrls) throws RemoteException;
    /**
     * Pesquisa páginas que contenham um conjunto de termos.
     *
     * @param terms  conjunto de termos de pesquisa
     * @param limit  número máximo de resultados a retornar
     * @param offset deslocamento inicial (para paginação)
     * @return lista de URLs correspondentes aos resultados da pesquisa
     * @throws RemoteException se ocorrer erro na comunicação remota
     */

    // Pesquisa
    List<String> search(Set<String> terms, int limit, int offset) throws RemoteException;
    /**
     * Obtém os dados detalhados de uma página específica.
     *
     * @param url URL da página
     * @return objeto {@link URLData} contendo informações da página,
     *         ou {@code null} se a página não estiver indexada
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    URLData getURLData(String url) throws RemoteException;
    /**
     * Obtém a lista de backlinks (páginas que contêm links para a URL especificada).
     *
     * @param url URL alvo
     * @return conjunto de URLs que apontam para a página indicada,
     *         ou {@code null} se não houver backlinks
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    Set<String> getBacklinks(String url) throws RemoteException;
    /**
     * Obtém as estatísticas gerais do sistema, incluindo queries mais populares
     * e dados agregados sobre os Barrels.
     *
     * @return objeto {@link SystemStats} com as estatísticas do sistema
     * @throws RemoteException se ocorrer erro na comunicação remota
     */

    // Estatísticas
    SystemStats getSystemStats() throws RemoteException;
    /**
     * Regista um novo Barrel na Gateway.
     *
     * @param barrelRmiUrl URL RMI do Barrel
     * @param label        nome ou etiqueta identificadora do Barrel
     * @return {@code true} se o registo foi bem-sucedido,
     *         {@code false} caso contrário
     * @throws RemoteException se ocorrer erro na comunicação remota
     */

    // Descoberta/auto-registo de barrels
    boolean registerBarrelRemote(String barrelRmiUrl, String label) throws RemoteException;
    /**
     * Lista os Barrels atualmente registados na Gateway.
     *
     * @return lista de identificadores dos Barrels registados
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    List<String> listBarrels() throws RemoteException;
    /**
     * Obtém as URLs RMI de todos os Barrels registados.
     * <p>
     * Utilizado principalmente pelos Downloaders para comunicações diretas
     * one-to-many com os Barrels.
     *
     * @return lista de URLs RMI dos Barrels
     * @throws RemoteException se ocorrer erro na comunicação remota
     */

    // para Downloaders obterem os endpoints RMI dos barrels (one-to-many direto)
    List<String> listBarrelUrls() throws RemoteException;
    /**
     * Submete diretamente dados de uma página indexada.
     * <p>
     * Este método está obsoleto — o envio fiável é agora realizado pelos
     * Downloaders via multicast. Mantido apenas por compatibilidade.
     *
     * @param data dados da página ({@link URLData})
     * @throws RemoteException se ocorrer erro na comunicação remota
     * @deprecated este método foi substituído por mecanismos modernos de envio
     */
    // o multicast fiável é feito pelos Downloaders (mantido só por compatibilidade)
    @Deprecated
    void submitURLData(URLData data) throws RemoteException;
}
