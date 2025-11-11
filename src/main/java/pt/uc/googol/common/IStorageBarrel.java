package pt.uc.googol.common;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;
import java.util.Set;

/**
 * Interface remota {@code IStorageBarrel} que define as operações de um Barrel no sistema Googol.
 * <p>
 * Os Barrels são responsáveis por armazenar o índice invertido, responder a pesquisas
 * e manter a consistência do estado do índice entre réplicas.
 * <p>
 * A interface inclui métodos para atualização do índice, pesquisa de termos,
 * consulta de dados de páginas e sincronização de estado entre réplicas.
 */

public interface IStorageBarrel extends Remote {
    /**
     * Atualiza o índice com as informações de uma nova página.
     *
     * @param urlData objeto {@link URLData} contendo os dados da página a indexar
     * @return {@code true} se a atualização foi bem-sucedida, {@code false} caso contrário
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    boolean updateIndex(URLData urlData) throws RemoteException;
    /**
     * Pesquisa URLs que contenham um conjunto de termos.
     *
     * @param terms  conjunto de termos de pesquisa
     * @param limit  número máximo de resultados a retornar
     * @param offset deslocamento inicial (para paginação)
     * @return lista de URLs que correspondem aos critérios de pesquisa
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    List<String> search(Set<String> terms, int limit, int offset) throws RemoteException;
    /**
     * Obtém os dados detalhados de uma URL previamente indexada.
     *
     * @param url URL da página a consultar
     * @return objeto {@link URLData} com informações da página,
     *         ou {@code null} se a página não estiver no índice
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    URLData getURLData(String url) throws RemoteException;
    /**
     * Obtém o conjunto de backlinks (URLs que apontam para a página especificada).
     *
     * @param url URL alvo
     * @return conjunto de URLs que referenciam a página indicada,
     *         ou {@code null} se não houver backlinks
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    Set<String> getBacklinks(String url) throws RemoteException;
    /**
     * Devolve o tamanho atual do índice (número total de páginas armazenadas).
     *
     * @return número de entradas (páginas) no índice
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    int getSize() throws RemoteException;

    /**
     * Exporta o estado atual do índice num objeto {@link IndexSnapshot}.
     * <p>
     * Utilizado para sincronização ("catch-up") entre réplicas de Barrels.
     *
     * @return snapshot completo do índice atual
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    // suporte a catch-up de réplicas
    IndexSnapshot exportSnapshot() throws RemoteException;
    /**
     * Substitui o índice atual pelo estado contido num {@link IndexSnapshot}.
     * <p>
     * Este método é utilizado quando uma réplica precisa de se atualizar
     * para o estado mais recente de outro Barrel.
     *
     * @param snapshot objeto {@link IndexSnapshot} com o novo estado a instalar
     * @return {@code true} se a operação foi bem-sucedida, {@code false} caso contrário
     * @throws RemoteException se ocorrer erro na comunicação remota
     */
    boolean installSnapshot(IndexSnapshot snapshot) throws RemoteException;
}
