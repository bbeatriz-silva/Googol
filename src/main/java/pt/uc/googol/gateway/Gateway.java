package pt.uc.googol.gateway;

import pt.uc.googol.common.*;

import java.io.*;
import java.rmi.Naming;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.server.UnicastRemoteObject;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public class Gateway extends UnicastRemoteObject implements IGateway {

    private final URLQueue urlQueue;

    private static class BarrelEntry {
        final IStorageBarrel stub;
        final String label;
        final String rmiUrl;
        private long totalSearchMillis = 0L;
        private long searchCount = 0L;

        BarrelEntry(IStorageBarrel stub, String label, String rmiUrl) {
            this.stub = stub;
            this.label = label;
            this.rmiUrl = rmiUrl;
        }
        synchronized void recordSearch(long elapsedMs) {
            totalSearchMillis += elapsedMs;
            searchCount++;
        }
        synchronized long avgLatencyTenths() {
            if (searchCount == 0) return 0L;
            double avgMs = (double) totalSearchMillis / (double) searchCount;
            return Math.round(avgMs / 100.0);
        }
    }

    private final List<BarrelEntry> barrels = new CopyOnWriteArrayList<>();
    private final AtomicInteger nextBarrelIndex = new AtomicInteger(0);
    private final Map<String, Integer> queryCounts = new java.util.concurrent.ConcurrentHashMap<>();

    private final Map<String, List<String>> searchCache = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<String>> eldest) {
            return size() > 500;
        }
    };

    private final File statsFile = new File("gateway-stats.ser");

    public Gateway() throws RemoteException {
        super();
        this.urlQueue = new URLQueue("gateway-queue.ser");
        loadStats();
        System.out.println("Gateway ready.");
    }

    // ---------- Fila de URLs ----------
    @Override
    public boolean indexURL(String url) throws RemoteException {
        boolean added = urlQueue.enqueue(url);
        if (added) System.out.println("Gateway: initial URL enqueued -> " + url);
        return added;
    }

    @Override
    public String getNextURL() throws RemoteException {
        return urlQueue.dequeue();
    }

    @Override
    public void submitFoundLinks(Set<String> newUrls) throws RemoteException {
        if (newUrls == null) return;
        urlQueue.addDiscoveredUrls(newUrls);
        System.out.println("Gateway: received " + newUrls.size() + " discovered URLs (total seen: "
                + urlQueue.seenCount() + ", pending: " + urlQueue.pendingCount() + ")");
    }

    // ---------- Gestão de barrels ----------
    // Alterado: passa a devolver se é registo novo (true) ou refresh (false)
    private boolean upsertBarrel(IStorageBarrel barrel, String label, String rmiUrl) {
        boolean existed = barrels.removeIf(b -> rmiUrl.equals(b.rmiUrl));
        barrels.add(new BarrelEntry(barrel, label, rmiUrl));
        if (!existed) {
            System.out.println("Gateway: registered barrel " + label + " at " + rmiUrl);
        } else {
            System.out.println("Gateway: refreshed barrel " + label + " at " + rmiUrl);
        }
        return !existed; // isNew
    }

    // Mantido apenas para uso local/testes; o registo em produção é via registerBarrelRemote(...)
    @Deprecated
    public void registerBarrel(IStorageBarrel barrel, String label) {
        upsertBarrel(barrel, label, label);
    }

    @Override
    public boolean registerBarrelRemote(String barrelRmiUrl, String label) throws RemoteException {
        try {
            IStorageBarrel stub = (IStorageBarrel) Naming.lookup(barrelRmiUrl);
            String lab = (label == null || label.isBlank()) ? barrelRmiUrl : label;
            boolean isNew = upsertBarrel(stub, lab, barrelRmiUrl);

            // Novo: bootstrap automático por snapshot quando o barrel é novo
            if (isNew) {
                IStorageBarrel donor = null;
                for (BarrelEntry e : barrels) {
                    if (!barrelRmiUrl.equals(e.rmiUrl)) { donor = e.stub; break; }
                }
                if (donor != null) {
                    try {
                        IndexSnapshot snap = donor.exportSnapshot();
                        if (snap != null) {
                            boolean ok = stub.installSnapshot(snap);
                            int docs = (snap.docs != null ? snap.docs.size() : 0);
                            System.out.println("Gateway: snapshot aplicado ao barrel " + lab + " -> " + ok + " (" + docs + " docs)");
                        }
                    } catch (Exception se) {
                        System.err.println("Gateway: falha no bootstrap por snapshot para " + lab + ": " + se.getMessage());
                    }
                } else {
                    System.out.println("Gateway: sem doador para snapshot (primeiro barrel).");
                }
            }

            try { stub.getSize(); } catch (Exception ignored) {}
            return true;
        } catch (Exception e) {
            System.err.println("Gateway: falha a registar barrel " + label + " (" + barrelRmiUrl + "): " + e.getMessage());
            return false;
        }
    }

    @Override
    public List<String> listBarrels() throws RemoteException {
        List<String> r = new ArrayList<>();
        for (BarrelEntry e : barrels) r.add(e.label);
        return r;
    }

    @Override
    public List<String> listBarrelUrls() throws RemoteException {
        List<String> r = new ArrayList<>();
        for (BarrelEntry e : barrels) r.add(e.rmiUrl);
        return r;
    }

    // ---------- Pesquisa ----------
    private static String normalizeQuery(Set<String> terms) {
        if (terms == null || terms.isEmpty()) return "";
        List<String> list = new ArrayList<>();
        for (String t : terms) {
            if (t == null) continue;
            String s = t.trim().toLowerCase();
            if (!s.isEmpty()) list.add(s);
        }
        Collections.sort(list);
        return String.join(" ", list);
    }

    private String cacheKey(Set<String> terms, int limit, int offset) {
        return normalizeQuery(terms) + "||" + limit + "||" + offset;
    }

    @Override
    public List<String> search(Set<String> terms, int limit, int offset) throws RemoteException {
        if (barrels.isEmpty()) {
            System.err.println("Gateway: no barrels available for search!");
            return Collections.emptyList();
        }
        String qkey = normalizeQuery(terms);
        if (!qkey.isEmpty()) {
            queryCounts.merge(qkey, 1, Integer::sum);
            saveStats();
        }

        String ckey = cacheKey(terms, limit, offset);
        synchronized (searchCache) {
            List<String> cached = searchCache.get(ckey);
            if (cached != null) return cached;
        }

        BarrelEntry best = null;
        long bestLat = Long.MAX_VALUE;
        for (BarrelEntry e : barrels) {
            long lat = e.avgLatencyTenths();
            if (lat == 0) lat = Long.MAX_VALUE / 2;
            if (lat < bestLat) { bestLat = lat; best = e; }
        }
        int n = barrels.size();
        int base = nextBarrelIndex.getAndUpdate(i -> (i + 1) % n);
        List<Integer> order = new ArrayList<>();
        if (best != null) order.add(barrels.indexOf(best));
        for (int i = 0; i < n; i++) {
            int idx = (base + i) % n;
            if (!order.contains(idx)) order.add(idx);
        }

        for (int index : order) {
            BarrelEntry entry = barrels.get(index);
            try {
                long t0 = System.currentTimeMillis();
                List<String> r = entry.stub.search(terms, limit, offset);
                long dt = System.currentTimeMillis() - t0;
                entry.recordSearch(dt);
                if (r != null) {
                    synchronized (searchCache) { searchCache.put(ckey, r); }
                    return r;
                }
            } catch (Exception e) {
                System.err.println("Gateway: falha em search no barrel " + entry.label + ": " + e.getMessage());
            }
        }
        System.err.println("Gateway: todos os barrels falharam na pesquisa!");
        return Collections.emptyList();
    }

    @Override
    public URLData getURLData(String url) throws RemoteException {
        for (BarrelEntry entry : barrels) {
            try {
                URLData data = entry.stub.getURLData(url);
                if (data != null) return data;
            } catch (Exception e) {
                System.err.println("Gateway: falha em getURLData no barrel " + entry.label);
            }
        }
        return null;
    }

    @Override
    public Set<String> getBacklinks(String url) throws RemoteException {
        for (BarrelEntry entry : barrels) {
            try {
                Set<String> result = entry.stub.getBacklinks(url);
                if (result != null && !result.isEmpty()) return result;
            } catch (Exception e) {
                System.err.println("Gateway: falha em getBacklinks no barrel " + entry.label);
            }
        }
        return Collections.emptySet();
    }

    @Override
    public SystemStats getSystemStats() throws RemoteException {
        List<SystemStats.QueryCount> top = new ArrayList<>();
        for (Map.Entry<String, Integer> e : queryCounts.entrySet()) {
            top.add(new SystemStats.QueryCount(e.getKey(), e.getValue()));
        }
        top.sort((a, b) -> Integer.compare(b.count, a.count));
        if (top.size() > 10) top = top.subList(0, 10);

        List<SystemStats.BarrelStat> bstats = new ArrayList<>();
        for (BarrelEntry entry : barrels) {
            int size = -1;
            try { size = entry.stub.getSize(); } catch (Exception ignored) {}
            bstats.add(new SystemStats.BarrelStat(entry.label, size, entry.avgLatencyTenths()));
        }
        return new SystemStats(top, bstats);
    }

    @Override
    @Deprecated
    public void submitURLData(URLData data) throws RemoteException {
        System.out.println("Gateway: submitURLData ignorado (Downloader faz one-to-many direto).");
    }

    private synchronized void saveStats() {
        try (ObjectOutputStream oos = new ObjectOutputStream(new BufferedOutputStream(new FileOutputStream(statsFile)))) {
            oos.writeObject(new HashMap<>(queryCounts));
        } catch (Exception ignored) {}
    }

    @SuppressWarnings("unchecked")
    private synchronized void loadStats() {
        if (!statsFile.exists()) {
            System.out.println("Gateway: Arquivo de estatísticas não encontrado. Iniciando vazio.");
            return;
        }
        try (ObjectInputStream ois = new ObjectInputStream(new BufferedInputStream(new FileInputStream(statsFile)))) {
            Map<String, Integer> loadedQueryCounts = (Map<String, Integer>) ois.readObject();
            queryCounts.clear();
            queryCounts.putAll(loadedQueryCounts);
            System.out.println("Gateway: estatísticas restauradas (" + queryCounts.size() + " queries).");
        } catch (Exception e) {
            System.err.println("Gateway: falha ao restaurar estatísticas: " + e.getMessage());
        }
    }


    public static void main(String[] args) {
        if (args.length < 1) {
            System.out.println("Usage: Gateway <registryPort> [<barrelRmiUrl>...]");
            return;
        }
        int port = Integer.parseInt(args[0]);
        try { LocateRegistry.createRegistry(port); } catch (Exception ignored) {
            System.out.println("RMI registry já em execução na porta " + port);
        }

        try {
            Gateway g = new Gateway();
            if (args.length > 1) {
                for (int i = 1; i < args.length; i++) {
                    String barrelUrl = args[i];
                    try {
                        IStorageBarrel stub = (IStorageBarrel) Naming.lookup(barrelUrl);
                        g.upsertBarrel(stub, barrelUrl, barrelUrl);
                        System.out.println("Pré-registado barrel " + barrelUrl);
                    } catch (Exception e) {
                        System.err.println("Falha a pré-registar " + barrelUrl + ": " + e.getMessage());
                    }
                }
            }
            Naming.rebind("rmi://localhost:" + port + "/GoogolGateway", g);
            System.out.println("Gateway bound at rmi://localhost:" + port + "/GoogolGateway");
            synchronized (Gateway.class) { Gateway.class.wait(); }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
