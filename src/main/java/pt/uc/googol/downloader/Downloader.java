package pt.uc.googol.downloader;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import pt.uc.googol.common.IGateway;
import pt.uc.googol.common.IStorageBarrel;
import pt.uc.googol.common.URLData;

import java.io.*;
import java.rmi.Naming;
import java.util.*;
import java.util.concurrent.*;

/**
 * Classe responsável por realizar o download de páginas web, processar seu conteúdo
 * e distribuir os dados para os barris de armazenamento.
 * <p>
 * Implementa a interface {@link Runnable} para permitir execução em threads.
 */
public class Downloader implements Runnable {
    private final IGateway gateway;
    private final ReliableMulticast multicaster;

    /**
     * Construtor que inicializa o Downloader e conecta ao Gateway remoto.
     *
     * @param gatewayRmiUrl URL do Gateway no registro RMI.
     * @throws Exception Caso ocorra um erro ao conectar ao Gateway.
     */
    public Downloader(String gatewayRmiUrl) throws Exception {
        this.gateway = (IGateway) Naming.lookup(gatewayRmiUrl);
        this.multicaster = new ReliableMulticast("downloader-log.ser");
        System.out.println("Downloader connected to Gateway.");
    }
    /**
     * Método principal da execução do Downloader.
     * <p>
     * Busca URLs do Gateway, processa cada uma e distribui os dados para os barris de armazenamento.
     */
    @Override
    public void run() {
        System.out.println("Downloader started. Waiting for URLs...");
        while (!Thread.currentThread().isInterrupted()) {
            try {
                String url = gateway.getNextURL();
                if (url == null) {
                    Thread.sleep(1500);
                    continue;
                }
                processURL(url);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                e.printStackTrace();
                try { Thread.sleep(2000); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            }
        }
    }


    /**
     * Processa uma URL, realizando o download da página, extraindo informações e
     * distribuindo os dados para os barris de armazenamento.
     *
     * @param url A URL a ser processada.
     */
    private void processURL(String url) {
        try {
            System.out.println("Downloading: " + url);
            Document doc = Jsoup.connect(url)
                    .userAgent("GoogolBot/1.0 (+https://example.local)")
                    .timeout(8000)
                    .followRedirects(true)
                    .get();

            String title = doc.title();
            String body = doc.body() != null ? doc.body().text() : "";
            String citation = body.length() > 160 ? body.substring(0, 160) + "..." : body;

            String[] tokens = body.toLowerCase().split("\\W+");
            Map<String, Integer> counts = new HashMap<>();
            for (String t : tokens) if (t.length() > 2) counts.put(t, counts.getOrDefault(t, 0) + 1);

            Set<String> links = new HashSet<>();
            doc.select("a[href]").forEach(e -> {
                String abs = e.attr("abs:href");
                if (abs != null && !abs.isBlank() &&
                        (abs.startsWith("http://") || abs.startsWith("https://"))) {
                    links.add(abs);
                }
            });

            URLData data = new URLData(url, title, citation, links, counts);

            multicaster.enqueueToAllBarrels(data);

            gateway.submitFoundLinks(links);
            System.out.println("Discovered " + links.size() + " links from " + url);
        } catch (Exception e) {
            System.err.println("Error processing URL " + url + " -> " + e.getMessage());
        }
    }
    /**
     * Método principal para iniciar o Downloader.
     * <p>
     * Espera o argumento com o URL do Gateway no registro RMI.
     *
     * @param args Argumentos da linha de comando.
     */
    public static void main(String[] args) {
        if (args.length < 1) {
            System.out.println("Usage: Downloader <gatewayRmiUrl>");
            return;
        }
        try {
            Downloader d = new Downloader(args[0]);
            new Thread(d).start();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
    /**
     * Classe interna responsável por gerenciar a distribuição confiável de dados
     * para os barris de armazenamento.
     */
    private class ReliableMulticast {
        private final File stateFile;
        private final Map<Long, Pending> pending = new LinkedHashMap<>();
        private long nextSeq = 1L;

        private final ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor();
        private final Map<String, IStorageBarrel> cache = new ConcurrentHashMap<>();
        private final Set<String> knownBarrels = ConcurrentHashMap.newKeySet();


        /**
         * Construtor que inicializa o gerenciador de multicast confiável.
         *
         * @param filePath Caminho do arquivo de estado persistente.
         */
        ReliableMulticast(String filePath) {
            this.stateFile = new File(filePath);
            load();
            exec.scheduleAtFixedRate(this::tick, 0, 700, TimeUnit.MILLISECONDS);
        }

        /**
         * Enfileira os dados para serem enviados a todos os barris conhecidos.
         *
         * @param data Dados a serem enviados.
         */
        void enqueueToAllBarrels(URLData data) {
            try {
                List<String> targets = gateway.listBarrelUrls();
                Pending p = new Pending();
                p.seq = nextSeq++;
                p.data = data;
                p.targets = (targets == null || targets.isEmpty()) ? new HashSet<>() : new HashSet<>(targets);
                pending.put(p.seq, p);
                if (targets != null) knownBarrels.addAll(targets);
                save();
                if (p.targets.isEmpty()) {
                    System.err.println("No barrels available now; update queued for later delivery.");
                }
            } catch (Exception e) {
                Pending p = new Pending();
                p.seq = nextSeq++;
                p.data = data;
                p.targets = new HashSet<>();
                pending.put(p.seq, p);
                save();
                System.err.println("Failed to get barrel list; update queued. " + e.getMessage());
            }
        }
        /**
         * Método responsável por realizar uma iteração do processo de multicast confiável.
         * <p>
         * Este método verifica os dados pendentes para envio aos barris de armazenamento,
         * tenta reenviar os dados para os barris conhecidos e atualiza o estado persistente.
         * Caso novos barris sejam detectados, eles são adicionados aos pendentes para
         * garantir a consistência dos dados.
         */
        private void tick() {
            try {
                if (pending.isEmpty()) {
                    // Ainda assim atualizar lista para detetar novos barrels cedo
                    refreshKnownBarrelsAndAugmentPending(Collections.emptyList());
                    return;
                }

                List<String> now = safeListBarrelUrls();
                refreshKnownBarrelsAndAugmentPending(now);

                List<Long> order = new ArrayList<>(pending.keySet());
                for (Long seq : order) {
                    Pending p = pending.get(seq);
                    if (p == null) continue;

                    if (p.targets == null || p.targets.isEmpty()) {
                        continue;
                    }

                    Iterator<String> it = p.targets.iterator();
                    while (it.hasNext()) {
                        String rmiUrl = it.next();
                        try {
                            IStorageBarrel stub = cache.computeIfAbsent(rmiUrl, url -> {
                                try { return (IStorageBarrel) Naming.lookup(url); }
                                catch (Exception ex) { return null; }
                            });
                            if (stub == null) throw new IOException("lookup failed");
                            boolean ok = stub.updateIndex(p.data);
                            if (ok) it.remove();
                        } catch (Exception ex) {
                            // manter para retry
                        }
                    }

                    if (p.targets.isEmpty()) {
                        pending.remove(seq);
                    }
                }
                save();
            } catch (Throwable t) {
                System.err.println("ReliableMulticast tick error: " + t.getMessage());
            }
        }

        /**
         * Adiciona novos barris conhecidos a todos os pendentes para garantir que os dados
         * sejam enviados para os barris recém-descobertos.
         *
         * @param current Lista de URLs dos barris atualmente conhecidos.
         */
        private void refreshKnownBarrelsAndAugmentPending(List<String> current) {
            if (current == null) current = Collections.emptyList();
            Set<String> cur = new HashSet<>(current);
            cur.removeIf(Objects::isNull);
            Set<String> newOnes = new HashSet<>(cur);
            newOnes.removeAll(knownBarrels);
            if (!newOnes.isEmpty()) {
                for (Pending p : pending.values()) {
                    if (p.targets == null) p.targets = new HashSet<>();
                    p.targets.addAll(newOnes);
                }
                knownBarrels.addAll(newOnes);
                save();
            }
        }
        /**
         * Obtém a lista de URLs dos barris de armazenamento conhecidos de forma segura.
         * <p>
         * Em caso de falha, retorna uma lista vazia.
         *
         * @return Lista de URLs dos barris conhecidos ou uma lista vazia em caso de erro.
         */
        private List<String> safeListBarrelUrls() {
            try {
                List<String> l = gateway.listBarrelUrls();
                return (l == null) ? Collections.emptyList() : l;
            } catch (Exception e) {
                return Collections.emptyList();
            }
        }
        /**
         * Salva o estado atual dos dados pendentes em um arquivo persistente.
         * <p>
         * O estado inclui a sequência atual e os dados pendentes com seus alvos.
         */
        private void save() {
            try (ObjectOutputStream oos = new ObjectOutputStream(new BufferedOutputStream(new FileOutputStream(stateFile)))) {
                oos.writeLong(nextSeq);
                oos.writeInt(pending.size());
                for (Pending p : pending.values()) {
                    oos.writeLong(p.seq);
                    oos.writeObject(p.data);
                    oos.writeObject(new ArrayList<>(p.targets));
                }
            } catch (Exception ignore) {
            }
        }

        /**
         * Carrega o estado persistente dos dados pendentes a partir de um arquivo.
         * <p>
         * O estado inclui a sequência atual e os dados pendentes com seus alvos.
         */
        @SuppressWarnings("unchecked")
        private void load() {
            if (!stateFile.exists()) return;
            try (ObjectInputStream ois = new ObjectInputStream(new BufferedInputStream(new FileInputStream(stateFile)))) {
                nextSeq = ois.readLong();
                int n = ois.readInt();
                for (int i = 0; i < n; i++) {
                    Pending p = new Pending();
                    p.seq = ois.readLong();
                    p.data = (URLData) ois.readObject();
                    p.targets = new HashSet<>((List<String>) ois.readObject());
                    pending.put(p.seq, p);
                }
            } catch (Exception ignore) {
            }
        }

        /**
         * Classe interna que representa um dado pendente de envio para os barris de armazenamento.
         */
        private class Pending implements Serializable {
            long seq;
            URLData data;
            Set<String> targets;
        }
    }
}
