// java
package pt.uc.googol.storage;

import pt.uc.googol.common.IGateway;
import pt.uc.googol.common.IStorageBarrel;
import pt.uc.googol.common.IndexSnapshot;
import pt.uc.googol.common.URLData;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.rmi.Naming;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.server.UnicastRemoteObject;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListSet;
import java.io.EOFException;
import java.io.OptionalDataException;
import java.io.StreamCorruptedException;


public class StorageBarrel extends UnicastRemoteObject implements IStorageBarrel {

    private final Map<String, Set<String>> invertedIndex = new ConcurrentHashMap<>();
    private final Map<String, URLData> docs = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> backlinks = new ConcurrentHashMap<>();

    private final String dataFilePath;

    public StorageBarrel(String dataFilePath) throws RemoteException {
        super();
        this.dataFilePath = dataFilePath;
        loadFromDisk();
        System.out.println("StorageBarrel iniciado. Ficheiro: " + dataFilePath);
    }

    private static String normalizeUrl(String in) {
        if (in == null) return null;
        String s = in.trim();
        if (s.isEmpty()) return null;
        try {
            java.net.URI u = new java.net.URI(s);
            String scheme = (u.getScheme() == null ? "http" : u.getScheme().toLowerCase());
            String host = u.getHost();
            if (host == null) {
                String auth = u.getAuthority();
                if (auth != null) host = auth;
            }
            if (host == null) return s;
            host = host.toLowerCase();
            if (host.startsWith("www.")) host = host.substring(4);

            int port = u.getPort();
            if ((port == 80 && "http".equals(scheme)) || (port == 443 && "https".equals(scheme))) port = -1;

            String path = u.getPath();
            if (path == null || path.isBlank()) path = "/";
            if (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);

            StringBuilder sb = new StringBuilder();
            sb.append(scheme).append("://").append(host);
            if (port != -1) sb.append(":").append(port);
            sb.append(path);
            String query = u.getQuery();
            if (query != null && !query.isBlank()) sb.append("?").append(query);
            System.out.println("URL original: " + in + " -> URL normalizado: " + sb);
            return sb.toString();
        } catch (Exception e) {
            return s;
        }
    }


    @Override
    public synchronized boolean updateIndex(URLData urlData) throws RemoteException {

        if (urlData == null || urlData.url == null || urlData.url.isBlank()) {
            System.out.println("URLData inválido: " + urlData);
            return false;
        }

        String url = normalizeUrl(urlData.url);
        if (url == null) {
            System.out.println("URL normalizado inválido: " + urlData.url);
            return false;
        }

        System.out.println("Indexando URL: " + url);

        // Normalizar links encontrados
        Set<String> foundLinks = new HashSet<>();
        if (urlData.foundLinks != null) {
            for (String l : urlData.foundLinks) {
                String n = normalizeUrl(l);
                if (n != null) foundLinks.add(n);
            }
        }

        URLData normalized = new URLData(
                url,
                urlData.title,
                urlData.citation,
                foundLinks,
                urlData.wordCounts
        );

        System.out.println("Indexando: " + url);

        URLData old = docs.put(url, normalized);

        // Atualizar inverted index
        Set<String> oldWords = (old != null && old.wordCounts != null) ? new HashSet<>(old.wordCounts.keySet()) : Collections.emptySet();
        Set<String> newWords = (normalized.wordCounts != null) ? new HashSet<>(normalized.wordCounts.keySet()) : Collections.emptySet();

        // Tudo a minúsculas para consistência
        Set<String> oldWordsL = new HashSet<>();
        for (String w : oldWords) if (w != null && !w.isBlank()) oldWordsL.add(w.toLowerCase());
        Set<String> newWordsL = new HashSet<>();
        for (String w : newWords) if (w != null && !w.isBlank()) newWordsL.add(w.toLowerCase());

        for (String lw : oldWordsL) {
            if (!newWordsL.contains(lw)) {
                Set<String> urls = invertedIndex.get(lw);
                if (urls != null) {
                    urls.remove(url);
                    if (urls.isEmpty()) invertedIndex.remove(lw);
                }
            }
        }
        for (String lw : newWordsL) {
            invertedIndex.computeIfAbsent(lw, k -> ConcurrentHashMap.newKeySet()).add(url);
        }

        // Atualizar backlinks
        Set<String> oldLinks = new HashSet<>();
        if (old != null && old.foundLinks != null) {
            for (String l : old.foundLinks) {
                String n = normalizeUrl(l);
                if (n != null) oldLinks.add(n);
            }
        }

        for (String removed : oldLinks) {
            if (!foundLinks.contains(removed)) {
                Set<String> s = backlinks.get(removed);
                if (s != null) {
                    s.remove(url);
                    if (s.isEmpty()) backlinks.remove(removed);
                }
            }
        }
        for (String linked : foundLinks) {
            backlinks.computeIfAbsent(linked, k -> new ConcurrentSkipListSet<>()).add(url);
        }
        // Garantir entrada para o próprio URL (mesmo que sem backlinks)
        backlinks.computeIfAbsent(url, k -> new ConcurrentSkipListSet<>());

        saveToDisk();
        return true;
    }

    @Override
    public synchronized List<String> search(Set<String> terms, int limit, int offset) throws RemoteException {
        if (terms == null || terms.isEmpty()) return Collections.emptyList();

        Set<String> lowered = new HashSet<>();
        for (String t : terms) {
            if (t != null) {
                String s = t.trim().toLowerCase();
                if (!s.isEmpty()) lowered.add(s);
            }
        }
        if (lowered.isEmpty()) return Collections.emptyList();

        Set<String> resultSet = null;
        for (String term : lowered) {
            Set<String> urls = invertedIndex.get(term);
            if (urls == null || urls.isEmpty()) return Collections.emptyList();
            if (resultSet == null) resultSet = new HashSet<>(urls);
            else {
                resultSet.retainAll(urls);
                if (resultSet.isEmpty()) return Collections.emptyList();
            }
        }

        List<Result> results = new ArrayList<>();
        for (String u : resultSet) {
            URLData data = docs.get(u);
            if (data == null) continue;

            int backlinkCount = backlinks.getOrDefault(u, Collections.emptySet()).size();
            int termMatches = 0;
            if (data.wordCounts != null) {
                for (String term : lowered) {
                    termMatches += data.wordCounts.getOrDefault(term, 0);
                }
            }
            results.add(new Result(u, backlinkCount, termMatches));
        }

        results.sort(Comparator
                .comparingInt(Result::getBacklinks).reversed()
                .thenComparingInt(Result::getTermMatches).reversed()
                .thenComparing(r -> r.url));

        int from = Math.max(0, offset);
        int to = Math.min(results.size(), from + Math.max(0, limit));
        if (from >= results.size()) return Collections.emptyList();

        List<String> page = new ArrayList<>();
        for (int i = from; i < to; i++) page.add(results.get(i).url);
        return page;
    }

    @Override
    public synchronized URLData getURLData(String url) throws RemoteException {
        String n = normalizeUrl(url);
        return docs.get(n);
    }

    @Override
    public synchronized Set<String> getBacklinks(String url) throws RemoteException {
        String n = normalizeUrl(url);
        Set<String> s = backlinks.get(n);
        return (s == null) ? Collections.emptySet() : new HashSet<>(s);
    }

    @Override
    public synchronized int getSize() throws RemoteException {
        return docs.size();
    }

    // --- Snapshot para catch-up ---
    @Override
    public synchronized IndexSnapshot exportSnapshot() throws RemoteException {
        // Copias defensivas para serialização estável
        Map<String, Set<String>> inv = new HashMap<>();
        for (Map.Entry<String, Set<String>> e : invertedIndex.entrySet()) {
            inv.put(e.getKey(), new HashSet<>(e.getValue()));
        }
        Map<String, URLData> d = new HashMap<>(docs);
        Map<String, Set<String>> bl = new HashMap<>();
        for (Map.Entry<String, Set<String>> e : backlinks.entrySet()) {
            bl.put(e.getKey(), new HashSet<>(e.getValue()));
        }
        return new IndexSnapshot(inv, d, bl);
    }

    @Override
    public synchronized boolean installSnapshot(IndexSnapshot snapshot) throws RemoteException {
        if (snapshot == null) return false;
        invertedIndex.clear();
        for (Map.Entry<String, Set<String>> e : snapshot.invertedIndex.entrySet()) {
            invertedIndex.put(e.getKey(), new HashSet<>(e.getValue()));
        }
        docs.clear();
        docs.putAll(snapshot.docs);
        backlinks.clear();
        for (Map.Entry<String, Set<String>> e : snapshot.backlinks.entrySet()) {
            backlinks.put(e.getKey(), new ConcurrentSkipListSet<>(e.getValue()));
        }
        saveToDisk();
        System.out.println("Snapshot instalado. Docs: " + docs.size());
        return true;
    }

    private static class Result implements Serializable {
        final String url;
        final int backlinks;
        final int termMatches;

        Result(String url, int backlinks, int termMatches) {
            this.url = url;
            this.backlinks = backlinks;
            this.termMatches = termMatches;
        }

        int getBacklinks() { return backlinks; }
        int getTermMatches() { return termMatches; }
    }

    private static class State implements Serializable {
        Map<String, Set<String>> invertedIndex;
        Map<String, URLData> docs;
        Map<String, Set<String>> backlinks;
    }

    private void saveToDisk() {
        File target = new File(dataFilePath);
        File tmp = new File(dataFilePath + ".tmp");
        try (ObjectOutputStream oos = new ObjectOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            State st = new State();
            st.invertedIndex = new HashMap<>();
            for (Map.Entry<String, Set<String>> e : invertedIndex.entrySet()) {
                st.invertedIndex.put(e.getKey(), new HashSet<>(e.getValue()));
            }
            st.docs = new HashMap<>(docs);
            st.backlinks = new HashMap<>();
            for (Map.Entry<String, Set<String>> e : backlinks.entrySet()) {
                st.backlinks.put(e.getKey(), new HashSet<>(e.getValue()));
            }
            oos.writeObject(st);
            oos.flush();
        } catch (Exception e) {
            System.err.println("Erro a guardar estado (" + e.getClass().getSimpleName() + " ao escrever tmp): " + String.valueOf(e.getMessage()));
            try { if (tmp.exists()) tmp.delete(); } catch (Exception ignored) {}
            return;
        }

        try {
            replaceWithRetries(tmp.toPath(), target.toPath(), 8);
        } catch (Exception e) {
            System.err.println("Erro a guardar estado (" + e.getClass().getSimpleName() + "): " + String.valueOf(e.getMessage()));
        } finally {
            try { if (tmp.exists()) tmp.delete(); } catch (Exception ignored) {}
        }
    }

    private static void replaceWithRetries(java.nio.file.Path tmp, java.nio.file.Path target, int maxAttempts) throws IOException {
        IOException last = null;
        for (int i = 1; i <= maxAttempts; i++) {
            // 1) tentar move atómico com replace
            try {
                try {
                    java.nio.file.Files.move(tmp, target,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                    return;
                } catch (java.nio.file.AtomicMoveNotSupportedException amnse) {
                    // 2) fallback: move sem atómico
                    java.nio.file.Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    return;
                }
            } catch (IOException ex) {
                last = ex;
                // 3) tentar apagar destino e voltar a mover (mitiga ficheiro bloqueado momentaneamente)
                try { java.nio.file.Files.deleteIfExists(target); } catch (Exception ignored) {}
                try {
                    java.nio.file.Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    return;
                } catch (IOException ex2) {
                    last = ex2;
                }
                // 4) backoff antes de nova tentativa
                try { Thread.sleep(Math.min(100L * i, 1000L)); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
            }
        }
        throw last != null ? last : new IOException("Falha a substituir ficheiro: " + target);
    }


    @SuppressWarnings("unchecked")
    private void loadFromDisk() {
        File f = new File(dataFilePath);
        if (!f.exists()) return;                 // primeira execução: nada a carregar
        if (f.length() == 0L) return;            // ficheiro vazio: tratar como sem estado

        try (ObjectInputStream ois = new ObjectInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            Object obj = ois.readObject();
            if (obj instanceof State) {
                State st = (State) obj;
                invertedIndex.clear();
                for (Map.Entry<String, Set<String>> e : st.invertedIndex.entrySet()) {
                    invertedIndex.put(e.getKey(), ConcurrentHashMap.newKeySet());
                    invertedIndex.get(e.getKey()).addAll(e.getValue());
                }
                docs.clear();
                docs.putAll(st.docs);
                backlinks.clear();
                for (Map.Entry<String, Set<String>> e : st.backlinks.entrySet()) {
                    backlinks.put(e.getKey(), new ConcurrentSkipListSet<>(e.getValue()));
                }
                System.out.println("Estado restaurado. Docs: " + docs.size());
            } else {
                System.err.println("Formato de estado desconhecido; a iniciar limpo.");
            }
        } catch (EOFException | StreamCorruptedException | OptionalDataException e) {
            // ficheiro corrompido ou incompleto: fazer backup e continuar limpo
            File backup = new File(dataFilePath + ".corrupted-" + System.currentTimeMillis());
            try {
                Files.move(f.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
                System.err.println("Estado corrompido (" + e.getClass().getSimpleName()
                        + "); renomeado para " + backup.getName() + ". A iniciar limpo.");
            } catch (Exception moveEx) {
                System.err.println("Estado corrompido (" + e.getClass().getSimpleName()
                        + "); falha a fazer backup. A iniciar limpo.");
            }
        } catch (Exception e) {
            System.err.println("Falha a carregar estado (" + e.getClass().getSimpleName() + "): "
                    + String.valueOf(e.getMessage()));
        }
    }

    public static void main(String[] args) {
        if (args.length < 2) {
            System.out.println("Usage: StorageBarrel <registryPort> <barrelName> [dataFile] [--gateway rmi://host:port/GoogolGateway]");
            return;
        }
        try {
            int port = Integer.parseInt(args[0]);
            String name = args[1];
            String dataFile = (args.length >= 3 && !args[2].startsWith("--")) ? args[2] : "data-" + name + ".ser";

            String gatewayUrl = null;
            // Suporta '--gateway rmi://...' ou '--gateway=rmi://...'
            for (int i = 2; i < args.length; i++) {
                String a = args[i];
                if (a.startsWith("--gateway")) {
                    if (a.contains("=")) {
                        gatewayUrl = a.substring(a.indexOf('=') + 1).trim();
                    } else if (i + 1 < args.length) {
                        gatewayUrl = args[i + 1].trim();
                        i++;
                    }
                }
            }

            try {
                LocateRegistry.createRegistry(port);
                System.out.println("RMI registry criado na porta " + port);
            } catch (Exception ignored) {
                System.out.println("RMI registry já em execução na porta " + port);
            }

            StorageBarrel barrel = new StorageBarrel(dataFile);
            String myUrl = "rmi://localhost:" + port + "/" + name;
            Naming.rebind(myUrl, barrel);
            System.out.println("StorageBarrel '" + name + "' registado no porto " + port);
            System.out.println("A correr... CTRL+C para terminar.");

            if (gatewayUrl != null) {
                try {
                    IGateway gw = (IGateway) Naming.lookup(gatewayUrl);
                    boolean ok = gw.registerBarrelRemote(myUrl, name);
                    System.out.println(ok ? "Barrel registado na Gateway." : "Falha a registar barrel na Gateway.");

                    // Catch-up: importar snapshot de um peer, se existir
                    List<String> peers = gw.listBarrelUrls();
                    String donor = null;
                    if (peers != null) {
                        for (String u : peers) {
                            if (u != null && !u.equals(myUrl)) {
                                donor = u;
                                break;
                            }
                        }
                    }
                    if (donor != null) {
                        try {
                            IStorageBarrel stub = (IStorageBarrel) Naming.lookup(donor);
                            IndexSnapshot snap = stub.exportSnapshot();
                            if (snap != null) {
                                barrel.installSnapshot(snap);
                                System.out.println("Catch-up concluído a partir de " + donor);
                            }
                        } catch (Exception e) {
                            System.err.println("Falha no catch-up: " + e.getMessage());
                        }
                    }
                } catch (Exception e) {
                    System.err.println("Erro a registar na Gateway: " + e.getMessage());
                }

                // Re-registo periódico para tolerar restart da Gateway
                final String gatewayUrlRef = gatewayUrl;
                final String myUrlRef = myUrl;
                final String nameRef = name;

                Thread reReg = new Thread(() -> {
                    while (true) {
                        try {
                            IGateway gw = (IGateway) Naming.lookup(gatewayUrlRef);
                            gw.registerBarrelRemote(myUrlRef, nameRef);
                            Thread.sleep(10_000);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            break;
                        } catch (Exception e) {
                            try {
                                Thread.sleep(5_000);
                            } catch (InterruptedException ie2) {
                                Thread.currentThread().interrupt();
                                break;
                            }
                        }
                    }
                }, "barrel-re-register");
                reReg.setDaemon(true);
                reReg.start();
            }

            synchronized (StorageBarrel.class) {
                StorageBarrel.class.wait();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
