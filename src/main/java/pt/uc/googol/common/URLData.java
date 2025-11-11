package pt.uc.googol.common;

import java.io.Serializable;
import java.util.Map;
import java.util.Set;
/**
 * Classe {@code URLData} que representa os dados extraídos de uma página web no sistema Googol.
 * <p>
 * Esta classe contém as informações principais sobre uma URL indexada, incluindo:
 * <ul>
 *     <li>O endereço da página (URL)</li>
 *     <li>O título da página</li>
 *     <li>Um resumo ou citação relevante</li>
 *     <li>Os links encontrados na página (outlinks)</li>
 *     <li>A contagem de palavras (para o índice invertido)</li>
 * </ul>
 * <p>
 * É serializável, permitindo que os objetos {@code URLData} sejam transferidos
 * entre componentes via RMI (por exemplo, entre Downloaders, Barrels e a Gateway).
 */
public class URLData implements Serializable {
    /** Identificador de versão da classe para serialização. */
    private static final long serialVersionUID = 1L;
    /** Endereço (URL) da página web. */
    public final String url;
    /** Título da página web (extraído do conteúdo HTML). */
    public final String title;
    /** Pequeno resumo, excerto ou citação da página. */
    public final String citation;
    /** Conjunto de links encontrados na página (URLs de saída). */
    public final Set<String> foundLinks;
    /** Mapa de contagem de palavras: palavra → número de ocorrências. */
    public final Map<String, Integer> wordCounts;

    /**
     * Construtor da classe {@code URLData}.
     *
     * @param url         endereço da página web
     * @param title       título da página
     * @param citation    resumo ou citação da página
     * @param foundLinks  conjunto de URLs encontradas na página
     * @param wordCounts  mapa com a contagem de palavras da página
     */
    public URLData(String url, String title, String citation, Set<String> foundLinks, Map<String, Integer> wordCounts) {
        this.url = url;
        this.title = title;
        this.citation = citation;
        this.foundLinks = foundLinks;
        this.wordCounts = wordCounts;
    }
}