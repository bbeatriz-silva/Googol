package pt.uc.googol.common;

import java.io.Serializable;
import java.util.Map;
import java.util.Set;

/**
 * Classe {@code IndexSnapshot} que representa uma cópia (snapshot) do estado atual do índice do sistema Googol.
 * <p>
 * Esta estrutura é usada para serializar e transferir o índice completo entre componentes,
 * permitindo a persistência ou sincronização entre Barrels e Gateways.
 * <p>
 * Contém três principais estruturas:
 * <ul>
 *     <li><b>invertedIndex</b> — Índice invertido que mapeia termos para os URLs que os contêm.</li>
 *     <li><b>docs</b> — Conjunto de documentos (URLs) e respetivos metadados.</li>
 *     <li><b>backlinks</b> — Relações de backlinks entre páginas (quem aponta para quem).</li>
 * </ul>
 */

public class IndexSnapshot implements Serializable {
    /** Identificador de versão da classe para serialização. */
    private static final long serialVersionUID = 1L;
    /** Índice invertido: termo → conjunto de URLs que contêm o termo. */
    public final Map<String, Set<String>> invertedIndex;
    /** Mapa de documentos: URL → dados detalhados do documento ({@link URLData}). */
    public final Map<String, URLData> docs;
    /** Mapa de backlinks: URL → conjunto de URLs que apontam para ela. */
    public final Map<String, Set<String>> backlinks;

    /**
     * Construtor da classe {@code IndexSnapshot}.
     *
     * @param invertedIndex mapa de termos e respetivos URLs
     * @param docs          mapa de URLs e os seus dados detalhados
     * @param backlinks     mapa de URLs e os respetivos backlinks
     */
    public IndexSnapshot(Map<String, Set<String>> invertedIndex,
                         Map<String, URLData> docs,
                         Map<String, Set<String>> backlinks) {
        this.invertedIndex = invertedIndex;
        this.docs = docs;
        this.backlinks = backlinks;
    }
}
