package pt.uc.googol.client;

import pt.uc.googol.common.IGateway;
import pt.uc.googol.common.SystemStats;
import pt.uc.googol.common.URLData;

import java.rmi.Naming;
import java.util.*;
/**
 * Classe {@code Client} que implementa a interface de linha de comandos do cliente Googol.
 * <p>
 * Este cliente comunica com a Gateway via RMI, permitindo:
 * <ul>
 *     <li>Indexar novas URLs</li>
 *     <li>Pesquisar páginas por termos</li>
 *     <li>Visualizar detalhes e backlinks de URLs</li>
 *     <li>Listar Barrels registados</li>
 *     <li>Obter estatísticas do sistema</li>
 * </ul>
 *
 * O programa permite várias tentativas de ligação à Gateway e apresenta um menu interativo.
 */

public class Client {
    /**
     * Tenta estabelecer ligação com a Gateway através de RMI.
     * <p>
     * São efetuadas até 3 tentativas com um intervalo crescente entre elas.
     *
     * @param rmiUrl URL do serviço RMI da Gateway
     * @return instância de {@link IGateway} se a ligação for bem-sucedida; {@code null} caso contrário
     */

    // manter URL e referência para reconexão por operação
    private static volatile IGateway gatewayRef;
    private static String gatewayUrlArg;

    private static IGateway connectGateway(String rmiUrl) {
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                System.out.println("Tentativa de ligação à Gateway (" + attempt + "/3)...");
                IGateway g = (IGateway) Naming.lookup(rmiUrl);
                System.out.println("Ligação estabelecida com sucesso!");
                return g;
            } catch (Exception e) {
                System.err.println("Falha ao conectar à Gateway (tentativa " + attempt + "): " + e.getMessage());
                try { Thread.sleep(1000L * attempt); } catch (InterruptedException ignored) {}
            }
        }
        System.err.println("Não foi possível conectar à Gateway após várias tentativas. A sair...");
        return null;
    }
    /**
     * Interface funcional que representa uma operação remota que pode ser executada com um objeto {@link IGateway}.
     *
     * @param <T> O tipo do resultado retornado pela operação remota.
     */

    @FunctionalInterface
    private interface RemoteCall<T> {
        /**
         * Executa a operação remota utilizando o objeto {@link IGateway}.
         *
         * @param g A instância de {@link IGateway} a ser utilizada na operação.
         * @return O resultado da operação remota.
         * @throws Exception Caso ocorra algum erro durante a execução da operação.
         */
        T run(IGateway g) throws Exception;
    }

    /**
     * Executa uma operação remota com suporte a retries em caso de falha.
     * <p>
     * Caso a operação falhe, tenta reestabelecer a conexão com a Gateway e repete a operação
     * até o número máximo de tentativas especificado.
     *
     * @param <T> O tipo do resultado retornado pela operação remota.
     * @param call A operação remota a ser executada, representada pela interface {@link RemoteCall}.
     * @param attempts O número máximo de tentativas para executar a operação.
     * @return O resultado da operação remota, ou {@code null} caso todas as tentativas falhem.
     */
    private static <T> T withRetry(RemoteCall<T> call, int attempts) {
        Exception last = null;
        for (int i = 1; i <= attempts; i++) {
            try {
                return call.run(gatewayRef);
            } catch (Exception e) {
                last = e;
                // tentar re-resolver a Gateway e repetir
                try {
                    gatewayRef = (IGateway) Naming.lookup(gatewayUrlArg);
                } catch (Exception lookupEx) {
                    last = lookupEx;
                }
                try { Thread.sleep(400L * i); } catch (InterruptedException ignored) {}
            }
        }
        System.err.println("Operação falhou após retries: " + (last != null ? last.getMessage() : ""));
        return null;
    }
    /**
     * Imprime o menu principal do cliente na consola.
     */
    private static void printMenu() {
        System.out.println();
        System.out.println("=== Googol Client ===");
        System.out.println("1) Indexar URL inicial");
        System.out.println("2) Pesquisar páginas que contenham um conjunto de termos");
        System.out.println("3) Mostrar detalhes de URL");
        System.out.println("4) Ver backlinks de URL");
        System.out.println("5) Listar Storage Barrels");
        System.out.println("6) Estatísticas");
        System.out.println("7) Sair");
        System.out.print("> ");
    }
    /**
     * Lê um número inteiro da consola, devolvendo um valor por defeito se o utilizador não introduzir nada.
     *
     * @param sc     Scanner de entrada
     * @param prompt mensagem apresentada ao utilizador
     * @param def    valor por defeito a retornar caso o utilizador pressione Enter
     * @return valor introduzido ou o valor por defeito
     */
    private static int readIntOrDefault(Scanner sc, String prompt, int def) {
        System.out.print(prompt + " (enter para " + def + "): ");
        String s = sc.nextLine().trim();
        if (s.isEmpty()) return def;
        try { return Integer.parseInt(s); } catch (Exception ignored) { return def; }
    }
    /**
     * Método principal que executa o cliente Googol.
     * <p>
     * O programa requer como argumento o URL do serviço RMI da Gateway.
     * Após a ligação, é apresentado um menu com diversas operações disponíveis.
     *
     * @param args argumentos de linha de comandos (espera-se {@code <gatewayRmiUrl>})
     */
    public static void main(String[] args) {
        if (args.length < 1) {
            System.out.println("Usage: Client <gatewayRmiUrl>");
            return;
        }

        gatewayUrlArg = args[0];
        gatewayRef = connectGateway(gatewayUrlArg);
        if (gatewayRef == null) return;

        try (Scanner sc = new Scanner(System.in)) {
            while (true) {
                printMenu();
                String choice = sc.nextLine().trim();

                switch (choice) {
                    case "1": { // Indexar URL
                        System.out.print("URL: ");
                        String url = sc.nextLine().trim();
                        if (url.isEmpty()) { System.out.println("URL vazio."); break; }
                        Boolean ok = withRetry(g -> g.indexURL(url), 3);
                        if (ok == null) System.out.println("Erro ao submeter URL (retries esgotados).");
                        else System.out.println(ok ? "Submetido!" : "Já visto ou inválido.");
                        break;
                    }

                    case "2": { // Pesquisar
                        System.out.print("Termos (separados por espaço): ");
                        String line = sc.nextLine().trim();
                        if (line.isEmpty()) { System.out.println("Sem termos."); break; }
                        Set<String> terms = new HashSet<>(Arrays.asList(line.split("\\s+")));
                        int limit = readIntOrDefault(sc, "Limit", 10);
                        int offset = readIntOrDefault(sc, "Offset", 0);

                        List<String> res = withRetry(g -> g.search(terms, limit, offset), 3);
                        if (res == null || res.isEmpty()) {
                            System.out.println("(sem resultados)");
                        } else {
                            for (int i = 0; i < res.size(); i++) {
                                String url = res.get(i);
                                URLData d = withRetry(g -> g.getURLData(url), 3);
                                String title = (d != null && d.title != null) ? d.title : "(sem título)";
                                String citation = (d != null && d.citation != null) ? d.citation : "";
                                System.out.printf("%2d) %s%n    URL: %s%n    %s%n", i + 1, title, url, citation);
                            }
                        }
                        break;
                    }

                    case "3": { // Mostrar detalhes
                        System.out.print("URL: ");
                        String url = sc.nextLine().trim();
                        if (url.isEmpty()) { System.out.println("URL vazio."); break; }
                        URLData d = withRetry(g -> g.getURLData(url), 3);
                        if (d == null) System.out.println("(não encontrado)");
                        else {
                            System.out.println("Título:   " + d.title);
                            System.out.println("Resumo:   " + d.citation);
                            System.out.println("URL:      " + d.url);
                        }
                        break;
                    }

                    case "4": { // Backlinks
                        System.out.print("URL: ");
                        String url = sc.nextLine().trim();
                        if (url.isEmpty()) { System.out.println("URL vazio."); break; }
                        Set<String> b = withRetry(g -> g.getBacklinks(url), 3);
                        if (b == null || b.isEmpty()) System.out.println("(sem backlinks)");
                        else b.forEach(s -> System.out.println("- " + s));
                        break;
                    }

                    case "5": { // Listar Barrels
                        List<String> list = withRetry(IGateway::listBarrels, 3);
                        if (list == null || list.isEmpty()) System.out.println("(sem barrels registados)");
                        else {
                            int i = 1;
                            for (String s : list) System.out.println((i++) + ") " + s);
                        }
                        break;
                    }

                    case "6": { // Estatísticas
                        SystemStats st = withRetry(IGateway::getSystemStats, 3);
                        if (st == null) {
                            System.out.println("Falha a obter estatísticas.");
                            break;
                        }
                        System.out.println("Top queries:");
                        if (st.topQueries == null || st.topQueries.isEmpty()) {
                            System.out.println("(vazio)");
                        } else {
                            int i = 1;
                            for (SystemStats.QueryCount qc : st.topQueries) {
                                System.out.println((i++) + ") " + qc.query + " [" + qc.count + "]");
                            }
                        }
                        System.out.println("Barrels:");
                        if (st.barrels == null || st.barrels.isEmpty()) {
                            System.out.println("(nenhum)");
                        } else {
                            int i = 1;
                            for (SystemStats.BarrelStat bs : st.barrels) {
                                System.out.println((i++) + ") " + bs.label
                                        + " | size=" + bs.indexSize
                                        + " | avg~" + bs.avgLatencyTenths + "x100ms");
                            }
                        }
                        break;
                    }

                    case "7": // Sair
                        return;

                    default:
                        System.out.println("Opção inválida.");
                }
            }
        }
    }
}
