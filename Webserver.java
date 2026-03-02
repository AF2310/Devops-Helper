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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// HTTP server accepts connections and dispatches each request to a thread.
class WebServer {
  private static final int THREAD_SIZE = 10;
  private static Path publicDir;

  // starts server socket and thread pool, accepts incoming connections and submit them to the thread pool.
  // Each request is handled by the request handler class
  public static void main(String[] args) {
    if (args.length != 2) {
      System.err.println(" java WebServer <port>");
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
        System.out.println("New connection from " + clientSocket.getInetAddress());
        threadPool.execute(new RequestHandler(clientSocket));
      }
    } catch (IOException e) {
      System.err.println("Could not start server: " + e.getMessage());
      e.printStackTrace();
    } catch (Exception e) {
      System.err.println("Unexpected error: " + e.getMessage());
      e.printStackTrace();
    } finally {
      threadPool.shutdown();
    }
  }

  // request handler reads requests, parses them and sends responses
  // also handles errors, creates redirections and sends back the correct error code response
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

        System.out.println("Request: " + requestLine);

        String[] parts = requestLine.split(" ");

        if (parts.length != 3) {
          sendError(out, 400, "Bad Request");
          return;
        }

        String method = parts[0];
        String rawPath = parts[1];
        String httpVersion = parts[2];

        /* if the request is poorly constructed the server sends back error 400 */
        if (!httpVersion.equals("HTTP/1.1")) {
          sendError(out, 400, "Bad Request");
          return;
        }

        /* accept only if it's a GET or POST method */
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

        /* redirect the page to another one */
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
        System.out.println("Served: " + requestedPath + " (" + contentType + ", " + contentLength + " bytes)");

      } catch (IOException e) {
        System.err.println("Error: " + e.getMessage());
      } finally {
        try {
          if (in != null) in.close();
        } catch (IOException e) {
        }
        try {
          if (out != null) out.close();
        } catch (IOException e) {
        }
        try {
          if (socket != null && !socket.isClosed()) socket.close();
        } catch (IOException e) {
        }
      }
    }
  }

  // function that returns the content type of the file based on the extension
  private static String getContentType(Path path) {
    String fileName = path.getFileName().toString().toLowerCase();
    if (fileName.endsWith(".html") || fileName.endsWith(".htm")) {
      return "text/html";
    } else if (fileName.endsWith(".css")) {
      return "text/css";
    } else if (fileName.endsWith(".js")) {
      return "application/javascript";
    } else if (fileName.endsWith(".jpg") || fileName.endsWith(".jpeg")) {
      return "image/jpeg";
    } else if (fileName.endsWith(".png")) {
      return "image/png";
    } else if (fileName.endsWith(".gif")) {
      return "image/gif";
    } else if (fileName.endsWith(".txt")) {
      return "text/plain";
    } else {
      return "application/octet-stream";
    }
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

  /* send error response with status code and message (400, 403, 404, 405, 500) */
  private static void sendError(OutputStream out, int statusCode, String message) throws IOException {
    String statusLine;
    String reasonPhrase;
    switch (statusCode) {
      case 400:
        statusLine = "HTTP/1.1 400 Bad Request\r\n";
        reasonPhrase = "400 Bad Request";
        break;
      case 403:
        statusLine = "HTTP/1.1 403 Forbidden\r\n";
        reasonPhrase = "403 Forbidden";
        break;
      case 404:
        statusLine = "HTTP/1.1 404 Not Found\r\n";
        reasonPhrase = "404 Not Found";
        break;
      case 405:
        statusLine = "HTTP/1.1 405 Method Not Allowed\r\n";
        reasonPhrase = "405 Method Not Allowed";
        break;
      default:
        statusLine = "HTTP/1.1 500 Internal Server Error\r\n";
        reasonPhrase = "500 Internal Server Error";
    }

    /* Sanitize the reason phrase to prevent reflected XSS */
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
    System.err.println("Error " + statusCode + ": " + sanitizeHtml(message));
  }

  /* redirect the page to another one, code 302 */
  private static void sendRedirect(OutputStream out, String location) throws IOException {
    String response =
        "HTTP/1.1 302 Found\r\n" +
        "Location: " + location + "\r\n" +
        "Content-Length: 0\r\n" +
        "Connection: close\r\n" +
        "\r\n";
    out.write(response.getBytes("UTF-8"));
    out.flush();
    System.out.println("Redirecting to: " + location);
  }

  /* read the POST request and route to login or upload handler */
  private static void handlePost(Socket socket, BufferedReader in, OutputStream out, String path) throws IOException {
    /* Read headers to collect Content-Length and Content-Type */
    int contentLength = 0;
    String contentType = "";
    String line;
    while (!(line = in.readLine()).isEmpty()) {
      if (line.toLowerCase().startsWith("content-length:")) {
        try {
          contentLength = Integer.parseInt(line.split(":")[1].trim());
        } catch (NumberFormatException e) {
          sendError(out, 400, "Invalid Content-Length");
          return;
        }
      }
      if (line.toLowerCase().startsWith("content-type:")) {
        contentType = line.split(":")[1].trim();
      }
    }

    /* Enforce a maximum body size to prevent memory exhaustion (10 MB) */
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
      /* Validate Content-Type for multipart uploads */
      if (!contentType.toLowerCase().startsWith("multipart/form-data")) {
        sendError(out, 400, "Expected multipart/form-data");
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

  /* SHA-256 hash utility for password comparison */
  private static String sha256(String input) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(input.getBytes("UTF-8"));
      StringBuilder hexString = new StringBuilder();
      for (byte b : hash) {
        String hex = Integer.toHexString(0xff & b);
        if (hex.length() == 1) hexString.append('0');
        hexString.append(hex);
      }
      return hexString.toString();
    } catch (NoSuchAlgorithmException | UnsupportedEncodingException e) {
      throw new RuntimeException("SHA-256 not available", e);
    }
  }

  /* Process the login request: extract username and password, hash and compare with stored credentials */
  private static void handleLogin(OutputStream out, String body) throws IOException {
    try {
      String[] params = body.split("&");
      if (params.length < 2) {
        sendError(out, 400, "Missing login parameters");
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
        sendError(out, 400, "Missing username or password");
        return;
      }

      /* Read stored credentials */
      String[] credentials = readCredentials();
      String storedUser = credentials[0];
      String storedPassHash = credentials[1];

      /* Hash the input password and compare with stored hash */
      String inputHash = sha256(password);

      if (username.equals(storedUser) && inputHash.equals(storedPassHash)) {
        send200(out, "Login successful");
      } else {
        send401(out);
      }
    } catch (Exception e) {
      System.err.println("Login error: " + e.getMessage());
      sendError(out, 400, "Malformed login request");
    }
  }

  /* Extract credentials from JSON file - now expects hashed password */
  private static String[] readCredentials() throws IOException {
    Path credPath = Paths.get("credentials.json");
    if (!Files.exists(credPath) || !Files.isReadable(credPath)) {
      throw new IOException("Credentials file not found or not readable");
    }

    String json = Files.readString(credPath);

    String username = json.split("\"username\"")[1]
                          .split(":")[1]
                          .split(",")[0]
                          .replace("\"", "")
                          .trim();

    String password = json.split("\"password_hash\"")[1]
                          .split(":")[1]
                          .split("}")[0]
                          .replace("\"", "")
                          .trim();

    return new String[]{username, password};
  }

  /* PNG magic bytes: 89 50 4E 47 0D 0A 1A 0A */
  private static final byte[] PNG_MAGIC = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

  /* Validate that byte array starts with PNG magic bytes */
  private static boolean isPng(byte[] data) {
    if (data.length < PNG_MAGIC.length) return false;
    for (int i = 0; i < PNG_MAGIC.length; i++) {
      if (data[i] != PNG_MAGIC[i]) return false;
    }
    return true;
  }

  /* Handle the upload request: validate PNG file and store it in public/uploads */
  private static void handleUpload(OutputStream out, byte[] body) throws IOException {
    String bodyStr = new String(body);

    int fileStart = bodyStr.indexOf("\r\n\r\n") + 4;
    int fileEnd = bodyStr.lastIndexOf("\r\n------");

    if (fileStart < 4 || fileEnd < 0 || fileEnd <= fileStart) {
      sendError(out, 400, "Bad Upload");
      return;
    }

    byte[] fileBytes = new byte[fileEnd - fileStart];
    System.arraycopy(body, fileStart, fileBytes, 0, fileBytes.length);

    /* Validate that the uploaded file is actually a PNG image */
    if (!isPng(fileBytes)) {
      sendError(out, 400, "Only PNG files are allowed");
      return;
    }

    /* Ensure uploads directory exists */
    Path uploadsDir = publicDir.resolve("uploads");
    if (!Files.exists(uploadsDir)) {
      Files.createDirectories(uploadsDir);
    }

    Path uploadPath = uploadsDir.resolve("uploaded.png");
    Files.write(uploadPath, fileBytes);

    send200(out, "Image uploaded successfully!");
  }

  /* send a 200 OK HTML response - uses byte length for Content-Length */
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

  /* send a 401 Unauthorized HTML response */
  private static void send401(OutputStream out) throws IOException {
    String body = "<html><body><h1>401 Unauthorized</h1></body></html>";
    byte[] bodyBytes = body.getBytes("UTF-8");

    String response =
        "HTTP/1.1 401 Unauthorized\r\n" +
        "Content-Type: text/html; charset=UTF-8\r\n" +
        "Content-Length: " + bodyBytes.length + "\r\n" +
        "Connection: close\r\n\r\n";

    out.write(response.getBytes("UTF-8"));
    out.write(bodyBytes);
    out.flush();
  }
}
