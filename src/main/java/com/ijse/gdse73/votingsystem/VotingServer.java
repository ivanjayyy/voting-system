package com.ijse.gdse73.votingsystem;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * VotingServer
 * - Accepts multiple clients
 * - Thread-safe vote counting
 * - Broadcasts results to all clients after every vote
 * - Ensures one vote per connected client & per username
 */
public class VotingServer {

    private final int port;
    // Options -> count
    private final Map<String, Integer> votes = new LinkedHashMap<>();
    // Track connected client writers for broadcasting
    private final Set<PrintWriter> clientWriters = ConcurrentHashMap.newKeySet();
    // Track which usernames have voted
    private final Set<String> usernamesVoted = ConcurrentHashMap.newKeySet();
    // Track which sockets (client handlers) have voted
    private final Map<ClientHandler, Boolean> handlerVoted = new ConcurrentHashMap<>();

    // Lock object for synchronized vote updates & broadcasting
    private final Object lock = new Object();

    public VotingServer(int port, List<String> options) {
        this.port = port;
        for (String opt : options) votes.put(opt, 0);
    }

    public void start() throws IOException {
        ServerSocket serverSocket = new ServerSocket(port);
        System.out.println("VotingServer started on port " + port);
        try {
            while (true) {
                Socket clientSocket = serverSocket.accept();
                ClientHandler handler = new ClientHandler(clientSocket);
                handlerVoted.put(handler, false);
                new Thread(handler).start();
            }
        } finally {
            serverSocket.close();
        }
    }

    private void broadcastResults() {
        StringBuilder sb = new StringBuilder("RESULT:");
        boolean first = true;
        synchronized (lock) {
            for (Map.Entry<String, Integer> e : votes.entrySet()) {
                if (!first) sb.append(",");
                sb.append(e.getKey()).append("=").append(e.getValue());
                first = false;
            }
        }
        String msg = sb.toString();
        for (PrintWriter pw : clientWriters) {
            pw.println(msg);
            pw.flush();
        }
        System.out.println("Broadcasted: " + msg);
    }

    private class ClientHandler implements Runnable {
        private final Socket socket;
        private String username = null;
        private BufferedReader in;
        private PrintWriter out;

        ClientHandler(Socket socket) {
            this.socket = socket;
        }

        @Override
        public void run() {
            System.out.println("Client connected: " + socket.getRemoteSocketAddress());
            try {
                in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
                out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"), true);
                clientWriters.add(out);

                // Read messages
                String line;
                while ((line = in.readLine()) != null) {
                    line = line.trim();
                    if (line.startsWith("HELLO:")) {
                        username = line.substring("HELLO:".length()).trim();
                        if (username.isEmpty()) {
                            out.println("ERROR:Empty username");
                        } else {
                            out.println("WELCOME:" + username);
                            out.flush();
                            // send current results immediately
                            broadcastSingle(out);
                        }
                    } else if (line.startsWith("VOTE:")) {
                        String option = line.substring("VOTE:".length()).trim();
                        handleVote(option);
                    } else {
                        out.println("ERROR:Unknown command");
                        out.flush();
                    }
                }
            } catch (IOException e) {
                System.err.println("Connection error: " + e.getMessage());
            } finally {
                cleanup();
            }
        }

        private void handleVote(String option) {
            // Validate option exists
            synchronized (lock) {
                if (!votes.containsKey(option)) {
                    out.println("ERROR:Invalid option");
                    out.flush();
                    return;
                }
                Boolean alreadyVoted = handlerVoted.getOrDefault(this, false);
                if (alreadyVoted) {
                    out.println("ERROR:Already voted on this connection");
                    out.flush();
                    return;
                }
                if (username != null && usernamesVoted.contains(username)) {
                    out.println("ERROR:Username already voted");
                    out.flush();
                    return;
                }

                // Accept vote
                votes.put(option, votes.get(option) + 1);
                handlerVoted.put(this, true);
                if (username != null) usernamesVoted.add(username);
                out.println("VOTED");
                out.flush();
                System.out.println("Vote accepted from " + (username != null ? username : socket.getRemoteSocketAddress()) +
                        " for '" + option + "'");
                // Broadcast new results to all
                broadcastResults();
            }
        }

        private void broadcastSingle(PrintWriter pw) {
            StringBuilder sb = new StringBuilder("RESULT:");
            boolean first = true;
            synchronized (lock) {
                for (Map.Entry<String, Integer> e : votes.entrySet()) {
                    if (!first) sb.append(",");
                    sb.append(e.getKey()).append("=").append(e.getValue());
                    first = false;
                }
            }
            pw.println(sb.toString());
            pw.flush();
        }

        private void cleanup() {
            System.out.println("Client disconnected: " + socket.getRemoteSocketAddress());
            clientWriters.remove(out);
            handlerVoted.remove(this);
            try {
                socket.close();
            } catch (IOException ignored) {}
        }
    }

    // Main for starting server
    public static void main(String[] args) throws Exception {
        int port = 55555;
        List<String> options = Arrays.asList("Option A", "Option B", "Option C");
        VotingServer server = new VotingServer(port, options);
        server.start();
    }
}
