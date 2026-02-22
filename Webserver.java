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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WebServer {
  private static final int THREAD_SIZE = 10;
  private static Path publicDir;
  public static void main(String[] args){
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
        
        // Read and discard HTTP headers
        String headerLine = in.readLine();
        while (headerLine != null && !headerLine.isEmpty()) {
          headerLine = in.readLine();
        }
        
        String[] parts = requestLine.split(" ");

        if (parts.length != 3) {
          sendError(out, 400, "Bad Request");
          return;
        }


        String method = parts[0];
        String rawPath = parts[1];
        String httpVersion = parts[2];

        /*if (!method.equals("GET")) {
          String statusLine = "HTTP/1.1 200 OK\r\n";
          String contentTypeHeader = "Content-Type: text/html\r\n";
          String responseBody = "<html><body><h1>Hello from server!</h1></body></html>";
          String contentLengthHeader = "Content-Length: " + responseBody.length() + "\r\n";
          String blankLine = "\r\n";
          String response = statusLine + contentTypeHeader + contentLengthHeader + blankLine + responseBody;
          out.write(response.getBytes());
          out.flush();
          System.out.println("fixed response");

          
        }*/
        if (!httpVersion.equals("HTTP/1.1")) {
            sendError(out, 400, "Bad Request");
            return;
        }
       
        if (!method.equals("GET")) {
          sendError(out, 400, "Method Not Allowed");
          return;
        }

        String decodedPath;

        try {
          decodedPath = URLDecoder.decode(rawPath, "UTF-8");
        } catch (UnsupportedEncodingException e) {
          sendError(out, 400, "Bad Request");
          return;
        }
        /* redirect the page to an other one call sendRedirect */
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

  private String getContentType(Path path) {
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
  
  private void sendError(OutputStream out, int statusCode, String message) throws IOException {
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

    String responseBody = "<html><body><h1>" + reasonPhrase + "</h1></body></html>";

    String response = statusLine +
    "Content-Type: text/html\r\n" +
    "Content-Length: " + responseBody.length() + "\r\n" +
    "Connection: close\r\n" +
    "\r\n" +
    responseBody;
    out.write(response.getBytes());
    out.flush();
    System.err.println("Error " + statusCode + ": " + message);
  }


      }
  /* redirect the page to an other one call sendRedirect */    
  private static void sendRedirect(OutputStream out, String location) throws IOException {
      String response =
          "HTTP/1.1 302 Found\r\n" +
          "Location: " + location + "\r\n" +
          "Content-Length: 0\r\n" +
          "Connection: close\r\n" +
          "\r\n";
      out.write(response.getBytes());
      out.flush();
      System.out.println("Redirecting to: " + location);
  }
}
