import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

// HTTP server accepts connections and dispatches each request to a thread.
class WebServer {
  private static final int THREAD_SIZE = 10;
  private static Path publicDir;

  /* ── Session management with expiration ── */
  private static final long SESSION_TIMEOUT_MS = 30 * 60 * 1000; // 30 minutes
  private static final Map<String, SessionEntry> activeSessions = new ConcurrentHashMap<>();

  private static class SessionEntry {
    final String username;
    long lastAccess;
    SessionEntry(String username) {
      this.username = username;
      this.lastAccess = System.currentTimeMillis();
    }
    boolean isExpired() {
      return System.currentTimeMillis() - lastAccess > SESSION_TIMEOUT_MS;
    }
    void touch() {
      this.lastAccess = System.currentTimeMillis();
    }
  }

  /* ── Simple per-IP rate limiter for uploads ── */
  private static final Map<String, long[]> uploadRateMap = new ConcurrentHashMap<>();
  private static final int MAX_UPLOADS_PER_WINDOW = 10;
  private static final long RATE_WINDOW_MS = 3600_000; // 1 hour

  /* ── PBKDF2 parameters ── */
  private static final int PBKDF2_ITERATIONS = 100_000;
  private static final int PBKDF2_KEY_LENGTH = 256;

  public static void main(String[] args) {
    if (args.length != 2) {
      System.err.println(" java WebServer <port> <publicDir>");
      System.exit(1);
    }

    int port;
    try {
      port = Integer.parseInt(args[0]);
    } catch (NumberFormatException e) {
      System.err.println("Invalid port number: " + args[0]);
      System.exit(1);
      return;
    }

    publicDir = Paths.get(args[1]);
    try {
      publicDir = Paths.get(args[1]).toAbsolutePath().normalize();
      if (!Files.isDirectory(publicDir)) {
        System.err.println("Public directory does not exist or is not a directory: " + publicDir);
        return;
      }
    } catch (InvalidPathException e) {
      System.err.println("Invalid public directory path: " + args[1]);
      return;
    }

    ExecutorService threadPool = Executors.newFixedThreadPool(THREAD_SIZE);

    try (ServerSocket serverSocket = new ServerSocket(port)) {
      System.out.println("Server started on port " + port);
      while (true) {
        Socket clientSocket = serverSocket.accept();
        threadPool.execute(new RequestHandler(clientSocket));
      }
    } catch (IOException e) {
      System.err.println("Server error occurred");
    } finally {
      threadPool.shutdown();
    }
  }

  // request handler reads requests, parses them and sends responses
  private static class RequestHandler implements Runnable {
    private Socket clientSocket;

    public RequestHandler(Socket clientSocket) {
      this.clientSocket = clientSocket;
    }

    @Override
    public void run() {
      Socket socket = this.clientSocket;
      BufferedReader in = null;
      OutputStream out = null;
      try {
        in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
        out = socket.getOutputStream();
        String requestLine = in.readLine();
        if (requestLine == null || requestLine.isEmpty()) {
          return;
        }

        String[] parts = requestLine.split(" ");

        if (parts.length != 3) {
          sendError(out, 400, "Bad Request");
          return;
        }

        String method = parts[0];
        String rawPath = parts[1];
        String httpVersion = parts[2];

        if (!httpVersion.equals("HTTP/1.1")) {
          sendError(out, 400, "Bad Request");
          return;
        }

        if (!method.equals("GET") && !method.equals("POST")) {
          sendError(out, 405, "Method Not Allowed");
          return;
        }

        if (method.equals("POST")) {
          handlePost(socket, in, out, rawPath);
          return;
        }

        String decodedPath;

        try {
          decodedPath = URLDecoder.decode(rawPath, "UTF-8");
        } catch (UnsupportedEncodingException e) {
          sendError(out, 400, "Bad Request");
          return;
        }

        /*
         * SECURITY: Redirect destination is hardcoded. NEVER make this user-controllable
         * without an allowlist to prevent open redirect attacks.
         */
        if (decodedPath.equals("/redirect")) {
          sendRedirect(out, "https://www.lnu.se");
          return;
        }

        int queryIndex = decodedPath.indexOf('?');
        if (queryIndex != -1) {
          decodedPath = decodedPath.substring(0, queryIndex);
        }

        Path requestedPath;
        try {
          requestedPath = publicDir.resolve(decodedPath.substring(1)).normalize();
        } catch (Exception e) {
          sendError(out, 400, "Bad Request");
          return;
        }

        if (!requestedPath.startsWith(publicDir)) {
          sendError(out, 403, "Forbidden");
          return;
        }

        if (Files.isDirectory(requestedPath)) {
          requestedPath = requestedPath.resolve("index.html");
        }

        if (!Files.exists(requestedPath) || Files.isHidden(requestedPath) || !Files.isReadable(requestedPath)) {
          sendError(out, 404, "Not Found");
          return;
        }

        String contentType = getContentType(requestedPath);
        long contentLength = Files.size(requestedPath);

        out.write("HTTP/1.1 200 OK\r\n".getBytes());
        out.write(("Content-Type: " + contentType + "\r\n").getBytes());
        out.write(("Content-Length: " + contentLength + "\r\n").getBytes());
        out.write("Connection: close\r\n".getBytes());
        out.write("\r\n".getBytes());

        Files.copy(requestedPath, out);
        out.flush();

      } catch (IOException e) {
        // Logged server-side with context; no details sent to client
        System.err.println("[WARN] Request processing error: " + e.getClass().getSimpleName());
      } finally {
        try { if (in != null) in.close(); } catch (IOException e) { }
        try { if (out != null) out.close(); } catch (IOException e) { }
        try { if (socket != null && !socket.isClosed()) socket.close(); } catch (IOException e) { }
      }
    }
  }

  // returns content type based on file extension
  private static String getContentType(Path path) {
    String fileName = path.getFileName().toString().toLowerCase();
    if (fileName.endsWith(".html") || fileName.endsWith(".htm")) return "text/html";
    else if (fileName.endsWith(".css")) return "text/css";
    else if (fileName.endsWith(".js")) return "application/javascript";
    else if (fileName.endsWith(".jpg") || fileName.endsWith(".jpeg")) return "image/jpeg";
    else if (fileName.endsWith(".png")) return "image/png";
    else if (fileName.endsWith(".gif")) return "image/gif";
    else if (fileName.endsWith(".txt")) return "text/plain";
    else return "application/octet-stream";
  }

  /* Sanitize string to prevent XSS in HTML responses */
  private static String sanitizeHtml(String input) {
    if (input == null) return "";
    return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#x27;");
  }

  /* send error response - generic messages only, no internal details */
  private static void sendError(OutputStream out, int statusCode, String message) throws IOException {
    String statusLine;
    String reasonPhrase;
    switch (statusCode) {
      case 400: statusLine = "HTTP/1.1 400 Bad Request\r\n"; reasonPhrase = "400 Bad Request"; break;
      case 403: statusLine = "HTTP/1.1 403 Forbidden\r\n"; reasonPhrase = "403 Forbidden"; break;
      case 404: statusLine = "HTTP/1.1 404 Not Found\r\n"; reasonPhrase = "404 Not Found"; break;
      case 405: statusLine = "HTTP/1.1 405 Method Not Allowed\r\n"; reasonPhrase = "405 Method Not Allowed"; break;
      case 413: statusLine = "HTTP/1.1 413 Payload Too Large\r\n"; reasonPhrase = "413 Payload Too Large"; break;
      case 401: statusLine = "HTTP/1.1 401 Unauthorized\r\n"; reasonPhrase = "401 Unauthorized"; break;
      case 429: statusLine = "HTTP/1.1 429 Too Many Requests\r\n"; reasonPhrase = "429 Too Many Requests"; break;
      default: statusLine = "HTTP/1.1 500 Internal Server Error\r\n"; reasonPhrase = "500 Internal Server Error";
    }

    String safeReason = sanitizeHtml(reasonPhrase);
    String responseBody = "<html><body><h1>" + safeReason + "</h1></body></html>";
    byte[] bodyBytes = responseBody.getBytes("UTF-8");

    String response = statusLine +
        "Content-Type: text/html; charset=UTF-8\r\n" +
        "Content-Length: " + bodyBytes.length + "\r\n" +
        "Connection: close\r\n" +
        "\r\n";
    out.write(response.getBytes("UTF-8"));
    out.write(bodyBytes);
    out.flush();
  }

  /* redirect - SECURITY: only use hardcoded or allowlisted URLs */
  private static void sendRedirect(OutputStream out, String location) throws IOException {
    String response =
        "HTTP/1.1 302 Found\r\n" +
        "Location: " + location + "\r\n" +
        "Content-Length: 0\r\n" +
        "Connection: close\r\n" +
        "\r\n";
    out.write(response.getBytes("UTF-8"));
    out.flush();
  }

  /* read the POST request and route to login or upload handler */
  private static void handlePost(Socket socket, BufferedReader in, OutputStream out, String path) throws IOException {
    int contentLength = 0;
    String contentType = "";
    String cookie = "";
    String line;
    while (!(line = in.readLine()).isEmpty()) {
      if (line.toLowerCase().startsWith("content-length:")) {
        try {
          contentLength = Integer.parseInt(line.split(":")[1].trim());
        } catch (NumberFormatException e) {
          sendError(out, 400, "Bad Request");
          return;
        }
      }
      if (line.toLowerCase().startsWith("content-type:")) {
        contentType = line.split(":")[1].trim();
      }
      if (line.toLowerCase().startsWith("cookie:")) {
        cookie = line.substring(7).trim();
      }
    }

    /* Enforce maximum body size (10 MB) */
    if (contentLength > 10 * 1024 * 1024) {
      sendError(out, 413, "Payload Too Large");
      return;
    }

    if (path.equals("/login")) {
      char[] body = new char[contentLength];
      int totalRead = 0;
      while (totalRead < contentLength) {
        int read = in.read(body, totalRead, contentLength - totalRead);
        if (read == -1) break;
        totalRead += read;
      }
      String requestBody = new String(body, 0, totalRead);
      handleLogin(out, requestBody);

    } else if (path.equals("/upload")) {
      /* ── Authentication check: require valid session ── */
      String sessionUser = getSessionUser(cookie);
      if (sessionUser == null) {
        sendError(out, 401, "Unauthorized");
        return;
      }

      /* ── Rate limiting per authenticated user ── */
      if (isRateLimited(sessionUser)) {
        sendError(out, 429, "Too Many Requests");
        return;
      }

      if (!contentType.toLowerCase().startsWith("multipart/form-data")) {
        sendError(out, 400, "Bad Request");
        return;
      }
      byte[] body = new byte[contentLength];
      int totalRead = 0;
      java.io.InputStream rawIn = socket.getInputStream();
      while (totalRead < contentLength) {
        int read = rawIn.read(body, totalRead, contentLength - totalRead);
        if (read == -1) break;
        totalRead += read;
      }
      handleUpload(out, body);

    } else {
      sendError(out, 404, "Not Found");
    }
  }

  /* ── Session helpers ── */

  /** Extract session user from Cookie header, returns null if not authenticated */
  private static String getSessionUser(String cookieHeader) {
    if (cookieHeader == null || cookieHeader.isEmpty()) return null;
    cleanExpiredSessions();
    for (String part : cookieHeader.split(";")) {
      String trimmed = part.trim();
      if (trimmed.startsWith("SESSION=")) {
        String token = trimmed.substring(8);
        SessionEntry entry = activeSessions.get(token);
        if (entry == null || entry.isExpired()) {
          if (entry != null) activeSessions.remove(token);
          return null;
        }
        entry.touch(); // renew on activity
        return entry.username;
      }
    }
    return null;
  }

  /** Create a new session for the given user, returns Set-Cookie header value */
  private static String createSession(String username) {
    String token = UUID.randomUUID().toString();
    activeSessions.put(token, new SessionEntry(username));
    return "SESSION=" + token + "; HttpOnly; SameSite=Strict; Path=/";
  }

  /** Remove expired sessions to prevent memory leaks */
  private static void cleanExpiredSessions() {
    activeSessions.entrySet().removeIf(e -> e.getValue().isExpired());
  }

  /* ── Rate limiting ── */
  private static boolean isRateLimited(String key) {
    long now = System.currentTimeMillis();
    uploadRateMap.compute(key, (k, window) -> {
      if (window == null || now - window[0] > RATE_WINDOW_MS) {
        return new long[]{now, 1};
      }
      window[1]++;
      return window;
    });
    long[] window = uploadRateMap.get(key);
    return window != null && window[1] > MAX_UPLOADS_PER_WINDOW;
  }

  /* ── PBKDF2 password hashing ── */

  /** Hash a password with PBKDF2-HMAC-SHA256 and a random 16-byte salt */
  private static String hashPassword(String password) {
    try {
      SecureRandom sr = new SecureRandom();
      byte[] salt = new byte[16];
      sr.nextBytes(salt);
      PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_LENGTH);
      SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
      byte[] hash = skf.generateSecret(spec).getEncoded();
      String saltB64 = Base64.getEncoder().encodeToString(salt);
      String hashB64 = Base64.getEncoder().encodeToString(hash);
      return PBKDF2_ITERATIONS + ":" + saltB64 + ":" + hashB64;
    } catch (Exception e) {
      throw new RuntimeException("PBKDF2 hashing failed", e);
    }
  }

  /** Verify a password against a stored PBKDF2 hash string (iterations:salt:hash) */
  private static boolean verifyPassword(String password, String stored) {
    try {
      String[] parts = stored.split(":");
      if (parts.length != 3) return false;
      int iterations = Integer.parseInt(parts[0]);
      byte[] salt = Base64.getDecoder().decode(parts[1]);
      byte[] expectedHash = Base64.getDecoder().decode(parts[2]);
      PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, expectedHash.length * 8);
      SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
      byte[] actualHash = skf.generateSecret(spec).getEncoded();
      // Constant-time comparison
      if (actualHash.length != expectedHash.length) return false;
      int diff = 0;
      for (int i = 0; i < actualHash.length; i++) {
        diff |= actualHash[i] ^ expectedHash[i];
      }
      return diff == 0;
    } catch (Exception e) {
      return false;
    }
  }

  /* Process the login request */
  private static void handleLogin(OutputStream out, String body) throws IOException {
    try {
      String[] params = body.split("&");
      if (params.length < 2) {
        sendError(out, 400, "Bad Request");
        return;
      }

      String username = null;
      String password = null;

      for (String param : params) {
        String[] kv = param.split("=", 2);
        if (kv.length != 2) continue;
        String key = URLDecoder.decode(kv[0], "UTF-8");
        String value = URLDecoder.decode(kv[1], "UTF-8");
        if (key.equals("username")) username = value;
        if (key.equals("password")) password = value;
      }

      if (username == null || password == null) {
        sendError(out, 400, "Bad Request");
        return;
      }

      /* Read stored credentials */
      String[] credentials = readCredentials();
      String storedUser = credentials[0];
      String storedPassHash = credentials[1];

      /* Verify password with PBKDF2 - always run verification to prevent timing attacks */
      boolean userMatches = username.equals(storedUser);
      boolean passMatches = verifyPassword(password, storedPassHash);
      if (userMatches && passMatches) {
        String setCookie = createSession(username);
        String responseBody = "<html><body><h1>Login successful</h1></body></html>";
        byte[] bodyBytes = responseBody.getBytes("UTF-8");
        String response =
            "HTTP/1.1 200 OK\r\n" +
            "Content-Type: text/html; charset=UTF-8\r\n" +
            "Content-Length: " + bodyBytes.length + "\r\n" +
            "Set-Cookie: " + setCookie + "\r\n" +
            "Connection: close\r\n\r\n";
        out.write(response.getBytes("UTF-8"));
        out.write(bodyBytes);
        out.flush();
      } else {
        System.err.println("[SECURITY] Failed login attempt for user: " + sanitizeHtml(username));
        sendError(out, 401, "Unauthorized");
      }
    } catch (Exception e) {
      System.err.println("[WARN] Login error: " + e.getClass().getSimpleName());
      sendError(out, 400, "Bad Request");
    }
  }

  /* Extract credentials from JSON file - expects PBKDF2 hash format */
  private static String[] readCredentials() throws IOException {
    Path credPath = Paths.get("credentials.json");
    if (!Files.exists(credPath) || !Files.isReadable(credPath)) {
      throw new IOException("Credentials file not found");
    }

    String json = Files.readString(credPath);

    String username = json.split("\"username\"")[1]
                          .split(":")[1]
                          .split(",")[0]
                          .replace("\"", "")
                          .trim();

    String passwordHash = json.split("\"password_hash\"")[1]
                          .split(":", 2)[1]
                          .split("}")[0]
                          .replace("\"", "")
                          .trim();

    return new String[]{username, passwordHash};
  }

  /* PNG magic bytes */
  private static final byte[] PNG_MAGIC = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

  private static boolean isPng(byte[] data) {
    if (data.length < PNG_MAGIC.length) return false;
    for (int i = 0; i < PNG_MAGIC.length; i++) {
      if (data[i] != PNG_MAGIC[i]) return false;
    }
    return true;
  }

  /* Handle upload - requires auth (checked in handlePost), uses unique filenames */
  private static void handleUpload(OutputStream out, byte[] body) throws IOException {
    String bodyStr = new String(body);

    int fileStart = bodyStr.indexOf("\r\n\r\n") + 4;
    int fileEnd = bodyStr.lastIndexOf("\r\n------");

    if (fileStart < 4 || fileEnd < 0 || fileEnd <= fileStart) {
      sendError(out, 400, "Bad Request");
      return;
    }

    byte[] fileBytes = new byte[fileEnd - fileStart];
    System.arraycopy(body, fileStart, fileBytes, 0, fileBytes.length);

    if (!isPng(fileBytes)) {
      sendError(out, 400, "Bad Request");
      return;
    }

    Path uploadsDir = publicDir.resolve("uploads");
    if (!Files.exists(uploadsDir)) {
      Files.createDirectories(uploadsDir);
    }

    /* Use unique filename to prevent overwrite attacks */
    String uniqueName = UUID.randomUUID().toString() + ".png";
    Path uploadPath = uploadsDir.resolve(uniqueName);
    Files.write(uploadPath, fileBytes);

    send200(out, "Image uploaded successfully!");
  }

  /* send a 200 OK HTML response */
  private static void send200(OutputStream out, String message) throws IOException {
    String safeMessage = sanitizeHtml(message);
    String body = "<html><body><h1>" + safeMessage + "</h1></body></html>";
    byte[] bodyBytes = body.getBytes("UTF-8");

    String response =
        "HTTP/1.1 200 OK\r\n" +
        "Content-Type: text/html; charset=UTF-8\r\n" +
        "Content-Length: " + bodyBytes.length + "\r\n" +
        "Connection: close\r\n\r\n";

    out.write(response.getBytes("UTF-8"));
    out.write(bodyBytes);
    out.flush();
  }
}
