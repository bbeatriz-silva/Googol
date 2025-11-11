package pt.uc.googol.common;

import java.io.Serializable;
import java.util.List;
/**
 * Classe {@code SystemStats} que representa as estatísticas globais do sistema Googol.
 * <p>
 * Esta classe é usada para transportar informações consolidadas sobre:
 * <ul>
 *     <li>Consultas mais populares realizadas pelos utilizadores</li>
 *     <li>Estado e desempenho dos Barrels registados</li>
 * </ul>
 * <p>
 * É serializável para poder ser enviada remotamente entre a Gateway e o Cliente.
 */
public class SystemStats implements Serializable {
    /** Identificador de versão da classe para serialização. */
    private static final long serialVersionUID = 1L;
    /** Lista das consultas (queries) mais populares e respetivas contagens. */
    public final List<QueryCount> topQueries;
    /** Lista de estatísticas agregadas de cada Barrel registado. */
    public final List<BarrelStat> barrels;
    /**
     * Construtor principal da classe {@code SystemStats}.
     *
     * @param topQueries lista de consultas mais frequentes
     * @param barrels    lista de estatísticas dos Barrels
     */
    public SystemStats(List<QueryCount> topQueries, List<BarrelStat> barrels) {
        this.topQueries = topQueries;
        this.barrels = barrels;
    }


    /**
     * Classe interna {@code QueryCount} que representa uma consulta
     * e o número de vezes que foi efetuada.
     */

    public static class QueryCount implements Serializable {
        /** Identificador de versão da classe para serialização. */
        private static final long serialVersionUID = 1L;
        /** Texto da consulta. */
        public final String query;
        /** Número de ocorrências dessa consulta. */
        public final int count;
        /**
         * Construtor da classe {@code QueryCount}.
         *
         * @param query texto da consulta
         * @param count número de vezes que a consulta foi efetuada
         */
        public QueryCount(String query, int count) {
            this.query = query;
            this.count = count;
        }
    }
    /**
     * Classe interna {@code BarrelStat} que contém informações de estado e desempenho
     * sobre um Barrel individual.
     */
    public static class BarrelStat implements Serializable {
        /** Identificador de versão da classe para serialização. */
        private static final long serialVersionUID = 1L;
        /** Etiqueta ou URL RMI do Barrel (ex.: {@code rmi://localhost:1100/A}). */
        public final String label;
        /** Tamanho do índice armazenado no Barrel. */
        public final int indexSize;
        /** Tempo médio de resposta em décimas de segundo (x100 ms). */
        public final long avgLatencyTenths;
        /**
         * Construtor da classe {@code BarrelStat}.
         *
         * @param label            etiqueta identificadora do Barrel (ex.: URL RMI)
         * @param indexSize        número total de páginas ou entradas no índice
         * @param avgLatencyTenths latência média em décimas de segundo
         */
        public BarrelStat(String label, int indexSize, long avgLatencyTenths) {
            this.label = label;
            this.indexSize = indexSize;
            this.avgLatencyTenths = avgLatencyTenths;
        }
    }
}
