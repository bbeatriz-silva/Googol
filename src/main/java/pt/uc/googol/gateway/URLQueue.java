package pt.uc.googol.gateway;

import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

public class URLQueue {

    private final Queue<String> queue = new ConcurrentLinkedQueue<>();
    private final Set<String> seen = ConcurrentHashMap.newKeySet();

    private final File stateFile;

    public URLQueue() {
        this("gateway-queue.ser");
    }

    public URLQueue(String filePath) {
        this.stateFile = new File(filePath);
        load();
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
            return sb.toString();
        } catch (Exception e) {
            return s;
        }
    }
    public synchronized boolean enqueue(String url) {
        String n = normalizeUrl(url);
        if (n == null) {
            System.out.println("URL inválido: " + url);
            return false;
        }
        if (seen.add(n)) {
            queue.add(n);
            System.out.println("URL enfileirado: " + n);
            save();
            return true;
        }
        System.out.println("URL já visto: " + n);
        return false;
    }


    public synchronized String dequeue() {
        String next = queue.poll();
        if (next != null) {
            System.out.println("URLQueue: dequeued " + next);
            save();
        }
        return next;
    }

    public synchronized void addDiscoveredUrls(Set<String> urls) {
        if (urls == null) return;
        for (String u : urls) {
            String n = normalizeUrl(u);
            if (n != null && seen.add(n)) {
                queue.add(n);
            }
        }
        save();
    }

    public int pendingCount() {
        return queue.size();
    }

    public int seenCount() {
        return seen.size();
    }

    private synchronized void save() {
        try (ObjectOutputStream oos = new ObjectOutputStream(new BufferedOutputStream(new FileOutputStream(stateFile)))) {
            oos.writeObject(new HashSet<>(seen));
            oos.writeObject(new LinkedList<>(queue));
        } catch (Exception ignored) {}
    }

    @SuppressWarnings("unchecked")
    private synchronized void load() {
        if (!stateFile.exists()) {
            System.out.println("URLQueue: Arquivo de estado não encontrado. Iniciando vazio.");
            return;
        }
        if (stateFile.length() == 0L) {
            System.out.println("URLQueue: Arquivo de estado vazio. Iniciando vazio.");
            return;
        }
        try (ObjectInputStream ois = new ObjectInputStream(new BufferedInputStream(new FileInputStream(stateFile)))) {
            Set<String> s = (Set<String>) ois.readObject();
            List<String> q = (List<String>) ois.readObject();
            seen.clear();
            seen.addAll(s);
            queue.clear();
            queue.addAll(q);
            System.out.println("URLQueue: estado restaurado. seen=" + seen.size() + " pending=" + queue.size());
        } catch (Exception e) {
            System.err.println("URLQueue: falha a restaurar estado: " + e.getMessage());
        }
    }
}
